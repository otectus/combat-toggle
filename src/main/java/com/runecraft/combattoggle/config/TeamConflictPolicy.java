package com.runecraft.combattoggle.config;

/**
 * What to do when a player is already on a scoreboard team that Combat Toggle does not own.
 *
 * <p>Vanilla scoreboard membership is exclusive: {@code Scoreboard#addPlayerToTeam} removes the
 * player from whatever team they were on first. There is no way to show a Combat Toggle nameplate
 * <em>and</em> a factions/minigame/permissions nameplate through teams at the same time, so this is
 * a genuine either/or that the operator has to decide — it must not be hidden behind
 * {@code useScoreboardTeams}.
 *
 * <p>To turn nameplate indicators off entirely rather than choosing a winner, set
 * {@code useScoreboardTeams = false}.
 */
public enum TeamConflictPolicy {
    /**
     * Leave the foreign team alone and skip the Combat Toggle nameplate for that player.
     * The default: silently evicting players from another mod's teams breaks that mod.
     */
    PRESERVE_EXISTING,

    /**
     * Move the player onto the Combat Toggle team, evicting them from the foreign team.
     * Choose this only when Combat Toggle is the authoritative source of nameplates.
     */
    OVERRIDE
}
