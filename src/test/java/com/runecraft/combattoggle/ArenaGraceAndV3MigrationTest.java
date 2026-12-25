package com.runecraft.combattoggle;

import com.runecraft.combattoggle.common.data.CombatToggleData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests schema v2 -> v3 migration, arena grace debouncing, and arena-only tag flag persistence. */
class ArenaGraceAndV3MigrationTest extends TestRules {

    @BeforeEach
    void setUp() {
        withRules();
        cooldownSeconds(600);
        tagSeconds(30);
    }

    @Test
    @DisplayName("schema v2 save migrates losslessly to v3 without inventing grace or arena-only tag")
    void v2MigratesLosslesslyToV3() {
        CompoundTag v2 = new CompoundTag();
        v2.putInt("schema_version", 2);
        v2.putBoolean("enabled", true);
        v2.putLong("last_toggle_tick", 1000L);
        v2.putLong("combat_tag_until_tick", 2000L);
        v2.putLong("last_pvp_tick", 1500L);
        v2.putBoolean("tag_expiry_notified", false);
        v2.putLong("tag_remaining_ticks", 0L);
        v2.putLong("toggle_cd_remaining_ticks", 0L);
        v2.putLong("pvp_cd_remaining_ticks", 0L);
        v2.putLong("respawn_protection_until", CombatToggleData.NEVER);
        v2.putBoolean("pre_tag_enabled", false);
        v2.putBoolean("has_joined", true);
        v2.putBoolean("client_notice_sent", true);

        CombatToggleData loaded = new CombatToggleData();
        loaded.deserializeNBT(v2);

        assertTrue(loaded.isEnabled());
        assertEquals(2000L, loaded.getCombatTagUntilTick());
        assertFalse(loaded.isArenaGraceActive(1600L));
        assertFalse(loaded.isTaggedInArenaOnly());

        CompoundTag saved = loaded.serializeNBT();
        assertEquals(CombatToggleData.SCHEMA_VERSION, saved.getInt("schema_version"));
    }

    @Test
    @DisplayName("arena entry grace is debounced so border-bouncing cannot grant repeated invulnerability")
    void arenaGraceDebounced() {
        CombatToggleData d = new CombatToggleData();
        assertTrue(d.tryGrantArenaGrace(1000L, 100L, 600L));
        assertTrue(d.isArenaGraceActive(1050L));

        // Player steps out early and immediately re-enters: debounce must block re-grant!
        d.clearArenaGrace();
        assertFalse(d.isArenaGraceActive(1060L));
        assertFalse(d.tryGrantArenaGrace(1060L, 100L, 600L));
        assertFalse(d.isArenaGraceActive(1060L));

        // After debounce expires (1000 + 600 = 1600), grace may be granted again
        assertTrue(d.tryGrantArenaGrace(1600L, 100L, 600L));
        assertTrue(d.isArenaGraceActive(1650L));
    }

    @Test
    @DisplayName("v3 fields persist through NBT round trip and death clone respects clearTag")
    void v3FieldsPersistAndCloneSafely() {
        CombatToggleData d = new CombatToggleData();
        d.tryGrantArenaGrace(500L, 100L, 600L);
        d.setTaggedInArenaOnly(true);
        d.setCombatTagUntilTick(900L);

        CombatToggleData restored = new CombatToggleData();
        restored.deserializeNBT(d.serializeNBT());
        assertTrue(restored.isArenaGraceActive(550L));
        assertEquals(1100L, restored.getArenaGraceDebounceUntilTick());
        assertTrue(restored.isTaggedInArenaOnly());

        CombatToggleData afterDeath = new CombatToggleData();
        afterDeath.copyFrom(restored, true, true);
        assertFalse(afterDeath.isArenaGraceActive(550L), "grace clears on death");
        assertEquals(1100L, afterDeath.getArenaGraceDebounceUntilTick(), "debounce survives death");
        assertFalse(afterDeath.isTaggedInArenaOnly(), "arena-only tag clears with tag on death");
    }
}
