package com.runecraft.combattoggle.server.group;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.policy.RegionBounds;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Overworld {@link SavedData} storing administrator-managed Combat Toggle groups.
 */
public final class GroupSavedData extends SavedData {

    public static final String FILE_ID = "combattoggle_groups";

    private final Map<String, ManagedGroup> groups = new LinkedHashMap<>();

    public GroupSavedData() {}

    public static GroupSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(GroupSavedData::new, GroupSavedData::load), FILE_ID);
    }

    public static GroupSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        GroupSavedData data = new GroupSavedData();
        ListTag list = tag.getList("groups", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            ManagedGroup g = ManagedGroup.load(list.getCompound(i));
            if (g == null) {
                CombatToggle.LOGGER.warn("Skipping malformed Combat Toggle group at index {}.", i);
                continue;
            }
            data.groups.put(g.id(), g);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (ManagedGroup g : groups.values()) {
            list.add(g.save());
        }
        tag.put("groups", list);
        return tag;
    }

    public Collection<ManagedGroup> all() {
        return Collections.unmodifiableCollection(groups.values());
    }

    public @Nullable ManagedGroup byId(String idOrName) {
        if (idOrName == null || idOrName.isBlank()) return null;
        String clean = idOrName.trim();
        if (clean.startsWith(ManagedGroup.PROVIDER_ID + ":")) {
            clean = clean.substring((ManagedGroup.PROVIDER_ID + ":").length());
        }
        String norm = RegionBounds.normalizeId(clean);
        if (norm != null) {
            ManagedGroup found = groups.get(norm);
            if (found != null) return found;
        }
        for (ManagedGroup g : groups.values()) {
            if (g.displayName().equalsIgnoreCase(clean)) return g;
        }
        return null;
    }

    public List<ManagedGroup> groupsFor(UUID playerId) {
        if (groups.isEmpty()) return List.of();
        List<ManagedGroup> out = new ArrayList<>();
        for (ManagedGroup g : groups.values()) {
            if (g.hasMember(playerId)) out.add(g);
        }
        return out;
    }

    public boolean create(ManagedGroup group) {
        if (groups.containsKey(group.id())) return false;
        groups.put(group.id(), group);
        setDirty();
        return true;
    }

    public @Nullable ManagedGroup delete(String idOrName) {
        ManagedGroup existing = byId(idOrName);
        if (existing == null) return null;
        groups.remove(existing.id());
        setDirty();
        return existing;
    }

    public void touch() {
        setDirty();
    }
}
