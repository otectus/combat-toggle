package com.runecraft.combattoggle.data;

import com.runecraft.combattoggle.policy.PolicySettings;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaV3MigrationAndFreezeTest {

    @Test
    void migratesSchema2SaveLosslesslyToSchema3() {
        CompoundTag v2 = new CompoundTag();
        v2.putInt("schema", StateMigration.SCHEMA_2_0_0);
        v2.putBoolean("enabled", true);
        v2.putBoolean("initialized", true);
        v2.putLong("last_toggle_tick", 1_000L);
        v2.putLong("combat_tag_until_tick", 2_000L);
        v2.putLong("last_pvp_tick", 1_500L);
        v2.putBoolean("tag_expiry_notified", false);
        v2.putBoolean("forced_by_tag", false);
        v2.putBoolean("pre_force_combat", true);
        v2.putBoolean("seen_welcome", true);

        CombatToggleData loaded = new CombatToggleData();
        loaded.loadNbt(v2);

        assertTrue(loaded.isEnabled());
        assertTrue(loaded.isInitialized());
        assertEquals(2_000L, loaded.getCombatTagUntilTick());
        assertEquals(0L, loaded.getFrozenTagRemainingTicks());
        assertFalse(loaded.isTaggedInArenaOnly());

        CompoundTag saved = loaded.saveNbt();
        assertEquals(StateMigration.CURRENT_SCHEMA, saved.getInt("schema"));
    }

    @Test
    void offlineFreezeThawsExactRemainingTagOnceAndDebouncesArenaGrace() {
        CombatToggleData data = new CombatToggleData();
        PolicySettings settings = PolicySettings.defaults();
        data.setCombatTagUntilTick(1_600L);

        data.freezeForLogout(1_000L, true, true, settings);
        assertFalse(data.isTagged(1_000L));
        assertEquals(600L, data.getFrozenTagRemainingTicks());

        // Thaw 50,000 ticks later: exact 600 ticks restored once!
        assertTrue(data.thawForLogin(51_000L, settings));
        assertEquals(600L, data.getCombatTagRemainingTicks(51_000L));
        assertEquals(0L, data.getFrozenTagRemainingTicks());
        assertFalse(data.thawForLogin(51_100L, settings), "second thaw must be a no-op");

        // Arena entry grace debounce prevents border-bounce invulnerability
        assertTrue(data.tryGrantArenaGrace(2_000L, 100L, 600L));
        data.clearArenaGrace();
        assertFalse(data.tryGrantArenaGrace(2_100L, 100L, 600L));
        assertTrue(data.tryGrantArenaGrace(2_600L, 100L, 600L));
    }
}
