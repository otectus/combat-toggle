package com.runecraft.combattoggle.util;

import net.minecraft.network.chat.Component;

/**
 * Formatting helpers shared by chat messages, commands, and the HUD.
 */
public final class TextUtil {

    private TextUtil() {}

    /**
     * Formats a remaining duration as {@code MM:SS}, or {@code H:MM:SS} once it reaches an hour.
     *
     * <p>Rounds <em>up</em>, deliberately. Truncating showed {@code 00:00} for the last 999 ms of a
     * restriction that was still in force, so a player would see zero and still be refused. Rounding
     * up matches the sync packet, which also rounds up, so the client and server never disagree
     * about the displayed second.
     *
     * <p>Digits are assembled by hand rather than with {@code String.format}, which is
     * locale-sensitive: locales with non-ASCII digits (for example {@code ar-SA} with
     * {@code -Djava.locale.providers}) would render a timer Minecraft's font cannot draw.
     */
    public static String formatRemaining(long ms) {
        if (ms <= 0L) return "00:00";

        long totalSeconds = (ms + 999L) / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;

        StringBuilder sb = new StringBuilder(8);
        if (hours > 0) {
            sb.append(hours).append(':');
            appendTwoDigits(sb, minutes);
        } else {
            appendTwoDigits(sb, minutes);
        }
        sb.append(':');
        appendTwoDigits(sb, seconds);
        return sb.toString();
    }

    /** Same as {@link #formatRemaining(long)} but taking game ticks. */
    public static String formatRemainingTicks(long ticks) {
        return formatRemaining(Math.max(0L, ticks) * 50L);
    }

    private static void appendTwoDigits(StringBuilder sb, long value) {
        if (value < 10) sb.append('0');
        sb.append(value);
    }

    /** The translated name of a mode, for interpolation into other messages. */
    public static Component modeName(boolean combat) {
        return combat
                ? Component.translatable("combattoggle.msg.mode_combat")
                : Component.translatable("combattoggle.msg.mode_peace");
    }
}
