package com.runecraft.combattoggle.server.group;

import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.GroupPolicyMode;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.server.TeamOwnershipData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Deterministic multi-provider group resolver ({@code ct}, {@code ftbteams}, {@code vanilla}).
 *
 * <p>Explicitly excludes Combat Toggle's own visual scoreboard teams so nameplate indicators are
 * never misidentified as gameplay factions or groups.
 */
public final class GroupService {

    public static final String VANILLA_PROVIDER_ID = "vanilla";

    private GroupService() {}

    public static List<GroupInfo> resolveGroups(MinecraftServer server, UUID playerId, @Nullable ServerPlayer onlinePlayer) {
        if (server == null || playerId == null) return List.of();

        ServerRules.Rules rules = ServerRules.get();
        List<GroupInfo> out = null;

        for (String provider : rules.groupProviderOrder) {
            switch (provider) {
                case ManagedGroup.PROVIDER_ID -> {
                    List<ManagedGroup> managed = GroupSavedData.get(server).groupsFor(playerId);
                    if (!managed.isEmpty()) {
                        if (out == null) out = new ArrayList<>(managed.size() + 2);
                        for (ManagedGroup g : managed) out.add(g.toInfo());
                    }
                }
                case FtbTeamsBridge.PROVIDER_ID -> {
                    if (rules.enableFtbTeamsIntegration) {
                        GroupInfo ftb = FtbTeamsBridge.resolveGroup(playerId);
                        if (ftb != null) {
                            if (out == null) out = new ArrayList<>(2);
                            out.add(ftb);
                        }
                    }
                }
                case VANILLA_PROVIDER_ID -> {
                    if (rules.enableVanillaTeamGroups && onlinePlayer != null) {
                        GroupInfo vanilla = resolveVanillaTeamGroup(server, onlinePlayer, rules);
                        if (vanilla != null) {
                            if (out == null) out = new ArrayList<>(2);
                            out.add(vanilla);
                        }
                    }
                }
                default -> {}
            }
        }
        return out == null ? List.of() : out;
    }

    public static List<GroupInfo> resolveGroups(ServerPlayer player) {
        if (player == null || player.server == null) return List.of();
        return resolveGroups(player.server, player.getUUID(), player);
    }

    private static @Nullable GroupInfo resolveVanillaTeamGroup(MinecraftServer server,
                                                               ServerPlayer player,
                                                               ServerRules.Rules rules) {
        PlayerTeam team = player.getScoreboard().getPlayersTeam(player.getScoreboardName());
        if (team == null) return null;

        String name = team.getName();
        if (isCombatToggleVisualTeam(server, name, rules)) {
            return null;
        }

        Optional<Boolean> ffOverride = team.isAllowFriendlyFire() ? Optional.empty() : Optional.of(false);
        String display = team.getDisplayName() != null && !team.getDisplayName().getString().isBlank()
                ? team.getDisplayName().getString() : name;

        return new GroupInfo(VANILLA_PROVIDER_ID, name, display, ffOverride, GroupPolicyMode.INDIVIDUAL);
    }

    public static boolean isCombatToggleVisualTeam(MinecraftServer server, String teamName, ServerRules.Rules rules) {
        if (teamName == null) return false;
        if (teamName.equals(rules.combatTeamName) || teamName.equals(rules.peaceTeamName)) {
            return true;
        }
        return TeamOwnershipData.get(server).owns(teamName);
    }
}
