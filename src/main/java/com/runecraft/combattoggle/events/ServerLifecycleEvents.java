package com.runecraft.combattoggle.events;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.data.StateMigration;
import com.runecraft.combattoggle.network.PacketHandler;
import com.runecraft.combattoggle.server.ClientModPresence;
import com.runecraft.combattoggle.server.CombatMetrics;
import com.runecraft.combattoggle.server.CombatStateService;
import com.runecraft.combattoggle.server.RegionTracker;
import com.runecraft.combattoggle.server.ServerFeedback;
import com.runecraft.combattoggle.server.ToggleRateLimiter;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.TeamManager;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Server start and stop: establishing and tearing down all world-scoped state cleanly.
 */
@EventBusSubscriber(modid = MODID)
public final class ServerLifecycleEvents {

    private ServerLifecycleEvents() {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        clearAllSessionState();
        CombatMetrics.reset();

        CTConfig.rebuildServerSnapshot();
        RegionManager.recount(event.getServer().getAllLevels());
        TeamManager.reconcile(event.getServer());

        CombatToggle.LOGGER.info("Combat Toggle ready (protocol v{}, capability schema v{}, {} region(s)).",
                PacketHandler.PROTOCOL, StateMigration.CURRENT_SCHEMA, RegionManager.totalRegionCount());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        clearAllSessionState();
    }

    private static void clearAllSessionState() {
        CombatStateService.resetForServer();
        ToggleRateLimiter.clearAll();
        CombatEnforcementEvents.clearAllFeedback();
        CombatTagTickHandler.clearAll();
        IndirectCombatGateEvents.clearAll();
        TaggedRestrictionEvents.clearAll();
        ServerFeedback.clearAll();
        ClientModPresence.clearAll();
        RegionTracker.clearAll();
        RegionManager.resetForServer();
        TeamManager.resetForServer();
    }
}
