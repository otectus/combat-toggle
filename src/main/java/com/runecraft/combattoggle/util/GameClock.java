package com.runecraft.combattoggle.util;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * The single source of the game-tick clock used by every persisted Combat Toggle timer.
 *
 * <p>All timers read the <em>overworld's</em> game time, never the player's current dimension.
 * Vanilla derives every other dimension's game time from the overworld's, so today the two agree —
 * but that is an implementation detail, and mods that add custom {@code LevelData} can break it.
 * Since deadlines are compared against whatever clock the reader happens to use, a player stepping
 * into the Nether must not be able to change the answer to "is this tag still running?".
 */
public final class GameClock {

    private GameClock() {}

    /** Current game tick, from the overworld. */
    public static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    /** Current game tick for a connected player's server. */
    public static long now(ServerPlayer player) {
        return now(player.server);
    }
}
