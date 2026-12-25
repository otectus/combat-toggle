package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.policy.CombatPolicyEngine;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.group.GroupService;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Single server-side adapter translating Minecraft entities, worlds, and regions into calls to the
 * pure {@link CombatPolicyEngine}.
 *
 * <p>All enforcement listeners, indirect gates, pet targeting checks, commands, HUD sync, and public
 * API queries go through here so every subsystem agrees on the exact same decision.
 */
public final class CombatPolicyService {

    private CombatPolicyService() {}

    /** Evaluates a damage event against any living victim (player or protected pet/mount). */
    public static CombatDecision evaluateDamage(ServerLevel level, LivingEntity victimEntity, DamageSource source) {
        MinecraftServer server = level.getServer();
        ServerSettings settings = CTConfig.server();

        DamageAttribution.Attribution victimAttr = DamageAttribution.resolveProtectedVictim(
                server, victimEntity, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
        if (!victimAttr.isPlayer()) {
            return CombatDecision.defer(null, null, false);
        }

        DamageAttribution.Attribution attackerAttr = DamageAttribution.resolve(server, source);
        boolean indirect = !(victimEntity instanceof ServerPlayer);
        return evaluateAttributed(server, level, attackerAttr, victimAttr, victimEntity, indirect, source);
    }

    /** Evaluates a direct player-to-player interaction (API, potions, hooks, explosions). */
    public static CombatDecision evaluatePlayers(ServerPlayer attacker, ServerPlayer victim, @Nullable DamageSource source) {
        if (attacker == null || victim == null || attacker.server == null) {
            return CombatDecision.defer(null, null, false);
        }
        ServerLevel level = victim.serverLevel();
        DamageAttribution.Attribution aAttr = new DamageAttribution.Attribution(
                DamageAttribution.Kind.ONLINE_PLAYER, attacker.getUUID(), attacker, false, null);
        DamageAttribution.Attribution vAttr = new DamageAttribution.Attribution(
                DamageAttribution.Kind.ONLINE_PLAYER, victim.getUUID(), victim, false, null);
        return evaluateAttributed(attacker.server, level, aAttr, vAttr, victim, false, source);
    }

    /** Evaluates an already-attributed attacker/victim pair (used by pet targeting, potions, hooks, explosions). */
    public static CombatDecision evaluateAttributed(MinecraftServer server,
                                                    ServerLevel victimLevel,
                                                    DamageAttribution.Attribution attackerAttr,
                                                    DamageAttribution.Attribution victimAttr,
                                                    Entity directVictim,
                                                    boolean indirect,
                                                    @Nullable DamageSource source) {
        if (!attackerAttr.isPlayer() || !victimAttr.isPlayer()) {
            return CombatDecision.defer(attackerAttr.playerId(), victimAttr.playerId(), indirect);
        }
        if (attackerAttr.playerId().equals(victimAttr.playerId())) {
            return CombatDecision.defer(attackerAttr.playerId(), victimAttr.playerId(), indirect);
        }

        ServerSettings settings = CTConfig.server();
        long nowTick = GameClock.now(server);
        String victimDimId = victimLevel.dimension().location().toString();
        boolean dimensionActive = settings.isDimensionActive(victimDimId);
        boolean damageTypeBlocked = isDamageTypeBlocked(settings, source);

        // Preferred modes (fail-closed Peace if offline with no combat snapshot or missing capability)
        boolean attackerPreferred = attackerAttr.isOnline()
                ? CombatToggleData.find(attackerAttr.online()).map(CombatToggleData::isEnabled).orElse(false)
                : attackerAttr.snapshotCombat();
        boolean victimPreferred = victimAttr.isOnline()
                ? CombatToggleData.find(victimAttr.online()).map(CombatToggleData::isEnabled).orElse(false)
                : false;

        // Victim location is always the direct victim entity's real position (for pets/mounts, the pet's spot;
        // if victim player is online in a safe zone while pet is attacked, check BOTH pet & owner? Wait:
        // directVictim position governs the hit location; if victim is player, directVictim == victim).
        RegionBounds victimRegion = RegionManager.regionAt(victimLevel,
                directVictim.getX(), directVictim.getY(), directVictim.getZ());
        boolean victimInSpawnSafe = RegionManager.isInSpawnSafe(victimLevel,
                directVictim.getX(), directVictim.getZ());

        // Attacker location (online player's live position; for offline attacker, fall back to launch origin)
        RegionBounds attackerRegion = null;
        boolean attackerInSpawnSafe = false;
        if (attackerAttr.isOnline()) {
            ServerPlayer ap = attackerAttr.online();
            ServerLevel aLevel = ap.serverLevel();
            attackerRegion = RegionManager.regionAt(aLevel, ap.getX(), ap.getY(), ap.getZ());
            attackerInSpawnSafe = RegionManager.isInSpawnSafe(aLevel, ap.getX(), ap.getZ());
        }

        // Launch origin for delayed sources (projectiles, TNT, clouds)
        RegionBounds launchRegion = null;
        boolean launchInSpawnSafe = false;
        DamageAttribution.LaunchOrigin origin = attackerAttr.launchOrigin();
        if (origin != null) {
            ServerLevel originLevel = findLevelById(server, origin.dimensionId());
            if (originLevel != null) {
                launchRegion = RegionManager.regionAt(originLevel, origin.x(), origin.y(), origin.z());
                launchInSpawnSafe = RegionManager.isInSpawnSafe(originLevel, origin.x(), origin.z());
            }
            if (!attackerAttr.isOnline()) {
                attackerRegion = launchRegion;
                attackerInSpawnSafe = launchInSpawnSafe;
            }
        }

        // Group resolution (works for both online and offline UUIDs via ct/ftbteams; vanilla for online)
        List<GroupInfo> attackerGroups = GroupService.resolveGroups(server, attackerAttr.playerId(), attackerAttr.online());
        List<GroupInfo> victimGroups = GroupService.resolveGroups(server, victimAttr.playerId(), victimAttr.online());

        // Temporal protections on online victim
        boolean victimRespawnProtected = false;
        boolean victimArenaGrace = false;
        if (victimAttr.isOnline()) {
            CombatToggleData vData = CombatToggleData.find(victimAttr.online()).orElse(null);
            if (vData != null) {
                victimRespawnProtected = vData.isRespawnProtected(nowTick);
                victimArenaGrace = vData.isArenaGraceActive(nowTick);
            }
        }

        CombatPolicyEngine.CombatContext ctx = new CombatPolicyEngine.CombatContext(
                server.isPvpAllowed(),
                dimensionActive,
                damageTypeBlocked,
                attackerAttr.playerId(),
                victimAttr.playerId(),
                indirect,
                attackerPreferred,
                victimPreferred,
                attackerInSpawnSafe,
                victimInSpawnSafe,
                launchInSpawnSafe,
                attackerRegion,
                victimRegion,
                launchRegion,
                attackerGroups,
                victimGroups,
                victimRespawnProtected,
                victimArenaGrace,
                settings.policy());

        return CombatPolicyEngine.evaluate(ctx);
    }

    /** Computes one online player's effective mode, override kind, and label for status/HUD/API. */
    public static EffectiveModeResult effectiveModeFor(ServerPlayer player) {
        ServerSettings settings = CTConfig.server();
        boolean preferred = CombatToggleData.find(player).map(CombatToggleData::isEnabled).orElse(false);
        ServerLevel level = player.serverLevel();
        String dimId = level.dimension().location().toString();
        boolean dimActive = settings.isDimensionActive(dimId);
        boolean inSpawnSafe = RegionManager.isInSpawnSafe(level, player.getX(), player.getZ());
        RegionBounds region = RegionManager.regionAt(level, player.getX(), player.getY(), player.getZ());
        List<GroupInfo> groups = GroupService.resolveGroups(player);

        return CombatPolicyEngine.evaluatePlayerEffectiveMode(
                preferred, dimActive, inSpawnSafe, region, groups, settings.policy());
    }

    public static @Nullable ResourceKey<DamageType> blockedDamageType(ServerSettings settings, @Nullable DamageSource source) {
        if (source == null || !settings.hasDamageTypeDenylist()) return null;
        return source.typeHolder().unwrapKey()
                .filter(settings.blockedDamageTypes()::contains)
                .orElse(null);
    }

    private static boolean isDamageTypeBlocked(ServerSettings settings, @Nullable DamageSource source) {
        return blockedDamageType(settings, source) != null;
    }

    private static @Nullable ServerLevel findLevelById(MinecraftServer server, String dimId) {
        ResourceLocation rl = ResourceLocation.tryParse(dimId);
        if (rl == null) return null;
        for (ServerLevel lvl : server.getAllLevels()) {
            if (lvl.dimension().location().equals(rl)) return lvl;
        }
        return null;
    }
}
