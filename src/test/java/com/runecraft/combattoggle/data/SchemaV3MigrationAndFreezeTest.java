package com.runecraft.combattoggle.data;

import com.runecraft.combattoggle.policy.CooldownPolicy;
import com.runecraft.combattoggle.policy.PolicySettings;
import com.runecraft.combattoggle.policy.TagPolicy;
import com.runecraft.combattoggle.server.OfflinePlayerEdits;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SchemaV3MigrationAndFreezeTest {

    @Test
    void migrates200SchemaV2Losslessly() {
        CompoundTag v2 = new CompoundTag();
        v2.putInt("schema", 2);
        v2.putBoolean("enabled", true);
        v2.putBoolean("initialized", true);
        v2.putLong("last_toggle_tick", 1200L);
        v2.putLong("last_pvp_tick", 1500L);
        v2.putLong("combat_tag_until_tick", 2100L);
        v2.putBoolean("tag_expiry_notified", false);
        v2.putBoolean("forced_by_tag", true);
        v2.putBoolean("pre_force_combat", false);
        v2.putBoolean("seen_welcome", true);

        CombatToggleData data = new CombatToggleData();
        data.deserializeNBT(v2);

        assertTrue(data.isEnabled());
        assertTrue(data.isInitialized());
        assertEquals(1200L, data.getLastToggleTick());
        assertEquals(1500L, data.getLastPvpTick());
        assertEquals(2100L, data.getCombatTagUntilTick());
        assertTrue(data.isForcedByTag());
        assertFalse(data.isPreForceCombat());
        assertTrue(data.hasSeenWelcome());
        assertEquals(0L, data.getFrozenTagRemainingTicks());
        assertFalse(data.isTaggedInArenaOnly());

        // Re-serializing writes schema v3 without losing any field
        CompoundTag v3 = data.serializeNBT();
        assertEquals(StateMigration.CURRENT_SCHEMA, v3.getInt("schema"));
        CombatToggleData reloaded = new CombatToggleData();
        reloaded.deserializeNBT(v3);
        assertTrue(reloaded.isEnabled());
        assertEquals(2100L, reloaded.getCombatTagUntilTick());
        assertTrue(reloaded.isForcedByTag());
    }

    @Test
    void freezeTagRestoresExactRemainingDurationOnceDespiteElapsedServerTime() {
        PolicySettings settings = PolicySettings.defaults();
        CombatToggleData data = new CombatToggleData();
        data.setCombatTagUntilTick(1000L + 600L); // 30s left at tick 1000

        // Player logs out at tick 1100 (500 ticks = 25s left)
        data.freezeForLogout(1100L, true, false, settings);
        assertEquals(TagPolicy.NO_TAG_TICK, data.getCombatTagUntilTick());
        assertEquals(500L, data.getFrozenTagRemainingTicks());

        // Save/load across server restart
        CompoundTag saved = data.serializeNBT();
        CombatToggleData loaded = new CombatToggleData();
        loaded.deserializeNBT(saved);

        // Player reconnects 100,000 ticks later -> exact 500 ticks restored once!
        assertTrue(loaded.thawForLogin(101_100L, settings));
        assertEquals(101_600L, loaded.getCombatTagUntilTick());
        assertEquals(500L, loaded.getCombatTagRemainingTicks(101_100L));
        assertEquals(0L, loaded.getFrozenTagRemainingTicks());

        // Second thaw is a no-op (never restores twice)
        assertFalse(loaded.thawForLogin(101_200L, settings));
        assertEquals(101_600L, loaded.getCombatTagUntilTick());
    }

    @Test
    void arenaEntryGraceDebouncePreventsBorderBounceInvulnerability() {
        CombatToggleData data = new CombatToggleData();
        // Enter arena at tick 1000: 5s (100 ticks) grace, 30s (600 ticks) debounce
        assertTrue(data.tryGrantArenaGrace(1000L, 100L, 600L));
        assertTrue(data.isArenaGraceActive(1050L));

        // Leave and immediately re-enter at tick 1120 (after grace ended, before debounce elapsed)
        data.clearArenaGrace();
        assertFalse(data.tryGrantArenaGrace(1120L, 100L, 600L));
        assertFalse(data.isArenaGraceActive(1120L));

        // After debounce window (tick 1600), grace can be granted again
        assertTrue(data.tryGrantArenaGrace(1600L, 100L, 600L));
        assertTrue(data.isArenaGraceActive(1650L));
    }

    @Test
    void offlinePlayerEditsPreservesUnrelatedNbtAndWritesBackup(@TempDir Path tempDir) throws Exception {
        CompoundTag root = new CompoundTag();
        root.putInt("XpLevel", 42);
        CompoundTag caps = new CompoundTag();
        CompoundTag otherMod = new CompoundTag();
        otherMod.putString("faction", "knights");
        caps.put("othermod:data", otherMod);
        root.put("ForgeCaps", caps);

        CombatToggleData initial = new CombatToggleData();
        initial.setEnabled(false);
        initial.setCombatTagUntilTick(5000L);
        initial.setLastPvpTick(4000L);
        OfflinePlayerEdits.writeCapability(root, initial);

        Path playerFile = tempDir.resolve("11111111-1111-1111-1111-111111111111.dat");
        net.minecraft.nbt.NbtIo.writeCompressed(root, playerFile.toFile());

        // Edit mode + untag + reset cooldown
        CompoundTag loadedRoot = net.minecraft.nbt.NbtIo.readCompressed(playerFile.toFile());
        CombatToggleData d = OfflinePlayerEdits.readCapability(loadedRoot);
        OfflinePlayerEdits.mutate(d, OfflinePlayerEdits.Action.SET_COMBAT);
        OfflinePlayerEdits.mutate(d, OfflinePlayerEdits.Action.UNTAG);
        OfflinePlayerEdits.mutate(d, OfflinePlayerEdits.Action.RESET_COOLDOWN);
        OfflinePlayerEdits.writeCapability(loadedRoot, d);
        OfflinePlayerEdits.writeAtomically(playerFile, loadedRoot);

        // Backup exists
        assertTrue(Files.isRegularFile(tempDir.resolve("11111111-1111-1111-1111-111111111111.dat_ct_bak")));

        // Verify written file preserves unrelated NBT & other mod's capability
        CompoundTag finalRoot = net.minecraft.nbt.NbtIo.readCompressed(playerFile.toFile());
        assertEquals(42, finalRoot.getInt("XpLevel"));
        assertEquals("knights", finalRoot.getCompound("ForgeCaps").getCompound("othermod:data").getString("faction"));

        CombatToggleData finalData = OfflinePlayerEdits.readCapability(finalRoot);
        assertTrue(finalData.isEnabled());
        assertFalse(finalData.hasTagRecord());
        assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, finalData.getLastPvpTick());
    }
}
