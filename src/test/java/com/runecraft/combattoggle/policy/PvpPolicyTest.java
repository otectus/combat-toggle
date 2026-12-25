package com.runecraft.combattoggle.policy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PvpPolicyTest {

    /** The full enforcement matrix. Every row is a rule somebody could be relying on. */
    @ParameterizedTest(name = "requireBoth={0} attacker={1} victim={2} -> allowed={3}")
    @CsvSource({
            "true,  false, false, false",
            "true,  true,  false, false",
            "true,  false, true,  false",
            "true,  true,  true,  true",
            "false, false, false, false",
            "false, false, true,  false",
            "false, true,  false, true",
            "false, true,  true,  true",
    })
    @DisplayName("mode matrix")
    void modeMatrix(boolean requireBoth, boolean attackerCombat, boolean victimCombat, boolean allowed) {
        assertEquals(allowed, PvpPolicy.isAllowed(attackerCombat, victimCombat, requireBoth));
    }

    @Test
    @DisplayName("an allowed hit reports no denial")
    void allowedHitHasNoDenial() {
        assertEquals(PvpPolicy.Denial.NONE, PvpPolicy.evaluate(true, true, true));
        assertEquals(PvpPolicy.Denial.NONE, PvpPolicy.evaluate(true, false, false));
    }

    @Test
    @DisplayName("names the attacker's own mode when that is what refused the hit")
    void attackerPeaceIsNamed() {
        assertEquals(PvpPolicy.Denial.ATTACKER_PEACE, PvpPolicy.evaluate(false, true, true));
        assertEquals(PvpPolicy.Denial.ATTACKER_PEACE, PvpPolicy.evaluate(false, true, false));
        assertEquals(PvpPolicy.Denial.ATTACKER_PEACE, PvpPolicy.evaluate(false, false, false),
                "with requireBoth off only the attacker's mode is ever the reason");
    }

    @Test
    @DisplayName("names the victim when the attacker is already in Combat mode")
    void victimPeaceIsNamed() {
        assertEquals(PvpPolicy.Denial.VICTIM_PEACE, PvpPolicy.evaluate(true, false, true));
    }

    /**
     * Telling an attacker only "your target is in Peace mode" when they are in Peace mode too sends
     * them off to fix the half of the problem they cannot control.
     */
    @Test
    @DisplayName("names both requirements when both parties are in Peace mode")
    void bothPeaceIsNamed() {
        assertEquals(PvpPolicy.Denial.BOTH_PEACE, PvpPolicy.evaluate(false, false, true));
    }
}
