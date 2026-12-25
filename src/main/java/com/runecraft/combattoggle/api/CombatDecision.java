package com.runecraft.combattoggle.api;

import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Side-effect-free authoritative PvP policy evaluation result.
 *
 * <p>Every combat hook, indirect gate, pet target check, API query, and status/HUD check derives
 * from this single representation so Combat Toggle can never have competing PvP truths.
 */
public record CombatDecision(
        CombatVerdict verdict,
        DenialReason reason,
        boolean attackerEffectiveCombat,
        boolean victimEffectiveCombat,
        boolean attackerPreferredCombat,
        boolean victimPreferredCombat,
        @Nullable String relevantRegionId,
        @Nullable String relevantRegionName,
        @Nullable RegionPolicy relevantRegionPolicy,
        @Nullable String relevantGroupId,
        @Nullable UUID attackerOwnerId,
        @Nullable UUID victimOwnerId,
        boolean indirect,
        boolean tagAttacker,
        boolean tagVictim,
        boolean arenaForcedEngagement
) {
    public boolean isAllowed() {
        return verdict == CombatVerdict.ALLOW;
    }

    public boolean isDenied() {
        return verdict == CombatVerdict.DENY;
    }

    public boolean isDeferred() {
        return verdict == CombatVerdict.DEFER_TO_VANILLA;
    }

    public static CombatDecision defer(@Nullable UUID attackerOwnerId, @Nullable UUID victimOwnerId, boolean indirect) {
        return new CombatDecision(
                CombatVerdict.DEFER_TO_VANILLA,
                DenialReason.NONE,
                false, false, false, false,
                null, null, null, null,
                attackerOwnerId, victimOwnerId,
                indirect, false, false, false);
    }
}
