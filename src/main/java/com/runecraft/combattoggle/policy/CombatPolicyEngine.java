package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.CombatVerdict;
import com.runecraft.combattoggle.api.DenialReason;
import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.GroupModePolicy;
import com.runecraft.combattoggle.api.GroupPolicyMode;
import com.runecraft.combattoggle.api.RegionPolicy;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Single authoritative, side-effect-free PvP policy evaluator.
 *
 * <p>No Minecraft or Forge imports. Every combat hook, indirect gate, pet target check, API query,
 * status readout, and HUD sync derives its answer from this class so Combat Toggle can never carry
 * competing PvP truths.
 *
 * <h2>Precedence order</h2>
 * <ol>
 *   <li>Vanilla server PvP disablement ({@code pvp=false}) — never overridden.</li>
 *   <li>Player attribution / self-damage check — non-PvP defers to vanilla.</li>
 *   <li>Global {@code blockedDamageTypes} denylist.</li>
 *   <li>Dimension activation ({@code enabledDimensions}) — inactive dimensions defer to vanilla.</li>
 *   <li>Hard safe zones ({@code spawnSafeRadius} and {@code FORCE_PEACE} regions) at attacker,
 *       attack launch origin, or victim — blocks in both directions including cross-border and indirect hits.</li>
 *   <li>Arena policy: same-arena boundary enforcement for {@code FORCE_COMBAT}, group admission,
 *       arena entry grace, and {@code arenaOnlyWorld} preset.</li>
 *   <li>Group friendly-fire restrictions and optional {@code GROUP_CONTROLLED} mode overlay.</li>
 *   <li>Consent policy ({@code requireBothCombatEnabled} mutual consent or asymmetric attacker-only).</li>
 *   <li>Respawn protection window.</li>
 *   <li>Authorized engagement — compute tag eligibility (ensuring forced arena hits never persist
 *       global Combat preference).</li>
 * </ol>
 */
public final class CombatPolicyEngine {

    private CombatPolicyEngine() {}

    /** Complete pure snapshot of everything needed to evaluate one PvP interaction. */
    public record CombatContext(
            boolean vanillaPvpAllowed,
            boolean dimensionActive,
            boolean damageTypeBlocked,
            @Nullable UUID attackerId,
            @Nullable UUID victimId,
            boolean indirect,
            boolean attackerPreferredCombat,
            boolean victimPreferredCombat,
            boolean attackerInSpawnSafe,
            boolean victimInSpawnSafe,
            boolean launchOriginInSpawnSafe,
            @Nullable RegionBounds attackerRegion,
            @Nullable RegionBounds victimRegion,
            @Nullable RegionBounds launchOriginRegion,
            List<GroupInfo> attackerGroups,
            List<GroupInfo> victimGroups,
            boolean victimRespawnProtected,
            boolean victimArenaEntryGraceActive,
            PolicySettings settings
    ) {
        public CombatContext {
            attackerGroups = attackerGroups == null ? List.of() : attackerGroups;
            victimGroups = victimGroups == null ? List.of() : victimGroups;
            if (settings == null) settings = PolicySettings.defaults();
        }
    }

    /** Evaluates one candidate PvP interaction with zero side effects. */
    public static CombatDecision evaluate(CombatContext ctx) {
        // 1. Attribution / non-PvP check (never interfere with PvE or self-damage)
        if (ctx.attackerId() == null || ctx.victimId() == null || ctx.attackerId().equals(ctx.victimId())) {
            return CombatDecision.defer(ctx.attackerId(), ctx.victimId(), ctx.indirect());
        }

        // 2. Vanilla server PvP disabled: honor unconditionally
        if (!ctx.vanillaPvpAllowed()) {
            return deny(ctx, DenialReason.VANILLA_PVP_DISABLED, false, false, null, null);
        }

        // 3. Global blocked damage types are authoritative
        if (ctx.damageTypeBlocked()) {
            return deny(ctx, DenialReason.BLOCKED_DAMAGE_TYPE,
                    ctx.attackerPreferredCombat(), ctx.victimPreferredCombat(), null, null);
        }

        // 4. Dimension disabled -> defer to vanilla/upstream
        if (!ctx.dimensionActive()) {
            return CombatDecision.defer(ctx.attackerId(), ctx.victimId(), ctx.indirect());
        }

        PolicySettings settings = ctx.settings();

        // 5. Hard safe zones (FORCE_PEACE regions & spawnSafeRadius) at ANY endpoint or launch origin
        RegionBounds safeRegion = firstSafeRegion(ctx.attackerRegion(), ctx.launchOriginRegion(), ctx.victimRegion());
        if (safeRegion != null) {
            return deny(ctx, DenialReason.SAFE_REGION, false, false, safeRegion, null);
        }

        if (isSpawnSafeEffective(ctx.attackerInSpawnSafe(), ctx.attackerRegion())
                || isSpawnSafeEffective(ctx.launchOriginInSpawnSafe(), ctx.launchOriginRegion())
                || isSpawnSafeEffective(ctx.victimInSpawnSafe(), ctx.victimRegion())) {
            return deny(ctx, DenialReason.SPAWN_SAFE_ZONE, false, false, null, null);
        }

        // 6. Arena policy, same-arena boundary enforcement, group admission, entry grace, arena-only world
        RegionBounds aReg = ctx.attackerRegion();
        RegionBounds vReg = ctx.victimRegion();
        RegionBounds lReg = ctx.launchOriginRegion();

        boolean aForced = aReg != null && aReg.policy() == RegionPolicy.FORCE_COMBAT;
        boolean vForced = vReg != null && vReg.policy() == RegionPolicy.FORCE_COMBAT;
        boolean lForced = lReg != null && lReg.policy() == RegionPolicy.FORCE_COMBAT;

        boolean sameForcedArena = aForced && vForced && aReg.id().equals(vReg.id())
                && (lReg == null || lReg.id().equals(aReg.id()));

        // Cross-border protection: by default, a FORCE_COMBAT arena only forces PvP against another
        // eligible participant inside the SAME arena. An attacker cannot shoot out of an arena at a
        // player outside, nor shoot into an arena from outside, nor bridge two distinct arenas.
        if (!settings.allowCrossBorderArenaPvp()) {
            if ((aForced || vForced || lForced) && !sameForcedArena) {
                RegionBounds ref = aForced ? aReg : (vForced ? vReg : lReg);
                return deny(ctx, DenialReason.ARENA_CROSS_BORDER,
                        ctx.attackerPreferredCombat(), ctx.victimPreferredCombat(), ref, null);
            }
        }

        // Optional group admission check on any involved arena (FORCE_COMBAT or OPTIONAL_CONSENT)
        RegionBounds groupDeniedArena = findGroupDeniedArena(aReg, vReg, lReg, ctx.attackerGroups(), ctx.victimGroups());
        if (groupDeniedArena != null) {
            return deny(ctx, DenialReason.ARENA_GROUP_DENIED,
                    ctx.attackerPreferredCombat(), ctx.victimPreferredCombat(), groupDeniedArena, null);
        }

        // Arena entry grace protects a newly entered participant in a forced arena
        if (sameForcedArena && ctx.victimArenaEntryGraceActive()) {
            return deny(ctx, DenialReason.ARENA_ENTRY_GRACE, true, false, vReg, null);
        }

        // Optional arena-only world preset: normal open world denies PvP; only defined arenas allow it
        if (settings.arenaOnlyWorld()) {
            boolean bothInEligibleArena = sameForcedArena
                    || (aReg != null && vReg != null
                    && aReg.policy().isArena() && vReg.policy().isArena()
                    && (settings.allowCrossBorderArenaPvp() || aReg.id().equals(vReg.id())));
            if (!bothInEligibleArena) {
                return deny(ctx, DenialReason.ARENA_ONLY_WORLD,
                        ctx.attackerPreferredCombat(), ctx.victimPreferredCombat(),
                        vReg != null ? vReg : aReg, null);
            }
        }

        // 7. Group friendly fire check (shared non-CT groups)
        String blockedFriendlyFireGroup = findFriendlyFireBlockingGroup(
                ctx.attackerGroups(), ctx.victimGroups(), settings.groupFriendlyFireEnabled());
        if (blockedFriendlyFireGroup != null) {
            return deny(ctx, DenialReason.FRIENDLY_FIRE_DISABLED,
                    ctx.attackerPreferredCombat(), ctx.victimPreferredCombat(),
                    sameForcedArena ? vReg : null, blockedFriendlyFireGroup);
        }

        // Compute non-arena base effective modes (personal preference + optional GROUP_CONTROLLED overlay)
        boolean aBase = resolveGroupOverlayMode(ctx.attackerPreferredCombat(), ctx.attackerGroups(), settings);
        boolean vBase = resolveGroupOverlayMode(ctx.victimPreferredCombat(), ctx.victimGroups(), settings);

        boolean aEffective;
        boolean vEffective;
        boolean arenaForcedEngagement = false;
        RegionBounds relevantRegion = sameForcedArena ? vReg : (vReg != null ? vReg : aReg);

        if (sameForcedArena) {
            aEffective = true;
            vEffective = true;
            arenaForcedEngagement = !aBase || !vBase;
        } else if (settings.allowCrossBorderArenaPvp() && (aForced || vForced)) {
            aEffective = aForced || aBase;
            vEffective = vForced || vBase;
            arenaForcedEngagement = (aForced && !aBase) || (vForced && !vBase);
        } else {
            aEffective = aBase;
            vEffective = vBase;
        }

        // 8. Mutual consent / asymmetric consent evaluation
        PvpPolicy.Denial modeDenial = PvpPolicy.evaluate(aEffective, vEffective, settings.requireBothCombatEnabled());
        if (modeDenial != PvpPolicy.Denial.NONE) {
            DenialReason reason = switch (modeDenial) {
                case ATTACKER_PEACE -> DenialReason.ATTACKER_PEACE;
                case VICTIM_PEACE -> DenialReason.VICTIM_PEACE;
                case BOTH_PEACE -> DenialReason.BOTH_PEACE;
                case NONE -> DenialReason.NONE;
            };
            return deny(ctx, reason, aEffective, vEffective, relevantRegion, null);
        }

        // 9. Respawn protection window (beats even two Combat players and forced arenas)
        if (ctx.victimRespawnProtected()) {
            return deny(ctx, DenialReason.RESPAWN_PROTECTION, aEffective, vEffective, relevantRegion, null);
        }

        // 10. Authorized engagement!
        boolean tagAttacker = settings.taggingEnabled();
        boolean tagVictim = settings.taggingEnabled()
                && (settings.requireBothCombatEnabled() || !settings.tagVictimOnlyIfInCombat() || vEffective);

        return new CombatDecision(
                CombatVerdict.ALLOW,
                DenialReason.NONE,
                aEffective,
                vEffective,
                ctx.attackerPreferredCombat(),
                ctx.victimPreferredCombat(),
                relevantRegion != null ? relevantRegion.id() : null,
                relevantRegion != null ? relevantRegion.displayName() : null,
                relevantRegion != null ? relevantRegion.policy() : null,
                null,
                ctx.attackerId(),
                ctx.victimId(),
                ctx.indirect(),
                tagAttacker,
                tagVictim,
                arenaForcedEngagement);
    }

    /**
     * Computes a single player's current effective mode and override reason for HUD, {@code /status},
     * {@code /get}, {@code /region here}, and API queries.
     */
    public static EffectiveModeResult evaluatePlayerEffectiveMode(
            boolean preferredCombat,
            boolean dimensionActive,
            boolean inSpawnSafe,
            @Nullable RegionBounds region,
            List<GroupInfo> groups,
            PolicySettings settings) {
        if (!dimensionActive) {
            return new EffectiveModeResult(preferredCombat, preferredCombat,
                    EffectiveModeResult.OverrideKind.NONE, null, null, null);
        }
        if (region != null && region.policy() == RegionPolicy.FORCE_PEACE) {
            return new EffectiveModeResult(preferredCombat, false,
                    EffectiveModeResult.OverrideKind.SAFE_REGION,
                    region.id(), region.displayName(), region.policy());
        }
        if (isSpawnSafeEffective(inSpawnSafe, region)) {
            return new EffectiveModeResult(preferredCombat, false,
                    EffectiveModeResult.OverrideKind.SPAWN_SAFE,
                    null, "Spawn", RegionPolicy.FORCE_PEACE);
        }
        if (region != null && region.policy() == RegionPolicy.FORCE_COMBAT) {
            boolean admitted = region.allowedGroups().isEmpty() || isAdmitted(groups, region.allowedGroups());
            if (admitted) {
                return new EffectiveModeResult(preferredCombat, true,
                        EffectiveModeResult.OverrideKind.COMBAT_ARENA,
                        region.id(), region.displayName(), region.policy());
            }
            return new EffectiveModeResult(preferredCombat, false,
                    EffectiveModeResult.OverrideKind.SAFE_REGION,
                    region.id(), region.displayName(), region.policy());
        }
        if (region != null && region.policy() == RegionPolicy.OPTIONAL_CONSENT) {
            boolean base = resolveGroupOverlayMode(preferredCombat, groups, settings);
            return new EffectiveModeResult(preferredCombat, base,
                    EffectiveModeResult.OverrideKind.OPTIONAL_ARENA,
                    region.id(), region.displayName(), region.policy());
        }
        if (settings.arenaOnlyWorld()) {
            return new EffectiveModeResult(preferredCombat, false,
                    EffectiveModeResult.OverrideKind.ARENA_ONLY_WORLD,
                    null, null, null);
        }
        if (settings.groupModePolicy() == GroupModePolicy.GROUP_CONTROLLED && groups != null && !groups.isEmpty()) {
            GroupInfo controlling = findControllingGroup(groups);
            if (controlling != null) {
                boolean eff = controlling.policyMode() == GroupPolicyMode.COMBAT;
                return new EffectiveModeResult(preferredCombat, eff,
                        EffectiveModeResult.OverrideKind.GROUP_POLICY,
                        null, controlling.displayName(), null);
            }
        }
        return new EffectiveModeResult(preferredCombat, preferredCombat,
                EffectiveModeResult.OverrideKind.NONE,
                region != null ? region.id() : null,
                region != null ? region.displayName() : null,
                region != null ? region.policy() : null);
    }

    /**
     * Spawn safe zone acts as a priority-0 hard safe zone: it protects the player unless an
     * explicit higher-priority region ({@code priority > 0}) carves it out.
     */
    public static boolean isSpawnSafeEffective(boolean inSpawnSafe, @Nullable RegionBounds region) {
        if (!inSpawnSafe) return false;
        if (region == null) return true;
        return region.priority() <= 0;
    }

    private static @Nullable RegionBounds firstSafeRegion(@Nullable RegionBounds a,
                                                          @Nullable RegionBounds l,
                                                          @Nullable RegionBounds v) {
        if (v != null && v.policy() == RegionPolicy.FORCE_PEACE) return v;
        if (a != null && a.policy() == RegionPolicy.FORCE_PEACE) return a;
        if (l != null && l.policy() == RegionPolicy.FORCE_PEACE) return l;
        return null;
    }

    private static @Nullable RegionBounds findGroupDeniedArena(@Nullable RegionBounds aReg,
                                                               @Nullable RegionBounds vReg,
                                                               @Nullable RegionBounds lReg,
                                                               List<GroupInfo> aGroups,
                                                               List<GroupInfo> vGroups) {
        if (vReg != null && vReg.policy().isArena() && !vReg.allowedGroups().isEmpty()) {
            if (!isAdmitted(vGroups, vReg.allowedGroups()) || !isAdmitted(aGroups, vReg.allowedGroups())) {
                return vReg;
            }
        }
        if (aReg != null && aReg.policy().isArena() && !aReg.allowedGroups().isEmpty()) {
            if (!isAdmitted(aGroups, aReg.allowedGroups()) || !isAdmitted(vGroups, aReg.allowedGroups())) {
                return aReg;
            }
        }
        if (lReg != null && lReg.policy().isArena() && !lReg.allowedGroups().isEmpty()) {
            if (!isAdmitted(aGroups, lReg.allowedGroups())) {
                return lReg;
            }
        }
        return null;
    }

    public static boolean isAdmitted(List<GroupInfo> playerGroups, Set<String> allowedGroups) {
        if (allowedGroups == null || allowedGroups.isEmpty()) return true;
        if (playerGroups == null || playerGroups.isEmpty()) return false;
        for (GroupInfo g : playerGroups) {
            if (allowedGroups.contains(g.qualifiedId()) || allowedGroups.contains(g.groupId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the qualified ID of a shared group that forbids friendly fire, or null if allowed.
     * Safety wins when a player belongs to multiple shared groups and any one denies friendly fire.
     */
    private static @Nullable String findFriendlyFireBlockingGroup(List<GroupInfo> aGroups,
                                                                  List<GroupInfo> vGroups,
                                                                  boolean serverDefaultFriendlyFire) {
        if (aGroups.isEmpty() || vGroups.isEmpty()) return null;
        for (GroupInfo ag : aGroups) {
            for (GroupInfo vg : vGroups) {
                if (ag.qualifiedId().equals(vg.qualifiedId())) {
                    boolean allowed = ag.friendlyFireOverride().orElse(serverDefaultFriendlyFire);
                    if (!allowed) return ag.qualifiedId();
                }
            }
        }
        return null;
    }

    /**
     * Resolves optional {@code GROUP_CONTROLLED} mode overlay.
     * If multiple groups specify conflicting policies, {@code PEACE} wins over {@code COMBAT} (safety wins).
     */
    private static @Nullable GroupInfo findControllingGroup(List<GroupInfo> groups) {
        GroupInfo combatMatch = null;
        for (GroupInfo g : groups) {
            if (g.policyMode() == GroupPolicyMode.PEACE) return g;
            if (g.policyMode() == GroupPolicyMode.COMBAT && combatMatch == null) combatMatch = g;
        }
        return combatMatch;
    }

    private static boolean resolveGroupOverlayMode(boolean preferredCombat, List<GroupInfo> groups, PolicySettings settings) {
        if (settings.groupModePolicy() != GroupModePolicy.GROUP_CONTROLLED || groups.isEmpty()) {
            return preferredCombat;
        }
        GroupInfo controlling = findControllingGroup(groups);
        if (controlling == null) return preferredCombat;
        return controlling.policyMode() == GroupPolicyMode.COMBAT;
    }

    private static CombatDecision deny(CombatContext ctx,
                                       DenialReason reason,
                                       boolean aEffective,
                                       boolean vEffective,
                                       @Nullable RegionBounds region,
                                       @Nullable String groupId) {
        return new CombatDecision(
                CombatVerdict.DENY,
                reason,
                aEffective,
                vEffective,
                ctx.attackerPreferredCombat(),
                ctx.victimPreferredCombat(),
                region != null ? region.id() : null,
                region != null ? region.displayName() : null,
                region != null ? region.policy() : null,
                groupId,
                ctx.attackerId(),
                ctx.victimId(),
                ctx.indirect(),
                false,
                false,
                false);
    }
}
