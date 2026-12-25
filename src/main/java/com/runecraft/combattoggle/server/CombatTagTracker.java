package com.runecraft.combattoggle.server;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Tracks which players have a running combat tag, so the per-tick sweep can fire the expiry
 * notification without reading NBT or allocating per player per tick.
 *
 * <p>The map is a <em>cache</em>, not the source of truth — the capability is. That distinction was
 * the bug this class used to have: a tag applied at tick 100 and extended at tick 500 moved the
 * capability deadline but left the cached one behind, so at the original deadline the mod announced
 * an expiry, posted {@code CombatTagExpiredEvent} and stopped tracking the player, while the
 * authoritative state still said "tagged" and kept restricting toggles.
 *
 * <p>Two things fix that. Every deadline advance now updates the cache, and
 * {@link #tick(long, LiveState, ExpirySink)} re-reads the authoritative deadline before it acts on
 * a cached one, repairing itself rather than trusting a stale entry.
 *
 * <p>Deliberately free of Minecraft types: the live-state lookup and the expiry action arrive as
 * callbacks, so the whole state machine is unit-testable. Not thread-safe; server thread only.
 */
public final class CombatTagTracker {

    /** Reads the authoritative deadline for a player. */
    @FunctionalInterface
    public interface LiveState {
        /**
         * @return the player's current tag deadline, or {@link OptionalLong#empty()} if that player
         *         is offline or otherwise unreadable right now
         */
        OptionalLong liveDeadline(UUID playerId);
    }

    /** Receives players whose tag genuinely elapsed this tick. */
    @FunctionalInterface
    public interface ExpirySink {
        void onExpired(UUID playerId);
    }

    /** Deadline value meaning "no tag", matching {@code TagPolicy.NO_TAG_TICK}. */
    public static final long NO_TAG_TICK = -1L;

    private final Map<UUID, Long> deadlines = new HashMap<>();

    /**
     * Records or advances the tracked deadline for a player.
     *
     * <p>Must be called on <em>every</em> deadline change, including extensions of a tag that was
     * already running — not just on the first tag.
     */
    public void markTagged(UUID playerId, long deadlineTick) {
        if (deadlineTick == NO_TAG_TICK) {
            deadlines.remove(playerId);
            return;
        }
        deadlines.merge(playerId, deadlineTick, Math::max);
    }

    /** Stops tracking a player: logout, {@code /untag}, or an admin clear. */
    public void markUntagged(UUID playerId) {
        deadlines.remove(playerId);
    }

    /** Drops all tracking. Called on server stop so an integrated server restart starts clean. */
    public void clear() {
        deadlines.clear();
    }

    public boolean isEmpty() {
        return deadlines.isEmpty();
    }

    public int size() {
        return deadlines.size();
    }

    /** The cached deadline for a player, for diagnostics. */
    public OptionalLong cachedDeadline(UUID playerId) {
        Long value = deadlines.get(playerId);
        return value == null ? OptionalLong.empty() : OptionalLong.of(value);
    }

    /**
     * Sweeps expired entries, repairing stale ones against {@code live} before acting.
     *
     * <p>For each entry whose cached deadline has passed:
     * <ul>
     *   <li>if the authoritative deadline is still in the future, the cache was stale — adopt the
     *       live value and keep tracking, firing nothing;</li>
     *   <li>if the tag was administratively cleared, drop the entry without an expiry event,
     *       because the tag did not elapse;</li>
     *   <li>if the player is not readable (offline), drop the entry silently — the login path owes
     *       the notification, not this sweep;</li>
     *   <li>otherwise the tag genuinely elapsed: notify and stop tracking.</li>
     * </ul>
     */
    public void tick(long nowTick, LiveState live, ExpirySink sink) {
        if (deadlines.isEmpty()) return;

        Iterator<Map.Entry<UUID, Long>> it = deadlines.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> entry = it.next();
            if (entry.getValue() > nowTick) continue;

            OptionalLong authoritative = live.liveDeadline(entry.getKey());
            if (authoritative.isEmpty()) {
                it.remove();
                continue;
            }

            long deadline = authoritative.getAsLong();
            if (deadline == NO_TAG_TICK) {
                it.remove();
                continue;
            }
            if (deadline > nowTick) {
                entry.setValue(deadline);
                continue;
            }

            sink.onExpired(entry.getKey());
            it.remove();
        }
    }
}
