# Changelog

## 2.1.0

**PvP Policy, Arenas, Groups, Optional Client Support, and Server Administration.**

A major server-first upgrade bringing full parity across **Forge 1.20.1**, **Forge 1.19.2**, and a
new **NeoForge 1.21.1** parity build while keeping Combat Toggle a lightweight, standalone
mutual-consent PvP utility.

**Upgrade compatibility:** Every 2.0.0 config key and default on Forge 1.20.1 is preserved verbatim
(`tagOnAttemptedHit=false`, `combatLogAction=NONE`, `clearTagOnDeath=false`,
`restoreModeAfterTag=true`). Capability schema v2 → v3 migrates automatically and losslessly.
Network protocol bumped v4 → v5 and is now **optional** (`IGNORE_SERVER_VERSION` +
`acceptMissingOr`): vanilla and unmodded clients can now join 1.20.1 servers freely, while older
2.0.0 modded clients receive a clean version-mismatch refusal.

### P0 — Single authoritative combat decision & enforcement
- **Unified `CombatPolicyEngine`:** One pure, side-effect-free server-side evaluator drives damage
  hooks, indirect gates, pet targeting, public API queries, `/status`, `/debug`, and HUD sync.
- **Documented precedence:** Vanilla `pvp=false` and upstream claim/protection cancellations are
  never overridden; global `blockedDamageTypes`, `enabledDimensions`, hard safe zones (`FORCE_PEACE`
  and `spawnSafeRadius` in both directions), same-arena boundary enforcement, group friendly fire,
  mutual/asymmetric consent, and respawn protection evaluate in strict deterministic order.
- **Preferred vs. effective mode separation:** Entering a forced arena or safe zone never overwrites
  a player's saved preference; forced arena tags (`taggedInArenaOnly`) never persistently flip a
  Peace player into global Combat.
- **Attempt-time tagging hook ordering:** Optional `tagOnAttemptedHit` now runs at `LivingAttackEvent`
  `LOWEST` (skipping cancelled events) so shield-blocked authorized hits tag without ever tagging
  third-party-cancelled attacks.

### P1 — PvP regions and arenas
- **Durable per-dimension cuboids** (`NORMAL`, `FORCE_PEACE`, `FORCE_COMBAT`, `OPTIONAL_CONSENT`,
  plus opt-in `arenaOnlyWorld` preset) with stable slug IDs, editable display names, optional group
  admission, and optional tagged arena exit lock.
- **Spatial index (`RegionSpatialIndex`):** 64×64 XZ buckets plus unexpanded large-region storage;
  benchmark on 1,005 regions (including five 10,000×10,000 regions) improved lookup from 2,592 ns to
  110 ns (23.5× faster) with zero hot-path allocations or chunk loads.
- **Deterministic overlap precedence:** `priority DESC` → `FORCE_PEACE > OPTIONAL_CONSENT > NORMAL > FORCE_COMBAT`
  → `id ASC`, with overlap ambiguity warnings at creation.
- **Vanilla-client region commands:** `/combattoggle region pos1|pos2|create|add|edit|rename|group|remove|list|info|here`
  with tab completion, paginated listings, effective-policy preview, enter/leave notices, and
  debounced `arenaEntryGraceSeconds`.

### P1 — Admin-only controls & granular permissions
- **Unified toggle access policy:** `toggleAccessPolicy` (`SELF_SERVICE`, `PERMISSION_GATED`,
  `ADMIN_ONLY`) enforced uniformly across `/ct`, `/combat`, `/peace`, `/combattoggle toggle|combat|peace`,
  keybind packets, and player-scoped API calls.
- **Granular `PermissionAPI` nodes** (with configurable `adminPermissionLevel` OP fallback),
  separating `combattoggle.admin.bypass` from `combattoggle.admin.set`, re-checked inside handlers.
- **Operator tools:** Selector-aware bulk mutations, structured audit logging, `/combattoggle list`,
  `/combattoggle reload` (atomic snapshot validation retaining last-known-good on error), and safe
  atomic `/combattoggle offline <name> get|combat|peace|resetcooldown|untag`.

### P1 — Groups, teams, and friendly fire
- **Multi-provider group layer:** Admin-managed groups (`/combattoggle group ...`), optional soft
  **FTB Teams** adapter (party & server teams, zero hard dependency), and vanilla scoreboard teams.
- **Visual team exclusion:** Combat Toggle's own nameplate teams (`ct_combat`/`ct_peace` and
  `TeamOwnershipData` entries) are strictly excluded from group identity and foreign teams remain
  preserved under default `PRESERVE_EXISTING`.
- **Friendly fire & opt-in group policy:** Configurable `groupFriendlyFireEnabled`, per-group
  overrides, arena group admission, and explicit opt-in `groupModePolicy = GROUP_CONTROLLED` with
  player disclosure.

### P0/P1 — Indirect vectors, pets/mounts & anti-exploit hardening
- **Pet AI targeting suppression:** `LivingChangeTargetEvent` suppresses unauthorized PvP target
  acquisition and clears stale neutral-mob retaliation (`NeutralMob#stopBeingAngry()`) while leaving
  normal PvE untouched.
- **Pets, mounts & modded summons:** Protects `OwnableEntity` pets, ridden mounts, offline owners'
  pets (`protectOfflineOwnersPets=true`), and soft-detected **Iron's Spells 'n Spellbooks**
  (`IMagicSummon`) and **Villager Recruits** (`AbstractRecruitEntity`) companions.
- **Launch-origin snapshots & indirect gates:** Snapshots launch coordinates on projectiles, primed
  TNT, and area-effect clouds for cross-border enforcement; gates splash/lingering potions, fishing
  hooks, end crystals, TNT minecarts, respawn anchors, and Nether/End beds.

### P0 — Combat logging & lifecycle safety
- Brought `combatLogAction` (`NONE`, `FREEZE_TAG`, `KILL`, `KEEP_BODY`), `freezeCooldownOffline`,
  `respawnProtectionSeconds`, `toggleWarmupSeconds`, and tagged escape restrictions to Forge 1.20.1
  with hardened `KEEP_BODY` invariants (skips `keepInventory=true`, dead/spectator, and duplicate
  records; clears custody before dropping; safely merges recovered inventory; discards orphaned bodies).

### P2 — UX, optional client support, API & translations
- **Optional client installation on 1.20.1:** Vanilla clients now connect freely and receive
  action-bar/bossbar/title feedback and `/ct`, `/combat`, `/peace` commands; optional client-mod
  notice (`clientModNotice`) informs vanilla players privately when enabled.
- **Truthful HUD:** Renders effective mode (never a Peace badge inside a forced Combat arena),
  region/group/lock sublines, saved preference when overridden, and tag/cooldown/warm-up/grace timers.
- **Extended public API:** Retained 2.0.0 compatibility while adding `evaluatePvp`, `evaluateDamage`,
  `isEffectivelyInCombat`, `getEffectiveMode`, `canSelfToggle`, `requestPlayerToggle`, `getRegionAt`,
  `listRegions`, `getPlayerGroups`, `hasClientMod`, `isRespawnProtected`, plus `PvpBlockedEvent`,
  `CombatRegionChangedEvent`, `CombatGroupPolicyChangedEvent`, and `CombatPolicyReloadedEvent`.
- **6 verified locales:** `en_us`, `de_de`, `fr_fr`, `pt_br`, `ru_ru`, `zh_cn` (209 keys each with
  enforced key and placeholder parity).

### P3 — Testing & NeoForge 1.21.1 parity
- Expanded Forge 1.20.1 suite to **125 JUnit tests** + **11 Forge GameTests** (`runGameTestServer`).
- Upgraded Forge 1.19.2 to full 2.1.0 parity (**115 JUnit tests** + **18 Forge GameTests**,
  including the 1.19.2 `AbstractHorse#getOwnerUUID()` pet protection fix).
- Added **NeoForge 1.21.1** (`21.1.248+`, Java 21) parity build (**110 JUnit tests** + **11 NeoForge
  GameTests**).

## 2.0.0

A correctness and release-integrity release, working from the repository audit of `15212c8`.

**Breaking.** Network protocol v3 → v4 (1.x clients are refused at handshake). Capability schema
v1 → v2, migrated automatically. Three enums moved out of the internal `data` package into `api`,
and `CombatToggleStateChangeEvent` gained an old-state accessor — integrations must be recompiled.
See [README § Upgrading](README.md#upgrading-from-1x) for the full migration, and
[`docs/SEMANTICS.md`](docs/SEMANTICS.md) for the behavioural contract this release pins down.

### Release-blocking fixes

- **A fresh clone was not buildable.** `.gitignore` excluded `gradle/wrapper/gradle-wrapper.jar`,
  which both wrapper scripts put on the bootstrap classpath, so `./gradlew build` failed with
  `ClassNotFoundException: GradleWrapperMain` before Gradle started — and CI ran that exact command.
  The wrapper JAR is now committed, extracted from the official Gradle 8.1.1 distribution with its
  checksum recorded in [`docs/BUILDING.md`](docs/BUILDING.md), and CI validates it against Gradle's
  published list. `.gitattributes` pins the script line endings that break the wrapper if rewritten.

- **New players carried a phantom cooldown.** Activity timestamps defaulted to `0`, which resolved
  as "activity at world tick 0" rather than "never". With the default 600-second cooldown, every
  player on a fresh world was blocked from returning to Peace mode for the first ten minutes, and
  `/resetcooldown` wrote the same zero back so it could not clear it either. "Never" is now an
  explicit sentinel, migrated from the legacy zeros on load.

- **Extending a combat tag fired an early expiry.** A tag applied at tick 100 and extended at tick
  500 moved the authoritative deadline but left the tracker's cached one behind. At the *original*
  deadline the mod announced expiry, posted `CombatTagExpiredEvent`, and stopped tracking the
  player — while the capability still said "tagged" and kept refusing their toggles. Every deadline
  advance now updates the tracker, and the sweep re-reads authoritative state before acting on a
  cached deadline, so a stale entry repairs itself.

- **Delayed damage could crash the server or bypass enforcement.** `PrimedTnt` holds a hard
  reference to its igniter, so a player disconnecting during the fuse left a detached `ServerPlayer`
  in the damage source — and the strict capability getter throws on an invalidated capability. In
  the opposite direction, `Projectile#getOwner()` returns null once its owner is gone, so an arrow
  fired at a Peace-mode player landed unimpeded if the shooter logged out mid-flight. Ownership is
  now resolved by a depth-bounded, cycle-safe resolver that never trusts an entity the player list
  does not confirm, and player-launched projectiles and TNT are stamped at spawn with their owner's
  UUID and mode so the hit stays decidable afterwards. An offline owner with no snapshot is treated
  as Peace, which refuses the hit.

- **Force-combat applied with no tag to justify it.** The force block ran unconditionally after the
  tag call returned early. With `combatTagSeconds = 0` — tagging switched off entirely — an allowed
  hit permanently flipped a Peace-mode victim into Combat, with nothing to explain it and nothing to
  undo it. The force is now gated on the player actually holding a tag at that instant.

### Correctness and compatibility

- **Third-party scoreboard teams are preserved.** Vanilla team membership is exclusive:
  `addPlayerToTeam` removes the player from their current team first, so the previous "remove from
  CT teams only" guard preserved nothing and the unconditional add that followed evicted players
  from factions, minigame, and permission teams. New `teamConflictPolicy` makes this an explicit
  choice (`PRESERVE_EXISTING` by default, `OVERRIDE` opt-in). Team ownership is tracked in world save
  data, so a pre-existing team under a configured name is reported rather than repainted, and
  renaming the teams cleans up the old ones instead of orphaning them and their members.

- **Team packet churn removed.** Team creation and configuration ran on every login, respawn,
  toggle, and admin command, calling four setters per team — and every vanilla team setter broadcasts
  the whole team to every client whether or not the value changed. Configuration now happens at
  server start, config reload, and `/resync` only; membership updates are idempotent and skip
  entirely when the player is already on the right team; appearance is written only when it differs.

- **All state changes go through one service.** `CombatToggleStateChangeEvent` documented itself as
  firing before every mode change, but the login force and admin `/tag` force called `setEnabled`
  directly. Every mutation now runs through `CombatStateService`, which posts the event, writes the
  state, updates the nameplate, messages the player, and syncs the client as one operation, and
  returns a structured outcome so commands, packets, and the API translate the same result the same
  way. Setting a player to the mode they are already in is now `UNCHANGED`: no event, no cooldown, no
  team churn, and no claim that something happened.

- **Tagging reflects the final event outcome.** Tag, cooldown, and force logic ran at normal priority
  on `LivingHurtEvent`, so a mod cancelling the hit at a lower priority left both players tagged and
  cooled down for damage that never occurred. Tagging now runs at `LOWEST` and skips cancelled or
  non-positive events, which also makes "a PvP interaction" a statement that can be checked: damage
  that survived the whole chain with a positive amount. Primary refusal stays at `LivingAttackEvent`
  at `HIGH`, before knockback and the advancement trigger.

- **The `LivingHurtEvent` velocity reset was removed.** It zeroed whatever motion the player already
  had, and for a normal `hurt()` call vanilla applies knockback *after* `actuallyHurt`, so it could
  not undo the knockback it was supposedly there to catch.

- **Force / allow-toggle precedence is defined.** `forceCombatWhileTagged` and
  `allowToggleWhileTagged` contradicted each other, and player and admin paths resolved it
  differently. Force now wins, identically for both, and the contradictory combination is detected at
  config load and logged with its effective behaviour.

- **Forced modes can be restored.** New `restoreModeAfterTag` (default on) returns a force-flipped
  player to their previous mode at expiry, unless they or an admin deliberately chose a mode during
  the tag. The restore posts `CombatToggleStateChangeEvent` with the new `TAG_EXPIRED_RESTORE`
  reason and can be cancelled.

- **Capability invalidation.** The attached provider never invalidated its `LazyOptional`, contrary
  to Forge's requirement for non-owned providers. It now does — and re-arms the handle, because
  `reviveCaps()` only flips a validity flag and does not restore a provider's `LazyOptional`, so a
  permanently dead handle would have made the death-clone copy a silent no-op and wiped every
  player's state on death.

- **Runtime compatibility claims narrowed.** `mods.toml` accepted any Forge 47.3.0+ and any Minecraft
  from 1.20.1 up to 1.21 — promises a 1.20.1 artifact has not established. Minecraft is now pinned to
  exactly `[1.20.1]` and Forge capped below major 48. A `javaVersion` feature requirement makes an
  unsupported JVM fail with a clear loader message.

### Client and network

- **Cooldown indicators are honest.** The sync packet sent the longest raw remainder and the HUD
  always drew it, so under `PEACE_ONLY` a Peace-mode player saw a countdown that restricted nothing
  and under `NONE` everyone did. The server now sends whether the cooldown blocks that player's next
  toggle, and the HUD shows it only when it does. New client option `showInformationalCooldown`
  restores the raw display for those who want it.

- **Queued keypresses no longer fire.** The tick handler returned early while a screen was open
  without draining pending clicks, so a <kbd>V</kbd> typed into chat or an inventory was consumed
  when the screen closed and toggled the player's mode. Clicks are now drained and discarded, and at
  most one request is sent per tick.

- **Double packet scheduling removed.** Both handlers called `enqueueWork` inside a
  `consumerMainThread` registration, which already schedules and marks the packet handled — costing a
  tick of latency and obscuring the threading guarantees.

- **Flood amplification fixed.** Every rate-limited request triggered a full state resync, so a
  modified client could turn one-byte requests into continuous outbound traffic. A bounded token
  bucket now caps the *response*: a burst gets a couple of corrective syncs, then silence, with one
  log line if the rate is beyond what a keybind can produce.

- **HUD state is initialised before it is drawn.** The overlay painted a confident PEACE badge during
  the login window before the first sync — wrong for anyone who logs in in Combat mode. It now stays
  hidden until the server has spoken.

- **HUD is localised and cannot be lost off-screen.** The hard-coded `"Tag: "` and `"CD: "` strings
  are translation keys; coordinates are clamped to the screen, so the `-1024..1024` offset range can
  no longer place the badge somewhere unreachable; timer text is clamped independently of the badge;
  and render state is restored rather than left disabled for later overlays.

- **Timer formatting.** Rounds up, so a restriction still in force never displays `00:00`; gains an
  hours field past an hour; and builds its digits without `String.format`, which is locale-sensitive
  and could produce digits Minecraft's font cannot draw.

### Commands and administration

- Bare `/combattoggle` shows permission-filtered help instead of a Brigadier usage error.
- `/get` reports mode, tag remaining, the *effective* next-toggle cooldown and its source, and
  whether force-combat applies — replacing `Mode=x Tagged=true`.
- `/set`, `/tag`, `/untag`, and `/resetcooldown` report what happened. A no-op says so; a tag request
  shorter than the tag already running no longer announces a duration it did not apply; an extension
  reports the resulting remainder.
- `bypass=true` is defined precisely, and when it puts a tagged player into Peace it clears the tag
  atomically, so the change is not undone by the next hit, respawn, or login.
- New `adminPermissionLevel` replaces the hard-coded OP level 2, read per invocation.
- New `announceAdminActionsToTarget` controls whether affected players are told.
- New `/combattoggle debug <player>` dumps raw state, effective policy, tracker state, team conflict,
  and counters for bug reports.
- `/reload` is deprecated with a message pointing at `/resync`; it never reloaded files.
- A player whose toggle is cancelled by another mod is now told, instead of pressing a key and seeing
  nothing happen.

### Configuration

- `blockedDamageTypes` is parsed and validated once into a `ResourceKey` set at load, replacing a
  per-hit `List.contains` through an `Optional` chain that also built a string. Malformed and
  duplicate entries are reported instead of silently never matching.
- All config reads go through one immutable validated snapshot, so a reload cannot land between two
  reads of the same decision.
- Cross-field validation warns about contradictory or ineffective combinations, always stating the
  *effective* behaviour.
- Team names are validated for length, characters, and distinctness at load.
- On reload, teams are reconciled and all online players resynchronised — on the server thread,
  scheduled from Forge's config thread rather than mutating the world from it.

### New

- **First-join onboarding** (`sendWelcomeMessage`) — a one-off explanation of the player's mode, the
  keybind, and `/combattoggle status`, tracked by a persisted flag.
- **`defaultCombatMode`** — the starting mode for new players, applied once and gated on a persisted
  flag so existing Peace-mode players are never mistaken for new ones.
- **Toggle sounds** (`playToggleSounds`) for accepted and refused switches.
- **Compact HUD** (`compactHud`) — a 19×19 icon-only badge, plus `hudXOffset` and
  `hudOpacityPercent`.
- **Metrics** — counters for allowed/blocked PvP, unattributed and offline-owner damage, tag
  activity, mode changes, cancellations, and dropped requests, via `/combattoggle debug` and
  `CombatToggleAPI.getMetrics()`.
- **API mutation methods** — `setCombatMode`, `forceCombatMode`, `applyCombatTag`, `clearCombatTag`,
  `resetCooldown`, returning structured outcomes and posting the same events as the commands.
- **`isPvpAllowed(attacker, victim, source)`** — the damage-type-aware overload. The old
  mode-only method is renamed `isModePvpAllowed` to stop it reading as more than it checks.

### Testing and release engineering

- **103 unit tests**, from zero. The suite covers the cooldown table (including the phantom-cooldown
  and corrupt-timestamp cases), the full PvP matrix, tag arithmetic, the transition guard across
  every scope and direction, NBT round-trips and 1.2.x migration, and the tag tracker's state machine
  including the early-expiry regression. Decision logic was extracted into a `policy` package with no
  Minecraft imports so it runs without booting Forge.
- **`verifyTranslations`** fails the build on a translation key used but not declared, declared but
  unused, or duplicated.
- **`verifyServerSafety`** fails the build on a client-only import outside the client package.
- **Reproducible builds.** Two clean builds of identical sources produce a byte-identical JAR,
  verified. The volatile `Implementation-Timestamp` is gone, archives use fixed timestamps and
  ordering, and encoding is pinned to UTF-8.
- **CI** runs least-privilege, validates the wrapper, builds with `--warning-mode all`, uploads test
  reports on failure and checksummed artifacts on success, and adds a Windows job that would have
  caught the missing wrapper.
- **Release workflow** verifies the tag matches `mod_version`, builds once from the tag, and attaches
  the exact tested artifact with checksums.
- The root `LICENSE` ships inside the JAR; a real mod-list logo and the project/issue URLs are
  populated; version and platform range are centralised in `gradle.properties` and expanded into
  `mods.toml` and `pack.mcmeta`.

### Documentation

- New [`docs/SEMANTICS.md`](docs/SEMANTICS.md) — the exact behavioural contract, including what the
  mod does **not** cover.
- New [`CONTRIBUTING.md`](CONTRIBUTING.md), [`SECURITY.md`](SECURITY.md),
  [`docs/BUILDING.md`](docs/BUILDING.md), and [`docs/RELEASING.md`](docs/RELEASING.md).
- Inaccurate claims corrected. Vanilla snow golems are **not** attributable — they do not implement
  `OwnableEntity` and store no creator UUID — so the 1.2.1 claim that they were gated is withdrawn.
  Third-party team preservation, logged-out projectile handling, and "full translation" are now true
  statements rather than aspirations. The difference between a player being offline and the server
  being stopped is spelled out, as is the fact that game-tick timers pause with the server.
- The 1.2.1 entry below said "three new events" and then listed four. It was four.

## 1.2.1

Major release implementing every actionable item from the 1.1.5 code review (REVIEW.md).
**Breaking:** packet protocol bumps to v3 and the player-state schema migrates to a Forge capability with
ticks-based timers — clients on 1.1.x are kicked at handshake, and any in-flight tag/cooldown timers from
1.1.x saves are dropped on first load (mode flag is preserved).

### Bug Fixes
- **PvP enforcement now cancels at `LivingAttackEvent` instead of `LivingHurtEvent`.** Cancelling at the old event happened
  *after* knockback, hurt sound, and `PLAYER_HURT_ENTITY` had already fired — letting attackers chain free knockback shots
  on Peace targets. The new path stops the entire hurt pipeline before any side effects. `LivingHurtEvent` remains as a
  defence-in-depth fallback that also clears residual knockback velocity. (REVIEW 1.1, 3.4)
- **Indirect-damage PvP loopholes closed.** Attacker resolution now walks the full ownership chain: direct hits, projectiles,
  primed TNT (`PrimedTnt.getOwner()`), and any `OwnableEntity` (vanilla tamables and modded summons). Wolves, snow golems,
  and ignited TNT are now correctly gated by Combat Toggle. (REVIEW 1.2, 1.10)
- **Server-side timers migrated from wall-clock to game ticks.** `combat_tag_until_ms`, `last_toggle_ms`, and `last_pvp_ms`
  became `*_tick` fields driven by `level.getGameTime()` — monotonic, persistent across server restarts, and immune to
  NTP steps or admin clock changes. The HUD packet still carries millisecond remainders for client-side display.
  (REVIEW 1.3)
- **Admin `/set <player> peace` now respects `forceCombatWhileTagged`.** Previously the command silently flipped a tagged
  player to Peace even though the next PvP hit would rubber-band them back. Now refuses with a clear error unless
  `bypass=true` is supplied. (REVIEW 1.4)
- **`/combattoggle status` no longer reports a misleading cooldown for Peace-mode players.** Asks the cooldown question in
  the direction of the player's *next* possible toggle, not always TO_PEACE. (REVIEW 1.5)
- **Client state is reset on disconnect / reconnect.** `ClientCombatState` zeros itself on
  `ClientPlayerNetworkEvent.LoggingIn` and `LoggingOut` so the HUD never carries stale tag/cooldown state across servers.
  (REVIEW 1.6)
- **`/combattoggle tag <player> 0` rejected at the parser.** Brigadier now uses `integer(1, 3600)`; the no-args form
  surfaces a clearer error (`tag_disabled_in_config`) when the server has tagging disabled. (REVIEW 1.7)
- **Per-call NBT allocations eliminated for player state.** `CombatToggleData` is now a Forge capability attached to every
  `Player` entity. `CombatToggleData.get(player)` returns the same in-memory instance for the lifetime of that player —
  no per-call allocation, no read-modify-save footgun, no async-mutation race. `save()` is preserved as a no-op for
  source compatibility. (REVIEW 1.8, 1.13, 5.1)
- **`cooldownAppliesToPeaceOnly` boolean replaced with `cooldownScope` enum** (`PEACE_ONLY` / `COMBAT_ONLY` / `BOTH` / `NONE`).
  The boolean conflated two semantics and made the symmetric/none cases inexpressible. Boolean is dropped — operators on
  upgrade get the `PEACE_ONLY` default. (REVIEW 1.9, with related rename of `isCooldownActive(boolean)` →
  `isCooldownActiveForDirection(ToggleDirection)`, REVIEW 3.8.)
- **`/combattoggle reload` renamed to `/combattoggle resync`.** The actual operation is a team refresh + HUD resync —
  Forge auto-reloads the config on file save independently. The old `/reload` literal is preserved as an alias.
  (REVIEW 1.11)
- **Mode argument is now tab-completable.** `/combattoggle set <player> <combat|peace> [bypass]` uses literal subcommands;
  typos no longer reach the executor. (REVIEW 1.12)

### New Features
- **`/combattoggle help`** — permission-filtered usage listing for every subcommand. (REVIEW 3.9)
- **Damage-type denylist** — new `blockedDamageTypes` config (list of damage-type resource locations) lets admins
  forbid specific PvP vectors (e.g. `minecraft:magic`, `minecraft:trident`) without disabling PvP entirely. (REVIEW 3.1)
- **Public Forge event surface for mod integrations** — four new events under `com.runecraft.combattoggle.api.events`:
  - `CombatToggleStateChangeEvent` (cancellable, fires before persist; lets safe-zone mods refuse a toggle)
  - `CombatTagAppliedEvent` (fires when a tag is set or extended)
  - `CombatTagExpiredEvent` (fires when a tag elapses, including on next-login if it elapsed offline)
  - `CombatLoggedOutEvent` (fires on disconnect with remaining tag ticks; canonical combat-log signal for penalty mods)
  (REVIEW 3.2, 3.12, 3.13)
- **Configurable HUD position.** New client-config keys `hudAnchor` (LEFT/CENTER/RIGHT), `hudYOffset` (pixels), and
  `showHudTimers` (boolean) so HUD-customisation users can move or hide the indicator. (REVIEW 3.5)
- **Tag-expired chat ping fires after offline-elapsed tags too.** A new `tag_expiry_notified` persisted flag ensures the
  notification is sent exactly once whether the tag expired live or while the player was offline. (REVIEW 3.11)
- **Force-combat flips notify the target.** When `forceCombatWhileTagged` flips a Peace player to Combat (PvP hit or login
  while tagged), the player gets a chat hint explaining why and how long the tag has left. (REVIEW 3.10)

### Performance
- **Tick handler stops allocating once per tagged player per tick.** Tag deadlines are cached in a `Map<UUID, Long>`
  alongside the tracker — the per-tick walk is one iterator + one `>` comparison, no NBT reads, no `CombatToggleData`
  allocations. (REVIEW 2.1)
- **HUD timer strings cached per-second.** Replaces the per-frame string concat + font.width measurement with a
  one-render-per-second rebuild. (REVIEW 2.2)
- **Sync packet shrunk from 17 bytes to ~5.** Two longs replaced with two varint seconds (HUD only displays mm:ss).
  Packet protocol bumps to "3" — clients on 1.1.x get a clean handshake reject. (REVIEW 2.3, 4.12)
- **`isPvpAllowed` centralised in `CombatToggleData`.** Single source of truth used by both the API and enforcement; eliminates
  duplicated `requireBoth` config reads. (REVIEW 2.4, 2.5)
- **Team-name pair cached at config load/reload** instead of resolved on every login/respawn/toggle/admin-set. (REVIEW 2.6)
- **Hot-path PvP debug logging guarded by `LOGGER.isDebugEnabled()`** to avoid eager arg evaluation on the per-hit path.
  (REVIEW 2.7)

### Internals
- New `data/CombatToggleCapability.java` registers the capability and attaches a provider to every `Player`. The clone hook
  replaces the old `PlayerEvent.Clone`-based persistent-data copy.
- New `data/ToggleDirection.java` and `data/CooldownScope.java` enums replace boolean direction flags.
- One-shot legacy NBT migration (`PlayerLifecycleEvents.migrateLegacyData`) ports `enabled` from any pre-1.2.0
  `combat_toggle` persistent-data compound and discards the wall-clock timestamps (which would compare as in-the-future
  against the new game-tick clock). The legacy compound is removed after migration.
- API method `CombatToggleAPI.isCooldownActive(ServerPlayer, boolean)` deprecated for removal in favour of the
  `ToggleDirection` overload.
- The lang file gained 12 new keys (help_*, set_blocked_tagged, tag_disabled_in_config, admin_force_flipped,
  pvp_blocked_damage_type, state_change_cancelled, resync) and the `reload` key was renamed.

### Skipped / Out-of-Scope
- **JEI/EMI integration page (REVIEW 3.14)** — would require adding compileOnly external Maven deps and a custom anchor
  item to host the info page. The `/combattoggle help` command added in this release covers the same discoverability gap
  with no extra dependencies.

## 1.1.5

### Bug Fixes
- **Ghost-tagged players after relog.** If a player logged out while combat-tagged and logged back in within the tag window, the tick handler's in-memory tracking set was not repopulated — the NBT tag persisted (toggle restrictions still applied) but the `tag_expired` chat notification never fired. `PlayerLifecycleEvents.syncAndEnforce` now re-registers tagged players with the tick handler on login and respawn.
- **`/combattoggle reload` left scoreboard team formatting stale.** Forge auto-reloads `combattoggle-server.toml` on file change, but edits to `combatEmoji`, `peaceEmoji`, `useNameplateColors`, or the team names only took effect after a server restart. The command now calls `TeamManager.ensureTeamsExist` before resyncing players, so color/prefix edits apply immediately.
- **Rate-limited toggle requests were silently dropped.** Mashing the toggle keybind caused the second-and-subsequent packets to drop server-side with no chat feedback and no state resync. Rate-limit drops now return the current state (keeping the HUD in sync) and emit a throttled `combattoggle.msg.toggle_rate_limited` hint.
- **Projectile PvP bypass — hardened attacker resolution.** Attacker lookup for projectile damage now also falls through `event.getSource().getDirectEntity()` to cover cases where `getEntity()` is null (owner logged out, despawned chunk, etc.).
- **Zero-second `/combattoggle tag` is now rejected** with a hint to use `/combattoggle untag` instead of silently creating an already-expired tag.
- **Team-name collision detection.** If `combatTeamName` equals `peaceTeamName`, scoreboard team logic is disabled with a warning instead of producing identical-colored nameplates.
- **`PlayerEvent.Clone` persistent-data copy narrowed** to only the mod's own `combat_toggle` compound, so other mods' persistent data is untouched across death/respawn.

### New Features
- **`/combattoggle status` command** — available to all players (no OP required). Shows current mode, active combat tag remaining, and cooldown remaining.
- **Tag expiration notifications.** New `CombatTagTickHandler` emits `combattoggle.msg.tag_expired` when a player's tag elapses, so players know when combat logging penalties (if configured by external tooling) no longer apply.
- **Toggle rate limiting.** Server rejects toggle requests arriving within 500ms of the previous one, preventing state churn from held keys or misbehaving clients.
- **Throttled PvP-blocked feedback.** Attackers who hit a peace-mode target now see a chat message explaining why the hit was cancelled (throttled to once per 5 seconds per attacker to avoid spam).
- **Public API (`com.runecraft.combattoggle.api.CombatToggleAPI`).** Stable server-side accessors for `isInCombatMode`, `isInPeaceMode`, `isCombatTagged`, `getCombatTagRemainingMs`, `isPvpAllowed`, `isCooldownActive`, `getCooldownRemainingMs`. Other mods can integrate without touching internals.
- **Comprehensive structured logging.** DEBUG/INFO events for PvP decisions, toggle requests, command invocations, team assignments, and lifecycle events — pipe through to SLF4J like any other mod.
- **Accurate cooldown denial messages.** `/combattoggle status` and the toggle denial chat text now report the actual cooldown source (PvP activity vs. recent toggle) instead of always saying "PvP activity". Backed by the new `CombatToggleData.CooldownState` record so both checks share one calculation path.

### Improvements
- **Peace and Combat HUD textures refined.** Repainted the Peace (shield + leaves) and Combat (crossed swords) 51×19 GUI icons with cleaner bevels, higher-contrast fills, and crisper pixel-art detail. File size grew from ~500B to ~4KB per icon; the visual change is visible at all GUI scales.
- **Default toggle keybind switched from Caps Lock to V.** Caps Lock was a poor default — it remains toggled on after the game releases the key, interfering with other client software. V is free on the vanilla key map. Existing players with a custom binding are unaffected.
- **Full translation key migration.** Every player-facing message now routes through `combattoggle.*` translation keys in `en_us.json`. Ready for community translations without code edits.
- **Config split into SERVER and CLIENT specs.** `SPEC` → `SERVER_SPEC` + `CLIENT_SPEC`, registered as their own files (`combattoggle-server.toml` / `combattoggle-client.toml`). Server-side options (cooldowns, teams, enforcement) no longer leak into single-player client configs, and `showHud` is properly per-client.
- **Conditional S2C state sync.** PvP events only emit a sync packet when the attacker's or victim's state actually changed, cutting needless client chatter in PvE-heavy scenarios.
- **`updatePlayerTeam` now only disturbs Combat Toggle teams** — if another mod has placed the player in its own scoreboard team, that assignment is preserved.
- **Encapsulated `CombatToggleData` fields.** Public mutable fields (`.enabled`, `.lastToggleMs`, `.combatTagUntilMs`, `.lastPvpMs`) replaced with getters/setters. Safer for future internal changes.
- **README rewritten** to match actual feature set, v1.1.x command surface, and the V keybind default.

### Internals
- New `CombatTagTickHandler` (server tick, phase END) drives tag expiration notifications.
- New `CombatToggleData.CooldownState` record collapses three duplicate cooldown-math sites into one `resolveCooldown(now)` path.
- Packet network protocol remains at v2 (no wire-format change since 1.1.4).

## 1.1.4

### Bug Fixes
- **Projectile PvP bypass (B1).** Arrows, tridents, splash potions, and other projectile attacks now correctly respect PvP toggle rules. Previously, if the causing entity reference was lost (e.g., shooter logged out mid-flight), projectile damage could bypass enforcement entirely. The handler now falls back to resolving the attacker through the projectile's direct entity and its owner. A self-damage guard also prevents a player's own projectiles from triggering PvP logic.
- **Victims now notified when combat-tagged (B2).** Players receive a chat message when first tagged by PvP combat, showing the tag duration. Subsequent hits while already tagged do not spam notifications.
- **Reload command now functional (B4).** `/combattoggle reload` refreshes scoreboard teams and syncs HUD state for all online players, instead of being a no-op.
- **Combat tag timer used absolute server timestamp.** The HUD tag timer was comparing the server's absolute clock against the client's, causing incorrect display under clock skew. Both tag and cooldown timers now use relative durations converted to client-local timestamps.

### New Features
- **HUD cooldown and tag timers (E1).** The HUD overlay now displays a countdown timer for active combat tags (red) and cooldowns (orange) below the mode icon. Both timers can display simultaneously, stacked vertically.
- **Configurable scoreboard team names (E4).** New `combatTeamName` and `peaceTeamName` config options allow customizing the scoreboard team names (default: `ct_combat`/`ct_peace`).
- **Scoreboard teams can be disabled (B3).** New `useScoreboardTeams` config option (default: `true`). When disabled, players are removed from Combat Toggle teams, avoiding conflicts with other mods that use scoreboard teams.

### Improvements
- **Team cleanup on disable.** When `useScoreboardTeams` is set to `false`, existing team assignments are cleaned up automatically instead of being left orphaned.
- **Network protocol bumped to v2.** The sync packet format changed to support timer data. Clients with mismatched mod versions will get a clean disconnect instead of a deserialization crash.

## 1.1.0

### Bug Fixes
- **Cooldown reset command now clears both cooldown types.** Previously, `/combattoggle resetcooldown` only reset the toggle-based cooldown (`lastToggleMs`) but left the PvP-triggered cooldown (`lastPvpMs`) active. Both are now reset to zero.
- **Admin `set` command no longer triggers unintended cooldowns.** The command was unconditionally setting `lastToggleMs`, starting a toggle-based cooldown even when that cooldown type was disabled in config. It now respects the `cooldownTriggersOnToggle` setting.
- **Fixed HUD texture rendering.** The texture dimension constants (450x101) did not match the actual texture files, causing incorrect UV sampling in the `blit()` call. Constants now match the real texture dimensions.
- **Removed unused `allowClientButtonClick` config option.** This setting was defined but never referenced anywhere in the codebase.

### Improvements
- **New GUI textures.** Replaced the plain colored rectangles with Minecraft-style beveled GUI icons featuring stone-gray borders, tinted inner fills, and pixel-art icons (shield for Peace, crossed swords for Combat).
- **Compact HUD indicator.** Reduced texture size from 120x27 to 51x19 for a less intrusive on-screen presence.
- **Cleaner toggle messages.** Removed the noisy cooldown suffix from mode switch messages. Toggle feedback now simply reads "Mode set to: COMBAT" or "Mode set to: PEACE".

### Repository
- Fixed license mismatch: `mods.toml` now correctly declares GPL-3.0 (was MIT)
- Added GitHub Actions CI workflow for automated build verification
- Fixed `gradlew` line endings (CRLF to LF)

## 1.0.0

- Initial release
- Peace/Combat mode toggle with Caps Lock keybind
- HUD overlay showing current mode
- Combat tagging system with configurable duration
- PvP-triggered and toggle-triggered cooldown system
- Nameplate text prefixes and color coding via scoreboard teams
- Persistent player state via NBT
- Full admin command suite (`get`, `set`, `resetcooldown`, `tag`, `untag`, `reload`)
- Server-side configuration via `combattoggle.toml`
