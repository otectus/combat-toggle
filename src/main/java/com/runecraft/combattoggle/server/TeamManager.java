package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.TeamConflictPolicy;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.HashSet;
import java.util.Set;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Scoreboard-team management for nameplate visuals, respecting foreign team ownership.
 *
 * <p>Under the default {@link TeamConflictPolicy#PRESERVE_EXISTING}, players already on another
 * mod's or vanilla {@code /team} scoreboard team are never evicted or modified. Only teams created
 * and tracked in {@link TeamOwnershipData} are styled or cleaned up.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class TeamManager {

    private TeamManager() {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        styleTeams(event.getServer());
    }

    public static void onConfigReloaded() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        if (!ServerRules.get().useBossBarTimer) {
            ServerFeedback.removeAllBossBars();
        }

        if (!ServerRules.get().useScoreboardTeams) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) removePlayerFromTeams(p);
            cleanupTeams(server);
            return;
        }
        styleTeams(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean effective = CombatPolicyService.effectiveMode(p).effectiveCombat();
            updatePlayerTeam(p, effective);
        }
        cleanupRetiredOwnedTeams(server);
    }

    public static void styleTeams(MinecraftServer server) {
        ServerRules.Rules rules = ServerRules.get();
        if (!rules.teamsUsable) return;
        Scoreboard scoreboard = server.getScoreboard();
        TeamOwnershipData owned = TeamOwnershipData.get(server);
        applyTeamStyle(scoreboard, owned, rules.combatTeamName, ChatFormatting.RED, rules.combatEmoji, rules);
        applyTeamStyle(scoreboard, owned, rules.peaceTeamName, ChatFormatting.BLUE, rules.peaceEmoji, rules);
    }

    private static void applyTeamStyle(Scoreboard scoreboard, TeamOwnershipData owned,
                                       String teamName, ChatFormatting color,
                                       String emoji, ServerRules.Rules rules) {
        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (team == null) {
            team = scoreboard.addPlayerTeam(teamName);
            owned.markOwned(teamName);
        } else if (!owned.owns(teamName)) {
            // Existing team not yet recorded in ownership data: recognize default CT names safely,
            // refuse to restyle an unrelated pre-existing foreign team under PRESERVE_EXISTING.
            if (isDefaultCtName(teamName)) {
                owned.markOwned(teamName);
            } else if (rules.teamConflictPolicy == TeamConflictPolicy.PRESERVE_EXISTING) {
                CombatToggle.LOGGER.warn(
                        "Scoreboard team '{}' already exists and is not owned by Combat Toggle; skipping style override under PRESERVE_EXISTING.",
                        teamName);
                return;
            } else {
                CombatToggle.LOGGER.warn(
                        "Overriding pre-existing scoreboard team '{}' under OVERRIDE_WITH_WARNING.",
                        teamName);
                owned.markOwned(teamName);
            }
        }

        ChatFormatting wantColor = rules.useNameplateColors ? color : ChatFormatting.RESET;
        if (team.getColor() != wantColor) team.setColor(wantColor);

        Component wantPrefix = rules.useEmojiPrefixes ? Component.literal(emoji) : Component.empty();
        if (!wantPrefix.equals(team.getPlayerPrefix())) team.setPlayerPrefix(wantPrefix);

        if (!team.isAllowFriendlyFire()) team.setAllowFriendlyFire(true);
        if (team.canSeeFriendlyInvisibles()) team.setSeeFriendlyInvisibles(false);
    }

    /** Membership update — preserves foreign scoreboard teams by default. */
    public static void updatePlayerTeam(ServerPlayer player, boolean effectiveCombat) {
        if (player == null || player.server == null) return;
        ServerRules.Rules rules = ServerRules.get();
        if (!rules.teamsUsable) {
            removePlayerFromTeams(player);
            return;
        }

        Scoreboard scoreboard = player.getScoreboard();
        TeamOwnershipData owned = TeamOwnershipData.get(player.server);
        String name = player.getScoreboardName();
        String targetName = effectiveCombat ? rules.combatTeamName : rules.peaceTeamName;

        PlayerTeam current = scoreboard.getPlayersTeam(name);
        if (current != null && targetName.equals(current.getName())) return;

        if (current != null && !isOurTeam(current.getName(), rules, owned)) {
            if (rules.teamConflictPolicy == TeamConflictPolicy.PRESERVE_EXISTING) {
                // Respect the player's real scoreboard team — never evict them!
                return;
            }
            CombatToggle.LOGGER.warn("Moving player {} off foreign scoreboard team '{}' onto '{}' (OVERRIDE_WITH_WARNING)",
                    name, current.getName(), targetName);
            scoreboard.removePlayerFromTeam(name, current);
        } else if (current != null) {
            scoreboard.removePlayerFromTeam(name, current);
        }

        PlayerTeam target = scoreboard.getPlayerTeam(targetName);
        if (target == null) {
            styleTeams(player.server);
            target = scoreboard.getPlayerTeam(targetName);
        }
        if (target != null && (owned.owns(targetName) || isDefaultCtName(targetName))) {
            scoreboard.addPlayerToTeam(name, target);
            CombatToggle.LOGGER.debug("Assigned {} to visual team {}", name, targetName);
        }
    }

    public static void removePlayerFromTeams(ServerPlayer player) {
        if (player == null || player.server == null) return;
        ServerRules.Rules rules = ServerRules.get();
        Scoreboard scoreboard = player.getScoreboard();
        TeamOwnershipData owned = TeamOwnershipData.get(player.server);
        String name = player.getScoreboardName();
        PlayerTeam current = scoreboard.getPlayersTeam(name);
        if (current != null && isOurTeam(current.getName(), rules, owned)) {
            scoreboard.removePlayerFromTeam(name, current);
        }
    }

    /** Removes only empty teams owned by Combat Toggle. */
    public static int cleanupTeams(MinecraftServer server) {
        ServerRules.Rules rules = ServerRules.get();
        Scoreboard scoreboard = server.getScoreboard();
        TeamOwnershipData owned = TeamOwnershipData.get(server);
        Set<String> candidates = new HashSet<>(owned.allOwned());
        if (isDefaultCtName(rules.combatTeamName)) candidates.add(rules.combatTeamName);
        if (isDefaultCtName(rules.peaceTeamName)) candidates.add(rules.peaceTeamName);

        int removed = 0;
        for (String name : candidates) {
            PlayerTeam team = scoreboard.getPlayerTeam(name);
            if (team == null) {
                owned.unmarkOwned(name);
            } else if (team.getPlayers().isEmpty() && (owned.owns(name) || isDefaultCtName(name))) {
                scoreboard.removePlayerTeam(team);
                owned.unmarkOwned(name);
                removed++;
            }
        }
        if (removed > 0) CombatToggle.LOGGER.info("Removed {} empty Combat Toggle scoreboard team(s)", removed);
        return removed;
    }

    private static void cleanupRetiredOwnedTeams(MinecraftServer server) {
        ServerRules.Rules rules = ServerRules.get();
        Scoreboard scoreboard = server.getScoreboard();
        TeamOwnershipData owned = TeamOwnershipData.get(server);
        for (String name : new HashSet<>(owned.allOwned())) {
            if (name.equals(rules.combatTeamName) || name.equals(rules.peaceTeamName)) continue;
            PlayerTeam team = scoreboard.getPlayerTeam(name);
            if (team == null) {
                owned.unmarkOwned(name);
            } else if (team.getPlayers().isEmpty()) {
                scoreboard.removePlayerTeam(team);
                owned.unmarkOwned(name);
            }
        }
    }

    private static boolean isOurTeam(String teamName, ServerRules.Rules rules, TeamOwnershipData owned) {
        return owned.owns(teamName)
                || (isDefaultCtName(teamName) && (rules.combatTeamName.equals(teamName) || rules.peaceTeamName.equals(teamName)));
    }

    private static boolean isDefaultCtName(String name) {
        return "ct_combat".equals(name) || "ct_peace".equals(name)
                || "!ct_combat".equals(name) || "!ct_peace".equals(name);
    }
}
