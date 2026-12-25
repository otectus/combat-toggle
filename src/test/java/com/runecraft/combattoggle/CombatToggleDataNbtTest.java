package com.runecraft.combattoggle;

import com.runecraft.combattoggle.common.data.CombatToggleData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Persistence and the 1.2.0 -> 2.0.0 schema migration. This is the test that protects real players'
 * saved data, so it covers the exact NBT keys 1.2.0 wrote rather than round-tripping our own output.
 */
class CombatToggleDataNbtTest extends TestRules {

    @BeforeEach
    void setUp() {
        withRules();
        cooldownSeconds(600);
        tagSeconds(30);
    }

    /** Exactly what CombatToggleData.serializeNBT produced in 1.2.0. */
    private static CompoundTag legacyV1Tag(boolean enabled, long lastToggle, long tagUntil, long lastPvp) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("enabled", enabled);
        tag.putLong("last_toggle_tick", lastToggle);
        tag.putLong("combat_tag_until_tick", tagUntil);
        tag.putLong("last_pvp_tick", lastPvp);
        tag.putBoolean("tag_expiry_notified", false);
        return tag;
    }

    @Test
    @DisplayName("a 1.2.0 payload of all zeroes migrates to the NEVER sentinel")
    void migratesZeroesToSentinel() {
        CombatToggleData data = new CombatToggleData();
        data.deserializeNBT(legacyV1Tag(false, 0L, 0L, 0L));

        assertEquals(CombatToggleData.NEVER, data.getLastToggleTick());
        assertEquals(CombatToggleData.NEVER, data.getLastPvpTick());
        assertEquals(CombatToggleData.NEVER, data.getCombatTagUntilTick());

        // The point of the migration: no phantom cooldown on a young world.
        assertEquals(0L, data.getRemainingCooldownTicks(100L));
        assertFalse(data.isTagged(100L));
    }

    @Test
    @DisplayName("migrating an untagged player suppresses a spurious expiry notice")
    void migrationSuppressesExpiryNotice() {
        CombatToggleData data = new CombatToggleData();
        data.deserializeNBT(legacyV1Tag(false, 0L, 0L, 0L));
        assertTrue(data.isTagExpiryNotified());
    }

    @Test
    @DisplayName("real 1.2.0 timestamps survive the migration untouched")
    void migrationPreservesRealValues() {
        CombatToggleData data = new CombatToggleData();
        data.deserializeNBT(legacyV1Tag(true, 5_000L, 6_000L, 5_500L));

        assertTrue(data.isEnabled());
        assertEquals(5_000L, data.getLastToggleTick());
        assertEquals(5_500L, data.getLastPvpTick());
        assertEquals(6_000L, data.getCombatTagUntilTick());
        assertTrue(data.isTagged(5_900L));
    }

    @Test
    @DisplayName("migration is idempotent -- a schema-2 payload is left alone")
    void migrationIsIdempotent() {
        CombatToggleData first = new CombatToggleData();
        first.deserializeNBT(legacyV1Tag(false, 0L, 0L, 0L));

        CompoundTag saved = first.serializeNBT();
        assertEquals(CombatToggleData.SCHEMA_VERSION, saved.getInt("schema_version"));

        CombatToggleData second = new CombatToggleData();
        second.deserializeNBT(saved);
        assertEquals(CombatToggleData.NEVER, second.getLastPvpTick());
        assertEquals(0L, second.getRemainingCooldownTicks(100L));
    }

    @Test
    @DisplayName("every schema-2 field survives a save/load round trip")
    void roundTripPreservesEverything() {
        CombatToggleData original = new CombatToggleData();
        original.setEnabled(true);
        original.setLastToggleTick(1_234L);
        original.setLastPvpTick(2_345L);
        original.setCombatTagUntilTick(9_999L);
        original.setTagRemainingTicks(321L);
        original.setRespawnProtectionUntilTick(4_567L);
        original.setPreTagEnabled(true);
        original.setHasJoinedBefore(true);
        original.setClientNoticeSent(true);

        CombatToggleData loaded = new CombatToggleData();
        loaded.deserializeNBT(original.serializeNBT());

        assertTrue(loaded.isEnabled());
        assertEquals(1_234L, loaded.getLastToggleTick());
        assertEquals(2_345L, loaded.getLastPvpTick());
        assertEquals(9_999L, loaded.getCombatTagUntilTick());
        assertEquals(321L, loaded.getTagRemainingTicks());
        assertEquals(4_567L, loaded.getRespawnProtectionUntilTick());
        assertTrue(loaded.isPreTagEnabled());
        assertTrue(loaded.hasJoinedBefore());
        assertTrue(loaded.isClientNoticeSent());
    }

    @Test
    @DisplayName("an empty tag loads as a clean new player")
    void emptyTagIsAFreshPlayer() {
        CombatToggleData data = new CombatToggleData();
        data.deserializeNBT(new CompoundTag());

        assertFalse(data.isEnabled());
        assertFalse(data.hasJoinedBefore());
        assertFalse(data.isClientNoticeSent());
        assertEquals(CombatToggleData.NEVER, data.getLastPvpTick());
        assertEquals(0L, data.getRemainingCooldownTicks(100L));
    }

    @Test
    @DisplayName("a pending warm-up is deliberately not persisted")
    void warmupIsTransient() {
        CombatToggleData original = new CombatToggleData();
        original.setPendingMode(true, 500L);
        assertTrue(original.hasPendingMode());

        CombatToggleData loaded = new CombatToggleData();
        loaded.deserializeNBT(original.serializeNBT());
        assertFalse(loaded.hasPendingMode(), "logging out cancels a pending change");
    }

    @Test
    @DisplayName("first-join defaults apply the configured default mode")
    void firstJoinDefaults() {
        CombatToggleData data = new CombatToggleData();
        data.applyFirstJoinDefaults(true);
        assertTrue(data.isEnabled());
        assertTrue(data.isPreTagEnabled());
        assertTrue(data.hasJoinedBefore());
    }
}
