package com.runecraft.combattoggle.events;

import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.server.ClientModPresence;
import com.runecraft.combattoggle.server.CombatLogBody;
import com.runecraft.combattoggle.server.CombatStateService;
import com.runecraft.combattoggle.server.RegionTracker;
import com.runecraft.combattoggle.server.ServerFeedback;
import com.runecraft.combattoggle.util.GameClock;
import com.runecraft.combattoggle.util.TextUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Single server ticker on NeoForge 1.21.1 ({@link ServerTickEvent.Post}).
 */
@EventBusSubscriber(modid = MODID)
public final class CombatTagTickHandler {

    private static final long ELYTRA_MSG_THROTTLE_TICKS = 100L;
    private static final Map<UUID, Long> LAST_ELYTRA_MSG = new HashMap<>();

    private CombatTagTickHandler() {}

    public static void clearPlayer(UUID playerId) {
        LAST_ELYTRA_MSG.remove(playerId);
    }

    public static void clearAll() {
        LAST_ELYTRA_MSG.clear();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server == null) return;

        long nowTick = GameClock.now(server);
        int tickCount = server.getTickCount();
        boolean secondBoundary = (tickCount % 20) == 0;

        if (secondBoundary) {
            IndirectCombatGateEvents.pruneExplosions(nowTick);
            CombatLogBody.tickBodies(server, nowTick);
        }

        if ((tickCount % 5) == 0) {
            RegionTracker.tick(server, nowTick);
        }

        if (!CombatStateService.tracker().isEmpty()) {
            CombatStateService.tracker().tick(
                    nowTick,
                    playerId -> CombatStateService.liveDeadline(server, playerId),
                    playerId -> {
                        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                        if (player != null) {
                            CombatStateService.handleTagExpiry(player, false);
                        }
                    });
        }

        Set<UUID> watch = CombatStateService.watchSet();
        if (watch.isEmpty()) return;

        ServerSettings settings = CTConfig.server();
        List<UUID> done = null;
        for (UUID id : new ArrayList<>(watch)) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                if (done == null) done = new ArrayList<>();
                done.add(id);
                continue;
            }
            CombatToggleData data = CombatToggleData.find(player).orElse(null);
            if (data == null || !tickWatchedPlayer(player, data, nowTick, secondBoundary, settings)) {
                if (done == null) done = new ArrayList<>();
                done.add(id);
            }
        }
        if (done != null) {
            for (UUID id : done) {
                watch.remove(id);
                CombatStateService.noticeDue().remove(id);
            }
        }
    }

    private static boolean tickWatchedPlayer(ServerPlayer player,
                                             CombatToggleData data,
                                             long nowTick,
                                             boolean secondBoundary,
                                             ServerSettings settings) {
        boolean stillBusy = false;

        if (data.hasPendingMode()) {
            if (nowTick >= data.getPendingModeAtTick()) {
                CombatStateService.commitPendingWarmup(player, data);
            } else {
                stillBusy = true;
                if (secondBoundary) {
                    ServerFeedback.warmupCountdown(player,
                            data.getPendingRemainingTicks(nowTick),
                            data.isPendingModeCombat());
                }
            }
        }

        if (data.getRespawnProtectionUntilTick() != com.runecraft.combattoggle.policy.TagPolicy.NO_TAG_TICK) {
            if (data.isRespawnProtected(nowTick)) {
                stillBusy = true;
            } else {
                data.clearRespawnProtection();
                ServerFeedback.tell(player, Component.translatable("combattoggle.msg.respawn_protection_ended"));
                CombatStateService.sync(player);
            }
        }

        if (data.getArenaGraceUntilTick() != com.runecraft.combattoggle.policy.TagPolicy.NO_TAG_TICK) {
            if (data.isArenaGraceActive(nowTick)) {
                stillBusy = true;
            } else {
                data.clearArenaGrace();
                CombatStateService.sync(player);
            }
        }

        if (data.isTagged(nowTick)) {
            stillBusy = true;

            if (settings.taggedBlockElytra() && player.isFallFlying()) {
                player.stopFallFlying();
                Long prev = LAST_ELYTRA_MSG.get(player.getUUID());
                if (prev == null || (nowTick - prev) >= ELYTRA_MSG_THROTTLE_TICKS) {
                    LAST_ELYTRA_MSG.put(player.getUUID(), nowTick);
                    ServerFeedback.tell(player, Component.translatable("combattoggle.msg.tagged_blocked_elytra",
                            TextUtil.formatRemaining(data.getCombatTagRemainingMs(nowTick))));
                }
            }

            if (secondBoundary) {
                long remaining = data.getCombatTagRemainingTicks(nowTick);
                long total = Math.max(20L, settings.policy().tagTicksFor(true));
                ServerFeedback.tagCountdown(player, remaining, total);
                CombatStateService.sync(player);
            }
        }

        Long due = CombatStateService.noticeDue().get(player.getUUID());
        if (due != null) {
            if (nowTick >= due) {
                CombatStateService.noticeDue().remove(player.getUUID());
                ClientModPresence.maybeNotify(player, data);
            } else {
                stillBusy = true;
            }
        }

        return stillBusy;
    }
}
