# Contributing to Combat Toggle

## Getting set up

You need a JDK 17. Everything else comes from the committed Gradle wrapper.

```bash
git clone https://github.com/otectus/combat-toggle.git
cd combat-toggle
./gradlew build             # first run downloads and decompiles Minecraft; later runs are seconds
./gradlew genIntellijRuns   # or genEclipseRuns
```

See [`docs/BUILDING.md`](docs/BUILDING.md) for the toolchain and the wrapper's provenance.

## Before opening a pull request

```bash
./gradlew clean build --warning-mode all
```

That compiles, runs the unit tests, and runs `verifyTranslations` and `verifyServerSafety`. All three
must pass. If you touched behaviour that a real client can see, also run `./gradlew runClient`
against `./gradlew runServer` — the manual matrix in [`docs/RELEASING.md`](docs/RELEASING.md) lists
what is worth checking by hand.

## Architecture

The layering exists to keep behaviour testable and to make sure the mod can only change state one
way.

```
api/        Public contract. Stable; changes here are breaking changes.
policy/     Pure decision logic. No Minecraft imports, no static config reads, no clock access.
data/       The player capability and its NBT schema and migrations.
config/     Config specs plus the validated immutable ServerSettings snapshot.
server/     Server-thread services: state mutation, tag tracking, rate limiting, attribution.
events/     Forge event subscribers. Thin; they translate events into service calls.
network/    Packets. Common code only.
client/     Everything client-only. Nothing outside this package may import client classes.
util/       Shared helpers.
```

### Rules worth knowing before you change something

**All mode and tag mutation goes through `CombatStateService`.** A mode change is five things that
must happen together: post the cancellable event, write the state, update the nameplate, tell the
player, sync the client. Callers that open-code a subset are how integrations end up being lied to.
If you find yourself calling `CombatToggleData.setEnabled` outside `data` or the service, that is the
bug.

**Decision logic belongs in `policy/`.** That package imports nothing from Minecraft, which is what
lets the whole rule table be unit-tested without booting Forge. Config arrives as an immutable
`PolicySettings` snapshot rather than being read statically, so a reload cannot land halfway through
a decision.

**Resolve state once per decision.** Take one `CooldownState` and reuse it for the decision, the
message, and the sync packet. Re-reading can produce three different answers to the same question.

**Read config through `CTConfig.server()`.** Do not call `.get()` on a `ForgeConfigSpec` value at
runtime; the snapshot is coherent and pre-parses expensive values.

**Use `GameClock.now()` for timers.** Always the overworld clock, never the player's current
dimension — a player walking into the Nether must not change whether their tag is still running.

**Client isolation.** Nothing outside `client/` may import a client-only class. Cross the boundary
with `DistExecutor`, keeping the reference inside a lambda a dedicated server never invokes.
`verifyServerSafety` enforces this.

**Every user-facing string is a translation key.** `verifyTranslations` fails the build for a key
used but not declared, declared but unused, or duplicated. The one deliberate exception is
`/combattoggle debug`, whose output is diagnostic and uses stable field names on purpose.

## Testing

Tests live in `src/test/java` and run as plain JUnit 5 — no Forge, no game.

Put new logic in `policy/` where it can be tested directly. The suite covers the cooldown table, the
PvP matrix, tag arithmetic, the transition guard, NBT round-trips and migrations, and the tag
tracker's state machine.

Two habits keep the suite useful. **Write the failing test first** for a bug fix — the 1.2.1 review
fixes regressed into new inconsistencies precisely because there was nothing to catch them. And
**say why a case matters** in the test name or a comment, so a future reader can tell a deliberate
guarantee from an accident.

## Public API compatibility

`com.runecraft.combattoggle.api` and `...api.events` are the stable contract. Everything else is
internal and may change in any release.

These are **breaking** and require a major version bump:

- removing or renaming a public API method, or changing its signature;
- adding, removing, or reordering an enum constant in an API enum;
- changing an event constructor or accessor signature;
- changing the network protocol wire format (bump `PacketHandler.PROTOCOL` and document it);
- changing the capability NBT schema without a migration path (bump `StateMigration.CURRENT_SCHEMA`
  and add the migration **and** its tests).

If you add a config option, state its migration behaviour and default explicitly, and make the
default preserve existing behaviour unless the change is the point.

## Style

Match what is already there:

- Comments explain **why**, not what. If a line looks odd but is deliberate, say what goes wrong
  without it — most comments here exist because the obvious alternative was tried and was a bug.
- Javadoc on public types and on anything whose behaviour is not obvious from the signature.
- 4-space indent, no tabs. UTF-8 everywhere.
- No wildcard imports.

## Documentation

Update docs in the same change as the behaviour, not afterwards:

- [`docs/SEMANTICS.md`](docs/SEMANTICS.md) — the behavioural contract. Any rule change lands here.
- [`README.md`](README.md) — features, config tables, integration examples.
- [`CHANGELOG.md`](CHANGELOG.md) — add to `Unreleased`.

Claims in docs are checked against the code during review. Do not describe coverage the mod does not
have; the "Known limitations" and "Deliberately out of scope" sections exist so that being honest
about a gap is easy.

## Reporting bugs

Include the output of `/combattoggle debug <player>`, your `combattoggle-server.toml`, the Forge log,
and your Minecraft/Forge/Combat Toggle versions. For security-sensitive reports see
[`SECURITY.md`](SECURITY.md).
