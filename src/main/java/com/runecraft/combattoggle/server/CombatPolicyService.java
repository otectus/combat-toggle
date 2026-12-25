package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.CombatVerdict;
import com.runecraft.combattoggle.api.DenialReason;
import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import com.runecraft.combattoggle.policy.CombatPolicyEngine;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.PolicySettings;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.group.GroupService;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Single authoritative server-side combat policy service for Forge 1.19.2.
 *
 * <p>Every combat hook, potion/hook/explosion gate, pet targeting check, public API query, status
 * readout, HUD sync, and {@code /combattoggle debug} command routes through this class and
 * {@link CombatPolicyEngine}.
 */
public final class CombatPolicyService {

    private CombatPolicyService() {}

    public static boolean isDimensionActive(Level level) {
        if (level == null) return true;
        var dims = ServerRules.get().enabledDimensions;
        if (dims.isEmpty()) return true;
        return dims.contains(level.dimension().location().toString().toLowerCase(Locale.ROOT));
    }

    public static boolean isDamageTypeBlocked(@Nullable DamageSource source) {
        if (source == null) return false;
        var blocked = ServerRules.get().blockedDamageTypes;
        if (blocked.isEmpty()) return false;
        String msgId = source.getMsgId();
        return msgId != null && blocked.contains(msgId.toLowerCase(Locale.ROOT));
    }

    public static boolean isInSpawnSafe(ServerLevel level, double x, double z) {
        ServerRules.Rules rules = ServerRules.get();
        if (rules.spawnSafeRadius <= 0 || level == null || level.dimension() != Level.OVERWORLD) {
            return false;
        }
        BlockPos spawn = level.getSharedSpawnPos();
        double dx = x - spawn.getX();
        double dz = z - spawn.getZ();
        return (dx * dx + dz * dz) <= rules.spawnSafeRadiusSq;
    }

    public static EffectiveModeResult effectiveMode(ServerPlayer player) {
        CombatToggleData d = CombatToggleData.getOrNull(player);
        boolean preferred = d != null && d.isEnabled();
        if (player == null || !(player.level instanceof ServerLevel sl)) {
            return new EffectiveModeResult(preferred, preferred,
                    EffectiveModeResult.OverrideKind.NONE, null, null, null);
        }
        boolean dimActive = isDimensionActive(sl);
        boolean inSpawn = isInSpawnSafe(sl, player.getX(), player.getZ());
        RegionBounds region = RegionManager.boundsAt(sl, player.getX(), player.getY(), player.getZ());
        List<GroupInfo> groups = GroupService.resolveGroups(player);
        PolicySettings settings = ServerRules.get().toPolicySettings();
        return CombatPolicyEngine.evaluatePlayerEffectiveMode(
                preferred, dimActive, inSpawn, region, groups, settings);
    }

    /** Evaluates a direct player-vs-player engagement (used by API, debug, and indirect gates). */
    public static CombatDecision evaluatePlayers(ServerPlayer attacker, ServerPlayer victim,
                                                 boolean indirect, @Nullable DamageSource source,
                                                 @Nullable DamageAttribution.LaunchOrigin launchOrigin) {
        if (attacker == null || victim == null || attacker == victim
                || !DamageAttribution.isRealPlayer(attacker) || !DamageAttribution.isRealPlayer(victim)) {
            return CombatDecision.defer(
                    attacker != null ? attacker.getUUID() : null,
                    victim != null ? victim.getUUID() : null,
                    indirect);
        }

        CombatToggleData aData = CombatToggleData.getOrNull(attacker);
        CombatToggleData vData = CombatToggleData.getOrNull(victim);
        if (aData == null || vData == null) {
            return CombatDecision.defer(attacker.getUUID(), victim.getUUID(), indirect);
        }

        ServerLevel vLevel = victim.getLevel();
        ServerLevel aLevel = attacker.getLevel();
        MinecraftServer server = vLevel.getServer();
        long nowTick = GameClock.now(server);

        boolean vanillaPvp = server == null || server.isPvpAllowed();
        boolean dimActive = isDimensionActive(vLevel);
        boolean damageBlocked = isDamageTypeBlocked(source);

        RegionBounds aReg = RegionManager.boundsAt(aLevel, attacker.getX(), attacker.getY(), attacker.getZ());
        RegionBounds vReg = RegionManager.boundsAt(vLevel, victim.getX(), victim.getY(), victim.getZ());

        boolean aInSpawn = isInSpawnSafe(aLevel, attacker.getX(), attacker.getZ());
        boolean vInSpawn = isInSpawnSafe(vLevel, victim.getX(), victim.getZ());

        RegionBounds launchReg = null;
        boolean launchInSpawn = false;
        if (launchOrigin != null && server != null) {
            ServerLevel launchLevel = findLevelById(server, launchOrigin.dimension());
            if (launchLevel != null) {
                launchReg = RegionManager.boundsAt(launchLevel, launchOrigin.x(), launchOrigin.y(), launchOrigin.z());
                launchInSpawn = isInSpawnSafe(launchLevel, launchOrigin.x(), launchOrigin.z());
            }
        }

        List<GroupInfo> aGroups = GroupService.resolveGroups(attacker);
        List<GroupInfo> vGroups = GroupService.resolveGroups(victim);

        CombatPolicyEngine.CombatContext ctx = new CombatPolicyEngine.CombatContext(
                vanillaPvp,
                dimActive,
                damageBlocked,
                attacker.getUUID(),
                victim.getUUID(),
                indirect,
                aData.isEnabled(),
                vData.isEnabled(),
                aInSpawn,
                vInSpawn,
                launchInSpawn,
                aReg,
                vReg,
                launchReg,
                aGroups,
                vGroups,
                vData.isRespawnProtected(nowTick),
                vData.isArenaGraceActive(nowTick),
                ServerRules.get().toPolicySettings()
        );
        CombatDecision decision = CombatPolicyEngine.evaluate(ctx);
        CombatMetrics.recordDecision(decision);
        return decision;
    }

    /** Evaluates any damage interaction including pets, mounts, offline owners, and projectiles. */
    public static CombatDecision evaluateDamage(Entity victimEntity, DamageSource source) {
        if (victimEntity == null || !(victimEntity.level instanceof ServerLevel sl)) {
            return CombatDecision.defer(null, null, false);
        }

        DamageAttribution.AttributedActor actor = DamageAttribution.resolveAttacker(source, sl);
        if (!actor.hasPlayerOrigin()) {
            return CombatDecision.defer(null, null, false);
        }

        DamageAttribution.AttributedVictim victim = DamageAttribution.resolveVictim(victimEntity);
        if (!victim.hasProtectedSubject()) {
            return CombatDecision.defer(actor.ownerUuid(), null, actor.indirect());
        }

        boolean indirect = actor.indirect() || victim.indirect();

        // Self-damage or hitting your own pet/mount defers to vanilla
        if (actor.ownerUuid() != null && actor.ownerUuid().equals(victim.ownerUuid())) {
            return CombatDecision.defer(actor.ownerUuid(), victim.ownerUuid(), indirect);
        }

        // Offline pet/mount owner fail-closed check (respecting dimension activation & vanilla PvP)
        if (victim.onlinePlayer() == null && victim.offlineOwnerProtected()) {
            if (!isDimensionActive(sl)) {
                return CombatDecision.defer(actor.ownerUuid(), victim.ownerUuid(), indirect);
            }
            CombatDecision d = offlineDenied(actor.ownerUuid(), victim.ownerUuid(), DenialReason.VICTIM_PEACE);
            CombatMetrics.recordDecision(d);
            return d;
        }

        // Offline attacker projectile/summon hitting an online player or pet
        if (actor.onlinePlayer() == null) {
            if (!isDimensionActive(sl)) {
                return CombatDecision.defer(actor.ownerUuid(), victim.ownerUuid(), indirect);
            }
            ServerPlayer onlineVictim = victim.onlinePlayer();
            if (onlineVictim != null) {
                EffectiveModeResult eff = effectiveMode(onlineVictim);
                boolean requireBoth = ServerRules.get().requireBoth;
                if (!eff.effectiveCombat() && requireBoth) {
                    CombatDecision d = offlineDenied(actor.ownerUuid(), onlineVictim.getUUID(), DenialReason.VICTIM_PEACE);
                    CombatMetrics.recordDecision(d);
                    return d;
                }
                if (eff.overrideKind() == EffectiveModeResult.OverrideKind.SAFE_REGION) {
                    CombatDecision d = offlineDenied(actor.ownerUuid(), onlineVictim.getUUID(), DenialReason.SAFE_REGION);
                    CombatMetrics.recordDecision(d);
                    return d;
                }
                if (eff.overrideKind() == EffectiveModeResult.OverrideKind.SPAWN_SAFE) {
                    CombatDecision d = offlineDenied(actor.ownerUuid(), onlineVictim.getUUID(), DenialReason.SPAWN_SAFE_ZONE);
                    CombatMetrics.recordDecision(d);
                    return d;
                }
                // Check launch origin safe zone / cross-border even if shooter logged out
                if (actor.launchOrigin() != null && sl.getServer() != null) {
                    ServerLevel launchLevel = findLevelById(sl.getServer(), actor.launchOrigin().dimension());
                    if (launchLevel != null) {
                        RegionBounds lReg = RegionManager.boundsAt(launchLevel,
                                actor.launchOrigin().x(), actor.launchOrigin().y(), actor.launchOrigin().z());
                        if (lReg != null && lReg.policy().isHardSafe()) {
                            CombatDecision d = offlineDenied(actor.ownerUuid(), onlineVictim.getUUID(), DenialReason.SAFE_REGION);
                            CombatMetrics.recordDecision(d);
                            return d;
                        }
                        if (!ServerRules.get().allowCrossBorderArenaPvp
                                && lReg != null && lReg.policy() == com.runecraft.combattoggle.api.RegionPolicy.FORCE_COMBAT) {
                            RegionBounds vReg = RegionManager.boundsAt(sl,
                                    onlineVictim.getX(), onlineVictim.getY(), onlineVictim.getZ());
                            if (vReg == null || !lReg.id().equals(vReg.id())) {
                                CombatDecision d = offlineDenied(actor.ownerUuid(), onlineVictim.getUUID(), DenialReason.ARENA_CROSS_BORDER);
                                CombatMetrics.recordDecision(d);
                                return d;
                            }
                        }
                    }
                }
            }
            // Offline attacker cannot consent in mutual-consent mode -> fail closed
            CombatDecision d = offlineDenied(actor.ownerUuid(), victim.ownerUuid(), DenialReason.ATTACKER_PEACE);
            CombatMetrics.recordDecision(d);
            return d;
        }

        return evaluatePlayers(actor.onlinePlayer(), victim.onlinePlayer(), indirect, source, actor.launchOrigin());
    }

    private static CombatDecision offlineDenied(@Nullable UUID attackerId, @Nullable UUID victimId, DenialReason reason) {
        return new CombatDecision(
                CombatVerdict.DENY,
                reason,
                false, false, false, false,
                null, null, null, null,
                attackerId, victimId, true,
                false, false, false);
    }

    private static @Nullable ServerLevel findLevelById(MinecraftServer server, String dimId) {
        if (dimId == null || dimId.isEmpty()) return null;
        for (ServerLevel lvl : server.getAllLevels()) {
            if (lvl.dimension().location().toString().equalsIgnoreCase(dimId)) return lvl;
        }
        return null;
    }
}
