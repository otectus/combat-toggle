package com.runecraft.combattoggle.config;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.ClientModNotice;
import com.runecraft.combattoggle.api.CombatLogAction;
import com.runecraft.combattoggle.api.CooldownScope;
import com.runecraft.combattoggle.api.GroupModePolicy;
import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import com.runecraft.combattoggle.policy.PolicySettings;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Config specs plus the validated atomic {@link ServerSettings} snapshot.
 *
 * <p>All 2.0.0 config keys remain accepted verbatim with unchanged defaults. New 2.1.0 options are
 * added cleanly under dedicated sections and default to preserving established world semantics.
 * Rebuilding parses and validates the entire candidate snapshot before publishing; on unexpected
 * failure, the last-known-good snapshot is retained.
 */
public final class CTConfig {

    public static final ForgeConfigSpec SERVER_SPEC;
    public static final ForgeConfigSpec CLIENT_SPEC;

    // ------------------------------------------------------------- server spec (2.0.0 preserved)

    public static final ForgeConfigSpec.IntValue cooldownSeconds;
    public static final ForgeConfigSpec.IntValue combatTagSeconds;
    public static final ForgeConfigSpec.IntValue combatTagSecondsAttacker;
    public static final ForgeConfigSpec.IntValue combatTagSecondsVictim;

    public static final ForgeConfigSpec.BooleanValue requireBothCombatEnabled;
    public static final ForgeConfigSpec.BooleanValue forceCombatWhileTagged;
    public static final ForgeConfigSpec.BooleanValue allowToggleWhileTagged;
    public static final ForgeConfigSpec.BooleanValue allowAdminBypassCooldown;
    public static final ForgeConfigSpec.BooleanValue allowAdminBypassTag;
    public static final ForgeConfigSpec.BooleanValue restoreModeAfterTag;
    public static final ForgeConfigSpec.BooleanValue defaultCombatMode;
    public static final ForgeConfigSpec.BooleanValue resetModeOnJoin;

    public static final ForgeConfigSpec.BooleanValue cooldownTriggersOnToggle;
    public static final ForgeConfigSpec.BooleanValue cooldownTriggersOnPvp;
    public static final ForgeConfigSpec.BooleanValue cooldownAppliesToVictim;
    public static final ForgeConfigSpec.BooleanValue tagVictimOnlyIfInCombat;
    public static final ForgeConfigSpec.EnumValue<CooldownScope> cooldownScope;

    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> blockedDamageTypes;

    // ------------------------------------------------------------- administration & access

    public static final ForgeConfigSpec.IntValue adminPermissionLevel;
    public static final ForgeConfigSpec.EnumValue<ToggleAccessPolicy> toggleAccessPolicy;
    public static final ForgeConfigSpec.BooleanValue enableShortCommandAliases;
    public static final ForgeConfigSpec.BooleanValue announceAdminActionsToTarget;
    public static final ForgeConfigSpec.BooleanValue sendWelcomeMessage;
    public static final ForgeConfigSpec.BooleanValue playToggleSounds;
    public static final ForgeConfigSpec.BooleanValue auditLog;
    public static final ForgeConfigSpec.IntValue toggleWarmupSeconds;
    public static final ForgeConfigSpec.IntValue toggleCommandRateLimitMs;

    // ------------------------------------------------------------- zoning & arenas

    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> enabledDimensions;
    public static final ForgeConfigSpec.IntValue spawnSafeRadius;
    public static final ForgeConfigSpec.BooleanValue arenaOnlyWorld;
    public static final ForgeConfigSpec.BooleanValue allowCrossBorderArenaPvp;
    public static final ForgeConfigSpec.IntValue arenaEntryGraceSeconds;
    public static final ForgeConfigSpec.IntValue arenaEntryGraceCooldownSeconds;

    // ------------------------------------------------------------- groups & teams

    public static final ForgeConfigSpec.BooleanValue groupFriendlyFireEnabled;
    public static final ForgeConfigSpec.EnumValue<GroupModePolicy> groupModePolicy;
    public static final ForgeConfigSpec.BooleanValue allowGroupLeadersToggleGroupMode;
    public static final ForgeConfigSpec.BooleanValue enableVanillaTeamGroups;
    public static final ForgeConfigSpec.BooleanValue enableFtbTeamsIntegration;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> groupProviderOrder;

    // ------------------------------------------------------------- pets, indirect & anti-cheese

    public static final ForgeConfigSpec.BooleanValue protectPeacePlayersPets;
    public static final ForgeConfigSpec.BooleanValue protectOfflineOwnersPets;
    public static final ForgeConfigSpec.BooleanValue suppressPetPvpTargeting;
    public static final ForgeConfigSpec.BooleanValue gatePotionsAndHooks;
    public static final ForgeConfigSpec.BooleanValue blockUnattributedExplosionsNearPeace;
    public static final ForgeConfigSpec.BooleanValue tagOnAttemptedHit;

    // ------------------------------------------------------------- combat logging & escape

    public static final ForgeConfigSpec.EnumValue<CombatLogAction> combatLogAction;
    public static final ForgeConfigSpec.BooleanValue freezeCooldownOffline;
    public static final ForgeConfigSpec.BooleanValue announceCombatLog;
    public static final ForgeConfigSpec.DoubleValue combatLogBodyHealthMultiplier;
    public static final ForgeConfigSpec.IntValue combatLogBodyDurationSeconds;
    public static final ForgeConfigSpec.BooleanValue clearTagOnDeath;
    public static final ForgeConfigSpec.IntValue respawnProtectionSeconds;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> taggedBlockedCommands;
    public static final ForgeConfigSpec.BooleanValue taggedBlockEnderTeleport;
    public static final ForgeConfigSpec.BooleanValue taggedBlockPortals;
    public static final ForgeConfigSpec.BooleanValue taggedBlockElytra;
    public static final ForgeConfigSpec.BooleanValue taggedBlockRiptide;

    // ------------------------------------------------------------- vanilla feedback & notice

    public static final ForgeConfigSpec.BooleanValue useActionBarTimers;
    public static final ForgeConfigSpec.BooleanValue useTitleOnModeChange;
    public static final ForgeConfigSpec.BooleanValue useBossBarTimer;
    public static final ForgeConfigSpec.BooleanValue notifyVictimOnBlockedPvp;
    public static final ForgeConfigSpec.EnumValue<ClientModNotice> clientModNotice;
    public static final ForgeConfigSpec.IntValue clientModNoticeDelayTicks;
    public static final ForgeConfigSpec.ConfigValue<String> clientModDownloadUrl;

    // ------------------------------------------------------------- nameplate

    public static final ForgeConfigSpec.BooleanValue useEmojiPrefixes;
    public static final ForgeConfigSpec.ConfigValue<String> combatEmoji;
    public static final ForgeConfigSpec.ConfigValue<String> peaceEmoji;
    public static final ForgeConfigSpec.BooleanValue useNameplateColors;
    public static final ForgeConfigSpec.BooleanValue useScoreboardTeams;
    public static final ForgeConfigSpec.EnumValue<TeamConflictPolicy> teamConflictPolicy;
    public static final ForgeConfigSpec.ConfigValue<String> combatTeamName;
    public static final ForgeConfigSpec.ConfigValue<String> peaceTeamName;

    // ------------------------------------------------------------- client spec

    public static final ForgeConfigSpec.BooleanValue showHud;
    public static final ForgeConfigSpec.BooleanValue showHudTimers;
    public static final ForgeConfigSpec.BooleanValue showInformationalCooldown;
    public static final ForgeConfigSpec.BooleanValue compactHud;
    public static final ForgeConfigSpec.EnumValue<HudAnchor> hudAnchor;
    public static final ForgeConfigSpec.IntValue hudXOffset;
    public static final ForgeConfigSpec.IntValue hudYOffset;
    public static final ForgeConfigSpec.IntValue hudOpacityPercent;
    public static final ForgeConfigSpec.BooleanValue showRegionAndPolicyStatus;

    /** Horizontal HUD alignment. */
    public enum HudAnchor { LEFT, CENTER, RIGHT }

    private static final int MAX_TEAM_NAME_LENGTH = 16;
    private static final Set<String> VALID_GROUP_PROVIDERS = Set.of("ct", "ftbteams", "vanilla");

    private static volatile ServerSettings serverSettings = ServerSettings.defaults();

    private CTConfig() {}

    /** The current validated server-config snapshot. Never null; defaults before first load. */
    public static ServerSettings server() {
        return serverSettings;
    }

    /** Test seam for pure/GameTest verification. */
    public static void setServerSettingsForTesting(ServerSettings settings) {
        serverSettings = settings == null ? ServerSettings.defaults() : settings;
    }

    static {
        ForgeConfigSpec.Builder sb = new ForgeConfigSpec.Builder();

        sb.comment("Combat Toggle server configuration").push("server");

        cooldownSeconds = sb
                .comment("Cooldown duration in seconds. 0 disables cooldowns entirely. (default 600 = 10 minutes)")
                .defineInRange("cooldownSeconds", 600, 0, 86400);

        combatTagSeconds = sb
                .comment("Combat tag duration after a PvP interaction, in seconds. 0 disables tagging entirely. (default 30)")
                .defineInRange("combatTagSeconds", 30, 0, 3600);

        combatTagSecondsAttacker = sb
                .comment("Optional separate combat tag duration for the attacker, in seconds. -1 inherits combatTagSeconds.")
                .defineInRange("combatTagSecondsAttacker", -1, -1, 3600);

        combatTagSecondsVictim = sb
                .comment("Optional separate combat tag duration for the victim, in seconds. -1 inherits combatTagSeconds.")
                .defineInRange("combatTagSecondsVictim", -1, -1, 3600);

        requireBothCombatEnabled = sb
                .comment("If true, PvP only works when BOTH attacker and victim are in Combat mode. If false, only the attacker's mode matters.")
                .define("requireBothCombatEnabled", true);

        forceCombatWhileTagged = sb
                .comment(
                        "If true, a player who becomes combat-tagged is switched to Combat mode and held there for the tag's duration.",
                        "Note: forced arena engagements never overwrite a Peace player's saved preference.",
                        "Takes precedence over allowToggleWhileTagged."
                )
                .define("forceCombatWhileTagged", true);

        allowToggleWhileTagged = sb
                .comment(
                        "If true, a tagged player may still toggle to Peace. If false, toggling to Peace is denied while tagged.",
                        "Has no effect while forceCombatWhileTagged is true -- force mode wins."
                )
                .define("allowToggleWhileTagged", false);

        restoreModeAfterTag = sb
                .comment(
                        "If true, a player who was forced into Combat by forceCombatWhileTagged returns to their previous mode when the tag expires.",
                        "Skipped if the player or an admin deliberately chose a mode while tagged."
                )
                .define("restoreModeAfterTag", true);

        defaultCombatMode = sb
                .comment("Mode assigned to a player the first time they join. false = Peace (default), true = Combat.")
                .define("defaultCombatMode", false);

        resetModeOnJoin = sb
                .comment("If true, every login resets the player's saved preference to defaultCombatMode. Off by default.")
                .define("resetModeOnJoin", false);

        allowAdminBypassCooldown = sb
                .comment("If true, 'bypass=true' on /combattoggle set (with combattoggle.admin.bypass permission) may skip the cooldown gate.")
                .define("allowAdminBypassCooldown", true);

        allowAdminBypassTag = sb
                .comment("If true, 'bypass=true' on /combattoggle set (with combattoggle.admin.bypass permission) may skip the tag guard and clear the tag.")
                .define("allowAdminBypassTag", true);

        cooldownTriggersOnToggle = sb
                .comment("If true, a cooldown starts when a player toggles mode.")
                .define("cooldownTriggersOnToggle", false);

        cooldownTriggersOnPvp = sb
                .comment("If true, a cooldown starts when a player deals or receives PvP damage. Recommended: true")
                .define("cooldownTriggersOnPvp", true);

        cooldownAppliesToVictim = sb
                .comment("If true, receiving PvP damage also starts the victim's PvP cooldown.")
                .define("cooldownAppliesToVictim", true);

        tagVictimOnlyIfInCombat = sb
                .comment("Only meaningful when requireBothCombatEnabled=false. If true, a Peace-mode victim is not tagged, flipped, or given a cooldown.")
                .define("tagVictimOnlyIfInCombat", true);

        cooldownScope = sb
                .comment(
                        "Which mode-transition directions an active cooldown blocks.",
                        "  PEACE_ONLY (default): blocks Combat->Peace; Peace->Combat is always allowed.",
                        "  COMBAT_ONLY:          blocks Peace->Combat; Combat->Peace is always allowed.",
                        "  BOTH:                 blocks both directions.",
                        "  NONE:                 the cooldown is computed but never blocks a transition."
                )
                .defineEnum("cooldownScope", CooldownScope.PEACE_ONLY);

        blockedDamageTypes = sb
                .comment(
                        "Damage-type resource locations always blocked between players, regardless of mode.",
                        "Example: [\"minecraft:magic\", \"minecraft:indirect_magic\", \"minecraft:trident\"]."
                )
                .defineList("blockedDamageTypes", List.of(), e -> e instanceof String);

        sb.pop();

        // ------------------------------------------------------------- admin
        sb.comment("Administration and toggle access control").push("admin");

        adminPermissionLevel = sb
                .comment("Vanilla OP fallback level required for admin subcommands when no permissions mod overrides the node. Default 2.")
                .defineInRange("adminPermissionLevel", 2, 0, 4);

        toggleAccessPolicy = sb
                .comment(
                        "Controls who may toggle their own PvP mode across /ct, /combat, /peace, keybind, and non-admin API:",
                        "  SELF_SERVICE (default): players may toggle unless explicitly denied via combattoggle.toggle.",
                        "  PERMISSION_GATED:       requires explicit combattoggle.toggle permission (OP fallback when no permissions mod).",
                        "  ADMIN_ONLY:             disables self-service toggling server-wide; only admins using /combattoggle set may change modes."
                )
                .defineEnum("toggleAccessPolicy", ToggleAccessPolicy.SELF_SERVICE);

        enableShortCommandAliases = sb
                .comment("Register short root aliases /ct, /combat, and /peace. Disable if they collide with another mod; /combattoggle remains canonical.")
                .define("enableShortCommandAliases", true);

        announceAdminActionsToTarget = sb
                .comment("If true, a player is told in chat when an admin changes their mode, tag, or cooldown.")
                .define("announceAdminActionsToTarget", true);

        sendWelcomeMessage = sb
                .comment("If true, a player joining for the first time gets a one-off explanation of their mode and commands.")
                .define("sendWelcomeMessage", true);

        playToggleSounds = sb
                .comment("If true, accepted and denied toggles play a short confirmation sound to the player.")
                .define("playToggleSounds", true);

        auditLog = sb
                .comment("Log one structured INFO audit line per mode, tag, region, group, and offline mutation.")
                .define("auditLog", true);

        toggleWarmupSeconds = sb
                .comment("Optional delay (seconds) before a self-toggle takes effect; taking or dealing damage cancels it. 0 = off (default).")
                .defineInRange("toggleWarmupSeconds", 0, 0, 300);

        toggleCommandRateLimitMs = sb
                .comment("Minimum milliseconds between self-toggle requests across commands, keybind, and API. 0 disables.")
                .defineInRange("toggleCommandRateLimitMs", 500, 0, 60000);

        sb.pop();

        // ------------------------------------------------------------- zoning
        sb.comment("PvP regions, arenas, spawn protection, and dimension rules").push("zoning");

        enabledDimensions = sb
                .comment("Dimension IDs where Combat Toggle is active (e.g. [\"minecraft:overworld\"]). Empty list = active everywhere.")
                .defineList("enabledDimensions", List.of(), e -> e instanceof String);

        spawnSafeRadius = sb
                .comment("Horizontal radius in blocks around Overworld spawn acting as a priority-0 safe zone. 0 = off.")
                .defineInRange("spawnSafeRadius", 0, 0, 10000);

        arenaOnlyWorld = sb
                .comment("Optional preset: when true, normal open-world PvP is denied everywhere except inside defined FORCE_COMBAT or OPTIONAL_CONSENT arenas. Default false.")
                .define("arenaOnlyWorld", false);

        allowCrossBorderArenaPvp = sb
                .comment(
                        "If false (default, recommended), a FORCE_COMBAT arena only enables forced PvP between eligible participants inside the SAME arena.",
                        "Setting true allows forced arena status to affect cross-border fights (less safe at borders)."
                )
                .define("allowCrossBorderArenaPvp", false);

        arenaEntryGraceSeconds = sb
                .comment("Optional brief PvP immunity (seconds) upon entering a FORCE_COMBAT arena. Ends early on attack. 0 = off.")
                .defineInRange("arenaEntryGraceSeconds", 0, 0, 60);

        arenaEntryGraceCooldownSeconds = sb
                .comment("Debounce window (seconds) before a player can earn arena entry grace again, preventing border-bounce invulnerability.")
                .defineInRange("arenaEntryGraceCooldownSeconds", 30, 0, 600);

        sb.pop();

        // ------------------------------------------------------------- groups
        sb.comment("Lightweight group, team, and friendly-fire policies").push("groups");

        groupFriendlyFireEnabled = sb
                .comment("Default friendly-fire rule between players sharing a non-Combat-Toggle group/team. Default true (set false to block friendly fire).")
                .define("groupFriendlyFireEnabled", true);

        groupModePolicy = sb
                .comment(
                        "Whether group policies can supersede individual PvP mode:",
                        "  INDIVIDUAL_OPT_IN (default): members opt into PvP individually; leaders cannot turn Peace members into Combat.",
                        "  GROUP_CONTROLLED:            admin-managed group policy (PEACE/COMBAT) overlays members' effective mode without erasing saved preference."
                )
                .defineEnum("groupModePolicy", GroupModePolicy.INDIVIDUAL_OPT_IN);

        allowGroupLeadersToggleGroupMode = sb
                .comment("Only effective when groupModePolicy=GROUP_CONTROLLED. Allows designated group leaders to run /combattoggle group mode.")
                .define("allowGroupLeadersToggleGroupMode", false);

        enableVanillaTeamGroups = sb
                .comment("Treat non-Combat-Toggle vanilla scoreboard teams as groups for friendly fire and arena admission.")
                .define("enableVanillaTeamGroups", true);

        enableFtbTeamsIntegration = sb
                .comment("Automatically read FTB Teams party/server memberships when FTB Teams is installed (no hard dependency).")
                .define("enableFtbTeamsIntegration", true);

        groupProviderOrder = sb
                .comment("Deterministic group provider resolution priority. Valid values: ct, ftbteams, vanilla.")
                .defineList("groupProviderOrder", List.of("ct", "ftbteams", "vanilla"), e -> e instanceof String);

        sb.pop();

        // ------------------------------------------------------------- pets & indirect
        sb.comment("Pet/mount protection, pet aggression suppression, and indirect damage vectors").push("enforcement");

        protectPeacePlayersPets = sb
                .comment("Protect owned pets, tamed mounts, modded summons, and ridden mounts under their owner's PvP rules.")
                .define("protectPeacePlayersPets", true);

        protectOfflineOwnersPets = sb
                .comment("Fail-closed protection for owned pets/mounts whose owner is currently offline.")
                .define("protectOfflineOwnersPets", true);

        suppressPetPvpTargeting = sb
                .comment("Prevent player-owned mobs/pets from acquiring or retaining hostile AI targets against protected players or their pets, without affecting PvE.")
                .define("suppressPetPvpTargeting", true);

        gatePotionsAndHooks = sb
                .comment("Gate harmful splash/lingering potions, area-effect clouds, and fishing-rod hooks through the authoritative PvP policy.")
                .define("gatePotionsAndHooks", true);

        blockUnattributedExplosionsNearPeace = sb
                .comment("Also shield Peace players from completely unattributed explosions (creepers, mining). Off by default.")
                .define("blockUnattributedExplosionsNearPeace", false);

        tagOnAttemptedHit = sb
                .comment(
                        "If true, apply combat tags on authorized LivingAttackEvent attempts (even if fully blocked by a shield).",
                        "Default false on Forge 1.20.1 to preserve 2.0.0 successful-damage semantics."
                )
                .define("tagOnAttemptedHit", false);

        sb.pop();

        // ------------------------------------------------------------- combat logging & escape
        sb.comment("Combat logging, respawn protection, and tagged escape restrictions").push("lifecycle");

        combatLogAction = sb
                .comment(
                        "What happens when a combat-tagged player disconnects:",
                        "  NONE (1.20.1 default) - tag keeps elapsing against game time while offline.",
                        "  FREEZE_TAG            - freeze remaining tag duration on logout and restore exactly on login.",
                        "  KILL                  - kill player on logout (respects keepInventory).",
                        "  KEEP_BODY             - spawn a persistent lootable stand-in (falls back to FREEZE_TAG if keepInventory is true)."
                )
                .defineEnum("combatLogAction", CombatLogAction.NONE);

        freezeCooldownOffline = sb
                .comment("Also freeze toggle/PvP cooldown remainders while offline. Off by default.")
                .define("freezeCooldownOffline", false);

        announceCombatLog = sb
                .comment("Notify other currently tagged players when someone logs out while combat-tagged.")
                .define("announceCombatLog", true);

        combatLogBodyHealthMultiplier = sb
                .comment("KEEP_BODY only: stand-in health multiplier relative to player health at logout.")
                .defineInRange("combatLogBodyHealthMultiplier", 1.0D, 0.1D, 10.0D);

        combatLogBodyDurationSeconds = sb
                .comment("KEEP_BODY only: stand-in lifetime in seconds. -1 inherits remaining combat tag.")
                .defineInRange("combatLogBodyDurationSeconds", -1, -1, 3600);

        clearTagOnDeath = sb
                .comment("Clear combat tag on death to prevent spawn-point tag loops. Default false on 1.20.1 to preserve 2.0.0 carry-over.")
                .define("clearTagOnDeath", false);

        respawnProtectionSeconds = sb
                .comment("Post-respawn PvP immunity window in seconds (forfeited immediately if the player attacks). 0 = off (default on 1.20.1).")
                .defineInRange("respawnProtectionSeconds", 0, 0, 300);

        taggedBlockedCommands = sb
                .comment("Root command names blocked while combat-tagged (e.g. [\"home\", \"tp\", \"spawn\"]). Empty = none blocked.")
                .defineList("taggedBlockedCommands", List.of(), e -> e instanceof String);

        taggedBlockEnderTeleport = sb
                .comment("Block ender pearl and chorus fruit teleports while combat-tagged. Default false on 1.20.1.")
                .define("taggedBlockEnderTeleport", false);

        taggedBlockPortals = sb
                .comment("Block dimension/portal travel while combat-tagged. Default false on 1.20.1.")
                .define("taggedBlockPortals", false);

        taggedBlockElytra = sb
                .comment("Stop elytra flight while combat-tagged. Default false.")
                .define("taggedBlockElytra", false);

        taggedBlockRiptide = sb
                .comment("Block riptide trident activation while combat-tagged (best-effort). Default false.")
                .define("taggedBlockRiptide", false);

        sb.pop();

        // ------------------------------------------------------------- feedback & notice
        sb.comment("Vanilla-client feedback and optional client-mod notice").push("feedback");

        useActionBarTimers = sb
                .comment("Show live combat-tag and warm-up countdowns on the vanilla action bar.")
                .define("useActionBarTimers", true);

        useTitleOnModeChange = sb
                .comment("Flash a brief COMBAT / PEACE title on mode change.")
                .define("useTitleOnModeChange", false);

        useBossBarTimer = sb
                .comment("Show a depleting boss bar while combat-tagged.")
                .define("useBossBarTimer", false);

        notifyVictimOnBlockedPvp = sb
                .comment("Tell the victim when someone's attack against them was blocked.")
                .define("notifyVictimOnBlockedPvp", false);

        clientModNotice = sb
                .comment("Tell vanilla/unmodded clients that the optional Combat Toggle client mod is available: OFF, ONCE (default), or EVERY_JOIN.")
                .defineEnum("clientModNotice", ClientModNotice.ONCE);

        clientModNoticeDelayTicks = sb
                .comment("Ticks after login before sending the optional client-mod notice.")
                .defineInRange("clientModNoticeDelayTicks", 100, 0, 12000);

        clientModDownloadUrl = sb
                .comment("HTTP(S) download URL included in the optional client-mod notice. Blank omits the link.")
                .define("clientModDownloadUrl", ServerSettings.DEFAULT_DOWNLOAD_URL);

        sb.pop();

        // ------------------------------------------------------------- nameplate
        sb.comment("Nameplate visual customization").push("nameplate");

        useScoreboardTeams = sb
                .comment("Use vanilla scoreboard teams to show each player's mode on their nameplate.")
                .define("useScoreboardTeams", true);

        teamConflictPolicy = sb
                .comment(
                        "What to do when a player is already on a scoreboard team this mod does not own:",
                        "  PRESERVE_EXISTING (default): leave the foreign team untouched; never evict players from factions/minigame teams.",
                        "  OVERRIDE:                    move the player onto the Combat Toggle team, evicting them from the foreign team."
                )
                .defineEnum("teamConflictPolicy", TeamConflictPolicy.PRESERVE_EXISTING);

        useEmojiPrefixes = sb
                .comment("If true, adds text/emoji prefixes to player nameplates")
                .define("useEmojiPrefixes", true);

        combatEmoji = sb
                .comment("Text/emoji prefix for Combat mode players. BMP Unicode only (max 8 chars).")
                .define("combatEmoji", "⚔ ");

        peaceEmoji = sb
                .comment("Text/emoji prefix for Peace mode players. BMP Unicode only (max 8 chars).")
                .define("peaceEmoji", "☕ ");

        useNameplateColors = sb
                .comment("If true, uses scoreboard team colors (RED for Combat, BLUE for Peace)")
                .define("useNameplateColors", true);

        combatTeamName = sb
                .comment("Scoreboard team name for Combat mode players. Max " + MAX_TEAM_NAME_LENGTH + " chars, [A-Za-z0-9_.-] only.")
                .define("combatTeamName", "ct_combat");

        peaceTeamName = sb
                .comment("Scoreboard team name for Peace mode players. Max " + MAX_TEAM_NAME_LENGTH + " chars, [A-Za-z0-9_.-] only.")
                .define("peaceTeamName", "ct_peace");

        sb.pop();

        SERVER_SPEC = sb.build();

        // ------------------------------------------------------------- client
        ForgeConfigSpec.Builder cb = new ForgeConfigSpec.Builder();
        cb.comment("Combat Toggle client configuration").push("client");

        showHud = cb
                .comment("Display the HUD mode indicator")
                .define("showHud", true);

        compactHud = cb
                .comment("Use the small icon-only badge instead of the wide labelled one.")
                .define("compactHud", false);

        showHudTimers = cb
                .comment("Display the combat-tag, cooldown, warm-up, and protection countdowns beneath the HUD indicator")
                .define("showHudTimers", true);

        showInformationalCooldown = cb
                .comment("If true, show the cooldown countdown even when it does not block your next toggle.")
                .define("showInformationalCooldown", false);

        showRegionAndPolicyStatus = cb
                .comment("Display active region/arena, group policy, and admin-managed lock cues beneath the HUD badge.")
                .define("showRegionAndPolicyStatus", true);

        hudAnchor = cb
                .comment("Horizontal alignment of the HUD indicator: LEFT, CENTER, or RIGHT.")
                .defineEnum("hudAnchor", HudAnchor.CENTER);

        hudXOffset = cb
                .comment("Additional horizontal offset from the anchor, in pixels. Positive moves right.")
                .defineInRange("hudXOffset", 0, -1024, 1024);

        hudYOffset = cb
                .comment("Vertical offset of the HUD indicator from the top of the screen, in pixels.")
                .defineInRange("hudYOffset", 6, -1024, 1024);

        hudOpacityPercent = cb
                .comment("Opacity of the HUD indicator, in percent.")
                .defineInRange("hudOpacityPercent", 100, 10, 100);

        cb.pop();

        CLIENT_SPEC = cb.build();
    }

    public static void register() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SERVER_SPEC, CombatToggle.MODID + "-server.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC, CombatToggle.MODID + "-client.toml");
        CombatToggle.LOGGER.info("Combat Toggle config registered (server + client)");
    }

    /**
     * Atomically parses and validates a fresh {@link ServerSettings} snapshot before publishing.
     * On unexpected failure, retains the previous known-good snapshot and logs the error.
     */
    public static ServerSettings rebuildServerSnapshot() {
        try {
            ServerSettings candidate = buildValidatedSnapshot();
            warnAboutContradictions(candidate);
            serverSettings = candidate;
            return candidate;
        } catch (Exception e) {
            CombatToggle.LOGGER.error(
                    "Failed to validate Combat Toggle server config; retaining previous known-good settings.", e);
            return serverSettings;
        }
    }

    private static ServerSettings buildValidatedSnapshot() {
        String combatTeam = combatTeamName.get() == null ? "" : combatTeamName.get().trim();
        String peaceTeam = peaceTeamName.get() == null ? "" : peaceTeamName.get().trim();
        boolean namesUsable = validateTeamNames(combatTeam, peaceTeam);

        String safeCombatEmoji = sanitizeEmoji(combatEmoji.get(), "⚔ ", "combatEmoji");
        String safePeaceEmoji = sanitizeEmoji(peaceEmoji.get(), "☕ ", "peaceEmoji");

        PolicySettings policy = new PolicySettings(
                cooldownSeconds.get(),
                combatTagSeconds.get(),
                requireBothCombatEnabled.get(),
                forceCombatWhileTagged.get(),
                allowToggleWhileTagged.get(),
                allowAdminBypassCooldown.get(),
                cooldownTriggersOnToggle.get(),
                cooldownTriggersOnPvp.get(),
                cooldownScope.get(),
                restoreModeAfterTag.get(),
                defaultCombatMode.get(),
                allowAdminBypassTag.get(),
                tagVictimOnlyIfInCombat.get(),
                cooldownAppliesToVictim.get(),
                combatTagSecondsAttacker.get(),
                combatTagSecondsVictim.get(),
                toggleAccessPolicy.get(),
                arenaOnlyWorld.get(),
                allowCrossBorderArenaPvp.get(),
                groupFriendlyFireEnabled.get(),
                groupModePolicy.get());

        return new ServerSettings(
                policy,
                parseDamageTypes(blockedDamageTypes.get()),
                useScoreboardTeams.get(),
                teamConflictPolicy.get(),
                combatTeam,
                peaceTeam,
                useNameplateColors.get(),
                useEmojiPrefixes.get(),
                safeCombatEmoji,
                safePeaceEmoji,
                namesUsable,
                adminPermissionLevel.get(),
                announceAdminActionsToTarget.get(),
                sendWelcomeMessage.get(),
                playToggleSounds.get(),
                enableShortCommandAliases.get(),
                resetModeOnJoin.get(),
                auditLog.get(),
                toggleWarmupSeconds.get(),
                toggleCommandRateLimitMs.get(),
                parseDimensions(enabledDimensions.get()),
                spawnSafeRadius.get(),
                arenaEntryGraceSeconds.get(),
                arenaEntryGraceCooldownSeconds.get(),
                enableVanillaTeamGroups.get(),
                enableFtbTeamsIntegration.get(),
                allowGroupLeadersToggleGroupMode.get(),
                parseProviderOrder(groupProviderOrder.get()),
                protectPeacePlayersPets.get(),
                protectOfflineOwnersPets.get(),
                suppressPetPvpTargeting.get(),
                gatePotionsAndHooks.get(),
                blockUnattributedExplosionsNearPeace.get(),
                tagOnAttemptedHit.get(),
                combatLogAction.get(),
                freezeCooldownOffline.get(),
                announceCombatLog.get(),
                combatLogBodyHealthMultiplier.get(),
                combatLogBodyDurationSeconds.get(),
                clearTagOnDeath.get(),
                respawnProtectionSeconds.get(),
                parseLowercaseWords(taggedBlockedCommands.get()),
                taggedBlockEnderTeleport.get(),
                taggedBlockPortals.get(),
                taggedBlockElytra.get(),
                taggedBlockRiptide.get(),
                useActionBarTimers.get(),
                useTitleOnModeChange.get(),
                useBossBarTimer.get(),
                notifyVictimOnBlockedPvp.get(),
                clientModNotice.get(),
                clientModNoticeDelayTicks.get(),
                sanitizeUrl(clientModDownloadUrl.get()));
    }

    static Set<ResourceKey<DamageType>> parseDamageTypes(List<? extends String> raw) {
        if (raw == null || raw.isEmpty()) return Set.of();
        Set<ResourceKey<DamageType>> parsed = new LinkedHashSet<>();
        for (String entry : raw) {
            if (entry == null || entry.isBlank()) {
                CombatToggle.LOGGER.warn("blockedDamageTypes contains a blank entry; ignoring it.");
                continue;
            }
            ResourceLocation location = ResourceLocation.tryParse(entry.trim());
            if (location == null) {
                CombatToggle.LOGGER.warn("blockedDamageTypes entry '{}' is not a valid resource location; ignoring.", entry);
                continue;
            }
            if (!parsed.add(ResourceKey.create(Registries.DAMAGE_TYPE, location))) {
                CombatToggle.LOGGER.warn("blockedDamageTypes lists '{}' more than once; duplicate ignored.", location);
            }
        }
        return parsed;
    }

    static Set<String> parseDimensions(List<? extends String> raw) {
        if (raw == null || raw.isEmpty()) return Set.of();
        Set<String> out = new LinkedHashSet<>();
        for (String entry : raw) {
            if (entry == null || entry.isBlank()) continue;
            ResourceLocation rl = ResourceLocation.tryParse(entry.trim().toLowerCase(Locale.ROOT));
            if (rl == null) {
                CombatToggle.LOGGER.warn("enabledDimensions entry '{}' is not a valid dimension ID; ignoring.", entry);
                continue;
            }
            out.add(rl.toString());
        }
        return out;
    }

    static List<String> parseProviderOrder(List<? extends String> raw) {
        List<String> out = new ArrayList<>();
        if (raw != null) {
            for (String s : raw) {
                if (s == null || s.isBlank()) continue;
                String norm = s.trim().toLowerCase(Locale.ROOT);
                if (!VALID_GROUP_PROVIDERS.contains(norm)) {
                    CombatToggle.LOGGER.warn("Unknown groupProviderOrder entry '{}'; expected one of {}.", norm, VALID_GROUP_PROVIDERS);
                    continue;
                }
                if (!out.contains(norm)) out.add(norm);
            }
        }
        if (out.isEmpty()) {
            return List.of("ct", "ftbteams", "vanilla");
        }
        return out;
    }

    static Set<String> parseLowercaseWords(List<? extends String> raw) {
        if (raw == null || raw.isEmpty()) return Set.of();
        Set<String> out = new LinkedHashSet<>();
        for (String entry : raw) {
            if (entry == null) continue;
            String clean = entry.trim().toLowerCase(Locale.ROOT);
            if (clean.startsWith("/")) clean = clean.substring(1);
            if (!clean.isEmpty()) out.add(clean);
        }
        return out;
    }

    static String sanitizeEmoji(String raw, String fallback, String key) {
        if (raw == null) return fallback;
        if (raw.length() > 8) {
            CombatToggle.LOGGER.warn("{} is {} characters; capped at 8. Falling back to '{}'.", key, raw.length(), fallback);
            return fallback;
        }
        for (int i = 0; i < raw.length(); i++) {
            if (Character.isSurrogate(raw.charAt(i))) {
                CombatToggle.LOGGER.warn("{} '{}' contains non-BMP characters Minecraft's font cannot render; falling back to '{}'.",
                        key, raw, fallback);
                return fallback;
            }
        }
        return raw;
    }

    static String sanitizeUrl(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String t = raw.trim();
        String lower = t.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            CombatToggle.LOGGER.warn("clientModDownloadUrl '{}' is not an http(s) URL; link omitted.", t);
            return "";
        }
        return t;
    }

    private static boolean validateTeamNames(String combat, String peace) {
        boolean ok = true;
        if (!isValidTeamName(combat)) {
            CombatToggle.LOGGER.error(
                    "combatTeamName '{}' is not a usable scoreboard team name (non-blank, max {} chars, [A-Za-z0-9_.-]).",
                    combat, MAX_TEAM_NAME_LENGTH);
            ok = false;
        }
        if (!isValidTeamName(peace)) {
            CombatToggle.LOGGER.error(
                    "peaceTeamName '{}' is not a usable scoreboard team name (non-blank, max {} chars, [A-Za-z0-9_.-]).",
                    peace, MAX_TEAM_NAME_LENGTH);
            ok = false;
        }
        if (ok && combat.equals(peace)) {
            CombatToggle.LOGGER.error(
                    "combatTeamName and peaceTeamName are both '{}'. Nameplate teams disabled until they differ.", combat);
            ok = false;
        }
        return ok;
    }

    private static boolean isValidTeamName(String name) {
        if (name == null || name.isBlank() || name.length() > MAX_TEAM_NAME_LENGTH) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '.' || c == '-';
            if (!allowed) return false;
        }
        return true;
    }

    private static void warnAboutContradictions(ServerSettings s) {
        PolicySettings p = s.policy();

        if (p.forceCombatWhileTagged() && p.allowToggleWhileTagged()) {
            CombatToggle.LOGGER.warn(
                    "forceCombatWhileTagged and allowToggleWhileTagged are both true. Effective policy: force wins.");
        }
        if (p.forceCombatWhileTagged() && !p.taggingEnabled()) {
            CombatToggle.LOGGER.warn(
                    "forceCombatWhileTagged is true but combat tagging is disabled (0s). Effective policy: no player is forced.");
        }
        if (p.cooldownSeconds() > 0 && !p.cooldownTriggersOnToggle() && !p.cooldownTriggersOnPvp()) {
            CombatToggle.LOGGER.warn(
                    "cooldownSeconds is {} but neither cooldownTriggersOnToggle nor cooldownTriggersOnPvp is enabled.",
                    p.cooldownSeconds());
        }
        if (p.cooldownSeconds() <= 0 && (p.cooldownTriggersOnToggle() || p.cooldownTriggersOnPvp())) {
            CombatToggle.LOGGER.warn(
                    "cooldownTriggers* are enabled but cooldownSeconds is 0; cooldowns expire immediately.");
        }
        if (p.cooldownScope() == CooldownScope.NONE && p.cooldownEnabled()) {
            CombatToggle.LOGGER.warn(
                    "cooldownScope is NONE while cooldown triggers are enabled; cooldowns are tracked but never block.");
        }
        if (s.useScoreboardTeams() && !s.useNameplateColors() && !s.useEmojiPrefixes()) {
            CombatToggle.LOGGER.warn(
                    "useScoreboardTeams is true but both useNameplateColors and useEmojiPrefixes are false.");
        }
        if (s.useScoreboardTeams() && s.teamConflictPolicy() == TeamConflictPolicy.OVERRIDE) {
            CombatToggle.LOGGER.warn(
                    "teamConflictPolicy=OVERRIDE will evict players from foreign scoreboard teams (factions/minigames). "
                            + "Use PRESERVE_EXISTING if you use scoreboard-based team groups.");
        }
        if (!p.requireBothCombatEnabled() && !p.tagVictimOnlyIfInCombat()) {
            CombatToggle.LOGGER.warn(
                    "requireBothCombatEnabled=false with tagVictimOnlyIfInCombat=false allows an attacker to tag and force-flip Peace victims.");
        }
        if (p.allowCrossBorderArenaPvp()) {
            CombatToggle.LOGGER.warn(
                    "allowCrossBorderArenaPvp=true permits forced arena status to affect cross-border attacks. Keep false unless deliberate.");
        }
        if (p.groupModePolicy() == GroupModePolicy.GROUP_CONTROLLED) {
            CombatToggle.LOGGER.info(
                    "groupModePolicy=GROUP_CONTROLLED is active: group policy overlays can override members' effective mode (personal preference stays saved).");
        }
        if (s.allowGroupLeadersToggleGroupMode() && p.groupModePolicy() != GroupModePolicy.GROUP_CONTROLLED) {
            CombatToggle.LOGGER.warn(
                    "allowGroupLeadersToggleGroupMode=true has no effect while groupModePolicy=INDIVIDUAL_OPT_IN.");
        }
    }
}
