package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.TextHelper;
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
 * Player feedback that works on <em>vanilla</em> clients — the mod's headline audience, who through
 * 1.2.0 got nothing but chat lines and had no way to see a tag ticking down.
 *
 * <p>All three channels here are pure server-to-client vanilla protocol: the action bar, the title
 * overlay, and a boss bar. None of them require the client mod.
 *
 * <p>Server thread only.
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

    /** True when this player currently has an action-bar line owned by us that needs clearing. */
    private static final Map<UUID, Boolean> ACTION_BAR_ACTIVE = new HashMap<>();

    /**
     * Whether this player can actually be sent anything.
     *
     * <p>Forge's {@code FakePlayer} — the machinery behind Create deployers, AE2 automation, and a
     * long tail of other mods — is a real {@link ServerPlayer} with a null connection, and it shows up
     * as the attacker in damage events. Every outbound message in the mod goes through here or
     * {@link com.runecraft.combattoggle.common.network.PacketHandler#sendToPlayer} so that automation
     * hitting a Peace player can never NPE the server.
     */
    public static boolean canReceive(ServerPlayer player) {
        return player != null && player.connection != null;
    }

    /** Null-connection-safe chat message. Use this instead of {@code player.sendSystemMessage}. */
    public static void tell(ServerPlayer player, Component message) {
        if (!canReceive(player)) return;
        player.sendSystemMessage(message);
    }

    // ----- mode change

    /** Brief title flash on a mode change. Off by default; some servers love it, some hate it. */
    public static void modeChanged(ServerPlayer player, boolean nowCombat) {
        if (!ServerRules.get().useTitleOnModeChange) return;
        if (!canReceive(player)) return;
        player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 30, 10));
        player.connection.send(new ClientboundSetTitleTextPacket(TextHelper.modeName(nowCombat)));
        player.connection.send(new ClientboundSetSubtitleTextPacket(
                Component.translatable(nowCombat
                        ? "combattoggle.title.combat_subtitle"
                        : "combattoggle.title.peace_subtitle")));
    }

    // ----- per-second tag display

    /**
     * Refreshes the action bar and boss bar for a tagged player. Called once per second by
     * {@link CombatToggleTicker}, never per tick.
     *
     * @param remainingTicks ticks left on the tag
     * @param totalTicks     the tag's full duration, for the boss-bar progress fraction
     */
    public static void tagCountdown(ServerPlayer player, long remainingTicks, long totalTicks) {
        if (!canReceive(player)) return;
        ServerRules.Rules rules = ServerRules.get();

        if (rules.useActionBarTimers) {
            player.displayClientMessage(
                    Component.translatable("combattoggle.actionbar.tag", TextHelper.formatRemainingTicks(remainingTicks)),
                    true);
            ACTION_BAR_ACTIVE.put(player.getUUID(), Boolean.TRUE);
        }

        if (rules.useBossBarTimer) {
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
            bar.event.setProgress(Math.max(0f, Math.min(1f, (float) remainingTicks / (float) bar.totalTicks)));
        }
    }

    /** Action-bar countdown for a pending toggle warm-up. */
    public static void warmupCountdown(ServerPlayer player, long remainingTicks, boolean pendingCombat) {
        if (!ServerRules.get().useActionBarTimers) return;
        if (!canReceive(player)) return;
        player.displayClientMessage(
                Component.translatable("combattoggle.actionbar.warmup",
                        TextHelper.modeName(pendingCombat),
                        TextHelper.formatRemainingTicks(remainingTicks)),
                true);
        ACTION_BAR_ACTIVE.put(player.getUUID(), Boolean.TRUE);
    }

    /**
     * Clears anything we put on screen. Sending an empty action-bar component is how you take back
     * the line — otherwise the last countdown value lingers for its full fade.
     */
    public static void clearCountdown(ServerPlayer player) {
        if (ACTION_BAR_ACTIVE.remove(player.getUUID()) != null && canReceive(player)) {
            player.displayClientMessage(Component.empty(), true);
        }
        Bar bar = BARS.remove(player.getUUID());
        if (bar != null) bar.event.removeAllPlayers();
    }

    /** Drops all state for a departing player. */
    public static void remove(UUID playerId) {
        ACTION_BAR_ACTIVE.remove(playerId);
        Bar bar = BARS.remove(playerId);
        if (bar != null) bar.event.removeAllPlayers();
    }

    /** Used on config reload when the boss bar is switched off mid-session. */
    public static void removeAllBossBars() {
        for (Bar bar : BARS.values()) bar.event.removeAllPlayers();
        BARS.clear();
    }
}
