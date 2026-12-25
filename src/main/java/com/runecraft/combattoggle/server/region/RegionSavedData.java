package com.runecraft.combattoggle.server.region;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.policy.RegionSpatialIndex;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-dimension region storage backed by {@link RegionSpatialIndex} for O(1) hot-path lookups
 * without expanding huge regions per chunk.
 *
 * <p>Malformed NBT entries are rejected individually with warnings without wiping valid regions.
 */
public final class RegionSavedData extends SavedData {

    public static final String FILE_ID = "combattoggle_regions";

    private final Map<String, CombatRegion> byId = new LinkedHashMap<>();
    private List<CombatRegion> sortedRegions = List.of();
    private RegionSpatialIndex spatialIndex = RegionSpatialIndex.empty();

    public RegionSavedData() {}

    public static RegionSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(RegionSavedData::load, RegionSavedData::new, FILE_ID);
    }

    public static RegionSavedData load(CompoundTag tag) {
        RegionSavedData data = new RegionSavedData();
        ListTag list = tag.getList("regions", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CombatRegion loaded = CombatRegion.load(list.getCompound(i));
            if (loaded == null) {
                CombatToggle.LOGGER.warn("Skipping malformed Combat Toggle region entry at index {}", i);
                continue;
            }
            if (data.byId.containsKey(loaded.getId())) {
                CombatToggle.LOGGER.warn("Skipping duplicate Combat Toggle region id '{}'", loaded.getId());
                continue;
            }
            data.byId.put(loaded.getId(), loaded);
        }
        data.rebuildIndex();
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (CombatRegion r : sortedRegions) {
            list.add(r.save());
        }
        tag.put("regions", list);
        return tag;
    }

    public List<CombatRegion> getRegions() {
        return sortedRegions;
    }

    public RegionSpatialIndex index() {
        return spatialIndex;
    }

    public boolean isEmpty() {
        return byId.isEmpty();
    }

    public int size() {
        return byId.size();
    }

    public @Nullable CombatRegion byIdOrName(String idOrName) {
        if (idOrName == null || idOrName.isBlank()) return null;
        String norm = RegionBounds.normalizeId(idOrName);
        if (norm != null) {
            CombatRegion exact = byId.get(norm);
            if (exact != null) return exact;
        }
        for (CombatRegion r : byId.values()) {
            if (r.getDisplayName().equalsIgnoreCase(idOrName.trim())) return r;
        }
        return null;
    }

    /** 2.0.0-compatible alias. */
    public @Nullable CombatRegion byName(String name) {
        return byIdOrName(name);
    }

    public boolean add(CombatRegion region) {
        if (region == null || byId.containsKey(region.getId())) return false;
        byId.put(region.getId(), region);
        rebuildIndex();
        setDirty();
        return true;
    }

    public boolean putOrReplace(CombatRegion region) {
        if (region == null) return false;
        byId.put(region.getId(), region);
        rebuildIndex();
        setDirty();
        return true;
    }

    public @Nullable CombatRegion removeAndReturn(String idOrName) {
        CombatRegion existing = byIdOrName(idOrName);
        if (existing == null) return null;
        byId.remove(existing.getId());
        rebuildIndex();
        setDirty();
        return existing;
    }

    public boolean remove(String name) {
        return removeAndReturn(name) != null;
    }

    public @Nullable RegionBounds firstBoundsAt(double x, double y, double z) {
        return spatialIndex.firstAt(x, y, z);
    }

    public @Nullable CombatRegion firstAt(double x, double y, double z) {
        RegionBounds hit = spatialIndex.firstAt(x, y, z);
        return hit == null ? null : byId.get(hit.id());
    }

    public List<RegionBounds> allBoundsAt(double x, double y, double z) {
        return spatialIndex.allAt(x, y, z);
    }

    private void rebuildIndex() {
        if (byId.isEmpty()) {
            sortedRegions = List.of();
            spatialIndex = RegionSpatialIndex.empty();
            return;
        }
        List<RegionBounds> allBounds = new ArrayList<>(byId.size());
        for (CombatRegion r : byId.values()) {
            allBounds.add(r.toBounds());
        }
        spatialIndex = RegionSpatialIndex.build(allBounds);

        List<CombatRegion> sorted = new ArrayList<>(allBounds.size());
        for (RegionBounds b : spatialIndex.all()) {
            CombatRegion cr = byId.get(b.id());
            if (cr != null) sorted.add(cr);
        }
        sortedRegions = Collections.unmodifiableList(sorted);
    }
}
