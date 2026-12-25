package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.DenialReason;
import com.runecraft.combattoggle.api.event.PvpBlockedEvent;
import com.runecraft.combattoggle.common.PerPlayerThrottle;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.TextHelper;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Authoritative PvP damage enforcement on Forge 1.19.2:
 * <ul>
 *   <li><b>{@link LivingAttackEvent} (HIGH)</b> — refuses unauthorized PvP before knockback or hurt
 *       side effects, posts {@link PvpBlockedEvent}, suppresses pet retaliation, and throttles chat notices.</li>
 *   <li><b>{@link LivingAttackEvent} (LOWEST, receiveCanceled=false)</b> — runs only when neither
 *       Combat Toggle nor any upstream claim/region mod cancelled the attack; forfeits attacker
 *       respawn protection and arena entry grace, and applies attempt-time tags when {@code tagOnAttemptedHit=true}.</li>
 *   <li><b>{@link LivingHurtEvent} (LOWEST, receiveCanceled=false)</b> — defense-in-depth refusal
 *       without velocity wiping, skips zero/non-positive damage, and commits PvP tag/cooldown/sync once.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class CombatEnforcementEvents {

    private CombatEnforcementEvents() {}

    private static final PerPlayerThrottle BLOCKED_MSG = new PerPlayerThrottle(5000L);
    private static final PerPlayerThrottle VICTIM_MSG = new PerPlayerThrottle(5000L);

    public static void clearBlockedMessageEntry(UUID playerId) {
        PerPlayerThrottle.clearAllForPlayer(playerId);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingAttackRefusal(LivingAttackEvent event) {
        if (event.isCanceled()) return;
        LivingEntity victimEntity = event.getEntity();
        if (!(victimEntity.level instanceof ServerLevel sl)) return;

        CombatDecision decision = CombatPolicyService.evaluateDamage(victimEntity, event.getSource());
        if (!decision.isDenied()) return;

        event.setCanceled(true);
        DamageAttribution.AttributedActor actor = DamageAttribution.resolveAttacker(event.getSource(), sl);
        DamageAttribution.AttributedVictim victim = DamageAttribution.resolveVictim(victimEntity);

        // Suppress stale pet retaliation on blocked hit
        Entity directAttacker = event.getSource().getDirectEntity();
        if (directAttacker instanceof LivingEntity mob && !(mob instanceof ServerPlayer)) {
            PetAggressionService.clearRetaliationState(mob, victimEntity);
        }
        Entity rootAttacker = event.getSource().getEntity();
        if (rootAttacker instanceof LivingEntity mob && mob != directAttacker && !(mob instanceof ServerPlayer)) {
            PetAggressionService.clearRetaliationState(mob, victimEntity);
        }

        reportBlocked(actor.onlinePlayer(), victim.onlinePlayer(), victimEntity, decision);
    }

    /**
     * Runs at LOWEST (skipping cancelled events) so an attack cancelled by vanilla or an upstream
     * claim/protection mod never forfeits respawn protection, breaks arena grace, or applies a tag.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
    public static void onLivingAttackAuthorized(LivingAttackEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) return;
        LivingEntity victimEntity = event.getEntity();
        if (!(victimEntity.level instanceof ServerLevel sl)) return;

        CombatDecision decision = CombatPolicyService.evaluateDamage(victimEntity, event.getSource());
        if (!decision.isAllowed()) return;

        DamageAttribution.AttributedActor actor = DamageAttribution.resolveAttacker(event.getSource(), sl);
        DamageAttribution.AttributedVictim victim = DamageAttribution.resolveVictim(victimEntity);
        if (actor.onlinePlayer() == null || victim.onlinePlayer() == null) return;

        long nowTick = GameClock.now(sl);
        CombatToggleData aData = CombatToggleData.getOrNull(actor.onlinePlayer());
        CombatToggleData vData = CombatToggleData.getOrNull(victim.onlinePlayer());
        if (aData == null || vData == null) return;

        // Attacking anyone forfeits attacker respawn protection & arena entry grace immediately.
        if (aData.isRespawnProtected(nowTick)) {
            aData.clearRespawnProtection();
            ServerFeedback.tell(actor.onlinePlayer(), Component.translatable("combattoggle.msg.respawn_protection_forfeited"));
        }
        if (aData.isArenaGraceActive(nowTick)) {
            aData.clearArenaGrace();
            ServerFeedback.tell(actor.onlinePlayer(), Component.translatable("combattoggle.msg.arena_grace_forfeited"));
        }

        if (ServerRules.get().tagOnAttemptedHit) {
            commitEngagement(actor.onlinePlayer(), victim.onlinePlayer(), aData, vData, decision, nowTick, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) return;
        LivingEntity victimEntity = event.getEntity();
        if (!(victimEntity.level instanceof ServerLevel sl)) return;

        // Cancel pending warm-up on any real landed damage.
        if (ServerRules.get().toggleWarmupTicks > 0) {
            cancelWarmupOnDamage(victimEntity, event.getSource(), sl);
        }

        CombatDecision decision = CombatPolicyService.evaluateDamage(victimEntity, event.getSource());
        if (decision.isDeferred()) return;

        DamageAttribution.AttributedActor actor = DamageAttribution.resolveAttacker(event.getSource(), sl);
        DamageAttribution.AttributedVictim victim = DamageAttribution.resolveVictim(victimEntity);

        if (decision.isDenied()) {
            event.setCanceled(true);
            reportBlocked(actor.onlinePlayer(), victim.onlinePlayer(), victimEntity, decision);
            return;
        }

        if (actor.onlinePlayer() == null || victim.onlinePlayer() == null) return;
        CombatToggleData aData = CombatToggleData.getOrNull(actor.onlinePlayer());
        CombatToggleData vData = CombatToggleData.getOrNull(victim.onlinePlayer());
        if (aData == null || vData == null) return;

        long nowTick = GameClock.now(sl);
        if (CombatToggle.LOGGER.isDebugEnabled()) {
            CombatToggle.LOGGER.debug("PvP hurt committed: {} -> {} (arenaForced={}, direct={})",
                    actor.onlinePlayer().getScoreboardName(), victim.onlinePlayer().getScoreboardName(),
                    decision.arenaForcedEngagement(), !decision.indirect());
        }

        commitEngagement(actor.onlinePlayer(), victim.onlinePlayer(), aData, vData, decision, nowTick, true);
    }

    private static void commitEngagement(ServerPlayer attacker, ServerPlayer victim,
                                         CombatToggleData aData, CombatToggleData vData,
                                         CombatDecision decision, long nowTick, boolean applyCooldown) {
        ServerRules.Rules rules = ServerRules.get();

        boolean attackerWasTagged = aData.isTagged(nowTick);
        boolean victimWasTagged = vData.isTagged(nowTick);

        long attackerRemaining = decision.tagAttacker()
                ? ToggleService.applyPvpTag(attacker, aData, nowTick, true, victim, decision.arenaForcedEngagement())
                : 0L;
        long victimRemaining = decision.tagVictim()
                ? ToggleService.applyPvpTag(victim, vData, nowTick, false, attacker, decision.arenaForcedEngagement())
                : 0L;

        if (!attackerWasTagged && attackerRemaining > 0) {
            ServerFeedback.tell(attacker, Component.translatable("combattoggle.msg.combat_tagged",
                    TextHelper.secondsCeil(attackerRemaining)));
        }
        if (decision.tagVictim() && !victimWasTagged && victimRemaining > 0) {
            ServerFeedback.tell(victim, Component.translatable("combattoggle.msg.combat_tagged",
                    TextHelper.secondsCeil(victimRemaining)));
        }

        if (applyCooldown && rules.cooldownTriggersOnPvp) {
            aData.setLastPvpTick(nowTick);
            if (decision.tagVictim() && rules.cooldownAppliesToVictim) {
                vData.setLastPvpTick(nowTick);
            }
        }

        // Forced arena engagements NEVER permanently flip a Peace player's saved preference to Combat!
        if (rules.forceCombatWhileTagged && !decision.arenaForcedEngagement()) {
            if (aData.isTagged(nowTick) && !aData.isTaggedInArenaOnly()) {
                ToggleService.forceCombatIfNeeded(attacker, aData, nowTick);
            }
            if (decision.tagVictim() && vData.isTagged(nowTick) && !vData.isTaggedInArenaOnly()) {
                ToggleService.forceCombatIfNeeded(victim, vData, nowTick);
            }
        }

        ToggleService.sendSync(attacker);
        ToggleService.sendSync(victim);
    }

    // ----- shared helpers for ProjectileGate, ExplosionGate, and CombatLogBody

    static boolean isPvpAllowed(ServerPlayer attacker, ServerPlayer victim) {
        CombatDecision decision = CombatPolicyService.evaluatePlayers(attacker, victim, true, null, null);
        return !decision.isDenied();
    }

    static CombatDecision evaluateExternal(ServerPlayer attacker, ServerPlayer victim,
                                           @Nullable DamageAttribution.LaunchOrigin launchOrigin) {
        return CombatPolicyService.evaluatePlayers(attacker, victim, true, null, launchOrigin);
    }

    static void reportExternalBlock(ServerPlayer attacker, @Nullable ServerPlayer victim,
                                    Entity directVictim, CombatDecision decision) {
        if (decision == null || !decision.isDenied()) return;
        reportBlocked(attacker, victim, directVictim == null ? victim : directVictim, decision);
    }

    static @Nullable ServerPlayer resolveAttacker(DamageSource src) {
        return DamageAttribution.resolveAttacker(src, null).onlinePlayer();
    }

    static @Nullable ServerPlayer resolveProtectedOwner(Entity victimEntity) {
        return DamageAttribution.resolveVictim(victimEntity).onlinePlayer();
    }

    static void reportBlocked(@Nullable ServerPlayer attacker, @Nullable ServerPlayer victim,
                              Entity directVictim, CombatDecision decision) {
        if (attacker == null) return;
        PvpBlockedEvent.Reason legacyReason = (victim == null && decision.indirect() && decision.reason() == DenialReason.VICTIM_PEACE)
                ? PvpBlockedEvent.Reason.OFFLINE_OWNER_PROTECTED
                : PvpBlockedEvent.Reason.fromDenial(decision.reason());
        MinecraftForge.EVENT_BUS.post(new PvpBlockedEvent(
                attacker, victim, directVictim == null ? victim : directVictim,
                legacyReason, decision.reason(), decision));

        if (BLOCKED_MSG.tryAcquire(attacker.getUUID())) {
            ServerFeedback.tell(attacker, attackerMessage(victim, directVictim, decision));
        }

        if (victim != null && ServerRules.get().notifyVictimOnBlockedPvp && VICTIM_MSG.tryAcquire(victim.getUUID())) {
            ServerFeedback.tell(victim, Component.translatable("combattoggle.msg.pvp_blocked_victim_notice",
                    attacker.getScoreboardName()));
        }
    }

    private static Component attackerMessage(@Nullable ServerPlayer victim, Entity directVictim, CombatDecision decision) {
        String victimName = victim != null ? victim.getScoreboardName() : "an offline player";
        boolean directHit = victim != null && (directVictim == null || directVictim == victim);
        DenialReason reason = decision.reason();
        if (victim == null && decision.indirect() && reason == DenialReason.VICTIM_PEACE) {
            return Component.translatable("combattoggle.msg.pvp_blocked_offline_owner");
        }
        return switch (reason) {
            case RESPAWN_PROTECTION -> Component.translatable("combattoggle.msg.pvp_blocked_respawn_protected", victimName);
            case SPAWN_SAFE_ZONE -> Component.translatable("combattoggle.msg.pvp_blocked_spawn_safe");
            case SAFE_REGION -> Component.translatable("combattoggle.msg.pvp_blocked_region");
            case ARENA_CROSS_BORDER -> Component.translatable("combattoggle.msg.pvp_blocked_arena_border");
            case ARENA_ONLY_WORLD -> Component.translatable("combattoggle.msg.pvp_blocked_arena_only");
            case ARENA_GROUP_DENIED -> Component.translatable("combattoggle.msg.pvp_blocked_arena_group",
                    decision.relevantRegionName() != null ? decision.relevantRegionName() : "arena");
            case ARENA_ENTRY_GRACE -> Component.translatable("combattoggle.msg.pvp_blocked_arena_grace", victimName);
            case FRIENDLY_FIRE_DISABLED -> Component.translatable("combattoggle.msg.pvp_blocked_friendly_fire");
            case BLOCKED_DAMAGE_TYPE -> Component.translatable("combattoggle.msg.pvp_blocked_damage_type");
            case VANILLA_PVP_DISABLED -> Component.translatable("combattoggle.msg.pvp_blocked_vanilla_disabled");
            case ATTACKER_PEACE -> Component.translatable("combattoggle.msg.pvp_blocked_self_peace");
            case BOTH_PEACE -> Component.translatable("combattoggle.msg.pvp_blocked_both_peace", victimName);
            case VICTIM_PEACE, NONE -> directHit
                    ? Component.translatable("combattoggle.msg.pvp_blocked_target_peace", victimName)
                    : Component.translatable("combattoggle.msg.pvp_blocked_pet", victimName);
        };
    }

    private static void cancelWarmupOnDamage(LivingEntity victimEntity, DamageSource src, ServerLevel sl) {
        if (victimEntity instanceof ServerPlayer sp && DamageAttribution.isRealPlayer(sp)) {
            CombatToggleData d = CombatToggleData.getOrNull(sp);
            if (d != null && d.hasPendingMode()) {
                ToggleService.cancelPendingMode(sp, d, "combattoggle.msg.warmup_cancelled_damage");
            }
        }
        ServerPlayer attacker = DamageAttribution.resolveAttacker(src, sl).onlinePlayer();
        if (attacker != null) {
            CombatToggleData d = CombatToggleData.getOrNull(attacker);
            if (d != null && d.hasPendingMode()) {
                ToggleService.cancelPendingMode(attacker, d, "combattoggle.msg.warmup_cancelled_damage");
            }
        }
    }
}
