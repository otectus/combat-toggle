package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.common.ClientModNotice;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks which connected players are running the client-side mod, and tells the ones who aren't that
 * it exists.
 *
 * <p>Combat Toggle is deliberately server-installable: a vanilla client can join and play using
 * {@code /ct} alone. But those players never learn that a HUD, live countdown timers, a keybind, and
 * an in-game config screen are one download away — so the server offers exactly once, to that player
 * only, never as a broadcast.
 *
 * <p>Presence is established positively, by the client sending
 * {@link com.runecraft.combattoggle.common.network.C2SClientHelloPacket} on join, rather than by
 * inspecting channel-registration internals. A player who has not said hello by the time the notice
 * comes due does not have the mod.
 *
 * <p>Server thread only.
 */
public final class ClientModPresence {

    private ClientModPresence() {}

    private static final Map<UUID, String> PRESENT = new HashMap<>();

    public static void markPresent(ServerPlayer player, String version) {
        PRESENT.put(player.getUUID(), version == null || version.isEmpty() ? "unknown" : version);
        CombatToggle.LOGGER.debug("{} has the Combat Toggle client mod (version {})",
                player.getScoreboardName(), version);
    }

    public static boolean hasClientMod(ServerPlayer player) {
        return PRESENT.containsKey(player.getUUID());
    }

    /** Client-side mod version, or null when the player doesn't have it. */
    public static String versionOf(ServerPlayer player) {
        return PRESENT.get(player.getUUID());
    }

    public static void clear(UUID playerId) {
        PRESENT.remove(playerId);
    }

    public static void clearAll() {
        PRESENT.clear();
    }

    /**
     * Delivers the notice if this player should get one. Called by the ticker once the configured
     * post-join delay has elapsed, so it lands after the usual join spam rather than under it.
     */
    public static void maybeNotify(ServerPlayer player, CombatToggleData data) {
        ServerRules.Rules rules = ServerRules.get();
        if (rules.clientModNotice == ClientModNotice.OFF) return;
        if (hasClientMod(player)) return;
        if (rules.clientModNotice == ClientModNotice.ONCE && data.isClientNoticeSent()) return;

        sendNotice(player, rules.clientModDownloadUrl);
        data.setClientNoticeSent(true);
    }

    /**
     * Sends the notice unconditionally. Used by {@code /combattoggle client} so a player who dismissed
     * or missed it can pull it back up.
     */
    public static void sendNotice(ServerPlayer player, String url) {
        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.client_mod_available"));
        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.client_mod_features"));
        if (url != null && !url.isEmpty()) {
            MutableComponent link = Component.translatable("combattoggle.msg.client_mod_link")
                    .withStyle(style -> style
                            .withColor(ChatFormatting.AQUA)
                            .withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Component.translatable("combattoggle.msg.client_mod_hover", url))));
            ServerFeedback.tell(player, link);
        }
    }
}
