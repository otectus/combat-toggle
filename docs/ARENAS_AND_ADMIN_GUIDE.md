# Combat Toggle 2.1.0 — PvP Policy, Arenas, Groups & Server Administration Guide

This guide covers the **2.1.0** policy architecture, five-minute arena setup, six ready-to-use
server configurations, permission delegation, optional mod integrations, combat-logging invariants,
and the platform parity matrix across **Forge 1.19.2**, **Forge 1.20.1**, and **NeoForge 1.21.1**.

---

## 1. Authoritative Combat Precedence Table

Every combat hook, indirect vector gate (potions, clouds, fishing hooks, explosions), pet AI
targeting check, public API query, status readout, and HUD sync evaluates the exact same
side-effect-free `CombatPolicyEngine`:

| Precedence | Rule | Behavior |
|---|---|---|
| **1** | Attribution & self-damage | Non-player PvE, unattributed environmental damage, self-damage, and `FakePlayer` automation defer to vanilla (`DEFER_TO_VANILLA`). |
| **2** | Vanilla server `pvp=false` & upstream cancellations | Never overridden. If `server.properties` has `pvp=false` or a claim/protection mod cancels the event, Combat Toggle denies or stays cancelled without applying tags or cooldowns. |
| **3** | Global `blockedDamageTypes` | Authoritative denylist for player-attributed PvP damage types (`DamageType` IDs on 1.20.1/1.21.1; `DamageSource#getMsgId()` on 1.19.2). |
| **4** | `enabledDimensions` | Outside configured dimensions (when non-empty), Combat Toggle defers to vanilla/upstream rules. |
| **5** | Hard safe zones (`FORCE_PEACE` regions & `spawnSafeRadius`) | Checked at attacker, attack launch origin, and victim. Blocks in **both directions** (in→out, out→in, indirect projectiles/explosions). Never applies tags inside a safe zone. |
| **6** | Arena boundaries, group admission, entry grace & `arenaOnlyWorld` | By default (`allowCrossBorderArenaPvp=false`), a `FORCE_COMBAT` arena forces PvP **only between eligible participants inside the same arena**. Cross-border hits and arrows fired across the edge are denied. Group-restricted arenas reject non-members; debounced entry grace protects newly entered participants until expiry or hostile action. |
| **7** | Group friendly fire & optional `GROUP_CONTROLLED` overlay | Shared non-Combat-Toggle groups block friendly fire when disabled (per-group override or server default). Under opt-in `GROUP_CONTROLLED`, a managed group's `policyMode` supersedes personal preference (and is disclosed in chat/HUD; `PEACE` beats `COMBAT` if multiple groups conflict). |
| **8** | Consent policy (`requireBothCombatEnabled`) | Default mutual consent: both effective modes must be Combat. Asymmetric mode (`false`) checks attacker only and (with `tagVictimOnlyIfInCombat=true`) never conscripts Peace victims. |
| **9** | Respawn protection | Protects newly respawned players even against Combat opponents or forced arenas. Forfeited immediately when the protected player attacks anyone. |
| **10** | Authorized engagement commit | Applies tags and cooldowns exactly once. Forced arena engagements tag participants without ever overwriting their saved personal Peace preference. |

### Deterministic Region Overlap Resolution

Overlapping regions never depend on insertion order or hash-map iteration:
1. Higher numeric `priority` (`-1000` to `1000`) wins.
2. On equal priority, stricter safety policy wins: `FORCE_PEACE` > `OPTIONAL_CONSENT` > `NORMAL` > `FORCE_COMBAT`.
3. On equal priority and policy, lexicographical `id` ascending wins.

---

## 2. Five-Minute Arena Setup (Vanilla Client — No Wand Required)

An operator on an unmodded vanilla client can stand at two opposite corners of an arena and run:

```mcfunction
# 1. Stand at corner 1 (lower-north-west floor corner)
/combattoggle region pos1

# 2. Stand at corner 2 (upper-south-east roof corner)
/combattoggle region pos2

# 3. Create the forced-PvP arena (priority 20 carves above priority-0 spawn safe radius)
/combattoggle region create duel_pit combat 20

# 4. Give it a friendly display name shown in enter/leave notices and HUD
/combattoggle region rename duel_pit The Duel Pit

# 5. (Optional) Restrict the arena to specific groups (bare group ID works on all 3 platforms;
#    on Forge 1.19.2 you may also quote qualified IDs such as "ct:knights" or "ftbteams:<uuid>")
/combattoggle region group duel_pit add knights
/combattoggle region group duel_pit add rangers

# 6. Verify effective policy where you stand
/combattoggle region here
/combattoggle region info duel_pit
```

Or define bounds directly from console / explicit coordinates:
```mcfunction
/combattoggle region add duel_pit -32 60 -32 32 96 32 combat 20
```

Supported region policy literals:
- `peace` (`FORCE_PEACE`): hard safe zone blocking PvP in both directions.
- `combat` (`FORCE_COMBAT`; Forge 1.19.2 also accepts `arena` as an alias): temporarily supersedes
  personal Peace mode for eligible participants inside the **same** arena; exiting restores normal
  policy immediately.
- `optional` (`OPTIONAL_CONSENT`): named training/social zone that marks the area and enforces
  optional group admission while still requiring mutual consent.
- `normal` (`NORMAL`): normal rules (useful with higher priority to carve a hole out of a larger
  region or `spawnSafeRadius`).

Optional tagged arena exit lock:
- **Forge 1.20.1 & NeoForge 1.21.1:** `/combattoggle region edit duel_pit exitguard true`
- **Forge 1.19.2:** Set `[zoning] taggedBlockArenaExit = true` and run `/combattoggle region edit duel_pit exitlock true`.

---

## 3. Six Ready-to-Use Server Configurations

### Recipe 1 — Ordinary Mutual-Opt-In SMP (Default)
Zero configuration required. New players start in Peace, toggle freely via `/ct`, `/combat`,
`/peace` or <kbd>V</kbd>, and only two Combat players can fight.

- **Forge 1.20.1 & NeoForge 1.21.1:**
```toml
[server]
requireBothCombatEnabled = true

[admin]
toggleAccessPolicy = "SELF_SERVICE"
```
- **Forge 1.19.2:**
```toml
[server]
requireBothCombatEnabled = true
toggleAccessPolicy = "SELF_SERVICE"
```

### Recipe 2 — Peaceful Spawn + Open-World PvP Arenas Only
Players cannot fight anywhere in the open world; PvP is strictly confined to defined arenas, while
Spawn stays protected even if an arena overlaps at lower priority.
```toml
[zoning]
spawnSafeRadius = 128
arenaOnlyWorld = true
allowCrossBorderArenaPvp = false
arenaEntryGraceSeconds = 3
arenaEntryGraceCooldownSeconds = 30
```
Then create arenas with `/combattoggle region create colosseum combat 20` (forced combat inside) or
`/combattoggle region create sparring optional 20` (mutual consent inside).

### Recipe 3 — Admin-Only Self-Toggle with Delegated Staff
Disable player self-toggling server-wide while delegating mode changes to moderators without
granting cooldown/tag bypass authority:

- **Forge 1.20.1 & NeoForge 1.21.1** (`[admin]` section):
```toml
[admin]
toggleAccessPolicy = "ADMIN_ONLY"
adminPermissionLevel = 2
```
- **Forge 1.19.2** (`[server]` section):
```toml
[server]
toggleAccessPolicy = "ADMIN_ONLY"
adminPermissionLevel = 2
```

Or use `toggleAccessPolicy = "PERMISSION_GATED"` with LuckPerms / FTB Ranks:
- Give trusted players / event hosts: `combattoggle.toggle` and **`combattoggle.self_set`**
  *(Forge 1.20.1 & NeoForge 1.21.1)* or **`combattoggle.self.set`** *(Forge 1.19.2)*
- Give moderators: `combattoggle.admin.get`, `combattoggle.admin.set`, `combattoggle.admin.list`,
  `combattoggle.admin.tag`, `combattoggle.admin.untag`
- Give senior admins only: `combattoggle.admin.bypass`, `combattoggle.admin.region`,
  `combattoggle.admin.group`, `combattoggle.admin.reload`, `combattoggle.admin.offline`,
  `combattoggle.admin.debug`

> **Security invariant:** Permission checks run inside command execution, keybind packet handling,
> and player-scoped API calls — never in command visibility alone. `combattoggle.admin.set` does
> **not** grant `bypass=true`; `combattoggle.admin.bypass` is checked separately.

### Recipe 4 — Teams with Friendly Fire Disabled & Optional Group Control
Prevent teammates from hurting each other while keeping individual opt-in (default):
```toml
[groups]
groupFriendlyFireEnabled = false
groupModePolicy = "INDIVIDUAL_OPT_IN"
enableVanillaTeamGroups = true
enableFtbTeamsIntegration = true
groupProviderOrder = ["ct", "ftbteams", "vanilla"]

[nameplate]
teamConflictPolicy = "PRESERVE_EXISTING"
```
Create squads via commands:
```mcfunction
/combattoggle group create red Red Team
/combattoggle group add red Steve Alex

# Forge 1.20.1 & NeoForge 1.21.1:
/combattoggle group friendlyfire red deny
# Forge 1.19.2:
/combattoggle group friendlyfire red off
```
To allow designated group leaders to toggle their entire group's PvP stance (explicit opt-in —
disclosed to all online members in chat & HUD):
```toml
[groups]
groupModePolicy = "GROUP_CONTROLLED"
allowGroupLeadersToggleGroupMode = true
```
```mcfunction
/combattoggle group leader red add Steve

# Admin setting group policy:
#   Forge 1.20.1 & NeoForge 1.21.1: /combattoggle group policy red combat
#   Forge 1.19.2:                   /combattoggle group mode red combat
# Designated leader (all 3 platforms):
/combattoggle group mode red combat
```
*(Combat Toggle's own visual nameplate teams `ct_combat` / `ct_peace` are **always excluded** from
group identity and never treated as factions.)*

### Recipe 5 — Pure Server-Only Installation (No Client Mod Required)
Install the JAR in `mods/` on the server only. Vanilla clients and modded clients without Combat
Toggle connect seamlessly across Forge 1.19.2, Forge 1.20.1, and NeoForge 1.21.1:

- **Forge 1.20.1 & NeoForge 1.21.1** (`clientModNotice` lives in `[feedback]`):
```toml
[feedback]
useActionBarTimers = true
useBossBarTimer = false
useTitleOnModeChange = true
clientModNotice = "ONCE" # or "OFF" to stay completely silent
```
- **Forge 1.19.2** (`clientModNotice` lives in `[client_notice]`):
```toml
[feedback]
useActionBarTimers = true
useBossBarTimer = false
useTitleOnModeChange = true

[client_notice]
clientModNotice = "ONCE" # or "OFF" to stay completely silent
```
Vanilla players use `/ct`, `/combat`, `/peace`, `/combattoggle status`, and `/combattoggle help`
(clickable chat commands) and see live tag/warm-up countdowns on the action bar.

### Recipe 6 — Optional Mod Integrations & Troubleshooting Denied Hits
Combat Toggle requires **no** companion mods. When present, these integrations activate
automatically via cached reflection with zero hard dependency:

| Optional Mod | Integration | Behavior when absent |
|---|---|---|
| **FTB Teams** | Party & server teams resolve as `ftbteams:<uuid>` groups for friendly fire & arena admission (personal single-player teams are ignored). | Silently skipped; group-restricted arenas fail closed for non-members. |
| **Ars Nouveau** | `ISummon` implements vanilla `OwnableEntity` natively; summons respect owner PvP rules & AI target suppression. | No adapter needed. |
| **Iron's Spells 'n Spellbooks** | `IMagicSummon#getSummoner()` resolves summoned mobs to their caster for both damage and target suppression. | Silently skipped. |
| **Villager Recruits** | `AbstractRecruitEntity#getOwner()` / `getOwnerUUID()` resolves hired recruits to their player owner (including offline owner protection). | Silently skipped. |
| **LuckPerms / FTB Ranks** | Standard Forge / NeoForge `PermissionAPI` nodes (18 boolean nodes). | Falls back to `adminPermissionLevel` / `toggleAccessPolicy`. |

**Troubleshooting why an attack was allowed or denied:**
- **Forge 1.20.1 & NeoForge 1.21.1:**
```mcfunction
/combattoggle debug <player>
/combattoggle region here
```
Prints full player state, preferred vs. effective mode, active override, groups, scoreboard team,
policy flags, and server `CombatMetrics` counters without mutating state.

- **Forge 1.19.2:**
```mcfunction
/combattoggle debug
/combattoggle debug <attacker> <victim>
```
Prints active policy summary/counters or evaluates the live side-effect-free `CombatDecision`
(verdict, exact `DenialReason`, active region ID, and shared group ID).

**Scope & custom damage-path limitations:**
- Combat Toggle governs damage routed through Forge/NeoForge living damage events, projectile
  impact, potion effect application, explosion detonation, and `LivingChangeTargetEvent`.
- Pure environmental griefing (placing lava, fire, cactus, dripstone, or anvil traps), vanilla
  `SnowGolem` snowballs, and third-party mods that directly call `setHealth()` outside the loader
  damage event pipeline cannot be attributed or intercepted universally; pair with a dedicated
  land-claims mod if you need terrain/grief protection.

---

## 4. Combat Logging Safety (`combatLogAction`)

| Mode | Behavior on Tagged Logout | Safety Guarantees |
|---|---|---|
| `NONE` | Tag continues ticking on the monotonic overworld clock while offline. (Default on Forge 1.20.1 & NeoForge 1.21.1 to preserve 2.0.0 upgrades.) | Never emits duplicate expiry notifications. |
| `FREEZE_TAG` | Saves exact remaining tag ticks at logout and restores them **once** on login. (Default on Forge 1.19.2.) | Immune to multi-login, dimension transition, and server restart drift. |
| `KILL` | Kills the tagged player on logout so drops settle normally. | Skipped for already dead/dying/spectator players. |
| `KEEP_BODY` | Freezes the tag and spawns a persistent lootable zombie stand-in holding the player's inventory for the tag window (killable only by players). | If `keepInventory=true`, body spawning is skipped while the tag remains frozen. Also skipped for dead/spectator players, empty inventories, or duplicate records. Persists custody before clearing inventory; marks record looted *before* dropping items to prevent double-drop dupes; merges recovered items safely on login; discards orphaned bodies on chunk reload. |

---

## 5. Reconciled Release History & Platform Parity Matrix

Public GitHub `main` (`1.2.1`) and `forge-1.19.2` (`1.2.0`) lagged behind the published CurseForge
`2.0.0` releases. Both genuine `2.0.0` working trees and artifacts were reconciled before building
`2.1.0`:

| Capability | Forge 1.19.2 (2.0.0 → 2.1.0) | Forge 1.20.1 (2.0.0 → 2.1.0) | NeoForge 1.21.1 (2.1.0) |
|---|---|---|---|
| Single `CombatPolicyEngine` & `CombatDecision` | Added in 2.1.0 | Added in 2.1.0 | Full parity |
| Spatial-indexed regions/arenas + `pos1`/`pos2`/`create`/`edit`/`rename`/`group` | Upgraded in 2.1.0 | Added in 2.1.0 | Full parity |
| `ToggleAccessPolicy` (`SELF_SERVICE`, `PERMISSION_GATED`, `ADMIN_ONLY`) + granular `PermissionAPI` (`admin.bypass` separated) | Added in 2.1.0 | Added in 2.1.0 | Full parity |
| Multi-provider groups (`ct`, FTB Teams, vanilla excluding CT visual teams) | Added in 2.1.0 | Added in 2.1.0 | Full parity |
| Foreign scoreboard preservation (`PRESERVE_EXISTING` default) | Fixed in 2.1.0 | Preserved from 2.0.0 | Full parity |
| Pet/mount protection + `AbstractHorse` fix + `LivingChangeTargetEvent` AI suppression + Iron's Spells/Recruits soft adapters | Upgraded & fixed in 2.1.0 | Added in 2.1.0 | Full parity |
| Indirect gates (potions, clouds, hooks, crystals/anchors/beds) | Upgraded in 2.1.0 | Added in 2.1.0 | Full parity |
| Optional client installation (vanilla clients join freely) | Preserved (protocol `"3"`) | Added in 2.1.0 (protocol `"5"`, `IGNORE_SERVER_VERSION`) | Full parity (`PayloadRegistrar#optional()` + `hasChannel`, protocol `"5"`) |
| Combat logging (`NONE`/`FREEZE_TAG`/`KILL`/`KEEP_BODY`) | Hardened in 2.1.0 (default `FREEZE_TAG`) | Added in 2.1.0 (default `NONE` preserved for 2.0.0 upgrades) | Full parity (default `NONE`) |
| 6 locales (`en_us`, `de_de`, `fr_fr`, `pt_br`, `ru_ru`, `zh_cn`) | 205 keys verified | 209 keys verified | 209 keys verified |
| Automated test coverage | 115 JUnit + 18 GameTests | 125 JUnit + 11 GameTests | 110 JUnit + 11 GameTests |

### Upgrade Notes
- **Forge 1.20.1 (2.0.0 → 2.1.0):** All existing `2.0.0` config keys, defaults
  (`tagOnAttemptedHit=false`, `combatLogAction=NONE`, `clearTagOnDeath=false`,
  `restoreModeAfterTag=true`), and schema-v2 player saves migrate cleanly to schema v3 without
  altering open-world behavior. Network protocol moved `"4"` → `"5"` and is now **optional**
  (vanilla clients join freely; `2.0.0` modded clients receive a clean mismatch rejection).
- **Forge 1.19.2 (2.0.0 → 2.1.0):** All existing `2.0.0` config keys, defaults
  (`tagOnAttemptedHit=true`, `combatLogAction=FREEZE_TAG`, `clearTagOnDeath=true`,
  `respawnProtectionSeconds=10`), 2.0.0 regions (`combattoggle_regions.dat`), and schema-v2 saves
  migrate losslessly to schema v3. Network protocol moved `"2"` → `"3"` (still optional for vanilla
  clients).
- **NeoForge 1.21.1 (2.1.0):** Built for Minecraft 1.21.1 / NeoForge `21.1.248+` / Java 21 using
  `AttachmentType` and optional `CustomPacketPayload` channels. **Always back up worlds before
  upgrading from Minecraft 1.20.1 Forge to 1.21.1 NeoForge**; `OfflinePlayerEdits` includes a
  fallback reader for legacy `ForgeCaps` playerdata when inspecting upgraded saves.
