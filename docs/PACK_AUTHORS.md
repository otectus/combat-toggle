# Pack Authors & API

This guide covers resource-pack overrides, modpack `defaultconfigs/` presets, world upgrade/removal behaviour, and the Java integration API for **1.20.1 Forge** and **1.19.2 Forge**.

---

## Resource packs & localization

Combat Toggle registers **zero** blocks, items, entities, recipes, tags, or loot tables. There are no datapack JSON schemas to override (the 1.19.2 JAR contains only `data/combattoggle/structures/ct_flat_5x5.nbt` as an internal Forge GameTest platform).

Pack authors can customize HUD badge textures and chat/HUD text via a standard resource pack:

| Asset | Path inside resource pack | 1.20.1 Forge | 1.19.2 Forge |
|---|---|---|---|
| Pack metadata | `pack.mcmeta` | `pack_format`: `15` | `pack_format`: `9` |
| Wide Combat badge | `assets/combattoggle/textures/gui/combat.png` | `51×19` px | `51×19` px |
| Wide Peace badge | `assets/combattoggle/textures/gui/peace.png` | `51×19` px | `51×19` px |
| Compact Combat badge | `assets/combattoggle/textures/gui/combat_compact.png` | `19×19` px | — |
| Compact Peace badge | `assets/combattoggle/textures/gui/peace_compact.png` | `19×19` px | — |
| Language overrides | `assets/combattoggle/lang/<locale>.json` | Ships `en_us` | Ships `en_us`, `de_de`, `fr_fr`, `pt_br`, `ru_ru`, `zh_cn` |

### Copy-pasteable resource pack example (`1.20.1`)

`pack.mcmeta` (set `"pack_format": 9` when targeting 1.19.2):

```json
{
  "pack": {
    "pack_format": 15,
    "description": "Custom Combat Toggle HUD & Strings"
  }
}
```

`assets/combattoggle/lang/en_us.json` (partial override — replace only the keys you want to customize):

```json
{
  "key.combattoggle.toggle": "Toggle PvP Mode",
  "combattoggle.hud.tag": "Combat: %s",
  "combattoggle.hud.cooldown": "Wait: %s",
  "combattoggle.msg.mode_combat": "PVP ON",
  "combattoggle.msg.mode_peace": "SAFE",
  "combattoggle.msg.mode_set": "[PvP] Mode switched to %s"
}
```

---

## Modpack presets (`defaultconfigs/`)

Place a customized `combattoggle-server.toml` inside `<instance>/defaultconfigs/combattoggle-server.toml` so every newly generated single-player or server world inherits your pack's PvP rules automatically.

### Preset A: 1.20.1 Forge — Safe-Zone & Magic-Restricted Server

```toml
# Place at defaultconfigs/combattoggle-server.toml (1.20.1 Forge)
[server]
    cooldownSeconds = 600
    combatTagSeconds = 30
    requireBothCombatEnabled = true
    forceCombatWhileTagged = true
    allowToggleWhileTagged = false
    restoreModeAfterTag = true
    defaultCombatMode = false
    allowAdminBypassCooldown = true
    cooldownTriggersOnToggle = false
    cooldownTriggersOnPvp = true
    cooldownScope = "PEACE_ONLY"
    blockedDamageTypes = ["minecraft:magic", "minecraft:indirect_magic"]

[admin]
    adminPermissionLevel = 2
    announceAdminActionsToTarget = true
    sendWelcomeMessage = true
    playToggleSounds = true

[nameplate]
    useScoreboardTeams = true
    teamConflictPolicy = "PRESERVE_EXISTING"
    useEmojiPrefixes = true
    combatEmoji = "⚔ "
    peaceEmoji = "☕ "
    useNameplateColors = true
    combatTeamName = "ct_combat"
    peaceTeamName = "ct_peace"
```

### Preset B: 1.19.2 Forge — Hardened PvP & Anti-Cheese Server

```toml
# Place at defaultconfigs/combattoggle-server.toml (1.19.2 Forge)
[server]
    requireBothCombatEnabled = true
    forceCombatWhileTagged = true
    allowToggleWhileTagged = false
    tagVictimOnlyIfInCombat = true
    combatTagSecondsAttacker = 45
    combatTagSecondsVictim = 30
    toggleWarmupSeconds = 5

[cheese]
    combatLogAction = "FREEZE_TAG"
    freezeCooldownOffline = true
    clearTagOnDeath = true
    respawnProtectionSeconds = 10
    taggedBlockedCommands = ["home", "tp", "tpa", "tpaccept", "tpahere", "spawn", "warp", "rtp", "back", "hub", "lobby"]
    taggedBlockEnderTeleport = true
    taggedBlockPortals = true
    taggedBlockElytra = true
    gatePotionsAndHooks = true
    tagOnAttemptedHit = true
    protectPeacePlayersPets = true

[zoning]
    spawnSafeRadius = 64

[feedback]
    useActionBarTimers = true
    notifyVictimOnBlockedPvp = true
```

---

## Java Developer API

Only `com.runecraft.combattoggle.api` (and `...api.events` on 1.20.1 / `...api.event` on 1.19.2) is public and stable. All calls must execute on the **server thread**.

### 1.20.1 Forge API

Querying and mutating via `CombatToggleAPI`:

```java
import com.runecraft.combattoggle.api.CombatToggleAPI;
import com.runecraft.combattoggle.api.ModeChangeOutcome;
import com.runecraft.combattoggle.api.ModeChangeResult;
import com.runecraft.combattoggle.api.TagChangeResult;
import com.runecraft.combattoggle.api.ToggleDirection;

boolean inCombat = CombatToggleAPI.isInCombatMode(player);
boolean tagged   = CombatToggleAPI.isCombatTagged(player);
long    tagMs    = CombatToggleAPI.getCombatTagRemainingMs(player);

// Mode policy vs full source-aware check (includes blockedDamageTypes):
boolean modeOk   = CombatToggleAPI.isModePvpAllowed(attacker, victim);
boolean hitOk    = CombatToggleAPI.isPvpAllowed(attacker, victim, damageSource);

// Check whether a cooldown actually restricts the player's next toggle:
boolean blocked  = CombatToggleAPI.isCooldownBlockingNextToggle(player);
boolean toPeace  = CombatToggleAPI.isCooldownActive(player, ToggleDirection.TO_PEACE);

// Mutate through the service path (fires events, updates teams, syncs client):
ModeChangeResult result = CombatToggleAPI.setCombatMode(player, true);
if (result.outcome() == ModeChangeOutcome.DENIED_COOLDOWN) {
    // result.cooldownRemainingMs() & result.cooldownSource() explain why
}
TagChangeResult tag = CombatToggleAPI.applyCombatTag(player, 20 * 30L);
```

Forge events on **1.20.1**:

| Event | Cancelable | Notes |
|---|---|---|
| `CombatToggleStateChangeEvent` | **Yes** | Fires before **every** real mode change (`PLAYER_TOGGLE`, `ADMIN_SET`, `FORCE_COMBAT_WHILE_TAGGED`, `FORCE_COMBAT_ADMIN_TAG`, `FORCE_COMBAT_ON_LOGIN`, `TAG_EXPIRED_RESTORE`, `INITIAL_ASSIGNMENT`). Carries `getOldCombatState()` and `isNewCombatState()`. |
| `CombatTagAppliedEvent` | No | Fires when a tag deadline moves (`Outcome.APPLIED` or `Outcome.EXTENDED`), carrying `getDurationTicks()` and `getDeadlineTick()`. |
| `CombatTagExpiredEvent` | No | Fires once when a tag elapses (`isDeferred()` is `true` on next-login catch-up after offline expiry). |
| `CombatLoggedOutEvent` | No | Fires on disconnect; `isCombatLog()` is `true` if `getTagRemainingTicks() > 0`. |

```java
@SubscribeEvent
public void onModeChange(CombatToggleStateChangeEvent event) {
    if (event.isNewCombatState() && insideSafeZone(event.getServerPlayer())) {
        event.setCanceled(true); // player is notified and HUD resyncs
    }
}

@SubscribeEvent
public void onCombatLog(CombatLoggedOutEvent event) {
    if (event.isCombatLog()) {
        applyLogoutPenalty(event.getServerPlayer());
    }
}
```

### 1.19.2 Forge API

Querying and mutating via `CombatToggleAPI`:

```java
import com.runecraft.combattoggle.api.ChangeCause;
import com.runecraft.combattoggle.api.CombatMode;
import com.runecraft.combattoggle.api.CombatToggleAPI;

CombatMode mode = CombatToggleAPI.getMode(player);
boolean tagged  = CombatToggleAPI.isTagged(player);
boolean changed = CombatToggleAPI.setMode(player, CombatMode.PEACE, ChangeCause.API);
long remaining  = CombatToggleAPI.applyTag(player, 30, "MyMod"); // set-exact in 1.19.2
```

Forge events on **1.19.2** (`com.runecraft.combattoggle.api.event`):

| Event | Cancelable | Notes |
|---|---|---|
| `CombatModeChangeEvent.Pre` | **Yes** | Fires before mode mutation with `getFrom()`, `getTo()`, and `getCause()` (`ChangeCause`). |
| `CombatModeChangeEvent.Post` | No | Fires after state write, team update, and client sync. |
| `CombatTagEvent` | **Yes** | Fires before PvP tagging (`isAttacker()`, `getOther()`, `getDurationTicks()`, `setDurationTicks(long)`). Setting `<= 0` suppresses the tag. |
| `PvpBlockedEvent` | No | Informational event with `getAttacker()`, `getVictim()`, `getDirectVictim()`, `isIndirect()`, and `getReason()`. |

---

## World upgrade & mod removal

### Upgrading existing worlds to 2.0.0

- **Capability schema v1 → v2 (automatic):**
  - Player Combat/Peace mode and running combat tags carry over.
  - Legacy `0`-tick timestamps migrate to the explicit "never" sentinel (`-1` on 1.20.1, `Long.MIN_VALUE` on 1.19.2), preventing false phantom cooldowns on fresh worlds.
  - Pre-1.2.0 `combat_toggle` persistent-data NBT compounds also migrate automatically (mode kept, incompatible wall-clock millis dropped, compound deleted).
  - Established players on 1.20.1 are marked `initialized = true` and `seen_welcome = true` so `defaultCombatMode` and first-join messages do not retroactively alter existing players.
- **1.20.1 API breaking changes from 1.x:** `ToggleDirection`, `CooldownScope`, and `CooldownSource` moved from `...data` to `...api`; `isPvpAllowed(attacker, victim)` was renamed `isModePvpAllowed` alongside the source-aware `isPvpAllowed(attacker, victim, source)`; `CombatToggleStateChangeEvent` gained `oldCombatState`. Recompilation is required for dependent mods.

### Safely removing Combat Toggle from a world

Because Combat Toggle adds **no custom blocks, items, entities, or worldgen**, removing the JAR from a server or save is non-destructive:
1. Run `/combattoggle resync` after setting `useScoreboardTeams = false` (or delete the `ct_combat` / `ct_peace` teams via `/team remove ct_combat` and `/team remove ct_peace`) before shutting down so scoreboard team entries don't linger in `scoreboard.dat`.
2. On **1.19.2**, if `combatLogAction = KEEP_BODY` is enabled, ensure no active logout stand-in bodies remain (`CombatLogBodyData`) so disconnected players don't lose items held in a stand-in record.
3. On removal, Forge ignores the leftover `combattoggle:state` capability tag on `playerdata/<uuid>.dat` harmlessly (and on 1.19.2, any `combattoggle_regions` saved data becomes inert).
