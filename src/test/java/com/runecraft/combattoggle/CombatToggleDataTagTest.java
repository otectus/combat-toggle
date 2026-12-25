package com.runecraft.combattoggle;

import com.runecraft.combattoggle.common.data.CombatToggleData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatToggleDataTagTest extends TestRules {

    private CombatToggleData data;

    @BeforeEach
    void setUp() {
        withRules();
        tagSeconds(30);
        cooldownSeconds(600);
        data = new CombatToggleData();
    }

    @Test
    @DisplayName("a fresh player is not tagged, even at tick 0")
    void freshPlayerIsUntagged() {
        assertFalse(data.isTagged(0L));
        assertFalse(data.isTagged(100L));
        assertEquals(0L, data.getCombatTagRemainingTicks(100L));
    }

    @Test
    @DisplayName("PvP tagging extends but never shortens")
    void pvpTagIsExtendOnly() {
        data.applyTagTicks(1_000L, 600L);              // 30s
        assertEquals(600L, data.getCombatTagRemainingTicks(1_000L));

        data.applyTagTicks(1_100L, 100L);              // a 5s tag while 25s remain
        assertEquals(500L, data.getCombatTagRemainingTicks(1_100L), "a shorter tag must not cut it short");

        data.applyTagTicks(1_100L, 800L);              // a 40s tag extends
        assertEquals(800L, data.getCombatTagRemainingTicks(1_100L));
    }

    @Test
    @DisplayName("the admin path sets the tag exactly, in both directions")
    void adminTagIsSetExact() {
        data.applyTagTicks(1_000L, 1_200L);             // 60s from PvP
        assertEquals(1_200L, data.getCombatTagRemainingTicks(1_000L));

        // /combattoggle tag Steve 5 while 60s remain: 1.2.0 silently did nothing here yet still
        // reported "Tagged Steve for 5s".
        data.setTagTicks(1_000L, 100L);
        assertEquals(100L, data.getCombatTagRemainingTicks(1_000L));
    }

    @Test
    @DisplayName("setting a non-positive duration clears the tag")
    void setTagZeroClears() {
        data.applyTagTicks(1_000L, 600L);
        data.setTagTicks(1_000L, 0L);
        assertFalse(data.isTagged(1_000L));
        assertEquals(CombatToggleData.NEVER, data.getCombatTagUntilTick());
    }

    @Test
    @DisplayName("attacker and victim can have different configured durations")
    void separateAttackerAndVictimDurations() {
        rules.tagSecondsAttacker = 60;
        rules.tagTicksAttacker = 1_200L;
        rules.tagSecondsVictim = 10;
        rules.tagTicksVictim = 200L;

        CombatToggleData attacker = new CombatToggleData();
        CombatToggleData victim = new CombatToggleData();
        attacker.applyCombatTag(1_000L, true);
        victim.applyCombatTag(1_000L, false);

        assertEquals(1_200L, attacker.getCombatTagRemainingTicks(1_000L));
        assertEquals(200L, victim.getCombatTagRemainingTicks(1_000L));
    }

    @Test
    @DisplayName("applying a tag clears the expiry-notified flag so the ticker reports it")
    void applyingTagArmsTheExpiryNotice() {
        data.setTagExpiryNotified(true);
        data.applyTagTicks(1_000L, 600L);
        assertFalse(data.isTagExpiryNotified());
    }

    @Test
    @DisplayName("clearing a tag suppresses the expiry notice")
    void clearingTagSuppressesNotice() {
        data.applyTagTicks(1_000L, 600L);
        data.clearTag();
        assertTrue(data.isTagExpiryNotified());
        assertFalse(data.isTagged(1_000L));
    }

    @Test
    @DisplayName("the offline freeze preserves remaining tag time across a logout")
    void offlineFreezeRoundTrip() {
        data.applyTagTicks(1_000L, 600L);               // 30s tag
        data.freezeForLogout(1_200L, true, false);      // logs out with 20s left

        assertFalse(data.isTagged(1_200L), "the absolute deadline is cleared while frozen");
        assertEquals(400L, data.getTagRemainingTicks());

        // Ten real minutes pass. Under 1.2.0 the tag would simply have expired.
        data.thawForLogin(13_200L);
        assertTrue(data.isTagged(13_200L));
        assertEquals(400L, data.getCombatTagRemainingTicks(13_200L));
    }

    @Test
    @DisplayName("the offline freeze also covers cooldowns when enabled")
    void offlineCooldownFreeze() {
        data.setLastPvpTick(1_000L);
        assertEquals(11_800L, data.getRemainingCooldownTicks(1_200L));

        data.freezeForLogout(1_200L, false, true);
        assertEquals(CombatToggleData.NEVER, data.getLastPvpTick());

        data.thawForLogin(50_000L);
        assertEquals(11_800L, data.getRemainingCooldownTicks(50_000L));
    }

    @Test
    @DisplayName("freezing an untagged player is a no-op")
    void freezeUntaggedIsNoop() {
        data.freezeForLogout(1_000L, true, false);
        assertEquals(0L, data.getTagRemainingTicks());
        data.thawForLogin(2_000L);
        assertFalse(data.isTagged(2_000L));
    }

    @Test
    @DisplayName("death clears the tag when clearTagOnDeath is on")
    void cloneOnDeathClearsTag() {
        data.applyTagTicks(1_000L, 600L);
        data.setEnabled(true);

        CombatToggleData respawned = new CombatToggleData();
        respawned.copyFrom(data, true, true);

        assertTrue(respawned.isEnabled(), "the mode still carries over");
        assertFalse(respawned.isTagged(1_000L), "but the tag does not -- otherwise spawn-camping works");
        assertTrue(respawned.isTagExpiryNotified());
    }

    @Test
    @DisplayName("death keeps the tag when clearTagOnDeath is off")
    void cloneOnDeathKeepsTagWhenConfigured() {
        data.applyTagTicks(1_000L, 600L);
        CombatToggleData respawned = new CombatToggleData();
        respawned.copyFrom(data, true, false);
        assertTrue(respawned.isTagged(1_000L));
    }

    @Test
    @DisplayName("a non-death clone (End portal return) always keeps the tag")
    void cloneWithoutDeathKeepsTag() {
        data.applyTagTicks(1_000L, 600L);
        CombatToggleData returned = new CombatToggleData();
        returned.copyFrom(data, false, true);
        assertTrue(returned.isTagged(1_000L));
    }

    @Test
    @DisplayName("respawn protection is granted by the respawn handler, never inherited")
    void protectionIsNotInherited() {
        data.setRespawnProtectionUntilTick(5_000L);
        CombatToggleData respawned = new CombatToggleData();
        respawned.copyFrom(data, true, true);
        assertFalse(respawned.isRespawnProtected(1_000L));
    }
}
