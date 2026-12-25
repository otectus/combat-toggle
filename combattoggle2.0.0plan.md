# Combat Toggle 2.0.0 — Major Update Plan

**Target:** Forge 1.19.2 · Java 17 · upgrade path from 1.2.0
**Scope:** bug fixes, cheese-proofing, security/abuse resistance, performance, reliability, and feature refinements — compiled from a full review of the `forge-1.19.2` branch (17 source files, ~1,630 LOC).

The 1.2.0 architecture is solid: capability-backed state, tick-based timers, layered `LivingAttackEvent`/`LivingHurtEvent` enforcement, clean common/server/client split, and a correct vanilla-client-tolerant handshake. 2.0.0 should build on that foundation rather than rewrite it. The findings below are ordered by severity within each section, and a consolidated priority matrix is at the end.

---

## 1. Bugs to fix (correctness)

### 1.1 Phantom cooldown on young worlds — **P0**

`CombatToggleData` initializes `lastToggleTick` and `lastPvpTick` to `0`, and the cooldown math treats `0` as "an event happened at tick 0":

```java
long pvpRem = Math.max(0, cooldownTicks - (nowTick - lastPvpTick)); // lastPvpTick == 0
```

On any world whose game time is younger than `cooldownSeconds` (default 600 s = 12,000 ticks), **every player has a phantom PvP cooldown they never earned**. With the default `cooldownAppliesToPeaceOnly=true`, a new player who toggles into Combat during the first 10 minutes of a fresh world cannot toggle back to Peace. Worse, `/combattoggle resetcooldown` sets the fields back to `0`, which does *not* clear the cooldown in this window — the admin "fix" is a no-op exactly when the bug occurs.

**Fix:** use a sentinel (`-1` or `Long.MIN_VALUE`) meaning "never", check it explicitly in `getRemainingCooldownTicks`, `getDominantCooldownSource`, and `resetCooldown`, and migrate persisted `0` values to the sentinel on first 2.0.0 load (a legitimate tick-0 event is indistinguishable and harmless to drop).

### 1.2 Tag-expiry notification never fires while online — **P1**

`combattoggle.msg.tag_expired` is only ever sent from `PlayerLifecycleEvents.syncAndEnforce` (login/respawn). A player who stays online simply watches the tag lapse silently — `tagExpiryNotified` exists precisely for this, but no server tick handler consumes it. Vanilla clients (no HUD) get *no* signal at all that they may now toggle to Peace.

**Fix:** add a cheap per-second scan (see §4.5) that fires the expiry message (and an action-bar update, §6.1) the tick a tag lapses, and optionally auto-reverts the player to their pre-tag mode (new config `revertModeOnTagExpiry`, default off).

### 1.3 Combat tag survives death — respawn spawn-kill loop — **P1**

`PlayerEvent.Clone` copies the full capability, including `combatTagUntilTick`, and `onRespawn → syncAndEnforce` then *force-flips the freshly respawned player back into Combat* if the tag hasn't lapsed. A player killed in PvP respawns still tagged, still in Combat, and can be chain-killed at their spawn/bed for the remaining tag duration with no way to opt out.

**Fix:** clear the tag (and optionally start a short respawn-protection window) when `event.isWasDeath()` is true. Make it configurable (`clearTagOnDeath`, default **true**; `respawnProtectionSeconds`, default 10 — protection drops early if the player attacks anyone).

### 1.4 Combat tag expires while logged out — combat logging works perfectly — **P0 (cheese)**

Tick deadlines keep advancing while a player is offline (the server keeps ticking). A tagged player who is losing a fight can simply disconnect, wait 30 real seconds, and log back in untagged — the code even has a dedicated "your tag expired while you were away" message that *rewards* the behavior. This is the single largest exploit in the mod; details and the fix ladder are in §2.1.

### 1.5 Admin `tag` is extend-only but messaging says otherwise — **P3**

`ToggleService.applyTag` only moves the deadline forward (`if (until > current)`), but the feedback unconditionally reports "Tagged X for Ns". `/combattoggle tag Steve 5` while Steve has 60 s remaining silently does nothing while claiming success. Either make the admin path set-exact (recommended — an explicit admin duration should be authoritative, both directions) or report the actual remaining time.

### 1.6 `bypass=true` bypasses the tag guard unconditionally — **P3**

`allowAdminBypassCooldown` gates only the *cooldown* bypass; the *tag* guard in `adminSet` is skippable with `bypass=true` regardless of config. Add a matching `allowAdminBypassTag` (default true) or fold both under one clearly documented flag.

### 1.7 Conflicting config interaction: `allowToggleWhileTagged` + `forceCombatWhileTagged` — **P3**

With both `true`, a tagged player can toggle to Peace, then gets silently flipped back to Combat at the next login, respawn, or PvP hurt event. Validate the combination at config load and log a warning (or have `forceCombatWhileTagged` win explicitly and immediately).

### 1.8 `requireBothCombatEnabled=false` lets attackers force-flip Peace players — **P2**

When only the attacker matters, a Combat attacker's hit on a Peace victim *lands*, which then tags the victim and — via `forceCombatWhileTagged` — involuntarily flips them into Combat and starts a cooldown against them. One attacker can conscript the whole server into PvP. If this mode is kept, the victim should not be tagged/flipped/cooldown-penalized unless they were already in Combat (new config `tagVictimOnlyIfInCombat`, default true).

---

## 2. Cheese-proofing

### 2.1 Combat logging (the big one)

As noted in §1.4, disconnecting is currently a full tag escape. 2.0.0 should ship a configurable punishment ladder (`combatLogAction`):

| Option | Behavior |
|---|---|
| `NONE` | 1.2.0 behavior (not recommended as default) |
| `FREEZE_TAG` | **Recommended default.** On logout while tagged, store *remaining* ticks; on login, re-apply the tag from the current tick. Offline time no longer counts. Cheap, non-punitive, kills the exploit. |
| `KILL` | Kill the player on logout while tagged (classic hardcore-PvP behavior); drops inventory where they stood. |
| `KEEP_BODY` | Spawn a stand-in (armor stand or zombie holding the player's gear) that lives for the remaining tag duration and can be killed for the loot. Most involved; consider for 2.1. |

Implementation note for `FREEZE_TAG`: on `PlayerLoggedOutEvent`, write `tagRemainingTicks` into the capability and zero the absolute deadline; on login, if `tagRemainingTicks > 0`, set `combatTagUntilTick = now + remaining`. Apply the same freeze to *cooldowns* (also currently escapable by idling offline) behind a separate flag, `freezeCooldownOffline` (default false — cooldown offline-decay is arguably fine).

Also broadcast combat-log events (`combattoggle.msg.player_combat_logged`) so opponents know what happened.

### 2.2 Escape-while-tagged vectors

Tagging is meaningless on any server with teleportation. All of the below are opt-in restrictions applied only while tagged:

- **Command blacklist** (`taggedBlockedCommands`, list of prefixes, default `["home", "tp", "tpa", "tpaccept", "spawn", "warp", "rtp", "back"]`): intercept `CommandEvent` on the Forge bus, match the root literal, cancel with a "cannot use while combat-tagged" message. This is the highest-value single addition for servers that pair this mod with essentials-style mods.
- **Ender pearl / chorus fruit** (`taggedBlockEnderTeleport`, default true): cancel `EntityTeleportEvent.EnderPearl` and `EntityTeleportEvent.ChorusFruit` for tagged players.
- **Nether/End portal use** (`taggedBlockPortals`, default true): cancel `EntityTravelToDimensionEvent` for tagged players — dimension-hopping resets the fight and strands the pursuer.
- **Elytra** (`taggedBlockElytra`, default false): deny takeoff while tagged (intercept fall-flying start on the server tick check).
- **Riptide** (`taggedBlockRiptide`, default false): harder to intercept cleanly on 1.19.2; document as best-effort.

### 2.3 Attacker-resolution gaps (`resolveAttacker`)

The current chain (direct → projectile owner → primed TNT owner → `OwnableEntity` owner) covers the common cases but misses several damage paths that never produce an attributable hurt event or bypass damage entirely:

1. **Status-effect griefing (potions).** Applying poison, wither, slowness, or weakness via splash/lingering potion is *not* a damage event — `LivingAttackEvent` never fires, so a Peace player can freely debuff anyone, and Combat players can debuff Peace players. Instant Harming resolves correctly (indirect-magic source carries the owner), but damage-over-time and utility debuffs do not. **Fix:** intercept `ProjectileImpactEvent` for `ThrownPotion` — if the thrower is a player and any affected player in the splash radius fails the PvP check, cancel or filter. A `MobEffectEvent.Applicable` fallback can't recover the thrower, so the impact event is the right hook.
2. **Fishing-rod hooks.** The bobber attach/pull applies velocity, not damage — a Peace player (or anyone) can yank Peace players off cliffs and into lava. **Fix:** same `ProjectileImpactEvent` hook — cancel `FishingHook` impacts on players when the PvP check fails.
3. **Area-effect clouds** from lingering potions: the cloud's owner is recoverable (`AreaEffectCloud#getOwner`); add it to the resolution chain for the instant-damage case and rely on the impact-event gate for the rest.
4. **Explosion attribution: end crystals, TNT minecarts, respawn anchors/beds.** These are the classic "kill anyone anywhere" tools; their damage sources reach the victim with weak or absent player attribution on 1.19.2, sailing past `resolveAttacker`. Full attribution requires tracking "last player to ignite/punch" (crystal hit, anchor charge, minecart ignition) in a short-lived expiring map keyed by entity/block position. Ship crystal tracking in 2.0.0 (highest abuse rate); document anchors/beds as known-partial or gate them via a blast radius check against Peace players (`blockUnattributedExplosionsNearPeace`, default false — conservative because it also affects legitimate mining).
5. **Environmental/indirect kills** (lava placement, flint & steel, cactus/anvil traps, piston suffocation): declare explicitly **out of scope** in the README — this is grief-protection territory (claims mods), and pretending to cover it creates false confidence.

### 2.4 Tag-on-hurt lets shield campers fight untagged — **P3**

Tags are applied in `LivingHurtEvent`, i.e. only when damage actually lands. A player whose hits are fully absorbed by a shield (blocked hits never reach `LivingHurtEvent`) participates in combat but never gets tagged, staying free to `/peace` out the moment the fight turns. **Fix:** apply the tag at `LivingAttackEvent` time (attempt-based) when the attack is *allowed*, keeping the hurt-event application as the fallback. Config: `tagOnAttemptedHit`, default true.

### 2.5 Mid-flight projectile toggling

Arrows check PvP legality at *impact*, not launch. A player can dodge incoming projectiles by toggling Peace while the arrow flies (if untagged and off cooldown), and volley-firing then toggling only self-nerfs. The victim-side dodge is the exploitable half. **Fix:** snapshot the shooter's and (optionally) intended legality at launch is impractical; the pragmatic rule is: if the *victim* toggled within the last N seconds (default 3, `peaceGraceOnRecentToggle`), let already-airborne player projectiles still land. Simpler alternative shipped in 2.0.0: apply the toggle cooldown/tag checks strictly (already done) and add a short client-visible toggle warm-up (`toggleWarmupSeconds`, default 0 = off; when set, the mode change takes effect N seconds after the command, canceled by taking/dealing damage). Warm-up is the standard PvP-flag anti-cheese used by most servers and covers this whole class of exploit.

### 2.6 Pets and mounts are unprotected

Enforcement gates only `ServerPlayer` victims. A Combat (or Peace!) player can freely kill a Peace player's wolves, cats, and horses — and killing someone's mount mid-ride is a de facto attack on the player. **Fix:** extend the victim check: if the victim is an `OwnableEntity` (or saddled/tamed animal) whose owner is an online Peace-mode player, run the same PvP check against the owner (`protectPeacePlayersPets`, default true).

### 2.7 Toggle spam as a signaling/annoyance channel

With no rate limit on the command path (§3.1), rapid `/ct` spam flickers the player's nameplate color/prefix for everyone (a strobe/signal channel) and floods the server log via the per-toggle `LOGGER.info`. Fixed by unified rate limiting plus the team-packet fix in §4.1.

---

## 3. Security & abuse resistance

### 3.1 Rate-limit the command path, not just the keybind — **P1**

`requestToggleFromKeybind` is rate-limited (500 ms) but `toggle()` — reachable via `/ct`, `/combat`, `/peace`, `/combattoggle toggle` — is not; the "commands self-throttle by typing speed" assumption doesn't survive macros, spam clients, or command blocks. Move the rate limit *into* `ToggleService.toggle` so every entry path shares it, keep the throttled feedback message, and drop the now-redundant keybind-specific layer. Also demote the per-toggle `LOGGER.info` to `debug` (or aggregate) so toggle spam can't be used to bloat server logs.

### 3.2 Permission API integration — **P2**

`hasPermission(2)` is hardcoded for admin commands, and player commands have no permission gate at all — operators cannot restrict `/ct` per-group (e.g., disallow toggling in a minigame world, or require a rank). Register Forge `PermissionAPI` nodes:

```
combattoggle.toggle          (default: all players)
combattoggle.status
combattoggle.admin.get / .set / .tag / .untag / .resetcooldown / .resync
```

with the vanilla permission level as fallback. This makes LuckPerms/FTB Ranks integration work out of the box and is cheap to add.

### 3.3 Network hardening (already good — two touch-ups)

The C2S packet is payload-free and sender-derived — the right design. Two refinements: (a) clamp/validate the two varints in `S2CSyncStatePacket.decode` to `[0, 86_400]` seconds so a malicious *server* can't push absurd values into a client HUD (cosmetic, but free); (b) bump the protocol string to `"2"` for the 2.0.0 line so 1.2.x modded clients handshake-reject cleanly, exactly as 1.2.0 did to 1.1.x.

### 3.4 Config input validation — **P2**

- **Team names:** validate length (≤ 16 chars, the vanilla scoreboard packet expectation) and charset at config load; fall back to defaults with a warning rather than sending malformed team packets to every client.
- **Emoji prefixes:** enforce the documented BMP-only constraint programmatically (reject surrogate pairs) and cap length (e.g., 8 chars) so a misconfigured prefix can't stretch every nameplate.
- **Identical team names:** already guarded — keep, but surface the warning at load time too, not just first use.

### 3.5 Audit trail consistency

Admin actions are logged inconsistently (`set`/`tag`/`untag`/`get` log at INFO; `resetcooldown`/`resync` too; but the *service-level* mutations from packets/commands don't note the origin). Standardize one audit line per state mutation with actor, target, origin (command | keybind | admin | migration), and old→new state. Cheap, and invaluable when players dispute "I never toggled combat".

---

## 4. Performance & optimization

### 4.1 Team-style rebroadcast on every toggle — **P1, biggest win**

`updatePlayerTeam` → `ensureTeamsExist` → `applyTeamStyle` runs on **every toggle, login, respawn, and forced flip**, and each `setColor`/`setPlayerPrefix`/`setAllowFriendlyFire`/`setSeeFriendlyInvisibles` call on a `ServerScoreboard`-backed team broadcasts a team-update packet to **every online player**. One `/ct` currently costs ~8 team-update broadcasts × N players before the join/leave packets even go out. **Fix:** style teams once — at server start and on config reload — and have `updatePlayerTeam` only do the join/leave membership change. Add a dirty-check (compare current color/prefix before setting) as a belt-and-suspenders guard.

### 4.2 Cache hot-path config reads

`isPvpAllowed`, `applyCombatTag`, and `getRemainingCooldownTicks` call `ForgeConfigSpec.*.get()` inside damage-event handlers that fire for every living-entity hurt on the server. `TeamManager` already demonstrates the fix (snapshot on `ModConfigEvent`); extend that pattern to a small `ServerRules` cache holding `requireBoth`, `tagSeconds`, `cooldownTicks`, the trigger flags, and the direction flag. Same for the HUD: `render()` reads five config values per frame — snapshot them on client config load/reload.

### 4.3 Capability lookup in damage events

`CombatToggleData.get()` resolves a `LazyOptional` and allocates the `orElseThrow` supplier on every hurt event (twice — attacker and victim, and `sendBlockedFeedback` re-resolves both a second time). Resolve once per event, pass the instances down, and consider a direct-field cache (`player.getCapability(...).orElse(null)` once, stored in the event-scope local — already mostly done in `onLivingHurt`, but `onLivingAttack` → `sendBlockedFeedback` re-fetches).

### 4.4 Skip work when nothing changed

`syncAndEnforce` on respawn re-styles teams and re-sends sync even when state is unchanged; harmless per-call but it compounds with §4.1. After the team fix, this is fine as-is — noted only so the respawn path isn't "optimized" into skipping the legitimately needed membership re-add.

### 4.5 The tick handler you'll add for §1.2 — keep it cheap

The tag-expiry notifier should iterate the player list once per second (`server.getTickCount() % 20 == 0`), check a single long per player, and early-out. Do not tick per-player per-tick, and don't scan when no player has an active tag (maintain a simple "any tags active" counter incremented on tag apply, decremented on expiry/clear).

### 4.6 Micro-cleanups

- `lastBlockedMessageMs` (`HashMap`) and the two `ConcurrentHashMap`s in `ToggleService` are all touched only on the server thread (`consumerMainThread`); pick one collection type (plain `HashMap`) and one throttle utility instead of three hand-rolled copies (§5.3).
- HUD string caches (`lastTagSecond`/`lastCdSecond`) are static and never reset on disconnect — reset them in `ClientCombatState.reset()` so a new session doesn't briefly show a stale string. Cosmetic.

---

## 5. Reliability & code quality

### 5.1 Automated testing — currently zero — **P1**

The pure-logic core is very testable and currently untested:

- **Unit tests** (plain JUnit, no Minecraft bootstrap needed if `ServerRules` from §4.2 decouples config): `CombatToggleData` cooldown math (including the §1.1 young-world case and sentinel handling), tag extend-vs-set semantics, `isCooldownActiveForDirection` truth table, `HudAnchor.computeXY` for all 10 anchors, `TextHelper.formatRemaining` edge cases, `msToSecondsCeil` rounding.
- **GameTests** (Forge's in-game test framework works on 1.19.2): PvP blocked/allowed matrix across `requireBoth` × attacker/victim modes, projectile and TNT attribution, tag-on-death clearing, clone-on-respawn state.
- **CI:** a GitHub Actions workflow running `./gradlew build` + tests on push/PR, publishing the jar as an artifact. The `.github/` directory exists; make sure a build workflow is in it.

### 5.2 De-duplicate the admin guard logic

`CommandRegistry.cmdAdminSet` re-implements the exact tag/cooldown pre-flight that `ToggleService.adminSet` performs, purely to produce specific error messages — two copies that must be kept in lockstep (the comment even admits it: "should be caught by the pre-flight, but defend in depth"). Have `adminSet` return a small result enum (`SUCCESS | BLOCKED_TAG | BLOCKED_COOLDOWN`) — or a record carrying the remaining time — and let the command layer map results to messages. One source of truth, same UX.

### 5.3 One throttle utility

Three hand-rolled `Map<UUID, Long>` + interval-check throttles exist (keybind rate limit, rate-limit message, blocked-PvP message). Extract a `PerPlayerThrottle(intervalMs)` helper with `tryAcquire(uuid)` and `clear(uuid)`; wire all three plus the new command-path limit (§3.1) through it, and clear them all from one place on logout.

### 5.4 Fix the layering violation: `TextHelper` lives in `server/` but is used by the client HUD

`CombatHudOverlay` imports `com.runecraft.combattoggle.server.TextHelper`, breaking the documented rule that `client/` and `server/` never reference each other. It works (no client classes in `TextHelper`), but it's exactly the kind of hole that lets a future edit sneak a server-only class onto the client path. Move `TextHelper` to `common/`.

### 5.5 Localize the hardcoded HUD strings

`"Tag: "` and `"CD: "` in `CombatHudOverlay` are the only user-facing strings not in `en_us.json`. Move them to lang keys, then invite community locale contributions (`de_de`, `fr_fr`, `ru_ru`, `zh_cn`, `pt_br` cover most of the Forge player base).

### 5.6 Metadata & build hygiene

- `mods.toml`: fill in `issueTrackerURL` (currently empty), add `displayURL`, `logoFile`, and — most usefully — `updateJSONURL` pointing at a version manifest in the repo so Forge's built-in update checker notifies operators of new releases.
- `build.gradle`: `Implementation-Timestamp: new Date()` makes builds non-reproducible; derive it from the git commit or drop it. Consider the `net.darkhax.curseforgegradle` / `modrinth-minotaur` publish plugins so releases are one command.
- `/combattoggle reload` is an alias of `resync` and does **not** reload config (the message explains this, but the name promises otherwise). Either implement a real config re-read or rename the alias in help text to avoid the trap.
- Consider Parchment mappings for parameter names during development (dev-time only, no runtime effect).

### 5.7 Documentation debt

README/CHANGELOG are excellent. For 2.0.0 add: a config-interaction matrix (the §1.7/§1.8 traps), an explicit "out of scope" section (environmental griefing, §2.3.5), and a server-operator "recommended hardening" preset (the cheese-proofing flags in one copy-pasteable TOML block).

---

## 6. Feature refinements

### 6.1 Vanilla-client UX parity (highest player-facing value)

Vanilla clients — the mod's headline audience — currently get chat lines only. All of the below are server-side and reach every client:

- **Action-bar countdowns** (`useActionBarTimers`, default true): while tagged, show `⚔ Combat tag: 0:23` on the action bar, updated once per second by the §4.5 ticker. This alone closes most of the HUD gap.
- **Title/subtitle on mode change** (`useTitleOnModeChange`, default false): brief "COMBAT MODE" / "PEACE MODE" title flash.
- **Optional boss bar** for the tag (`useBossBarTimer`, default false): a red depleting bar for the tag duration — some servers prefer it, some hate it; config it.
- **Clickable chat**: make `/combattoggle help` entries clickable (`ClickEvent.RUN_COMMAND` / `SUGGEST_COMMAND`) and add a hover-to-explain on the mode-set confirmation.

### 6.2 Public API + events (unlocks the ecosystem)

The capability was explicitly designed for this ("a future minor can expose it"). Ship in 2.0.0:

- A tiny `api/` package: `CombatToggleAPI.getMode(player)`, `isTagged(player)`, `setMode(player, mode, cause)`, plus read-only remaining-time queries.
- **Forge events** posted on the bus: `CombatModeChangeEvent.Pre` (cancellable — lets region/minigame mods veto toggles), `CombatModeChangeEvent.Post`, `CombatTagEvent` (cancellable, carries duration — lets other mods extend/shorten), `PvpBlockedEvent` (informational — lets logging/AC mods observe).
- Publish the API jar to a maven (the `publishing` block already exists; point it somewhere public or use GitHub Packages).

This is also *your own* extension point: the region support below can consume the same events.

### 6.3 Zoning & dimension rules

- `enabledDimensions` allow/deny list (e.g., disable the whole system in a creative/build world).
- `spawnSafeRadius` (default 0 = off): within N blocks of world spawn, everyone is treated as Peace (both directions) — the most-requested flavor of safe zone, implementable without a region engine.
- Anything fancier (arbitrary regions) should stay out of core and ride on the §6.2 events for claims-mod integration.

### 6.4 Admin & operator QoL

- **Multi-target selectors:** switch `EntityArgument.player()` to `players()` for `set`/`tag`/`untag`/`resetcooldown` so `@a[distance=..50]` works.
- **`/combattoggle list [combat|peace|tagged]`:** paginated overview of everyone's state — currently ops must `get` players one at a time.
- **Offline-player support** for `set`/`resetcooldown` via level playerdata (read/modify/write the capability NBT), clearly marked as requiring the player to be offline.
- **Default-mode-on-first-join** config (`defaultMode`, default `PEACE` — matches current behavior) and **reset-mode-on-every-join** option (`resetModeOnJoin`, default false) for servers that want sessions to start clean.
- **Real config reload** command (see §5.6).

### 6.5 Client HUD refinements

- Configurable timer text colors (the current red/orange are hardcoded ARGB) and a text-only mode (no icon) for minimal HUDs.
- A low-time flash/pulse on the tag readout under 5 s.
- An in-game config screen (Forge's `ConfigScreenHandler` on 1.19.2) with a live drag-to-position preview for the anchor/offset — TOML anchor math is the #1 support question this design will generate.
- Optional sound cues on mode change and tag expiry (client-side, off by default).

### 6.6 Nameplate/team refinements

- Team cleanup on `useScoreboardTeams` being turned off: currently the `ct_combat`/`ct_peace` teams linger in `scoreboard.dat` forever. Remove them (if empty) on config-off and on `/combattoggle resync`.
- Optional tab-list ordering (Combat players grouped) via team sort — free once teams are styled centrally (§4.1).

### 6.7 Balance refinements (all config-gated, defaults preserving 1.2.0 behavior)

- Separate tag durations for attacker vs victim (`combatTagSecondsAttacker` / `...Victim`, both defaulting to `combatTagSeconds`) — punishing the aggressor longer is a common server request.
- Attacker-only PvP cooldown (`cooldownAppliesToVictim`, default true = current behavior) — being attacked currently penalizes the victim's toggle freedom (§1.8 adjacent).
- Toggle warm-up (§2.5) — the general anti-cheese primitive.
- Optional "notify victim on blocked attack" (`notifyVictimOnBlockedPvp`, default false) so Peace players can know someone tried.

---

## 7. Proposed new server config keys (summary)

| Key | Default | Section |
|---|---|---|
| `combatLogAction` | `FREEZE_TAG` | §2.1 |
| `freezeCooldownOffline` | `false` | §2.1 |
| `clearTagOnDeath` | `true` | §1.3 |
| `respawnProtectionSeconds` | `10` | §1.3 |
| `revertModeOnTagExpiry` | `false` | §1.2 |
| `taggedBlockedCommands` | `["home","tp","tpa","tpaccept","spawn","warp","rtp","back"]` | §2.2 |
| `taggedBlockEnderTeleport` | `true` | §2.2 |
| `taggedBlockPortals` | `true` | §2.2 |
| `taggedBlockElytra` | `false` | §2.2 |
| `gatePotionsAndHooks` | `true` | §2.3 |
| `blockUnattributedExplosionsNearPeace` | `false` | §2.3 |
| `tagOnAttemptedHit` | `true` | §2.4 |
| `toggleWarmupSeconds` | `0` | §2.5 |
| `protectPeacePlayersPets` | `true` | §2.6 |
| `tagVictimOnlyIfInCombat` | `true` | §1.8 |
| `allowAdminBypassTag` | `true` | §1.6 |
| `combatTagSecondsAttacker` / `Victim` | inherit | §6.7 |
| `cooldownAppliesToVictim` | `true` | §6.7 |
| `useActionBarTimers` | `true` | §6.1 |
| `useTitleOnModeChange` | `false` | §6.1 |
| `useBossBarTimer` | `false` | §6.1 |
| `notifyVictimOnBlockedPvp` | `false` | §6.7 |
| `enabledDimensions` | `[]` (all) | §6.3 |
| `spawnSafeRadius` | `0` | §6.3 |
| `defaultMode` / `resetModeOnJoin` | `PEACE` / `false` | §6.4 |
| `toggleCommandRateLimitMs` | `500` | §3.1 |

All defaults are chosen so an untouched 1.2.0 config upgrades to *safer* behavior (combat-log freeze, death-clears-tag, potion/hook gating) without changing the feel of legitimate play.

---

## 8. Migration 1.2.0 → 2.0.0

- **Capability NBT:** same schema plus new fields (`tag_remaining_ticks` for the offline freeze). Migrate persisted `last_toggle_tick`/`last_pvp_tick` values of `0` to the new `-1` sentinel (§1.1). Mode, active tags, and cooldowns all carry over — unlike 1.1.x→1.2.0, nothing is dropped.
- **Server config:** all 1.2.0 keys unchanged; new keys appended with safe defaults. No operator action required.
- **Network protocol:** bump to `"2"`. Vanilla clients unaffected (acceptMissing path unchanged); 1.2.x modded clients get a clean handshake rejection and must update.
- **Commands:** all existing commands unchanged; additions only.

---

## 9. Suggested phasing

**2.0.0-alpha — correctness & anti-cheese core** (the release that matters):
§1.1 sentinel timers · §2.1 combat-log freeze · §1.3 tag-on-death · §1.2 expiry ticker + action-bar timers (§6.1) · §2.2 command/pearl/portal blocks · §3.1 unified rate limit · §4.1 team-packet fix · §5.1 unit tests + CI.

**2.0.0-beta — enforcement completeness & API:**
§2.3 potion/hook/crystal gating · §2.4 tag-on-attempt · §2.6 pet protection · §6.2 API + events · §3.2 permissions · §5.2–5.4 refactors.

**2.0.0 release — polish:**
§6.1 titles/boss bar · §6.4 admin QoL · §6.5 HUD config screen · §5.5 i18n · §5.6 metadata · docs (§5.7).

**Deferred to 2.1:** `KEEP_BODY` combat-log stand-ins, offline-player admin edits, region-mod integrations, tab-list ordering.

---

*Review basis: full source of the `forge-1.19.2` branch at commit `833ae97` — all 17 Java files, `mods.toml`, `build.gradle`, lang file, README, CHANGELOG, and CURSEFORGE listing.*
