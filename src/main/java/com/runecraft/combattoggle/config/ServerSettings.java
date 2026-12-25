package com.runecraft.combattoggle.config;

import com.runecraft.combattoggle.api.ClientModNotice;
import com.runecraft.combattoggle.api.CombatLogAction;
import com.runecraft.combattoggle.policy.PolicySettings;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;

import java.util.List;
import java.util.Set;

/**
 * Immutable validated snapshot of the whole server config, rebuilt atomically on load/reload.
 */
public record ServerSettings(
        PolicySettings policy,
        Set<ResourceKey<DamageType>> blockedDamageTypes,
        boolean useScoreboardTeams,
        TeamConflictPolicy teamConflictPolicy,
        String combatTeamName,
        String peaceTeamName,
        boolean useNameplateColors,
        boolean useEmojiPrefixes,
        String combatPrefix,
        String peacePrefix,
        boolean teamNamesUsable,
        int adminPermissionLevel,
        boolean announceAdminActionsToTarget,
        boolean sendWelcomeMessage,
        boolean playToggleSounds,
        // --- 2.1.0 administration & access
        boolean enableShortCommandAliases,
        boolean resetModeOnJoin,
        boolean auditLog,
        int toggleWarmupSeconds,
        int toggleRateLimitMs,
        // --- 2.1.0 zoning & arenas
        Set<String> enabledDimensions,
        int spawnSafeRadius,
        int arenaEntryGraceSeconds,
        int arenaEntryGraceCooldownSeconds,
        // --- 2.1.0 groups & teams
        boolean enableVanillaTeamGroups,
        boolean enableFtbTeamsIntegration,
        boolean allowGroupLeadersToggleGroupMode,
        List<String> groupProviderOrder,
        // --- 2.1.0 pets, mounts & indirect enforcement
        boolean protectPeacePlayersPets,
        boolean protectOfflineOwnersPets,
        boolean suppressPetPvpTargeting,
        boolean gatePotionsAndHooks,
        boolean blockUnattributedExplosionsNearPeace,
        boolean tagOnAttemptedHit,
        // --- 2.1.0 lifecycle, combat logging & escape restrictions
        CombatLogAction combatLogAction,
        boolean freezeCooldownOffline,
        boolean announceCombatLog,
        double combatLogBodyHealthMultiplier,
        int combatLogBodyDurationSeconds,
        boolean clearTagOnDeath,
        int respawnProtectionSeconds,
        Set<String> taggedBlockedCommands,
        boolean taggedBlockEnderTeleport,
        boolean taggedBlockPortals,
        boolean taggedBlockElytra,
        boolean taggedBlockRiptide,
        // --- 2.1.0 vanilla-client feedback & optional client notice
        boolean useActionBarTimers,
        boolean useTitleOnModeChange,
        boolean useBossBarTimer,
        boolean notifyVictimOnBlockedPvp,
        ClientModNotice clientModNotice,
        int clientModNoticeDelayTicks,
        String clientModDownloadUrl
) {
    public static final String DEFAULT_DOWNLOAD_URL = "https://www.curseforge.com/minecraft/mc-mods/combat-toggle";

    public ServerSettings {
        blockedDamageTypes = blockedDamageTypes == null ? Set.of() : Set.copyOf(blockedDamageTypes);
        enabledDimensions = enabledDimensions == null ? Set.of() : Set.copyOf(enabledDimensions);
        groupProviderOrder = groupProviderOrder == null ? List.of("ct", "ftbteams", "vanilla") : List.copyOf(groupProviderOrder);
        taggedBlockedCommands = taggedBlockedCommands == null ? Set.of() : Set.copyOf(taggedBlockedCommands);
        combatLogAction = combatLogAction == null ? CombatLogAction.NONE : combatLogAction;
        clientModNotice = clientModNotice == null ? ClientModNotice.OFF : clientModNotice;
        clientModDownloadUrl = clientModDownloadUrl == null ? "" : clientModDownloadUrl;
    }

    public boolean teamsActive() {
        return useScoreboardTeams && teamNamesUsable;
    }

    public boolean hasDamageTypeDenylist() {
        return !blockedDamageTypes.isEmpty();
    }

    public boolean isDimensionActive(String dimensionId) {
        return enabledDimensions.isEmpty() || enabledDimensions.contains(dimensionId);
    }

    public long spawnSafeRadiusSq() {
        long r = Math.max(0, spawnSafeRadius);
        return r * r;
    }

    public long toggleWarmupTicks() {
        return Math.max(0L, toggleWarmupSeconds) * PolicySettings.TICKS_PER_SECOND;
    }

    public long respawnProtectionTicks() {
        return Math.max(0L, respawnProtectionSeconds) * PolicySettings.TICKS_PER_SECOND;
    }

    public long arenaEntryGraceTicks() {
        return Math.max(0L, arenaEntryGraceSeconds) * PolicySettings.TICKS_PER_SECOND;
    }

    public long arenaEntryGraceCooldownTicks() {
        return Math.max(0L, arenaEntryGraceCooldownSeconds) * PolicySettings.TICKS_PER_SECOND;
    }

    public boolean anyTaggedRestriction() {
        return taggedBlockEnderTeleport || taggedBlockPortals || taggedBlockElytra
                || taggedBlockRiptide || !taggedBlockedCommands.isEmpty();
    }

    /**
     * Snapshot used before the server config loads, mirroring 1.20.1 declared defaults so upgraded
     * 2.0.0 servers see zero unintended behavioural flips.
     */
    public static ServerSettings defaults() {
        return new ServerSettings(
                PolicySettings.defaults(),
                Set.of(),
                true,
                TeamConflictPolicy.PRESERVE_EXISTING,
                "ct_combat",
                "ct_peace",
                true,
                true,
                "⚔ ",
                "☕ ",
                true,
                2,
                true,
                true,
                true,
                // 2.1.0 admin
                true,
                false,
                true,
                0,
                500,
                // 2.1.0 zoning
                Set.of(),
                0,
                0,
                30,
                // 2.1.0 groups
                true,
                true,
                false,
                List.of("ct", "ftbteams", "vanilla"),
                // 2.1.0 pets & indirect
                true,
                true,
                true,
                true,
                false,
                false, // 1.20.1 preserves successful-damage default!
                // 2.1.0 lifecycle & combat logging (opt-in on 1.20.1 so upgraded 2.0.0 keeps semantics)
                CombatLogAction.NONE,
                false,
                true,
                1.0D,
                -1,
                false,
                0,
                Set.of(),
                false,
                false,
                false,
                false,
                // 2.1.0 feedback & client notice
                true,
                false,
                false,
                false,
                ClientModNotice.ONCE,
                100,
                DEFAULT_DOWNLOAD_URL);
    }
}
