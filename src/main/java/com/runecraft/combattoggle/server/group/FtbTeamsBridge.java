package com.runecraft.combattoggle.server.group;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.GroupPolicyMode;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * Optional soft adapter for FTB Teams ({@code ftbteams}) with zero compile-time or runtime dependency.
 *
 * <p>Uses cached reflection against {@code dev.ftb.mods.ftbteams.api.FTBTeamsAPI} only when the
 * mod is present and enabled in config. Only party and server teams are treated as multi-player
 * groups (single-player personal teams are ignored). Degrades safely without crashing if absent or
 * on an incompatible version.
 */
public final class FtbTeamsBridge {

    public static final String PROVIDER_ID = "ftbteams";

    private static volatile boolean initialized;
    private static volatile boolean available;

    private static Method mApi;
    private static Method mIsManagerLoaded;
    private static Method mGetManager;
    private static Method mGetTeamForPlayerId;
    private static Method mIsPartyTeam;
    private static Method mIsServerTeam;
    private static Method mGetTeamId;
    private static Method mGetShortName;

    private FtbTeamsBridge() {}

    public static boolean isAvailable() {
        if (!initialized) init();
        return available;
    }

    private static synchronized void init() {
        if (initialized) return;
        initialized = true;
        if (!ModList.get().isLoaded("ftbteams")) {
            available = false;
            return;
        }
        try {
            Class<?> apiClass = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI");
            Class<?> apiIface = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI$API");
            Class<?> managerClass = Class.forName("dev.ftb.mods.ftbteams.api.TeamManager");
            Class<?> teamClass = Class.forName("dev.ftb.mods.ftbteams.api.Team");

            mApi = apiClass.getMethod("api");
            mIsManagerLoaded = apiIface.getMethod("isManagerLoaded");
            mGetManager = apiIface.getMethod("getManager");
            mGetTeamForPlayerId = managerClass.getMethod("getTeamForPlayerID", UUID.class);
            mIsPartyTeam = teamClass.getMethod("isPartyTeam");
            mIsServerTeam = teamClass.getMethod("isServerTeam");
            mGetTeamId = teamClass.getMethod("getId");
            mGetShortName = teamClass.getMethod("getShortName");

            available = true;
            CombatToggle.LOGGER.info("FTB Teams detected; optional party/server team group provider enabled.");
        } catch (Throwable t) {
            available = false;
            CombatToggle.LOGGER.warn("FTB Teams is installed but its API did not match expected signatures; FTB Teams group adapter disabled ({}).",
                    t.getClass().getSimpleName());
        }
    }

    /** Resolves a player's FTB Teams party or server team, or null if none / unavailable. */
    public static @Nullable GroupInfo resolveGroup(UUID playerId) {
        if (playerId == null || !isAvailable()) return null;
        try {
            Object api = mApi.invoke(null);
            if (api == null || !Boolean.TRUE.equals(mIsManagerLoaded.invoke(api))) return null;
            Object manager = mGetManager.invoke(api);
            if (manager == null) return null;

            Object optTeam = mGetTeamForPlayerId.invoke(manager, playerId);
            if (!(optTeam instanceof Optional<?> opt) || opt.isEmpty()) return null;
            Object team = opt.get();

            boolean party = Boolean.TRUE.equals(mIsPartyTeam.invoke(team));
            boolean server = Boolean.TRUE.equals(mIsServerTeam.invoke(team));
            if (!party && !server) {
                // Single-player personal FTB team is not a shared group.
                return null;
            }

            Object idObj = mGetTeamId.invoke(team);
            if (idObj == null) return null;
            String groupId = idObj.toString();
            Object nameObj = mGetShortName.invoke(team);
            String displayName = nameObj != null && !nameObj.toString().isBlank() ? nameObj.toString() : groupId;

            return new GroupInfo(PROVIDER_ID, groupId, displayName, Optional.empty(), GroupPolicyMode.INDIVIDUAL);
        } catch (Throwable t) {
            CombatToggle.LOGGER.debug("FTB Teams lookup failed for {}: {}", playerId, t.toString());
            return null;
        }
    }
}
