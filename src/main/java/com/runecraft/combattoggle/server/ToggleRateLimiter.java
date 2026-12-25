package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Per-player token bucket limiting how often a client may ask to toggle.
 *
 * <p>Replaces a pair of {@code ConcurrentHashMap}s that throttled only the chat hint. Every dropped
 * request still triggered a full state resync, so a modified client could turn a stream of empty
 * one-byte requests into a matching stream of outbound packets — the throttle amplified the flood
 * instead of damping it. Here the response itself is bounded: a burst gets a small number of
 * corrective syncs to put the HUD right, then nothing at all.
 *
 * <p>Plain {@link HashMap} rather than a concurrent one: with the packet channel's double
 * scheduling removed, every access is on the server thread. Entries exist only for connected
 * players and are dropped on logout, so the map is bounded by the player count.
 */
public final class ToggleRateLimiter {

    /** Requests a player may burst before the bucket empties. */
    private static final int CAPACITY = 3;
    /** Ticks to earn one request back: 10 ticks = 0.5 s, matching the old minimum interval. */
    private static final int TICKS_PER_TOKEN = 10;
    /** Corrective resyncs sent per burst, so a legitimately confused HUD still gets fixed. */
    private static final int MAX_CORRECTIVE_SYNCS = 2;
    /** Ticks between "slow down" hints. */
    private static final int MESSAGE_THROTTLE_TICKS = 100;
    /** Consecutive drops that suggest something other than a person pressing a key. */
    private static final int ABUSE_LOG_THRESHOLD = 40;

    /** What the caller should do with a request. */
    public enum Decision {
        /** Process the toggle normally. */
        ALLOW,
        /** Drop it, resync the client, and tell the player to slow down. */
        DENY_WITH_FEEDBACK,
        /** Drop it and resync the client, without a chat message. */
        DENY_WITH_SYNC,
        /** Drop it and send nothing at all. */
        DENY_SILENT
    }

    private static final Map<UUID, Bucket> buckets = new HashMap<>();

    private ToggleRateLimiter() {}

    private static final class Bucket {
        double tokens = CAPACITY;
        long lastRefillTick;
        int correctiveSyncsUsed;
        long lastMessageTick = Long.MIN_VALUE;
        int consecutiveDenials;
        boolean abuseLogged;
    }

    /** Charges one request against {@code playerId}'s bucket using the default 500 ms interval. */
    public static Decision check(UUID playerId, long nowTick, String playerName) {
        return check(playerId, nowTick, playerName, TICKS_PER_TOKEN * 50);
    }

    /**
     * Charges one request against {@code playerId}'s bucket with a configurable refill interval.
     *
     * @param minIntervalMs minimum milliseconds per token; {@code <= 0} disables limiting
     */
    public static Decision check(UUID playerId, long nowTick, String playerName, int minIntervalMs) {
        if (minIntervalMs <= 0) return Decision.ALLOW;
        double ticksPerToken = Math.max(1.0d, minIntervalMs / 50.0d);

        Bucket bucket = buckets.computeIfAbsent(playerId, id -> {
            Bucket fresh = new Bucket();
            fresh.lastRefillTick = nowTick;
            return fresh;
        });

        refill(bucket, nowTick, ticksPerToken);

        if (bucket.tokens >= 1.0d) {
            bucket.tokens -= 1.0d;
            bucket.correctiveSyncsUsed = 0;
            bucket.consecutiveDenials = 0;
            bucket.abuseLogged = false;
            return Decision.ALLOW;
        }

        bucket.consecutiveDenials++;
        CombatMetrics.toggleRequestDropped();

        if (bucket.consecutiveDenials >= ABUSE_LOG_THRESHOLD && !bucket.abuseLogged) {
            bucket.abuseLogged = true;
            CombatToggle.LOGGER.warn(
                    "Dropped {} consecutive toggle requests from {}; the client is sending far faster than a "
                            + "keybind can be pressed. Further drops for this burst are silent.",
                    bucket.consecutiveDenials, playerName);
        }

        if (bucket.correctiveSyncsUsed >= MAX_CORRECTIVE_SYNCS) {
            return Decision.DENY_SILENT;
        }
        bucket.correctiveSyncsUsed++;

        if (nowTick - bucket.lastMessageTick >= MESSAGE_THROTTLE_TICKS) {
            bucket.lastMessageTick = nowTick;
            return Decision.DENY_WITH_FEEDBACK;
        }
        return Decision.DENY_WITH_SYNC;
    }

    private static void refill(Bucket bucket, long nowTick, double ticksPerToken) {
        long elapsed = nowTick - bucket.lastRefillTick;
        if (elapsed <= 0L) {
            bucket.lastRefillTick = nowTick;
            return;
        }
        bucket.tokens = Math.min(CAPACITY, bucket.tokens + (double) elapsed / ticksPerToken);
        bucket.lastRefillTick = nowTick;
    }

    /** Drops a player's bucket on logout. */
    public static void clear(UUID playerId) {
        buckets.remove(playerId);
    }

    /** Drops every bucket. Called on server stop so an integrated restart starts clean. */
    public static void clearAll() {
        buckets.clear();
    }
}
