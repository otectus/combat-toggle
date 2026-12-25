package com.runecraft.combattoggle.server;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Remembers which scoreboard teams Combat Toggle created, persisted with the world.
 *
 * <p>Without this the mod could only guess at ownership from the configured names, which fails in
 * both directions. A team that already existed under the configured name — an operator's own
 * {@code ct_combat}, or another mod's — would be silently repainted and have its friendly-fire
 * rules rewritten. And renaming the teams in the config orphaned the previous ones: the old names
 * were no longer configured, so nothing recognised the leftover teams or the players still in them.
 *
 * <p>Recording the names actually created makes both cases decidable: a configured name we do not
 * own is a collision to report rather than something to take over, and an owned name that is no
 * longer configured is an orphan to clean up.
 */
public final class TeamOwnershipData extends SavedData {

    private static final String FILE_ID = "combattoggle_teams";
    private static final String KEY_OWNED = "owned_teams";

    private final Set<String> ownedTeams = new LinkedHashSet<>();

    public TeamOwnershipData() {}

    private TeamOwnershipData(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = tag.getList(KEY_OWNED, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            ownedTeams.add(list.getString(i));
        }
    }

    /** Loads or creates the record. Stored against the overworld, like other world-scoped data. */
    public static TeamOwnershipData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(TeamOwnershipData::new, TeamOwnershipData::new), FILE_ID);
    }

    /** An immutable view of the team names this mod created. */
    public Set<String> owned() {
        return Set.copyOf(ownedTeams);
    }

    public boolean owns(String teamName) {
        return ownedTeams.contains(teamName);
    }

    public void markOwned(String teamName) {
        if (ownedTeams.add(teamName)) setDirty();
    }

    public void markNotOwned(String teamName) {
        if (ownedTeams.remove(teamName)) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (String name : ownedTeams) {
            list.add(StringTag.valueOf(name));
        }
        tag.put(KEY_OWNED, list);
        return tag;
    }
}
