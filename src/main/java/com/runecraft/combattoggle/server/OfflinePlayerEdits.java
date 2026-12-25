package com.runecraft.combattoggle.server;

import com.mojang.authlib.GameProfile;
import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.policy.CooldownPolicy;
import com.runecraft.combattoggle.policy.TagPolicy;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.attachment.AttachmentHolder;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;

/**
 * Safe offline playerdata editor ({@code playerdata/<uuid>.dat}) for NeoForge 1.21.1.
 *
 * <p>Reads and writes NeoForge {@link AttachmentHolder#ATTACHMENTS_NBT_KEY} under
 * {@code combattoggle:combat_toggle_data}, with legacy read fallback from Forge 1.20.1's
 * {@code ForgeCaps/combattoggle:state} when inspecting upgraded worlds.
 */
public final class OfflinePlayerEdits {

    private OfflinePlayerEdits() {}

    private static final String ATTACHMENTS_KEY = AttachmentHolder.ATTACHMENTS_NBT_KEY;
    private static final String ATTACHMENT_ID = CombatToggle.MODID + ":combat_toggle_data";
    private static final String LEGACY_FORGE_CAPS = "ForgeCaps";
    private static final String LEGACY_CAP_KEY = CombatToggle.MODID + ":state";

    private static final String BACKUP_SUFFIX = ".dat_ct_bak";
    private static final String TEMP_SUFFIX = ".dat_ct_tmp";

    public enum Outcome { OK, UNKNOWN_PLAYER, PLAYER_ONLINE, NO_DATA, IO_ERROR }

    public enum Action { GET, SET_COMBAT, SET_PEACE, RESET_COOLDOWN, UNTAG }

    public record Result(Outcome outcome, boolean mode, boolean tagged, String detail) {
        static Result fail(Outcome outcome) {
            return new Result(outcome, false, false, null);
        }
    }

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
            CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            CombatToggleData data = readCapability(root);

            if (action == Action.GET) {
                boolean hasTag = data.hasTagRecord() || data.getFrozenTagRemainingTicks() > 0L;
                return new Result(Outcome.OK, data.isEnabled(), hasTag, null);
            }

            String change = mutate(data, action);
            writeCapability(root, data);
            writeAtomically(file, root);

            if (CTConfig.server().auditLog()) {
                CombatToggle.LOGGER.info("[audit] actor={} target={} ({}) (offline) origin=ADMIN change={}",
                        actor, playerName, id, change);
            }
            return new Result(Outcome.OK, data.isEnabled(), false, change);
        } catch (IOException e) {
            CombatToggle.LOGGER.error("Failed to edit offline playerdata for {} ({})", playerName, id, e);
            return Result.fail(Outcome.IO_ERROR);
        }
    }

    public static CombatToggleData readCapability(CompoundTag root) {
        CombatToggleData data = new CombatToggleData();
        CompoundTag attachments = root.getCompound(ATTACHMENTS_KEY);
        if (attachments.contains(ATTACHMENT_ID)) {
            data.loadNbt(attachments.getCompound(ATTACHMENT_ID));
        } else {
            // Fallback read for worlds upgraded from Forge 1.20.1
            CompoundTag legacyCaps = root.getCompound(LEGACY_FORGE_CAPS);
            if (legacyCaps.contains(LEGACY_CAP_KEY)) {
                data.loadNbt(legacyCaps.getCompound(LEGACY_CAP_KEY));
            }
        }
        return data;
    }

    public static void writeCapability(CompoundTag root, CombatToggleData data) {
        CompoundTag attachments = root.getCompound(ATTACHMENTS_KEY);
        attachments.put(ATTACHMENT_ID, data.saveNbt());
        root.put(ATTACHMENTS_KEY, attachments);
    }

    public static String mutate(CombatToggleData data, Action action) {
        return switch (action) {
            case SET_COMBAT -> {
                String change = (data.isEnabled() ? "COMBAT" : "PEACE") + " -> COMBAT";
                data.setEnabled(true);
                data.setInitialized(true);
                data.clearForcedByTag();
                yield change;
            }
            case SET_PEACE -> {
                String change = (data.isEnabled() ? "COMBAT" : "PEACE") + " -> PEACE";
                data.setEnabled(false);
                data.setInitialized(true);
                data.clearForcedByTag();
                yield change;
            }
            case RESET_COOLDOWN -> {
                data.setLastToggleTick(CooldownPolicy.NO_ACTIVITY_TICK);
                data.setLastPvpTick(CooldownPolicy.NO_ACTIVITY_TICK);
                yield "cooldown reset";
            }
            case UNTAG -> {
                data.setCombatTagUntilTick(TagPolicy.NO_TAG_TICK);
                data.setFrozenTagRemainingTicks(0L);
                data.setTagExpiryNotified(true);
                data.clearForcedByTag();
                data.setTaggedInArenaOnly(false);
                yield "tag cleared";
            }
            case GET -> "";
        };
    }

    public static void writeAtomically(Path file, CompoundTag root) throws IOException {
        Path backup = file.resolveSibling(file.getFileName().toString().replace(".dat", "") + BACKUP_SUFFIX);
        Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);

        Path temp = file.resolveSibling(file.getFileName().toString().replace(".dat", "") + TEMP_SUFFIX);
        NbtIo.writeCompressed(root, temp);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
