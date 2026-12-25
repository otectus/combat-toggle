package com.runecraft.combattoggle.common;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.CombatMode;
import com.runecraft.combattoggle.api.CooldownScope;
import com.runecraft.combattoggle.api.GroupModePolicy;
import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import com.runecraft.combattoggle.api.event.CombatPolicyReloadedEvent;
import com.runecraft.combattoggle.policy.PolicySettings;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Immutable-by-convention snapshot of the server config with atomic validation and last-known-good
 * retention on reload failure.
 */
public final class ServerRules {

    private ServerRules() {}

    static final String DEFAULT_DOWNLOAD_URL = "https://www.curseforge.com/minecraft/mc-mods/combat-toggle";

    public static final class Rules {
        // --- combat & tagging
        public int cooldownSeconds = 600;
        public long cooldownTicks = 600L * 20L;
        public int combatTagSeconds = 30;
        public int tagSecondsAttacker = 30;
        public int tagSecondsVictim = 30;
        public long tagTicksAttacker = 30L * 20L;
        public long tagTicksVictim = 30L * 20L;
        public boolean requireBoth = true;
        public boolean forceCombatWhileTagged = true;
        public boolean allowToggleWhileTagged = false;
        public boolean allowAdminBypassCooldown = true;
        public boolean allowAdminBypassTag = true;
        public boolean cooldownTriggersOnToggle = false;
        public boolean cooldownTriggersOnPvp = true;
        public boolean cooldownAppliesToPeaceOnly = true;
        public boolean cooldownAppliesToVictim = true;
        public boolean tagVictimOnlyIfInCombat = true;
        public long toggleRateLimitMs = 500L;
        public int toggleWarmupSeconds = 0;
        public long toggleWarmupTicks = 0L;
        public boolean defaultModeCombat = false;
        public boolean resetModeOnJoin = false;
        public boolean auditLog = true;

        // --- 2.1.0 access policy & damage types
        public ToggleAccessPolicy toggleAccessPolicy = ToggleAccessPolicy.SELF_SERVICE;
        public int adminPermissionLevel = 2;
        public boolean enableShortCommandAliases = true;
        public Set<String> blockedDamageTypes = Collections.emptySet();

        // --- anti-cheese
        public CombatLogAction combatLogAction = CombatLogAction.FREEZE_TAG;
        public boolean freezeCooldownOffline = false;
        public boolean announceCombatLog = true;
        public double bodyHealthMultiplier = 1.0D;
        public int bodyDurationSeconds = -1;
        public boolean clearTagOnDeath = true;
        public int respawnProtectionSeconds = 10;
        public long respawnProtectionTicks = 200L;
        public boolean revertModeOnTagExpiry = false;
        public Set<String> blockedCommands = Collections.emptySet();
        public boolean taggedBlockEnderTeleport = true;
        public boolean taggedBlockPortals = true;
        public boolean taggedBlockElytra = false;
        public boolean taggedBlockRiptide = false;
        public boolean gatePotionsAndHooks = true;
        public boolean blockUnattributedExplosionsNearPeace = false;
        public boolean tagOnAttemptedHit = true;
        public boolean protectPeacePlayersPets = true;
        public boolean protectOfflineOwnersPets = true;
        public boolean suppressPetPvpTargeting = true;

        // --- zoning & arenas
        public Set<String> enabledDimensions = Collections.emptySet();
        public int spawnSafeRadius = 0;
        public long spawnSafeRadiusSq = 0L;
        public boolean arenaOnlyWorld = false;
        public boolean allowCrossBorderArenaPvp = false;
        public int arenaEntryGraceSeconds = 0;
        public long arenaEntryGraceTicks = 0L;
        public int arenaEntryGraceCooldownSeconds = 30;
        public long arenaEntryGraceCooldownTicks = 600L;
        public boolean taggedBlockArenaExit = false;

        // --- groups & friendly fire
        public boolean groupFriendlyFireEnabled = true;
        public GroupModePolicy groupModePolicy = GroupModePolicy.INDIVIDUAL_OPT_IN;
        public boolean allowGroupLeadersToggleGroupMode = false;
        public boolean enableVanillaTeamGroups = true;
        public boolean enableFtbTeamsIntegration = true;
        public List<String> groupProviderOrder = List.of("ct", "ftbteams", "vanilla");

        // --- feedback
        public boolean useActionBarTimers = true;
        public boolean useTitleOnModeChange = false;
        public boolean useBossBarTimer = false;
        public boolean notifyVictimOnBlockedPvp = false;

        // --- client-mod notice
        public ClientModNotice clientModNotice = ClientModNotice.ONCE;
        public int clientModNoticeDelayTicks = 100;
        public String clientModDownloadUrl = DEFAULT_DOWNLOAD_URL;

        // --- nameplate
        public boolean useEmojiPrefixes = true;
        public String combatEmoji = "⚔ ";
        public String peaceEmoji = "☕ ";
        public boolean useNameplateColors = true;
        public boolean useScoreboardTeams = true;
        public TeamConflictPolicy teamConflictPolicy = TeamConflictPolicy.PRESERVE_EXISTING;
        public String combatTeamName = "ct_combat";
        public String peaceTeamName = "ct_peace";
        public boolean groupTabListByMode = false;
        public boolean teamsUsable = true;

        public long tagTicksFor(boolean isAttacker) {
            return isAttacker ? tagTicksAttacker : tagTicksVictim;
        }

        public int tagSecondsFor(boolean isAttacker) {
            return isAttacker ? tagSecondsAttacker : tagSecondsVictim;
        }

        public boolean anyTaggedRestriction() {
            return taggedBlockEnderTeleport || taggedBlockPortals || taggedBlockElytra
                    || taggedBlockRiptide || taggedBlockArenaExit || !blockedCommands.isEmpty();
        }

        /** Pure policy settings snapshot consumed by {@link com.runecraft.combattoggle.policy.CombatPolicyEngine}. */
        public PolicySettings toPolicySettings() {
            return new PolicySettings(
                    cooldownSeconds,
                    combatTagSeconds,
                    requireBoth,
                    forceCombatWhileTagged,
                    allowToggleWhileTagged,
                    allowAdminBypassCooldown,
                    cooldownTriggersOnToggle,
                    cooldownTriggersOnPvp,
                    cooldownAppliesToPeaceOnly ? CooldownScope.PEACE_ONLY : CooldownScope.BOTH,
                    revertModeOnTagExpiry,
                    defaultModeCombat,
                    allowAdminBypassTag,
                    tagVictimOnlyIfInCombat,
                    cooldownAppliesToVictim,
                    tagSecondsAttacker,
                    tagSecondsVictim,
                    toggleAccessPolicy,
                    arenaOnlyWorld,
                    allowCrossBorderArenaPvp,
                    groupFriendlyFireEnabled,
                    groupModePolicy
            );
        }
    }

    private static volatile Rules current = new Rules();

    public static Rules get() {
        return current;
    }

    public static void setForTesting(Rules rules) {
        current = rules == null ? new Rules() : rules;
    }

    public static void reset() {
        current = new Rules();
    }

    /**
     * Atomically rebuilds the rules snapshot from {@link CTConfig}. If reading or validating throws,
     * the previous valid snapshot is retained unchanged (fail-safe) and {@code false} is returned.
     */
    public static boolean rebuildFromConfig() {
        try {
            Rules r = new Rules();

            r.cooldownSeconds = clamp(CTConfig.cooldownSeconds.get(), 0, 86400);
            r.cooldownTicks = (long) r.cooldownSeconds * 20L;
            r.combatTagSeconds = clamp(CTConfig.combatTagSeconds.get(), 0, 3600);

            int attacker = clamp(CTConfig.combatTagSecondsAttacker.get(), -1, 3600);
            int victim = clamp(CTConfig.combatTagSecondsVictim.get(), -1, 3600);
            r.tagSecondsAttacker = attacker < 0 ? r.combatTagSeconds : attacker;
            r.tagSecondsVictim = victim < 0 ? r.combatTagSeconds : victim;
            r.tagTicksAttacker = (long) r.tagSecondsAttacker * 20L;
            r.tagTicksVictim = (long) r.tagSecondsVictim * 20L;

            r.requireBoth = CTConfig.requireBothCombatEnabled.get();
            r.forceCombatWhileTagged = CTConfig.forceCombatWhileTagged.get();
            r.allowToggleWhileTagged = CTConfig.allowToggleWhileTagged.get();
            r.allowAdminBypassCooldown = CTConfig.allowAdminBypassCooldown.get();
            r.allowAdminBypassTag = CTConfig.allowAdminBypassTag.get();
            r.cooldownTriggersOnToggle = CTConfig.cooldownTriggersOnToggle.get();
            r.cooldownTriggersOnPvp = CTConfig.cooldownTriggersOnPvp.get();
            r.cooldownAppliesToPeaceOnly = CTConfig.cooldownAppliesToPeaceOnly.get();
            r.cooldownAppliesToVictim = CTConfig.cooldownAppliesToVictim.get();
            r.tagVictimOnlyIfInCombat = CTConfig.tagVictimOnlyIfInCombat.get();
            r.toggleRateLimitMs = clamp(CTConfig.toggleCommandRateLimitMs.get(), 0, 60000);
            r.toggleWarmupSeconds = clamp(CTConfig.toggleWarmupSeconds.get(), 0, 300);
            r.toggleWarmupTicks = (long) r.toggleWarmupSeconds * 20L;
            r.defaultModeCombat = CTConfig.defaultMode.get() == CombatMode.COMBAT;
            r.resetModeOnJoin = CTConfig.resetModeOnJoin.get();
            r.auditLog = CTConfig.auditLog.get();

            r.toggleAccessPolicy = CTConfig.toggleAccessPolicy.get();
            r.adminPermissionLevel = clamp(CTConfig.adminPermissionLevel.get(), 1, 4);
            r.enableShortCommandAliases = CTConfig.enableShortCommandAliases.get();
            r.blockedDamageTypes = lowercaseSet(CTConfig.blockedDamageTypes.get());

            r.combatLogAction = CTConfig.combatLogAction.get();
            r.freezeCooldownOffline = CTConfig.freezeCooldownOffline.get();
            r.announceCombatLog = CTConfig.announceCombatLog.get();
            r.bodyHealthMultiplier = Math.max(0.1D, Math.min(10.0D, CTConfig.combatLogBodyHealthMultiplier.get()));
            r.bodyDurationSeconds = clamp(CTConfig.combatLogBodyDurationSeconds.get(), -1, 3600);
            r.clearTagOnDeath = CTConfig.clearTagOnDeath.get();
            r.respawnProtectionSeconds = clamp(CTConfig.respawnProtectionSeconds.get(), 0, 300);
            r.respawnProtectionTicks = (long) r.respawnProtectionSeconds * 20L;
            r.revertModeOnTagExpiry = CTConfig.revertModeOnTagExpiry.get();
            r.blockedCommands = lowercaseSet(CTConfig.taggedBlockedCommands.get());
            r.taggedBlockEnderTeleport = CTConfig.taggedBlockEnderTeleport.get();
            r.taggedBlockPortals = CTConfig.taggedBlockPortals.get();
            r.taggedBlockElytra = CTConfig.taggedBlockElytra.get();
            r.taggedBlockRiptide = CTConfig.taggedBlockRiptide.get();
            r.gatePotionsAndHooks = CTConfig.gatePotionsAndHooks.get();
            r.blockUnattributedExplosionsNearPeace = CTConfig.blockUnattributedExplosionsNearPeace.get();
            r.tagOnAttemptedHit = CTConfig.tagOnAttemptedHit.get();
            r.protectPeacePlayersPets = CTConfig.protectPeacePlayersPets.get();
            r.protectOfflineOwnersPets = CTConfig.protectOfflineOwnersPets.get();
            r.suppressPetPvpTargeting = CTConfig.suppressPetPvpTargeting.get();

            r.enabledDimensions = sanitizeDimensionSet(CTConfig.enabledDimensions.get());
            r.spawnSafeRadius = clamp(CTConfig.spawnSafeRadius.get(), 0, 10000);
            r.spawnSafeRadiusSq = (long) r.spawnSafeRadius * (long) r.spawnSafeRadius;
            r.arenaOnlyWorld = CTConfig.arenaOnlyWorld.get();
            r.allowCrossBorderArenaPvp = CTConfig.allowCrossBorderArenaPvp.get();
            r.arenaEntryGraceSeconds = clamp(CTConfig.arenaEntryGraceSeconds.get(), 0, 60);
            r.arenaEntryGraceTicks = (long) r.arenaEntryGraceSeconds * 20L;
            r.arenaEntryGraceCooldownSeconds = clamp(CTConfig.arenaEntryGraceCooldownSeconds.get(), 0, 600);
            r.arenaEntryGraceCooldownTicks = (long) r.arenaEntryGraceCooldownSeconds * 20L;
            r.taggedBlockArenaExit = CTConfig.taggedBlockArenaExit.get();

            r.groupFriendlyFireEnabled = CTConfig.groupFriendlyFireEnabled.get();
            r.groupModePolicy = CTConfig.groupModePolicy.get();
            r.allowGroupLeadersToggleGroupMode = CTConfig.allowGroupLeadersToggleGroupMode.get();
            r.enableVanillaTeamGroups = CTConfig.enableVanillaTeamGroups.get();
            r.enableFtbTeamsIntegration = CTConfig.enableFtbTeamsIntegration.get();
            r.groupProviderOrder = sanitizeProviderOrder(CTConfig.groupProviderOrder.get());

            r.useActionBarTimers = CTConfig.useActionBarTimers.get();
            r.useTitleOnModeChange = CTConfig.useTitleOnModeChange.get();
            r.useBossBarTimer = CTConfig.useBossBarTimer.get();
            r.notifyVictimOnBlockedPvp = CTConfig.notifyVictimOnBlockedPvp.get();

            r.clientModNotice = CTConfig.clientModNotice.get();
            r.clientModNoticeDelayTicks = clamp(CTConfig.clientModNoticeDelayTicks.get(), 0, 12000);
            r.clientModDownloadUrl = sanitizeUrl(CTConfig.clientModDownloadUrl.get());

            r.useEmojiPrefixes = CTConfig.useEmojiPrefixes.get();
            r.combatEmoji = sanitizeEmoji(CTConfig.combatEmoji.get(), "⚔ ", "combatEmoji");
            r.peaceEmoji = sanitizeEmoji(CTConfig.peaceEmoji.get(), "☕ ", "peaceEmoji");
            r.useNameplateColors = CTConfig.useNameplateColors.get();
            r.useScoreboardTeams = CTConfig.useScoreboardTeams.get();
            r.teamConflictPolicy = CTConfig.teamConflictPolicy.get();
            r.combatTeamName = sanitizeTeamName(CTConfig.combatTeamName.get(), "ct_combat", "combatTeamName");
            r.peaceTeamName = sanitizeTeamName(CTConfig.peaceTeamName.get(), "ct_peace", "peaceTeamName");
            r.groupTabListByMode = CTConfig.groupTabListByMode.get();

            if (r.combatTeamName.equals(r.peaceTeamName)) {
                CombatToggle.LOGGER.warn(
                        "combatTeamName and peaceTeamName are identical ('{}'). Scoreboard teams disabled to avoid confusion.",
                        r.combatTeamName);
                r.teamsUsable = false;
            } else {
                r.teamsUsable = r.useScoreboardTeams;
            }

            if (r.groupTabListByMode && r.teamsUsable && r.combatTeamName.compareTo(r.peaceTeamName) > 0) {
                String prefixed = truncate("!" + r.combatTeamName, 16);
                CombatToggle.LOGGER.info(
                        "groupTabListByMode is on but '{}' sorts after '{}'; registering the Combat team as '{}' so Combat players lead the tab list.",
                        r.combatTeamName, r.peaceTeamName, prefixed);
                r.combatTeamName = prefixed;
            }

            if (r.allowToggleWhileTagged && r.forceCombatWhileTagged) {
                CombatToggle.LOGGER.warn(
                        "allowToggleWhileTagged=true and forceCombatWhileTagged=true conflict: forceCombatWhileTagged wins.");
            }
            if (!r.requireBoth && !r.tagVictimOnlyIfInCombat) {
                CombatToggle.LOGGER.warn(
                        "requireBothCombatEnabled=false with tagVictimOnlyIfInCombat=false lets a single attacker tag and flip Peace players.");
            }
            if (r.combatLogAction == CombatLogAction.NONE) {
                CombatToggle.LOGGER.warn(
                        "combatLogAction=NONE: combat tags keep expiring while offline. FREEZE_TAG is recommended.");
            }
            if (r.groupModePolicy == GroupModePolicy.GROUP_CONTROLLED) {
                CombatToggle.LOGGER.info(
                        "groupModePolicy=GROUP_CONTROLLED is active: managed group policyMode may supersede individual preferences.");
            }
            if (r.teamConflictPolicy == TeamConflictPolicy.OVERRIDE_WITH_WARNING) {
                CombatToggle.LOGGER.warn(
                        "teamConflictPolicy=OVERRIDE_WITH_WARNING: Combat Toggle may move players off foreign scoreboard teams.");
            }

            current = r;
            CombatToggle.LOGGER.debug("Server rules snapshot rebuilt (access={}, cooldown={}s, tag={}s/{}s, combatLog={})",
                    r.toggleAccessPolicy, r.cooldownSeconds, r.tagSecondsAttacker, r.tagSecondsVictim, r.combatLogAction);
            return true;
        } catch (Exception ex) {
            CombatToggle.LOGGER.error(
                    "Combat Toggle failed to rebuild server config snapshot; retaining last-known-good configuration", ex);
            return false;
        }
    }

    // ----- validation helpers

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static Set<String> lowercaseSet(List<? extends String> raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptySet();
        Set<String> out = new HashSet<>(raw.size());
        for (String s : raw) {
            if (s == null) continue;
            String t = s.trim().toLowerCase(Locale.ROOT);
            if (!t.isEmpty()) out.add(t);
        }
        return Collections.unmodifiableSet(out);
    }

    static Set<String> sanitizeDimensionSet(List<? extends String> raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptySet();
        Set<String> out = new LinkedHashSet<>(raw.size());
        for (String s : raw) {
            if (s == null) continue;
            String t = s.trim().toLowerCase(Locale.ROOT);
            if (t.isEmpty()) continue;
            int colon = t.indexOf(':');
            if (colon <= 0 || colon == t.length() - 1 || t.contains(" ")) {
                CombatToggle.LOGGER.warn("Ignoring malformed dimension ID '{}' in enabledDimensions", s);
                continue;
            }
            out.add(t);
        }
        return Collections.unmodifiableSet(out);
    }

    static List<String> sanitizeProviderOrder(List<? extends String> raw) {
        Set<String> allowed = Set.of("ct", "ftbteams", "vanilla");
        List<String> out = new ArrayList<>(3);
        if (raw != null) {
            for (String s : raw) {
                if (s == null) continue;
                String t = s.trim().toLowerCase(Locale.ROOT);
                if (allowed.contains(t) && !out.contains(t)) {
                    out.add(t);
                } else if (!t.isEmpty()) {
                    CombatToggle.LOGGER.warn("Ignoring unknown group provider '{}' in groupProviderOrder", s);
                }
            }
        }
        if (out.isEmpty()) {
            return List.of("ct", "ftbteams", "vanilla");
        }
        return Collections.unmodifiableList(out);
    }

    static String sanitizeTeamName(String raw, String fallback, String key) {
        if (raw == null || raw.isEmpty()) {
            CombatToggle.LOGGER.warn("{} is empty; falling back to '{}'.", key, fallback);
            return fallback;
        }
        if (raw.length() > 16) {
            CombatToggle.LOGGER.warn("{} '{}' exceeds the 16-character scoreboard limit; falling back to '{}'.", key, raw, fallback);
            return fallback;
        }
        for (int i = 0; i < raw.length(); i++) {
            if (Character.isWhitespace(raw.charAt(i))) {
                CombatToggle.LOGGER.warn("{} '{}' contains whitespace, which scoreboard team names cannot; falling back to '{}'.", key, raw, fallback);
                return fallback;
            }
        }
        return raw;
    }

    static String sanitizeEmoji(String raw, String fallback, String key) {
        if (raw == null) return fallback;
        if (raw.length() > 8) {
            CombatToggle.LOGGER.warn("{} is {} characters; capped at 8. Falling back to '{}'.", key, raw.length(), fallback);
            return fallback;
        }
        for (int i = 0; i < raw.length(); i++) {
            if (Character.isSurrogate(raw.charAt(i))) {
                CombatToggle.LOGGER.warn("{} '{}' contains non-BMP characters, which Minecraft's font cannot render; falling back to '{}'.", key, raw, fallback);
                return fallback;
            }
        }
        return raw;
    }

    static String sanitizeUrl(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.isEmpty()) return "";
        String lower = t.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            CombatToggle.LOGGER.warn("clientModDownloadUrl '{}' is not an http(s) URL; the notice will be sent without a link.", t);
            return "";
        }
        return t;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    @Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Sync {
        @SubscribeEvent
        public static void onLoad(ModConfigEvent.Loading event) {
            if (event.getConfig().getSpec() == CTConfig.SERVER_SPEC) {
                rebuildFromConfig();
            }
        }

        @SubscribeEvent
        public static void onReload(ModConfigEvent.Reloading event) {
            if (event.getConfig().getSpec() != CTConfig.SERVER_SPEC) return;
            boolean accepted = rebuildFromConfig();
            if (accepted) {
                ReloadHooks.fire();
            }
            MinecraftForge.EVENT_BUS.post(new CombatPolicyReloadedEvent(accepted, "CONFIG_FILE"));
        }
    }

    public static final class ReloadHooks {
        private static final List<Runnable> HOOKS = new java.util.concurrent.CopyOnWriteArrayList<>();

        private ReloadHooks() {}

        public static void register(Runnable hook) {
            HOOKS.add(hook);
        }

        public static void fire() {
            for (Runnable h : HOOKS) {
                try {
                    h.run();
                } catch (Exception e) {
                    CombatToggle.LOGGER.error("Combat Toggle config reload hook failed", e);
                }
            }
        }
    }
}
