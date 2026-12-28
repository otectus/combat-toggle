# PvP, Tags & Cooldowns

This guide covers Combat Toggle `2.1.0`'s single authoritative PvP decision engine, PvP regions
and arenas, groups and friendly fire, pet/mount and indirect-damage protection, combat tagging,
cooldowns, and combat-logging safeguards across **Forge 1.19.2**, **Forge 1.20.1**, and
**NeoForge 1.21.1**.

![Red COMBAT HUD pill paired with chat notification announcing combat readiness](/screenshots/docs/combat-toggle/combat-mode-hud-notice.webp "Switching to COMBAT mode activates mutual-consent PvP and alerts you via the red HUD pill and chat message.")

---

## Peace vs. Combat mode (preferred vs. effective)

Every player has a persisted **preferred mode** stored on the player entity (Forge capability
`combattoggle:state` on 1.19.2/1.20.1; NeoForge `AttachmentType` `combattoggle:combat_toggle_data`
on 1.21.1, schema `v3`):

- **Peace mode:** You opt out of PvP. By default, no one can hit you and you cannot hit other players.
- **Combat mode:** You opt in to PvP. You can engage other eligible players.

Your saved preference persists across logout, death/respawn, dimension travel, and server restarts.

In **2.1.0**, Combat Toggle strictly separates **preferred mode** (what you chose) from **effective
mode** (what applies where you stand right now):
- Walking into a `FORCE_COMBAT` arena or `FORCE_PEACE` safe zone temporarily overrides your
  effective mode without ever overwriting your saved preference.
- Leaving the region restores your saved preference automatically.
- Tags earned purely inside a forced arena (`taggedInArenaOnly = true`) never persistently flip a
  Peace player into global open-world Combat mode.

### First-join default & join reset

- **Forge 1.20.1 & NeoForge 1.21.1:** New players receive `defaultCombatMode` (`false` = Peace,
  `true` = Combat) once via a persisted `initialized` flag. Setting `resetModeOnJoin = true`
  (default `false`) resets saved preference back to `defaultCombatMode` on every login.
- **Forge 1.19.2:** New players receive `defaultMode` (`PEACE` or `COMBAT`) once via
  `hasJoinedBefore`, with the same optional `resetModeOnJoin` toggle (default `false`).

---

## Authoritative PvP precedence (`CombatPolicyEngine`)

Every damage hook, indirect vector gate (potions, clouds, fishing hooks, explosions), pet AI
targeting check, public API query, `/combattoggle status`, `/combattoggle debug`, and HUD sync
evaluates the exact same side-effect-free precedence chain:

| Step | Rule | Outcome |
|---|---|---|
| **1** | Attribution & self-damage | Non-player PvE, unattributed environmental damage, self-damage, and `FakePlayer` automation return `DEFER_TO_VANILLA` (Combat Toggle does not interfere). |
| **2** | Vanilla `pvp=false` & upstream cancellations | Never overridden. If `server.properties` disables PvP or a claim/protection mod cancels the hit, Combat Toggle denies or stays cancelled without applying tags or cooldowns. |
| **3** | Global `blockedDamageTypes` | Always denied between players regardless of mode or arena. |
| **4** | `enabledDimensions` | Outside listed dimensions (when non-empty), Combat Toggle returns `DEFER_TO_VANILLA`. |
| **5** | Hard safe zones (`FORCE_PEACE` regions & `spawnSafeRadius`) | Checked at **attacker**, **launch origin** (for projectiles/TNT/clouds), and **victim**. Blocks in **both directions** (in→out, out→in, indirect) and never applies tags inside. |
| **6** | Arena boundaries, group admission, entry grace & `arenaOnlyWorld` | Under default `allowCrossBorderArenaPvp = false`, a `FORCE_COMBAT` arena forces PvP **only between eligible participants inside the same arena**. Group-restricted arenas reject non-members; debounced entry grace protects newly entered players until expiry or attack. Under `arenaOnlyWorld = true`, open-world PvP outside arenas is denied. |
| **7** | Group friendly fire & `GROUP_CONTROLLED` overlay | Shared non-Combat-Toggle groups block friendly fire when disabled (per-group override or `groupFriendlyFireEnabled = false`). Under opt-in `groupModePolicy = GROUP_CONTROLLED`, a managed group's `PEACE`/`COMBAT` policy overlays effective mode (`PEACE` beats `COMBAT` if multiple groups conflict). |
| **8** | Consent policy (`requireBothCombatEnabled`) | Mutual consent (`true`, default) requires both effective modes to be Combat; asymmetric (`false`) checks only the attacker. |
| **9** | Respawn protection | Protects newly respawned players even against Combat players and inside forced arenas. Forfeited immediately if the protected player attacks anyone. |
| **10** | Authorized engagement commit | Applies tags and cooldowns once per interaction. |

### Consent mode matrix (`requireBothCombatEnabled`)

| `requireBothCombatEnabled` | Attacker | Victim | Outcome |
|---|---|---|---|
| `true` *(default)* | Peace | Peace | **Blocked** (`BOTH_PEACE`) |
| `true` | Combat | Peace | **Blocked** (`VICTIM_PEACE`) |
| `true` | Peace | Combat | **Blocked** (`ATTACKER_PEACE`) |
| `true` | Combat | Combat | **Allowed** |
| `false` | Peace | Peace | **Blocked** (`BOTH_PEACE`) |
| `false` | Peace | Combat | **Blocked** (`ATTACKER_PEACE`) |
| `false` | Combat | Peace | **Allowed** |
| `false` | Combat | Combat | **Allowed** |

> [!WARNING]
> Setting `requireBothCombatEnabled = false` makes Peace mode **non-protective**: a Combat player
> can attack a Peace player. Keep `tagVictimOnlyIfInCombat = true` (default) unless you explicitly
> want Combat attackers to force-flip and cooldown-lock Peace victims.

### Damage-type denylist (`blockedDamageTypes`)

Checked before zone and consent rules on all three platforms (default `[]`):
- **Forge 1.20.1 & NeoForge 1.21.1:** Matches data-driven `DamageType` resource locations (e.g.
  `["minecraft:magic", "minecraft:indirect_magic", "minecraft:trident"]`). Validated and cached at
  config load.
- **Forge 1.19.2:** Matches `DamageSource#getMsgId()` strings (e.g. `["thorns", "indirectMagic"]`)
  because Minecraft 1.19.2 predates data-driven `DamageType` registries.

---

## Where enforcement runs & attacker attribution

### Event hooks

- **Forge 1.20.1 & Forge 1.19.2:**
  - Primary refusal at `LivingAttackEvent` (`HIGH`, skipping already-cancelled hits) — stops the
    attack before knockback, hurt sound, hurt animation, or `PLAYER_HURT_ENTITY` advancements.
  - Authorized attempt hook at `LivingAttackEvent` (`LOWEST`, non-cancelled only) — forfeits the
    attacker's respawn protection / arena entry grace and applies attempt-time tags when
    `tagOnAttemptedHit = true` (so shield-blocked authorized hits tag without ever tagging hits
    cancelled by a claim mod).
  - Final commit & defense-in-depth at `LivingHurtEvent` (`LOWEST`, non-cancelled, positive damage).
- **NeoForge 1.21.1:**
  - Primary refusal at `LivingIncomingDamageEvent` (`HIGH`).
  - Authorized attempt hook at `LivingIncomingDamageEvent` (`LOWEST`, non-cancelled, positive amount).
  - Defense-in-depth zeroing at `LivingDamageEvent.Pre` (`LOWEST`).
  - Final commit (tags, cooldowns, warm-up cancel) at `LivingDamageEvent.Post` (`LOWEST`, positive final damage).

### Attacker, pet & indirect-damage attribution (all 3 platforms)

`DamageAttribution` performs cycle-safe, depth-bounded (up to 8 hops) ownership walks with zero
chunk loads, explicitly excludes Forge/NeoForge `FakePlayer` automation, and stamps delayed
carriers (`Projectile`, `PrimedTnt`, `AreaEffectCloud`) at spawn with **owner UUID, preferred
mode, and launch-origin coordinates** so cross-border shots and mid-flight disconnects remain
decidable:

| Vector | How 2.1.0 handles it |
|---|---|
| Direct melee, bows, crossbows, tridents, fireballs | Attributed to shooter; launch coordinates enforce arena/safe-zone boundaries even if the shooter moves or disconnects mid-flight. |
| **Harmful splash & lingering potions, area-effect clouds** | When `gatePotionsAndHooks = true` (default), harmful `ThrownPotion` impacts are cancelled if any player in the `4×2×4` splash box is protected; harmful `AreaEffectCloud` effects within 8 blocks are denied per victim via `MobEffectEvent.Applicable`. |
| **Fishing hooks** | When `gatePotionsAndHooks = true`, `FishingHook` impacts on a protected player (or their protected pet/mount) are cancelled and discarded so Peace players cannot be yanked off ledges. |
| **Explosions (TNT, End Crystals, TNT Minecarts, Respawn Anchors, Beds)** | Tracks recent player interactions (last 40 ticks / 2 seconds within 12 blocks) and removes protected players and their pets/mounts from `ExplosionEvent.Detonate` before damage or knockback applies. Optional `blockUnattributedExplosionsNearPeace = true` also shields Peace players from unattributed blasts (creepers, mining). |
| **Pets, mounts & modded summons** | When `protectPeacePlayersPets = true` (default), hits and explosions targeting tamed pets (`OwnableEntity`), tamed horses (`AbstractHorse#getOwnerUUID()`, including the 1.19.2 fix), ridden mounts, and supported modded summons (**Ars Nouveau**, **Iron's Spells 'n Spellbooks**, **Villager Recruits**) resolve to the owner/rider. When `protectOfflineOwnersPets = true` (default), pets of offline owners fail closed as protected. |
| **Pet AI targeting & retaliation** | When `suppressPetPvpTargeting = true` (default), `LivingChangeTargetEvent` prevents player-owned pets/summons from acquiring or retaining hostile targets against protected players or their pets and clears neutral-mob anger (`NeutralMob#stopBeingAngry()`), while leaving normal PvE completely unaffected. |

> [!IMPORTANT]
> **Deliberately out of scope:** Vanilla `SnowGolem` (does not store a creator UUID), environmental
> terrain griefing (placing lava, flint & steel, cactus, dripstone, anvil traps, suffocation), and
> third-party mods that call `setHealth()` directly while bypassing loader damage events. Pair with
> a land-claims mod if you need terrain/grief protection.

---

## PvP regions, arenas & spawn safety

Three spatial layers work together on all three platforms:

1. **`enabledDimensions`** (default `[]` = active everywhere): Restricts Combat Toggle to listed
   dimension IDs (e.g. `["minecraft:overworld"]`).
2. **Named cuboid regions (`/combattoggle region ...`)**: Persisted per-dimension in world save
   data (`combattoggle_regions.dat`) and backed by a `64×64` XZ `RegionSpatialIndex` for O(1)
   chunk-load-free lookups:
   - **`FORCE_PEACE` (`peace`)**: Hard safe zone blocking PvP in both directions and never tagging.
   - **`FORCE_COMBAT` (`combat`; also `arena` on 1.19.2)**: Forced PvP arena between eligible
     participants inside the same arena (when `allowCrossBorderArenaPvp = false`, default). Preserves
     saved personal Peace preference on exit.
   - **`OPTIONAL_CONSENT` (`optional`)**: Named arena/sparring zone that supports group admission
     and `arenaOnlyWorld` while still requiring mutual consent.
   - **`NORMAL` (`normal`)**: Carves standard open-world rules out of a lower-priority region or
     `spawnSafeRadius`.
3. **`spawnSafeRadius`** (default `0` = off): Horizontal radius in blocks around Overworld world
   spawn acting as a priority-0 safe zone (carved out by any overlapping region with `priority > 0`).

### Deterministic region overlap order

When regions overlap, resolution never depends on creation order:
1. Higher numeric `priority` (`-1000` to `1000`) wins.
2. On equal priority, safer policy wins: `FORCE_PEACE` > `OPTIONAL_CONSENT` > `NORMAL` > `FORCE_COMBAT`.
3. On equal priority and policy, lexicographical `id` ascending wins.

### Arena extras

- **`arenaOnlyWorld = true`** (default `false`): Denies open-world PvP everywhere outside defined
  `FORCE_COMBAT` or `OPTIONAL_CONSENT` arenas.
- **Entry grace (`arenaEntryGraceSeconds`, `arenaEntryGraceCooldownSeconds`)**: Grants brief PvP
  immunity when entering a `FORCE_COMBAT` arena (forfeited on attacking, debounced against border
  bouncing).
- **Tagged arena exit lock**: Keeps combat-tagged non-exempt players inside an exit-guarded
  `FORCE_COMBAT` arena until the tag expires (configured per region with `exitguard true` on
  1.20.1/1.21.1, or `taggedBlockArenaExit = true` + `exitlock true` on 1.19.2).

---

## Groups, teams & friendly fire

Combat Toggle supports lightweight groups across three providers in configurable order
(`groupProviderOrder`, default `["ct", "ftbteams", "vanilla"]`):

- **`ct`**: Admin-managed persistent groups (`/combattoggle group ...`, stored in `combattoggle_groups.dat`).
- **`ftbteams`**: Optional soft integration with **FTB Teams** party and server teams (single-player
  personal teams are ignored; zero hard dependency).
- **`vanilla`**: Non-Combat-Toggle vanilla `/team` scoreboard teams. Combat Toggle's own visual
  nameplate teams (`ct_combat`, `ct_peace`, and anything in `TeamOwnershipData`) are **strictly
  excluded** and never treated as factions.

Key policies under `[groups]`:
- **`groupFriendlyFireEnabled`** (default `true`): Set `false` to block friendly fire between
  teammates sharing any group. Managed groups can set per-group overrides (`allow`/`deny` on
  1.20.1/1.21.1; `on`/`off` on 1.19.2; or `default`); vanilla teams with `friendlyFire=false`
  always block friendly fire. When a pair shares multiple groups, safety wins (any group denying FF
  blocks it).
- **`groupModePolicy`** (default `INDIVIDUAL_OPT_IN`): Keeps player consent individual. Opting into
  `GROUP_CONTROLLED` lets a managed group's `policyMode` (`INDIVIDUAL`, `COMBAT`, or `PEACE`)
  overlay members' effective mode without erasing saved personal preferences, and discloses changes
  to online members in chat and on the HUD.
- **Group-restricted arenas:** Attach allowed groups to any arena via
  `/combattoggle region group <id> add <groupId>`. Non-members cannot fight inside that arena.

---

## Combat tagging and mode forcing

When an allowed PvP engagement occurs, participants receive a **combat tag** (`combatTagSeconds`,
default `30`s; `0` disables tagging; optional per-side `combatTagSecondsAttacker` and
`combatTagSecondsVictim`, where `-1` inherits `combatTagSeconds`):

- **Trigger timing:**
  - With `tagOnAttemptedHit = false` (default on 1.20.1 & 1.21.1), tagging commits on positive
    surviving damage (`LivingHurtEvent` / `LivingDamageEvent.Post` at `LOWEST`).
  - With `tagOnAttemptedHit = true` (default on 1.19.2), tagging also runs at `LOWEST` on the
    authorized attack event so shield-blocked authorized hits still tag, while upstream-cancelled
    hits never tag.
- **Non-cumulative PvP deadlines:** Combat tags set an absolute deadline (`now + duration`) only
  when later than the current deadline.
  - Admin `/combattoggle tag` is **extend-only** on 1.20.1 & 1.21.1 and **set-exact** (can shorten
    or extend) on 1.19.2.
- **Force vs. allow-toggle precedence:** `forceCombatWhileTagged = true` always wins over
  `allowToggleWhileTagged = true` across all platforms. Entering Combat is never blocked by a tag.
  Forced arena engagements (`taggedInArenaOnly = true`) never force-flip a player's saved Peace
  preference.
- **Restoring mode on tag expiry:**
  - **1.20.1 & 1.21.1 (`restoreModeAfterTag = true`):** Returns a force-flipped player to their
    pre-force mode on natural tag expiry unless they or an admin changed mode deliberately while
    tagged (or `/combattoggle untag` was used).
  - **1.19.2 (`revertModeOnTagExpiry = false`):** Optional auto-revert on natural online expiry.

---

## Cooldowns, timers & warm-up

By default (`cooldownSeconds = 600` = 10 min, `cooldownTriggersOnPvp = true`,
`cooldownTriggersOnToggle = false`, `cooldownAppliesToVictim = true`):

- **Direction scope:**
  - **1.20.1 & 1.21.1 (`cooldownScope`):** `PEACE_ONLY` *(default — blocks `Combat → Peace`)*,
    `COMBAT_ONLY`, `BOTH`, or `NONE`. The HUD and `/status` only show a cooldown when it blocks
    your next toggle (unless client `showInformationalCooldown = true`).
  - **1.19.2 (`cooldownAppliesToPeaceOnly`):** `true` *(default — blocks `Combat → Peace`)* or
    `false` *(blocks both directions)*.
- **Toggle warm-up (`toggleWarmupSeconds`, default `0`):** Delays self-toggles by N seconds; taking
  or dealing damage, disconnecting, or toggling back cancels the pending change.
- **Monotonic overworld game ticks:** All persisted deadlines use overworld `level.getGameTime()`
  (20 ticks/s) across all dimensions — immune to system clock changes, pausing while the server is
  stopped, and storing "never" as an explicit sentinel (no phantom cooldowns on fresh worlds).

---

## Combat logging & escape restrictions

Available on **all three platforms** in `2.1.0` (`[lifecycle]` on 1.20.1/1.21.1; `[cheese]` on 1.19.2):

### Combat logging (`combatLogAction`)

| Value | Default on | Behaviour on tagged disconnect |
|---|---|---|
| `NONE` | Forge 1.20.1 & NeoForge 1.21.1 | Tag continues ticking on overworld game time while offline. |
| `FREEZE_TAG` | Forge 1.19.2 | Saves remaining tag ticks at logout and restores them **once** on login. |
| `KILL` | — | Kills the tagged player on logout (skipped for already dead/dying/spectator players). |
| `KEEP_BODY` | — | Freezes the tag and spawns a persistent no-AI stand-in zombie (`<player>'s body`, killable only by players) holding the player's inventory for the tag window (or `combatLogBodyDurationSeconds`). Skipped when `keepInventory = true` (tag remains frozen), dead/spectator, empty inventory, or duplicate record. Clears custody before dropping items to prevent dupes, merges recovered items safely on login, and discards orphaned bodies on chunk reload. |

Additional lifecycle safeguards:
- **`freezeCooldownOffline`** (default `false`): Also freezes toggle/PvP cooldown remainders while offline.
- **`announceCombatLog`** (default `true`): Notifies other currently tagged players when someone combat-logs.
- **`clearTagOnDeath`** (`false` on 1.20.1/1.21.1; `true` on 1.19.2): Clears combat tags on death (not End portal return).
- **`respawnProtectionSeconds`** (`0` on 1.20.1/1.21.1; `10` on 1.19.2): Post-death PvP immunity; ends early on attacking.
- **Tagged escape restrictions:** Block listed root commands (`taggedBlockedCommands`), ender
  pearls & chorus fruit (`taggedBlockEnderTeleport`), portal dimension travel
  (`taggedBlockPortals`), Elytra flight (`taggedBlockElytra`), and Riptide trident activation
  (`taggedBlockRiptide`, best-effort — already-active spin attacks are not interrupted).
