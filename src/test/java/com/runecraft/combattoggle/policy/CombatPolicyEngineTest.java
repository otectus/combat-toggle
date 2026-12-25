package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.CombatVerdict;
import com.runecraft.combattoggle.api.CooldownScope;
import com.runecraft.combattoggle.api.DenialReason;
import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.GroupModePolicy;
import com.runecraft.combattoggle.api.GroupPolicyMode;
import com.runecraft.combattoggle.api.RegionPolicy;
import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CombatPolicyEngineTest {

    private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private static PolicySettings settings(boolean requireBoth, boolean arenaOnly, boolean crossBorderArena,
                                           boolean groupFf, GroupModePolicy groupMode) {
        return new PolicySettings(
                600, 30, requireBoth, true, false, true, false, true, CooldownScope.PEACE_ONLY, true, false,
                true, true, true, -1, -1,
                ToggleAccessPolicy.SELF_SERVICE, arenaOnly, crossBorderArena, groupFf, groupMode);
    }

    private static RegionBounds region(String id, RegionPolicy policy, int priority, Set<String> groups) {
        return new RegionBounds(id, id, 0, 0, 0, 20, 20, 20, policy, priority, groups, false);
    }

    @Test
    void vanillaPvpDisabledOverridesEvenForcedArena() {
        RegionBounds arena = region("colosseum", RegionPolicy.FORCE_COMBAT, 10, Set.of());
        CombatDecision d = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                false, true, false, P1, P2, false, true, true,
                false, false, false, arena, arena, null, List.of(), List.of(),
                false, false, PolicySettings.defaults()));
        assertEquals(CombatVerdict.DENY, d.verdict());
        assertEquals(DenialReason.VANILLA_PVP_DISABLED, d.reason());
    }

    @Test
    void inactiveDimensionDefersToVanilla() {
        CombatDecision d = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, false, false, P1, P2, false, false, false,
                false, false, false, null, null, null, List.of(), List.of(),
                false, false, PolicySettings.defaults()));
        assertEquals(CombatVerdict.DEFER_TO_VANILLA, d.verdict());
        assertEquals(DenialReason.NONE, d.reason());
    }

    @Test
    void safeRegionAndSpawnProtectInBothDirectionsAndCrossBorder() {
        RegionBounds safe = region("town", RegionPolicy.FORCE_PEACE, 5, Set.of());
        // Attacker inside safe zone shooting Combat victim outside -> DENIED
        CombatDecision outShot = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, true, true,
                false, false, false, safe, null, safe, List.of(), List.of(),
                false, false, PolicySettings.defaults()));
        assertEquals(DenialReason.SAFE_REGION, outShot.reason());

        // Projectile launched from spawn safe hitting victim outside -> DENIED
        CombatDecision fromSpawn = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, true, true,
                false, false, true, null, null, null, List.of(), List.of(),
                false, false, PolicySettings.defaults()));
        assertEquals(DenialReason.SPAWN_SAFE_ZONE, fromSpawn.reason());

        // Higher-priority arena inside spawn safe overrides spawn protection
        RegionBounds spawnArena = region("spawn_pit", RegionPolicy.FORCE_COMBAT, 10, Set.of());
        CombatDecision insideCarveout = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, false, false,
                true, true, false, spawnArena, spawnArena, null, List.of(), List.of(),
                false, false, PolicySettings.defaults()));
        assertEquals(CombatVerdict.ALLOW, insideCarveout.verdict());
        assertTrue(insideCarveout.arenaForcedEngagement());
    }

    @Test
    void forcedArenaAllowsSameArenaOnlyAndBlocksCrossBorderAndDistinctArenas() {
        RegionBounds arenaA = region("arena_a", RegionPolicy.FORCE_COMBAT, 10, Set.of());
        RegionBounds arenaB = region("arena_b", RegionPolicy.FORCE_COMBAT, 10, Set.of());

        // Both Peace inside SAME arena -> ALLOWED with arenaForcedEngagement=true
        CombatDecision same = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, false, false,
                false, false, false, arenaA, arenaA, null, List.of(), List.of(),
                false, false, PolicySettings.defaults()));
        assertEquals(CombatVerdict.ALLOW, same.verdict());
        assertTrue(same.arenaForcedEngagement());
        assertFalse(same.attackerPreferredCombat());
        assertTrue(same.attackerEffectiveCombat());

        // Attacker inside arena A shooting victim outside -> ARENA_CROSS_BORDER
        CombatDecision out = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, false, true,
                false, false, false, arenaA, null, arenaA, List.of(), List.of(),
                false, false, PolicySettings.defaults()));
        assertEquals(DenialReason.ARENA_CROSS_BORDER, out.reason());

        // Attacker outside shooting Peace victim inside arena A -> ARENA_CROSS_BORDER
        CombatDecision in = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, true, false,
                false, false, false, null, arenaA, null, List.of(), List.of(),
                false, false, PolicySettings.defaults()));
        assertEquals(DenialReason.ARENA_CROSS_BORDER, in.reason());

        // Arena A -> Arena B -> ARENA_CROSS_BORDER
        CombatDecision across = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, false, false,
                false, false, false, arenaA, arenaB, arenaA, List.of(), List.of(),
                false, false, PolicySettings.defaults()));
        assertEquals(DenialReason.ARENA_CROSS_BORDER, across.reason());

        // Arrow launched from Arena A while shooter walked into Arena A, hitting victim outside -> ARENA_CROSS_BORDER
        CombatDecision arrowOut = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, true, true,
                false, false, false, null, null, arenaA, List.of(), List.of(),
                false, false, PolicySettings.defaults()));
        assertEquals(DenialReason.ARENA_CROSS_BORDER, arrowOut.reason());
    }

    @Test
    void arenaGroupAdmissionAndTeamVsTeam() {
        RegionBounds tvt = region("tvt", RegionPolicy.FORCE_COMBAT, 10, Set.of("ct:red", "ct:blue"));
        GroupInfo red = new GroupInfo("ct", "red", "Red", Optional.empty(), GroupPolicyMode.INDIVIDUAL);
        GroupInfo blue = new GroupInfo("ct", "blue", "Blue", Optional.empty(), GroupPolicyMode.INDIVIDUAL);
        GroupInfo neutral = new GroupInfo("ct", "green", "Green", Optional.empty(), GroupPolicyMode.INDIVIDUAL);

        PolicySettings noFf = settings(true, false, false, false, GroupModePolicy.INDIVIDUAL_OPT_IN);

        // Red vs Blue inside TvT arena -> ALLOWED
        CombatDecision vsEnemy = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, false, false,
                false, false, false, tvt, tvt, null, List.of(red), List.of(blue),
                false, false, noFf));
        assertEquals(CombatVerdict.ALLOW, vsEnemy.verdict());

        // Red vs Red inside TvT arena with friendly fire disabled -> FRIENDLY_FIRE_DISABLED
        CombatDecision friendly = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, false, false,
                false, false, false, tvt, tvt, null, List.of(red), List.of(red),
                false, false, noFf));
        assertEquals(DenialReason.FRIENDLY_FIRE_DISABLED, friendly.reason());

        // Red vs Neutral inside TvT arena -> ARENA_GROUP_DENIED
        CombatDecision vsNeutral = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, true, true,
                false, false, false, tvt, tvt, null, List.of(red), List.of(neutral),
                false, false, noFf));
        assertEquals(DenialReason.ARENA_GROUP_DENIED, vsNeutral.reason());
    }

    @Test
    void optionalConsentArenaRequiresMutualConsentAndArenaOnlyWorldBlocksOpenWorld() {
        RegionBounds sparring = region("dojo", RegionPolicy.OPTIONAL_CONSENT, 5, Set.of());
        PolicySettings arenaOnly = settings(true, true, false, true, GroupModePolicy.INDIVIDUAL_OPT_IN);

        // Open world denied under arenaOnlyWorld even when both Combat
        CombatDecision openWorld = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, true, true,
                false, false, false, null, null, null, List.of(), List.of(),
                false, false, arenaOnly));
        assertEquals(DenialReason.ARENA_ONLY_WORLD, openWorld.reason());

        // Optional-consent arena with one Peace -> VICTIM_PEACE
        CombatDecision noConsent = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, true, false,
                false, false, false, sparring, sparring, null, List.of(), List.of(),
                false, false, arenaOnly));
        assertEquals(DenialReason.VICTIM_PEACE, noConsent.reason());

        // Optional-consent arena with both Combat -> ALLOWED
        CombatDecision consented = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, true, true,
                false, false, false, sparring, sparring, null, List.of(), List.of(),
                false, false, arenaOnly));
        assertEquals(CombatVerdict.ALLOW, consented.verdict());
        assertFalse(consented.arenaForcedEngagement());
    }

    @Test
    void groupModePolicyRespectsIndividualOptInByDefaultAndOverlaysWhenControlled() {
        GroupInfo warClan = new GroupInfo("ct", "war", "War Clan", Optional.empty(), GroupPolicyMode.COMBAT);
        GroupInfo peaceClan = new GroupInfo("ct", "peace", "Peace Clan", Optional.empty(), GroupPolicyMode.PEACE);

        // Default INDIVIDUAL_OPT_IN: group policy cannot turn Peace member into Combat!
        PolicySettings individual = settings(true, false, false, true, GroupModePolicy.INDIVIDUAL_OPT_IN);
        CombatDecision blocked = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, false, true,
                false, false, false, null, null, null, List.of(warClan), List.of(),
                false, false, individual));
        assertEquals(DenialReason.ATTACKER_PEACE, blocked.reason());

        // Explicit GROUP_CONTROLLED: warClan overlays Combat while personal preference stays false
        PolicySettings controlled = settings(true, false, false, true, GroupModePolicy.GROUP_CONTROLLED);
        CombatDecision allowed = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, false, true,
                false, false, false, null, null, null, List.of(warClan), List.of(),
                false, false, controlled));
        assertEquals(CombatVerdict.ALLOW, allowed.verdict());
        assertFalse(allowed.attackerPreferredCombat());
        assertTrue(allowed.attackerEffectiveCombat());

        // Conflict between PEACE and COMBAT group policies -> PEACE wins (safety first)
        EffectiveModeResult eff = CombatPolicyEngine.evaluatePlayerEffectiveMode(
                true, true, false, null, List.of(warClan, peaceClan), controlled);
        assertFalse(eff.effectiveCombat());
        assertEquals(EffectiveModeResult.OverrideKind.GROUP_POLICY, eff.overrideKind());
    }

    @Test
    void arenaEntryGraceAndRespawnProtectionBlockHits() {
        RegionBounds arena = region("pit", RegionPolicy.FORCE_COMBAT, 10, Set.of());
        CombatDecision grace = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, true, true,
                false, false, false, arena, arena, null, List.of(), List.of(),
                false, true, PolicySettings.defaults()));
        assertEquals(DenialReason.ARENA_ENTRY_GRACE, grace.reason());

        CombatDecision respawn = CombatPolicyEngine.evaluate(new CombatPolicyEngine.CombatContext(
                true, true, false, P1, P2, false, true, true,
                false, false, false, arena, arena, null, List.of(), List.of(),
                true, false, PolicySettings.defaults()));
        assertEquals(DenialReason.RESPAWN_PROTECTION, respawn.reason());
    }
}
