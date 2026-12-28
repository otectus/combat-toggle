# Pack Authors & API

This guide covers resource-pack texture and localization overrides, modpack `defaultconfigs/`
recipes, the `2.1.0` Java Developer API & event surface, and world upgrade/migration safety across
**Forge 1.19.2**, **Forge 1.20.1**, and **NeoForge 1.21.1**.

![Combat Toggle screenshot showing help chat in Minecraft](/screenshots/docs/combat-toggle/combattoggle-help-chat.webp "Every player-facing chat message, help line, and HUD string is backed by verified translation keys across six locales.")

---

## Resource packs, textures & localization

Combat Toggle registers **zero** custom blocks, items, entities, recipes, tags, or loot tables, so
there are no datapack JSON schemas to override (the JAR ships only an internal flat `5×5` GameTest
structure at `data/combattoggle/structures/ct_flat_5x5.nbt` on Forge 1.19.2/1.20.1 and singular
`data/combattoggle/structure/ct_flat_5x5.nbt` on NeoForge 1.21.1).

Pack authors can customize HUD badge art and any player-facing string via a standard resource pack:

| Asset | Path inside resource pack | Forge 1.19.2 | Forge 1.20.1 | NeoForge 1.21.1 |
|---|---|---|---|---|
| Pack metadata | `pack.mcmeta` | `pack_format`: `9` | `pack_format`: `15` | `pack_format`: `34` |
| Wide Combat badge | `assets/combattoggle/textures/gui/combat.png` | `51×19` px | `51×19` px | `51×19` px |
| Wide Peace badge | `assets/combattoggle/textures/gui/peace.png` | `51×19` px | `51×19` px | `51×19` px |
| Compact Combat badge | `assets/combattoggle/textures/gui/combat_compact.png` | — | `19×19` px | `19×19` px |
| Compact Peace badge | `assets/combattoggle/textures/gui/peace_compact.png` | — | `19×19` px | `19×19` px |
| Shipped locales | `assets/combattoggle/lang/<locale>.json` | 6 locales (`205` keys each) | 6 locales (`209` keys each) | 6 locales (`209` keys each) |

All three platforms ship verified translations for **`en_us`**, **`de_de`**, **`fr_fr`**,
**`pt_br`**, **`ru_ru`**, and **`zh_cn`** with automated key and placeholder-count parity checks.

### Copy-pasteable resource pack override example

`pack.mcmeta` (use `pack_format` `9` for 1.19.2, `15` for 1.20.1, or `34` for 1.21.1):

```json
{
  "pack": {
    "pack_format": 34,
    "description": "Custom Combat Toggle HUD & Strings"
  }
}
```

`assets/combattoggle/lang/en_us.json` (partial override — include only the keys you want to replace):

```json
{
  "key.combattoggle.toggle": "Toggle PvP Mode",
  "combattoggle.hud.tag": "Combat: %s",
  "combattoggle.hud.cooldown": "Wait: %s",
  "combattoggle.hud.arena": "Arena: %s",
  "combattoggle.hud.locked": "Staff Managed",
  "combattoggle.msg.mode_combat": "PVP ON",
  "combattoggle.msg.mode_peace": "SAFE"
}
```

---

## Modpack presets (`defaultconfigs/`)

Place a pre-configured `combattoggle-server.toml` inside `<instance>/defaultconfigs/` so every new
world automatically inherits your modpack's rules.

### Preset A: Forge 1.20.1 & NeoForge 1.21.1 — Arena-Only SMP with Team Protection & Hardened Combat Logging

```toml
# Place at defaultconfigs/combattoggle-server.toml (Forge 1.20.1 or NeoForge 1.21.1)
[server]
    cooldownSeconds = 600
    combatTagSeconds = 30
    requireBothCombatEnabled = true
    forceCombatWhileTagged = true
    allowToggleWhileTagged = false
    restoreModeAfterTag = true
    defaultCombatMode = false
    cooldownTriggersOnToggle = false
    cooldownTriggersOnPvp = true
    cooldownScope = "PEACE_ONLY"
    blockedDamageTypes = ["minecraft:magic", "minecraft:indirect_magic"]

[admin]
    adminPermissionLevel = 2
    toggleAccessPolicy = "SELF_SERVICE"
    enableShortCommandAliases = true
    auditLog = true
    toggleWarmupSeconds = 5

[zoning]
    spawnSafeRadius = 128
    arenaOnlyWorld = true
    allowCrossBorderArenaPvp = false
    arenaEntryGraceSeconds = 3
    arenaEntryGraceCooldownSeconds = 30

[groups]
    groupFriendlyFireEnabled = false
    groupModePolicy = "INDIVIDUAL_OPT_IN"
    enableVanillaTeamGroups = true
    enableFtbTeamsIntegration = true
    groupProviderOrder = ["ct", "ftbteams", "vanilla"]

[enforcement]
    protectPeacePlayersPets = true
    protectOfflineOwnersPets = true
    suppressPetPvpTargeting = true
    gatePotionsAndHooks = true
    tagOnAttemptedHit = true

[lifecycle]
    combatLogAction = "FREEZE_TAG"
    freezeCooldownOffline = true
    clearTagOnDeath = true
    respawnProtectionSeconds = 10
    taggedBlockedCommands = ["home", "tp", "tpa", "tpaccept", "spawn", "warp", "rtp", "back"]
    taggedBlockEnderTeleport = true
    taggedBlockPortals = true

[feedback]
    useActionBarTimers = true
    useTitleOnModeChange = true
    clientModNotice = "ONCE"

[nameplate]
    useScoreboardTeams = true
    teamConflictPolicy = "PRESERVE_EXISTING"
```

### Preset B: Forge 1.19.2 — Hardened PvP Server with Friendly-Fire Groups

```toml
# Place at defaultconfigs/combattoggle-server.toml (Forge 1.19.2)
[server]
    requireBothCombatEnabled = true
    forceCombatWhileTagged = true
    allowToggleWhileTagged = false
    tagVictimOnlyIfInCombat = true
    combatTagSecondsAttacker = 45
    combatTagSecondsVictim = 30
    toggleWarmupSeconds = 5
    toggleAccessPolicy = "SELF_SERVICE"
    adminPermissionLevel = 2

[cheese]
    combatLogAction = "FREEZE_TAG"
    freezeCooldownOffline = true
    clearTagOnDeath = true
    respawnProtectionSeconds = 10
    taggedBlockedCommands = ["home", "tp", "tpa", "tpaccept", "spawn", "warp", "rtp", "back", "hub", "lobby"]
    taggedBlockEnderTeleport = true
    taggedBlockPortals = true
    taggedBlockElytra = true
    gatePotionsAndHooks = true
    tagOnAttemptedHit = true
    protectPeacePlayersPets = true
    protectOfflineOwnersPets = true
    suppressPetPvpTargeting = true

[zoning]
    spawnSafeRadius = 64
    allowCrossBorderArenaPvp = false
    arenaEntryGraceSeconds = 3
    taggedBlockArenaExit = true

[groups]
    groupFriendlyFireEnabled = false
    groupModePolicy = "INDIVIDUAL_OPT_IN"
    enableVanillaTeamGroups = true
    enableFtbTeamsIntegration = true

[feedback]
    useActionBarTimers = true
    notifyVictimOnBlockedPvp = true

[client_notice]
    clientModNotice = "ONCE"

[nameplate]
    useScoreboardTeams = true
    teamConflictPolicy = "PRESERVE_EXISTING"
```

For four more ready-to-use recipes (admin-only servers, pure server-only deployments, FTB Teams
squads, and `GROUP_CONTROLLED` factions), see [Arenas, Groups, Permissions & Recipes](ARENAS_AND_ADMIN_GUIDE.md).

---

## Java Developer API (v2.1.0)

Only `com.runecraft.combattoggle.api` (and `...api.events` on Forge 1.20.1 & NeoForge 1.21.1 /
`...api.event` on Forge 1.19.2) is public and stable. All calls must run on the **server thread**.
All `2.0.0` API signatures remain source- and binary-compatible in `2.1.0`.

### Forge 1.20.1 & NeoForge 1.21.1 API (`com.runecraft.combattoggle.api`)

```java
import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.CombatToggleAPI;
import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.ModeChangeOutcome;
import com.runecraft.combattoggle.api.ModeChangeResult;
import com.runecraft.combattoggle.api.RegionInfo;
import com.runecraft.combattoggle.api.TagChangeResult;
import com.runecraft.combattoggle.api.ToggleDirection;
import com.runecraft.combattoggle.policy.EffectiveModeResult;

// Saved preference vs authoritative effective mode:
boolean savedCombat  = CombatToggleAPI.isInCombatMode(player);
boolean effCombat    = CombatToggleAPI.isEffectivelyInCombat(player);
EffectiveModeResult eff = CombatToggleAPI.getEffectiveMode(player);

// Authoritative PvP & damage evaluation (side-effect-free):
CombatDecision pvpDecision = CombatToggleAPI.evaluatePvp(attacker, victim, damageSource);
CombatDecision hitDecision = CombatToggleAPI.evaluateDamage(serverLevel, livingVictim, damageSource);
boolean hitAllowed = CombatToggleAPI.isPvpAllowed(attacker, victim, damageSource);

// Self-toggle access policy & player-scoped toggle:
boolean canToggle = CombatToggleAPI.canSelfToggle(player);
ModeChangeResult selfRes = CombatToggleAPI.requestPlayerToggle(player);

// Admin/mod mutations (fire events, update nameplates, sync client):
ModeChangeResult setRes = CombatToggleAPI.setCombatMode(player, true);
ModeChangeResult forced = CombatToggleAPI.forceCombatMode(player, false);
TagChangeResult tagRes  = CombatToggleAPI.applyCombatTag(player, 20 * 30L);

// Regions, groups, respawn protection, client presence & metrics:
Optional<RegionInfo> reg   = CombatToggleAPI.getRegionAt(serverLevel, x, y, z);
List<RegionInfo> regions   = CombatToggleAPI.listRegions(serverLevel);
List<GroupInfo> groups     = CombatToggleAPI.getPlayerGroups(player);
boolean respawnProtected   = CombatToggleAPI.isRespawnProtected(player);
boolean hasClientMod       = CombatToggleAPI.hasClientMod(player);
Map<String, Long> metrics  = CombatToggleAPI.getMetrics();
```

#### Public events on Forge 1.20.1 & NeoForge 1.21.1 (`com.runecraft.combattoggle.api.events`)

| Event | Cancelable | Notes |
|---|---|---|
| `CombatToggleStateChangeEvent` | **Yes** (`@Cancelable` on Forge; `ICancellableEvent` on NeoForge) | Fires before every real mode change (`PLAYER_TOGGLE`, `ADMIN_SET`, `FORCE_COMBAT_WHILE_TAGGED`, `FORCE_COMBAT_ADMIN_TAG`, `FORCE_COMBAT_ON_LOGIN`, `TAG_EXPIRED_RESTORE`, `INITIAL_ASSIGNMENT`, `WARMUP_COMMIT`, `JOIN_RESET`, `GROUP_BULK_SET`). Carries `getOldCombatState()` and `isNewCombatState()`. |
| `CombatTagAppliedEvent` | No | Fires when a tag deadline moves (`Outcome.APPLIED` or `Outcome.EXTENDED`). |
| `CombatTagExpiredEvent` | No | Fires once when a tag elapses (`isDeferred()` is `true` for offline expiry catch-up on login). |
| `CombatLoggedOutEvent` | No | Fires on disconnect before combat-log actions run (`isCombatLog()` is true when tag ticks > 0). |
| `PvpBlockedEvent` | No | Informational: carries `getAttacker()`, `getVictim()`, `getDirectVictim()`, `getDecision()`, `getReason()`, and `isIndirect()`. |
| `CombatRegionChangedEvent` | No | `PlayerEvent` fired when a player moves between regions (`previousRegion`, `currentRegion`, `effectiveCombat`). |
| `CombatGroupPolicyChangedEvent` | No | Fired on managed group `CREATED`, `UPDATED`, `MEMBERSHIP_CHANGED`, or `DELETED`. |
| `CombatPolicyReloadedEvent` | No | Fired when server policy config reloads. |

### Forge 1.19.2 API (`com.runecraft.combattoggle.api` & `...api.event`)

```java
import com.runecraft.combattoggle.api.ChangeCause;
import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.CombatMode;
import com.runecraft.combattoggle.api.CombatToggleAPI;
import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.RegionInfo;

CombatMode saved      = CombatToggleAPI.getMode(player);
CombatMode effective  = CombatToggleAPI.getEffectiveMode(player);
boolean effCombat     = CombatToggleAPI.isEffectivelyInCombat(player);
CombatDecision dec    = CombatToggleAPI.evaluatePvp(attacker, victim);
CombatDecision dmgDec = CombatToggleAPI.evaluateDamage(victimEntity, damageSource);
boolean canToggle     = CombatToggleAPI.canSelfToggle(player);
var toggleResult      = CombatToggleAPI.requestPlayerToggle(player, CombatMode.COMBAT);
RegionInfo region     = CombatToggleAPI.getRegionAt(serverLevel, blockPos);
List<RegionInfo> all  = CombatToggleAPI.listRegions(serverLevel);
List<GroupInfo> grps  = CombatToggleAPI.getPlayerGroups(player);
```

#### Public events on Forge 1.19.2 (`com.runecraft.combattoggle.api.event`)

| Event | Cancelable | Notes |
|---|---|---|
| `CombatModeChangeEvent.Pre` | **Yes** | Fires before mode mutation with `getFrom()`, `getTo()`, and `getCause()` (`ChangeCause`). |
| `CombatModeChangeEvent.Post` | No | Fires after state write, team update, and client sync. |
| `CombatTagEvent` | **Yes** | Fires before PvP tagging (`isAttacker()`, `getOther()`, `getDurationTicks()`, `setDurationTicks(long)`). Setting `<= 0` suppresses tagging. |
| `PvpBlockedEvent` | No | Carries `getAttacker()`, `getVictim()`, `getDirectVictim()`, `getReason()`, `getDenialReason()`, `getDecision()`, and `isIndirect()`. |
| `CombatRegionChangedEvent` | No | Fired on region `CREATED`, `UPDATED`, or `REMOVED`. |
| `CombatGroupPolicyChangedEvent` | No | Fired on group `CREATED`, `UPDATED`, `DELETED`, `MEMBERSHIP_CHANGED`, or `MODE_CHANGED`. |
| `CombatPolicyReloadedEvent` | No | Fired after `/combattoggle reload` or config reload with `accepted` status and actor. |

---

## World upgrades, migration & mod removal

### Upgrading from 2.0.0 to 2.1.0

- **Forge 1.20.1 (`2.0.0 → 2.1.0`):** Zero breaking config changes — all `2.0.0` keys and defaults
  carry forward verbatim. Player capability schema migrates losslessly from `v2 → v3`. Network
  protocol moved `4 → 5` and is now optional (vanilla clients join freely; `2.0.0` modded clients
  must update to `2.1.0`).
- **Forge 1.19.2 (`2.0.0 → 2.1.0`):** Zero breaking config changes — all `2.0.0` keys, defaults,
  existing `combattoggle_regions.dat` cuboids, and `2.0.0` API signatures carry forward. Schema
  migrates `v2 → v3`. Network protocol moved `2 → 3` (still optional for vanilla clients).
- **Upgrading from Forge 1.20.1 to NeoForge 1.21.1:** **Always back up your world first.** NeoForge
  stores player state under `neoforge:attachments/combattoggle:combat_toggle_data` rather than
  Forge's `ForgeCaps/combattoggle:state`. `OfflinePlayerEdits` includes a legacy `ForgeCaps` read
  fallback when inspecting migrated offline playerdata files.
- **Legacy 1.x worlds:** Pre-2.0.0 schema-v1 timestamps (`0` → explicit sentinel) and pre-1.2.0
  `combat_toggle` persistent-data compounds still migrate automatically on login.

### Safely removing Combat Toggle from a world

Because Combat Toggle registers no blocks, items, entities, or worldgen, removal is non-destructive:
1. If `combatLogAction = KEEP_BODY` was active, ensure no pending logout stand-in bodies remain in
   `combattoggle_bodies.dat` so disconnected players reclaim their inventories first.
2. Set `useScoreboardTeams = false` and run `/combattoggle resync` (or remove `ct_combat` and
   `ct_peace` via `/team remove`) before shutting down so empty scoreboard teams do not linger.
3. On removal, Minecraft/Forge/NeoForge harmlessly ignores leftover player NBT tags and
   `combattoggle_*.dat` saved-data files (`combattoggle_regions.dat`, `combattoggle_groups.dat`,
   `combattoggle_teams.dat`, `combattoggle_bodies.dat`).
