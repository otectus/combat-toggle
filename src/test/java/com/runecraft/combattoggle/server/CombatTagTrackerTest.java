package com.runecraft.combattoggle.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatTagTrackerTest {

    private static final UUID ALICE = UUID.nameUUIDFromBytes("alice".getBytes());
    private static final UUID BOB = UUID.nameUUIDFromBytes("bob".getBytes());

    private CombatTagTracker tracker;
    private Map<UUID, Long> authoritative;
    private List<UUID> expired;

    /** Stands in for the capability: what the server would actually say the deadline is. */
    private CombatTagTracker.LiveState live() {
        return playerId -> authoritative.containsKey(playerId)
                ? OptionalLong.of(authoritative.get(playerId))
                : OptionalLong.empty();
    }

    private CombatTagTracker.ExpirySink sink() {
        return expired::add;
    }

    @BeforeEach
    void setUp() {
        tracker = new CombatTagTracker();
        authoritative = new HashMap<>();
        expired = new ArrayList<>();
    }

    @Test
    @DisplayName("a tag fires its expiry exactly once, at the deadline")
    void firesOnceAtTheDeadline() {
        tracker.markTagged(ALICE, 1_000L);
        authoritative.put(ALICE, 1_000L);

        tracker.tick(999L, live(), sink());
        assertTrue(expired.isEmpty(), "must not fire before the deadline");

        tracker.tick(1_000L, live(), sink());
        assertEquals(List.of(ALICE), expired);

        tracker.tick(1_001L, live(), sink());
        assertEquals(List.of(ALICE), expired, "the entry is gone, so it cannot fire twice");
        assertTrue(tracker.isEmpty());
    }

    /**
     * The 1.2.1 regression this class was rebuilt around. A tag applied at tick 100 and extended at
     * tick 500 moved the authoritative deadline while the cached one stayed behind, so the mod
     * announced an expiry, posted the public event and stopped tracking the player — all while the
     * capability still said "tagged" and kept refusing their toggles.
     */
    @Test
    @DisplayName("extending a tag does not fire an early expiry")
    void extensionDoesNotFireEarly() {
        tracker.markTagged(ALICE, 700L);
        authoritative.put(ALICE, 700L);

        // A second hit at tick 500 extends the deadline to 1100 through the same path PvP uses.
        authoritative.put(ALICE, 1_100L);
        tracker.markTagged(ALICE, 1_100L);

        tracker.tick(700L, live(), sink());
        assertTrue(expired.isEmpty(), "the tag is still running until 1100");
        assertFalse(tracker.isEmpty());

        tracker.tick(1_100L, live(), sink());
        assertEquals(List.of(ALICE), expired);
    }

    /**
     * Belt and braces for the same bug: even if some future call path forgets to update the cache,
     * the sweep re-reads the authoritative deadline before acting on a stale one.
     */
    @Test
    @DisplayName("a stale cached deadline repairs itself from authoritative state")
    void staleEntryRepairsItself() {
        tracker.markTagged(ALICE, 700L);
        authoritative.put(ALICE, 1_100L); // extended without telling the tracker

        tracker.tick(700L, live(), sink());

        assertTrue(expired.isEmpty(), "authoritative state still says tagged");
        assertEquals(OptionalLong.of(1_100L), tracker.cachedDeadline(ALICE), "the cache adopted the live value");

        tracker.tick(1_100L, live(), sink());
        assertEquals(List.of(ALICE), expired);
    }

    @Test
    @DisplayName("an administratively cleared tag never produces an expiry")
    void clearedTagDoesNotExpire() {
        tracker.markTagged(ALICE, 1_000L);
        authoritative.put(ALICE, CombatTagTracker.NO_TAG_TICK);

        tracker.tick(1_000L, live(), sink());

        assertTrue(expired.isEmpty(), "the tag was removed, not elapsed");
        assertTrue(tracker.isEmpty());
    }

    @Test
    @DisplayName("untagging stops tracking immediately")
    void untaggingStopsTracking() {
        tracker.markTagged(ALICE, 1_000L);
        tracker.markUntagged(ALICE);
        authoritative.put(ALICE, 1_000L);

        tracker.tick(2_000L, live(), sink());

        assertTrue(expired.isEmpty());
        assertTrue(tracker.isEmpty());
    }

    /** The login path owes the notification for an offline player, so the sweep must stay quiet. */
    @Test
    @DisplayName("an offline player is dropped silently rather than notified")
    void offlinePlayerIsDroppedSilently() {
        tracker.markTagged(ALICE, 1_000L);
        // authoritative has no entry: the player is not connected.

        tracker.tick(1_000L, live(), sink());

        assertTrue(expired.isEmpty());
        assertTrue(tracker.isEmpty());
    }

    @Test
    @DisplayName("markTagged never moves a deadline backwards")
    void markTaggedKeepsTheLatestDeadline() {
        tracker.markTagged(ALICE, 1_000L);
        tracker.markTagged(ALICE, 500L);

        assertEquals(OptionalLong.of(1_000L), tracker.cachedDeadline(ALICE));
    }

    @Test
    @DisplayName("the sentinel deadline stops tracking instead of scheduling an expiry")
    void sentinelStopsTracking() {
        tracker.markTagged(ALICE, 1_000L);
        tracker.markTagged(ALICE, CombatTagTracker.NO_TAG_TICK);

        assertTrue(tracker.isEmpty());
    }

    @Test
    @DisplayName("players expire independently")
    void playersAreIndependent() {
        tracker.markTagged(ALICE, 500L);
        tracker.markTagged(BOB, 1_500L);
        authoritative.put(ALICE, 500L);
        authoritative.put(BOB, 1_500L);

        tracker.tick(500L, live(), sink());
        assertEquals(List.of(ALICE), expired);
        assertEquals(1, tracker.size());

        tracker.tick(1_500L, live(), sink());
        assertEquals(List.of(ALICE, BOB), expired);
        assertTrue(tracker.isEmpty());
    }

    @Test
    @DisplayName("re-tagging after expiry produces a new, independent expiry")
    void reTaggingProducesANewExpiry() {
        tracker.markTagged(ALICE, 500L);
        authoritative.put(ALICE, 500L);
        tracker.tick(500L, live(), sink());

        tracker.markTagged(ALICE, 2_000L);
        authoritative.put(ALICE, 2_000L);
        tracker.tick(2_000L, live(), sink());

        assertEquals(List.of(ALICE, ALICE), expired);
    }

    @Test
    @DisplayName("clear() drops everything, so an integrated-server restart starts clean")
    void clearDropsEverything() {
        tracker.markTagged(ALICE, 1_000L);
        tracker.markTagged(BOB, 1_000L);

        tracker.clear();

        assertTrue(tracker.isEmpty());
        assertEquals(0, tracker.size());
    }
}
