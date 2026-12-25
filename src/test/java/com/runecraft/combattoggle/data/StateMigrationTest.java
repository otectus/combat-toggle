package com.runecraft.combattoggle.data;

import com.runecraft.combattoggle.policy.CooldownPolicy;
import com.runecraft.combattoggle.policy.TagPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StateMigrationTest {

    @Nested
    @DisplayName("migrating pre-2.0.0 activity ticks")
    class LegacyActivityTicks {

        /**
         * The whole point of the schema bump: a legacy 0 meant "field never written", but resolved
         * as "activity at world tick 0", giving new players a full phantom cooldown.
         */
        @Test
        @DisplayName("a legacy zero becomes the no-activity sentinel")
        void zeroBecomesSentinel() {
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK,
                    StateMigration.migrateActivityTick(0L, StateMigration.LEGACY_SCHEMA));
        }

        @Test
        @DisplayName("a real legacy timestamp is preserved")
        void realTimestampSurvives() {
            assertEquals(50_000L, StateMigration.migrateActivityTick(50_000L, StateMigration.LEGACY_SCHEMA));
        }

        @ParameterizedTest(name = "a negative legacy value ({0}) becomes the sentinel")
        @ValueSource(longs = {-1L, -50L, Long.MIN_VALUE})
        void negativesBecomeSentinel(long raw) {
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK,
                    StateMigration.migrateActivityTick(raw, StateMigration.LEGACY_SCHEMA));
        }
    }

    @Nested
    @DisplayName("reading current-schema activity ticks")
    class CurrentActivityTicks {

        @Test
        @DisplayName("keeps zero as a real timestamp")
        void zeroIsRealNow() {
            assertEquals(0L, StateMigration.migrateActivityTick(0L, StateMigration.CURRENT_SCHEMA),
                    "under the current schema, tick 0 is an ordinary timestamp");
        }

        @Test
        @DisplayName("keeps the sentinel and normalises other negatives to it")
        void sentinelRoundTrips() {
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK, StateMigration.migrateActivityTick(
                    CooldownPolicy.NO_ACTIVITY_TICK, StateMigration.CURRENT_SCHEMA));
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK,
                    StateMigration.migrateActivityTick(-999L, StateMigration.CURRENT_SCHEMA));
        }
    }

    @Nested
    @DisplayName("migrating tag deadlines")
    class TagDeadlines {

        @Test
        @DisplayName("a legacy zero becomes the no-tag sentinel")
        void zeroBecomesSentinel() {
            assertEquals(TagPolicy.NO_TAG_TICK,
                    StateMigration.migrateTagDeadline(0L, StateMigration.LEGACY_SCHEMA));
        }

        @Test
        @DisplayName("a running legacy deadline is preserved so the tag survives the upgrade")
        void runningDeadlineSurvives() {
            assertEquals(12_345L, StateMigration.migrateTagDeadline(12_345L, StateMigration.LEGACY_SCHEMA));
            assertTrue(TagPolicy.isTagged(12_345L, 12_000L));
        }

        @Test
        @DisplayName("negatives normalise to the sentinel under both schemas")
        void negativesNormalise() {
            assertEquals(TagPolicy.NO_TAG_TICK,
                    StateMigration.migrateTagDeadline(-42L, StateMigration.LEGACY_SCHEMA));
            assertEquals(TagPolicy.NO_TAG_TICK,
                    StateMigration.migrateTagDeadline(-42L, StateMigration.CURRENT_SCHEMA));
        }
    }

    @Nested
    @DisplayName("repairing implausible stored values")
    class Sanitisation {

        @Test
        @DisplayName("an activity tick ahead of the world clock is rewound so it can drain")
        void futureActivityIsRewound() {
            assertEquals(1_000L, StateMigration.sanitizeActivityTick(9_999_999L, 1_000L));
            assertTrue(StateMigration.activityTickNeedsRepair(9_999_999L, 1_000L));
        }

        @Test
        @DisplayName("a plausible activity tick is left untouched")
        void plausibleActivityIsUntouched() {
            assertEquals(500L, StateMigration.sanitizeActivityTick(500L, 1_000L));
            assertFalse(StateMigration.activityTickNeedsRepair(500L, 1_000L));
            assertEquals(CooldownPolicy.NO_ACTIVITY_TICK,
                    StateMigration.sanitizeActivityTick(CooldownPolicy.NO_ACTIVITY_TICK, 1_000L));
            assertFalse(StateMigration.activityTickNeedsRepair(CooldownPolicy.NO_ACTIVITY_TICK, 1_000L));
        }

        @Test
        @DisplayName("an absurd tag deadline is clamped to the longest one an operator could set")
        void absurdDeadlineIsClamped() {
            long now = 1_000L;
            long clamped = StateMigration.sanitizeTagDeadline(Long.MAX_VALUE, now);

            assertEquals(now + StateMigration.MAX_PLAUSIBLE_TAG_TICKS, clamped);
            assertTrue(StateMigration.tagDeadlineNeedsRepair(Long.MAX_VALUE, now));
        }

        @Test
        @DisplayName("a deadline within the plausible range is left untouched")
        void plausibleDeadlineIsUntouched() {
            long now = 1_000L;
            long deadline = now + (30L * 20L);

            assertEquals(deadline, StateMigration.sanitizeTagDeadline(deadline, now));
            assertFalse(StateMigration.tagDeadlineNeedsRepair(deadline, now));
            assertEquals(TagPolicy.NO_TAG_TICK, StateMigration.sanitizeTagDeadline(TagPolicy.NO_TAG_TICK, now));
            assertFalse(StateMigration.tagDeadlineNeedsRepair(TagPolicy.NO_TAG_TICK, now));
        }

        @Test
        @DisplayName("an already-elapsed deadline is left alone so the expiry notification can still fire")
        void elapsedDeadlineIsUntouched() {
            assertEquals(500L, StateMigration.sanitizeTagDeadline(500L, 1_000L));
            assertFalse(StateMigration.tagDeadlineNeedsRepair(500L, 1_000L));
        }
    }
}
