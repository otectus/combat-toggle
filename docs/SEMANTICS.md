# Combat Toggle — behavioural contract

The exact rules the mod follows, so operators can predict it and integrators can rely on it.
Where a previous version behaved differently, that is called out.

---

## 1. Modes

Every player is in exactly one mode: **Peace** (cannot participate in PvP) or **Combat** (can).
The mode is per-player, persists across logout, death, dimension change, and server restart, and is
stored on a Forge capability attached to the player.

A player who has never joined before is put into `defaultCombatMode` (default: Peace). This is
applied **once**, gated on a persisted `initialized` flag — so a server that later switches the
default to Combat does not convert its existing Peace-mode players.

---

## 2. Who may hit whom

`requireBothCombatEnabled` decides whether PvP is mutual opt-in or attacker-only.

| `requireBothCombatEnabled` | Attacker | Victim | Result |
|---|---|---|---|
| `true` (default) | Peace | Peace | blocked |
| `true` | Combat | Peace | blocked |
| `true` | Peace | Combat | blocked |
| `true` | Combat | Combat | **allowed** |
| `false` | Peace | Peace | blocked |
| `false` | Peace | Combat | blocked |
| `false` | Combat | Peace | **allowed** |
| `false` | Combat | Combat | **allowed** |

With `requireBothCombatEnabled = false`, a Peace-mode player **cannot** opt out of being hit. Only
the attacker's mode matters. Use `true` if Peace mode is meant to be protective.

`blockedDamageTypes` is applied **before** the mode check and blocks the listed damage types between
players regardless of either player's mode.

### 2.1 What counts as an attacker

Damage is traced back to a responsible player through direct hits, projectiles, primed TNT, and
owned entities (tamed wolves, and modded summons implementing `OwnableEntity`), following up to 8
ownership links with cycle detection.

Player-launched projectiles and primed TNT are stamped at spawn with their owner's UUID and mode.
That snapshot is what makes a hit still decidable after its owner disconnects:

| Situation | Behaviour |
|---|---|
| Owner online | Their **live** mode decides. |
| Owner online but the live link is broken (e.g. changed dimension) | Resolved by UUID; live mode decides. |
| Owner disconnected, snapshot present | The snapshot mode decides. No tag, cooldown, or force is applied — they are not there. |
| Owner disconnected, no snapshot (entity predates 2.0.0) | Treated as **Peace**, so the hit is blocked. Fail-closed by design. |
| Forge fake player (machines, automation) | Unattributed; Combat Toggle does not interfere. |
| No player in the chain | Unattributed; Combat Toggle does not interfere. |

**Not covered.** Vanilla `SnowGolem` does not implement `OwnableEntity` and stores no creator UUID,
so snowball damage from a player-built snow golem is unattributable. Area-effect clouds, lingering
potions, and some chained/indirect effects likewise lose their player attribution in vanilla. Prior
changelogs claimed snow golems were covered; they were not, and are not.

### 2.2 Where enforcement runs

* **Refusal** — `LivingAttackEvent` at `HIGH` priority. That is before knockback, the hurt sound,
  the hurt animation, and the `PLAYER_HURT_ENTITY` advancement trigger. Cancelling later would leave
  an attacker able to chain free knockback on a Peace-mode target.
* **Tagging** — `LivingHurtEvent` at `LOWEST` priority, skipping cancelled events and non-positive
  damage. A "PvP interaction" is therefore defined as: **damage from one player to another that
  survived the entire event chain with a positive amount.** A hit fully absorbed by a shield does
  not tag. Before 2.0.0 tagging ran at normal priority, so a mod cancelling the hit afterwards left
  both players tagged and cooled down for damage that never happened.

---

## 3. Combat tagging

A permitted PvP interaction tags **both** players for `combatTagSeconds` (default 30). `0` disables
tagging entirely.

Tag duration is **absolute, not cumulative**. A tag request sets the deadline to
`now + duration` only if that is later than the deadline already running. A 5-second request against
a running 30-second tag therefore changes nothing, and `/combattoggle tag` reports `UNCHANGED`
rather than announcing a duration it did not apply.

| Event | Fires when | Notes |
|---|---|---|
| `CombatTagAppliedEvent` | The deadline moves | Not posted for a request that changes nothing. `getOutcome()` distinguishes a fresh tag from an extension. |
| `CombatTagExpiredEvent` | The tag elapses | Exactly once per tag. |
| `CombatLoggedOutEvent` | Any disconnect | `isCombatLog()` is true if tag time remained. |

**Offline expiry.** If a tag elapses while the player is disconnected, the notification and
`CombatTagExpiredEvent` are delivered on their **next login**, not at the instant it ran out, with
`isDeferred()` returning true. Anything that must act at the real expiry moment for an offline
player has to schedule its own work from `CombatTagAppliedEvent`.

**`/combattoggle untag` does not fire an expiry.** The tag was removed, not elapsed. No chat message
and no `CombatTagExpiredEvent`.

---

## 4. Forcing and restoring

`forceCombatWhileTagged` (default `true`) switches a player to Combat mode when they become tagged.

The force is gated on the player **actually holding a tag at that moment**, not merely on the config
flag. With `combatTagSeconds = 0` nothing is ever tagged, so nothing is ever forced. (Before 2.0.0
the force block ran unconditionally, so this configuration permanently flipped Peace-mode victims
into Combat with no tag to explain it and nothing to undo it.)

### 4.1 Precedence: force beats allow-toggle

`forceCombatWhileTagged` and `allowToggleWhileTagged` contradict each other when both are on. The
rule is defined once and applies identically to players and admins:

| `forceCombatWhileTagged` | `allowToggleWhileTagged` | Tagged player may reach Peace? |
|---|---|---|
| `true` | `false` | No |
| `true` | `true` | **No** — force wins |
| `false` | `false` | No |
| `false` | `true` | Yes |

The contradictory combination is detected at config load and logged with its effective behaviour.

Entering Combat mode is never restricted by the tag guard, under any combination.

### 4.2 After the tag expires

With `restoreModeAfterTag = true` (default), a player who was forced into Combat returns to their
previous mode when the tag elapses.

* The mode held before the **first** force in that tag is what gets restored; a second force during
  the same tag does not overwrite it.
* Any deliberate mode change by the player or an admin during the tag **cancels** the pending
  restore — a choice is not silently undone.
* The restore posts `CombatToggleStateChangeEvent` with reason `TAG_EXPIRED_RESTORE` and can be
  cancelled by another mod.

With `restoreModeAfterTag = false`, the forced Combat mode simply persists after expiry.

---

## 5. Cooldowns

A cooldown starts on the events enabled by `cooldownTriggersOnToggle` (default off) and
`cooldownTriggersOnPvp` (default on), and lasts `cooldownSeconds` (default 600).

**A player who has never triggered either has no cooldown, at any world age.** "Never happened" is a
distinct stored value from "happened at world tick 0". Before 2.0.0 both were `0`, so on a fresh
world every new player carried a full phantom cooldown for the first ten minutes and
`/resetcooldown` wrote the same zero back, unable to clear it.

`cooldownScope` decides which transitions an active cooldown blocks:

| `cooldownScope` | Blocks Combat→Peace | Blocks Peace→Combat |
|---|---|---|
| `PEACE_ONLY` (default) | yes | no |
| `COMBAT_ONLY` | no | yes |
| `BOTH` | yes | yes |
| `NONE` | no | no |

**Only cooldowns that actually restrict you are shown.** The HUD, `/combattoggle status`, and the
sync packet all report the cooldown in the direction of your *next* possible toggle, and stay silent
when it blocks nothing. Under `PEACE_ONLY` a Peace-mode player has no restriction to display, and
under `NONE` nobody ever does. Set the client option `showInformationalCooldown = true` to see the
raw remainder anyway.

**Corrupt timestamps.** A stored tick ahead of the world clock (restored backup, rolled-back world,
edited NBT) is rewound to now and logged, so the remainder stays bounded by the configured duration
instead of becoming a permanent lockout.

---

## 6. Admin actions

All admin subcommands require permission level `adminPermissionLevel` (default 2), read per
invocation so a config reload takes effect without a restart.

`bypass=true` on `/combattoggle set` does exactly two things:

1. Skips the cooldown gate — but only if `allowAdminBypassCooldown` is `true`.
2. Skips the force-combat-while-tagged gate. When it uses this to put a tagged player into Peace, it
   **also clears their combat tag**, atomically. Leaving the tag running would produce a state the
   next hit, respawn, or login would immediately undo.

`bypass=true` does **not** override another mod cancelling `CombatToggleStateChangeEvent`.

Setting a player to the mode they are already in reports `UNCHANGED`: no event, no cooldown, no
nameplate change, and no claim that something happened.

`announceAdminActionsToTarget` (default `true`) controls whether the affected player is told.

---

## 7. Nameplates and scoreboard teams

Vanilla scoreboard team membership is **exclusive** — `Scoreboard#addPlayerToTeam` removes the
player from their current team first. A Combat Toggle nameplate and a factions/minigame/permissions
nameplate cannot both be shown through teams.

`teamConflictPolicy` makes that an explicit choice:

| Value | Behaviour |
|---|---|
| `PRESERVE_EXISTING` (default) | A player already on a team this mod does not own keeps it, and gets no Combat Toggle nameplate. Logged once per player at debug level. |
| `OVERRIDE` | The player is moved onto the Combat Toggle team, evicting them from the other one. |

Set `useScoreboardTeams = false` to leave the scoreboard alone entirely.

Team **ownership** is recorded in world save data. A team that already exists under a configured
name and was not created by this mod is reported and left untouched, rather than being silently
repainted; nameplates are disabled for that session until the collision is resolved. Renaming the
teams in the config cleans up the previous ones, including releasing their members.

Team creation and configuration happen at server start, on config reload, and on
`/combattoggle resync` — not on every login, respawn, and toggle. Appearance is only written when a
value actually differs, because every vanilla team setter broadcasts the whole team to every client.

---

## 8. Lifecycle

| Event | Behaviour |
|---|---|
| **First join** | `defaultCombatMode` applied once; one-off welcome message if `sendWelcomeMessage`. |
| **Death / respawn** | All state carries over. Capability state is copied in `PlayerEvent.Clone` for both death and non-death recreation. |
| **Dimension change** | All state carries over. Timers use the overworld clock regardless of which dimension the player is in. |
| **Logout** | `CombatLoggedOutEvent` posted with the remaining tag; nameplate membership, rate-limit bucket, and tag tracking released. Stored state is untouched. |
| **Login** | Stored ticks repaired if implausible; a running tag re-registers for expiry; a tag that elapsed offline delivers its notification now; nameplate and client state resynchronised. |
| **Server restart** | All state persists. |
| **Config reload** | Snapshot rebuilt on Forge's config thread; teams reconciled and all online players resynchronised on the server thread. |

### 8.1 Game time, not wall clock

All persisted timers are **game ticks** (`level.getGameTime()`), which is monotonic, saved with the
world, and immune to NTP steps or clock edits.

The consequence worth stating plainly: **game time does not advance while the server is stopped.**
A tag with 10 seconds left at shutdown still has 10 seconds left at startup. Time a *player* spends
offline while the *server* keeps running does elapse normally. These are different situations and
they behave differently.

---

## 9. Event cancellation

`CombatToggleStateChangeEvent` is cancellable and is posted before **every** real mode change —
player toggle, admin command, force flip, first-join assignment, and post-expiry restore alike.

When cancelled:

* no state is written, no cooldown starts, no nameplate changes;
* the requesting player is told the change was refused (previously only the admin command explained
  this — a player pressing the keybind just saw nothing happen);
* the client is resynchronised so an optimistic HUD is corrected.

`getOldCombatState()` gives the previous mode directly. Querying `CombatToggleAPI` from inside the
listener also still returns the old value, since the event is posted before the write.

---

## 10. 2.1.0 Behavioural Contract Extensions

Release **2.1.0** supersedes the 2.0.0 scope limitations above with opt-in, server-configurable
capabilities while preserving all 2.0.0 defaults on Forge 1.20.1 upgrades:

* **Single authoritative `CombatPolicyEngine`:** Every damage hook, indirect vector gate
  (splash/lingering potions, area-effect clouds, fishing hooks, end crystals, TNT minecarts,
  respawn anchors, Nether/End beds), pet AI target check, API query, status readout, and HUD sync
  derives from one side-effect-free decision (`ALLOW`, `DENY`, or `DEFER_TO_VANILLA`) with an exact
  `DenialReason`. See [`ARENAS_AND_ADMIN_GUIDE.md`](ARENAS_AND_ADMIN_GUIDE.md) for the full 10-step
  precedence table.
* **Preferred mode vs. effective mode:** Entering a `FORCE_COMBAT` arena or `FORCE_PEACE` safe
  region temporarily supersedes *effective* mode without modifying saved *preferred* mode. Tags
  earned exclusively inside a forced arena (`taggedInArenaOnly=true`) never promote a Peace player
  into global open-world Combat.
* **Cross-border & launch-origin safety:** Projectiles, primed TNT, and lingering clouds capture
  launch coordinates at spawn. Under default `allowCrossBorderArenaPvp=false`, a `FORCE_COMBAT`
  arena authorizes forced fighting only between eligible participants inside the **same** arena.
* **Pet & mount targeting:** `LivingChangeTargetEvent` suppresses unauthorized PvP target
  acquisition and clears stale neutral-mob retaliation (`NeutralMob#stopBeingAngry()`) while
  leaving normal PvE untouched.
* **Offline-player administration & optional client support:** `/combattoggle offline` safely edits
  disconnected players' saved data with `.dat_ct_bak` backup and atomic write; network channels are
  now optional across all three platforms (`IGNORE_SERVER_VERSION` + `acceptMissingOr` on Forge,
  `PayloadRegistrar#optional()` + `hasChannel(...)` on NeoForge 1.21.1).
* **Still out of scope:** Pure environmental griefing (lava/fire/cactus/anvil traps) and custom
  third-party health mutations (`setHealth`) that bypass the loader damage event pipeline.
