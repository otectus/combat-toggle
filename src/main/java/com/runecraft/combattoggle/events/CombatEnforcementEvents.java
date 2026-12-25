package com.runecraft.combattoggle.events;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.DenialReason;
import com.runecraft.combattoggle.api.events.PvpBlockedEvent;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.server.CombatMetrics;
import com.runecraft.combattoggle.server.CombatPolicyService;
import com.runecraft.combattoggle.server.CombatStateService;
import com.runecraft.combattoggle.server.DamageAttribution;
import com.runecraft.combattoggle.server.PetAggressionService;
import com.runecraft.combattoggle.server.ServerFeedback;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Primary PvP damage enforcement on NeoForge 1.21.1 wired to {@link CombatPolicyService}:
 *
 * <ul>
 *   <li>{@link LivingIncomingDamageEvent} at {@code HIGH}: primary refusal before knockback,
 *       hurt animation, or advancements. Honors vanilla/upstream cancellations.</li>
 *   <li>{@link LivingIncomingDamageEvent} at {@code LOWEST} (non-canceled only): forfeits
 *       attacker's respawn protection &amp; arena entry grace, and applies attempt tags when
 *       {@code tagOnAttemptedHit=true}.</li>
 *   <li>{@link LivingDamageEvent.Pre} at {@code LOWEST}: defense-in-depth zeroing for any custom
 *       damage path that reached damage calculation.</li>
 *   <li>{@link LivingDamageEvent.Post} at {@code LOWEST}: skips non-positive final damage, cancels
 *       pending toggle warm-ups, and commits PvP tag/cooldown/force-combat once.</li>
 * </ul>
 */
@EventBusSubscriber(modid = MODID)
public final class CombatEnforcementEvents {

    private static final long FEEDBACK_THROTTLE_TICKS = 100L;

    private static final Map<UUID, long[]> lastFeedbackTick = new HashMap<>();
    private static final Map<UUID, Long> lastVictimNoticeTick = new HashMap<>();

    private CombatEnforcementEvents() {}

    public static void clearFeedbackEntry(UUID playerId) {
        lastFeedbackTick.remove(playerId);
        lastVictimNoticeTick.remove(playerId);
    }

    public static void clearAllFeedback() {
        lastFeedbackTick.clear();
        lastVictimNoticeTick.clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamageRefusal(LivingIncomingDamageEvent event) {
        LivingEntity victimEntity = event.getEntity();
        if (!(victimEntity.level() instanceof ServerLevel level)) return;

        ServerSettings settings = CTConfig.server();
        DamageAttribution.Attribution victimAttr = DamageAttribution.resolveProtectedVictim(
                level.getServer(), victimEntity, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
        if (!victimAttr.isPlayer()) return;

        DamageAttribution.Attribution attackerAttr = DamageAttribution.resolve(level.getServer(), event.getSource());
        boolean indirect = !(victimEntity instanceof ServerPlayer);
        CombatDecision decision = CombatPolicyService.evaluateAttributed(
                level.getServer(), level, attackerAttr, victimAttr, victimEntity, indirect, event.getSource());

        if (decision.isDenied()) {
            event.setCanceled(true);
            clearOwnedMobAggro(event.getSource(), victimAttr.playerId());
            reportDenied(attackerAttr.online(), victimAttr.online(), victimEntity, decision, event.getSource());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamageAuthorized(LivingIncomingDamageEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) return;
        LivingEntity victimEntity = event.getEntity();
        if (!(victimEntity.level() instanceof ServerLevel level)) return;

        ServerSettings settings = CTConfig.server();
        DamageAttribution.Attribution victimAttr = DamageAttribution.resolveProtectedVictim(
                level.getServer(), victimEntity, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
        if (!victimAttr.isPlayer()) return;

        DamageAttribution.Attribution attackerAttr = DamageAttribution.resolve(level.getServer(), event.getSource());
        boolean indirect = !(victimEntity instanceof ServerPlayer);
        CombatDecision decision = CombatPolicyService.evaluateAttributed(
                level.getServer(), level, attackerAttr, victimAttr, victimEntity, indirect, event.getSource());

        if (!decision.isAllowed()) return;

        long nowTick = GameClock.now(level.getServer());
        ServerPlayer attacker = attackerAttr.online();
        ServerPlayer victim = victimAttr.online();

        if (attacker != null) {
            CombatToggleData.find(attacker).ifPresent(aData -> {
                boolean changed = false;
                if (aData.isRespawnProtected(nowTick)) {
                    aData.clearRespawnProtection();
                    ServerFeedback.tell(attacker, Component.translatable("combattoggle.msg.respawn_protection_forfeited"));
                    changed = true;
                }
                if (aData.isArenaGraceActive(nowTick)) {
                    aData.clearArenaGrace();
                    ServerFeedback.tell(attacker, Component.translatable("combattoggle.msg.arena_grace_forfeited"));
                    changed = true;
                }
                if (changed) CombatStateService.sync(attacker);
            });
        }

        if (settings.tagOnAttemptedHit() && attacker != null) {
            CombatStateService.applyPvpInteraction(attacker, victim, decision, nowTick, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamagePre(LivingDamageEvent.Pre event) {
        if (event.getNewDamage() <= 0.0F) return;
        LivingEntity victimEntity = event.getEntity();
        if (!(victimEntity.level() instanceof ServerLevel level)) return;

        ServerSettings settings = CTConfig.server();
        DamageAttribution.Attribution victimAttr = DamageAttribution.resolveProtectedVictim(
                level.getServer(), victimEntity, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
        if (!victimAttr.isPlayer()) return;

        DamageAttribution.Attribution attackerAttr = DamageAttribution.resolve(level.getServer(), event.getSource());
        boolean indirect = !(victimEntity instanceof ServerPlayer);
        CombatDecision decision = CombatPolicyService.evaluateAttributed(
                level.getServer(), level, attackerAttr, victimAttr, victimEntity, indirect, event.getSource());

        if (decision.isDenied()) {
            event.setNewDamage(0.0F);
            clearOwnedMobAggro(event.getSource(), victimAttr.playerId());
            reportDenied(attackerAttr.online(), victimAttr.online(), victimEntity, decision, event.getSource());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamagePost(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0.0F) return;
        LivingEntity victimEntity = event.getEntity();
        if (!(victimEntity.level() instanceof ServerLevel level)) return;

        ServerSettings settings = CTConfig.server();

        if (settings.toggleWarmupTicks() > 0L) {
            cancelWarmupOnDamage(level, victimEntity, event.getSource());
        }

        DamageAttribution.Attribution victimAttr = DamageAttribution.resolveProtectedVictim(
                level.getServer(), victimEntity, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
        if (!victimAttr.isPlayer()) return;

        DamageAttribution.Attribution attackerAttr = DamageAttribution.resolve(level.getServer(), event.getSource());
        boolean indirect = !(victimEntity instanceof ServerPlayer);
        CombatDecision decision = CombatPolicyService.evaluateAttributed(
                level.getServer(), level, attackerAttr, victimAttr, victimEntity, indirect, event.getSource());

        if (!decision.isAllowed()) {
            if (!attackerAttr.isPlayer() && victimEntity instanceof ServerPlayer
                    && DamageAttribution.isDelayedCarrier(event.getSource())) {
                CombatMetrics.unattributedDelayedDamage();
            }
            return;
        }

        if (!attackerAttr.isOnline()) {
            if (attackerAttr.kind() == DamageAttribution.Kind.OFFLINE_PLAYER) {
                CombatMetrics.offlineOwnerDamage();
            }
            return;
        }

        ServerPlayer attacker = attackerAttr.online();
        ServerPlayer victim = victimAttr.online();

        CombatMetrics.pvpAllowed();
        if (CombatToggle.LOGGER.isDebugEnabled()) {
            CombatToggle.LOGGER.debug("PvP allowed: {} -> {} ({} damage, indirect={})",
                    attacker.getScoreboardName(),
                    victim != null ? victim.getScoreboardName() : victimAttr.playerId(),
                    event.getNewDamage(), indirect);
        }

        CombatStateService.applyPvpInteraction(attacker, victim, decision, GameClock.now(level.getServer()), true);
    }

    public static void reportDenied(@Nullable ServerPlayer attacker,
                                    @Nullable ServerPlayer victim,
                                    Entity directVictim,
                                    CombatDecision decision,
                                    @Nullable DamageSource source) {
        if (decision.reason() == DenialReason.BLOCKED_DAMAGE_TYPE) {
            CombatMetrics.pvpBlockedByDamageType();
        } else {
            CombatMetrics.pvpBlockedByMode();
        }

        NeoForge.EVENT_BUS.post(new PvpBlockedEvent(attacker, victim, directVictim, decision));

        if (attacker != null) {
            Component msg = denialMessage(decision, victim, source);
            sendFeedback(attacker, decision.reason(), msg);
        }

        if (victim != null && attacker != null && CTConfig.server().notifyVictimOnBlockedPvp()) {
            long nowTick = GameClock.now(victim);
            Long prev = lastVictimNoticeTick.get(victim.getUUID());
            if (prev == null || (nowTick - prev) >= FEEDBACK_THROTTLE_TICKS) {
                lastVictimNoticeTick.put(victim.getUUID(), nowTick);
                ServerFeedback.tell(victim, Component.translatable(
                        "combattoggle.msg.pvp_blocked_victim_notice", attacker.getScoreboardName()));
            }
        }
    }

    private static Component denialMessage(CombatDecision decision,
                                           @Nullable ServerPlayer victim,
                                           @Nullable DamageSource source) {
        String victimName = victim != null ? victim.getScoreboardName() : "that player";
        String regionName = decision.relevantRegionName() != null ? decision.relevantRegionName() : "this region";

        return switch (decision.reason()) {
            case VANILLA_PVP_DISABLED -> Component.translatable("combattoggle.msg.pvp_blocked_vanilla_disabled");
            case BLOCKED_DAMAGE_TYPE -> {
                ResourceKey<DamageType> blocked = CombatPolicyService.blockedDamageType(CTConfig.server(), source);
                String typeName = blocked != null ? blocked.location().toString() : "unknown";
                yield Component.translatable("combattoggle.msg.pvp_blocked_damage_type", typeName);
            }
            case SPAWN_SAFE_ZONE -> Component.translatable("combattoggle.msg.pvp_blocked_spawn_safe");
            case SAFE_REGION -> Component.translatable("combattoggle.msg.pvp_blocked_region", regionName);
            case ARENA_CROSS_BORDER -> Component.translatable("combattoggle.msg.pvp_blocked_arena_border", regionName);
            case ARENA_GROUP_DENIED -> Component.translatable("combattoggle.msg.pvp_blocked_arena_group", regionName);
            case ARENA_ENTRY_GRACE -> Component.translatable("combattoggle.msg.pvp_blocked_arena_grace", victimName);
            case ARENA_ONLY_WORLD -> Component.translatable("combattoggle.msg.pvp_blocked_arena_only");
            case FRIENDLY_FIRE_DISABLED -> Component.translatable("combattoggle.msg.pvp_blocked_friendly_fire", victimName);
            case RESPAWN_PROTECTION -> Component.translatable("combattoggle.msg.pvp_blocked_respawn_protected", victimName);
            case BOTH_PEACE -> decision.indirect()
                    ? Component.translatable("combattoggle.msg.pvp_blocked_pet", victimName)
                    : Component.translatable("combattoggle.msg.pvp_blocked_both_peace", victimName);
            case VICTIM_PEACE -> decision.indirect()
                    ? Component.translatable("combattoggle.msg.pvp_blocked_pet", victimName)
                    : Component.translatable("combattoggle.msg.pvp_blocked_target_peace", victimName);
            case ATTACKER_PEACE -> Component.translatable("combattoggle.msg.pvp_blocked_self_peace");
            case NONE -> Component.empty();
        };
    }

    private static void sendFeedback(ServerPlayer attacker, DenialReason reason, Component message) {
        if (!ServerFeedback.canReceive(attacker)) return;
        long nowTick = GameClock.now(attacker);
        long[] timestamps = lastFeedbackTick.computeIfAbsent(attacker.getUUID(),
                id -> new long[DenialReason.values().length]);
        int slot = reason.ordinal();
        long last = timestamps[slot];
        if (last != 0L && (nowTick - last) < FEEDBACK_THROTTLE_TICKS) return;
        timestamps[slot] = nowTick;
        ServerFeedback.tell(attacker, message);
    }

    private static void clearOwnedMobAggro(DamageSource source, @Nullable UUID victimOwnerId) {
        if (!CTConfig.server().suppressPetPvpTargeting()) return;
        PetAggressionService.clearMobTargetOnBlockedAttack(source.getEntity(), victimOwnerId);
        if (source.getDirectEntity() != source.getEntity()) {
            PetAggressionService.clearMobTargetOnBlockedAttack(source.getDirectEntity(), victimOwnerId);
        }
    }

    private static void cancelWarmupOnDamage(ServerLevel level, LivingEntity victimEntity, DamageSource source) {
        if (victimEntity instanceof ServerPlayer sp) {
            CombatToggleData.find(sp).ifPresent(d -> {
                if (d.hasPendingMode()) {
                    CombatStateService.cancelPendingWarmup(sp, d, "combattoggle.msg.warmup_cancelled_damage");
                }
            });
        }
        DamageAttribution.Attribution attr = DamageAttribution.resolve(level.getServer(), source);
        if (attr.isOnline()) {
            ServerPlayer attacker = attr.online();
            CombatToggleData.find(attacker).ifPresent(d -> {
                if (d.hasPendingMode()) {
                    CombatStateService.cancelPendingWarmup(attacker, d, "combattoggle.msg.warmup_cancelled_damage");
                }
            });
        }
    }
}
