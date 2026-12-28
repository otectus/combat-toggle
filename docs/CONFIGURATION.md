# Configuration

Combat Toggle splits configuration into a **per-world server config** (gameplay rules, arenas,
groups, permissions, combat logging, feedback, nameplates) and a **per-client config** (HUD
display only).

![Centered emerald PEACE pill rendered cleanly on the HUD above the crosshairs and hotbar](/screenshots/docs/combat-toggle/peace-mode-hud-pill.webp "Server rules live in <world>/serverconfig/combattoggle-server.toml while HUD placement lives in config/combattoggle-client.toml.")

| File | Location | Applies to | Reload behaviour |
|---|---|---|---|
| **Server config** | `<world>/serverconfig/combattoggle-server.toml` | All gameplay, zone, group, permission, lifecycle, feedback & nameplate rules | Loader auto-reloads on disk change and `/combattoggle reload` forces an atomic snapshot rebuild (retaining last-known-good settings on error), team reconciliation, region re-evaluation, and client resync on the server thread. |
| **Client config** | `config/combattoggle-client.toml` | HUD visibility, layout, timers, and local UI cues | Updates immediately on save (or via **Mods → Combat Toggle → Config** on Forge 1.19.2). |

> [!TIP]
> **Modpack / multi-world defaults:** Place a pre-configured `combattoggle-server.toml` inside
> `<instance>/defaultconfigs/`. Both Forge and NeoForge copy `defaultconfigs/` files into
> `<world>/serverconfig/` automatically whenever a new world generates.

---

## Forge 1.20.1 & NeoForge 1.21.1 configuration

Forge 1.20.1 and NeoForge 1.21.1 share the **exact same** server and client config sections, key
names, ranges, and defaults.

### Server config (`combattoggle-server.toml`) — 1.20.1 & 1.21.1

#### `[server]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `cooldownSeconds` | `600` | Integer (`0`–`86400`) | Cooldown duration in seconds (`0` disables cooldowns). |
| `combatTagSeconds` | `30` | Integer (`0`–`3600`) | Base combat-tag duration in seconds (`0` disables tagging). |
| `combatTagSecondsAttacker` | `-1` | Integer (`-1`–`3600`) | Optional attacker tag duration (`-1` inherits `combatTagSeconds`). |
| `combatTagSecondsVictim` | `-1` | Integer (`-1`–`3600`) | Optional victim tag duration (`-1` inherits `combatTagSeconds`). |
| `requireBothCombatEnabled` | `true` | Boolean | `true`: mutual opt-in (both must be in Combat). `false`: attacker-only (Peace is **not** protective). |
| `forceCombatWhileTagged` | `true` | Boolean | Forces tagged players into Combat (outside arena-only tags). Wins over `allowToggleWhileTagged`. |
| `allowToggleWhileTagged` | `false` | Boolean | Permits tagged players to toggle to Peace. Ignored while `forceCombatWhileTagged = true`. |
| `restoreModeAfterTag` | `true` | Boolean | Returns a force-flipped player to their previous mode on natural tag expiry unless they/an admin chose a mode while tagged. |
| `defaultCombatMode` | `false` | Boolean | Starting saved mode on first join (`false` = Peace, `true` = Combat). |
| `resetModeOnJoin` | `false` | Boolean | If `true`, every login resets saved preference to `defaultCombatMode`. |
| `allowAdminBypassCooldown` | `true` | Boolean | Allows `bypass=true` (with `combattoggle.admin.bypass`) to skip cooldowns. |
| `allowAdminBypassTag` | `true` | Boolean | Allows `bypass=true` (with `combattoggle.admin.bypass`) to skip the tag guard and clear the tag. |
| `cooldownTriggersOnToggle` | `false` | Boolean | Starts a cooldown when a player switches mode. |
| `cooldownTriggersOnPvp` | `true` | Boolean | Starts a cooldown on PvP damage. |
| `cooldownAppliesToVictim` | `true` | Boolean | Whether receiving PvP damage also starts the victim's PvP cooldown. |
| `tagVictimOnlyIfInCombat` | `true` | Boolean | When `requireBothCombatEnabled = false`, avoids tagging/forcing/cooling down Peace victims. |
| `cooldownScope` | `PEACE_ONLY` | Enum: `PEACE_ONLY`, `COMBAT_ONLY`, `BOTH`, `NONE` | Transition directions blocked by an active cooldown. |
| `blockedDamageTypes` | `[]` | List of strings | Data-driven `DamageType` IDs always blocked in PvP (e.g. `["minecraft:magic", "minecraft:trident"]`). |

#### `[admin]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `adminPermissionLevel` | `2` | Integer (`0`–`4`) | Vanilla OP fallback level for admin permission nodes when no permissions mod overrides them. |
| `toggleAccessPolicy` | `SELF_SERVICE` | Enum: `SELF_SERVICE`, `PERMISSION_GATED`, `ADMIN_ONLY` | Who may toggle their own mode across `/ct`, `/combat`, `/peace`, keybind, and player API. |
| `enableShortCommandAliases` | `true` | Boolean | Registers root aliases `/ct`, `/combat`, `/peace` alongside `/combattoggle`. |
| `announceAdminActionsToTarget` | `true` | Boolean | Notifies targets in chat when an admin changes their mode, tag, or cooldown. |
| `sendWelcomeMessage` | `true` | Boolean | One-off onboarding message on a player's first join. |
| `playToggleSounds` | `true` | Boolean | Plays confirmation sounds on accepted/refused toggles. |
| `auditLog` | `true` | Boolean | Logs one structured `[audit]` INFO line per mode, tag, region, group, and offline mutation. |
| `toggleWarmupSeconds` | `0` | Integer (`0`–`300`) | Optional delay before a self-toggle takes effect; damage cancels it (`0` = instant). |
| `toggleCommandRateLimitMs` | `500` | Integer (`0`–`60000`) | Minimum milliseconds between self-toggle requests (`0` disables). |

#### `[zoning]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `enabledDimensions` | `[]` | List of strings | Dimension IDs where Combat Toggle is active (empty = everywhere). |
| `spawnSafeRadius` | `0` | Integer (`0`–`10000`) | Horizontal radius around Overworld spawn acting as a priority-0 safe zone (`0` = off). |
| `arenaOnlyWorld` | `false` | Boolean | When `true`, denies open-world PvP everywhere outside defined `FORCE_COMBAT` or `OPTIONAL_CONSENT` arenas. |
| `allowCrossBorderArenaPvp` | `false` | Boolean | `false` (recommended): `FORCE_COMBAT` arenas only force PvP between eligible participants inside the **same** arena. |
| `arenaEntryGraceSeconds` | `0` | Integer (`0`–`60`) | Optional brief PvP immunity upon entering a `FORCE_COMBAT` arena; ends on attacking (`0` = off). |
| `arenaEntryGraceCooldownSeconds` | `30` | Integer (`0`–`600`) | Debounce window preventing border-bounce invulnerability. |

#### `[groups]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `groupFriendlyFireEnabled` | `true` | Boolean | Default friendly-fire rule between players sharing a non-Combat-Toggle group/team (`false` blocks friendly fire). |
| `groupModePolicy` | `INDIVIDUAL_OPT_IN` | Enum: `INDIVIDUAL_OPT_IN`, `GROUP_CONTROLLED` | `GROUP_CONTROLLED` lets a managed group's `policyMode` overlay members' effective mode without erasing saved preferences. |
| `allowGroupLeadersToggleGroupMode` | `false` | Boolean | Lets designated group leaders run `/combattoggle group mode` when `groupModePolicy = GROUP_CONTROLLED`. |
| `enableVanillaTeamGroups` | `true` | Boolean | Treats non-Combat-Toggle vanilla scoreboard teams as groups. |
| `enableFtbTeamsIntegration` | `true` | Boolean | Soft-reads FTB Teams party and server teams when installed (no hard dependency). |
| `groupProviderOrder` | `["ct", "ftbteams", "vanilla"]` | List of strings | Deterministic group provider priority order (`ct`, `ftbteams`, `vanilla`). |

#### `[enforcement]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `protectPeacePlayersPets` | `true` | Boolean | Protects owned pets, tamed mounts, modded summons, and ridden mounts under their owner's PvP rules. |
| `protectOfflineOwnersPets` | `true` | Boolean | Fail-closed protection for owned pets/mounts whose owner is offline. |
| `suppressPetPvpTargeting` | `true` | Boolean | Prevents player-owned pets/summons from acquiring or retaining hostile targets against protected players/pets. |
| `gatePotionsAndHooks` | `true` | Boolean | Gates harmful splash/lingering potions, area-effect clouds, and fishing-rod hooks. |
| `blockUnattributedExplosionsNearPeace` | `false` | Boolean | Shields Peace players from completely unattributed explosions (creepers, mining). |
| `tagOnAttemptedHit` | `false` | Boolean | If `true`, tags on authorized attack attempts even when fully shield-blocked (default `false` preserves 2.0.0 behaviour). |

#### `[lifecycle]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `combatLogAction` | `NONE` | Enum: `NONE`, `FREEZE_TAG`, `KILL`, `KEEP_BODY` | Policy when a combat-tagged player disconnects (default `NONE` preserves 2.0.0 behaviour; `KEEP_BODY` freezes tag and skips spawning a body if `keepInventory = true`). |
| `freezeCooldownOffline` | `false` | Boolean | Also pauses toggle/PvP cooldowns while offline. |
| `announceCombatLog` | `true` | Boolean | Notifies other currently tagged players when someone combat-logs. |
| `combatLogBodyHealthMultiplier` | `1.0` | Double (`0.1`–`10.0`) | `KEEP_BODY` stand-in health multiplier relative to player health at logout. |
| `combatLogBodyDurationSeconds` | `-1` | Integer (`-1`–`3600`) | `KEEP_BODY` stand-in lifetime in seconds (`-1` inherits remaining tag). |
| `clearTagOnDeath` | `false` | Boolean | Clears combat tags on death (default `false` preserves 2.0.0 carry-over). |
| `respawnProtectionSeconds` | `0` | Integer (`0`–`300`) | Post-respawn PvP immunity window (`0` = off; ends early on attack). |
| `taggedBlockedCommands` | `[]` | List of strings | Root commands blocked while combat-tagged (e.g. `["home", "tp", "spawn"]`). |
| `taggedBlockEnderTeleport` | `false` | Boolean | Blocks Ender Pearl and Chorus Fruit teleports while tagged. |
| `taggedBlockPortals` | `false` | Boolean | Blocks portal dimension travel while tagged. |
| `taggedBlockElytra` | `false` | Boolean | Stops Elytra flight while tagged. |
| `taggedBlockRiptide` | `false` | Boolean | Blocks Riptide trident activation while tagged (best-effort). |

#### `[feedback]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `useActionBarTimers` | `true` | Boolean | Live combat-tag and warm-up countdowns on the vanilla action bar. |
| `useTitleOnModeChange` | `false` | Boolean | Brief `COMBAT` / `PEACE` title flash on mode change. |
| `useBossBarTimer` | `false` | Boolean | Red depleting boss bar while combat-tagged. |
| `notifyVictimOnBlockedPvp` | `false` | Boolean | Sends a throttled chat notice to the victim when a blocked attack targets them. |
| `clientModNotice` | `ONCE` | Enum: `OFF`, `ONCE`, `EVERY_JOIN` | Notifies vanilla/unmodded clients privately about the optional client mod. |
| `clientModNoticeDelayTicks` | `100` | Integer (`0`–`12000`) | Delay in ticks (`20` ticks = 1s) after login before sending the notice. |
| `clientModDownloadUrl` | `"https://www.curseforge.com/minecraft/mc-mods/combat-toggle"` | String | Clickable `http(s)` download link included in the notice (blank omits link). |

#### `[nameplate]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `useScoreboardTeams` | `true` | Boolean | Enables vanilla scoreboard team indicators for nameplates. |
| `teamConflictPolicy` | `PRESERVE_EXISTING` | Enum: `PRESERVE_EXISTING`, `OVERRIDE` | `PRESERVE_EXISTING` leaves foreign scoreboard teams untouched; `OVERRIDE` moves players onto Combat Toggle's team. |
| `useEmojiPrefixes` | `true` | Boolean | Adds prefix text before player names via scoreboard teams. |
| `combatEmoji` | `"⚔ "` | String | Combat prefix (BMP Unicode only, max `8` chars). |
| `peaceEmoji` | `"☕ "` | String | Peace prefix (BMP Unicode only, max `8` chars). |
| `useNameplateColors` | `true` | Boolean | Colours Combat red and Peace blue. |
| `combatTeamName` | `"ct_combat"` | String | Combat scoreboard team name (`1`–`16` chars, `[A-Za-z0-9_.-]`, must differ from `peaceTeamName`). |
| `peaceTeamName` | `"ct_peace"` | String | Peace scoreboard team name (`1`–`16` chars, `[A-Za-z0-9_.-]`, must differ from `combatTeamName`). |

### Client config (`combattoggle-client.toml`) — 1.20.1 & 1.21.1

#### `[client]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `showHud` | `true` | Boolean | Master switch for the HUD indicator. |
| `compactHud` | `false` | Boolean | Uses the `19×19` icon-only badge instead of the `51×19` labelled badge. |
| `showHudTimers` | `true` | Boolean | Shows tag, cooldown, warm-up, and grace countdowns below the badge. |
| `showInformationalCooldown` | `false` | Boolean | Also renders cooldowns that do **not** block your next toggle. |
| `showRegionAndPolicyStatus` | `true` | Boolean | Shows active region/arena, group policy, saved preference, and self-toggle lock sublines beneath the badge. |
| `hudAnchor` | `CENTER` | Enum: `LEFT`, `CENTER`, `RIGHT` | Horizontal screen anchor. |
| `hudXOffset` | `0` | Integer (`-1024`–`1024`) | Horizontal offset in pixels (clamped on screen). |
| `hudYOffset` | `6` | Integer (`-1024`–`1024`) | Vertical offset from top of screen in pixels (clamped on screen). |
| `hudOpacityPercent` | `100` | Integer (`10`–`100`) | Badge opacity percentage. |

---

## Forge 1.19.2 configuration

Forge 1.19.2 preserves all 1.1.0 / 1.2.0 / 2.0.0 key names and section layouts while adding full
2.1.0 parity options.

### Server config (`combattoggle-server.toml`) — 1.19.2

#### `[server]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `cooldownSeconds` | `600` | Integer (`0`–`86400`) | Cooldown duration in seconds (`0` disables). |
| `combatTagSeconds` | `30` | Integer (`0`–`3600`) | Base combat-tag duration in seconds (`0` disables). |
| `requireBothCombatEnabled` | `true` | Boolean | `true`: mutual opt-in. `false`: attacker-only. |
| `forceCombatWhileTagged` | `true` | Boolean | Forces tagged players into Combat (outside arena-only tags). Wins over `allowToggleWhileTagged`. |
| `allowToggleWhileTagged` | `false` | Boolean | Lets tagged players switch to Peace (ignored while `forceCombatWhileTagged = true`). |
| `allowAdminBypassCooldown` | `true` | Boolean | Lets `bypass=true` (with `combattoggle.admin.bypass`) skip cooldowns. |
| `cooldownTriggersOnToggle` | `false` | Boolean | Starts a cooldown on manual toggles. |
| `cooldownTriggersOnPvp` | `true` | Boolean | Starts a cooldown on PvP damage. |
| `cooldownAppliesToPeaceOnly` | `true` | Boolean | `true`: blocks `Combat → Peace` only. `false`: blocks both directions. |
| `combatTagSecondsAttacker` | `-1` | Integer (`-1`–`3600`) | Attacker tag duration (`-1` inherits `combatTagSeconds`). |
| `combatTagSecondsVictim` | `-1` | Integer (`-1`–`3600`) | Victim tag duration (`-1` inherits `combatTagSeconds`). |
| `cooldownAppliesToVictim` | `true` | Boolean | Whether being attacked starts the victim's PvP cooldown. |
| `tagVictimOnlyIfInCombat` | `true` | Boolean | When `requireBothCombatEnabled = false`, avoids tagging/forcing/cooling down Peace victims. |
| `allowAdminBypassTag` | `true` | Boolean | Lets `bypass=true` (with `combattoggle.admin.bypass`) bypass the combat-tag guard. |
| `toggleCommandRateLimitMs` | `500` | Integer (`0`–`60000`) | Minimum milliseconds between self-toggle requests (`0` disables). |
| `toggleWarmupSeconds` | `0` | Integer (`0`–`300`) | Delay before self-toggle applies; damage cancels it (`0` = instant). |
| `defaultMode` | `PEACE` | Enum: `PEACE`, `COMBAT` | Starting mode on first join. |
| `resetModeOnJoin` | `false` | Boolean | Resets players to `defaultMode` on every login. |
| `auditLog` | `true` | Boolean | Logs one `[audit]` INFO line per state mutation. |
| `toggleAccessPolicy` | `SELF_SERVICE` | Enum: `SELF_SERVICE`, `PERMISSION_GATED`, `ADMIN_ONLY` | Controls self-toggle access across commands, keybind, and player API. |
| `adminPermissionLevel` | `2` | Integer (`1`–`4`) | Vanilla OP fallback level for admin permission nodes. |
| `enableShortCommandAliases` | `true` | Boolean | Registers `/ct`, `/combat`, and `/peace` root aliases. |
| `blockedDamageTypes` | `[]` | List of strings | `DamageSource#getMsgId()` values (e.g. `["thorns", "indirectMagic"]`) always blocked in PvP. |

#### `[cheese]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `combatLogAction` | `FREEZE_TAG` | Enum: `NONE`, `FREEZE_TAG`, `KILL`, `KEEP_BODY` | Policy when a tagged player disconnects. |
| `freezeCooldownOffline` | `false` | Boolean | Pauses toggle/PvP cooldowns while offline. |
| `announceCombatLog` | `true` | Boolean | Notifies online tagged players when someone combat-logs. |
| `combatLogBodyHealthMultiplier` | `1.0` | Double (`0.1`–`10.0`) | `KEEP_BODY` stand-in health multiplier. |
| `combatLogBodyDurationSeconds` | `-1` | Integer (`-1`–`3600`) | `KEEP_BODY` stand-in lifetime (`-1` inherits remaining tag). |
| `clearTagOnDeath` | `true` | Boolean | Clears active combat tags on death. |
| `respawnProtectionSeconds` | `10` | Integer (`0`–`300`) | Post-death PvP immunity window (`0` disables; ends on attack). |
| `revertModeOnTagExpiry` | `false` | Boolean | Restores pre-tag mode when a tag expires naturally online. |
| `taggedBlockedCommands` | `["home", "tp", "tpa", "tpaccept", "spawn", "warp", "rtp", "back"]` | List of strings | Root commands blocked while combat-tagged. |
| `taggedBlockEnderTeleport` | `true` | Boolean | Blocks Ender Pearl and Chorus Fruit teleports while tagged. |
| `taggedBlockPortals` | `true` | Boolean | Blocks Nether/End portal dimension travel while tagged. |
| `taggedBlockElytra` | `false` | Boolean | Stops Elytra flight while tagged. |
| `taggedBlockRiptide` | `false` | Boolean | Cancels Riptide trident right-click while tagged (best-effort). |
| `gatePotionsAndHooks` | `true` | Boolean | Gates harmful splash/lingering potions, area-effect clouds, and fishing hooks. |
| `blockUnattributedExplosionsNearPeace` | `false` | Boolean | Shields Peace players from unattributed explosions. |
| `tagOnAttemptedHit` | `true` | Boolean | Tags on authorized attack attempts in `LivingAttackEvent` (`LOWEST`). |
| `protectPeacePlayersPets` | `true` | Boolean | Protects `OwnableEntity` pets, tamed `AbstractHorse`, modded summons, and ridden mounts. |
| `protectOfflineOwnersPets` | `true` | Boolean | Fail-closed protection for owned pets/mounts whose owner is offline. |
| `suppressPetPvpTargeting` | `true` | Boolean | Suppresses unauthorized pet/summon PvP targeting and retaliation. |

#### `[zoning]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `enabledDimensions` | `[]` | List of strings | Dimension IDs where Combat Toggle runs (empty = everywhere). |
| `spawnSafeRadius` | `0` | Integer (`0`–`10000`) | Horizontal radius around Overworld spawn acting as a priority-0 safe zone. |
| `arenaOnlyWorld` | `false` | Boolean | Denies open-world PvP outside defined arenas (`FORCE_COMBAT` or `OPTIONAL_CONSENT`). |
| `allowCrossBorderArenaPvp` | `false` | Boolean | `false` (recommended): `FORCE_COMBAT` arenas only force PvP inside the same arena. |
| `arenaEntryGraceSeconds` | `0` | Integer (`0`–`60`) | Brief PvP immunity on entering a `FORCE_COMBAT` arena (`0` = off). |
| `arenaEntryGraceCooldownSeconds` | `30` | Integer (`0`–`600`) | Debounce window for arena entry grace. |
| `taggedBlockArenaExit` | `false` | Boolean | Global switch enabling exit pull-back for tagged players leaving arenas with `exitlock = true`. |

#### `[groups]`

Same 6 keys and defaults as 1.20.1 & 1.21.1: `groupFriendlyFireEnabled` (`true`),
`groupModePolicy` (`INDIVIDUAL_OPT_IN`), `allowGroupLeadersToggleGroupMode` (`false`),
`enableVanillaTeamGroups` (`true`), `enableFtbTeamsIntegration` (`true`), and
`groupProviderOrder` (`["ct", "ftbteams", "vanilla"]`).

#### `[feedback]` & `[client_notice]`

- **`[feedback]`:** `useActionBarTimers` (`true`), `useTitleOnModeChange` (`false`),
  `useBossBarTimer` (`false`), `notifyVictimOnBlockedPvp` (`false`).
- **`[client_notice]`:** `clientModNotice` (`ONCE`: `OFF`, `ONCE`, `EVERY_JOIN`),
  `clientModNoticeDelayTicks` (`100`, `0`–`12000`), `clientModDownloadUrl`
  (`"https://www.curseforge.com/minecraft/mc-mods/combat-toggle"`).

#### `[nameplate]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `useEmojiPrefixes` | `true` | Boolean | Adds prefix text before player names via scoreboard teams. |
| `combatEmoji` / `peaceEmoji` | `"⚔ "` / `"☕ "` | String | BMP Unicode prefixes (max `8` chars). |
| `useNameplateColors` | `true` | Boolean | Colours Combat red and Peace blue. |
| `useScoreboardTeams` | `true` | Boolean | Enables scoreboard team nameplates. |
| `teamConflictPolicy` | `PRESERVE_EXISTING` | Enum: `PRESERVE_EXISTING`, `OVERRIDE_WITH_WARNING` | Preserves foreign scoreboard teams by default; `OVERRIDE_WITH_WARNING` evicts with a log warning. |
| `combatTeamName` / `peaceTeamName` | `"ct_combat"` / `"ct_peace"` | String | Scoreboard team names (max `16` chars, no whitespace). |
| `groupTabListByMode` | `false` | Boolean | Ensures `combatTeamName` sorts alphabetically before `peaceTeamName` in the tab list. |

### Client config (`combattoggle-client.toml`) — 1.19.2

#### `[client]`

| Key | Default | Type / Range | Effect |
|---|---|---|---|
| `hudEnabled` | `true` | Boolean | Master switch for the HUD overlay. |
| `hudShowInCombatMode` / `hudShowInPeaceMode` | `true` / `true` | Boolean | Per-mode visibility filters. |
| `hudAnchor` | `TOP_CENTER` | Enum: `TOP_LEFT`..`BOTTOM_RIGHT`, `CUSTOM` | 9-anchor grid or absolute `CUSTOM` coordinates. |
| `hudOffsetX` / `hudOffsetY` | `0` / `6` | Integer (`-8192`–`8192`) | Inward pixel offsets (or absolute X/Y if `CUSTOM`). |
| `hudScale` | `1.0` | Double (`0.5`–`3.0`) | HUD scale factor. |
| `hudShowTimers` | `true` | Boolean | Displays grace, tag, cooldown, and warm-up timers. |
| `hudTextOnly` | `false` | Boolean | Skips the `51×19` badge and renders text only. |
| `hudTagColor` / `hudCooldownColor` | `"FF5555"` / `"FFAA00"` | String | Hex colour (`RRGGBB` or `AARRGGBB`). |
| `hudLowTimeFlash` | `true` | Boolean | Pulses tag timer white during the last 5 seconds. |
| `hudSoundOnModeChange` / `hudSoundOnTagExpiry` | `false` / `false` | Boolean | Client-local UI click and chime cues. |

---

## Automatic validation & contradictory settings

All three platforms validate server config atomically on load/reload and log warnings explaining
the **effective behaviour** when settings conflict:

- `forceCombatWhileTagged = true` + `allowToggleWhileTagged = true` → Force wins; tagged players cannot reach Peace.
- `forceCombatWhileTagged = true` + `combatTagSeconds = 0` → Tagging is disabled, so nobody is forced.
- `cooldownScope = NONE` with `cooldownTriggers*` enabled (1.20.1/1.21.1) → Cooldowns are tracked without blocking.
- `requireBothCombatEnabled = false` + `tagVictimOnlyIfInCombat = false` → Warns that attackers can conscript Peace victims.
- `allowCrossBorderArenaPvp = true` → Warns that forced arena status affects cross-border hits.
- `allowGroupLeadersToggleGroupMode = true` while `groupModePolicy = INDIVIDUAL_OPT_IN` → Warns it has no effect until `GROUP_CONTROLLED` is enabled.
- `teamConflictPolicy = OVERRIDE` / `OVERRIDE_WITH_WARNING` → Warns that foreign scoreboard teams will be evicted.
- Identical or invalid `combatTeamName` / `peaceTeamName` → Disables nameplate teams cleanly instead of sending broken scoreboard packets.
