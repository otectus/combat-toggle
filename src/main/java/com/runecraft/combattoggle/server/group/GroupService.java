package com.runecraft.combattoggle.server.group;

import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.GroupPolicyMode;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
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
 * Deterministic multi-provider group resolver.
 *
 * <p>Supports admin-managed Combat Toggle groups ({@code ct}), optional FTB Teams ({@code ftbteams}),
 * and vanilla scoreboard teams ({@code vanilla}). Explicitly excludes Combat Toggle's own visual
 * nameplate teams ({@code ct_combat}/{@code ct_peace} and anything owned in {@link TeamOwnershipData})
 * so visual indicators are never treated as factions or groups.
 */
public final class GroupService {

    public static final String VANILLA_PROVIDER_ID = "vanilla";

    private GroupService() {}

    /**
     * Resolves all non-CT groups for {@code playerId} in configured provider priority order.
     * Works for both online and offline players (vanilla scoreboard lookup requires an online
     * {@code player} reference or scoreboard entry).
     */
    public static List<GroupInfo> resolveGroups(MinecraftServer server, UUID playerId, @Nullable ServerPlayer onlinePlayer) {
        if (server == null || playerId == null) return List.of();

        ServerSettings settings = CTConfig.server();
        List<GroupInfo> out = null;

        for (String provider : settings.groupProviderOrder()) {
            switch (provider) {
                case ManagedGroup.PROVIDER_ID -> {
                    List<ManagedGroup> managed = GroupSavedData.get(server).groupsFor(playerId);
                    if (!managed.isEmpty()) {
                        if (out == null) out = new ArrayList<>(managed.size() + 2);
                        for (ManagedGroup g : managed) out.add(g.toInfo());
                    }
                }
                case FtbTeamsBridge.PROVIDER_ID -> {
                    if (settings.enableFtbTeamsIntegration()) {
                        GroupInfo ftb = FtbTeamsBridge.resolveGroup(playerId);
                        if (ftb != null) {
                            if (out == null) out = new ArrayList<>(2);
                            out.add(ftb);
                        }
                    }
                }
                case VANILLA_PROVIDER_ID -> {
                    if (settings.enableVanillaTeamGroups() && onlinePlayer != null) {
                        GroupInfo vanilla = resolveVanillaTeamGroup(server, onlinePlayer, settings);
                        if (vanilla != null) {
                            if (out == null) out = new ArrayList<>(2);
                            out.add(vanilla);
                        }
                    }
                }
                default -> { /* validated out at config load */ }
            }
        }
        return out == null ? List.of() : out;
    }

    /** Convenience overload for an online player. */
    public static List<GroupInfo> resolveGroups(ServerPlayer player) {
        if (player == null || player.server == null) return List.of();
        return resolveGroups(player.server, player.getUUID(), player);
    }

    private static @Nullable GroupInfo resolveVanillaTeamGroup(MinecraftServer server,
                                                               ServerPlayer player,
                                                               ServerSettings settings) {
        PlayerTeam team = player.getScoreboard().getPlayersTeam(player.getScoreboardName());
        if (team == null) return null;

        String name = team.getName();
        // CRITICAL: Combat Toggle's own visual nameplate teams are NEVER gameplay groups!
        if (isCombatToggleVisualTeam(server, name, settings)) {
            return null;
        }

        // Honor vanilla scoreboard team friendly-fire=false strictly; if true, defer to server default
        // (or allow if server default is true).
        Optional<Boolean> ffOverride = team.isAllowFriendlyFire() ? Optional.empty() : Optional.of(false);
        String display = team.getDisplayName() != null && !team.getDisplayName().getString().isBlank()
                ? team.getDisplayName().getString() : name;

        return new GroupInfo(VANILLA_PROVIDER_ID, name, display, ffOverride, GroupPolicyMode.INDIVIDUAL);
    }

    /** True if {@code teamName} is a Combat Toggle visual nameplate team rather than a real team. */
    public static boolean isCombatToggleVisualTeam(MinecraftServer server, String teamName, ServerSettings settings) {
        if (teamName == null) return false;
        if (teamName.equals(settings.combatTeamName()) || teamName.equals(settings.peaceTeamName())) {
            return true;
        }
        return TeamOwnershipData.get(server).owns(teamName);
    }
}
