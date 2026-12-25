# Changelog

## 2.1.0

**PvP Policy Engine, Arena Hardening, Groups & Friendly Fire, Admin-Only Controls, and Pet/Horse Fixes.**

Every 2.0.0 config key, default (`tagOnAttemptedHit=true`, `combatLogAction=FREEZE_TAG`,
`clearTagOnDeath=true`, `respawnProtectionSeconds=10`), existing region (`combattoggle_regions.dat`),
public `com.runecraft.combattoggle.api` signature, and schema-v2 player save carries forward cleanly
(schema v2 → v3). Network protocol bumped `"2"` → `"3"` (still optional for vanilla clients; 2.0.0
modded clients receive a clean version-mismatch prompt).

### Fixed — critical bugs & security
- **Unridden tamed horses were unprotected on 1.19.2.** In Minecraft 1.19.2, `AbstractHorse` does
  *not* implement `OwnableEntity` (it only exposes `getOwnerUUID()`). `DamageAttribution` now
  explicitly checks `AbstractHorse#getOwnerUUID()`, protecting unridden tamed horses, donkeys,
  mules, and llamas alongside online and offline owners (`protectOfflineOwnersPets=true`).
- **Keybind bypassed `Permissions.TOGGLE`.** `C2SRequestTogglePacket` previously called
  `ToggleService.toggle` without checking permissions or access policy. Every self-toggle entry
  point (`/ct`, `/combat`, `/peace`, `/combattoggle toggle|combat|peace`, keybind, and player API)
  now enforces `ToggleAccessPolicy` (`SELF_SERVICE`, `PERMISSION_GATED`, `ADMIN_ONLY`) and
  `Permissions.canSelfToggle`/`canSelfSet` inside execution.
- **Foreign scoreboard teams were overwritten.** `TeamManager` now tracks owned teams in
  `TeamOwnershipData` and defaults to `teamConflictPolicy = PRESERVE_EXISTING`, never evicting
  players from vanilla `/team` or third-party faction/minigame teams.
- **Cross-border arena abuse closed.** `FORCE_COMBAT` regions previously let an attacker inside an
  arena hit players outside or across distinct arenas. Under default `allowCrossBorderArenaPvp=false`,
  forced combat applies only between eligible participants inside the **same** arena; arrows and
  projectiles snapshot their launch origin at spawn.
- **Event ordering & velocity wipe fixed.** Attempt-time tagging (`tagOnAttemptedHit`) moved to
  `LivingAttackEvent` `LOWEST` (skipping cancelled events) so upstream claim/region cancellations
  never apply tags; `LivingHurtEvent` runs at `LOWEST`, skips non-positive/cancelled damage, and
  removes the broken `setDeltaMovement(0, y, 0)` velocity wipe.
- **Capability invalidation & unified overworld clock.** `CombatToggleCapability.Provider` now
  invalidates and re-arms its `LazyOptional` properly, and all timers use unified overworld
  `GameClock.now(server)` to prevent dimension-clock drift.
- **Hardened `KEEP_BODY` safety.** Skips `keepInventory=true`, dead/dying/spectator players, and
  duplicate records; clears inventory custody *before* dropping items on death to prevent double-drop
  dupes; discards orphaned stand-ins; merges recovered inventory safely without overwriting items.
- **FakePlayer exclusion.** `FakePlayer` attackers defer cleanly to vanilla and never impersonate
  human PvP opt-in.

### Added — features & parity
- **Single authoritative `CombatPolicyEngine`:** Shared side-effect-free decision model across
  damage hooks, potion/hook/explosion gates, pet AI targeting, public API, `/combattoggle debug`,
  `/status`, and HUD.
- **Spatial-indexed regions & vanilla-client arena workflow:** `RegionSpatialIndex` (64×64 buckets
  + unexpanded large-region list), deterministic overlap ordering (`priority DESC` →
  `FORCE_PEACE > OPTIONAL_CONSENT > NORMAL > FORCE_COMBAT` → `id ASC`), `OPTIONAL_CONSENT` policy,
  opt-in `arenaOnlyWorld`, debounced `arenaEntryGraceSeconds`, optional `taggedBlockArenaExit`,
  and `/combattoggle region pos1|pos2|create|edit|rename|group` commands.
- **Groups & friendly fire:** Admin-managed groups (`/combattoggle group ...`), vanilla scoreboard
  teams (strictly excluding CT visual teams), soft **FTB Teams** adapter, configurable friendly fire,
  and opt-in `GROUP_CONTROLLED` mode with member disclosure.
- **Pet AI targeting suppression & modded summon adapters:** `LivingChangeTargetEvent` suppresses
  unauthorized PvP targeting and clears neutral-mob anger (`NeutralMob#stopBeingAngry()`) while
  leaving normal PvE untouched. Soft reflection adapters support Iron's Spells (`IMagicSummon`)
  and Villager Recruits (`AbstractRecruitEntity`).
- **Granular permissions & bypass separation:** Added `combattoggle.self.set`, `combattoggle.help`,
  `combattoggle.admin.bypass`, `combattoggle.admin.group`, `combattoggle.admin.debug`, configurable
  `adminPermissionLevel`, and optional `enableShortCommandAliases`.
- **Truthful HUD & atomic config reload:** Client HUD waits for initial sync before rendering,
  displays effective mode (never a Peace badge inside a forced arena), region/group/lock cues, saved
  mode when overridden, and arena grace timer. `ServerRules.rebuildFromConfig()` retains
  last-known-good settings on error.
- **Tests:** Expanded to **115 JUnit tests** + **18 Forge GameTests** (plus 6-locale 205-key
  placeholder parity and `verifyServerSafety`).

## 2.0.0

A correctness, anti-cheese, and quality-of-life release. Every 1.2.0 config key keeps its name and meaning; new keys are appended with defaults chosen so an untouched config becomes *safer* without changing the feel of legitimate play. Mode, tags, and cooldowns all carry over — nothing is dropped this time.

### Fixed — correctness

- **Phantom cooldowns on young worlds.** `lastToggleTick` / `lastPvpTick` / `combatTagUntilTick` initialised to `0`, and the cooldown math read `0` as "this happened at tick 0". On any world younger than `cooldownSeconds` (default 10 minutes) *every* player carried a PvP cooldown they never earned, so a new player who toggled into Combat during a fresh world's first ten minutes could not toggle back — and `/combattoggle resetcooldown` wrote `0` again, making the admin fix a no-op in exactly the window where the bug appeared. The capability now uses an explicit "never happened" sentinel, checked before any arithmetic, and persisted `0` values migrate to it on first load.
- **Combat tags survived death.** A player killed in PvP respawned still tagged, was force-flipped back into Combat by `forceCombatWhileTagged`, and could be chain-killed at their bed for the remainder of the tag with no way to opt out. `clearTagOnDeath` (default **true**) breaks the loop, and `respawnProtectionSeconds` (default 10) grants a brief window that ends the instant the protected player attacks anyone.
- **Tag expiry was never reported to an online player.** `tagExpiryNotified` existed but nothing consumed it, so a player who stayed online watched the tag lapse in silence — and vanilla clients got no signal at all that they were free to toggle. A server ticker now fires the message on the exact second, alongside live action-bar countdowns.
- **`/combattoggle tag <player> <seconds>` was extend-only but always claimed success.** Tagging someone for 5s while 60s remained silently did nothing. The admin path is now set-exact in both directions and reports the resulting duration.
- **`bypass=true` skipped the tag guard unconditionally**, regardless of config. Added `allowAdminBypassTag` (default true) so it mirrors `allowAdminBypassCooldown`.
- **Server crash from FakePlayers.** Forge's `FakePlayer` — the machinery behind Create deployers, AE2 automation, and many other mods — is a real `ServerPlayer` with no connection, and it turns up as the attacker in damage events. Messaging or syncing it threw an NPE. Every outbound message and packet is now null-connection safe.
- **`allowToggleWhileTagged` + `forceCombatWhileTagged` no longer contradict each other.** `forceCombatWhileTagged` wins explicitly: Combat → Peace is refused up front with a reason, rather than allowed and then silently reverted at the next login, respawn, or hit. The combination is also warned about at config load.
- **`requireBothCombatEnabled=false` let attackers conscript the server.** A Combat attacker's hit on a Peace victim landed, tagged the victim, force-flipped them into Combat, and started a cooldown against them. `tagVictimOnlyIfInCombat` (default **true**) means a Peace victim is no longer tagged, flipped, or cooldown-penalised by an attack they never consented to.

### Added — anti-cheese

- **Combat logging is fixed.** Tick deadlines keep advancing while a player is offline, so disconnecting used to be a complete escape from a losing fight — and the mod greeted the returning player with a message congratulating them on it. New `combatLogAction`: `FREEZE_TAG` (**default**) stores the remaining tag at logout and re-applies it at login; `KILL` kills on logout; `KEEP_BODY` leaves a lootable stand-in holding the player's inventory; `NONE` is the old behaviour. Opponents are told when someone logs out mid-fight.
- **Escape restrictions while tagged:** a configurable blocked-command list (`/home`, `/tp`, `/spawn`, … by default), ender pearls and chorus fruit, portal travel, elytra flight, and riptide.
- **Damage paths that produced no attributable event are now gated.** Harmful splash and lingering potions, fishing-rod yanks, and explosions from end crystals, TNT minecarts, respawn anchors, and beds — the last group via `ExplosionEvent.Detonate`, which removes protected players from the affected list before any damage is computed.
- **Pets and mounts are protected.** Hits on a Peace player's wolf, cat, parrot, or horse — or on whatever they are currently riding — resolve to the owner and run the same PvP check.
- **Tags apply on the attempt, not just on landed damage** (`tagOnAttemptedHit`, default true), so a player whose hits are fully absorbed by a shield can no longer fight a whole engagement and then `/peace` out.
- **Optional toggle warm-up** (`toggleWarmupSeconds`, default 0 = off): a mode change takes effect after a delay and is cancelled by taking or dealing damage.

### Added — features

- **PvP regions.** `/combattoggle region add|remove|list|info|here` defines named cuboids that force Peace, force Combat, or explicitly restore normal rules, persisted per-dimension in the world save. Plus `spawnSafeRadius` for the common case and `enabledDimensions` to switch the system off entirely in a build world.
- **Public API and events.** `CombatToggleAPI` plus `CombatModeChangeEvent.Pre` (cancellable), `.Post`, `CombatTagEvent` (cancellable, mutable duration), and `PvpBlockedEvent`.
- **Vanilla-client parity.** Action-bar combat-tag countdowns (on by default), optional title flash on mode change, optional boss bar, and clickable `/combattoggle help`.
- **Client-side mod notice.** A player whose client does not have Combat Toggle installed is told once, privately, that installing it adds a HUD, live timers, a keybind, and a settings screen — with a clickable download link. Configurable via `clientModNotice` (`OFF` / `ONCE` / `EVERY_JOIN`), re-showable with `/combattoggle client`, and visible to operators in `/combattoggle list`.
- **Admin quality of life.** `set`, `tag`, `untag`, and `resetcooldown` take player selectors; `/combattoggle list [combat|peace|tagged] [page]`; `/combattoggle offline <name> ...` edits a disconnected player's saved data (with a backup and an atomic write); `defaultMode` and `resetModeOnJoin`.
- **Permission nodes** for every command via Forge's `PermissionAPI`, each falling back to its previous vanilla level so nothing changes without a permissions mod.
- **In-game HUD settings screen** with a draggable live preview, reachable from Mods → Combat Toggle → Config. Plus configurable timer colours, a text-only mode, a low-time pulse, and optional sound cues.

### Changed — performance

- **Scoreboard teams are styled once**, at server start and on config reload, instead of on every toggle, login, respawn, and forced flip. Each `setColor` / `setPlayerPrefix` / `setAllowFriendlyFire` / `setSeeFriendlyInvisibles` call broadcasts a team-update packet to every online player, so a single `/ct` used to cost roughly eight full-server broadcasts before the join/leave packets even went out — and `/ct` spam was a usable way to flood the network and strobe everyone's nameplates. The style pass is also dirty-checked, and membership changes no-op when the player is already on the right team.
- **Config reads left the hot path.** `isPvpAllowed`, `applyCombatTag`, and the cooldown math each walked a NightConfig path inside damage handlers that fire for every living entity hurt on the server; the HUD read five config values per frame. Both now read an immutable snapshot rebuilt on config load.
- **Capability lookups are resolved once per damage event** and threaded down, instead of being re-fetched for the feedback message.
- **The new ticker is watch-set driven** — it returns immediately unless someone actually has a live timer, and only expiry checks and countdown displays run on the per-second boundary.

### Changed — reliability

- **Config is validated at load.** Team names are checked for length and whitespace, emoji prefixes are rejected if they contain non-BMP characters Minecraft's font cannot render, and contradictory flag combinations are warned about — instead of being discovered by every client receiving a malformed team packet.
- **One source of truth for admin guards.** `ToggleService.adminSet` returns a result the command layer maps to a message; the duplicated tag/cooldown pre-flight in `CommandRegistry` is gone.
- **One throttle utility** replaces three hand-rolled `Map<UUID, Long>` copies, and all of them clear from one place on logout.
- **Toggle rate limiting moved into the service**, so `/ct`, `/combat`, `/peace`, the keybind, and the API all share one limit. Previously only the keybind was limited, on the assumption that commands self-throttle by typing speed — which macros, spam clients, and command blocks do not.
- **Audit log.** One INFO line per state mutation with actor, target, origin, and old → new state, so "I never toggled combat" disputes can be settled from the server log. The per-toggle INFO line that made toggle spam a log-flood vector dropped to DEBUG.
- **Tests.** A JUnit suite covering the cooldown and tag math, NBT migration, anchor geometry, packet clamping, and locale parity — no Minecraft bootstrap required — plus Forge GameTests covering the PvP matrix, respawn protection, and pet/mount protection in a real world. Both wired into CI.
- **`TextHelper` moved to `common/`.** The client HUD was importing it from `server/`, quietly breaking the rule that client and server never reference each other.

### Changed — other

- Six locales ship: `en_us`, `de_de`, `fr_fr`, `ru_ru`, `zh_cn`, `pt_br`. The last hardcoded HUD strings (`Tag:` / `CD:`) are now translatable, and a test enforces that every locale has the same keys and placeholder counts.
- `/combattoggle reload` is no longer an alias of `resync` — it re-applies the server config to live state.
- The `ct_combat` / `ct_peace` teams are removed once empty when `useScoreboardTeams` is turned off, instead of lingering in `scoreboard.dat` forever.
- `mods.toml` gains `displayURL`, `issueTrackerURL`, and a logo. `build.gradle` drops the build timestamp that made every jar non-reproducible.
- `gradle-wrapper.jar` is committed again — `.gitignore` was excluding it, which broke `./gradlew` for anyone cloning the repo, CI included.
- **Network protocol bumped to `"2"`.** Vanilla clients are unaffected; 1.2.x modded clients get a clean handshake rejection and must update.

### Known limitations

Environmental and indirect kills — lava, flint & steel, cactus and anvil traps, suffocation — remain explicitly out of scope; that is grief-protection territory and belongs to a claims mod. Riptide blocking is best-effort: the trident use is refused, but a spin attack already in flight is not interrupted.

## 1.2.0

The 1.19.2 line's first server-installable release. Vanilla clients can now join modded servers running Combat Toggle and use `/ct` without installing anything client-side. Internal architecture rewritten around a Forge capability and a hybrid common/server/client package layout. **Breaking** for the 1.1.x persistent-timer schema (mode preserved; tags and cooldowns reset on first login).

### Server-installable, vanilla-client-tolerant

- `mods.toml` now declares `displayTest = "IGNORE_SERVER_VERSION"`. Vanilla clients no longer see the red ❌ in the multiplayer list when targeting a modded server.
- The network channel uses `NetworkRegistry.acceptMissingOr(PROTOCOL::equals)`. Vanilla clients pass the handshake; the channel quietly drops S2C packets to peers without it registered.
- Player commands are the new baseline UX for vanilla-client users:
  - `/ct` toggles
  - `/combat` and `/peace` set explicitly
  - `/combattoggle status` and `/combattoggle help` view + discover

### PvP enforcement hardening

- Primary cancel moved from `LivingHurtEvent` to `LivingAttackEvent` (HIGH priority). Stops the hurt pipeline before knockback, hurt sound, and the `PLAYER_HURT_ENTITY` advancement criterion fire — no more free knockback shots on Peace targets. `LivingHurtEvent` remains as defence-in-depth and clears residual `deltaMovement` + `hurtMarked`.
- Attacker resolution walks the standard ownership chain: direct hit → projectile owner → primed-TNT owner → tamed pet (`OwnableEntity`). Wolves, snow golems, ignited TNT are now correctly gated by Combat Toggle.

### Capability-backed state

- `CombatToggleData` is now a Forge capability attached to every `Player`. `CombatToggleData.get(player)` returns the same in-memory instance for the lifetime of that player — no per-call NBT alloc, no async-mutation races.
- Time-based fields migrated from wall-clock millis to game ticks (`level.getGameTime()`). Monotonic, persisted, restart-safe.
- Clone-on-respawn copies state via `PlayerEvent.Clone` with the standard `reviveCaps` / `invalidateCaps` dance.

### One-shot legacy NBT migration

- On first 1.2.0 login, the pre-1.2.0 `combat_toggle` compound on `player.getPersistentData()` is read. The `enabled` flag is preserved into the new capability; the wall-clock-millis timestamps (`lastToggleMs`, `combatTagUntilMs`, `lastPvpMs`) are dropped — they cannot be safely interpreted against the new game-tick clock. The legacy compound is removed after migration. Logged once per player as `Migrated legacy combat_toggle data for {name} (preserved mode={MODE}, dropped expired timers)`.

### Configurable HUD position

New client-config keys in `combattoggle-client.toml`:

| Key | Default | Notes |
|---|---|---|
| `hudEnabled` | `true` | Master switch |
| `hudShowInCombatMode` | `true` | Hide while in Combat |
| `hudShowInPeaceMode` | `true` | Hide while in Peace |
| `hudAnchor` | `TOP_CENTER` | 9-anchor + `CUSTOM` (absolute screen coords) |
| `hudOffsetX` | `0` | Inward pixel offset from anchor |
| `hudOffsetY` | `6` | Inward pixel offset from anchor |
| `hudScale` | `1.0` | 0.5 – 3.0 |
| `hudShowTimers` | `true` | Tag + cooldown countdown text |

The 1.1.0 server config key `showHud` is dropped — HUD visibility is purely client-side now. Operator configs keep the orphan key on first read with a Forge unused-key warning; harmless.

### Architecture

Source split into three packages:

- `common/` — config spec, capability state + registration, network packets. No client-class imports; loadable on dedicated server.
- `server/` — gameplay logic (commands, lifecycle events, PvP enforcement, scoreboard teams). Loaded on every logical server (dedicated and integrated). Zero `net.minecraft.client.*` references.
- `client/` — HUD overlay, keybind, client-side cache. Every subscriber gated with `@Mod.EventBusSubscriber(value = Dist.CLIENT)` so dedicated server never classloads them.

### Network

- Protocol version `"1"` (1.2.x line). 1.1.x modded clients are cleanly handshake-rejected; vanilla clients pass through `acceptMissing`.
- Wire format for `S2CSyncStatePacket`: `boolean | varInt seconds | varInt seconds`. ~5 bytes total.
- `C2SRequestTogglePacket` carries no payload — the server identifies the requester via `ctx.getSender()`.

### Files added (vs. 1.1.0 jar)

```
src/main/java/com/runecraft/combattoggle/
├── CombatToggle.java                            (entry)
├── common/CTConfig.java
├── common/HudAnchor.java                        (NEW — 9-anchor enum)
├── common/data/CombatToggleData.java
├── common/data/CombatToggleCapability.java      (NEW — capability registration)
├── common/network/PacketHandler.java
├── common/network/C2SRequestTogglePacket.java
├── common/network/S2CSyncStatePacket.java
├── server/CommandRegistry.java                  (renamed from events/CommandEvents)
├── server/ToggleService.java                    (NEW — central toggle business logic)
├── server/PlayerLifecycleEvents.java
├── server/CombatEnforcementEvents.java
├── server/TeamManager.java
├── server/TextHelper.java
├── client/ClientCombatState.java
├── client/ClientKeybinds.java
└── client/CombatHudOverlay.java
src/main/resources/
├── META-INF/mods.toml                           (UPDATED — displayTest, version)
├── pack.mcmeta
└── assets/combattoggle/
    ├── lang/en_us.json                          (UPDATED — added /ct + help_* keys)
    └── textures/gui/{combat,peace}.png          (reused from 1.1.0)
```

### Side-safety audit findings (resolved)

| Severity | Issue (1.1.0) | Resolution |
|---|---|---|
| P0 | `mods.toml` had no `displayTest` → vanilla clients saw `MATCH_VERSION` mismatch in server list | Set `displayTest="IGNORE_SERVER_VERSION"` |
| P0 | SimpleChannel handshake rejected vanilla clients (default behaviour without `acceptMissingOr`) | Use `NetworkRegistry.acceptMissingOr(PROTOCOL::equals)` on both sides |
| P1 | PvP enforcement only at `LivingHurtEvent` — knockback / hurt sound / advancement fired before cancel | Primary cancel moved to `LivingAttackEvent` (HIGH); LivingHurt is fallback |
| P1 | NBT timestamps were wall-clock ms with ambiguous source | Switched to game-tick deadlines; legacy migrator drops stale 1.1.x timers |
| P1 | HUD position hardcoded | Added 9-anchor + offset + scale config |
| P1 | No player-facing toggle command | Added `/ct`, `/combat`, `/peace`, `/combattoggle status` |
| P2 | Mixed `events/` package conflated server enforcement with command registration | Split into `common/` + `server/` + `client/` |
| P2 | `CombatToggleData` was a per-call NBT read/write pattern | Moved to a Forge capability |

### Known limitations

- `/combat` and `/peace` are common literal namespaces — collision risk with other mods/plugins. Fall back to `/ct` (low collision risk) and `/combattoggle <subcmd>` (uniquely namespaced).
- Vanilla clients have no HUD or keybind. Use `/ct`. By design.
- No public mod-integration API. The capability is internal; a future minor can expose it without re-architecting.
