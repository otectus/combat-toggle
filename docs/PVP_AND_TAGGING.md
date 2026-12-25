# PvP, Tags & Cooldowns

This guide covers how Combat Toggle decides whether PvP damage lands, how combat tags and cooldowns work, and what anti-cheese and zone rules apply on 1.19.2 servers.

---

## Peace vs. Combat mode

Every player has a per-player boolean mode stored on a Forge capability (`combattoggle:state`):

- **Peace mode:** You opt out of PvP. By default, no one can hit you and you cannot hit other players.
- **Combat mode:** You opt in to PvP. You can engage other eligible players.

Your mode persists across logout, death/respawn, dimension travel, and server restarts.

### First-join default

- **1.20.1 Forge:** New players receive `defaultCombatMode` (`false` = Peace by default, `true` = Combat) **once**, tracked by a persisted `initialized` flag. Changing `defaultCombatMode` later does not overwrite existing players' chosen modes.
- **1.19.2 Forge:** New players receive `defaultMode` (`PEACE` by default, or `COMBAT`), tracked by `hasJoinedBefore`. If `resetModeOnJoin = true`, every login resets the player back to `defaultMode`.

---

## PvP protection rules

### Mode matrix (`requireBothCombatEnabled`)

| `requireBothCombatEnabled` | Attacker | Victim | Outcome |
|---|---|---|---|
| `true` *(default)* | Peace | Peace | **Blocked** |
| `true` | Combat | Peace | **Blocked** |
| `true` | Peace | Combat | **Blocked** |
| `true` | Combat | Combat | **Allowed** |
| `false` | Peace | Peace | **Blocked** |
| `false` | Peace | Combat | **Blocked** |
| `false` | Combat | Peace | **Allowed** |
| `false` | Combat | Combat | **Allowed** |

> [!WARNING]
> Setting `requireBothCombatEnabled = false` makes Peace mode **non-protective**: a Combat player can attack a Peace player, and only the attacker's mode is checked.

### Damage-type denylist (`blockedDamageTypes`, 1.20.1)

On **1.20.1**, `blockedDamageTypes` (empty `[]` by default) is checked **before** the mode matrix. Any listed `DamageType` resource location (for example `["minecraft:magic", "minecraft:indirect_magic", "minecraft:trident"]`) is blocked between players even if both are in Combat mode.

### Where enforcement runs

Combat Toggle cancels disallowed PvP at `LivingAttackEvent` (`HIGH` priority), **before** knockback, hurt sound, hurt animation, or the `PLAYER_HURT_ENTITY` advancement trigger can fire. A second check also runs on `LivingHurtEvent` as defence-in-depth in case another mod bypasses `LivingEntity#hurt`.

When a hit is blocked, the attacker gets a throttled chat message (once every 5 seconds):
- **1.20.1:** Separately throttled for mode refusals vs. damage-type refusals, and explicitly tells the attacker if **both** players are in Peace mode (`BOTH_PEACE`).
- **1.19.2:** Optionally notifies the victim too when `notifyVictimOnBlockedPvp = true` (false by default).

### What counts as a player attacker

Both editions trace damage back through:

- **Direct melee hits**
- **Projectiles** (`Projectile#getOwner()` — arrows, tridents, thrown potions, fireballs, etc.)
- **Primed TNT** (`PrimedTnt#getOwner()`)
- **Owned entities** (`OwnableEntity` — tamed wolves and modded summons implementing `OwnableEntity`)

#### Attribution across logout and indirect damage (1.20.1)

On **1.20.1**, `DamageAttribution` follows up to **8** ownership links with cycle detection and stamps player-launched `Projectile` and `PrimedTnt` entities at spawn (`EntityJoinLevelEvent`) with the owner's UUID and Combat mode:

| Situation on 1.20.1 | Behaviour |
|---|---|
| Owner online (even in another dimension) | Owner's **live** mode decides; tag and PvP cooldown apply normally. |
| Owner disconnected, spawn snapshot present | Owner's **snapshot mode** at launch/ignition decides. No tag, cooldown, or force-combat applies to the offline player. |
| Owner disconnected, no snapshot (pre-2.0.0 entity) | Treated as **Peace** (fail-closed; hit blocked). |
| Forge `FakePlayer` (machines, Create deployers, automation) | Unattributed; Combat Toggle does not block it. |
| Vanilla snow golems, area-effect clouds, lingering potions | **Not attributable** in 1.20.1 (vanilla `SnowGolem` does not implement `OwnableEntity`, and clouds/chained effects lose owner info). |

#### Anti-cheese damage gates (1.19.2)

On **1.19.2**, Combat Toggle adds dedicated non-damage and indirect-explosion gates under `[cheese]`:

- **Harmful splash & lingering potions** (`gatePotionsAndHooks = true`): Harmful `ThrownPotion` impacts are cancelled and discarded if *any* player in the `4×2×4` splash radius may not be attacked by the thrower; harmful effects from `AreaEffectCloud` within 8 blocks are denied per victim when the cloud's owner may not attack them.
- **Fishing hooks** (`gatePotionsAndHooks = true`): `FishingHook` impacts on a protected player (or their protected pet/mount) are cancelled and discarded so Peace players cannot be pulled off cliffs.
- **Explosions (`ExplosionGate`)**: Tracks player interactions within the last 40 ticks (2 seconds) and 12 blocks for **End Crystals** (punched/shot), **TNT Minecarts** (punched/shot/interacted), **Respawn Anchors** (charged in non-Nether dimensions), and **Beds** (used in dimensions where beds explode), plus vanilla `Explosion#getSourceMob()`. Removes protected players (and their pets/mounts) from `ExplosionEvent.Detonate` before damage or knockback is computed. Setting `blockUnattributedExplosionsNearPeace = true` (false by default) also shields Peace players from unattributed blasts like creepers.
- **Pets and mounts** (`protectPeacePlayersPets = true`): Hits and explosions targeting an `OwnableEntity` (wolves, cats, parrots, horses, etc.) or any entity being ridden by a player resolve to the online owner/rider and run the same PvP check.

---

## Combat tagging and mode forcing

When an allowed PvP hit occurs, both participants (subject to config rules) are **combat-tagged** for `combatTagSeconds` (default `30` seconds; `0` disables tagging).

- **When tagging triggers:**
  - **1.20.1:** Triggers in `LivingHurtEvent` at `LOWEST` priority **only** when positive damage survives all other mods' event cancellations (a hit completely absorbed by a shield does not tag).
  - **1.19.2:** With `tagOnAttemptedHit = true` (default), tags at `LivingAttackEvent` as soon as an allowed attack is attempted, preventing shield-blockers from fighting untagged. Also supports separate `combatTagSecondsAttacker` and `combatTagSecondsVictim` (`-1` inherits `combatTagSeconds`), and `tagVictimOnlyIfInCombat = true` so when `requireBothCombatEnabled = false`, attacking an unwilling Peace victim does not tag, force-flip, or cooldown-penalize them.
- **Duration rules:**
  - PvP tags use an **absolute deadline** (`now + duration`), never stacking additively. If a player already has 25 seconds left and a 10-second tag is applied, the deadline does not move.
  - On **1.20.1**, `/combattoggle tag <player> [seconds]` also uses this extend-only rule and reports `UNCHANGED` if the existing tag is longer. On **1.19.2**, `/combattoggle tag` is **set-exact** in both directions.
- **Forcing Combat mode & allow-toggle precedence:**
  - With `forceCombatWhileTagged = true` (default), becoming tagged switches a player into Combat mode and locks them there until the tag expires (or is cleared).
  - **`forceCombatWhileTagged` overrides `allowToggleWhileTagged`:** If both are `true`, tagged players still **cannot** toggle to Peace. `allowToggleWhileTagged = true` only lets tagged players switch to Peace when `forceCombatWhileTagged = false`.
  - On **1.20.1**, forcing only happens if the player actually holds an active tag (`combatTagSeconds = 0` never forces anyone into Combat).
- **Restoring mode after tag expiry:**
  - **1.20.1 (`restoreModeAfterTag = true` by default):** Remembers the mode held before the *first* force-flip in that tag. When the tag elapses naturally, the player returns to that mode — **unless** the player or an admin deliberately switched modes during the tag. Restoring fires `CombatToggleStateChangeEvent` (`TAG_EXPIRED_RESTORE`) and can be cancelled by another mod.
  - **1.19.2 (`revertModeOnTagExpiry = false` by default):** When enabled, restores the player's pre-tag mode when the tag expires naturally while online.
  - Administratively clearing a tag via `/combattoggle untag` **never** fires an expiry message, `CombatTagExpiredEvent`, or a mode restore.

---

## Cooldowns and timers

### How cooldowns trigger and restrict

By default (`cooldownSeconds = 600` = 10 minutes, `cooldownTriggersOnPvp = true`, `cooldownTriggersOnToggle = false`):

- **Triggering:** A cooldown clock starts on PvP (`last_pvp_tick`) and/or on a mode switch (`last_toggle_tick`), depending on config. The longer remaining cooldown dominates. On **1.19.2**, `cooldownAppliesToVictim = true` lets you optionally turn off PvP cooldowns for victims (`false`).
- **Direction scope:**
  - **1.20.1 (`cooldownScope`):** `PEACE_ONLY` (default — blocks `Combat → Peace`, lets you enter `Combat` freely), `COMBAT_ONLY` (blocks `Peace → Combat`), `BOTH`, or `NONE` (computed, never blocks, never shown unless informational display is enabled).
  - **1.19.2 (`cooldownAppliesToPeaceOnly`):** `true` (default — blocks `Combat → Peace` only) or `false` (blocks both directions).
- **Honest cooldown reporting (1.20.1):** The HUD, `/combattoggle status`, and sync packet check whether your active cooldown actually blocks your **next** switch. Under `PEACE_ONLY`, a Peace player sees *"nothing blocking your next switch"* and no HUD cooldown timer unless they enable `showInformationalCooldown = true`.

### Game time vs. real time

All persisted deadlines and activity ticks use **overworld game time** (`level.getGameTime()`, 20 ticks/second):

- Timers are immune to system clock changes and persist across server restarts.
- **While the server is stopped**, game time pauses — a 10-second tag at shutdown still has 10 seconds left at startup.
- **While the server keeps running and a player disconnects:**
  - **1.20.1:** The server's game clock keeps ticking, so tags and cooldowns continue counting down offline. If a tag elapses while the player is offline, the expiry message, `CombatTagExpiredEvent(deferred=true)`, and any pending `restoreModeAfterTag` run on their next login.
  - **1.19.2:** Controlled by `combatLogAction` (see below); by default (`FREEZE_TAG`), combat tags freeze on logout so offline time does **not** count down. Cooldowns can also freeze offline if `freezeCooldownOffline = true`.
- **No phantom cooldowns:** Schema v2 stores "never happened" as an explicit sentinel (`-1` on 1.20.1; `Long.MIN_VALUE` on 1.19.2) rather than `0`, eliminating the pre-2.0.0 bug where fresh worlds gave new players a 10-minute cooldown at tick `0`. On 1.20.1, timestamps ahead of the clock (from restored backups) are automatically clamped on login/respawn.

---

## 1.19.2 anti-cheese, warm-up & PvP regions

The **1.19.2 Forge** edition includes built-in anti-combat-log, escape restriction, death protection, and zoning systems:

### Combat logging (`combatLogAction`)

| Value | Behaviour when disconnecting while combat-tagged |
|---|---|
| `FREEZE_TAG` *(default)* | Saves remaining tag ticks at logout and restores the full remaining tag at login. |
| `KILL` | Kills the player immediately on logout, dropping their inventory where they stood, and clears the tag. |
| `KEEP_BODY` | Moves the player's inventory into a persistent no-AI stand-in zombie (`<player>'s body`, only killable by players) for the remaining tag (or `combatLogBodyDurationSeconds`). If killed by a player, loot drops and the owner logs back in empty-handed; if it expires or the owner reconnects first, items return intact. |
| `NONE` | Legacy 1.2.0 behaviour: the tag keeps counting down while offline (logs a warning at startup). |

Tagged players still online are notified when someone combat-logs (`announceCombatLog = true`).

### Escape restrictions while tagged

All opt-out under `[cheese]` on 1.19.2:

- **Blocked commands** (`taggedBlockedCommands`, default `["home", "tp", "tpa", "tpaccept", "spawn", "warp", "rtp", "back"]`, matched case-insensitively on the root literal)
- **Ender pearls & chorus fruit** (`taggedBlockEnderTeleport = true`)
- **Nether/End portal dimension travel** (`taggedBlockPortals = true`)
- **Elytra flight** (`taggedBlockElytra = false` — stops fall-flying on server tick)
- **Riptide tridents** (`taggedBlockRiptide = false` — cancels trident right-click; already-active spin attacks are not interrupted)

### Death, respawn protection & toggle warm-up

- **`clearTagOnDeath = true`:** Clears active combat tags on death (not End portal return) so players cannot be spawn-camped while forced into Combat.
- **`respawnProtectionSeconds = 10`:** Grants temporary PvP immunity after respawning from death. Attacking anyone forfeits respawn protection immediately.
- **`toggleWarmupSeconds = 0`:** When `> 0`, requesting a mode switch starts a countdown instead of applying immediately. Taking or dealing real damage cancels the warm-up, as does requesting the opposite mode again or logging out.

### Zoning and cuboid regions

Three layers control where Combat Toggle applies on **1.19.2**, evaluated in order:

1. **`enabledDimensions`** (default `[]` = all dimensions): Outside listed dimension IDs (e.g. `["minecraft:overworld"]`), Combat Toggle does nothing.
2. **Cuboid PvP regions (`/combattoggle region`)**: Per-dimension cuboids stored in world save data, resolved by highest `priority` first:
   - `peace`: Everyone inside is treated as Peace in both directions, and PvP does not apply combat tags inside.
   - `combat`: Everyone inside is treated as Combat regardless of their own toggle.
   - `normal`: Explicitly restores normal per-player rules (allowing a PvP arena inside a `peace` region or `spawnSafeRadius`).
3. **`spawnSafeRadius`** (default `0` = off): Circular horizontal radius around the Overworld shared spawn point where everyone is treated as Peace (overridden by an explicit `normal` or `combat` region).
