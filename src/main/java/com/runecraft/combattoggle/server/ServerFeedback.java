package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.util.TextUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Vanilla-client-compatible player feedback (null-connection-safe chat, action-bar timers,
 * optional title flashes, and optional boss bar).
 */
public final class ServerFeedback {

    private ServerFeedback() {}

    private static final class Bar {
        final ServerBossEvent event;
        long totalTicks;

        Bar(ServerBossEvent event, long totalTicks) {
            this.event = event;
            this.totalTicks = Math.max(1L, totalTicks);
        }
    }

    private static final Map<UUID, Bar> BARS = new HashMap<>();
    private static final Map<UUID, Boolean> ACTION_BAR_ACTIVE = new HashMap<>();

    public static boolean canReceive(ServerPlayer player) {
        return player != null && player.connection != null;
    }

    /** Null-connection-safe chat message. */
    public static void tell(ServerPlayer player, Component message) {
        if (!canReceive(player)) return;
        player.sendSystemMessage(message);
    }

    public static void modeChanged(ServerPlayer player, boolean nowCombat) {
        if (!CTConfig.server().useTitleOnModeChange() || !canReceive(player)) return;
        player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 30, 10));
        player.connection.send(new ClientboundSetTitleTextPacket(TextUtil.modeName(nowCombat)));
        player.connection.send(new ClientboundSetSubtitleTextPacket(
                Component.translatable(nowCombat
                        ? "combattoggle.title.combat_subtitle"
                        : "combattoggle.title.peace_subtitle")));
    }

    public static void tagCountdown(ServerPlayer player, long remainingTicks, long totalTicks) {
        if (!canReceive(player)) return;
        ServerSettings settings = CTConfig.server();

        if (settings.useActionBarTimers()) {
            player.displayClientMessage(
                    Component.translatable("combattoggle.actionbar.tag", TextUtil.formatRemainingTicks(remainingTicks)),
                    true);
            ACTION_BAR_ACTIVE.put(player.getUUID(), Boolean.TRUE);
        }

        if (settings.useBossBarTimer()) {
            Bar bar = BARS.get(player.getUUID());
            if (bar == null) {
                ServerBossEvent event = new ServerBossEvent(
                        Component.translatable("combattoggle.bossbar.tag"),
                        BossEvent.BossBarColor.RED,
                        BossEvent.BossBarOverlay.PROGRESS);
                event.addPlayer(player);
                bar = new Bar(event, totalTicks);
                BARS.put(player.getUUID(), bar);
            }
            if (totalTicks > bar.totalTicks) bar.totalTicks = totalTicks;
            bar.event.setProgress(Math.max(0.0F, Math.min(1.0F, (float) remainingTicks / (float) bar.totalTicks)));
        }
    }

    public static void warmupCountdown(ServerPlayer player, long remainingTicks, boolean pendingCombat) {
        if (!CTConfig.server().useActionBarTimers() || !canReceive(player)) return;
        player.displayClientMessage(
                Component.translatable("combattoggle.actionbar.warmup",
                        TextUtil.modeName(pendingCombat),
                        TextUtil.formatRemainingTicks(remainingTicks)),
                true);
        ACTION_BAR_ACTIVE.put(player.getUUID(), Boolean.TRUE);
    }

    public static void clearCountdown(ServerPlayer player) {
        if (player == null) return;
        if (ACTION_BAR_ACTIVE.remove(player.getUUID()) != null && canReceive(player)) {
            player.displayClientMessage(Component.empty(), true);
        }
        Bar bar = BARS.remove(player.getUUID());
        if (bar != null) bar.event.removeAllPlayers();
    }

    public static void remove(UUID playerId) {
        ACTION_BAR_ACTIVE.remove(playerId);
        Bar bar = BARS.remove(playerId);
        if (bar != null) bar.event.removeAllPlayers();
    }

    public static void removeAllBossBars() {
        for (Bar bar : BARS.values()) bar.event.removeAllPlayers();
        BARS.clear();
    }

    public static void clearAll() {
        removeAllBossBars();
        ACTION_BAR_ACTIVE.clear();
    }
}
