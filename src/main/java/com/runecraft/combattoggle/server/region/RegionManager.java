package com.runecraft.combattoggle.server.region;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.policy.RegionBounds;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Facade over per-dimension {@link RegionSavedData} and spatial lookups.
 *
 * <p>Short-circuits in a single volatile int read when no regions exist. Never loads chunks.
 */
public final class RegionManager {

    private RegionManager() {}

    private static volatile int totalRegions = 0;

    /** Vanilla-client admin selection corners (no wand item required). */
    public static final class CornerSelection {
        public ResourceKey<Level> dimension;
        public BlockPos pos1;
        public BlockPos pos2;
    }

    private static final Map<UUID, CornerSelection> SELECTIONS = new HashMap<>();

    public static boolean anyRegionsDefined() {
        return totalRegions > 0;
    }

    public static int totalRegionCount() {
        return totalRegions;
    }

    public static @Nullable RegionBounds regionAt(ServerLevel level, double x, double y, double z) {
        if (totalRegions == 0) return null;
        return RegionSavedData.get(level).index().firstAt(x, y, z);
    }

    public static @Nullable RegionBounds regionAt(Entity entity) {
        if (entity == null || !(entity.level() instanceof ServerLevel level)) return null;
        return regionAt(level, entity.getX(), entity.getY(), entity.getZ());
    }

    public static List<RegionBounds> allAt(ServerLevel level, double x, double y, double z) {
        if (totalRegions == 0) return List.of();
        return RegionSavedData.get(level).index().allAt(x, y, z);
    }

    public static boolean isInSpawnSafe(ServerLevel level, double x, double z) {
        int radius = CTConfig.server().spawnSafeRadius();
        if (radius <= 0 || level.dimension() != Level.OVERWORLD) return false;
        BlockPos spawn = level.getSharedSpawnPos();
        double dx = x - spawn.getX();
        double dz = z - spawn.getZ();
        return (dx * dx + dz * dz) <= CTConfig.server().spawnSafeRadiusSq();
    }

    public static List<RegionBounds> list(ServerLevel level) {
        return RegionSavedData.get(level).getRegions();
    }

    public static @Nullable RegionBounds byId(ServerLevel level, String idOrName) {
        return RegionSavedData.get(level).byId(idOrName);
    }

    public static List<RegionBounds> findOverlaps(ServerLevel level, RegionBounds region) {
        return RegionSavedData.get(level).index().findOverlaps(region);
    }

    public static List<RegionBounds> findAmbiguousOverlaps(ServerLevel level, RegionBounds region) {
        return RegionSavedData.get(level).index().findAmbiguousOverlaps(region);
    }

    public static boolean add(ServerLevel level, RegionBounds region) {
        boolean ok = RegionSavedData.get(level).add(region);
        if (ok) {
            totalRegions++;
            logAmbiguousOverlaps(level, region);
        }
        return ok;
    }

    public static boolean update(ServerLevel level, RegionBounds updated) {
        boolean ok = RegionSavedData.get(level).replace(updated);
        if (ok) {
            logAmbiguousOverlaps(level, updated);
        }
        return ok;
    }

    public static boolean remove(ServerLevel level, String idOrName) {
        boolean ok = RegionSavedData.get(level).remove(idOrName);
        if (ok && totalRegions > 0) totalRegions--;
        return ok;
    }

    private static void logAmbiguousOverlaps(ServerLevel level, RegionBounds region) {
        List<RegionBounds> ambiguous = findAmbiguousOverlaps(level, region);
        if (!ambiguous.isEmpty()) {
            String names = String.join(", ", ambiguous.stream().map(RegionBounds::id).toList());
            CombatToggle.LOGGER.warn(
                    "Region '{}' ({}, priority {}) overlaps with equal-priority region(s) [{}] in {}. "
                            + "Deterministic tie-breaker applies (FORCE_PEACE > OPTIONAL_CONSENT > NORMAL > FORCE_COMBAT, then ID). "
                            + "Set explicit distinct priorities to make intent unambiguous.",
                    region.id(), region.policy(), region.priority(), names, level.dimension().location());
        }
    }

    // --- corner selection

    public static CornerSelection setPos1(UUID playerId, ServerLevel level, BlockPos pos) {
        CornerSelection sel = SELECTIONS.computeIfAbsent(playerId, id -> new CornerSelection());
        if (sel.dimension != null && !sel.dimension.equals(level.dimension())) {
            sel.pos2 = null;
        }
        sel.dimension = level.dimension();
        sel.pos1 = pos.immutable();
        return sel;
    }

    public static CornerSelection setPos2(UUID playerId, ServerLevel level, BlockPos pos) {
        CornerSelection sel = SELECTIONS.computeIfAbsent(playerId, id -> new CornerSelection());
        if (sel.dimension != null && !sel.dimension.equals(level.dimension())) {
            sel.pos1 = null;
        }
        sel.dimension = level.dimension();
        sel.pos2 = pos.immutable();
        return sel;
    }

    public static @Nullable CornerSelection getSelection(UUID playerId) {
        return SELECTIONS.get(playerId);
    }

    public static void clearSelection(UUID playerId) {
        SELECTIONS.remove(playerId);
    }

    public static void recount(Iterable<ServerLevel> levels) {
        int n = 0;
        for (ServerLevel level : levels) {
            n += RegionSavedData.get(level).size();
        }
        totalRegions = n;
    }

    public static void resetForServer() {
        totalRegions = 0;
        SELECTIONS.clear();
    }

    @EventBusSubscriber(modid = MODID)
    public static final class Lifecycle {
        @SubscribeEvent
        public static void onLevelLoad(LevelEvent.Load event) {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            int here = RegionSavedData.get(level).size();
            if (here > 0) {
                totalRegions += here;
                CombatToggle.LOGGER.info("Loaded {} Combat Toggle region(s) in {}", here, level.dimension().location());
            }
        }

        @SubscribeEvent
        public static void onLevelUnload(LevelEvent.Unload event) {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            int here = RegionSavedData.get(level).size();
            totalRegions = Math.max(0, totalRegions - here);
        }
    }
}
