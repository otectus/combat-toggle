package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.RegionInfo;
import com.runecraft.combattoggle.api.RegionPolicy;
import com.runecraft.combattoggle.api.events.CombatRegionChangedEvent;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import com.runecraft.combattoggle.util.TextUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Tracks online players' current PvP region / spawn-safe transitions, handles entry/exit feedback,
 * debounced arena entry grace, optional tagged arena-exit guards, and immediate HUD sync.
 *
 * <p>Runs zero per-tick work when no regions and no {@code spawnSafeRadius} are configured.
 */
public final class RegionTracker {

    private static final long NOTICE_DEBOUNCE_TICKS = 40L;
    private static final long EXIT_BLOCK_MSG_DEBOUNCE_TICKS = 60L;

    private static final class PlayerZoneState {
        @Nullable String regionId;
        @Nullable String regionDisplayName;
        @Nullable RegionPolicy regionPolicy;
        boolean inSpawnSafe;
        EffectiveModeResult.OverrideKind lastOverrideKind = EffectiveModeResult.OverrideKind.NONE;
        long lastNoticeTick = Long.MIN_VALUE;
        long lastExitBlockMsgTick = Long.MIN_VALUE;
        // Safe inside-arena anchor for optional exitRestrictedWhileTagged
        @Nullable String guardedArenaId;
        @Nullable ResourceKey<Level> guardedDimension;
        double safeX, safeY, safeZ;
    }

    private static final Map<UUID, PlayerZoneState> STATES = new HashMap<>();

    private RegionTracker() {}

    public static void forget(UUID playerId) {
        STATES.remove(playerId);
    }

    public static void clearAll() {
        STATES.clear();
    }

    /** Clears arena exit-guard anchor (e.g. on death, respawn, admin bypass, or tag expiry). */
    public static void clearExitGuardAnchor(UUID playerId) {
        PlayerZoneState state = STATES.get(playerId);
        if (state != null) {
            state.guardedArenaId = null;
            state.guardedDimension = null;
        }
    }

    /** Seeds initial zone state quietly on login/respawn without spamming enter notices. */
    public static void seedPlayer(ServerPlayer player) {
        PlayerZoneState st = STATES.computeIfAbsent(player.getUUID(), id -> new PlayerZoneState());
        ServerLevel level = player.serverLevel();
        RegionBounds region = RegionManager.regionAt(level, player.getX(), player.getY(), player.getZ());
        EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(player);

        st.regionId = region != null ? region.id() : null;
        st.regionDisplayName = region != null ? region.displayName() : null;
        st.regionPolicy = region != null ? region.policy() : null;
        st.inSpawnSafe = RegionManager.isInSpawnSafe(level, player.getX(), player.getZ());
        st.lastOverrideKind = eff.overrideKind();

        if (region != null && region.policy() == RegionPolicy.FORCE_COMBAT && region.exitRestrictedWhileTagged()) {
            st.guardedArenaId = region.id();
            st.guardedDimension = level.dimension();
            st.safeX = player.getX();
            st.safeY = player.getY();
            st.safeZ = player.getZ();
        } else {
            st.guardedArenaId = null;
            st.guardedDimension = null;
        }
    }

    /**
     * Re-evaluates all online players in {@code level} immediately after a region mutation or config
     * reload, without loading any chunks.
     */
    public static void reevaluateDimension(ServerLevel level) {
        long nowTick = GameClock.now(level.getServer());
        for (ServerPlayer player : level.players()) {
            checkPlayer(player, nowTick, false);
        }
    }

    /** Re-evaluates all online players across all dimensions. */
    public static void reevaluateAll(MinecraftServer server) {
        long nowTick = GameClock.now(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            checkPlayer(player, nowTick, false);
        }
    }

    /**
     * Periodic movement check for all online players. Short-circuits immediately when neither
     * regions nor {@code spawnSafeRadius} are configured.
     */
    public static void tick(MinecraftServer server, long nowTick) {
        ServerSettings settings = CTConfig.server();
        if (!RegionManager.anyRegionsDefined() && settings.spawnSafeRadius() <= 0) return;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            checkPlayer(player, nowTick, true);
        }
    }

    private static void checkPlayer(ServerPlayer player, long nowTick, boolean allowExitGuardPullback) {
        if (!player.isAlive() || player.isRemoved()) return;

        ServerLevel level = player.serverLevel();
        ServerSettings settings = CTConfig.server();
        PlayerZoneState st = STATES.computeIfAbsent(player.getUUID(), id -> new PlayerZoneState());
        CombatToggleData data = CombatToggleData.find(player).orElse(null);
        if (data == null) return;

        RegionBounds nowRegion = RegionManager.regionAt(level, player.getX(), player.getY(), player.getZ());
        boolean nowSpawnSafe = RegionManager.isInSpawnSafe(level, player.getX(), player.getZ());
        String nowId = nowRegion != null ? nowRegion.id() : null;

        // Optional arena exit restriction while tagged (only if still inside same dimension, alive,
        // non-creative/spectator, non-bypass staff, and previously anchored inside that exit-guarded arena).
        if (allowExitGuardPullback
                && st.guardedArenaId != null
                && !Objects.equals(st.guardedArenaId, nowId)
                && level.dimension().equals(st.guardedDimension)
                && data.isTagged(nowTick)
                && !player.isCreative()
                && !player.isSpectator()
                && !Permissions.checkAdmin(player.createCommandSourceStack(), Permissions.ADMIN_BYPASS)) {
            RegionBounds arena = RegionManager.byId(level, st.guardedArenaId);
            if (arena != null && arena.policy() == RegionPolicy.FORCE_COMBAT && arena.exitRestrictedWhileTagged()) {
                // Bounded pull-back to last known valid inside-arena coordinates
                if (arena.contains(st.safeX, st.safeY, st.safeZ)) {
                    player.teleportTo(st.safeX, st.safeY, st.safeZ);
                    if ((nowTick - st.lastExitBlockMsgTick) >= EXIT_BLOCK_MSG_DEBOUNCE_TICKS) {
                        st.lastExitBlockMsgTick = nowTick;
                        ServerFeedback.tell(player, Component.translatable(
                                "combattoggle.msg.arena_exit_blocked",
                                arena.displayName(),
                                TextUtil.formatRemaining(data.getCombatTagRemainingMs(nowTick))));
                    }
                    return;
                }
            } else {
                st.guardedArenaId = null;
                st.guardedDimension = null;
            }
        }

        // Update safe inside-arena anchor while standing inside an exit-restricted arena
        if (nowRegion != null && nowRegion.policy() == RegionPolicy.FORCE_COMBAT && nowRegion.exitRestrictedWhileTagged()) {
            st.guardedArenaId = nowRegion.id();
            st.guardedDimension = level.dimension();
            st.safeX = player.getX();
            st.safeY = player.getY();
            st.safeZ = player.getZ();
        } else if (!data.isTagged(nowTick) || nowRegion == null || !Objects.equals(st.guardedArenaId, nowId)) {
            st.guardedArenaId = null;
            st.guardedDimension = null;
        }

        EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(player);
        boolean regionChanged = !Objects.equals(st.regionId, nowId)
                || st.inSpawnSafe != nowSpawnSafe
                || st.lastOverrideKind != eff.overrideKind();
        if (!regionChanged) return;

        String prevId = st.regionId;
        String prevName = st.regionDisplayName;
        RegionPolicy prevPolicy = st.regionPolicy;
        EffectiveModeResult.OverrideKind prevKind = st.lastOverrideKind;

        RegionInfo prevInfo = prevId != null ? toInfoOrNull(level, prevId) : null;
        RegionInfo currInfo = nowRegion != null ? nowRegion.toInfo(level.dimension().location().toString()) : null;

        st.regionId = nowId;
        st.regionDisplayName = nowRegion != null ? nowRegion.displayName() : null;
        st.regionPolicy = nowRegion != null ? nowRegion.policy() : null;
        st.inSpawnSafe = nowSpawnSafe;
        st.lastOverrideKind = eff.overrideKind();

        // Grant debounced entry grace when entering a FORCE_COMBAT arena
        boolean grantedGrace = false;
        if (eff.overrideKind() == EffectiveModeResult.OverrideKind.COMBAT_ARENA
                && prevKind != EffectiveModeResult.OverrideKind.COMBAT_ARENA
                && settings.arenaEntryGraceSeconds() > 0) {
            grantedGrace = data.tryGrantArenaGrace(nowTick,
                    settings.arenaEntryGraceTicks(),
                    settings.arenaEntryGraceCooldownTicks());
            if (grantedGrace) {
                CombatStateService.watchPlayer(player);
            }
        } else if (eff.overrideKind() != EffectiveModeResult.OverrideKind.COMBAT_ARENA && data.isArenaGraceActive(nowTick)) {
            data.clearArenaGrace();
        }

        // Entering a hard safe zone immediately calls off nearby owned pets pursuing targets
        if (eff.overrideKind() == EffectiveModeResult.OverrideKind.SAFE_REGION
                || eff.overrideKind() == EffectiveModeResult.OverrideKind.SPAWN_SAFE) {
            PetAggressionService.clearDisallowedTargetsNear(player);
        }

        // Notify player (debounced against 1-block border jitter)
        if ((nowTick - st.lastNoticeTick) >= NOTICE_DEBOUNCE_TICKS) {
            st.lastNoticeTick = nowTick;
            notifyTransition(player, eff, prevKind, prevName, prevPolicy, grantedGrace, settings.arenaEntryGraceSeconds());
        }

        MinecraftForge.EVENT_BUS.post(new CombatRegionChangedEvent(player, prevInfo, currInfo, eff.effectiveCombat()));
        CombatStateService.sync(player);
    }

    private static void notifyTransition(ServerPlayer player,
                                         EffectiveModeResult eff,
                                         EffectiveModeResult.OverrideKind prevKind,
                                         @Nullable String prevName,
                                         @Nullable RegionPolicy prevPolicy,
                                         boolean grantedGrace,
                                         int graceSeconds) {
        switch (eff.overrideKind()) {
            case COMBAT_ARENA -> {
                String label = eff.label() != null ? eff.label() : "Arena";
                if (grantedGrace) {
                    ServerFeedback.tell(player, Component.translatable(
                            "combattoggle.msg.region_enter_combat_grace", label, graceSeconds));
                } else {
                    ServerFeedback.tell(player, Component.translatable(
                            "combattoggle.msg.region_enter_combat", label));
                }
            }
            case SAFE_REGION -> {
                String label = eff.label() != null ? eff.label() : "Safe Zone";
                ServerFeedback.tell(player, Component.translatable("combattoggle.msg.region_enter_peace", label));
            }
            case SPAWN_SAFE -> {
                ServerFeedback.tell(player, Component.translatable("combattoggle.msg.region_enter_spawn_safe"));
            }
            case OPTIONAL_ARENA -> {
                String label = eff.label() != null ? eff.label() : "Arena";
                ServerFeedback.tell(player, Component.translatable(
                        "combattoggle.msg.region_enter_optional", label, TextUtil.modeName(eff.effectiveCombat())));
            }
            default -> {
                if (prevKind == EffectiveModeResult.OverrideKind.COMBAT_ARENA
                        || prevKind == EffectiveModeResult.OverrideKind.SAFE_REGION
                        || prevKind == EffectiveModeResult.OverrideKind.SPAWN_SAFE
                        || prevKind == EffectiveModeResult.OverrideKind.OPTIONAL_ARENA) {
                    String leftLabel = prevName != null ? prevName
                            : (prevKind == EffectiveModeResult.OverrideKind.SPAWN_SAFE ? "Spawn" : "region");
                    ServerFeedback.tell(player, Component.translatable(
                            "combattoggle.msg.region_leave_restored",
                            leftLabel,
                            TextUtil.modeName(eff.effectiveCombat())));
                }
            }
        }
    }

    private static @Nullable RegionInfo toInfoOrNull(ServerLevel level, String id) {
        RegionBounds r = RegionManager.byId(level, id);
        return r != null ? r.toInfo(level.dimension().location().toString()) : null;
    }
}
