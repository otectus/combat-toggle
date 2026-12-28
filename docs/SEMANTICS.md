# Combat Toggle — behavioural contract

The exact rules the mod follows across **Forge 1.20.1** and **NeoForge 1.21.1** (with Forge 1.19.2
sharing the same core `CombatPolicyEngine` precedence), so operators can predict it and integrators
can rely on it.

---

## 1. Modes (preferred vs. effective)

Every player has a persisted **preferred mode**: **Peace** (cannot participate in PvP) or
**Combat** (can). It persists across logout, death, dimension change, and server restart, stored on
a Forge capability (`combattoggle:state`, schema `v3`) on Forge 1.19.2/1.20.1 or a NeoForge
`AttachmentType` (`combattoggle:combat_toggle_data`, schema `v3`) on NeoForge 1.21.1.

A player who has never joined before is put into `defaultCombatMode` (default: Peace) **once**,
gated on a persisted `initialized` flag — so switching the default later never converts existing
Peace players (unless `resetModeOnJoin = true` is explicitly enabled).

In **2.1.0**, **effective mode** is resolved dynamically by `CombatPolicyEngine` from the player's
saved preference, current region/arena, `spawnSafeRadius`, `arenaOnlyWorld`, and optional
`GROUP_CONTROLLED` group overlay. Entering a `FORCE_COMBAT` arena or `FORCE_PEACE` safe zone never
overwrites saved preferred mode.

---

## 2. Who may hit whom

Every damage hook, indirect gate, pet AI target check, API query, status readout, and HUD sync
evaluates the single side-effect-free `CombatPolicyEngine` in strict precedence order:
1. Non-PvP, self-damage, unattributed damage, and `FakePlayer` automation → `DEFER_TO_VANILLA`.
2. Vanilla `server.properties` `pvp=false` and upstream protection/claim cancellations → never overridden.
3. Global `blockedDamageTypes` denylist (blocks listed damage types between players regardless of mode or arena).
4. `enabledDimensions` (inactive dimensions → `DEFER_TO_VANILLA`).
5. Hard safe zones (`FORCE_PEACE` regions and priority-0 `spawnSafeRadius`) at attacker, launch origin, or victim → denied in both directions, no tags applied.
6. Arena rules: under default `allowCrossBorderArenaPvp = false`, `FORCE_COMBAT` forces PvP only between eligible participants inside the **same** arena; group-restricted arenas reject non-members; debounced `arenaEntryGraceSeconds` protects newly entered players; `arenaOnlyWorld = true` denies open-world PvP outside arenas.
7. Shared non-Combat-Toggle group friendly fire (`groupFriendlyFireEnabled` / per-group override / vanilla team `friendlyFire=false`) and optional `GROUP_CONTROLLED` mode overlay (`PEACE` wins over `COMBAT` on conflict).
8. Consent matrix (`requireBothCombatEnabled`):

| `requireBothCombatEnabled` | Effective Attacker | Effective Victim | Result |
|---|---|---|---|
| `true` (default) | Peace | Peace | blocked (`BOTH_PEACE`) |
| `true` | Combat | Peace | blocked (`VICTIM_PEACE`) |
| `true` | Peace | Combat | blocked (`ATTACKER_PEACE`) |
| `true` | Combat | Combat | **allowed** |
| `false` | Peace | Peace | blocked (`BOTH_PEACE`) |
| `false` | Peace | Combat | blocked (`ATTACKER_PEACE`) |
| `false` | Combat | Peace | **allowed** |
| `false` | Combat | Combat | **allowed** |

9. `respawnProtectionSeconds` window (beats even two Combat players and forced arenas; forfeited immediately if the protected player attacks anyone).
10. Authorized engagement commit (tags & cooldowns applied once; forced arena tags set `taggedInArenaOnly=true` so Peace players are never permanently flipped into open-world Combat).

With `requireBothCombatEnabled = false`, a Peace-mode player **cannot** opt out of being hit. Keep
`tagVictimOnlyIfInCombat = true` (default) so unwilling Peace victims are not tagged, forced into
Combat, or given a PvP cooldown.

### 2.1 What counts as an attacker & indirect vectors

`DamageAttribution` traces damage to a responsible player through direct hits, projectiles, primed
TNT, area-effect clouds, owned entities (`OwnableEntity`, `AbstractHorse#getOwnerUUID()` on 1.19.2,
and soft adapters for **Iron's Spells 'n Spellbooks** `IMagicSummon` and **Villager Recruits**
`AbstractRecruitEntity`), following up to 8 ownership links with cycle detection and zero chunk loads.

Player-launched `Projectile`, `PrimedTnt`, and `AreaEffectCloud` entities are stamped at spawn with
their owner's UUID, saved mode, and **launch-origin coordinates** so cross-border arena shots and
mid-flight disconnects remain decidable:

| Situation | Behaviour |
|---|---|
| Owner online (even in another dimension) | Their **live** mode and current/launch location decide. |
| Owner disconnected, spawn snapshot present | The snapshot mode and launch origin decide. No tag, cooldown, or force applies to the offline player. |
| Owner disconnected, no snapshot / owned pet of offline owner | Treated as **Peace** (`protectOfflineOwnersPets = true` protects offline owners' pets fail-closed). |
| Forge / NeoForge `FakePlayer` (machines, automation) | Unattributed (`DEFER_TO_VANILLA`); Combat Toggle does not interfere. |
| No player in the chain | Unattributed (`DEFER_TO_VANILLA`); Combat Toggle does not interfere (unless `blockUnattributedExplosionsNearPeace = true` for explosions). |

**Indirect & pet gates (2.1.0, enabled by default):**
- `gatePotionsAndHooks = true`: Gates harmful splash/lingering `ThrownPotion`, `AreaEffectCloud`
  effects (`MobEffectEvent.Applicable`), and `FishingHook` impacts.
- `ExplosionEvent.Detonate`: Tracks recent player interactions (last 40 ticks within 12 blocks) for
  End Crystals, TNT Minecarts, Respawn Anchors, and Nether/End Beds and removes protected players
  and their pets/mounts from affected entities.
- `protectPeacePlayersPets = true` & `suppressPetPvpTargeting = true`: Protects owned pets, tamed
  mounts, modded summons, and ridden mounts, and prevents unauthorized pet PvP target acquisition
  via `LivingChangeTargetEvent` (clearing neutral-mob anger via `NeutralMob#stopBeingAngry()`) while
  leaving normal PvE untouched.

**Still deliberately out of scope:** Vanilla `SnowGolem` (stores no creator UUID), pure
environmental griefing (lava placement, fire, cactus, dripstone, anvil traps, suffocation), and
third-party mods that call `setHealth()` directly while bypassing loader damage events.

### 2.2 Where enforcement runs

- **Forge 1.20.1 & Forge 1.19.2:**
  - **Refusal:** `LivingAttackEvent` at `HIGH` priority (before knockback, hurt sound, hurt
    animation, and `PLAYER_HURT_ENTITY`).
  - **Authorized attempt:** `LivingAttackEvent` at `LOWEST` (non-cancelled only) — forfeits
    attacker's respawn protection / arena grace and optionally tags when `tagOnAttemptedHit = true`
    (so shield-blocked authorized attacks tag without tagging claim-cancelled hits).
  - **Commit / fallback:** `LivingHurtEvent` at `LOWEST` (non-cancelled, positive damage).
- **NeoForge 1.21.1:**
  - **Refusal:** `LivingIncomingDamageEvent` at `HIGH`.
  - **Authorized attempt:** `LivingIncomingDamageEvent` at `LOWEST` (non-cancelled, positive).
  - **Defense-in-depth:** `LivingDamageEvent.Pre` at `LOWEST`.
  - **Commit:** `LivingDamageEvent.Post` at `LOWEST` (positive final damage).

---

## 3. Combat tagging

A permitted PvP interaction tags eligible participants for `combatTagSeconds` (default `30`s; `0`
disables tagging; optional per-side `combatTagSecondsAttacker` / `combatTagSecondsVictim`).

Tag duration on PvP is **absolute, not cumulative**: the deadline advances to `now + duration` only
if that is later than the running deadline. On Forge 1.20.1 & NeoForge 1.21.1, `/combattoggle tag`
follows the same extend-only rule; on Forge 1.19.2, `/combattoggle tag` is set-exact.

| Event (1.20.1 & 1.21.1) | Fires when | Notes |
|---|---|---|
| `CombatTagAppliedEvent` | The deadline moves | Not posted for a no-op request. `getOutcome()` distinguishes fresh tag vs. extension. |
| `CombatTagExpiredEvent` | The tag elapses | Exactly once per tag. `isDeferred()` is `true` for offline-expiry catch-up on login. |
| `CombatLoggedOutEvent` | Any disconnect | `isCombatLog()` is true if tag ticks remained; fires before `combatLogAction` runs. |

**`/combattoggle untag` does not fire an expiry.** The tag was removed, not elapsed.

---

## 4. Forcing and restoring

`forceCombatWhileTagged` (default `true`) switches a player to Combat mode when they become tagged
(except for `taggedInArenaOnly` tags earned purely inside a `FORCE_COMBAT` arena). Force is gated
on the player actually holding a tag (`combatTagSeconds = 0` never forces anyone).

### 4.1 Precedence: force beats allow-toggle

| `forceCombatWhileTagged` | `allowToggleWhileTagged` | Tagged player may reach Peace? |
|---|---|---|
| `true` | `false` | No |
| `true` | `true` | **No** — force wins |
| `false` | `false` | No |
| `false` | `true` | Yes |

Entering Combat mode is never restricted by the tag guard.

### 4.2 After the tag expires

With `restoreModeAfterTag = true` (default on 1.20.1 & 1.21.1), a force-flipped player returns to
the mode held before the **first** force in that tag when it elapses naturally — unless the player
or an admin deliberately chose a mode while tagged, or `/combattoggle untag` cleared the tag. The
restore posts `CombatToggleStateChangeEvent` (`TAG_EXPIRED_RESTORE`) and is cancellable.

---

## 5. Cooldowns

A cooldown starts on `cooldownTriggersOnToggle` (default `false`) and/or `cooldownTriggersOnPvp`
(default `true`, subject to `cooldownAppliesToVictim = true`), lasting `cooldownSeconds` (default `600`).
"Never happened" is stored as an explicit sentinel (`-1` on 1.20.1/1.21.1; `Long.MIN_VALUE` on
1.19.2), never tick `0`.

`cooldownScope` (1.20.1 & 1.21.1) decides which directions an active cooldown blocks:

| `cooldownScope` | Blocks Combat→Peace | Blocks Peace→Combat |
|---|---|---|
| `PEACE_ONLY` (default) | yes | no |
| `COMBAT_ONLY` | no | yes |
| `BOTH` | yes | yes |
| `NONE` | no | no |

The HUD, `/combattoggle status`, and sync packet report whether the cooldown restricts the player's
*next* toggle; set client `showInformationalCooldown = true` to display non-blocking cooldowns too.
Corrupt future timestamps from rolled-back backups are automatically clamped on login/respawn.

---

## 6. Access control & admin actions

- **Self-toggle access (`toggleAccessPolicy`):** `SELF_SERVICE` (default), `PERMISSION_GATED`, or
  `ADMIN_ONLY`, enforced identically across `/ct`, `/combat`, `/peace`, `/combattoggle toggle|combat|peace`,
  the <kbd>V</kbd> keybind packet, and `CombatToggleAPI.requestPlayerToggle`.
- **Granular `PermissionAPI` nodes:** 18 boolean nodes with `adminPermissionLevel` (default `2`) OP
  fallback, checked inside every command handler.
- **Bypass separation:** `bypass=true` on `/combattoggle set` (or group bulk set) requires
  `combattoggle.admin.bypass` separately from `combattoggle.admin.set`. When permitted:
  1. Skips the cooldown gate if `allowAdminBypassCooldown = true`.
  2. Skips the tagged-player gate if `allowAdminBypassTag = true` — and when putting a tagged player
     into Peace under `forceCombatWhileTagged`, atomically clears their tag so login/respawn/hits
     cannot undo the change.
  3. Never overrides another mod cancelling `CombatToggleStateChangeEvent`.
- Setting a player to the mode they already hold reports `UNCHANGED` (no event, no cooldown, no
  team churn).
- `/combattoggle offline <name> get|combat|peace|resetcooldown|untag` edits offline playerdata files
  with `.dat_ct_bak` backup and atomic write, refusing if the player is online.

---

## 7. Nameplates and scoreboard teams

Vanilla scoreboard team membership is exclusive. On all three platforms in `2.1.0`:
- `teamConflictPolicy = PRESERVE_EXISTING` *(default)* tracks owned teams in `TeamOwnershipData`
  (`combattoggle_teams.dat`) and never evicts players from foreign vanilla `/team` or third-party
  mod teams.
- `OVERRIDE` (1.20.1 & 1.21.1) / `OVERRIDE_WITH_WARNING` (1.19.2) moves players onto Combat
  Toggle's team.
- Combat Toggle's visual teams are **strictly excluded** from `GroupService` friendly-fire and
  arena-admission checks.
- Teams are styled only at server start, config reload, and `/combattoggle resync`, dirty-checked
  before calling setters, and cleaned up automatically when renamed or disabled.

---

## 8. Lifecycle & combat logging

| Event | Behaviour |
|---|---|
| **First join** | `defaultCombatMode` applied once; one-off welcome message if `sendWelcomeMessage`. |
| **Death / respawn** | Preferred mode and cooldowns carry over (`PlayerEvent.Clone`). Tag clears on death if `clearTagOnDeath = true`; `respawnProtectionSeconds > 0` grants post-death immunity (forfeited on attacking). |
| **Dimension change** | All state carries over; arena exit-guard anchor resets; timers use the unified overworld clock. |
| **Logout** | `CombatLoggedOutEvent` posted first; then `freezeCooldownOffline` and `combatLogAction` (`NONE`, `FREEZE_TAG`, `KILL`, `KEEP_BODY`) run; transient warm-ups, arena grace, and rate-limit buckets clear. |
| **Login** | Timestamps repaired; pending `KEEP_BODY` settled safely; frozen tags/cooldowns thawed once; running tags re-registered; offline-elapsed tags deliver deferred notifications; region state, nameplates, and optional client sync refresh. |
| **Server restart** | Player state, regions (`combattoggle_regions.dat`), groups (`combattoggle_groups.dat`), team ownership (`combattoggle_teams.dat`), and body records (`combattoggle_bodies.dat`) persist. |
| **Config reload** | Atomic validated snapshot rebuild retaining last-known-good on failure; teams reconciled, regions re-evaluated, and all online players resynced on the server thread. |

### 8.1 Game time, not wall clock

All persisted timers use overworld **game ticks** (`level.getGameTime()`), monotonic and immune to
NTP/clock edits. Game time pauses while the server is stopped; while the server stays running,
offline tag countdown depends on `combatLogAction` (`NONE` counts down; `FREEZE_TAG` / `KEEP_BODY`
pauses).

---

## 9. Event cancellation

`CombatToggleStateChangeEvent` (`@Cancelable` on Forge 1.20.1; `ICancellableEvent` on NeoForge
1.21.1) fires before **every** real mode write (`PLAYER_TOGGLE`, `ADMIN_SET`,
`FORCE_COMBAT_WHILE_TAGGED`, `FORCE_COMBAT_ADMIN_TAG`, `FORCE_COMBAT_ON_LOGIN`,
`TAG_EXPIRED_RESTORE`, `INITIAL_ASSIGNMENT`, `WARMUP_COMMIT`, `JOIN_RESET`, `GROUP_BULK_SET`).
When cancelled, no state changes, no cooldown starts, no nameplate mutates, the player is informed,
and the client is resynced.
