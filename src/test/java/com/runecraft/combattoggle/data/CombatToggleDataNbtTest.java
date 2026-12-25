package com.runecraft.combattoggle.data;

import com.runecraft.combattoggle.policy.CooldownPolicy;
import com.runecraft.combattoggle.policy.TagPolicy;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Serialization tests for the player capability.
 *
 * <p>{@link CompoundTag} is a plain data container with no static game state behind it, so these run
 * without booting Minecraft.
 */
class CombatToggleDataNbtTest {

    @Nested
    @DisplayName("a freshly created player")
    class Defaults {

        @Test
        @DisplayName("starts with no activity, no tag, and uninitialised flags")
        void hasCleanDefaults() {
            CombatToggleData data = new CombatToggleData();

            assertFalse(data.isEnabled());
            assertFalse(data.isInitialized(), "login must be able to tell a new player from a Peace-mode veteran");
            assertFalse(data.hasSeenWelcome());
            assertFalse(data.hasTagRecord());
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, data.getLastToggleTick());
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, data.getLastPvpTick());
            assertEquals(TagPolicy.NO_TAG_TICK, data.getCombatTagUntilTick());
        }

        @Test
        @DisplayName("has no cooldown even at world tick 0")
        void hasNoPhantomCooldown() {
            CombatToggleData data = new CombatToggleData();
            assertFalse(data.resolveCooldown(0L, com.runecraft.combattoggle.policy.PolicySettings.defaults()).active());
        }
    }

    @Nested
    @DisplayName("round trip")
    class RoundTrip {

        @Test
        @DisplayName("preserves every field")
        void preservesEveryField() {
            CombatToggleData original = new CombatToggleData();
            original.setEnabled(true);
            original.setInitialized(true);
            original.setSeenWelcome(true);
            original.setLastToggleTick(1_234L);
            original.setLastPvpTick(5_678L);
            original.setCombatTagUntilTick(9_000L);
            original.setTagExpiryNotified(true);
            original.markForcedByTag(false);

            CombatToggleData restored = new CombatToggleData();
            restored.deserializeNBT(original.serializeNBT());

            assertTrue(restored.isEnabled());
            assertTrue(restored.isInitialized());
            assertTrue(restored.hasSeenWelcome());
            assertEquals(1_234L, restored.getLastToggleTick());
            assertEquals(5_678L, restored.getLastPvpTick());
            assertEquals(9_000L, restored.getCombatTagUntilTick());
            assertTrue(restored.isTagExpiryNotified());
            assertTrue(restored.isForcedByTag());
            assertFalse(restored.isPreForceCombat());
        }

        @Test
        @DisplayName("preserves the sentinels rather than collapsing them to zero")
        void preservesSentinels() {
            CombatToggleData original = new CombatToggleData();
            CombatToggleData restored = new CombatToggleData();
            restored.deserializeNBT(original.serializeNBT());

            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, restored.getLastToggleTick());
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, restored.getLastPvpTick());
            assertEquals(TagPolicy.NO_TAG_TICK, restored.getCombatTagUntilTick());
            assertFalse(restored.hasTagRecord());
        }

        @Test
        @DisplayName("writes the current schema version")
        void writesSchemaVersion() {
            assertEquals(StateMigration.CURRENT_SCHEMA, new CombatToggleData().serializeNBT().getInt("schema"));
        }
    }

    @Nested
    @DisplayName("loading 1.2.x data")
    class LegacyLoad {

        /** What a 1.2.x player who had never toggled or fought actually had on disk. */
        private CompoundTag legacyUntouchedPlayer(boolean enabled) {
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("enabled", enabled);
            tag.putLong("last_toggle_tick", 0L);
            tag.putLong("combat_tag_until_tick", 0L);
            tag.putLong("last_pvp_tick", 0L);
            tag.putBoolean("tag_expiry_notified", false);
            return tag;
        }

        @Test
        @DisplayName("keeps the player's mode")
        void keepsMode() {
            CombatToggleData data = new CombatToggleData();
            data.deserializeNBT(legacyUntouchedPlayer(true));
            assertTrue(data.isEnabled());
        }

        @Test
        @DisplayName("turns the legacy zeros into sentinels, clearing the phantom cooldown")
        void clearsPhantomCooldown() {
            CombatToggleData data = new CombatToggleData();
            data.deserializeNBT(legacyUntouchedPlayer(false));

            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, data.getLastToggleTick());
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, data.getLastPvpTick());
            assertFalse(data.hasTagRecord());
            assertFalse(data.resolveCooldown(100L, com.runecraft.combattoggle.policy.PolicySettings.defaults()).active(),
                    "an upgraded player who never fought must not inherit a cooldown");
        }

        /**
         * An established player must not be mistaken for a new one: no default-mode assignment and
         * no first-join explanation.
         */
        @Test
        @DisplayName("marks the player as already initialised and already welcomed")
        void marksPlayerEstablished() {
            CombatToggleData data = new CombatToggleData();
            data.deserializeNBT(legacyUntouchedPlayer(false));

            assertTrue(data.isInitialized());
            assertTrue(data.hasSeenWelcome());
            assertFalse(data.isForcedByTag(), "no restore can be owed for a flag that did not exist");
        }

        @Test
        @DisplayName("carries a running tag across the upgrade")
        void carriesRunningTag() {
            CompoundTag tag = legacyUntouchedPlayer(true);
            tag.putLong("combat_tag_until_tick", 5_000L);

            CombatToggleData data = new CombatToggleData();
            data.deserializeNBT(tag);

            assertTrue(data.isTagged(4_000L));
            assertFalse(data.isTagged(5_000L));
        }
    }

    @Nested
    @DisplayName("loading damaged data")
    class Damaged {

        @Test
        @DisplayName("an empty compound produces safe defaults instead of throwing")
        void emptyCompoundIsSafe() {
            CombatToggleData data = new CombatToggleData();
            data.deserializeNBT(new CompoundTag());

            assertFalse(data.isEnabled());
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, data.getLastToggleTick());
            assertFalse(data.hasTagRecord());
        }

        @Test
        @DisplayName("negative stored values normalise to sentinels")
        void negativesNormalise() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("schema", StateMigration.CURRENT_SCHEMA);
            tag.putLong("last_toggle_tick", -999L);
            tag.putLong("last_pvp_tick", -1L);
            tag.putLong("combat_tag_until_tick", -50L);

            CombatToggleData data = new CombatToggleData();
            data.deserializeNBT(tag);

            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, data.getLastToggleTick());
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, data.getLastPvpTick());
            assertEquals(TagPolicy.NO_TAG_TICK, data.getCombatTagUntilTick());
        }

        @Test
        @DisplayName("data from a newer schema loads rather than failing the player's login")
        void newerSchemaStillLoads() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("schema", StateMigration.CURRENT_SCHEMA + 1);
            tag.putBoolean("enabled", true);
            tag.putBoolean("initialized", true);
            tag.putLong("last_toggle_tick", 42L);

            CombatToggleData data = new CombatToggleData();
            data.deserializeNBT(tag);

            assertTrue(data.isEnabled());
            assertTrue(data.isInitialized());
            assertEquals(42L, data.getLastToggleTick());
        }
    }

    @Nested
    @DisplayName("copyFrom")
    class Clone {

        @Test
        @DisplayName("carries every field across a respawn")
        void carriesEveryField() {
            CombatToggleData source = new CombatToggleData();
            source.setEnabled(true);
            source.setInitialized(true);
            source.setSeenWelcome(true);
            source.setLastToggleTick(11L);
            source.setLastPvpTick(22L);
            source.setCombatTagUntilTick(33L);
            source.setTagExpiryNotified(true);
            source.markForcedByTag(true);

            CombatToggleData target = new CombatToggleData();
            target.copyFrom(source);

            assertTrue(target.isEnabled());
            assertTrue(target.isInitialized());
            assertTrue(target.hasSeenWelcome());
            assertEquals(11L, target.getLastToggleTick());
            assertEquals(22L, target.getLastPvpTick());
            assertEquals(33L, target.getCombatTagUntilTick());
            assertTrue(target.isTagExpiryNotified());
            assertTrue(target.isForcedByTag());
            assertTrue(target.isPreForceCombat());
        }
    }
}
