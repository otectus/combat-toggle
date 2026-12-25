package com.runecraft.combattoggle;

import com.runecraft.combattoggle.common.ServerRules;
import org.junit.jupiter.api.AfterEach;

/**
 * Shared helper for building a {@link ServerRules.Rules} snapshot in tests.
 *
 * <p>The whole point of {@code ServerRules} is that the gameplay math no longer reads
 * {@code ForgeConfigSpec} directly, so none of these tests need Minecraft, Forge, or a config file —
 * they just publish a hand-built snapshot and call the logic.
 */
public abstract class TestRules {

    protected ServerRules.Rules rules;

    protected ServerRules.Rules withRules() {
        rules = new ServerRules.Rules();
        ServerRules.setForTesting(rules);
        return rules;
    }

    /** Sets both attacker and victim tag durations from one value in seconds. */
    protected void tagSeconds(int seconds) {
        rules.combatTagSeconds = seconds;
        rules.tagSecondsAttacker = seconds;
        rules.tagSecondsVictim = seconds;
        rules.tagTicksAttacker = seconds * 20L;
        rules.tagTicksVictim = seconds * 20L;
    }

    protected void cooldownSeconds(int seconds) {
        rules.cooldownSeconds = seconds;
        rules.cooldownTicks = seconds * 20L;
    }

    @AfterEach
    void restoreRules() {
        ServerRules.reset();
    }
}
