package com.runecraft.combattoggle.policy;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Spatial index for PvP regions inside a single dimension.
 *
 * <p>Small and medium regions are indexed into coarse 64x64 XZ buckets ({@code CELL_SHIFT = 6}).
 * Very large regions whose footprint exceeds {@link #MAX_CELLS_PER_REGION} are placed in a compact
 * {@code largeRegions} list instead of expanding into thousands of per-chunk entries.
 *
 * <p>All bucket lists and the large-region list are pre-sorted in {@link RegionBounds#PRECEDENCE_ORDER},
 * so hot-path lookups allocate zero objects and never depend on insertion or hash-map order.
 */
public final class RegionSpatialIndex {

    /** 2^6 = 64 blocks per spatial cell on X and Z. */
    public static final int CELL_SHIFT = 6;
    /** Regions spanning more than 64 cells (e.g. >512x512) stay unexpanded in {@code largeRegions}. */
    public static final int MAX_CELLS_PER_REGION = 64;

    private final List<RegionBounds> allSorted;
    private final Map<Long, List<RegionBounds>> buckets;
    private final List<RegionBounds> largeRegions;

    private RegionSpatialIndex(List<RegionBounds> allSorted,
                               Map<Long, List<RegionBounds>> buckets,
                               List<RegionBounds> largeRegions) {
        this.allSorted = allSorted;
        this.buckets = buckets;
        this.largeRegions = largeRegions;
    }

    public static RegionSpatialIndex empty() {
        return new RegionSpatialIndex(List.of(), Map.of(), List.of());
    }

    public static RegionSpatialIndex build(Collection<RegionBounds> regions) {
        if (regions == null || regions.isEmpty()) return empty();

        List<RegionBounds> sorted = new ArrayList<>(regions);
        sorted.sort(RegionBounds.PRECEDENCE_ORDER);

        Map<Long, List<RegionBounds>> map = new HashMap<>();
        List<RegionBounds> large = new ArrayList<>();

        for (RegionBounds r : sorted) {
            int minCx = r.minX() >> CELL_SHIFT;
            int maxCx = (r.maxX() + 1) >> CELL_SHIFT;
            int minCz = r.minZ() >> CELL_SHIFT;
            int maxCz = (r.maxZ() + 1) >> CELL_SHIFT;

            long spanX = (long) maxCx - (long) minCx + 1L;
            long spanZ = (long) maxCz - (long) minCz + 1L;
            if (spanX > MAX_CELLS_PER_REGION || spanZ > MAX_CELLS_PER_REGION || (spanX * spanZ) > MAX_CELLS_PER_REGION) {
                large.add(r);
            } else {
                for (int cx = minCx; cx <= maxCx; cx++) {
                    for (int cz = minCz; cz <= maxCz; cz++) {
                        map.computeIfAbsent(packCell(cx, cz), k -> new ArrayList<>(2)).add(r);
                    }
                }
            }
        }

        // Because `sorted` is already in PRECEDENCE_ORDER and we iterate it in order, every bucket
        // list and `large` are already sorted in PRECEDENCE_ORDER!
        return new RegionSpatialIndex(
                Collections.unmodifiableList(sorted),
                map,
                Collections.unmodifiableList(large));
    }

    public boolean isEmpty() {
        return allSorted.isEmpty();
    }

    public int size() {
        return allSorted.size();
    }

    public List<RegionBounds> all() {
        return allSorted;
    }

    public int largeRegionCount() {
        return largeRegions.size();
    }

    /**
     * Highest-precedence region containing {@code (x, y, z)}, or null if none.
     * Zero heap allocations on the hot path.
     */
    public @Nullable RegionBounds firstAt(double x, double y, double z) {
        if (allSorted.isEmpty()) return null;

        int cx = floorDiv64(x);
        int cz = floorDiv64(z);
        RegionBounds best = null;

        List<RegionBounds> cell = buckets.get(packCell(cx, cz));
        if (cell != null) {
            for (int i = 0, n = cell.size(); i < n; i++) {
                RegionBounds candidate = cell.get(i);
                if (candidate.contains(x, y, z)) {
                    best = candidate;
                    break; // sorted in PRECEDENCE_ORDER
                }
            }
        }

        for (int i = 0, n = largeRegions.size(); i < n; i++) {
            RegionBounds candidate = largeRegions.get(i);
            if (best != null && RegionBounds.PRECEDENCE_ORDER.compare(candidate, best) >= 0) {
                break; // cannot beat `best`
            }
            if (candidate.contains(x, y, z)) {
                best = candidate;
                break;
            }
        }
        return best;
    }

    /** All regions covering {@code (x, y, z)}, sorted in deterministic precedence order. */
    public List<RegionBounds> allAt(double x, double y, double z) {
        if (allSorted.isEmpty()) return List.of();
        List<RegionBounds> matches = new ArrayList<>();
        int cx = floorDiv64(x);
        int cz = floorDiv64(z);
        List<RegionBounds> cell = buckets.get(packCell(cx, cz));
        if (cell != null) {
            for (RegionBounds r : cell) {
                if (r.contains(x, y, z)) matches.add(r);
            }
        }
        for (RegionBounds r : largeRegions) {
            if (r.contains(x, y, z)) matches.add(r);
        }
        matches.sort(RegionBounds.PRECEDENCE_ORDER);
        return matches;
    }

    /** Returns every existing region (other than {@code target.id()}) that overlaps {@code target}. */
    public List<RegionBounds> findOverlaps(RegionBounds target) {
        if (allSorted.isEmpty()) return List.of();
        List<RegionBounds> out = new ArrayList<>();
        for (RegionBounds existing : allSorted) {
            if (existing.id().equals(target.id())) continue;
            if (existing.intersects(target)) out.add(existing);
        }
        return out;
    }

    /**
     * Returns overlapping regions that share the exact same numeric priority as {@code target}
     * with a different policy — operators should set explicit priorities to make intent obvious.
     */
    public List<RegionBounds> findAmbiguousOverlaps(RegionBounds target) {
        if (allSorted.isEmpty()) return List.of();
        List<RegionBounds> out = new ArrayList<>();
        for (RegionBounds existing : allSorted) {
            if (existing.id().equals(target.id())) continue;
            if (existing.intersects(target)
                    && existing.priority() == target.priority()
                    && existing.policy() != target.policy()) {
                out.add(existing);
            }
        }
        return out;
    }

    private static int floorDiv64(double coord) {
        return ((int) Math.floor(coord)) >> CELL_SHIFT;
    }

    private static long packCell(int cx, int cz) {
        return (((long) cx) << 32) | (cz & 0xFFFFFFFFL);
    }
}
