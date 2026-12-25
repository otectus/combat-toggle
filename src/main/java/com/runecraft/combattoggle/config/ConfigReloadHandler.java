package com.runecraft.combattoggle.config;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.events.CombatPolicyReloadedEvent;
import com.runecraft.combattoggle.server.CombatStateService;
import com.runecraft.combattoggle.server.RegionTracker;
import com.runecraft.combattoggle.server.ServerFeedback;
import com.runecraft.combattoggle.util.TeamManager;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Rebuilds the validated config snapshot on load/reload and reconciles live world state on the
 * server thread.
 */
@Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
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
        MinecraftForge.EVENT_BUS.post(new CombatPolicyReloadedEvent(server));
    }
}
