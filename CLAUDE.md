# Combat Toggle — Forge 1.20.1 Mod

## Quick Reference
- **Mod ID**: `combattoggle`
- **Package**: `com.runecraft.combattoggle`
- **MC**: 1.20.1 (pinned exactly) | **Forge**: 47.3.0–47.x | **Java**: 17
- **Mappings**: Official
- **Network protocol**: v4 | **Capability schema**: v2

Version numbers live only in `gradle.properties` (`mod_version`, `minecraft_version`,
`forge_version`, and the range properties). `processResources` expands them into `mods.toml` and
`pack.mcmeta`, so never hard-code a version anywhere else — including in prose here.

## Build
- `./gradlew build` — compile, test, verify resources, produce the JAR
- `./gradlew compileJava` — compile only
- `./gradlew test` — unit tests (plain JUnit 5; no Forge boot)
- `./gradlew check` — tests + `verifyTranslations` + `verifyServerSafety`

The Gradle wrapper JAR **is committed** and must stay committed; see `docs/BUILDING.md` for its
provenance and checksum. Two clean builds produce a byte-identical JAR.

## Key Dependencies
- Forge only (no external mod dependencies)
- JUnit 5 for tests

## Architecture

```
api/      Public contract: CombatToggleAPI, 4 events, ToggleDirection/CooldownScope/CooldownSource,
          result types. Stable — changes here are breaking changes.
policy/   Pure decision logic. No Minecraft imports, no static config reads, no clock access.
data/     Player capability + NBT schema and migrations.
config/   Config specs + the validated immutable ServerSettings snapshot.
server/   Server-thread services: CombatStateService, CombatTagTracker, ToggleRateLimiter,
          DamageAttribution, TeamOwnershipData, CombatMetrics.
events/   Forge subscribers. Thin — they translate events into service calls.
network/  Packets (common code only).
client/   Client-only. Nothing outside this package may import client classes.
util/     GameClock, TextUtil, TeamManager.
```

## Invariants worth not breaking

- **All mode/tag mutation goes through `CombatStateService`.** It is the only place that keeps the
  event, the state write, the nameplate, the message, and the client sync consistent. A
  `setEnabled` call outside `data`/the service is a bug.
- **Decision logic lives in `policy/`** and takes an immutable `PolicySettings` snapshot, so it is
  unit-testable without Forge and a config reload cannot land mid-decision.
- **Read config via `CTConfig.server()`**, never `.get()` on a spec value at runtime.
- **Resolve `CooldownState` once per decision** and reuse it for the decision, the message, and the
  packet.
- **Use `GameClock.now()`** — always the overworld clock, never the player's current dimension.
- **"Never happened" is a sentinel (`-1`), not `0`**, for activity ticks and tag deadlines. Zero
  meant both, which is what produced the phantom cooldown.
- **Client isolation**: cross the boundary with `DistExecutor`; `verifyServerSafety` enforces it.
- **Every user-facing string is a translation key**; `verifyTranslations` enforces both directions.
  `/combattoggle debug` is the one deliberate exception.

## Persistence
- Player state is a Forge capability (`CombatToggleCapability.CAPABILITY` → `CombatToggleData`),
  attached to every `Player`. `get(player)` returns the same instance for that player's lifetime;
  `find(player)` is the non-throwing lookup for possibly-detached entities.
- The provider invalidates **and re-arms** its `LazyOptional`: `reviveCaps()` only flips a flag, so a
  permanently dead handle would make the death-clone copy silently do nothing.
- Team ownership is world `SavedData` (`TeamOwnershipData`), which is what makes rename cleanup and
  collision detection possible.
- All persisted timers are game ticks. Game time does not advance while the server is stopped.

## Where the rules are written down
- `docs/SEMANTICS.md` — the behavioural contract, including what the mod does **not** cover.
- `CONTRIBUTING.md` — architecture rules, testing expectations, API compatibility policy.
- `docs/BUILDING.md`, `docs/RELEASING.md` — toolchain, wrapper, reproducibility, release checklist.

Update `docs/SEMANTICS.md` in the same change as any behavioural change.
