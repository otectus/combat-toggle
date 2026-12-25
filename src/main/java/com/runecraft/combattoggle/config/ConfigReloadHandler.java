package com.runecraft.combattoggle.config;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.events.CombatPolicyReloadedEvent;
import com.runecraft.combattoggle.server.CombatStateService;
import com.runecraft.combattoggle.server.RegionTracker;
import com.runecraft.combattoggle.server.ServerFeedback;
import com.runecraft.combattoggle.util.TeamManager;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Rebuilds the validated config snapshot on load/reload and reconciles live world state on the
 * server thread.
 */
@EventBusSubscriber(modid = MODID)
public final class ConfigReloadHandler {

    private ConfigReloadHandler() {}

    @SubscribeEvent
    public static void onLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() != CTConfig.SERVER_SPEC) return;
        CTConfig.rebuildServerSnapshot();
    }

    @SubscribeEvent
    public static void onReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() != CTConfig.SERVER_SPEC) return;
        CTConfig.rebuildServerSnapshot();
        CombatToggle.LOGGER.info("Combat Toggle server config reloaded; reconciling world state.");

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        server.execute(() -> applyLiveReload(server));
    }

    /** Applies the current validated snapshot to all live server state. Server thread only. */
    public static void applyLiveReload(MinecraftServer server) {
        if (!CTConfig.server().useBossBarTimer()) {
            ServerFeedback.removeAllBossBars();
        }
        CombatStateService.cancelDisallowedWarmups(server);
        TeamManager.reconcile(server);
        RegionTracker.reevaluateAll(server);
        CombatStateService.syncAll(server);
        NeoForge.EVENT_BUS.post(new CombatPolicyReloadedEvent(server));
    }
}
