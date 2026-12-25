package com.runecraft.combattoggle.server;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Tracks the exact scoreboard team names created/owned by Combat Toggle so cleanup and group
 * exclusion never disturb foreign teams created by vanilla {@code /team} or other mods.
 */
public final class TeamOwnershipData extends SavedData {

    public static final String FILE_ID = "combattoggle_owned_teams";

    private final Set<String> ownedTeams = new LinkedHashSet<>();

    public TeamOwnershipData() {}

    public static TeamOwnershipData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(TeamOwnershipData::load, TeamOwnershipData::new, FILE_ID);
    }

    public static TeamOwnershipData load(CompoundTag tag) {
        TeamOwnershipData data = new TeamOwnershipData();
        ListTag list = tag.getList("teams", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            String name = list.getString(i);
            if (!name.isBlank()) data.ownedTeams.add(name);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (String name : ownedTeams) {
            list.add(StringTag.valueOf(name));
        }
        tag.put("teams", list);
        return tag;
    }

    public boolean owns(String teamName) {
        return teamName != null && ownedTeams.contains(teamName);
    }

    public void markOwned(String teamName) {
        if (teamName != null && !teamName.isBlank() && ownedTeams.add(teamName)) {
            setDirty();
        }
    }

    public void unmarkOwned(String teamName) {
        if (teamName != null && ownedTeams.remove(teamName)) {
            setDirty();
        }
    }

    public Set<String> allOwned() {
        return Collections.unmodifiableSet(ownedTeams);
    }
}
