package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.common.PerPlayerThrottle;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Single server ticker on Forge 1.19.2.
 *
 * <p>Uses a watch set so idle servers with no active timers or regions do near-zero work. Region
 * boundary tracking runs every 5 ticks only when at least one region is defined.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class CombatToggleTicker {

    private CombatToggleTicker() {}

    private static final Set<UUID> WATCH = new LinkedHashSet<>();
    private static final Map<UUID, Long> NOTICE_DUE = new HashMap<>();
    private static final PerPlayerThrottle ELYTRA_MSG = new PerPlayerThrottle(5000L);

    public static void watch(ServerPlayer player) {
        WATCH.add(player.getUUID());
    }

    public static void scheduleClientNotice(ServerPlayer player, long dueTick) {
        NOTICE_DUE.put(player.getUUID(), dueTick);
        WATCH.add(player.getUUID());
    }

    public static void forget(UUID playerId) {
        WATCH.remove(playerId);
        NOTICE_DUE.remove(playerId);
    }

    public static void forgetAll() {
        WATCH.clear();
        NOTICE_DUE.clear();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        int tickCount = server.getTickCount();
        boolean secondBoundary = (tickCount % 20) == 0;
        long nowTick = GameClock.now(server);

        if ((tickCount % 5) == 0) {
            RegionTracker.tickOnlinePlayers(server);
        }

        if (secondBoundary) {
            ExplosionGate.prune(nowTick);
        }

        if (WATCH.isEmpty()) return;
        ServerRules.Rules rules = ServerRules.get();

        List<UUID> done = null;
        for (UUID id : new ArrayList<>(WATCH)) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                if (done == null) done = new ArrayList<>();
                done.add(id);
                continue;
            }
            if (!tickPlayer(player, CombatToggleData.get(player), nowTick, secondBoundary, rules)) {
                if (done == null) done = new ArrayList<>();
                done.add(id);
            }
        }
        if (done != null) {
            for (UUID id : done) forget(id);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        forgetAll();
        ExplosionGate.clearAll();
        ClientModPresence.clearAll();
        ServerFeedback.removeAllBossBars();
        RegionTracker.clearAll();
        RegionManager.resetCount();
        CombatMetrics.reset();
        PerPlayerThrottle.clearEverything();
    }

    private static boolean tickPlayer(ServerPlayer player, CombatToggleData d, long nowTick,
                                      boolean secondBoundary, ServerRules.Rules rules) {
        boolean stillBusy = false;

        // --- pending toggle warm-up
        if (d.hasPendingMode()) {
            if (nowTick >= d.getPendingModeAtTick()) {
                ToggleService.commitPendingMode(player, d);
            } else {
                stillBusy = true;
                if (secondBoundary) {
                    ServerFeedback.warmupCountdown(player, d.getPendingRemainingTicks(nowTick), d.isPendingModeCombat());
                }
            }
        }

        // --- respawn protection
        if (d.getRespawnProtectionUntilTick() != CombatToggleData.NEVER) {
            if (d.isRespawnProtected(nowTick)) {
                stillBusy = true;
            } else {
                d.clearRespawnProtection();
                ServerFeedback.tell(player, Component.translatable("combattoggle.msg.respawn_protection_ended"));
            }
        }

        // --- arena entry grace
        if (d.getArenaGraceUntilTick() != CombatToggleData.NEVER) {
            if (d.isArenaGraceActive(nowTick)) {
                stillBusy = true;
                if (secondBoundary) {
                    ToggleService.sendSync(player);
                }
            } else {
                d.clearArenaGrace();
                ServerFeedback.tell(player, Component.translatable("combattoggle.msg.arena_grace_ended"));
                ToggleService.sendSync(player);
            }
        }

        // --- combat tag
        if (d.isTagged(nowTick)) {
            stillBusy = true;

            if (rules.taggedBlockElytra && player.isFallFlying()) {
                player.stopFallFlying();
                if (ELYTRA_MSG.tryAcquire(player.getUUID())) {
                    ServerFeedback.tell(player, Component.translatable("combattoggle.msg.tagged_blocked_elytra"));
                }
            }

            if (secondBoundary) {
                long remaining = d.getCombatTagRemainingTicks(nowTick);
                ServerFeedback.tagCountdown(player, remaining, rules.tagTicksAttacker);
                ToggleService.sendSync(player);
            }
        } else if (!d.isTagExpiryNotified()) {
            d.setTagExpiryNotified(true);
            d.setTaggedInArenaOnly(false);
            ServerFeedback.clearCountdown(player);
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.tag_expired"));
            if (rules.revertModeOnTagExpiry) {
                ToggleService.revertToPreTagMode(player, d);
            }
            ToggleService.sendSync(player);
        }

        // --- client-mod notice
        Long due = NOTICE_DUE.get(player.getUUID());
        if (due != null) {
            if (nowTick >= due) {
                NOTICE_DUE.remove(player.getUUID());
                ClientModPresence.maybeNotify(player, d);
            } else {
                stillBusy = true;
            }
        }

        return stillBusy;
    }
}
