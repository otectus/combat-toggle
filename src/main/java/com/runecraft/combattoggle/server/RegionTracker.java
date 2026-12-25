package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.RegionPolicy;
import com.runecraft.combattoggle.common.PerPlayerThrottle;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.TextHelper;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Tracks each online player's current PvP region so Combat Toggle can:
 * <ul>
 *   <li>warn clearly on entering a {@code FORCE_COMBAT} arena or {@code FORCE_PEACE} region;</li>
 *   <li>report policy restoration cleanly on exit without mutating saved preference;</li>
 *   <li>grant optional debounced {@code arenaEntryGraceSeconds} on arena entry;</li>
 *   <li>enforce optional bounded exit restriction for combat-tagged players leaving an
 *       exit-restricted arena (exempting admins/creative/spectators/respawn);</li>
 *   <li>sync HUD &amp; visual scoreboard teams immediately on boundary transitions.</li>
 * </ul>
 */
public final class RegionTracker {

    private RegionTracker() {}

    private static final class Tracked {
        @Nullable ResourceLocation dimension;
        @Nullable String regionId;
        @Nullable String displayName;
        @Nullable RegionPolicy policy;
        boolean exitRestricted;
        @Nullable Vec3 lastInsidePos;
        boolean lastEffectiveCombat;
    }

    private static final Map<UUID, Tracked> STATE = new HashMap<>();
    private static final PerPlayerThrottle EXIT_DENY_MSG = new PerPlayerThrottle(2500L);

    /** Called every 5 ticks from {@link CombatToggleTicker} only when regions exist (or on forced re-eval). */
    public static void tickOnlinePlayers(MinecraftServer server) {
        if (!RegionManager.anyRegionsDefined() && STATE.isEmpty()) return;
        long nowTick = GameClock.now(server);
        ServerRules.Rules rules = ServerRules.get();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            checkPlayer(player, nowTick, rules, false);
        }
    }

    /** Immediately re-evaluates all online players (called after region or config mutations). */
    public static void reevaluateAllOnline(MinecraftServer server) {
        if (server == null) return;
        long nowTick = GameClock.now(server);
        ServerRules.Rules rules = ServerRules.get();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            checkPlayer(player, nowTick, rules, true);
        }
    }

    public static void primeOnLogin(ServerPlayer player) {
        if (player == null || player.server == null) return;
        ServerLevel sl = player.getLevel();
        RegionBounds reg = RegionManager.boundsAt(sl, player.getX(), player.getY(), player.getZ());
        EffectiveModeResult eff = CombatPolicyService.effectiveMode(player);

        Tracked t = new Tracked();
        t.dimension = sl.dimension().location();
        t.regionId = reg != null ? reg.id() : null;
        t.displayName = reg != null ? reg.displayName() : null;
        t.policy = reg != null ? reg.policy() : null;
        t.exitRestricted = reg != null && reg.exitRestrictedWhileTagged();
        t.lastInsidePos = reg != null ? player.position() : null;
        t.lastEffectiveCombat = eff.effectiveCombat();
        STATE.put(player.getUUID(), t);
    }

    public static void forget(UUID playerId) {
        STATE.remove(playerId);
    }

    public static void clearAll() {
        STATE.clear();
    }

    private static void checkPlayer(ServerPlayer player, long nowTick, ServerRules.Rules rules, boolean forceSync) {
        if (player == null || !player.isAlive()) return;
        ServerLevel sl = player.getLevel();
        ResourceLocation dim = sl.dimension().location();
        RegionBounds current = RegionManager.boundsAt(sl, player.getX(), player.getY(), player.getZ());
        String currentId = current != null ? current.id() : null;

        Tracked prev = STATE.get(player.getUUID());
        if (prev == null) {
            primeOnLogin(player);
            if (forceSync) {
                EffectiveModeResult eff = CombatPolicyService.effectiveMode(player);
                TeamManager.updatePlayerTeam(player, eff.effectiveCombat());
                ToggleService.sendSync(player);
            }
            return;
        }

        // Optional bounded arena exit guard for combat-tagged players leaving an exit-restricted arena
        if (rules.taggedBlockArenaExit
                && prev.regionId != null
                && prev.exitRestricted
                && prev.policy == RegionPolicy.FORCE_COMBAT
                && dim.equals(prev.dimension)
                && !Objects.equals(prev.regionId, currentId)
                && prev.lastInsidePos != null
                && !isExemptFromExitGuard(player)) {
            CombatToggleData d = CombatToggleData.getOrNull(player);
            if (d != null && d.isTagged(nowTick)) {
                double distSq = player.position().distanceToSqr(prev.lastInsidePos);
                // Only nudge back for ordinary border crossings (< 64 blocks); never trap teleports/respawns
                if (distSq <= 64.0D * 64.0D) {
                    player.teleportTo(prev.lastInsidePos.x, prev.lastInsidePos.y, prev.lastInsidePos.z);
                    if (EXIT_DENY_MSG.tryAcquire(player.getUUID())) {
                        ServerFeedback.tell(player, Component.translatable(
                                "combattoggle.msg.arena_exit_blocked_tagged",
                                prev.displayName != null ? prev.displayName : prev.regionId,
                                TextHelper.formatRemaining(d.getCombatTagRemainingMs(nowTick))));
                    }
                    return;
                }
            }
        }

        boolean regionChanged = !Objects.equals(prev.dimension, dim) || !Objects.equals(prev.regionId, currentId);
        EffectiveModeResult eff = CombatPolicyService.effectiveMode(player);
        boolean effChanged = eff.effectiveCombat() != prev.lastEffectiveCombat;

        if (regionChanged) {
            CombatToggleData d = CombatToggleData.getOrNull(player);
            // Leaving a region
            if (prev.regionId != null && prev.policy != null && prev.policy != RegionPolicy.NORMAL) {
                if (d != null) d.clearArenaGrace();
                if (current == null || current.policy() == RegionPolicy.NORMAL) {
                    ServerFeedback.tell(player, Component.translatable(
                            "combattoggle.msg.region_left",
                            prev.displayName != null ? prev.displayName : prev.regionId,
                            TextHelper.modeName(eff.effectiveCombat())));
                }
            }

            // Entering a new region
            if (current != null) {
                switch (current.policy()) {
                    case FORCE_COMBAT -> {
                        if (eff.effectiveCombat()) {
                            ServerFeedback.tell(player, Component.translatable(
                                    "combattoggle.msg.region_enter_combat", current.displayName()));
                            if (d != null && rules.arenaEntryGraceTicks > 0) {
                                if (d.tryGrantArenaGrace(nowTick, rules.arenaEntryGraceTicks, rules.arenaEntryGraceCooldownTicks)) {
                                    CombatToggleTicker.watch(player);
                                    ServerFeedback.tell(player, Component.translatable(
                                            "combattoggle.msg.arena_grace_granted", rules.arenaEntryGraceSeconds));
                                }
                            }
                        } else {
                            ServerFeedback.tell(player, Component.translatable(
                                    "combattoggle.msg.region_enter_group_restricted", current.displayName()));
                        }
                    }
                    case FORCE_PEACE -> ServerFeedback.tell(player, Component.translatable(
                            "combattoggle.msg.region_enter_peace", current.displayName()));
                    case OPTIONAL_CONSENT -> ServerFeedback.tell(player, Component.translatable(
                            "combattoggle.msg.region_enter_optional", current.displayName()));
                    case NORMAL -> {}
                }
            }
        }

        prev.dimension = dim;
        prev.regionId = currentId;
        prev.displayName = current != null ? current.displayName() : null;
        prev.policy = current != null ? current.policy() : null;
        prev.exitRestricted = current != null && current.exitRestrictedWhileTagged();
        prev.lastInsidePos = current != null ? player.position() : null;
        prev.lastEffectiveCombat = eff.effectiveCombat();

        if (regionChanged || effChanged || forceSync) {
            TeamManager.updatePlayerTeam(player, eff.effectiveCombat());
            ToggleService.sendSync(player);
        }
    }

    private static boolean isExemptFromExitGuard(ServerPlayer player) {
        return player.isCreative() || player.isSpectator()
                || Permissions.hasBypass(player);
    }
}
