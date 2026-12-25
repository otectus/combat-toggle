package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.CooldownScope;
import com.runecraft.combattoggle.api.ToggleDirection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TogglePolicyTest {

    private static final CooldownState NO_COOLDOWN = CooldownState.NONE;
    private static final CooldownState RUNNING_COOLDOWN = new CooldownState(0L, 400L);

    @Nested
    @DisplayName("requesting the mode you are already in")
    class AlreadyInMode {

        /**
         * Not a change, and not a refusal. Treating it as a change posted a state-change event,
         * started a toggle cooldown and churned scoreboard teams for a no-op.
         */
        @ParameterizedTest(name = "current={0} target={0} -> UNCHANGED")
        @CsvSource({"true", "false"})
        void isUnchanged(boolean mode) {
            assertEquals(TogglePolicy.Gate.UNCHANGED, TogglePolicy.evaluate(
                    mode, mode, false, NO_COOLDOWN, Settings.defaults().build(), TogglePolicy.Bypass.NONE));
        }

        @Test
        @DisplayName("is UNCHANGED even while tagged and on cooldown")
        void outranksEveryGuard() {
            assertEquals(TogglePolicy.Gate.UNCHANGED, TogglePolicy.evaluate(
                    true, true, true, RUNNING_COOLDOWN,
                    Settings.defaults().scope(CooldownScope.BOTH).build(), TogglePolicy.Bypass.NONE));
        }
    }

    @Nested
    @DisplayName("the tagged-player guard")
    class TagGuard {

        /**
         * The precedence rule for the contradictory config pair. Both flags on is ambiguous, so it
         * is resolved once here, identically for players and admins: force wins.
         */
        @ParameterizedTest(name = "force={0} allowToggle={1} -> tagged player reaching Peace allowed={2}")
        @CsvSource({
                "true,  false, false",
                "true,  true,  false",
                "false, false, false",
                "false, true,  true",
        })
        void forceBeatsAllowToggle(boolean force, boolean allowToggle, boolean allowed) {
            PolicySettings settings = Settings.defaults()
                    .forceCombatWhileTagged(force)
                    .allowToggleWhileTagged(allowToggle)
                    .build();

            TogglePolicy.Gate gate = TogglePolicy.evaluate(
                    true, false, true, NO_COOLDOWN, settings, TogglePolicy.Bypass.NONE);

            assertEquals(allowed ? TogglePolicy.Gate.ALLOWED : TogglePolicy.Gate.DENIED_TAGGED, gate);
            assertEquals(allowed, settings.peaceToggleAllowedWhileTagged());
        }

        @Test
        @DisplayName("never restricts entering Combat mode")
        void doesNotBlockEnteringCombat() {
            assertEquals(TogglePolicy.Gate.ALLOWED, TogglePolicy.evaluate(
                    false, true, true, NO_COOLDOWN, Settings.defaults().build(), TogglePolicy.Bypass.NONE));
        }

        @Test
        @DisplayName("does not apply to an untagged player")
        void doesNotApplyUntagged() {
            assertEquals(TogglePolicy.Gate.ALLOWED, TogglePolicy.evaluate(
                    true, false, false, NO_COOLDOWN, Settings.defaults().build(), TogglePolicy.Bypass.NONE));
        }

        @Test
        @DisplayName("is skipped by an admin bypass")
        void isSkippedByBypass() {
            assertEquals(TogglePolicy.Gate.ALLOWED, TogglePolicy.evaluate(
                    true, false, true, NO_COOLDOWN, Settings.defaults().build(),
                    new TogglePolicy.Bypass(true, false)));
        }
    }

    @Nested
    @DisplayName("the cooldown guard")
    class CooldownGuard {

        /** Every scope in both directions: the whole point of replacing the old boolean. */
        @ParameterizedTest(name = "scope={0} direction={1} -> denied={2}")
        @CsvSource({
                "BOTH,        TO_PEACE,  true",
                "BOTH,        TO_COMBAT, true",
                "PEACE_ONLY,  TO_PEACE,  true",
                "PEACE_ONLY,  TO_COMBAT, false",
                "COMBAT_ONLY, TO_PEACE,  false",
                "COMBAT_ONLY, TO_COMBAT, true",
                "NONE,        TO_PEACE,  false",
                "NONE,        TO_COMBAT, false",
        })
        void appliesPerScopeAndDirection(CooldownScope scope, ToggleDirection direction, boolean denied) {
            PolicySettings settings = Settings.defaults().scope(scope).build();
            boolean targetCombat = direction == ToggleDirection.TO_COMBAT;

            TogglePolicy.Gate gate = TogglePolicy.evaluate(
                    !targetCombat, targetCombat, false, RUNNING_COOLDOWN, settings, TogglePolicy.Bypass.NONE);

            assertEquals(denied ? TogglePolicy.Gate.DENIED_COOLDOWN : TogglePolicy.Gate.ALLOWED, gate);
            assertEquals(denied, RUNNING_COOLDOWN.blocks(scope, direction));
        }

        @Test
        @DisplayName("is skipped by an admin bypass")
        void isSkippedByBypass() {
            PolicySettings settings = Settings.defaults().scope(CooldownScope.BOTH).build();

            assertEquals(TogglePolicy.Gate.ALLOWED, TogglePolicy.evaluate(
                    true, false, false, RUNNING_COOLDOWN, settings, new TogglePolicy.Bypass(false, true)));
        }
    }

    @Nested
    @DisplayName("admin bypass construction")
    class AdminBypass {

        @Test
        @DisplayName("skips the tag guard but defers to allowAdminBypassCooldown for the cooldown")
        void respectsTheCooldownSwitch() {
            PolicySettings permitted = Settings.defaults().allowAdminBypassCooldown(true).build();
            PolicySettings refused = Settings.defaults().allowAdminBypassCooldown(false).build();

            TogglePolicy.Bypass allowed = TogglePolicy.Bypass.forAdmin(true, permitted);
            assertTrue(allowed.skipTagGuard());
            assertTrue(allowed.skipCooldown());

            TogglePolicy.Bypass partial = TogglePolicy.Bypass.forAdmin(true, refused);
            assertTrue(partial.skipTagGuard(), "bypass always skips the tag guard");
            assertFalse(partial.skipCooldown(), "allowAdminBypassCooldown=false must still hold");
        }

        @Test
        @DisplayName("an admin who did not ask for a bypass gets none")
        void notRequestedMeansNone() {
            assertEquals(TogglePolicy.Bypass.NONE,
                    TogglePolicy.Bypass.forAdmin(false, Settings.defaults().build()));
        }
    }

    @Nested
    @DisplayName("guard precedence")
    class Precedence {

        /**
         * A tagged player on cooldown gets the tag explanation, because clearing the cooldown alone
         * would not let them through.
         */
        @Test
        @DisplayName("the tag guard is reported before the cooldown guard")
        void tagBeatsCooldown() {
            PolicySettings settings = Settings.defaults().scope(CooldownScope.BOTH).build();

            assertEquals(TogglePolicy.Gate.DENIED_TAGGED, TogglePolicy.evaluate(
                    true, false, true, RUNNING_COOLDOWN, settings, TogglePolicy.Bypass.NONE));
        }
    }
}
