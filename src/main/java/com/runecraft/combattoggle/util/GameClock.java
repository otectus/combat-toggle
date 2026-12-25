package com.runecraft.combattoggle.util;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Single authoritative game-tick clock using the overworld's monotonic {@code getGameTime()}.
 *
 * <p>Avoids dimension-clock drift when players transition between Overworld, Nether, End, or modded
 * dimensions.
 */
public final class GameClock {

    private GameClock() {}

    public static long now(MinecraftServer server) {
        if (server == null) return 0L;
        ServerLevel overworld = server.overworld();
        return overworld != null ? overworld.getGameTime() : 0L;
    }

    public static long now(Level level) {
        if (level == null) return 0L;
        if (level instanceof ServerLevel sl) {
            return now(sl.getServer());
        }
        return level.getGameTime();
    }
}
