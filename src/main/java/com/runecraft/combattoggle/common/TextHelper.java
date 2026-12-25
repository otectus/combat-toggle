package com.runecraft.combattoggle.common;

import net.minecraft.network.chat.Component;

/**
 * Chat/HUD formatting helpers shared by the server logic and the client HUD.
 *
 * <p>This lived in {@code server/} through 1.2.0 and was imported by {@code CombatHudOverlay},
 * which quietly broke the "client and server never reference each other" rule. It works only because
 * the class happens to contain no client types — exactly the kind of hole a future edit turns into a
 * dedicated-server crash. It belongs in {@code common/}.
 */
public final class TextHelper {

    private TextHelper() {}

    /** {@code mm:ss}, floored, clamped at {@code 00:00}. Minutes are not capped at 60. */
    public static String formatRemaining(long ms) {
        if (ms <= 0) return "00:00";
        long totalSec = ms / 1000L;
        long m = totalSec / 60L;
        long s = totalSec % 60L;
        return String.format("%02d:%02d", m, s);
    }

    /** {@link #formatRemaining} for a tick count, rounding up so a partial second still shows. */
    public static String formatRemainingTicks(long ticks) {
        if (ticks <= 0) return "00:00";
        long sec = (ticks + 19L) / 20L;
        return formatRemaining(sec * 1000L);
    }

    /** Whole seconds remaining, rounded up — what the chat messages quote. */
    public static int secondsCeil(long ticks) {
        if (ticks <= 0) return 0;
        long sec = (ticks + 19L) / 20L;
        return sec > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) sec;
    }

    public static Component modeName(boolean inCombat) {
        return inCombat
                ? Component.translatable("combattoggle.msg.mode_combat")
                : Component.translatable("combattoggle.msg.mode_peace");
    }
}
