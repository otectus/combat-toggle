package com.runecraft.combattoggle;

import com.runecraft.combattoggle.common.data.CombatToggleData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatToggleDataCooldownTest extends TestRules {

    private CombatToggleData data;

    @BeforeEach
    void setUp() {
        withRules();
        cooldownSeconds(600);          // the shipped default: 10 minutes
        rules.cooldownTriggersOnPvp = true;
        rules.cooldownTriggersOnToggle = false;
        rules.cooldownAppliesToPeaceOnly = true;
        data = new CombatToggleData();
    }

    @Test
    @DisplayName("a brand new player on a young world has no cooldown (the 1.2.0 phantom-cooldown bug)")
    void youngWorldHasNoPhantomCooldown() {
        // World created 5 seconds ago. Under 1.2.0 the zero-initialised lastPvpTick read as "PvP
        // happened at tick 0", so every player carried a cooldown they never earned -- and could not
        // toggle back to Peace for the world's first ten minutes.
        assertEquals(0L, data.getRemainingCooldownTicks(100L));
        assertFalse(data.isCooldownActiveForDirection(100L, false));
        assertEquals(CombatToggleData.CooldownSource.NONE, data.getDominantCooldownSource(100L));
    }

    @Test
    @DisplayName("tick 0 on a brand new world is still not a cooldown")
    void tickZeroIsNotACooldown() {
        assertEquals(0L, data.getRemainingCooldownTicks(0L));
    }

    @Test
    @DisplayName("a real PvP event starts a full-length cooldown")
    void pvpStartsCooldown() {
        data.setLastPvpTick(1_000L);
        assertEquals(12_000L, data.getRemainingCooldownTicks(1_000L));
        assertEquals(11_900L, data.getRemainingCooldownTicks(1_100L));
        assertEquals(CombatToggleData.CooldownSource.PVP, data.getDominantCooldownSource(1_100L));
    }

    @Test
    @DisplayName("the cooldown lapses exactly on time and never goes negative")
    void cooldownLapses() {
        data.setLastPvpTick(1_000L);
        assertEquals(0L, data.getRemainingCooldownTicks(13_000L));
        assertEquals(0L, data.getRemainingCooldownTicks(99_999L));
    }

    @Test
    @DisplayName("resetCooldown actually clears the cooldown, including on a young world")
    void resetCooldownClears() {
        data.setLastPvpTick(1_000L);
        assertTrue(data.getRemainingCooldownTicks(1_100L) > 0);

        data.resetCooldown();

        // 1.2.0 wrote 0 back here, which on a young world meant "PvP happened at tick 0" -- so the
        // admin fix was a no-op in exactly the window where the bug showed up.
        assertEquals(0L, data.getRemainingCooldownTicks(1_100L));
        assertEquals(CombatToggleData.NEVER, data.getLastPvpTick());
        assertEquals(CombatToggleData.NEVER, data.getLastToggleTick());
    }

    @Test
    @DisplayName("a world clock that moved backwards does not create a cooldown")
    void backwardsClockIsSafe() {
        data.setLastPvpTick(50_000L);
        assertEquals(0L, data.getRemainingCooldownTicks(1_000L));
    }

    @Test
    @DisplayName("cooldownAppliesToPeaceOnly blocks only Combat -> Peace")
    void directionTruthTablePeaceOnly() {
        rules.cooldownAppliesToPeaceOnly = true;
        data.setLastPvpTick(1_000L);

        assertTrue(data.isCooldownActiveForDirection(1_100L, false), "entering Peace should be blocked");
        assertFalse(data.isCooldownActiveForDirection(1_100L, true), "entering Combat should be allowed");
    }

    @Test
    @DisplayName("cooldownAppliesToPeaceOnly=false blocks both directions")
    void directionTruthTableBothWays() {
        rules.cooldownAppliesToPeaceOnly = false;
        data.setLastPvpTick(1_000L);

        assertTrue(data.isCooldownActiveForDirection(1_100L, false));
        assertTrue(data.isCooldownActiveForDirection(1_100L, true));
    }

    @Test
    @DisplayName("trigger flags gate which timestamp counts")
    void triggerFlagsGateSources() {
        data.setLastToggleTick(1_000L);
        data.setLastPvpTick(1_000L);

        rules.cooldownTriggersOnToggle = false;
        rules.cooldownTriggersOnPvp = false;
        assertEquals(0L, data.getRemainingCooldownTicks(1_100L));

        rules.cooldownTriggersOnToggle = true;
        assertEquals(CombatToggleData.CooldownSource.TOGGLE, data.getDominantCooldownSource(1_100L));

        rules.cooldownTriggersOnPvp = true;
        // Equal remainders resolve to PVP, which is the more informative reason to show the player.
        assertEquals(CombatToggleData.CooldownSource.PVP, data.getDominantCooldownSource(1_100L));
    }

    @Test
    @DisplayName("cooldownSeconds=0 disables cooldowns entirely")
    void zeroCooldownDisabled() {
        cooldownSeconds(0);
        data.setLastPvpTick(1_000L);
        assertEquals(0L, data.getRemainingCooldownTicks(1_001L));
        assertEquals(CombatToggleData.CooldownSource.NONE, data.getDominantCooldownSource(1_001L));
    }

    @Test
    @DisplayName("the longer of the two sources wins")
    void dominantSourceIsTheLongerOne() {
        rules.cooldownTriggersOnToggle = true;
        data.setLastToggleTick(11_000L); // more recent -> more remaining
        data.setLastPvpTick(1_000L);
        assertEquals(CombatToggleData.CooldownSource.TOGGLE, data.getDominantCooldownSource(12_000L));
        assertEquals(11_000L, data.getRemainingCooldownTicks(12_000L));
    }
}
