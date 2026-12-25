package com.runecraft.combattoggle.policy;

/**
 * The mode-based PvP rule, and the reason a hit was refused. Pure and unit-testable.
 *
 * <p>This covers <em>mode policy only</em>. The damage-type denylist and the attribution question
 * ("which player is responsible for this damage source?") are separate concerns handled by the
 * enforcement layer, because they need Minecraft types.
 */
public final class PvpPolicy {

    /** Why a hit between two players was refused. */
    public enum Denial {
        /** The hit is permitted. */
        NONE,
        /** The attacker is in Peace mode. */
        ATTACKER_PEACE,
        /** The victim is in Peace mode and the server requires both parties in Combat. */
        VICTIM_PEACE,
        /** Both parties are in Peace mode; telling the attacker only half the story is misleading. */
        BOTH_PEACE
    }

    private PvpPolicy() {}

    /**
     * @param requireBoth when true, both parties must be in Combat mode; when false only the
     *                    attacker's mode matters and the victim cannot opt out
     */
    public static boolean isAllowed(boolean attackerCombat, boolean victimCombat, boolean requireBoth) {
        return requireBoth ? (attackerCombat && victimCombat) : attackerCombat;
    }

    /** The same rule, but reporting which side (or both) caused the refusal. */
    public static Denial evaluate(boolean attackerCombat, boolean victimCombat, boolean requireBoth) {
        if (isAllowed(attackerCombat, victimCombat, requireBoth)) return Denial.NONE;
        if (!requireBoth) return Denial.ATTACKER_PEACE;
        if (!attackerCombat && !victimCombat) return Denial.BOTH_PEACE;
        return attackerCombat ? Denial.VICTIM_PEACE : Denial.ATTACKER_PEACE;
    }
}
