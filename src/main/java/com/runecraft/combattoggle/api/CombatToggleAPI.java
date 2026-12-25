package com.runecraft.combattoggle.api;

import com.runecraft.combattoggle.common.data.CombatToggleData;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.server.ClientModPresence;
import com.runecraft.combattoggle.server.CombatPolicyService;
import com.runecraft.combattoggle.server.Permissions;
import com.runecraft.combattoggle.server.ToggleService;
import com.runecraft.combattoggle.server.group.GroupService;
import com.runecraft.combattoggle.server.region.CombatRegion;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Public server-side API for Combat Toggle on Forge 1.19.2.
 *
 * <p>Preserves all 2.0.0 signatures verbatim and adds 2.1.0 authoritative decision, effective-mode,
 * region, group, and self-toggle permission queries. All methods must be called on the server thread.
 */
public final class CombatToggleAPI {

    private CombatToggleAPI() {}

    // ----- 2.0.0 methods (preserved verbatim)

    /** Persisted preferred mode (not local region/group override). */
    public static CombatMode getMode(ServerPlayer player) {
        return CombatMode.of(CombatToggleData.get(player).isEnabled());
    }

    /** True if the player's persisted preference is Combat. See {@link #isEffectivelyInCombat} for policy truth. */
    public static boolean isCombat(ServerPlayer player) {
        return CombatToggleData.get(player).isEnabled();
    }

    public static boolean isTagged(ServerPlayer player) {
        return CombatToggleData.get(player).isTagged(GameClock.now(player.server));
    }

    public static long getTagRemainingMs(ServerPlayer player) {
        return CombatToggleData.get(player).getCombatTagRemainingMs(GameClock.now(player.server));
    }

    public static long getCooldownRemainingMs(ServerPlayer player) {
        return CombatToggleData.get(player).getRemainingCooldownMs(GameClock.now(player.server));
    }

    public static boolean isRespawnProtected(ServerPlayer player) {
        return CombatToggleData.get(player).isRespawnProtected(GameClock.now(player.server));
    }

    public static boolean setMode(ServerPlayer player, CombatMode mode, ChangeCause cause) {
        return ToggleService.setMode(player, mode.isCombat(), cause == null ? ChangeCause.API : cause)
                .applied();
    }

    public static long applyTag(ServerPlayer player, int seconds, String actor) {
        return ToggleService.applyAdminTag(player, seconds, actor == null ? "API" : actor)
                * CombatToggleData.MS_PER_TICK;
    }

    public static void clearTag(ServerPlayer player, String actor) {
        ToggleService.clearTag(player, actor == null ? "API" : actor);
    }

    public static void resetCooldown(ServerPlayer player, String actor) {
        ToggleService.resetCooldown(player, actor == null ? "API" : actor);
    }

    public static boolean hasClientMod(ServerPlayer player) {
        return ClientModPresence.hasClientMod(player);
    }

    // ----- 2.1.0 additions (read-only policy & controlled transitions)

    /** Side-effect-free authoritative PvP policy decision between two players. */
    public static CombatDecision evaluatePvp(ServerPlayer attacker, ServerPlayer victim) {
        return CombatPolicyService.evaluatePlayers(attacker, victim, false, null, null);
    }

    /** Side-effect-free authoritative PvP policy decision for a damage event target and source. */
    public static CombatDecision evaluateDamage(Entity victim, DamageSource source) {
        return CombatPolicyService.evaluateDamage(victim, source);
    }

    /** True if the player is effectively in Combat at their current location and policy state. */
    public static boolean isEffectivelyInCombat(ServerPlayer player) {
        return CombatPolicyService.effectiveMode(player).effectiveCombat();
    }

    /** Effective mode at the player's current location (accounting for regions, spawn safe, groups). */
    public static CombatMode getEffectiveMode(ServerPlayer player) {
        return CombatMode.of(CombatPolicyService.effectiveMode(player).effectiveCombat());
    }

    /** Full effective-mode resolution including override kind and region/group label. */
    public static EffectiveModeResult getEffectiveModeDetails(ServerPlayer player) {
        return CombatPolicyService.effectiveMode(player);
    }

    /** True if the player is currently permitted to self-toggle under server access policy & permissions. */
    public static boolean canSelfToggle(ServerPlayer player) {
        return Permissions.canSelfToggle(player);
    }

    /**
     * Player-scoped mode change request that enforces {@link ToggleAccessPolicy} and permission nodes
     * identically to {@code /combat}, {@code /peace}, and the keybind.
     */
    public static ToggleService.Result requestPlayerToggle(ServerPlayer player, CombatMode mode) {
        return ToggleService.requestPlayerToggle(player, mode.isCombat(), ChangeCause.API);
    }

    /** Highest-precedence PvP region at {@code pos} in {@code level}, or null if none. */
    public static @Nullable RegionInfo getRegionAt(ServerLevel level, BlockPos pos) {
        CombatRegion r = RegionManager.regionAt(level, pos);
        return r == null ? null : r.toInfo(level.dimension().location().toString());
    }

    /** Immutable snapshot of all PvP regions defined in {@code level}, in deterministic precedence order. */
    public static List<RegionInfo> listRegions(ServerLevel level) {
        return RegionManager.listInfos(level);
    }

    /** Non-CT gameplay groups currently associated with {@code player}. */
    public static List<GroupInfo> getPlayerGroups(ServerPlayer player) {
        return GroupService.resolveGroups(player);
    }
}
