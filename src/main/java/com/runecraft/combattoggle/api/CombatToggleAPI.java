package com.runecraft.combattoggle.api;

import com.runecraft.combattoggle.api.events.CombatToggleStateChangeEvent;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.policy.CooldownState;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.PolicySettings;
import com.runecraft.combattoggle.policy.PvpPolicy;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.ClientModPresence;
import com.runecraft.combattoggle.server.CombatMetrics;
import com.runecraft.combattoggle.server.CombatPolicyService;
import com.runecraft.combattoggle.server.CombatStateService;
import com.runecraft.combattoggle.server.DamageAttribution;
import com.runecraft.combattoggle.server.Permissions;
import com.runecraft.combattoggle.server.group.GroupService;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The public integration surface for other mods.
 *
 * <p>All 2.0.0 methods remain binary- and source-compatible. 2.1.0 extends the read-only query
 * surface with authoritative {@link CombatDecision} evaluation, preferred-vs-effective mode
 * inspection, region/group lookups, and self-toggle policy queries.
 *
 * <p><b>Threading:</b> server thread only.
 */
public final class CombatToggleAPI {

    private CombatToggleAPI() {}

    private static long nowTick(ServerPlayer player) {
        return GameClock.now(player);
    }

    private static PolicySettings policy() {
        return CTConfig.server().policy();
    }

    // --------------------------------------------------------- preferred & effective mode

    /** True if the player's saved preferred mode is Combat. */
    public static boolean isInCombatMode(ServerPlayer player) {
        return CombatToggleData.get(player).isEnabled();
    }

    /** True if the player's saved preferred mode is Peace. */
    public static boolean isInPeaceMode(ServerPlayer player) {
        return !isInCombatMode(player);
    }

    /** True if the player's effective mode at their current location/group is Combat. */
    public static boolean isEffectivelyInCombat(ServerPlayer player) {
        return CombatPolicyService.effectiveModeFor(player).effectiveCombat();
    }

    /** Full effective-mode breakdown (preferred vs effective, override kind, region/group label). */
    public static EffectiveModeResult getEffectiveMode(ServerPlayer player) {
        return CombatPolicyService.effectiveModeFor(player);
    }

    /** True if the player is currently permitted to toggle their own mode under server policy/permissions. */
    public static boolean canSelfToggle(ServerPlayer player) {
        return Permissions.canSelfToggle(player);
    }

    /**
     * Player-initiated toggle request routed through the same policy, permission, rate-limit,
     * warm-up, tag, and cooldown checks as {@code /ct} and the keybind.
     */
    public static ModeChangeResult requestPlayerToggle(ServerPlayer player) {
        return CombatStateService.requestSelfToggle(player);
    }

    /** Administrative/mod mode change subject to tag and cooldown guards and cancellable event. */
    public static ModeChangeResult setCombatMode(ServerPlayer player, boolean combat) {
        return CombatStateService.requestModeChange(player, combat,
                CombatToggleStateChangeEvent.Reason.ADMIN_SET,
                CombatStateService.ChangeOptions.adminSet(false, policy(), true, "API"));
    }

    /** Administrative/mod mode change that skips tag and cooldown guards (still event-cancellable). */
    public static ModeChangeResult forceCombatMode(ServerPlayer player, boolean combat) {
        return CombatStateService.requestModeChange(player, combat,
                CombatToggleStateChangeEvent.Reason.ADMIN_SET,
                CombatStateService.ChangeOptions.adminSet(true, policy(), true, "API"));
    }

    // ------------------------------------------------------------------ tags

    public static boolean isCombatTagged(ServerPlayer player) {
        return CombatToggleData.get(player).isTagged(nowTick(player));
    }

    public static long getCombatTagRemainingMs(ServerPlayer player) {
        return CombatToggleData.get(player).getCombatTagRemainingMs(nowTick(player));
    }

    public static long getCombatTagRemainingTicks(ServerPlayer player) {
        return CombatToggleData.get(player).getCombatTagRemainingTicks(nowTick(player));
    }

    public static TagChangeResult applyCombatTag(ServerPlayer player, long durationTicks) {
        return CombatStateService.applyOrExtendTag(player, durationTicks);
    }

    public static boolean clearCombatTag(ServerPlayer player) {
        return CombatStateService.clearTag(player);
    }

    public static boolean isRespawnProtected(ServerPlayer player) {
        return CombatToggleData.get(player).isRespawnProtected(nowTick(player));
    }

    // -------------------------------------------------------------- cooldown

    public static boolean isCooldownActive(ServerPlayer player, ToggleDirection direction) {
        CooldownState state = CombatToggleData.get(player).resolveCooldown(nowTick(player), policy());
        return state.blocks(policy().cooldownScope(), direction);
    }

    public static boolean isCooldownBlockingNextToggle(ServerPlayer player) {
        return isCooldownActive(player, ToggleDirection.nextFor(isInCombatMode(player)));
    }

    public static long getCooldownRemainingMs(ServerPlayer player) {
        return CombatToggleData.get(player).resolveCooldown(nowTick(player), policy()).dominantRemainingMs();
    }

    public static CooldownSource getDominantCooldownSource(ServerPlayer player) {
        return CombatToggleData.get(player).resolveCooldown(nowTick(player), policy()).dominantSource();
    }

    public static void resetCooldown(ServerPlayer player) {
        CombatStateService.resetCooldown(player);
    }

    // ----------------------------------------------------- authoritative PvP decisions

    /**
     * Full side-effect-free authoritative PvP decision between two players, including vanilla PvP,
     * damage-type denylist, dimension, spawn safety, regions/arenas, groups/friendly fire, mutual
     * consent, and respawn protection.
     */
    public static CombatDecision evaluatePvp(ServerPlayer attacker, ServerPlayer victim, @Nullable DamageSource source) {
        return CombatPolicyService.evaluatePlayers(attacker, victim, source);
    }

    /** Full side-effect-free decision for an arbitrary living victim (player or protected pet/mount). */
    public static CombatDecision evaluateDamage(ServerLevel level, LivingEntity victim, DamageSource source) {
        return CombatPolicyService.evaluateDamage(level, victim, source);
    }

    /** Narrow mode-only check preserved for 2.0.0 compatibility. */
    public static boolean isModePvpAllowed(ServerPlayer attacker, ServerPlayer victim) {
        return PvpPolicy.isAllowed(
                isEffectivelyInCombat(attacker),
                isEffectivelyInCombat(victim),
                policy().requireBothCombatEnabled());
    }

    /** Evaluates whether a specific hit is permitted under the authoritative policy engine. */
    public static boolean isPvpAllowed(ServerPlayer attacker, ServerPlayer victim, @Nullable DamageSource source) {
        CombatDecision decision = evaluatePvp(attacker, victim, source);
        return !decision.isDenied();
    }

    public static DamageAttribution.Attribution resolveAttacker(ServerPlayer victim, DamageSource source) {
        return DamageAttribution.resolve(victim.server, source);
    }

    // ------------------------------------------------------- regions, groups & client presence

    public static Optional<RegionInfo> getRegionAt(ServerLevel level, double x, double y, double z) {
        RegionBounds r = RegionManager.regionAt(level, x, y, z);
        return r == null ? Optional.empty() : Optional.of(r.toInfo(level.dimension().location().toString()));
    }

    public static List<RegionInfo> listRegions(ServerLevel level) {
        String dim = level.dimension().location().toString();
        return RegionManager.list(level).stream().map(r -> r.toInfo(dim)).toList();
    }

    public static List<GroupInfo> getPlayerGroups(ServerPlayer player) {
        return GroupService.resolveGroups(player);
    }

    public static boolean hasClientMod(ServerPlayer player) {
        return ClientModPresence.hasClientMod(player);
    }

    public static Map<String, Long> getMetrics() {
        return CombatMetrics.snapshot();
    }
}
