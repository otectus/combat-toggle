package com.runecraft.combattoggle.server;

import com.mojang.authlib.GameProfile;
import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;

/**
 * Read/modify/write access to an <em>offline</em> player's Combat Toggle state, straight out of
 * {@code playerdata/<uuid>.dat}.
 *
 * <p>Operators previously had no way to fix a player's mode or clear a stuck cooldown unless that
 * player happened to be connected — which is exactly backwards, since the player usually logs off
 * <em>because</em> something is stuck.
 *
 * <p>This is the only code in the mod that writes a file vanilla also owns, so it is deliberately
 * cautious:
 * <ul>
 *   <li>it refuses outright if the player is online (their in-memory capability would overwrite the
 *       file on their next save, silently discarding the edit);</li>
 *   <li>it copies the untouched original to {@code <uuid>.dat_ct_bak} before writing, mirroring
 *       vanilla's own {@code .dat_old} convention;</li>
 *   <li>it writes to a temp file and moves it into place, so an interrupted write cannot leave a
 *       truncated {@code .dat} behind;</li>
 *   <li>it round-trips through {@link CombatToggleData}, so an untouched 1.2.0 file gets the same
 *       schema-2 migration an online login would give it.</li>
 * </ul>
 */
public final class OfflinePlayerEdits {

    private OfflinePlayerEdits() {}

    /** Forge stores attached capability NBT under this root, keyed by the capability's ID. */
    private static final String FORGE_CAPS = "ForgeCaps";
    private static final String CAP_KEY = CombatToggle.MODID + ":state";

    private static final String BACKUP_SUFFIX = ".dat_ct_bak";
    private static final String TEMP_SUFFIX = ".dat_ct_tmp";

    public enum Outcome { OK, UNKNOWN_PLAYER, PLAYER_ONLINE, NO_DATA, IO_ERROR }

    /**
     * @param outcome what happened
     * @param mode    the player's mode after the operation (meaningless unless {@code outcome == OK})
     * @param tagged  whether they are still tagged
     */
    public record Result(Outcome outcome, boolean mode, boolean tagged, String detail) {
        static Result fail(Outcome outcome) {
            return new Result(outcome, false, false, null);
        }
    }

    /** What to do to the offline record. */
    public enum Action { GET, SET_COMBAT, SET_PEACE, RESET_COOLDOWN, UNTAG }

    public static Result apply(MinecraftServer server, String playerName, Action action, String actor) {
        Optional<GameProfile> profile = server.getProfileCache() == null
                ? Optional.empty()
                : server.getProfileCache().get(playerName);
        if (profile.isEmpty()) return Result.fail(Outcome.UNKNOWN_PLAYER);

        UUID id = profile.get().getId();
        if (server.getPlayerList().getPlayer(id) != null) return Result.fail(Outcome.PLAYER_ONLINE);

        Path file = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(id + ".dat");
        if (!Files.isRegularFile(file)) return Result.fail(Outcome.NO_DATA);

        try {
            CompoundTag root = NbtIo.readCompressed(file.toFile());
            CombatToggleData data = readCapability(root);

            if (action == Action.GET) {
                return new Result(Outcome.OK, data.isEnabled(), data.getCombatTagUntilTick() != CombatToggleData.NEVER, null);
            }

            String change = mutate(data, action);
            writeCapability(root, data);
            writeAtomically(file, root);

            ToggleService.auditOffline(actor, playerName, com.runecraft.combattoggle.api.ChangeCause.ADMIN, change);
            return new Result(Outcome.OK, data.isEnabled(), false, change);
        } catch (IOException e) {
            CombatToggle.LOGGER.error("Failed to edit offline playerdata for {} ({})", playerName, id, e);
            return Result.fail(Outcome.IO_ERROR);
        }
    }

    /**
     * Pulls our capability out of a playerdata root. Round-tripping through {@link CombatToggleData}
     * means an untouched 1.2.0 file gets the same schema-2 migration an online login would give it.
     */
    static CombatToggleData readCapability(CompoundTag root) {
        CombatToggleData data = new CombatToggleData();
        data.deserializeNBT(root.getCompound(FORGE_CAPS).getCompound(CAP_KEY));
        return data;
    }

    /** Writes our capability back, leaving every other mod's capability data untouched. */
    static void writeCapability(CompoundTag root, CombatToggleData data) {
        CompoundTag caps = root.getCompound(FORGE_CAPS);
        caps.put(CAP_KEY, data.serializeNBT());
        root.put(FORGE_CAPS, caps);
    }

    /** @return a human-readable description of the change, for the audit log and the command reply */
    static String mutate(CombatToggleData data, Action action) {
        return switch (action) {
            case SET_COMBAT -> {
                String change = (data.isEnabled() ? "COMBAT" : "PEACE") + " -> COMBAT";
                data.setEnabled(true);
                data.setPreTagEnabled(true);
                yield change;
            }
            case SET_PEACE -> {
                String change = (data.isEnabled() ? "COMBAT" : "PEACE") + " -> PEACE";
                data.setEnabled(false);
                data.setPreTagEnabled(false);
                yield change;
            }
            case RESET_COOLDOWN -> {
                data.resetCooldown();
                yield "cooldown reset";
            }
            case UNTAG -> {
                data.clearTag();
                yield "tag cleared";
            }
            case GET -> "";
        };
    }

    /** Backup, write to a sibling temp file, then move it into place. */
    static void writeAtomically(Path file, CompoundTag root) throws IOException {
        Path backup = file.resolveSibling(file.getFileName().toString().replace(".dat", "") + BACKUP_SUFFIX);
        Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);

        Path temp = file.resolveSibling(file.getFileName().toString().replace(".dat", "") + TEMP_SUFFIX);
        NbtIo.writeCompressed(root, temp.toFile());
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            // Some filesystems (and some network mounts) can't do it atomically; the backup covers us.
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
