package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.ClientModNotice;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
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
 * Tracks which connected players have the optional client mod installed (via {@code C2SClientHelloPacket})
 * and sends a polite, private optional notice to vanilla/unmodded clients when configured.
 */
public final class ClientModPresence {

    private static final Map<UUID, String> PRESENT = new HashMap<>();

    private ClientModPresence() {}

    public static void markPresent(UUID playerId, String version) {
        if (playerId == null) return;
        String clean = (version == null || version.isBlank()) ? "unknown" : version.trim();
        if (clean.length() > 32) clean = clean.substring(0, 32);
        PRESENT.put(playerId, clean);
    }

    public static boolean hasClientMod(ServerPlayer player) {
        return player != null && PRESENT.containsKey(player.getUUID());
    }

    public static String versionOf(ServerPlayer player) {
        if (player == null) return "";
        return PRESENT.getOrDefault(player.getUUID(), "");
    }

    public static void clear(UUID playerId) {
        PRESENT.remove(playerId);
    }

    public static void clearAll() {
        PRESENT.clear();
    }

    public static void maybeNotify(ServerPlayer player, CombatToggleData data) {
        ServerSettings settings = CTConfig.server();
        if (settings.clientModNotice() == ClientModNotice.OFF) return;
        if (hasClientMod(player)) return;
        if (settings.clientModNotice() == ClientModNotice.ONCE && data.isClientNoticeSent()) return;

        sendNotice(player, settings.clientModDownloadUrl());
        if (!data.isClientNoticeSent()) {
            data.setClientNoticeSent(true);
        }
    }

    public static void sendNotice(ServerPlayer player, String url) {
        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.client_mod_available"));
        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.client_mod_features"));
        if (url != null && !url.isBlank()) {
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
