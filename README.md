# Combat Toggle

A lightweight, server-first Minecraft mod that gives players **mutual-consent PvP** (**Peace** vs.
**Combat** mode) alongside **PvP regions and arenas**, **admin-only and permission-gated toggle
controls**, **group/team friendly-fire policies**, **pet/mount and indirect-damage protection**,
and **combat-logging safeguards**.

## Supported Platforms (v2.1.0)

| Platform | Minecraft | Loader | Java | Output JAR |
|---|---|---|---|---|
| **Forge 1.19.2** | `1.19.2` | Forge `43.0.0+` (built on `43.3.0`) | 17 | `combattoggle-forge-1.19.2-2.1.0.jar` |
| **Forge 1.20.1** | `1.20.1` | Forge `47.3.0 – 47.x` | 17+ | `combattoggle-forge-1.20.1-2.1.0.jar` |
| **NeoForge 1.21.1** | `1.21.1` | NeoForge `21.1.248 – 21.1.x` | 21+ | `combattoggle-neoforge-1.21.1-2.1.0.jar` |

**Server-installable — optional client mod on all three platforms.** Vanilla clients and modded
clients without Combat Toggle can join freely, use `/ct`, `/combat`, `/peace`, `/combattoggle status`,
and see live action-bar countdowns. Installing the mod client-side adds a truthful effective-mode
HUD, region/group/lock/timer cues, and a rebindable toggle key (<kbd>V</kbd>).

## Installation

1. Drop the matching `2.1.0` JAR for your loader and Minecraft version into your server's `mods/` folder.
2. *(Optional)* Install the same JAR on clients for the HUD and keybind.
3. Launch. Server configuration generates at `<world>/serverconfig/combattoggle-server.toml`
   (and client HUD configuration at `config/combattoggle-client.toml`).

> **Upgrading from 2.0.0?** All 2.0.0 config keys, platform defaults, regions, and saved player
> modes carry forward automatically (schema `v2 → v3`). See
> [`docs/ARENAS_AND_ADMIN_GUIDE.md`](docs/ARENAS_AND_ADMIN_GUIDE.md) for upgrade notes, 5-minute
> arena setup, and six ready-to-use server recipes.

## Documentation

Full guides for players, server operators, and pack authors live in [`docs/`](docs/README.md):

- **[Arenas, Groups, Permissions & Recipes (2.1.0)](docs/ARENAS_AND_ADMIN_GUIDE.md)** — 5-minute arena setup, 6 sample configs, authoritative precedence table, combat-logging invariants, and platform parity matrix
- [Documentation Hub](docs/README.md) — index of all player and server/pack-maker guides
- [Getting Started](docs/GETTING_STARTED.md) — requirements across all three platforms, optional client setup, controls, and first 10 minutes walkthrough
- [PvP, Tags & Cooldowns](docs/PVP_AND_TAGGING.md) — authoritative precedence, arenas, groups & friendly fire, pet/indirect gates, combat logging, tagging, and cooldowns
- [HUD & Nameplates](docs/HUD_AND_NAMEPLATES.md) — truthful effective-mode badges, timers, anchors, scoreboard team preservation, and vanilla feedback
- [Commands](docs/COMMANDS.md) · [Configuration](docs/CONFIGURATION.md) · [Compatibility & Ports](docs/COMPATIBILITY.md) · [Pack Authors & API](docs/PACK_AUTHORS.md) · [FAQ](docs/FAQ.md)

## Key Features

- **Single authoritative PvP policy engine (`CombatPolicyEngine`)** — melee, projectiles, potions,
  lingering clouds, fishing hooks, explosions, pet AI targeting, API queries, `/status`, `/debug`,
  and HUD all consult one side-effect-free precedence chain.
- **Named PvP regions & arenas** — `FORCE_PEACE`, `FORCE_COMBAT` (same-arena boundary enforcement
  preserving personal Peace preference), `OPTIONAL_CONSENT`, `NORMAL`, and optional `arenaOnlyWorld`
  preset, spatially indexed (`RegionSpatialIndex`) for O(1) lookups with vanilla-client
  `pos1`/`pos2`/`create` commands.
- **Admin-only mode & granular permissions** — `SELF_SERVICE`, `PERMISSION_GATED`, and `ADMIN_ONLY`
  enforced identically across commands, keybinds, and player API; 18 Forge/NeoForge `PermissionAPI`
  nodes separating `combattoggle.admin.bypass` from `combattoggle.admin.set`.
- **Groups, teams & friendly fire** — admin-managed groups (`/combattoggle group`), vanilla
  scoreboard teams, and optional soft FTB Teams integration; Combat Toggle's own visual nameplate
  teams are strictly excluded from group identity and foreign teams are preserved by default.
- **Pet/mount & anti-exploit hardening** — protects tamed pets, horses/mounts, offline owners'
  pets, and supported modded summons (Ars Nouveau, Iron's Spells 'n Spellbooks, Villager Recruits),
  suppressing unauthorized pet PvP targeting (`LivingChangeTargetEvent`) while leaving normal PvE
  unaffected.
- **Combat logging & escape guards** — `NONE`, `FREEZE_TAG`, `KILL`, and hardened `KEEP_BODY`
  (respecting `keepInventory`, preventing inventory dupes/loss), plus optional warm-up, respawn
  protection, and tagged escape restrictions.
- **Public integration API & 6 locales** — `CombatToggleAPI`, cancellable & informational events,
  and verified `en_us`, `de_de`, `fr_fr`, `pt_br`, `ru_ru`, `zh_cn` localizations.

## Player commands

All work identically from vanilla and modded clients (governed by `toggleAccessPolicy` and
`PermissionAPI`).

| Command | Description |
|---|---|
| `/ct` or `/combattoggle toggle` | Toggle between Peace and Combat mode |
| `/combat` or `/combattoggle combat` | Set your saved preference to Combat mode |
| `/peace` or `/combattoggle peace` | Set your saved preference to Peace mode |
| `/combattoggle status` | Effective & saved mode, active override, groups, tag, blocking cooldown, warm-up, and protection timers |
| `/combattoggle group status` | List your active groups, friendly fire, and policy mode *(1.20.1 & 1.21.1; shown in `/status` on 1.19.2)* |
| `/combattoggle client` | Installed client-mod version or optional download notice |
| `/combattoggle` / `/combattoggle help` | Clickable, permission-filtered command list |

## Admin commands

Each subcommand checks its own `combattoggle.admin.*` `PermissionAPI` node (with configurable
`adminPermissionLevel` OP fallback, default `2`). See [`docs/COMMANDS.md`](docs/COMMANDS.md) for the
complete reference and 1.19.2 CLI differences.

| Command | Description |
|---|---|
| `/combattoggle get <player>` | Full state: saved & effective mode, tag, cooldown, force-combat status, client mod, and groups |
| `/combattoggle set <players> <combat\|peace> [bypass]` | Bulk-set modes (supports selectors). `bypass=true` requires separate `combattoggle.admin.bypass` permission |
| `/combattoggle resetcooldown <players>` | Clear toggle and PvP cooldowns (and frozen remainders) |
| `/combattoggle tag <players> [seconds]` | Apply combat tag (`1`–`3600`s; extend-only on 1.20.1/1.21.1, set-exact on 1.19.2) |
| `/combattoggle untag <players>` | Clear combat tags without firing expiry notifications |
| `/combattoggle list [combat\|peace\|tagged] [page]` | Paginated online overview showing effective mode, tag, cooldown, and client mod |
| `/combattoggle region pos1\|pos2\|create\|add\|edit\|rename\|group\|remove\|list\|info\|here` | Manage spatially indexed per-dimension PvP regions and arenas |
| `/combattoggle group create\|delete\|add\|remove\|leader\|friendlyfire\|policy\|mode\|setmode\|list\|info` | Manage lightweight PvP groups, friendly fire, and optional group-controlled overlays |
| `/combattoggle offline <name> get\|combat\|peace\|resetcooldown\|untag` | Safely edit offline playerdata (backed up to `.dat_ct_bak`, atomic write) |
| `/combattoggle resync` | Reconcile scoreboard teams and resync HUD state for everyone online |
| `/combattoggle reload` | Atomically validate & reload config (retains last-known-good on error), reconcile teams/regions, and resync |
| `/combattoggle debug <player>` | Dump raw state, effective policy, groups, teams, and metrics *(on 1.19.2: `debug` and `debug <attacker> <victim>`)* |

### What `bypass=true` does

Requires `combattoggle.admin.bypass` separately from `combattoggle.admin.set`:
1. Skips the cooldown gate — only if `allowAdminBypassCooldown` is `true`.
2. Skips the tagged-player gate — only if `allowAdminBypassTag` is `true` (and when moving a tagged
   player to Peace under `forceCombatWhileTagged`, atomically clears their tag so the next hit,
   respawn, or login cannot revert it).

It never overrides another mod cancelling `CombatToggleStateChangeEvent`.

## Configuration Overview (Forge 1.20.1 & NeoForge 1.21.1)

Server settings: `<world>/serverconfig/combattoggle-server.toml` (per world; ship pack defaults in
`defaultconfigs/`). Client settings: `config/combattoggle-client.toml`.

Contradictory or ineffective combinations are detected at load and logged with their *effective*
behaviour. For the complete key-by-key reference across **Forge 1.20.1**, **NeoForge 1.21.1**, and
**Forge 1.19.2**, see [`docs/CONFIGURATION.md`](docs/CONFIGURATION.md).

| Section | Key highlights & defaults (Forge 1.20.1 & NeoForge 1.21.1) |
|---|---|
| `[server]` | `cooldownSeconds = 600`, `combatTagSeconds = 30`, `requireBothCombatEnabled = true`, `forceCombatWhileTagged = true`, `allowToggleWhileTagged = false`, `restoreModeAfterTag = true`, `defaultCombatMode = false`, `resetModeOnJoin = false`, `cooldownScope = "PEACE_ONLY"`, `blockedDamageTypes = []` |
| `[admin]` | `adminPermissionLevel = 2`, `toggleAccessPolicy = "SELF_SERVICE"`, `enableShortCommandAliases = true`, `announceAdminActionsToTarget = true`, `sendWelcomeMessage = true`, `playToggleSounds = true`, `auditLog = true`, `toggleWarmupSeconds = 0`, `toggleCommandRateLimitMs = 500` |
| `[zoning]` | `enabledDimensions = []`, `spawnSafeRadius = 0`, `arenaOnlyWorld = false`, `allowCrossBorderArenaPvp = false`, `arenaEntryGraceSeconds = 0`, `arenaEntryGraceCooldownSeconds = 30` |
| `[groups]` | `groupFriendlyFireEnabled = true`, `groupModePolicy = "INDIVIDUAL_OPT_IN"`, `allowGroupLeadersToggleGroupMode = false`, `enableVanillaTeamGroups = true`, `enableFtbTeamsIntegration = true`, `groupProviderOrder = ["ct", "ftbteams", "vanilla"]` |
| `[enforcement]` | `protectPeacePlayersPets = true`, `protectOfflineOwnersPets = true`, `suppressPetPvpTargeting = true`, `gatePotionsAndHooks = true`, `blockUnattributedExplosionsNearPeace = false`, `tagOnAttemptedHit = false` |
| `[lifecycle]` | `combatLogAction = "NONE"`, `freezeCooldownOffline = false`, `announceCombatLog = true`, `clearTagOnDeath = false`, `respawnProtectionSeconds = 0`, `taggedBlockedCommands = []`, `taggedBlockEnderTeleport = false`, `taggedBlockPortals = false`, `taggedBlockElytra = false`, `taggedBlockRiptide = false` |
| `[feedback]` | `useActionBarTimers = true`, `useTitleOnModeChange = false`, `useBossBarTimer = false`, `notifyVictimOnBlockedPvp = false`, `clientModNotice = "ONCE"`, `clientModNoticeDelayTicks = 100` |
| `[nameplate]` | `useScoreboardTeams = true`, `teamConflictPolicy = "PRESERVE_EXISTING"`, `useEmojiPrefixes = true`, `combatEmoji = "⚔ "`, `peaceEmoji = "☕ "`, `useNameplateColors = true`, `combatTeamName = "ct_combat"`, `peaceTeamName = "ct_peace"` |
| `[client]` | `showHud = true`, `compactHud = false`, `showHudTimers = true`, `showInformationalCooldown = false`, `showRegionAndPolicyStatus = true`, `hudAnchor = "CENTER"`, `hudXOffset = 0`, `hudYOffset = 6`, `hudOpacityPercent = 100` |

## Behavioural contract

[`docs/SEMANTICS.md`](docs/SEMANTICS.md) states the exact rules: full precedence order, attacker
attribution snapshots, tag/force precedence, cooldown scopes, admin bypass, event cancellation, and
lifecycle behaviour across death, logout, and restart.

## Mod integration

`com.runecraft.combattoggle.api` and `...api.events` (`...api.event` on 1.19.2) are the stable
public contract. All API calls must execute on the server thread. All `2.0.0` API signatures remain
binary- and source-compatible in `2.1.0`.

```java
import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.CombatToggleAPI;
import com.runecraft.combattoggle.api.ModeChangeResult;
import com.runecraft.combattoggle.api.RegionInfo;

boolean savedCombat = CombatToggleAPI.isInCombatMode(player);
boolean effCombat   = CombatToggleAPI.isEffectivelyInCombat(player);
CombatDecision dec  = CombatToggleAPI.evaluatePvp(attacker, victim, damageSource);
CombatDecision hit  = CombatToggleAPI.evaluateDamage(serverLevel, victimEntity, damageSource);

boolean canToggle   = CombatToggleAPI.canSelfToggle(player);
ModeChangeResult r  = CombatToggleAPI.requestPlayerToggle(player);
List<RegionInfo> rs = CombatToggleAPI.listRegions(serverLevel);
```

### Public events (Forge 1.20.1 & NeoForge 1.21.1)

| Event | Cancelable | Fires |
|---|---|---|
| `CombatToggleStateChangeEvent` | **Yes** | Before every real mode change (`oldCombatState`, `newCombatState`, `Reason`) |
| `CombatTagAppliedEvent` | No | When a combat-tag deadline advances (`APPLIED` / `EXTENDED`) |
| `CombatTagExpiredEvent` | No | Once when a tag elapses (`isDeferred()` for offline expiry catch-up on login) |
| `CombatLoggedOutEvent` | No | On disconnect before combat-log actions (`isCombatLog()`) |
| `PvpBlockedEvent` | No | Whenever Combat Toggle denies a PvP interaction (`CombatDecision`, `DenialReason`) |
| `CombatRegionChangedEvent` | No | When a player moves between PvP regions |
| `CombatGroupPolicyChangedEvent` | No | When a managed group is created, updated, changed membership, or deleted |
| `CombatPolicyReloadedEvent` | No | When server policy config reloads |

See [`docs/PACK_AUTHORS.md`](docs/PACK_AUTHORS.md) for the complete API & Forge 1.19.2 event table.

## Building

```bash
git clone https://github.com/otectus/combat-toggle.git
cd combat-toggle

# Forge 1.20.1 (JDK 17) -> build/libs/combattoggle-forge-1.20.1-2.1.0.jar
./gradlew build

# Forge 1.19.2 (JDK 17) -> forge-1.19.2/build/libs/combattoggle-forge-1.19.2-2.1.0.jar
(cd forge-1.19.2 && ./gradlew build)

# NeoForge 1.21.1 (JDK 21) -> neoforge-1.21.1/build/libs/combattoggle-neoforge-1.21.1-2.1.0.jar
(cd neoforge-1.21.1 && ./gradlew build)
```

No system Gradle needed — committed wrappers are included in every variant directory, and clean
builds produce byte-identical JARs. See [`docs/BUILDING.md`](docs/BUILDING.md) and
[`CONTRIBUTING.md`](CONTRIBUTING.md).

## Upgrading

- **2.0.0 → 2.1.0 (Forge 1.20.1 & Forge 1.19.2):** All existing config keys, platform defaults,
  regions, and player modes carry forward automatically (`schema v2 → v3`). Network protocol bumped
  `4 → 5` on 1.20.1 (now **optional** for vanilla clients) and `2 → 3` on 1.19.2; `2.0.0` modded
  clients must update to `2.1.0`.
- **Forge 1.20.1 → NeoForge 1.21.1:** Back up your world before upgrading Minecraft versions;
  NeoForge stores player data in `neoforge:attachments/combattoggle:combat_toggle_data` (with a
  legacy `ForgeCaps` read fallback in `/combattoggle offline`).
- **1.x → 2.x:** Legacy schema-v1 timestamps (`0` → explicit sentinel) and pre-1.2.0 persistent
  data migrate automatically on login.

## Known limitations

- **One nameplate, one team.** Vanilla scoreboard membership is exclusive; default
  `teamConflictPolicy = PRESERVE_EXISTING` leaves foreign teams untouched instead of evicting players.
- **Out-of-scope environmental griefing & custom health mutations.** Terrain traps (lava, fire,
  cactus, dripstone, anvils), vanilla `SnowGolem` snowballs (no owner UUID), and third-party mods
  calling `setHealth()` while bypassing loader damage events cannot be intercepted universally;
  pair with a land-claims mod for terrain protection.
- **Region shapes are cuboids only.** Complex shapes can veto or extend rules through the public API.
- **Timers pause while the server is stopped.** Overworld game ticks do not advance offline.
- **`/combattoggle debug` output is unlocalised** on 1.20.1/1.21.1 so bug reports use stable field names.

## Reporting problems

Include `/combattoggle debug <player>` (or `/combattoggle debug` on 1.19.2), your
`combattoggle-server.toml`, and server logs when opening an issue at
[github.com/otectus/combat-toggle/issues](https://github.com/otectus/combat-toggle/issues). See
[`SECURITY.md`](SECURITY.md) for security-sensitive reports.

## License

[GPL-3.0](LICENSE)

## Credits

Developed by Runecraft.
