package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.RegionPolicy;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RegionSpatialIndexTest {

    @Test
    void normalizesSwappedAndNegativeCoordinatesWithExactInclusiveEdges() {
        RegionBounds r = new RegionBounds("neg", "Neg Arena",
                -10, 80, -20, -30, 60, -5,
                RegionPolicy.FORCE_COMBAT, 5, Set.of(), false);
        assertEquals(-30, r.minX());
        assertEquals(-10, r.maxX());
        assertEquals(60, r.minY());
        assertEquals(80, r.maxY());
        assertEquals(-20, r.minZ());
        assertEquals(-5, r.maxZ());

        assertTrue(r.contains(-30.0, 60.0, -20.0));
        assertTrue(r.contains(-9.0, 81.0, -4.0)); // max + 1 inclusive edge
        assertFalse(r.contains(-30.001, 60.0, -20.0));
        assertFalse(r.contains(-8.999, 80.0, -5.0));
    }

    @Test
    void deterministicOverlapPrecedenceIndependentOfInsertionOrder() {
        List<RegionBounds> regions = List.of(
                new RegionBounds("a_combat", "A", 0, 0, 0, 50, 50, 50, RegionPolicy.FORCE_COMBAT, 10, Set.of(), false),
                new RegionBounds("b_normal", "B", 0, 0, 0, 50, 50, 50, RegionPolicy.NORMAL, 10, Set.of(), false),
                new RegionBounds("c_optional", "C", 0, 0, 0, 50, 50, 50, RegionPolicy.OPTIONAL_CONSENT, 10, Set.of(), false),
                new RegionBounds("z_safe", "Z", 0, 0, 0, 50, 50, 50, RegionPolicy.FORCE_PEACE, 10, Set.of(), false),
                new RegionBounds("low_safe", "Low", 0, 0, 0, 50, 50, 50, RegionPolicy.FORCE_PEACE, 5, Set.of(), false)
        );

        Random rng = new Random(42L);
        for (int trial = 0; trial < 20; trial++) {
            List<RegionBounds> shuffled = new ArrayList<>(regions);
            Collections.shuffle(shuffled, rng);
            RegionSpatialIndex index = RegionSpatialIndex.build(shuffled);

            // At equal priority 10, FORCE_PEACE strictly wins over OPTIONAL_CONSENT, NORMAL, FORCE_COMBAT
            RegionBounds winner = index.firstAt(25.5, 25.5, 25.5);
            assertNotNull(winner);
            assertEquals("z_safe", winner.id());

            List<RegionBounds> all = index.allAt(25.5, 25.5, 25.5);
            assertEquals(List.of("z_safe", "c_optional", "b_normal", "a_combat", "low_safe"),
                    all.stream().map(RegionBounds::id).toList());
        }

        // Ambiguous overlap detection catches same-priority conflicting policies
        RegionSpatialIndex idx = RegionSpatialIndex.build(regions);
        List<RegionBounds> amb = idx.findAmbiguousOverlaps(regions.get(0));
        assertEquals(3, amb.size());
    }

    @Test
    void largeRegionsDoNotExpandIntoThousandsOfBuckets() {
        RegionBounds huge = new RegionBounds("world_safe", "Huge",
                -10000, -64, -10000, 10000, 320, 10000, RegionPolicy.FORCE_PEACE, 0, Set.of(), false);
        RegionBounds smallArena = new RegionBounds("pit", "Pit",
                100, 60, 100, 140, 90, 140, RegionPolicy.FORCE_COMBAT, 10, Set.of(), false);

        RegionSpatialIndex index = RegionSpatialIndex.build(List.of(huge, smallArena));
        assertEquals(1, index.largeRegionCount());
        assertEquals("pit", index.firstAt(120, 70, 120).id());
        assertEquals("world_safe", index.firstAt(-5000, 64, 5000).id());
    }

    @Test
    void scaleBenchmarkThousandRegionsFastHotPath() {
        List<RegionBounds> regions = new ArrayList<>(1005);
        for (int i = 0; i < 1000; i++) {
            int bx = (i % 50) * 100;
            int bz = (i / 50) * 100;
            regions.add(new RegionBounds("r_" + i, "Region " + i,
                    bx, 0, bz, bx + 40, 128, bz + 40,
                    (i % 2 == 0) ? RegionPolicy.FORCE_COMBAT : RegionPolicy.FORCE_PEACE,
                    i % 10, Set.of(), false));
        }
        // Plus 5 huge overlay regions
        for (int i = 0; i < 5; i++) {
            regions.add(new RegionBounds("huge_" + i, "Huge " + i,
                    -5000, -64, -5000, 5000, 320, 5000, RegionPolicy.NORMAL, -10, Set.of(), false));
        }

        RegionSpatialIndex index = RegionSpatialIndex.build(regions);
        assertEquals(1005, index.size());
        assertEquals(5, index.largeRegionCount());

        // Warmup
        int hits = 0;
        for (int i = 0; i < 20_000; i++) {
            if (index.firstAt((i * 17) % 5000, 64, (i * 31) % 2000) != null) hits++;
        }
        assertTrue(hits > 0);

        long startNs = System.nanoTime();
        int measuredHits = 0;
        final int iterations = 100_000;
        for (int i = 0; i < iterations; i++) {
            if (index.firstAt((i * 17) % 5000, 64, (i * 31) % 2000) != null) measuredHits++;
        }
        long elapsedNs = System.nanoTime() - startNs;
        double nsPerLookup = (double) elapsedNs / iterations;
        assertTrue(measuredHits > 0);
        // Must stay comfortably sub-microsecond even with 1,005 regions (well under 5,000 ns ceiling for CI safety)
        assertTrue(nsPerLookup < 5000.0, "Spatial lookup too slow: " + nsPerLookup + " ns/lookup");
    }
}
