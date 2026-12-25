# Combat Toggle Repository Audit and Improvement Roadmap

**Audit date:** 2026-08-14  
**Audited revision:** `15212c8` (`main`, version 1.2.1)  
**Scope:** all tracked Java sources, resources, build files, wrapper files, CI configuration, documentation, public API, and both HUD textures.

This document is an implementation guide, not a record of changes already made. Items are ordered to fix correctness and release integrity first, then compatibility, user experience, performance, testing, and maintainability.

## Executive summary

The source tree compiles, the two PNG assets are valid 51×19 ARGB images, the language JSON parses, and a JAR can be produced when an already-installed Gradle 8.1.1 runtime is invoked directly. However, a fresh clone is not buildable, the Gradle test task has no sources, and several runtime defects should block the next release.

The most urgent work is:

1. Restore and commit `gradle-wrapper.jar`; the documented local build and current CI command otherwise fail before Gradle starts.
2. Represent “no cooldown activity” explicitly. The current zero-valued timestamps make new players appear to have a cooldown during the first ten minutes of a new world, and `/resetcooldown` can reproduce the problem.
3. Keep the tag-expiry tracker synchronized when PvP extends an existing tag. At present, the tracker can emit `CombatTagExpiredEvent` and chat while the authoritative capability still says the tag is active.
4. Make delayed/offline damage attribution safe. A TNT damage source can retain a disconnected `ServerPlayer`; passing that detached entity to the capability getter can throw, while orphaned projectiles can instead bypass enforcement.
5. Stop `forceCombatWhileTagged` from forcing players when tagging is disabled, and define the contradictory `forceCombatWhileTagged` / `allowToggleWhileTagged` combination.
6. Preserve external scoreboard teams. Vanilla team assignment is exclusive, so the present implementation evicts players from third-party teams despite the source comment saying it does not.
7. Route every mode mutation through one service so Forge events, cancellation, team updates, messages, persistence, and client synchronization cannot diverge.

## Audit and validation baseline

### What was inspected

- 23 Java files, approximately 1,961 lines.
- `build.gradle`, `settings.gradle`, `gradle.properties`, both wrapper scripts, wrapper properties, `.gitignore`, and the GitHub Actions workflow.
- `mods.toml`, `pack.mcmeta`, all 46 English language keys, and both textures.
- `README.md`, `CHANGELOG.md`, `CLAUDE.md`, and `LICENSE`.
- Relevant Forge/Minecraft 1.20.1 source from the cached official-mappings source JAR, particularly damage ordering, capability lifetime, scoreboard membership, team update broadcasts, and `SimpleChannel.consumerMainThread`.

### Commands and results

| Check | Result |
|---|---|
| `./gradlew build` / `.\gradlew.bat build` from the repository | **Fails**: `gradle/wrapper/gradle-wrapper.jar` is absent. |
| Direct cached Gradle 8.1.1 `clean build --warning-mode all` | **Passes** in 38 seconds. |
| Gradle `test` | **NO-SOURCE**; no automated tests exist. |
| Resource processing and reobfuscation | **Pass** when direct Gradle is used. |
| Produced JAR inspection | Classes/resources are present; root `LICENSE` is absent; manifest contains a volatile build timestamp. |
| Language file | Valid UTF-8 JSON; all `Component.translatable` keys exist. `combattoggle.cmd.mode_invalid` is unused, and HUD timer labels are hard-coded English. |
| Texture inspection | Both textures are valid 51×19 32-bit ARGB PNGs and match the rendering constants. |

### Priority definitions

- **P0 — release blocker:** confirmed correctness, crash-risk, security, or build-distribution issue that should be fixed before publishing another JAR.
- **P1 — high:** materially incorrect behavior, cross-mod incompatibility, misleading UX, or avoidable server/network load.
- **P2 — medium:** robustness, API quality, administration, accessibility, documentation, and maintainability improvements.
- **P3 — optional:** larger features or refinements that are valuable after the behavioral contract is stable.

## P0: release-blocking work

### P0-1: Make a fresh checkout buildable

**Evidence:** [`.gitignore`](.gitignore#L1-L5) explicitly ignores `gradle/wrapper/gradle-wrapper.jar`, while both wrapper scripts put that file on the bootstrap classpath. [CI](.github/workflows/build.yml#L21-L25) also calls `./gradlew build`. The local failure is `ClassNotFoundException: org.gradle.wrapper.GradleWrapperMain`.

**Required changes:**

1. Remove `gradle/wrapper/gradle-wrapper.jar` from `.gitignore`.
2. Regenerate the wrapper from a trusted Gradle 8.1.1 installation or the official Forge MDK, rather than downloading a wrapper JAR from an arbitrary binary host.
3. Commit all four wrapper files: `gradlew`, `gradlew.bat`, `gradle-wrapper.properties`, and `gradle-wrapper.jar`.
4. Validate the wrapper JAR checksum. Add `gradle/actions/setup-gradle@v6` to CI; current releases perform wrapper validation as part of setup. A separate `gradle/actions/wrapper-validation@v6` job is acceptable if the project prefers explicit separation.
5. Add `.gitattributes` so `gradlew` remains LF/executable and `gradlew.bat` remains CRLF. Normalize the non-script files and remove the accidental executable bit from `gradle-wrapper.properties` and `gradlew.bat`.
6. Test from a clean clone on Windows and Linux with no system Gradle installed.

**Acceptance criteria:**

- `git check-ignore gradle/wrapper/gradle-wrapper.jar` returns no match.
- `./gradlew --version`, `./gradlew clean build`, and Windows equivalents succeed from a clean clone.
- CI performs wrapper validation and builds without relying on preinstalled Gradle.
- The wrapper JAR is the only newly tracked bootstrap binary and its provenance/checksum is documented.

Gradle explicitly expects the wrapper JAR to be version-controlled: <https://docs.gradle.org/current/userguide/gradle_wrapper.html>.

### P0-2: Eliminate the phantom cooldown for new and reset players

**Evidence:** all activity ticks default to `0` in [CombatToggleData](src/main/java/com/runecraft/combattoggle/data/CombatToggleData.java#L33-L37). [Cooldown resolution](src/main/java/com/runecraft/combattoggle/data/CombatToggleData.java#L135-L143) calculates `cooldownTicks - (nowTick - 0)`, and [`/resetcooldown`](src/main/java/com/runecraft/combattoggle/events/CommandEvents.java#L175-L184) writes zero again.

With defaults (`cooldownSeconds=600`, PvP-trigger enabled, scope `PEACE_ONLY`), a new world at tick 0 gives a new player a ten-minute computed PvP cooldown despite no PvP activity. The HUD reports it immediately; after the player enters Combat mode, returning to Peace is incorrectly blocked. Running `/resetcooldown` during the first ten minutes does not actually clear it.

**Required changes:**

1. Introduce an explicit sentinel, such as `NO_ACTIVITY_TICK = -1L`, for `lastToggleTick` and `lastPvpTick`.
2. Initialize new data with the sentinel. In `resolveCooldown`, calculate a source only when its trigger is enabled **and** its stored tick is not the sentinel.
3. Change `/resetcooldown` to restore the sentinel.
4. Add a serialized schema version. During deserialization, migrate absent fields and legacy zero values to the sentinel. Losing the practically impossible “activity happened exactly at world tick 0” case is preferable to preserving the current defect.
5. Sanitize timestamps that are ahead of `nowTick` after a world/playerdata rollback. Clamp elapsed time to zero so the remaining cooldown never exceeds the configured duration; log a debug warning rather than creating an arbitrarily long lockout.
6. Resolve cooldown once per decision and reuse the resulting snapshot, rather than allocating multiple records and potentially observing config changes between calls.

**Acceptance tests:**

- A new player at ticks 0, 1, and 11,999 has no cooldown.
- A real PvP/toggle action at tick 0 can be represented or has explicitly documented behavior.
- Resetting at ticks 0 and 100 clears both sources immediately.
- Exact deadline behavior is tested: active one tick before expiry, inactive at expiry.
- Every `CooldownScope` is tested in both transition directions.
- NBT missing the new schema fields, NBT containing old zeros, and corrupt/future ticks deserialize safely.

### P0-3: Prevent premature tag-expiry events after tag extension

**Evidence:** PvP extends each capability deadline on every hit, but [the expiry tracker is updated only when the player was not already tagged](src/main/java/com/runecraft/combattoggle/events/CombatEnforcementEvents.java#L114-L140). The [tick handler](src/main/java/com/runecraft/combattoggle/events/CombatTagTickHandler.java#L50-L65) trusts its cached deadline without rechecking `isTagged(nowTick)` or the capability deadline.

Example: a 30-second tag is applied at tick 100 and extended by another hit at tick 500. The capability deadline moves forward, but the map still contains the original deadline. At the original deadline the mod sends “expired,” marks notification complete, posts `CombatTagExpiredEvent`, and removes tracking even though toggle restrictions remain active.

**Required changes:**

1. Whenever `applyCombatTag` advances a deadline, call `CombatTagTickHandler.markTagged(uuid, newDeadline)`, regardless of whether the player was already tagged.
2. Make the tick handler self-healing. Before emitting expiry, read the live capability:
   - if it is still tagged, replace the cached entry with the live deadline and continue;
   - if its deadline was administratively cleared, remove the entry without an expiry event;
   - only otherwise send chat, set `tagExpiryNotified`, and post `CombatTagExpiredEvent`.
3. Centralize tag application in a service so PvP, `/tag`, lifecycle restoration, and future API mutations all update persistence, tracker state, events, messages, and sync consistently.
4. Clear the static tracker on server stop to protect integrated-server restarts in the same JVM.

**Acceptance tests:**

- Repeated hits before the original deadline produce no early chat/event.
- Exactly one expiry event is posted at the final extended deadline.
- `/untag` never produces a later expiry event.
- Reapplying after natural expiry produces a new, independent event.
- Login with an active tag re-registers the final deadline; login after expiry notifies once.
- A deliberately stale map entry repairs itself from capability state.

### P0-4: Make delayed-damage ownership safe across logout

**Evidence:** [`resolveAttacker`](src/main/java/com/runecraft/combattoggle/events/CombatEnforcementEvents.java#L194-L202) returns any `ServerPlayer` found in the damage source, then enforcement calls [`CombatToggleData.get`](src/main/java/com/runecraft/combattoggle/data/CombatToggleData.java#L61-L64), which throws if the capability is unavailable.

Vanilla `PrimedTnt` retains a direct owner entity reference. If its owner disconnects during the fuse, the damage source can therefore expose a detached `ServerPlayer` whose capabilities have been invalidated. This is a server-crash risk. Vanilla projectiles have the opposite problem: once their owner is removed, `Projectile#getOwner()` can return null, so the hit may bypass Combat Toggle entirely. The changelog claim that logged-out projectile owners are handled is not supported by the current resolver.

**Required changes:**

1. Never treat a `ServerPlayer` as usable merely because `instanceof` succeeds. Verify it is the currently connected player object from `server.getPlayerList().getPlayer(uuid)` before reading live capability state.
2. Add a non-throwing internal capability lookup for enforcement (`Optional<CombatToggleData>` or a result type). Keep the strict getter for programming errors in controlled call sites if desired.
3. Decide and document a delayed-damage policy:
   - **Recommended:** snapshot the responsible player UUID and combat state onto player-originated projectile/TNT entities at creation, using entity persistent data or a small attached capability. At impact/explosion, enforce against the snapshot even if the owner logged out; do not attempt to tag or cooldown an offline player.
   - **Simpler fail-closed option:** discard/cancel outstanding player-owned projectiles and primed TNT on logout.
   - **Compatibility option:** allow unattributed damage, but log it and explicitly document the loophole. This is least protective and should not be the default.
4. Bound recursive owner traversal and track visited entity UUIDs. Handle projectile → owned summon → player chains without allowing cycles.
5. Remove the unsupported changelog assertion about snow golems, or add an explicit attribution mechanism. Vanilla `SnowGolem` does not implement `OwnableEntity` and stores no creator UUID.

**Acceptance tests:**

- Player lights TNT, logs out before detonation, and a Peace target is hit: no crash and policy-consistent enforcement.
- Player shoots an arrow/trident, logs out before impact: no bypass and no capability exception.
- Online projectile, tamed entity, primed TNT, direct hit, self-hit, and nested owner chains are covered.
- Unknown/environmental damage remains unaffected.

### P0-5: Do not force Combat mode when no combat tag exists

**Evidence:** `applyCombatTag` returns immediately when `combatTagSeconds <= 0`, but [the force-combat block runs unconditionally afterward](src/main/java/com/runecraft/combattoggle/events/CombatEnforcementEvents.java#L120-L171). With `combatTagSeconds=0`, `requireBothCombatEnabled=false`, and `forceCombatWhileTagged=true`, an allowed hit against a Peace victim permanently flips that victim into Combat even though tagging is disabled.

**Required changes:**

1. Gate every automatic force transition on `data.isTagged(nowTick)`, not merely on the config flag.
2. Use the centralized state-transition service so the force attempt posts the public cancellable event, sends one consistent message, updates the team, and synchronizes only after success.
3. Test tag duration zero, config reload from positive to zero, and an expired pre-existing deadline.

**Acceptance criteria:** no player changes mode because of `forceCombatWhileTagged` unless that same player has an active tag at the decision tick.

## P1: high-priority correctness and compatibility

### P1-1: Define tagged-toggle and forced-mode semantics

The following policies currently conflict:

- [`forceCombatWhileTagged`](src/main/java/com/runecraft/combattoggle/config/CTConfig.java#L65-L67) says players are forced into Combat while tagged.
- [`allowToggleWhileTagged`](src/main/java/com/runecraft/combattoggle/config/CTConfig.java#L69-L71) can let a player toggle to Peace while tagged.
- The player packet respects `allowToggleWhileTagged`, while the admin command blocks tagged → Peace based on `forceCombatWhileTagged`, so player and admin behavior differ.
- A force transition persists after the tag expires even though the option says “while tagged.”

**Required decision and recommended behavior:**

1. Define precedence explicitly: when `forceCombatWhileTagged=true`, tagged → Peace is denied for players regardless of `allowToggleWhileTagged`; `allowToggleWhileTagged` applies only when force mode is off.
2. Detect the contradictory combination during config load and log a clear explanation of the effective policy.
3. Decide what happens after expiry:
   - either rename/document the option as “switch to Combat when tagged; player remains Combat afterward”; or
   - preferably persist `preForceMode` plus `forcedByTag`, then attempt a cancellable restore at expiry only if no player/admin change superseded it. Add an event reason such as `TAG_EXPIRED_RESTORE`.
4. Define `bypass=true` precisely. If an admin needs a durable Peace override, offer an atomic “clear tag and set Peace” command path instead of allowing a temporary state that login/respawn will undo.
5. Update config comments, README tables, help text, and tests together.

### P1-2: Centralize all mode changes and honor the public event contract

**Evidence:** PvP force transitions post `CombatToggleStateChangeEvent`, but [login force](src/main/java/com/runecraft/combattoggle/events/PlayerLifecycleEvents.java#L89-L95) and [admin `/tag` force](src/main/java/com/runecraft/combattoggle/events/CommandEvents.java#L195-L205) directly call `setEnabled(true)`. This contradicts the event Javadoc, which says it is posted immediately before a mode change, and specifically says the force reason includes login.

**Required changes:**

1. Create a server-thread-only `CombatStateService` with operations resembling:
   - `requestModeChange(player, targetMode, reason, policy)`;
   - `applyOrExtendTag(player, duration, source)`;
   - `clearTag(player, reason)`;
   - `resetCooldown(player)`;
   - `sync(player)`.
2. Return structured results (`CHANGED`, `UNCHANGED`, `DENIED_TAGGED`, `DENIED_COOLDOWN`, `CANCELLED_BY_EVENT`, etc.) so commands and packets can translate the same outcome consistently.
3. For a real mode change, post the event exactly once, mutate only if not canceled, update scoreboard/client state once, and send reason-appropriate feedback.
4. Treat setting the already-current mode as `UNCHANGED`: do not post a “state change” event, start a toggle cooldown, churn teams, or claim a change occurred.
5. Send player-facing feedback when another mod cancels a keybind transition; the current packet path silently resyncs while only the admin command explains cancellation.
6. Expand `Reason` for distinct admin-tag/login/restore paths if integrations need that distinction. Do not reuse an inaccurately named translation such as `admin_force_flipped` for non-admin PvP behavior.
7. Restrict raw setters to the data/service package or document that external integrations must not call them.

**Acceptance criteria:** every state mutation found by searching `setEnabled(` is inside the service or deserialization/clone code, and every service transition has an event-cancellation test.

### P1-3: Preserve third-party scoreboard teams and stop team packet churn

**Correctness evidence:** [TeamManager](src/main/java/com/runecraft/combattoggle/util/TeamManager.java#L128-L139) removes only a recognized Combat Toggle team, but then unconditionally calls `scoreboard.addPlayerToTeam`. Vanilla `Scoreboard#addPlayerToTeam` first removes any existing team because membership is exclusive. Factions, minigame, permission, and admin-created teams are therefore silently displaced.

**Performance evidence:** [`ensureTeamsExist`](src/main/java/com/runecraft/combattoggle/util/TeamManager.java#L51-L104) calls four mutators on each team on every assignment. Each vanilla `PlayerTeam` mutator calls `ServerScoreboard#onTeamChanged`, which broadcasts a full team update to all clients even if the value did not change. A single login/toggle can therefore broadcast eight redundant team-modification packets plus membership packets.

**Required changes:**

1. If a player is on a non-Combat-Toggle team, preserve it by default and skip assignment. Log a throttled/debug diagnostic so admins know why the indicator is absent.
2. If overriding is desired, expose an explicit conflict policy enum such as `PRESERVE_EXISTING` (default), `OVERRIDE`, and `DISABLE_NAMEPLATES`; never hide the tradeoff behind `useScoreboardTeams`.
3. If the player is already in the correct Combat Toggle team, return without remove/re-add.
4. Separate team creation/configuration from membership updates. Configure at server start, server-config reload, and `/resync`, not on every player mutation.
5. Before calling `setColor`, `setPlayerPrefix`, `setAllowFriendlyFire`, or `setSeeFriendlyInvisibles`, compare the current value and mutate only when different.
6. Validate team names (nonblank, distinct, safe length/characters) at config load. Detect a pre-existing same-named team before overwriting its prefix/color/friendly-fire settings. Track ownership with world `SavedData` or require a safe rename rather than assuming ownership.
7. Retain both old and new configured names during reload so old memberships and orphaned teams can be cleaned safely. Changing names and then disabling teams currently makes old membership hard to recognize.
8. Consider replacing scoreboard-based indicators with client-side nameplate rendering in a later protocol version. That is the only general solution that coexists with arbitrary external teams; it requires syncing visible players' modes.

**Acceptance tests:** external team preservation, already-correct-team no-op, config rename cleanup, identical-name rejection, disable cleanup, pre-existing name collision, and packet-count assertions/instrumentation.

### P1-4: Make PvP tagging reflect the final event outcome

The current tag/cooldown/force logic runs at normal priority in `LivingHurtEvent`. A different mod can cancel the event at `LOW` or `LOWEST` afterward, leaving Combat Toggle to tag and force players for damage that never occurs.

**Required changes:**

1. Decide whether a “PvP interaction” means attack attempt, pre-armor hurt, or final positive damage. Document that contract.
2. For the current “PvP damage” wording, run the tagging listener at `EventPriority.LOWEST` and skip canceled/nonpositive events. This lets normal cross-mod cancellations settle first.
3. If final post-armor damage is required, evaluate `LivingDamageEvent`; note that Forge documents armor/absorption resources as already consumed at that point. Do not move primary Peace-mode enforcement away from `LivingAttackEvent`.
4. Add a separate `tagOnBlockedOrShieldedAttempt` config only if servers need attempt-based tagging. A shielded zero-damage hit should not accidentally inherit undocumented behavior.
5. Reassess the `LivingHurtEvent` “defence-in-depth” velocity reset. It zeros pre-existing horizontal motion, and for normal `hurt()` calls vanilla knockback occurs after `actuallyHurt`, so the reset cannot reliably undo later knockback. Keep health cancellation if useful, but remove arbitrary velocity mutation or implement a source-aware solution with tests.

### P1-5: Report only actionable cooldowns in the HUD

[`status`](src/main/java/com/runecraft/combattoggle/events/CommandEvents.java#L97-L102) correctly asks whether cooldown blocks the player's next transition. The sync packet instead always sends the longest raw computed cooldown, and [the HUD always displays it](src/main/java/com/runecraft/combattoggle/client/CombatHudOverlay.java#L67-L96). Under `PEACE_ONLY`, a Peace player sees a cooldown that does not block entry to Combat; under `NONE`, everyone sees a cooldown that can never block anything.

**Required changes:**

1. Have the server send the cooldown remainder relevant to `ToggleDirection.nextFor(currentMode)`, or send an explicit `cooldownBlocksNextToggle` flag plus remainder/source.
2. Display the timer only when it constrains the next action, unless a new client option explicitly requests informational/raw timers.
3. Bump the network protocol if the packet shape changes and document the incompatibility.
4. Add an initialized state to `ClientCombatState`; hide the overlay until the first server sync rather than briefly displaying a false Peace state during login.
5. Synchronize all online players automatically after server config reload when cooldown scope/duration changes.

### P1-6: Fix queued keypresses and network-thread scheduling

**Queued input:** [ClientKeybindTick](src/main/java/com/runecraft/combattoggle/client/ClientKeybinds.java#L30-L40) returns while a GUI is open without consuming pending clicks. A V press recorded in an inventory/chat screen can therefore be consumed after the screen closes and unexpectedly toggle combat.

**Double scheduling:** [PacketHandler](src/main/java/com/runecraft/combattoggle/network/PacketHandler.java#L22-L33) registers `consumerMainThread`, which already enqueues work and marks the packet handled. Both packet handlers enqueue work and mark handled again, adding avoidable latency and obscuring thread guarantees.

**Flood amplification:** every rate-limited C2S request triggers an S2C resync, even though only the chat message is throttled. A modified client can turn a tiny empty request into continuous response traffic.

**Required changes:**

1. Consume/drain clicks while a screen is open but do not send them. Also require `mc.player`, `mc.level`, and the client connection to be non-null.
2. Send at most one toggle request per client tick; replace the `while` loop with a single consumed action after draining invalid-context clicks.
3. Keep `consumerMainThread` and execute handler logic directly, or use `consumerNetworkThread` and keep exactly one explicit `enqueueWork`; do not do both.
4. Replace the two concurrent maps with a bounded per-player token bucket or one server-thread map. Throttle both denial feedback and resync responses. Drop excessive packets silently after a limited corrective sync, and optionally log/disconnect sustained abuse.
5. Clear all limiter state on server stop as well as player logout.

**Acceptance tests:** press V repeatedly in chat/inventory then close it; no toggle occurs. Normal V has no extra tick queueing. A synthetic packet flood produces bounded outbound packets/logs and no state churn.

### P1-7: Invalidate the attached capability correctly and version its data

**Evidence:** [the provider owns a `LazyOptional`](src/main/java/com/runecraft/combattoggle/data/CombatToggleCapability.java#L81-L99), but attachment does not call `event.addListener(provider::invalidate)` and the provider has no invalidation method. Forge's capability documentation requires attached/non-owned providers to invalidate their `LazyOptional` at lifecycle end.

**Required changes:**

1. Construct the provider as a local variable, add it to the event, and register `event.addListener(provider::invalidate)`.
2. Add `Provider#invalidate()` calling `handle.invalidate()`.
3. Retain the clone `reviveCaps`/`invalidateCaps` pattern, but test both death clone and non-death clone paths.
4. Add a capability schema version and centralized validation/migration. Clamp negative/absurd deadlines and log once when repairing corrupt data.
5. Fix stale migration comments in `PlayerLifecycleEvents`: they reference a nonexistent “legacy threshold” in `deserializeNBT` and mention `Util.getMillis()` even though the new clock is game time.

Forge reference: <https://docs.minecraftforge.net/en/1.20.x/datastorage/capabilities/>.

### P1-8: Narrow runtime compatibility claims and modernize the Forge baseline carefully

[`mods.toml`](src/main/resources/META-INF/mods.toml#L21-L34) accepts any Forge `47.3.0+` and any Minecraft version from 1.20.1 up to but excluding 1.21. Forge major 48 and Minecraft 1.20.2+ are not binary-compatible promises this 1.20.1 artifact has established.

As of this audit, the official Forge 1.20.1 page lists **47.4.22 latest** and **47.4.10 recommended**, while the project compiles against 47.3.0: <https://files.minecraftforge.net/net/minecraftforge/forge/index_1.20.1.html>.

**Required changes:**

1. Set the Minecraft range to exact 1.20.1 (`[1.20.1]`) and cap Forge below major 48 (for example `[47.3.0,48)`, retaining the oldest version actually tested).
2. Add `features = { java_version = "[17,)" }` so an unsupported JVM fails with a clear loader message.
3. In a dedicated dependency-update branch, compile and run the full test matrix against Forge 47.4.10 and 47.4.22. Prefer the recommended build for the declared tested baseline unless a later fix is required.
4. Do not blindly combine the gameplay release with a ForgeGradle major upgrade. ForgeGradle 7.0.31 is current as of the audit, but it needs a separate wrapper/build migration and clean-client/server validation: <https://plugins.gradle.org/plugin/net.minecraftforge.gradle>.
5. Record the exact client/server Forge matrix in README and CI.

Forge metadata reference: <https://docs.minecraftforge.net/en/1.20.x/gettingstarted/modfiles/>.

## P2: robustness, UX, API, and maintainability

### P2-1: Improve commands and administrative feedback

1. Make bare `/combattoggle` execute the same permission-filtered help as `/combattoggle help`.
2. Expand `/get` to show friendly mode text, tag time remaining, effective next-toggle cooldown, dominant source, and whether force mode applies; avoid raw `Tagged=true` output.
3. Make no-op `/set`, `/tag`, `/untag`, and `/resetcooldown` responses truthful. Do not announce “Tagged for 30s” when a longer existing tag was left unchanged.
4. When `/tag` extends an existing deadline, report the resulting remaining time and whether the tag was new or extended.
5. Notify the target when an admin resets cooldown, or provide a config option for silent administration.
6. Replace hard-coded OP level 2 with a documented configurable permission level or Forge permission nodes, while retaining a safe OP fallback.
7. Clarify that `bypass` is subject to `allowAdminBypassCooldown` and separately define whether it bypasses tag/force policy. Rename the config if it governs more than cooldown.
8. Deprecate `/reload` with a message directing admins to `/resync`; it does not reload files.
9. Consider offline-player mutation only after the capability schema and safe playerdata access are well tested. Do not load/write player NBT on the server tick hot path.

### P2-2: Validate and cache server configuration

1. Parse `blockedDamageTypes` into an immutable `Set<ResourceKey<DamageType>>` on config load/reload. Reject or warn for invalid resource locations and duplicates instead of silently never matching them.
2. Use the cached set in the attack hot path. Avoid `List.contains`, `Optional` chains, and repeated config reads per hit.
3. Add cross-field validation/warnings for:
   - `forceCombatWhileTagged=true` with `combatTagSeconds=0`;
   - force plus allow-toggle conflict;
   - cooldown triggers enabled while `cooldownSeconds=0`;
   - `cooldownScope=NONE` with triggers enabled, if raw reporting is not intentional;
   - identical/invalid/unsafe team names;
   - both nameplate colors and prefixes disabled while team assignment remains enabled.
4. On server-config reload, schedule one server-thread reconciliation pass: rebuild caches, update teams, repair tag tracker entries if necessary, and resync affected players. Forge reload events should not directly mutate game state from an unsafe thread.
5. Add config options only with explicit migration/default behavior: default mode for new players, restore-after-tag policy, team conflict policy, and optional blocked-feedback destination.

### P2-3: Make the public API genuinely stable and complete

1. Move `ToggleDirection` into `com.runecraft.combattoggle.api` (or an API subpackage). The public method currently exposes an enum from `data`, while the class Javadoc says internal classes may change.
2. Add `getOldCombatState()` to `CombatToggleStateChangeEvent`, or clearly guarantee that querying the API during the pre-change event yields the old value.
3. Use `ServerPlayer` as the event accessor type or state explicitly why the base `Player` type is exposed despite all events being server-side.
4. Clarify that `CombatToggleAPI.isPvpAllowed(attacker, victim)` evaluates mode policy only and does not evaluate `blockedDamageTypes` without a `DamageSource`. Prefer a name such as `isModePvpAllowed`, then add a source-aware overload.
5. Provide safe mutation methods through the central service if integrations need to change mode/tags. Return structured outcomes and always post the same events as built-in commands.
6. Document main-thread requirements, event ordering (pre/post mutation), cancellation feedback responsibilities, tag extension semantics, and whether duration means full duration or incremental extension.
7. Publish a sources JAR and a usable Maven POM if the integration API is intended for other mod developers.
8. Treat enum changes and event signature changes as API-breaking; version the public API and add binary-compatibility checks before release.

### P2-4: Complete localization, timing presentation, and HUD safety

1. Replace hard-coded HUD strings `"Tag: "` and `"CD: "` with language keys. Cache `Component` values/widths per displayed second.
2. Remove the unused `combattoggle.cmd.mode_invalid` key or reuse it if literals are replaced with an enum argument.
3. Make `TextUtil.formatRemaining` round positive sub-second durations up, matching packet behavior; the current floor can show `00:00` while a restriction is still active.
4. Avoid locale-dependent `String.format` in a render-adjacent utility. Build the two-digit seconds explicitly or use a fixed locale.
5. Clamp computed HUD coordinates to the current scaled width/height. The configured range `-1024..1024` can place the indicator permanently off-screen; add a “reset HUD position” path.
6. Ensure timer text does not run off-screen at left/right anchors for long cooldowns. Clamp text independently from the icon.
7. Preserve render state defensively with balanced state changes; avoid leaving blending disabled for overlays registered after this one.
8. Offer an optional compact text/icon-only mode, opacity/scale controls, and colorblind-safe colors. The existing textures already include readable text and are not color-only, which is a good baseline.
9. Optionally show denial feedback in the action bar rather than chat to reduce history spam, with a client/server preference.

### P2-5: Improve damage attribution coverage without overpromising

1. Refactor ownership resolution into a dedicated, testable resolver returning a result such as `ONLINE_PLAYER`, `OFFLINE_PLAYER_SNAPSHOT`, or `UNATTRIBUTED`.
2. Traverse source entity, direct entity, projectile owner, TNT owner, and `OwnableEntity` owners with a small maximum depth and visited set.
3. Audit area-effect clouds, instant/lasting potion effects, fireworks, chained TNT, thorns, fire aspect/residual fire, pets/summons, and modded damage sources. Some delayed vanilla effects do not preserve a player owner; document or snapshot attribution rather than claiming universal coverage.
4. Decide whether non-damage hostile effects (slowness, weakness, fishing-hook pulls, ignition) are part of “PvP off.” If yes, add narrowly scoped Forge event handlers and compatibility tests. Do not silently expand the definition in a patch release.
5. Improve block feedback when both attacker and target are in Peace: say both requirements, rather than always choosing the target-first explanation.
6. Key feedback throttling by reason if a damage-type message should not suppress an immediately relevant mode-policy message.

### P2-6: Reduce hot-path allocations and broadcasts after correctness fixes

1. Compute `CooldownState` once per packet/command/damage decision and reuse it. A denied toggle currently resolves it several times, allocating a record each time.
2. Cache the parsed damage-type set as described above.
3. Remove `ConcurrentHashMap` from the toggle limiter if all access is guaranteed on the server thread after double-enqueue cleanup.
4. Avoid calling `ensureTeamsExist` from `updatePlayerTeam`; this is the largest avoidable network cost in normal state changes.
5. Make team membership idempotent and instrument packet counts before/after.
6. Do not optimize the tag tracker into a heap/timing wheel until profiling shows the map scan is significant. Correct stale-deadline behavior first. If large servers demonstrate cost, bucket deadlines by tick or check expiries once per second with documented one-second granularity.
7. Remove unused `TextUtil.system`, the unused local mod-bus variable in `CombatToggle`, duplicate deadline snapshots, and stale imports/comments.
8. Reconsider `org.gradle.daemon=false` for local development. Keep CI single-use behavior through CI flags while allowing developers to benefit from the daemon and build cache.

### P2-7: Make builds reproducible and metadata useful

1. Remove `Implementation-Timestamp` from the manifest or derive it from a reproducible `SOURCE_DATE_EPOCH`. It currently guarantees a different JAR hash for identical sources.
2. On Gradle 8, set `preserveFileTimestamps = false` and `reproducibleFileOrder = true` for archive tasks. Rebuild twice and compare SHA-256 hashes.
3. Include the root `LICENSE` in `META-INF/` inside the JAR.
4. Centralize mod/Minecraft/Forge versions and metadata in `gradle.properties`; expand `mods.toml` during `processResources` so `build.gradle`, manifest, metadata, README release tooling, and artifact name cannot drift.
5. Remove empty `logoFile`, `displayURL`, and `updateJSONURL` entries or populate them. Add a real mod-list logo, project URL, and issue tracker URL.
6. Enrich the mod description with the principal behavior and configuration location.
7. Set Java compiler/resource encoding explicitly to UTF-8; the repository contains Unicode punctuation and prefixes.
8. Generate sources JARs and, if publishing, configure `from components.java` rather than publishing only the bare JAR artifact.
9. Add dependency verification/locking as compatible with ForgeGradle, and use automated dependency PRs cautiously.

Gradle reproducible archive guidance: <https://docs.gradle.org/current/userguide/working_with_files.html#sec:reproducible_archives>.

### P2-8: Strengthen CI and release checks

1. Add least-privilege workflow permissions (`contents: read`).
2. Use current official actions after reviewing release notes: `actions/checkout@v6`, `actions/setup-java@v5`, `gradle/actions/setup-gradle@v6`, and `actions/upload-artifact@v4` as of the audit date. Pin full commit SHAs if supply-chain policy requires it.
3. Run `./gradlew clean build --warning-mode all` and the GameTest server task once tests exist.
4. Cache through `setup-gradle`; do not hand-roll a broad `.gradle` cache.
5. Upload test reports on failure and the reobfuscated JAR plus SHA-256 on success.
6. Add a matrix or separate jobs for Windows wrapper smoke testing and Linux build/GameTests. A Windows wrapper check would have caught the current missing bootstrap equally, while Linux preserves production CI parity.
7. Validate JSON/TOML/resources, reject duplicate language keys, and compare translation-key use in code against `en_us.json`.
8. Add a dedicated-server smoke test to catch accidental client-only class loading.
9. Add a release workflow that builds once from a tag, verifies the tag/version match, produces checksums, and attaches the exact tested artifact.

Official Gradle Actions guidance: <https://github.com/gradle/actions>.

### P2-9: Correct documentation and repository hygiene

1. Update README/CHANGELOG after behavior is fixed, not before. Known inaccurate or ambiguous claims include:
   - logged-out projectile owners are currently not reliably handled;
   - vanilla snow golems are not attributable through `OwnableEntity`;
   - third-party scoreboard teams are not preserved by assignment;
   - “full translation” excludes HUD timer labels;
   - `CombatTagExpiredEvent` is delivered on next login for an offline player, not at the actual expiry instant;
   - game-tick timers pause while the entire server is stopped, although they persist safely across restart;
   - the 1.2.1 changelog says “three new events” and then lists four.
2. Explain the difference between a player being offline while the server continues ticking and the server itself being offline.
3. Document the exact semantics matrix for `requireBothCombatEnabled`, tagging, forcing, cooldown scope, admin bypass, event cancellation, death, logout, and restart.
4. Add `CONTRIBUTING.md` with Java/Forge setup, clean-clone build commands, test commands, style, and public API compatibility rules.
5. Add a release checklist and a security/bug-report path.
6. Add an `Unreleased` changelog section and link issue/PR identifiers rather than references to a removed `REVIEW.md`.
7. Keep `CLAUDE.md`/developer notes synchronized automatically where possible; do not duplicate mutable version numbers in prose.

## P3: optional product improvements

These are enhancements rather than corrections and should follow stable semantics and tests.

1. **First-join onboarding:** one localized message explaining the current mode, V keybind, and `/combattoggle status`; persist a one-time “seen” flag.
2. **Configurable initial mode:** add a `defaultCombatMode` option with an explicit initialized flag so existing Peace players are not mistaken for new players during migration.
3. **Nameplate implementation without scoreboard teams:** sync nearby players' states and render a client-side icon/prefix. This resolves the fundamental one-team-only conflict.
4. **Sounds/action-bar feedback:** subtle configurable sounds for accepted/denied toggles and tag expiry.
5. **Admin diagnostics:** `/combattoggle debug <player>` showing stored schema, raw deadlines, effective policy, tracker deadline, team conflict, and last sync, with sensitive data avoided.
6. **Metrics hooks:** counters for allowed/blocked PvP, unattributed delayed damage, tag extensions/expiries, event cancellations, and rate-limit drops. Expose through logs or an optional integration API rather than per-hit INFO logging.
7. **Policy presets:** named config presets for “mutual opt-in,” “attacker opt-in,” and “safe-zone friendly,” expanding to explicit settings so behavior remains inspectable.

## Automated test plan

The absence of tests is the largest reason the 1.2.1 review fixes regressed into new inconsistencies. Build tests around pure policy objects first, then use Forge GameTests for event/lifecycle integration.

### 1. Extract pure policy code for fast unit tests

Move clock-independent logic into small classes that do not statically read `CTConfig`:

- `CooldownPolicy.resolve(nowTick, lastToggle, lastPvp, duration, triggers, scope, direction)`;
- `PvpPolicy.isAllowed(attackerMode, victimMode, requireBoth)`;
- `TagPolicy.apply(nowTick, oldDeadline, duration)`;
- state-transition guard evaluation.

Pass immutable config snapshots into these methods. Add JUnit 5 and table-driven tests for every boolean/enum combination and boundary tick. This removes the need to boot Forge for core arithmetic and makes config changes deterministic during a decision.

### 2. Capability and serialization tests

Cover:

- default state and explicit initialized state;
- NBT round-trip for all fields and schema version;
- migrations from legacy persistent data, current 1.2.1 NBT, missing keys, zero timestamps, negative values, and future/corrupt values;
- clone across death and non-death recreation;
- invalidation after entity lifecycle end;
- new-player default mode without altering existing players.

### 3. Tag tracker tests

Use an injectable tracker/service rather than static global state. Test new tag, extension, shorter admin request, exact expiry, stale entry repair, untag, logout/login, respawn, server stop/restart, and event exactly-once behavior.

### 4. Enforcement matrix tests

At minimum, cover:

| `requireBoth` | Attacker | Victim | Expected |
|---|---|---|---|
| true | Peace | Peace | blocked |
| true | Combat | Peace | blocked |
| true | Peace | Combat | blocked |
| true | Combat | Combat | allowed |
| false | Peace | either | blocked |
| false | Combat | either | allowed |

Repeat relevant rows for direct attacks, arrows, tridents, TNT, tamed entities, nested owners, detached owners, self-damage, blocked damage types, and unattributed environmental sources. Assert health, velocity, shield durability, tag state, cooldown state, events, messages, and outbound sync count where applicable.

### 5. Cross-mod event tests

Register synthetic listeners at different priorities to cancel `LivingAttackEvent`, `LivingHurtEvent`, and `CombatToggleStateChangeEvent`. Assert that final canceled damage does not tag/force/cooldown unless the configured policy explicitly says attack attempts count.

### 6. Commands and network tests

Test permissions, player-only failures, all no-op cases, bypass settings, same-state set, tag zero/max, tag extension reporting, reset at early world ticks, root help, and `/resync` idempotence.

For packets, test encode/decode boundaries, protocol mismatch, initialization reset, double-scheduling removal, direction-relevant cooldown sync, and rate-limit flood bounds.

### 7. Forge GameTests and smoke tests

Configure `gameTestServer` and run required GameTests in CI. Forge documents this task as exiting nonzero on required failures: <https://docs.minecraftforge.net/en/1.20.x/misc/gametest/>.

Also retain a short manual matrix for behavior difficult to automate:

- dedicated server with two real clients;
- reconnect to a different server without stale HUD state;
- GUI keypress queueing;
- third-party scoreboard team coexistence;
- config reload while players are online/tagged;
- owner logout before arrow/TNT impact;
- multiple GUI scales and HUD anchors;
- colorblind/readability check;
- Forge recommended and latest tested builds.

## Recommended implementation sequence

### Phase A — restore trust in the build

1. Fix/validate/commit the wrapper.
2. Add unit-test dependencies, CI setup/validation, UTF-8, and a clean-clone smoke job.
3. Add regression tests that fail for phantom cooldown and early tag expiry before changing implementation.

### Phase B — correct state and timer invariants

1. Add capability schema/sentinel migration.
2. Fix cooldown resolution/reset.
3. Centralize tag operations and repair expiry tracking.
4. Add capability invalidation and server-stop cleanup.

### Phase C — centralize transitions and enforcement

1. Introduce `CombatStateService` and structured outcomes.
2. Move packet, command, PvP force, admin tag, login, respawn, and expiry restore paths onto it.
3. Define force/allow/bypass/restore semantics.
4. Make damage ownership logout-safe and tag only according to the documented final-event policy.

### Phase D — fix compatibility and client truthfulness

1. Preserve external teams and make team operations idempotent.
2. Remove redundant team broadcasts.
3. Fix input draining, packet scheduling, and flood amplification.
4. Change cooldown sync/HUD semantics, localize labels, add initialization, and bump protocol if needed.

### Phase E — release engineering and polish

1. Validate/cap metadata ranges; test newer Forge 47.4.x in a separate branch.
2. Make archives reproducible, include the license, centralize version expansion, and improve mod metadata/logo.
3. Complete command/admin UX, docs, release checklist, sources publication, and optional onboarding.

## Definition of done for the next release

- A clean clone builds on Windows and Linux using only the committed wrapper.
- Unit tests and required GameTests pass in CI; `test` is no longer `NO-SOURCE`.
- New/reset players have no phantom cooldown at any world age.
- Tag extension cannot produce an early message/event, and expiration fires exactly once.
- Offline/detached TNT/projectile ownership cannot crash or bypass the documented policy.
- Force mode is never applied without an active tag.
- All real mode changes use the centralized event-aware service; canceled transitions have feedback and no side effects.
- Existing third-party teams are preserved under the default conflict policy.
- Team and rate-limit packet traffic is bounded and instrumented in tests/profiling.
- HUD cooldowns describe the next actionable toggle, all HUD text is localized, and pre-sync state is hidden.
- Capability invalidation and NBT schema migration are tested.
- Metadata claims only tested Minecraft/Forge versions, the JAR contains `LICENSE`, and two clean builds produce the same SHA-256.
- README, config comments, public API docs, protocol version, and changelog match the shipped behavior.

## External references used for the audit

- Gradle Wrapper and why its JAR is committed: <https://docs.gradle.org/current/userguide/gradle_wrapper.html>
- Official Gradle GitHub Actions: <https://github.com/gradle/actions>
- Reproducible archives: <https://docs.gradle.org/current/userguide/working_with_files.html#sec:reproducible_archives>
- Forge 1.20.1 capabilities lifecycle: <https://docs.minecraftforge.net/en/1.20.x/datastorage/capabilities/>
- Forge event priority/cancellation: <https://docs.minecraftforge.net/en/1.20.1/concepts/events/>
- Forge GameTests: <https://docs.minecraftforge.net/en/1.20.x/misc/gametest/>
- Forge mod metadata: <https://docs.minecraftforge.net/en/1.20.x/gettingstarted/modfiles/>
- Official Forge 1.20.1 downloads: <https://files.minecraftforge.net/net/minecraftforge/forge/index_1.20.1.html>
- ForgeGradle plugin releases: <https://plugins.gradle.org/plugin/net.minecraftforge.gradle>
