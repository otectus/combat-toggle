package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the only code in the mod that writes a file vanilla also owns.
 *
 * <p>A bad assumption about the playerdata layout here would silently corrupt someone's save, so the
 * tests work against a synthetic {@code .dat} built the way Forge actually writes one — capability
 * payloads under {@code ForgeCaps}, keyed by capability ID — and check that unrelated data survives.
 */
class OfflinePlayerEditsTest {

    private static final String FORGE_CAPS = "ForgeCaps";
    private static final String CAP_KEY = "combattoggle:state";

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        ServerRules.reset();
    }

    @AfterEach
    void tearDown() {
        ServerRules.reset();
    }

    /** A playerdata root shaped the way Forge writes one, including a foreign mod's capability. */
    private static CompoundTag playerDataRoot(CompoundTag ourCap) {
        CompoundTag caps = new CompoundTag();
        caps.put(CAP_KEY, ourCap);
        CompoundTag otherModCap = new CompoundTag();
        otherModCap.putInt("mana", 42);
        caps.put("someothermod:magic", otherModCap);

        CompoundTag root = new CompoundTag();
        root.put(FORGE_CAPS, caps);
        root.putInt("DataVersion", 3120);
        root.putFloat("Health", 17.0F);
        return root;
    }

    private static CompoundTag legacyCap(boolean enabled) {
        CompoundTag cap = new CompoundTag();
        cap.putBoolean("enabled", enabled);
        cap.putLong("last_toggle_tick", 0L);
        cap.putLong("combat_tag_until_tick", 0L);
        cap.putLong("last_pvp_tick", 0L);
        return cap;
    }

    @Test
    @DisplayName("reading applies the same schema-2 migration an online login would")
    void readAppliesMigration() {
        CombatToggleData data = OfflinePlayerEdits.readCapability(playerDataRoot(legacyCap(true)));

        assertTrue(data.isEnabled());
        assertEquals(CombatToggleData.NEVER, data.getLastPvpTick());
        assertEquals(0L, data.getRemainingCooldownTicks(100L), "no phantom cooldown after an offline edit");
    }

    @Test
    @DisplayName("reading a file with no Combat Toggle capability yields clean defaults")
    void readMissingCapability() {
        CompoundTag root = new CompoundTag();
        root.putFloat("Health", 20.0F);
        CombatToggleData data = OfflinePlayerEdits.readCapability(root);
        assertFalse(data.isEnabled());
        assertFalse(data.hasJoinedBefore());
    }

    @Test
    @DisplayName("each action mutates the right field and reports what it did")
    void mutateActions() {
        CombatToggleData combat = OfflinePlayerEdits.readCapability(playerDataRoot(legacyCap(true)));
        assertEquals("COMBAT -> PEACE", OfflinePlayerEdits.mutate(combat, OfflinePlayerEdits.Action.SET_PEACE));
        assertFalse(combat.isEnabled());
        assertFalse(combat.isPreTagEnabled());

        CombatToggleData peace = OfflinePlayerEdits.readCapability(playerDataRoot(legacyCap(false)));
        assertEquals("PEACE -> COMBAT", OfflinePlayerEdits.mutate(peace, OfflinePlayerEdits.Action.SET_COMBAT));
        assertTrue(peace.isEnabled());

        CombatToggleData cooled = new CombatToggleData();
        cooled.setLastPvpTick(1_000L);
        assertEquals("cooldown reset", OfflinePlayerEdits.mutate(cooled, OfflinePlayerEdits.Action.RESET_COOLDOWN));
        assertEquals(0L, cooled.getRemainingCooldownTicks(1_100L));

        CombatToggleData tagged = new CombatToggleData();
        tagged.setCombatTagUntilTick(5_000L);
        assertEquals("tag cleared", OfflinePlayerEdits.mutate(tagged, OfflinePlayerEdits.Action.UNTAG));
        assertFalse(tagged.isTagged(1_000L));
    }

    @Test
    @DisplayName("writing back preserves every other mod's capability data")
    void writePreservesForeignData() {
        CompoundTag root = playerDataRoot(legacyCap(false));
        CombatToggleData data = OfflinePlayerEdits.readCapability(root);
        OfflinePlayerEdits.mutate(data, OfflinePlayerEdits.Action.SET_COMBAT);
        OfflinePlayerEdits.writeCapability(root, data);

        assertEquals(42, root.getCompound(FORGE_CAPS).getCompound("someothermod:magic").getInt("mana"),
                "another mod's capability must be untouched");
        assertEquals(17.0F, root.getFloat("Health"), 0.001F, "vanilla player fields must be untouched");
        assertTrue(root.getCompound(FORGE_CAPS).getCompound(CAP_KEY).getBoolean("enabled"));
    }

    @Test
    @DisplayName("a full file round trip keeps the edit and leaves a usable backup")
    void fileRoundTripWithBackup() throws IOException {
        Path file = tempDir.resolve("0123abcd-0000-0000-0000-000000000000.dat");
        CompoundTag original = playerDataRoot(legacyCap(false));
        NbtIo.writeCompressed(original, file.toFile());

        CompoundTag root = NbtIo.readCompressed(file.toFile());
        CombatToggleData data = OfflinePlayerEdits.readCapability(root);
        OfflinePlayerEdits.mutate(data, OfflinePlayerEdits.Action.SET_COMBAT);
        OfflinePlayerEdits.writeCapability(root, data);
        OfflinePlayerEdits.writeAtomically(file, root);

        CompoundTag reloaded = NbtIo.readCompressed(file.toFile());
        assertTrue(OfflinePlayerEdits.readCapability(reloaded).isEnabled(), "the edit should have landed");
        assertEquals(42, reloaded.getCompound(FORGE_CAPS).getCompound("someothermod:magic").getInt("mana"));

        Path backup = tempDir.resolve("0123abcd-0000-0000-0000-000000000000.dat_ct_bak");
        assertTrue(Files.isRegularFile(backup), "a backup of the untouched original should exist");
        assertFalse(OfflinePlayerEdits.readCapability(NbtIo.readCompressed(backup.toFile())).isEnabled(),
                "the backup should hold the pre-edit state");

        Path temp = tempDir.resolve("0123abcd-0000-0000-0000-000000000000.dat_ct_tmp");
        assertFalse(Files.exists(temp), "the temp file should have been moved into place, not left behind");
    }
}
