package com.runecraft.combattoggle.policy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.runecraft.combattoggle.policy.TagPolicy.NO_TAG_TICK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TagPolicyTest {

    private static final long THIRTY_SECONDS = 30L * 20L;

    @Test
    @DisplayName("an untagged player is tagged, and the tag reads as fresh")
    void firstTag() {
        TagPolicy.Result result = TagPolicy.apply(1_000L, NO_TAG_TICK, THIRTY_SECONDS);

        assertEquals(1_600L, result.deadlineTick());
        assertTrue(result.extended());
        assertTrue(result.freshTag());
    }

    @Test
    @DisplayName("a hit during a running tag extends it without reading as fresh")
    void extensionIsNotFresh() {
        TagPolicy.Result first = TagPolicy.apply(100L, NO_TAG_TICK, THIRTY_SECONDS);
        TagPolicy.Result second = TagPolicy.apply(500L, first.deadlineTick(), THIRTY_SECONDS);

        assertEquals(1_100L, second.deadlineTick());
        assertTrue(second.extended(), "the deadline moved from 700 to 1100");
        assertFalse(second.freshTag(), "the player was already tagged, so this must not re-announce");
    }

    /**
     * Duration is absolute, not cumulative. Without this, {@code /combattoggle tag player 5} against
     * a running 30-second tag would either shorten it or claim to have applied 5 seconds.
     */
    @Test
    @DisplayName("a shorter request against a longer running tag changes nothing")
    void shorterRequestIsANoOp() {
        TagPolicy.Result running = TagPolicy.apply(100L, NO_TAG_TICK, THIRTY_SECONDS);
        TagPolicy.Result shorter = TagPolicy.apply(200L, running.deadlineTick(), 5L * 20L);

        assertEquals(running.deadlineTick(), shorter.deadlineTick(), "the deadline must not move backwards");
        assertFalse(shorter.extended());
        assertFalse(shorter.freshTag());
    }

    @Test
    @DisplayName("re-tagging after natural expiry is a fresh tag again")
    void reTaggingAfterExpiryIsFresh() {
        TagPolicy.Result first = TagPolicy.apply(100L, NO_TAG_TICK, THIRTY_SECONDS);
        TagPolicy.Result second = TagPolicy.apply(first.deadlineTick() + 1, first.deadlineTick(), THIRTY_SECONDS);

        assertTrue(second.extended());
        assertTrue(second.freshTag());
    }

    @Test
    @DisplayName("the tag is active up to the deadline and not at it")
    void deadlineBoundary() {
        long deadline = 1_000L;

        assertTrue(TagPolicy.isTagged(deadline, 999L));
        assertFalse(TagPolicy.isTagged(deadline, 1_000L));
        assertFalse(TagPolicy.isTagged(deadline, 1_001L));
        assertEquals(1L, TagPolicy.remainingTicks(deadline, 999L));
        assertEquals(0L, TagPolicy.remainingTicks(deadline, 1_000L));
    }

    @Test
    @DisplayName("the sentinel never reads as tagged, at any tick")
    void sentinelIsNeverTagged() {
        assertFalse(TagPolicy.isTagged(NO_TAG_TICK, 0L));
        assertFalse(TagPolicy.isTagged(NO_TAG_TICK, -5L));
        assertFalse(TagPolicy.isTagged(NO_TAG_TICK, 1_000_000L));
        assertEquals(0L, TagPolicy.remainingTicks(NO_TAG_TICK, 0L));
    }

    @Test
    @DisplayName("a zero duration applies nothing, so tagging can be switched off")
    void zeroDurationDoesNothing() {
        TagPolicy.Result result = TagPolicy.apply(100L, NO_TAG_TICK, 0L);

        assertEquals(NO_TAG_TICK, result.deadlineTick());
        assertFalse(result.extended());
        assertFalse(result.freshTag());
    }
}
