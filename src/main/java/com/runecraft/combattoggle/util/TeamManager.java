package com.runecraft.combattoggle.util;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.config.TeamConflictPolicy;
import com.runecraft.combattoggle.server.TeamOwnershipData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Maintains the vanilla scoreboard teams used for nameplate colours and prefixes.
 *
 * <p>Two structural rules keep this from fighting other mods and from flooding clients.
 *
 * <p><b>Creation is separate from membership.</b> {@link #reconcile} creates and configures the
 * teams, and runs only at server start, on a config reload, and on {@code /combattoggle resync}.
 * {@link #updatePlayerTeam} does nothing but move a player, and does even that only when they are
 * not already where they belong. Previously every login, respawn, toggle and admin command called
 * four setters on each of the two teams; each vanilla {@code PlayerTeam} setter calls
 * {@code ServerScoreboard#onTeamChanged}, which broadcasts the whole team to every client whether
 * or not the value changed, so a single toggle sent eight redundant team packets to everyone
 * online plus the membership packets that actually mattered.
 *
 * <p><b>Foreign teams are not taken over by default.</b> Vanilla team membership is exclusive —
 * {@code Scoreboard#addPlayerToTeam} removes the player from their current team first — so the old
 * code's "remove from CT teams only" guard did not preserve anything: the unconditional add that
 * followed evicted players from factions, minigame, and permission teams anyway. What happens now
 * is the operator's explicit choice, via {@code teamConflictPolicy}.
 */
public final class TeamManager {

    /** Set false when a configured team name collides with a team this mod does not own. */
    private static volatile boolean teamsUsable = true;

    /** Players already reported as skipped for a foreign team, so the log says it once each. */
    private static final Set<UUID> reportedConflicts = new HashSet<>();

    private TeamManager() {}

    /** True if nameplate teams are currently usable: enabled, validly named, and not colliding. */
    public static boolean active() {
        return CTConfig.server().teamsActive() && teamsUsable;
    }

    /**
     * Brings the scoreboard in line with the current config, then re-applies membership for every
     * online player.
     *
     * <p>Must run on the server thread. Safe to call repeatedly: it is idempotent, and a run that
     * changes nothing sends no packets.
     */
    public static void reconcile(MinecraftServer server) {
        ServerSettings settings = CTConfig.server();
        Scoreboard scoreboard = server.getScoreboard();
        TeamOwnershipData ownership = TeamOwnershipData.get(server);

        reportedConflicts.clear();

        if (!settings.teamsActive()) {
            // Feature switched off, or the names are unusable. Either way, clean up after ourselves
            // rather than leaving orphaned teams and stranded members behind.
            removeOwnedTeams(scoreboard, ownership, ownership.owned());
            teamsUsable = true;
            return;
        }

        String combatName = settings.combatTeamName();
        String peaceName = settings.peaceTeamName();

        // Teams we created that are no longer configured -- typically the previous names after a
        // rename. Their members must be released before the team is deleted.
        List<String> orphans = new ArrayList<>();
        for (String owned : ownership.owned()) {
            if (!owned.equals(combatName) && !owned.equals(peaceName)) orphans.add(owned);
        }
        if (!orphans.isEmpty()) {
            CombatToggle.LOGGER.info("Removing {} Combat Toggle scoreboard team(s) no longer in the config: {}",
                    orphans.size(), orphans);
            removeOwnedTeams(scoreboard, ownership, orphans);
        }

        boolean combatOk = ensureTeam(scoreboard, ownership, combatName, ChatFormatting.RED,
                settings.combatPrefix(), settings);
        boolean peaceOk = ensureTeam(scoreboard, ownership, peaceName, ChatFormatting.BLUE,
                settings.peacePrefix(), settings);

        teamsUsable = combatOk && peaceOk;
        if (!teamsUsable) {
            CombatToggle.LOGGER.error(
                    "Nameplate teams are disabled for this session. Rename combatTeamName/peaceTeamName to names "
                            + "that are not already in use, then run /combattoggle resync.");
            return;
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            updatePlayerTeam(player, isCombat(player));
        }
    }

    private static boolean isCombat(ServerPlayer player) {
        return com.runecraft.combattoggle.server.CombatPolicyService.effectiveModeFor(player).effectiveCombat();
    }

    /**
     * Creates the team if absent, or configures it if we own it.
     *
     * @return false if a team of that name exists and belongs to someone else
     */
    private static boolean ensureTeam(Scoreboard scoreboard, TeamOwnershipData ownership, String name,
                                      ChatFormatting color, String prefix, ServerSettings settings) {
        PlayerTeam team = scoreboard.getPlayerTeam(name);

        if (team == null) {
            team = scoreboard.addPlayerTeam(name);
            ownership.markOwned(name);
            CombatToggle.LOGGER.info("Created scoreboard team '{}' for Combat Toggle nameplates.", name);
        } else if (!ownership.owns(name)) {
            CombatToggle.LOGGER.error(
                    "Scoreboard team '{}' already exists and was not created by Combat Toggle. Refusing to "
                            + "repaint or take over another owner's team.", name);
            return false;
        }

        configure(team, color, prefix, settings);
        return true;
    }

    /**
     * Applies the configured appearance, touching only values that actually differ.
     *
     * <p>Every setter here broadcasts the team to all clients, so comparing first is the difference
     * between zero packets and four per team per call.
     */
    private static void configure(PlayerTeam team, ChatFormatting color, String prefix, ServerSettings settings) {
        ChatFormatting targetColor = settings.useNameplateColors() ? color : ChatFormatting.RESET;
        if (team.getColor() != targetColor) {
            team.setColor(targetColor);
        }

        Component targetPrefix = settings.useEmojiPrefixes() ? Component.literal(prefix) : Component.empty();
        if (!targetPrefix.equals(team.getPlayerPrefix())) {
            team.setPlayerPrefix(targetPrefix);
        }

        // Combat Toggle's own rules decide who may hit whom; the team must not add a second,
        // invisible layer of PvP gating on top.
        if (!team.isAllowFriendlyFire()) {
            team.setAllowFriendlyFire(true);
        }
        if (team.canSeeFriendlyInvisibles()) {
            team.setSeeFriendlyInvisibles(false);
        }
    }

    /**
     * Puts a player on the team matching their mode, if that is possible and not already the case.
     *
     * <p>Cheap and idempotent: the common call, where the player is already on the right team,
     * returns without sending anything.
     */
    public static void updatePlayerTeam(ServerPlayer player, boolean combatEnabled) {
        ServerSettings settings = CTConfig.server();
        Scoreboard scoreboard = player.getScoreboard();
        String playerName = player.getScoreboardName();

        if (!settings.teamsActive() || !teamsUsable) {
            removePlayerFromTeams(player);
            return;
        }

        String targetName = combatEnabled ? settings.combatTeamName() : settings.peaceTeamName();
        PlayerTeam target = scoreboard.getPlayerTeam(targetName);
        if (target == null) {
            // reconcile() has not run yet, or it failed. Do not create teams from a per-player path.
            return;
        }

        PlayerTeam current = scoreboard.getPlayersTeam(playerName);
        if (current == target) return;

        if (current != null && !isOwnedTeam(player.server, current.getName())) {
            if (settings.teamConflictPolicy() == TeamConflictPolicy.PRESERVE_EXISTING) {
                if (reportedConflicts.add(player.getUUID())) {
                    CombatToggle.LOGGER.debug(
                            "{} is on scoreboard team '{}', which Combat Toggle does not own, so no nameplate "
                                    + "indicator is applied. Set teamConflictPolicy=OVERRIDE to take precedence.",
                            playerName, current.getName());
                }
                return;
            }
            CombatToggle.LOGGER.debug("Moving {} from foreign team '{}' to '{}' (teamConflictPolicy=OVERRIDE)",
                    playerName, current.getName(), targetName);
        }

        scoreboard.addPlayerToTeam(playerName, target);
    }

    /** Removes a player from Combat Toggle's own teams, leaving any foreign team alone. */
    public static void removePlayerFromTeams(ServerPlayer player) {
        Scoreboard scoreboard = player.getScoreboard();
        String playerName = player.getScoreboardName();
        PlayerTeam current = scoreboard.getPlayersTeam(playerName);
        if (current == null) return;
        if (!isOwnedTeam(player.server, current.getName())) return;
        scoreboard.removePlayerFromTeam(playerName, current);
    }

    private static boolean isOwnedTeam(MinecraftServer server, String teamName) {
        return TeamOwnershipData.get(server).owns(teamName);
    }

    /** Empties and deletes the named teams, which must all be ones this mod created. */
    private static void removeOwnedTeams(Scoreboard scoreboard, TeamOwnershipData ownership, Iterable<String> names) {
        for (String name : names) {
            PlayerTeam team = scoreboard.getPlayerTeam(name);
            if (team != null) {
                for (String member : List.copyOf(team.getPlayers())) {
                    scoreboard.removePlayerFromTeam(member, team);
                }
                scoreboard.removePlayerTeam(team);
            }
            ownership.markNotOwned(name);
        }
    }

    /** Drops per-session diagnostics state. Called on server stop. */
    public static void resetForServer() {
        teamsUsable = true;
        reportedConflicts.clear();
    }
}
