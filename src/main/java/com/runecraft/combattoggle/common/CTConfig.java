package com.runecraft.combattoggle.common;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.CombatMode;
import com.runecraft.combattoggle.api.GroupModePolicy;
import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Server + client config split. SERVER_SPEC governs gameplay rules (cooldowns, tag, PvP enforcement,
 * anti-cheese, zoning, groups, admin permissions, scoreboard teams); CLIENT_SPEC governs the HUD.
 *
 * <p>Every 1.1.0/1.2.0/2.0.0 key name is preserved verbatim so operator config files survive the
 * 2.1.0 upgrade with zero breaking changes.
 *
 * <p>This class has no {@code net.minecraft.client.*} imports; safe to load on a dedicated server.
 */
public final class CTConfig {
    public static final ForgeConfigSpec SERVER_SPEC;
    public static final ForgeConfigSpec CLIENT_SPEC;

    // ----- Server: combat & tagging (1.1.0 keys)
    public static final ForgeConfigSpec.IntValue cooldownSeconds;
    public static final ForgeConfigSpec.IntValue combatTagSeconds;
    public static final ForgeConfigSpec.BooleanValue requireBothCombatEnabled;
    public static final ForgeConfigSpec.BooleanValue forceCombatWhileTagged;
    public static final ForgeConfigSpec.BooleanValue allowToggleWhileTagged;
    public static final ForgeConfigSpec.BooleanValue allowAdminBypassCooldown;
    public static final ForgeConfigSpec.BooleanValue cooldownTriggersOnToggle;
    public static final ForgeConfigSpec.BooleanValue cooldownTriggersOnPvp;
    public static final ForgeConfigSpec.BooleanValue cooldownAppliesToPeaceOnly;

    // ----- Server: combat & tagging (2.0.0 additions)
    public static final ForgeConfigSpec.IntValue combatTagSecondsAttacker;
    public static final ForgeConfigSpec.IntValue combatTagSecondsVictim;
    public static final ForgeConfigSpec.BooleanValue cooldownAppliesToVictim;
    public static final ForgeConfigSpec.BooleanValue tagVictimOnlyIfInCombat;
    public static final ForgeConfigSpec.BooleanValue allowAdminBypassTag;
    public static final ForgeConfigSpec.IntValue toggleCommandRateLimitMs;
    public static final ForgeConfigSpec.IntValue toggleWarmupSeconds;
    public static final ForgeConfigSpec.EnumValue<CombatMode> defaultMode;
    public static final ForgeConfigSpec.BooleanValue resetModeOnJoin;
    public static final ForgeConfigSpec.BooleanValue auditLog;

    // ----- Server: 2.1.0 access policy & damage-type denylist
    public static final ForgeConfigSpec.EnumValue<ToggleAccessPolicy> toggleAccessPolicy;
    public static final ForgeConfigSpec.IntValue adminPermissionLevel;
    public static final ForgeConfigSpec.BooleanValue enableShortCommandAliases;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> blockedDamageTypes;

    // ----- Server: anti-cheese
    public static final ForgeConfigSpec.EnumValue<CombatLogAction> combatLogAction;
    public static final ForgeConfigSpec.BooleanValue freezeCooldownOffline;
    public static final ForgeConfigSpec.BooleanValue announceCombatLog;
    public static final ForgeConfigSpec.DoubleValue combatLogBodyHealthMultiplier;
    public static final ForgeConfigSpec.IntValue combatLogBodyDurationSeconds;
    public static final ForgeConfigSpec.BooleanValue clearTagOnDeath;
    public static final ForgeConfigSpec.IntValue respawnProtectionSeconds;
    public static final ForgeConfigSpec.BooleanValue revertModeOnTagExpiry;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> taggedBlockedCommands;
    public static final ForgeConfigSpec.BooleanValue taggedBlockEnderTeleport;
    public static final ForgeConfigSpec.BooleanValue taggedBlockPortals;
    public static final ForgeConfigSpec.BooleanValue taggedBlockElytra;
    public static final ForgeConfigSpec.BooleanValue taggedBlockRiptide;
    public static final ForgeConfigSpec.BooleanValue gatePotionsAndHooks;
    public static final ForgeConfigSpec.BooleanValue blockUnattributedExplosionsNearPeace;
    public static final ForgeConfigSpec.BooleanValue tagOnAttemptedHit;
    public static final ForgeConfigSpec.BooleanValue protectPeacePlayersPets;
    public static final ForgeConfigSpec.BooleanValue protectOfflineOwnersPets;
    public static final ForgeConfigSpec.BooleanValue suppressPetPvpTargeting;

    // ----- Server: zoning & arenas
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> enabledDimensions;
    public static final ForgeConfigSpec.IntValue spawnSafeRadius;
    public static final ForgeConfigSpec.BooleanValue arenaOnlyWorld;
    public static final ForgeConfigSpec.BooleanValue allowCrossBorderArenaPvp;
    public static final ForgeConfigSpec.IntValue arenaEntryGraceSeconds;
    public static final ForgeConfigSpec.IntValue arenaEntryGraceCooldownSeconds;
    public static final ForgeConfigSpec.BooleanValue taggedBlockArenaExit;

    // ----- Server: groups & friendly fire (2.1.0)
    public static final ForgeConfigSpec.BooleanValue groupFriendlyFireEnabled;
    public static final ForgeConfigSpec.EnumValue<GroupModePolicy> groupModePolicy;
    public static final ForgeConfigSpec.BooleanValue allowGroupLeadersToggleGroupMode;
    public static final ForgeConfigSpec.BooleanValue enableVanillaTeamGroups;
    public static final ForgeConfigSpec.BooleanValue enableFtbTeamsIntegration;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> groupProviderOrder;

    // ----- Server: player feedback
    public static final ForgeConfigSpec.BooleanValue useActionBarTimers;
    public static final ForgeConfigSpec.BooleanValue useTitleOnModeChange;
    public static final ForgeConfigSpec.BooleanValue useBossBarTimer;
    public static final ForgeConfigSpec.BooleanValue notifyVictimOnBlockedPvp;

    // ----- Server: client-mod notice
    public static final ForgeConfigSpec.EnumValue<ClientModNotice> clientModNotice;
    public static final ForgeConfigSpec.IntValue clientModNoticeDelayTicks;
    public static final ForgeConfigSpec.ConfigValue<String> clientModDownloadUrl;

    // ----- Server: nameplate
    public static final ForgeConfigSpec.BooleanValue useEmojiPrefixes;
    public static final ForgeConfigSpec.ConfigValue<String> combatEmoji;
    public static final ForgeConfigSpec.ConfigValue<String> peaceEmoji;
    public static final ForgeConfigSpec.BooleanValue useNameplateColors;
    public static final ForgeConfigSpec.BooleanValue useScoreboardTeams;
    public static final ForgeConfigSpec.EnumValue<TeamConflictPolicy> teamConflictPolicy;
    public static final ForgeConfigSpec.ConfigValue<String> combatTeamName;
    public static final ForgeConfigSpec.ConfigValue<String> peaceTeamName;
    public static final ForgeConfigSpec.BooleanValue groupTabListByMode;

    // ----- Client: HUD
    public static final ForgeConfigSpec.BooleanValue hudEnabled;
    public static final ForgeConfigSpec.BooleanValue hudShowInPeaceMode;
    public static final ForgeConfigSpec.BooleanValue hudShowInCombatMode;
    public static final ForgeConfigSpec.EnumValue<HudAnchor> hudAnchor;
    public static final ForgeConfigSpec.IntValue hudOffsetX;
    public static final ForgeConfigSpec.IntValue hudOffsetY;
    public static final ForgeConfigSpec.DoubleValue hudScale;
    public static final ForgeConfigSpec.BooleanValue hudShowTimers;
    public static final ForgeConfigSpec.BooleanValue hudTextOnly;
    public static final ForgeConfigSpec.ConfigValue<String> hudTagColor;
    public static final ForgeConfigSpec.ConfigValue<String> hudCooldownColor;
    public static final ForgeConfigSpec.BooleanValue hudLowTimeFlash;
    public static final ForgeConfigSpec.BooleanValue hudSoundOnModeChange;
    public static final ForgeConfigSpec.BooleanValue hudSoundOnTagExpiry;

    public static final String DEFAULT_DOWNLOAD_URL = "https://www.curseforge.com/minecraft/mc-mods/combat-toggle";

    static final List<String> DEFAULT_BLOCKED_COMMANDS =
            Arrays.asList("home", "tp", "tpa", "tpaccept", "spawn", "warp", "rtp", "back");

    static final List<String> DEFAULT_GROUP_PROVIDER_ORDER =
            Arrays.asList("ct", "ftbteams", "vanilla");

    static {
        ForgeConfigSpec.Builder sb = new ForgeConfigSpec.Builder();
        sb.comment("Combat Toggle server configuration").push("server");

        cooldownSeconds = sb
                .comment("Cooldown duration in seconds (default 600 = 10 minutes)")
                .defineInRange("cooldownSeconds", 600, 0, 86400);
        combatTagSeconds = sb
                .comment("Combat tag duration after PvP interaction in seconds (default 30)")
                .defineInRange("combatTagSeconds", 30, 0, 3600);
        requireBothCombatEnabled = sb
                .comment("If true, PvP only works when BOTH attacker and victim are in Combat mode. If false, only attacker matters.",
                        "WARNING: with false, see tagVictimOnlyIfInCombat -- otherwise one attacker can conscript Peace players into PvP.")
                .define("requireBothCombatEnabled", true);
        forceCombatWhileTagged = sb
                .comment("If true, players are forced into Combat mode while combat-tagged (outside arena-only tags)")
                .define("forceCombatWhileTagged", true);
        allowToggleWhileTagged = sb
                .comment("If true, players can still toggle while tagged. If false, toggling to Peace is denied while tagged.",
                        "NOTE: forceCombatWhileTagged wins over this key.")
                .define("allowToggleWhileTagged", false);
        allowAdminBypassCooldown = sb
                .comment("If true, admins with combattoggle.admin.bypass can bypass cooldown via /combattoggle set ... bypass=true")
                .define("allowAdminBypassCooldown", true);
        cooldownTriggersOnToggle = sb
                .comment("If true, cooldown starts when player toggles mode")
                .define("cooldownTriggersOnToggle", false);
        cooldownTriggersOnPvp = sb
                .comment("If true, cooldown starts when player deals or receives PvP damage. Recommended: true")
                .define("cooldownTriggersOnPvp", true);
        cooldownAppliesToPeaceOnly = sb
                .comment("If true (default), an active cooldown only blocks Combat -> Peace transitions; switching INTO Combat is always allowed.")
                .define("cooldownAppliesToPeaceOnly", true);

        combatTagSecondsAttacker = sb
                .comment("Combat tag duration for the ATTACKER, in seconds. -1 inherits combatTagSeconds.")
                .defineInRange("combatTagSecondsAttacker", -1, -1, 3600);
        combatTagSecondsVictim = sb
                .comment("Combat tag duration for the VICTIM, in seconds. -1 inherits combatTagSeconds.")
                .defineInRange("combatTagSecondsVictim", -1, -1, 3600);
        cooldownAppliesToVictim = sb
                .comment("If true, being attacked also starts the victim's PvP cooldown.")
                .define("cooldownAppliesToVictim", true);
        tagVictimOnlyIfInCombat = sb
                .comment("Only meaningful when requireBothCombatEnabled=false.",
                        "If true, a Peace-mode victim of a Combat attacker is NOT tagged, NOT force-flipped, and NOT given a cooldown.")
                .define("tagVictimOnlyIfInCombat", true);
        allowAdminBypassTag = sb
                .comment("If true, admins with combattoggle.admin.bypass can bypass the combat-tag guard via /combattoggle set ... bypass=true")
                .define("allowAdminBypassTag", true);
        toggleCommandRateLimitMs = sb
                .comment("Minimum milliseconds between toggle requests across commands, keybind, and self API. 0 disables rate limiting.")
                .defineInRange("toggleCommandRateLimitMs", 500, 0, 60000);
        toggleWarmupSeconds = sb
                .comment("If > 0, a mode change takes effect this many seconds after it is requested. Damage cancels it. 0 = immediate.")
                .defineInRange("toggleWarmupSeconds", 0, 0, 300);
        defaultMode = sb
                .comment("Mode a player starts in the first time they ever join")
                .defineEnum("defaultMode", CombatMode.PEACE);
        resetModeOnJoin = sb
                .comment("If true, every login resets the player to defaultMode.")
                .define("resetModeOnJoin", false);
        auditLog = sb
                .comment("Log one INFO line per state mutation with actor, target, origin, and old -> new state.")
                .define("auditLog", true);

        toggleAccessPolicy = sb
                .comment("Who may self-toggle via /ct, /combat, /peace, /combattoggle toggle, keybind, or self API:",
                        "  SELF_SERVICE      - default; any player with combattoggle.toggle (true by default) may toggle",
                        "  PERMISSION_GATED  - requires explicit permission node (or OP fallback if no permissions mod grants it)",
                        "  ADMIN_ONLY        - self-toggling is disabled; only administrators may change player modes")
                .defineEnum("toggleAccessPolicy", ToggleAccessPolicy.SELF_SERVICE);
        adminPermissionLevel = sb
                .comment("Vanilla OP level fallback (1-4) for admin permission nodes when no permission provider overrides them.")
                .defineInRange("adminPermissionLevel", 2, 1, 4);
        enableShortCommandAliases = sb
                .comment("Register short root aliases /ct, /combat, and /peace in addition to canonical /combattoggle. Requires restart/reload of command tree.")
                .define("enableShortCommandAliases", true);
        blockedDamageTypes = sb
                .comment("Optional list of DamageSource msgId values (e.g. \"thorns\", \"indirectMagic\") that are always blocked when player-attributed PvP.")
                .defineList("blockedDamageTypes", Collections.emptyList(), o -> o instanceof String);

        sb.pop();

        sb.comment("Anti-cheese: combat logging, escape vectors, pet protection, and indirect damage paths")
                .push("cheese");

        combatLogAction = sb
                .comment("What happens when a combat-tagged player disconnects:",
                        "  NONE       - tag keeps expiring while offline",
                        "  FREEZE_TAG - freeze remaining tag duration on logout and restore on login (recommended)",
                        "  KILL       - kill the player on logout",
                        "  KEEP_BODY  - leave a lootable stand-in holding their inventory (skipped if keepInventory=true)")
                .defineEnum("combatLogAction", CombatLogAction.FREEZE_TAG);
        freezeCooldownOffline = sb
                .comment("Also freeze toggle/PvP cooldowns while offline.")
                .define("freezeCooldownOffline", false);
        announceCombatLog = sb
                .comment("Tell other currently combat-tagged players when someone combat-logs.")
                .define("announceCombatLog", true);
        combatLogBodyHealthMultiplier = sb
                .comment("KEEP_BODY only: stand-in health as a multiple of the player's health at logout.")
                .defineInRange("combatLogBodyHealthMultiplier", 1.0D, 0.1D, 10.0D);
        combatLogBodyDurationSeconds = sb
                .comment("KEEP_BODY only: how long the stand-in survives. -1 inherits the remaining combat tag.")
                .defineInRange("combatLogBodyDurationSeconds", -1, -1, 3600);
        clearTagOnDeath = sb
                .comment("Clear the combat tag when a player dies.")
                .define("clearTagOnDeath", true);
        respawnProtectionSeconds = sb
                .comment("Seconds of PvP immunity after respawning. Drops early the moment the protected player attacks anyone. 0 = off.")
                .defineInRange("respawnProtectionSeconds", 10, 0, 300);
        revertModeOnTagExpiry = sb
                .comment("When a combat tag expires, restore the mode the player was in before they were tagged.")
                .define("revertModeOnTagExpiry", false);
        taggedBlockedCommands = sb
                .comment("Root command names a combat-tagged player may not run.")
                .defineList("taggedBlockedCommands", DEFAULT_BLOCKED_COMMANDS, o -> o instanceof String);
        taggedBlockEnderTeleport = sb
                .comment("Block ender pearl and chorus fruit teleports while combat-tagged")
                .define("taggedBlockEnderTeleport", true);
        taggedBlockPortals = sb
                .comment("Block nether/end portal travel while combat-tagged")
                .define("taggedBlockPortals", true);
        taggedBlockElytra = sb
                .comment("Deny elytra flight while combat-tagged")
                .define("taggedBlockElytra", false);
        taggedBlockRiptide = sb
                .comment("Deny riptide trident use while combat-tagged (best-effort on 1.19.2).")
                .define("taggedBlockRiptide", false);
        gatePotionsAndHooks = sb
                .comment("Gate splash/lingering potions and fishing hooks through the same PvP policy as melee.")
                .define("gatePotionsAndHooks", true);
        blockUnattributedExplosionsNearPeace = sb
                .comment("Shield Peace-mode players from explosions with NO attributable player at all.")
                .define("blockUnattributedExplosionsNearPeace", false);
        tagOnAttemptedHit = sb
                .comment("Apply the combat tag when an authorized attack is attempted (after upstream claim/region cancellations), not only when damage lands.")
                .define("tagOnAttemptedHit", true);
        protectPeacePlayersPets = sb
                .comment("Run the PvP check against a pet's or mount's owner (tameables, OwnableEntity, AbstractHorse, modded summons, and ridden mounts).")
                .define("protectPeacePlayersPets", true);
        protectOfflineOwnersPets = sb
                .comment("Fail closed and protect tamed pets/mounts/summons whose owner UUID is currently offline (recommended).")
                .define("protectOfflineOwnersPets", true);
        suppressPetPvpTargeting = sb
                .comment("Suppress unauthorized PvP target acquisition and retaliation on player-owned pets/summons while leaving normal PvE unaffected.")
                .define("suppressPetPvpTargeting", true);

        sb.pop();

        sb.comment("Where the Combat Toggle system is active, and arena/region boundary rules").push("zoning");

        enabledDimensions = sb
                .comment("Dimension IDs where Combat Toggle is active, e.g. [\"minecraft:overworld\"]. Empty = active everywhere.")
                .defineList("enabledDimensions", Collections.emptyList(), o -> o instanceof String);
        spawnSafeRadius = sb
                .comment("Blocks around the overworld spawn point where everyone is treated as Peace in both directions. 0 = off.")
                .defineInRange("spawnSafeRadius", 0, 0, 10000);
        arenaOnlyWorld = sb
                .comment("Optional arena-only preset: when true, PvP is denied everywhere outside defined arenas (FORCE_COMBAT or OPTIONAL_CONSENT).")
                .define("arenaOnlyWorld", false);
        allowCrossBorderArenaPvp = sb
                .comment("If false (recommended), a FORCE_COMBAT arena only forces PvP against eligible participants inside the SAME arena.")
                .define("allowCrossBorderArenaPvp", false);
        arenaEntryGraceSeconds = sb
                .comment("Optional brief invulnerability grace (seconds) when entering a FORCE_COMBAT arena. Ends on attacking. 0 = off.")
                .defineInRange("arenaEntryGraceSeconds", 0, 0, 60);
        arenaEntryGraceCooldownSeconds = sb
                .comment("Debounce window (seconds) before arena entry grace may trigger again, preventing border-bounce invulnerability.")
                .defineInRange("arenaEntryGraceCooldownSeconds", 30, 0, 600);
        taggedBlockArenaExit = sb
                .comment("If true, combat-tagged players cannot walk out of an arena configured with exit restriction while tagged.")
                .define("taggedBlockArenaExit", false);

        sb.pop();

        sb.comment("Lightweight group, team, and friendly-fire policies (Combat Toggle visual teams are never treated as factions)").push("groups");

        groupFriendlyFireEnabled = sb
                .comment("Default friendly-fire setting for players sharing a group/team. Set false to block friendly fire among teammates.")
                .define("groupFriendlyFireEnabled", true);
        groupModePolicy = sb
                .comment("How groups affect Combat/Peace preference:",
                        "  INDIVIDUAL_OPT_IN - default; members always opt into PvP individually",
                        "  GROUP_CONTROLLED  - explicit opt-in; a managed group's policyMode overrides personal preference (disclosed to members)")
                .defineEnum("groupModePolicy", GroupModePolicy.INDIVIDUAL_OPT_IN);
        allowGroupLeadersToggleGroupMode = sb
                .comment("When groupModePolicy=GROUP_CONTROLLED, allow designated group leaders (not just admins) to change their group's mode.")
                .define("allowGroupLeadersToggleGroupMode", false);
        enableVanillaTeamGroups = sb
                .comment("Treat non-Combat-Toggle vanilla scoreboard teams as groups for friendly fire and arena admission.")
                .define("enableVanillaTeamGroups", true);
        enableFtbTeamsIntegration = sb
                .comment("Soft-integrate with FTB Teams when installed (no hard dependency).")
                .define("enableFtbTeamsIntegration", true);
        groupProviderOrder = sb
                .comment("Deterministic group provider resolution order. Supported IDs: \"ct\", \"ftbteams\", \"vanilla\".")
                .defineList("groupProviderOrder", DEFAULT_GROUP_PROVIDER_ORDER, o -> o instanceof String);

        sb.pop();

        sb.comment("Player feedback that reaches vanilla clients (no client mod required)").push("feedback");

        useActionBarTimers = sb
                .comment("Show a live combat-tag countdown on the action bar while tagged.")
                .define("useActionBarTimers", true);
        useTitleOnModeChange = sb
                .comment("Flash a COMBAT MODE / PEACE MODE title on every mode change")
                .define("useTitleOnModeChange", false);
        useBossBarTimer = sb
                .comment("Show a depleting boss bar for the combat tag duration")
                .define("useBossBarTimer", false);
        notifyVictimOnBlockedPvp = sb
                .comment("Tell the victim when someone tried to attack them and was blocked")
                .define("notifyVictimOnBlockedPvp", false);

        sb.pop();

        sb.comment("Telling players without the client mod that it exists").push("client_notice");

        clientModNotice = sb
                .comment("Notify players whose client does NOT have Combat Toggle installed: OFF, ONCE, or EVERY_JOIN.")
                .defineEnum("clientModNotice", ClientModNotice.ONCE);
        clientModNoticeDelayTicks = sb
                .comment("Ticks after joining before the notice is sent. 20 ticks = 1 second.")
                .defineInRange("clientModNoticeDelayTicks", 100, 0, 12000);
        clientModDownloadUrl = sb
                .comment("Download link offered in the notice. Blank to show the notice with no clickable link.")
                .define("clientModDownloadUrl", DEFAULT_DOWNLOAD_URL);

        sb.pop();

        sb.comment("Nameplate visual customization").push("nameplate");
        useEmojiPrefixes = sb
                .comment("If true, adds text/emoji prefixes to player nameplates")
                .define("useEmojiPrefixes", true);
        combatEmoji = sb
                .comment("Text/emoji prefix for Combat mode players (BMP Unicode only).")
                .define("combatEmoji", "⚔ ");
        peaceEmoji = sb
                .comment("Text/emoji prefix for Peace mode players (BMP Unicode only).")
                .define("peaceEmoji", "☕ ");
        useNameplateColors = sb
                .comment("If true, uses scoreboard team colors (RED for Combat, BLUE for Peace)")
                .define("useNameplateColors", true);
        useScoreboardTeams = sb
                .comment("Use scoreboard teams for nameplate colors/prefixes.")
                .define("useScoreboardTeams", true);
        teamConflictPolicy = sb
                .comment("What to do when a player is already on another mod's or vanilla /team scoreboard team:",
                        "  PRESERVE_EXISTING     - default; never evict or overwrite foreign team memberships",
                        "  OVERRIDE_WITH_WARNING - override with CT visual team and log a warning")
                .defineEnum("teamConflictPolicy", TeamConflictPolicy.PRESERVE_EXISTING);
        combatTeamName = sb
                .comment("Scoreboard team name for Combat mode players (max 16 characters, no spaces)")
                .define("combatTeamName", "ct_combat");
        peaceTeamName = sb
                .comment("Scoreboard team name for Peace mode players (max 16 characters, no spaces)")
                .define("peaceTeamName", "ct_peace");
        groupTabListByMode = sb
                .comment("Group Combat players together in the tab list.")
                .define("groupTabListByMode", false);
        sb.pop();

        SERVER_SPEC = sb.build();

        ForgeConfigSpec.Builder cb = new ForgeConfigSpec.Builder();
        cb.comment("Combat Toggle client configuration (HUD-only; gameplay rules live in the server config)").push("client");
        hudEnabled = cb
                .comment("Master switch for the HUD mode indicator")
                .define("hudEnabled", true);
        hudShowInCombatMode = cb
                .comment("Show the HUD while the player is in Combat mode")
                .define("hudShowInCombatMode", true);
        hudShowInPeaceMode = cb
                .comment("Show the HUD while the player is in Peace mode")
                .define("hudShowInPeaceMode", true);
        hudAnchor = cb
                .comment("HUD anchor on the screen (TOP_LEFT..BOTTOM_RIGHT, CUSTOM).")
                .defineEnum("hudAnchor", HudAnchor.TOP_CENTER);
        hudOffsetX = cb
                .comment("Horizontal pixel offset from the anchor (inward). Absolute screen X if hudAnchor=CUSTOM.")
                .defineInRange("hudOffsetX", 0, -8192, 8192);
        hudOffsetY = cb
                .comment("Vertical pixel offset from the anchor (inward). Absolute screen Y if hudAnchor=CUSTOM.")
                .defineInRange("hudOffsetY", 6, -8192, 8192);
        hudScale = cb
                .comment("Render scale for the HUD (clamped to [0.5, 3.0])")
                .defineInRange("hudScale", 1.0, 0.5, 3.0);
        hudShowTimers = cb
                .comment("Display the combat-tag, cooldown, warmup, and grace countdown timers below the HUD indicator")
                .define("hudShowTimers", true);
        hudTextOnly = cb
                .comment("Skip the icon and render only the mode text plus timers, for minimal HUDs")
                .define("hudTextOnly", false);
        hudTagColor = cb
                .comment("Combat-tag timer colour as RRGGBB or AARRGGBB hex. Invalid values fall back to FF5555.")
                .define("hudTagColor", "FF5555");
        hudCooldownColor = cb
                .comment("Cooldown timer colour as RRGGBB or AARRGGBB hex. Invalid values fall back to FFAA00.")
                .define("hudCooldownColor", "FFAA00");
        hudLowTimeFlash = cb
                .comment("Pulse the combat-tag readout during its last 5 seconds")
                .define("hudLowTimeFlash", true);
        hudSoundOnModeChange = cb
                .comment("Play a click when your mode changes")
                .define("hudSoundOnModeChange", false);
        hudSoundOnTagExpiry = cb
                .comment("Play a chime when your combat tag expires")
                .define("hudSoundOnTagExpiry", false);
        cb.pop();

        CLIENT_SPEC = cb.build();
    }

    public static void register(IEventBus modBus) {
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SERVER_SPEC, CombatToggle.MODID + "-server.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC, CombatToggle.MODID + "-client.toml");
        CombatToggle.LOGGER.info("Combat Toggle config registered (server + client)");
    }

    private CTConfig() {}
}
