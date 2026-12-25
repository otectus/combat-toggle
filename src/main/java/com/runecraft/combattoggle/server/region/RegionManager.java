package com.runecraft.combattoggle.server.region;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.RegionInfo;
import com.runecraft.combattoggle.api.event.CombatRegionChangedEvent;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.RegionTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Spatial-indexed lookup and management facade over per-dimension {@link RegionSavedData}.
 *
 * <p>Also stores per-administrator vanilla-client corner selections ({@code pos1}/{@code pos2})
 * so operators can create regions without any client wand or client mod.
 */
public final class RegionManager {

    private RegionManager() {}

    public record CornerSelection(@Nullable ResourceLocation dimension, @Nullable BlockPos pos1, @Nullable BlockPos pos2) {
        public boolean complete() {
            return dimension != null && pos1 != null && pos2 != null;
        }
    }

    private static volatile int totalRegions = 0;
    private static final Map<UUID, CornerSelection> SELECTIONS = new HashMap<>();

    public static boolean anyRegionsDefined() {
        return totalRegions > 0;
    }

    public static @Nullable RegionBounds boundsAt(ServerLevel level, double x, double y, double z) {
        if (totalRegions == 0 || level == null) return null;
        return RegionSavedData.get(level).firstBoundsAt(x, y, z);
    }

    public static @Nullable CombatRegion regionAt(ServerLevel level, double x, double y, double z) {
        if (totalRegions == 0 || level == null) return null;
        return RegionSavedData.get(level).firstAt(x, y, z);
    }

    public static @Nullable CombatRegion regionAt(ServerLevel level, BlockPos pos) {
        return regionAt(level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
    }

    public static List<RegionBounds> allBoundsAt(ServerLevel level, double x, double y, double z) {
        if (totalRegions == 0 || level == null) return List.of();
        return RegionSavedData.get(level).allBoundsAt(x, y, z);
    }

    public static RegionRule ruleAt(ServerLevel level, double x, double y, double z) {
        CombatRegion r = regionAt(level, x, y, z);
        return r == null ? RegionRule.NORMAL : r.getRule();
    }

    public static RegionRule ruleAt(Entity entity) {
        if (entity == null || !(entity.level instanceof ServerLevel sl)) return RegionRule.NORMAL;
        return ruleAt(sl, entity.getX(), entity.getY(), entity.getZ());
    }

    public static List<CombatRegion> list(ServerLevel level) {
        return RegionSavedData.get(level).getRegions();
    }

    public static List<RegionInfo> listInfos(ServerLevel level) {
        String dim = level.dimension().location().toString();
        List<CombatRegion> regions = RegionSavedData.get(level).getRegions();
        List<RegionInfo> out = new ArrayList<>(regions.size());
        for (CombatRegion r : regions) out.add(r.toInfo(dim));
        return out;
    }

    public static List<RegionInfo> listAllInfos(MinecraftServer server) {
        List<RegionInfo> out = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            out.addAll(listInfos(level));
        }
        return out;
    }

    public static @Nullable CombatRegion byName(ServerLevel level, String name) {
        return RegionSavedData.get(level).byIdOrName(name);
    }

    /** 2.0.0-compatible add. */
    public static boolean add(ServerLevel level, CombatRegion region) {
        return add(level, region, "SERVER");
    }

    public static boolean add(ServerLevel level, CombatRegion region, String actor) {
        boolean ok = RegionSavedData.get(level).add(region);
        if (ok) {
            totalRegions++;
            onMutated(level, CombatRegionChangedEvent.Action.CREATED, region, actor);
        }
        return ok;
    }

    public static boolean update(ServerLevel level, CombatRegion updated, String actor) {
        RegionSavedData data = RegionSavedData.get(level);
        if (data.byIdOrName(updated.getId()) == null) return false;
        data.putOrReplace(updated);
        onMutated(level, CombatRegionChangedEvent.Action.UPDATED, updated, actor);
        return true;
    }

    /** 2.0.0-compatible remove. */
    public static boolean remove(ServerLevel level, String name) {
        return remove(level, name, "SERVER");
    }

    public static boolean remove(ServerLevel level, String name, String actor) {
        CombatRegion removed = RegionSavedData.get(level).removeAndReturn(name);
        if (removed != null) {
            if (totalRegions > 0) totalRegions--;
            onMutated(level, CombatRegionChangedEvent.Action.REMOVED, removed, actor);
            return true;
        }
        return false;
    }

    public static List<RegionBounds> findAmbiguousOverlaps(ServerLevel level, RegionBounds candidate) {
        return RegionSavedData.get(level).index().findAmbiguousOverlaps(candidate);
    }

    private static void onMutated(ServerLevel level, CombatRegionChangedEvent.Action action,
                                  CombatRegion region, String actor) {
        String dim = level.dimension().location().toString();
        MinecraftForge.EVENT_BUS.post(new CombatRegionChangedEvent(action, region.toInfo(dim), actor));
        MinecraftServer server = level.getServer();
        if (server != null) {
            RegionTracker.reevaluateAllOnline(server);
        }
    }

    // ----- vanilla-client corner selection

    public static CornerSelection setPos1(UUID playerId, ResourceLocation dim, BlockPos pos) {
        CornerSelection prev = SELECTIONS.get(playerId);
        BlockPos p2 = (prev != null && dim.equals(prev.dimension())) ? prev.pos2() : null;
        CornerSelection next = new CornerSelection(dim, pos.immutable(), p2);
        SELECTIONS.put(playerId, next);
        return next;
    }

    public static CornerSelection setPos2(UUID playerId, ResourceLocation dim, BlockPos pos) {
        CornerSelection prev = SELECTIONS.get(playerId);
        BlockPos p1 = (prev != null && dim.equals(prev.dimension())) ? prev.pos1() : null;
        CornerSelection next = new CornerSelection(dim, p1, pos.immutable());
        SELECTIONS.put(playerId, next);
        return next;
    }

    public static @Nullable CornerSelection getSelection(UUID playerId) {
        return SELECTIONS.get(playerId);
    }

    public static void clearSelection(UUID playerId) {
        SELECTIONS.remove(playerId);
    }

    // ----- lifecycle

    public static void recount(Iterable<ServerLevel> levels) {
        int n = 0;
        for (ServerLevel level : levels) {
            n += RegionSavedData.get(level).size();
        }
        totalRegions = n;
        CombatToggle.LOGGER.debug("Combat Toggle region count is now {}", n);
    }

    public static void resetCount() {
        totalRegions = 0;
        SELECTIONS.clear();
    }

    @Mod.EventBusSubscriber(modid = MODID)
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
