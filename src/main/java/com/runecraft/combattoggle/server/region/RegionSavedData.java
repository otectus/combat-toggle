package com.runecraft.combattoggle.server.region;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.RegionPolicy;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.policy.RegionSpatialIndex;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-dimension durable PvP region store, backed by vanilla {@link SavedData}
 * ({@code <dimension>/data/combattoggle_regions.dat}) and indexed by {@link RegionSpatialIndex}.
 *
 * <p>Malformed or unknown entries are rejected with clear logs without wiping valid regions.
 */
public final class RegionSavedData extends SavedData {

    public static final String FILE_ID = "combattoggle_regions";

    private final Map<String, RegionBounds> byId = new LinkedHashMap<>();
    private RegionSpatialIndex index = RegionSpatialIndex.empty();

    public RegionSavedData() {}

    public static RegionSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(RegionSavedData::new, RegionSavedData::load), FILE_ID);
    }

    public static RegionSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        RegionSavedData data = new RegionSavedData();
        ListTag list = tag.getList("regions", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            RegionBounds parsed = readRegion(list.getCompound(i), i);
            if (parsed == null) continue;
            if (data.byId.containsKey(parsed.id())) {
                CombatToggle.LOGGER.warn("Duplicate Combat Toggle region id '{}' in saved data; keeping first entry.", parsed.id());
                continue;
            }
            data.byId.put(parsed.id(), parsed);
        }
        data.rebuildIndex();
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (RegionBounds r : index.all()) {
            list.add(writeRegion(r));
        }
        tag.put("regions", list);
        return tag;
    }

    public RegionSpatialIndex index() {
        return index;
    }

    public List<RegionBounds> getRegions() {
        return index.all();
    }

    public int size() {
        return byId.size();
    }

    public @Nullable RegionBounds byId(String idOrName) {
        if (idOrName == null || idOrName.isBlank()) return null;
        String norm = RegionBounds.normalizeId(idOrName);
        if (norm != null) {
            RegionBounds exact = byId.get(norm);
            if (exact != null) return exact;
        }
        for (RegionBounds r : byId.values()) {
            if (r.displayName().equalsIgnoreCase(idOrName.trim())) return r;
        }
        return null;
    }

    public boolean add(RegionBounds region) {
        if (byId.containsKey(region.id())) return false;
        byId.put(region.id(), region);
        rebuildIndex();
        setDirty();
        return true;
    }

    public boolean replace(RegionBounds updated) {
        if (!byId.containsKey(updated.id())) return false;
        byId.put(updated.id(), updated);
        rebuildIndex();
        setDirty();
        return true;
    }

    public boolean remove(String idOrName) {
        RegionBounds found = byId(idOrName);
        if (found == null) return false;
        byId.remove(found.id());
        rebuildIndex();
        setDirty();
        return true;
    }

    private void rebuildIndex() {
        this.index = RegionSpatialIndex.build(byId.values());
    }

    private static CompoundTag writeRegion(RegionBounds r) {
        CompoundTag t = new CompoundTag();
        t.putString("id", r.id());
        t.putString("name", r.displayName());
        t.putInt("min_x", r.minX());
        t.putInt("min_y", r.minY());
        t.putInt("min_z", r.minZ());
        t.putInt("max_x", r.maxX());
        t.putInt("max_y", r.maxY());
        t.putInt("max_z", r.maxZ());
        t.putString("policy", r.policy().name());
        // Preserve legacy "rule" key for cross-version clarity
        t.putString("rule", r.policy().name());
        t.putInt("priority", r.priority());
        if (!r.allowedGroups().isEmpty()) {
            ListTag groups = new ListTag();
            for (String g : r.allowedGroups()) {
                groups.add(StringTag.valueOf(g));
            }
            t.put("allowed_groups", groups);
        }
        if (r.exitRestrictedWhileTagged()) {
            t.putBoolean("exit_restricted", true);
        }
        return t;
    }

    private static @Nullable RegionBounds readRegion(CompoundTag t, int slot) {
        String rawId = t.contains("id", Tag.TAG_STRING) ? t.getString("id") : t.getString("name");
        String id = RegionBounds.normalizeId(rawId);
        if (id == null) {
            CombatToggle.LOGGER.warn("Skipping malformed Combat Toggle region at index {}: missing/invalid id '{}'.", slot, rawId);
            return null;
        }
        if (!t.contains("min_x", Tag.TAG_INT) || !t.contains("max_x", Tag.TAG_INT)
                || !t.contains("min_y", Tag.TAG_INT) || !t.contains("max_y", Tag.TAG_INT)
                || !t.contains("min_z", Tag.TAG_INT) || !t.contains("max_z", Tag.TAG_INT)) {
            CombatToggle.LOGGER.warn("Skipping malformed Combat Toggle region '{}': incomplete integer bounds.", id);
            return null;
        }

        String rawPolicy = t.contains("policy", Tag.TAG_STRING) ? t.getString("policy") : t.getString("rule");
        RegionPolicy policy = RegionPolicy.parse(rawPolicy);
        if (policy == null) {
            CombatToggle.LOGGER.warn("Skipping Combat Toggle region '{}': unknown policy '{}'.", id, rawPolicy);
            return null;
        }

        String displayName = t.contains("name", Tag.TAG_STRING) && !t.getString("name").isBlank()
                ? t.getString("name") : id;
        int priority = t.getInt("priority");

        Set<String> groups = new LinkedHashSet<>();
        if (t.contains("allowed_groups", Tag.TAG_LIST)) {
            ListTag gl = t.getList("allowed_groups", Tag.TAG_STRING);
            for (int i = 0; i < gl.size(); i++) {
                String g = gl.getString(i).trim();
                if (!g.isEmpty()) groups.add(g);
            }
        }
        boolean exitRestricted = t.getBoolean("exit_restricted");

        try {
            return new RegionBounds(
                    id, displayName,
                    t.getInt("min_x"), t.getInt("min_y"), t.getInt("min_z"),
                    t.getInt("max_x"), t.getInt("max_y"), t.getInt("max_z"),
                    policy, priority, groups, exitRestricted);
        } catch (IllegalArgumentException e) {
            CombatToggle.LOGGER.warn("Skipping invalid Combat Toggle region '{}': {}", id, e.getMessage());
            return null;
        }
    }
}
