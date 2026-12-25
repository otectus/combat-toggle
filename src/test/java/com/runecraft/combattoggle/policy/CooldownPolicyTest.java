package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.CooldownScope;
import com.runecraft.combattoggle.api.CooldownSource;
import com.runecraft.combattoggle.api.ToggleDirection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.runecraft.combattoggle.policy.CooldownPolicy.NO_ACTIVITY_TICK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CooldownPolicyTest {

    private static final long COOLDOWN_TICKS = 600L * 20L;

    @Nested
    @DisplayName("a player with no recorded activity")
    class NoActivity {

        /**
         * The 1.2.x regression this suite exists to prevent: activity ticks defaulted to 0, so on a
         * fresh world every new player computed a full cooldown out of an event that never happened.
         */
        @ParameterizedTest(name = "has no cooldown at world tick {0}")
        @ValueSource(longs = {0L, 1L, 100L, 11_999L, 12_000L, 1_000_000L})
        void hasNoCooldownAtAnyWorldAge(long nowTick) {
            CooldownState state = CooldownPolicy.resolve(
                    nowTick, NO_ACTIVITY_TICK, NO_ACTIVITY_TICK, Settings.defaults().build());

            assertFalse(state.active(), "a player who has done nothing must have no cooldown");
            assertEquals(0L, state.dominantRemainingTicks());
            assertEquals(CooldownSource.NONE, state.dominantSource());
        }

        @Test
        @DisplayName("is not blocked in either direction")
        void blocksNothing() {
            PolicySettings settings = Settings.defaults().scope(CooldownScope.BOTH).build();
            CooldownState state = CooldownPolicy.resolve(0L, NO_ACTIVITY_TICK, NO_ACTIVITY_TICK, settings);

            assertFalse(state.blocks(CooldownScope.BOTH, ToggleDirection.TO_PEACE));
            assertFalse(state.blocks(CooldownScope.BOTH, ToggleDirection.TO_COMBAT));
        }
    }

    @Nested
    @DisplayName("real activity at world tick 0")
    class ActivityAtTickZero {

        /**
         * The sentinel makes tick 0 an ordinary timestamp again, so activity recorded there behaves
         * like activity anywhere else. Under the old zero-default it was indistinguishable from
         * "nothing happened".
         */
        @Test
        @DisplayName("produces a real cooldown that drains normally")
        void isRepresentable() {
            PolicySettings settings = Settings.defaults().build();

            assertEquals(COOLDOWN_TICKS, CooldownPolicy.resolve(0L, NO_ACTIVITY_TICK, 0L, settings)
                    .dominantRemainingTicks());
            assertEquals(COOLDOWN_TICKS - 100L, CooldownPolicy.resolve(100L, NO_ACTIVITY_TICK, 0L, settings)
                    .dominantRemainingTicks());
            assertFalse(CooldownPolicy.resolve(COOLDOWN_TICKS, NO_ACTIVITY_TICK, 0L, settings).active());
        }
    }

    @Nested
    @DisplayName("expiry boundary")
    class Boundary {

        @Test
        @DisplayName("is active one tick before the deadline and inactive at it")
        void isExactlyAtTheDeadline() {
            PolicySettings settings = Settings.defaults().build();
            long start = 5_000L;

            assertEquals(1L, CooldownPolicy.resolve(start + COOLDOWN_TICKS - 1, NO_ACTIVITY_TICK, start, settings)
                    .dominantRemainingTicks());
            assertEquals(0L, CooldownPolicy.resolve(start + COOLDOWN_TICKS, NO_ACTIVITY_TICK, start, settings)
                    .dominantRemainingTicks());
            assertEquals(0L, CooldownPolicy.resolve(start + COOLDOWN_TICKS + 1, NO_ACTIVITY_TICK, start, settings)
                    .dominantRemainingTicks());
        }
    }

    @Nested
    @DisplayName("trigger switches")
    class Triggers {

        @ParameterizedTest(name = "onToggle={0} onPvp={1} -> toggle={2} pvp={3}")
        @CsvSource({
                "false, false, 0,     0",
                "true,  false, 12000, 0",
                "false, true,  0,     12000",
                "true,  true,  12000, 12000",
        })
        void contributeOnlyWhenEnabled(boolean onToggle, boolean onPvp, long expectedToggle, long expectedPvp) {
            PolicySettings settings = Settings.defaults()
                    .cooldownOnToggle(onToggle)
                    .cooldownOnPvp(onPvp)
                    .build();

            CooldownState state = CooldownPolicy.resolve(1_000L, 1_000L, 1_000L, settings);

            assertEquals(expectedToggle, state.toggleRemainingTicks());
            assertEquals(expectedPvp, state.pvpRemainingTicks());
        }

        @Test
        @DisplayName("a zero duration disables cooldowns regardless of triggers")
        void zeroDurationDisablesEverything() {
            PolicySettings settings = Settings.defaults()
                    .cooldownSeconds(0)
                    .cooldownOnToggle(true)
                    .cooldownOnPvp(true)
                    .build();

            assertEquals(CooldownState.NONE, CooldownPolicy.resolve(1_000L, 0L, 0L, settings));
        }
    }

    @Nested
    @DisplayName("corrupt timestamps")
    class Corrupt {

        /**
         * Reachable when playerdata is newer than the level: a restored backup, a rolled-back world,
         * or hand-edited NBT. The remainder must stay bounded by the configured duration rather than
         * becoming an arbitrarily long lockout.
         */
        @Test
        @DisplayName("a tick in the future is clamped to the configured duration, not amplified")
        void futureTickIsClamped() {
            PolicySettings settings = Settings.defaults().build();
            long remaining = CooldownPolicy.resolve(1_000L, NO_ACTIVITY_TICK, 9_999_999L, settings)
                    .dominantRemainingTicks();

            assertEquals(COOLDOWN_TICKS, remaining);
            assertTrue(remaining <= COOLDOWN_TICKS, "remaining must never exceed the configured duration");
        }

        @Test
        @DisplayName("are reported so an operator can tell corruption from configuration")
        void areDetectable() {
            assertTrue(CooldownPolicy.isFutureTick(500L, 100L));
            assertFalse(CooldownPolicy.isFutureTick(100L, 500L));
            assertFalse(CooldownPolicy.isFutureTick(NO_ACTIVITY_TICK, 100L),
                    "the sentinel is not a corrupt future timestamp");
        }
    }

    @Nested
    @DisplayName("dominant source")
    class Dominant {

        @Test
        @DisplayName("is the longer remainder, with PvP winning ties as the stricter story")
        void picksTheLongerRemainder() {
            assertEquals(CooldownSource.NONE, new CooldownState(0, 0).dominantSource());
            assertEquals(CooldownSource.TOGGLE, new CooldownState(100, 50).dominantSource());
            assertEquals(CooldownSource.PVP, new CooldownState(50, 100).dominantSource());
            assertEquals(CooldownSource.PVP, new CooldownState(100, 100).dominantSource());
            assertEquals(100L, new CooldownState(100, 50).dominantRemainingTicks());
            assertEquals(5_000L, new CooldownState(100, 50).dominantRemainingMs());
        }
    }
}
