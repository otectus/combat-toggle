package com.runecraft.combattoggle.common;

import net.minecraft.Util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A per-player rate limiter. 1.2.0 hand-rolled this three separate times (keybind interval,
 * rate-limit warning, blocked-PvP message) with two different map types; this is the single
 * implementation all of them now share.
 *
 * <p>Every instance registers itself so {@link #clearAllForPlayer(UUID)} can drop a departing
 * player's entries from every throttle in one call, instead of each call site remembering to.
 *
 * <p><b>Threading:</b> server thread only. Every consumer runs on {@code consumerMainThread}, a
 * command handler, or a Forge event on the server thread, so a plain {@link HashMap} is correct and
 * cheaper than the {@code ConcurrentHashMap}s it replaces.
 */
public final class PerPlayerThrottle {

    private static final List<PerPlayerThrottle> REGISTRY = new ArrayList<>();

    private final Map<UUID, Long> lastMs = new HashMap<>();
    private final long intervalMs;

    public PerPlayerThrottle(long intervalMs) {
        this.intervalMs = intervalMs;
        REGISTRY.add(this);
    }

    /**
     * @return true if the caller may proceed (and the clock is reset), false if the player is still
     *         inside the interval. Note the interval is read from the field, so a throttle whose
     *         interval is config-driven should be rebuilt on config reload.
     */
    public boolean tryAcquire(UUID playerId) {
        long now = Util.getMillis();
        Long last = lastMs.get(playerId);
        if (last != null && (now - last) < intervalMs) return false;
        lastMs.put(playerId, now);
        return true;
    }

    /** Like {@link #tryAcquire} but with a caller-supplied interval, for config-driven limits. */
    public boolean tryAcquire(UUID playerId, long overrideIntervalMs) {
        long now = Util.getMillis();
        Long last = lastMs.get(playerId);
        if (last != null && (now - last) < overrideIntervalMs) return false;
        lastMs.put(playerId, now);
        return true;
    }

    public void clear(UUID playerId) {
        lastMs.remove(playerId);
    }

    public static void clearAllForPlayer(UUID playerId) {
        for (PerPlayerThrottle t : REGISTRY) t.clear(playerId);
    }

    public static void clearEverything() {
        for (PerPlayerThrottle t : REGISTRY) t.lastMs.clear();
    }
}
