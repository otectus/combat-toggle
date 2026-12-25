# Combat Toggle

A lightweight, server-first Minecraft mod that gives players **mutual-consent PvP** (**Peace** vs.
**Combat** mode) alongside **PvP regions and arenas**, **admin-only and permission-gated toggle
controls**, **group/team friendly-fire policies**, **pet/mount and indirect-damage protection**,
and **combat-logging safeguards**.

## Supported Platforms (v2.1.0)

| Platform | Minecraft | Loader | Java | Output JAR |
|---|---|---|---|---|
| **Forge 1.19.2** | `1.19.2` | Forge `43.0.0+` | 17+ | `combattoggle-forge-1.19.2-2.1.0.jar` |
| **Forge 1.20.1** | `1.20.1` | Forge `47.3.0 – 47.x` | 17+ | `combattoggle-forge-1.20.1-2.1.0.jar` |
| **NeoForge 1.21.1** | `1.21.1` | NeoForge `21.1.248 – 21.1.x` | 21+ | `combattoggle-neoforge-1.21.1-2.1.0.jar` |

**Server-installable — optional client mod on all three platforms.** Vanilla clients and modded
clients without Combat Toggle can join freely, use `/ct`, `/combat`, `/peace`, `/combattoggle status`,
and see live action-bar countdowns. Installing the mod client-side adds an on-screen effective-mode
HUD, region/lock/timer cues, and a rebindable toggle key (<kbd>V</kbd>).

## Installation

1. Drop the matching `2.1.0` JAR for your loader and Minecraft version into your server's `mods/` folder.
2. *(Optional)* Install the same JAR on clients for the HUD and keybind.
3. Launch. Server configuration generates at `<world>/serverconfig/combattoggle-server.toml`.

> **Upgrading from 2.0.0?** All 2.0.0 config keys, platform defaults, regions, and player modes
> carry forward automatically (schema v2 → v3). See [`docs/ARENAS_AND_ADMIN_GUIDE.md`](docs/ARENAS_AND_ADMIN_GUIDE.md)
> for upgrade notes, 5-minute arena setup, and six ready-to-use server recipes.

## Documentation

Full guides for players, server operators, and pack authors live in [`docs/`](docs/README.md):

- **[Arenas, Groups, Permissions & Recipes (2.1.0)](docs/ARENAS_AND_ADMIN_GUIDE.md)** — 5-minute arena setup, 6 sample configs, authoritative precedence table, combat-logging invariants, and platform parity matrix
- [Documentation Hub](docs/README.md) — index of all player and server/pack-maker guides
- [Getting Started](docs/GETTING_STARTED.md) — requirements, controls, and first 10 minutes walkthrough
- [PvP, Tags & Cooldowns](docs/PVP_AND_TAGGING.md) — mode rules, attacker attribution, tagging, cooldown scopes, and anti-cheese/regions
- [HUD & Nameplates](docs/HUD_AND_NAMEPLATES.md) — badges, timers, anchors, scoreboard teams, and vanilla feedback
- [Commands](docs/COMMANDS.md) · [Configuration](docs/CONFIGURATION.md) · [Compatibility & Ports](docs/COMPATIBILITY.md) · [Pack Authors & API](docs/PACK_AUTHORS.md) · [FAQ](docs/FAQ.md)

## Key Features

- **Single authoritative PvP policy engine** — melee, projectiles, potions, lingering clouds,
  fishing hooks, explosions, pet AI targeting, API queries, and HUD all consult one precedence chain.
- **Named PvP regions & arenas** — `FORCE_PEACE`, `FORCE_COMBAT` (same-arena boundary enforcement
  preserving personal Peace preference), `OPTIONAL_CONSENT`, `NORMAL`, and optional `arenaOnlyWorld`
  preset, spatially indexed for O(1) lookups with vanilla-client `pos1`/`pos2` creation.
- **Admin-only mode & granular permissions** — `SELF_SERVICE`, `PERMISSION_GATED`, and `ADMIN_ONLY`
  enforced across commands, keybinds, and API; Forge/NeoForge `PermissionAPI` nodes separating
  `combattoggle.admin.bypass` from `combattoggle.admin.set`.
- **Groups, teams & friendly fire** — admin-managed groups (`/combattoggle group`), vanilla
  scoreboard teams, and optional soft FTB Teams integration; Combat Toggle's own visual nameplate
  teams are never treated as groups and foreign teams are preserved by default.
- **Pet/mount & anti-exploit hardening** — protects tamed pets, horses/mounts, offline owners' pets,
  and supported modded summons (Ars Nouveau, Iron's Spells, Recruits), suppressing unauthorized pet
  PvP targeting while leaving normal PvE unaffected.
- **Combat logging & escape guards** — `NONE`, `FREEZE_TAG`, `KILL`, and hardened `KEEP_BODY`
  (respecting `keepInventory`, preventing inventory dupes/loss), plus optional warm-up, respawn
  protection, and tagged escape restrictions.
- **Public integration API & 6 locales** — `CombatToggleAPI`, cancellable & informational events,
  and full `en_us`, `de_de`, `fr_fr`, `pt_br`, `ru_ru`, `zh_cn` localization.

## Player commands

| Command | Description |
|---|---|
| `/combattoggle` | Show the commands you can run |
| `/combattoggle status` | Your mode, combat tag, and any cooldown that restricts you |
| `/combattoggle help` | Same as the bare command |

## Admin commands

All require permission level `adminPermissionLevel` (default 2), checked per invocation.

| Command | Description |
|---|---|
| `/combattoggle get <player>` | Full state: mode, tag, effective cooldown and its source, whether force-combat applies |
| `/combattoggle set <player> <combat\|peace> [bypass]` | Set a player's mode. See [bypass](#what-bypasstrue-does) below |
| `/combattoggle resetcooldown <player>` | Clear both cooldown sources |
| `/combattoggle tag <player> [seconds]` | Apply or extend a combat tag (1–3600 s) |
| `/combattoggle untag <player>` | Clear a tag without firing the expiry notification |
| `/combattoggle resync` | Reconcile scoreboard teams and resync everyone online |
| `/combattoggle debug <player>` | Dump raw state, effective policy, and counters for a bug report |

Every mutating command reports what actually happened. Setting a player to the mode they are already
in says so rather than claiming a change; a tag request shorter than the tag already running reports
that nothing moved.

### What `bypass=true` does

Exactly two things:

1. Skips the cooldown gate — only if `allowAdminBypassCooldown` is `true`.
2. Skips the force-combat-while-tagged gate. When it uses that to put a tagged player into Peace it
   **also clears their tag**, so the change is not undone by the next hit, respawn, or login.

It does not override another mod cancelling the change.

## Configuration

Server settings: `<world>/serverconfig/combattoggle-server.toml` (per world).
Client settings: `config/combattoggle-client.toml` (per client).

Contradictory or ineffective combinations are detected at load and logged with their *effective*
behaviour, so an unexpected setting explains itself in the log.

### Combat and tagging

| Setting | Default | Description |
|---|---|---|
| `combatTagSeconds` | `30` | Tag duration after a PvP interaction. `0` disables tagging. |
| `requireBothCombatEnabled` | `true` | Both players must be in Combat mode. With `false`, only the attacker's mode matters and Peace mode is **not** protective. |
| `forceCombatWhileTagged` | `true` | Switch a tagged player into Combat and hold them there. Takes precedence over `allowToggleWhileTagged`. |
| `allowToggleWhileTagged` | `false` | Let a tagged player reach Peace. No effect while `forceCombatWhileTagged` is on. |
| `restoreModeAfterTag` | `true` | Return a force-flipped player to their previous mode at expiry, unless they chose a mode meanwhile. |
| `defaultCombatMode` | `false` | Mode for a player's first ever join. Applied once. |
| `blockedDamageTypes` | `[]` | Damage types always blocked between players, e.g. `["minecraft:magic"]`. Validated at load. |

### Cooldowns

| Setting | Default | Description |
|---|---|---|
| `cooldownSeconds` | `600` | Cooldown duration. `0` disables cooldowns. |
| `cooldownTriggersOnToggle` | `false` | Start a cooldown when a player switches mode |
| `cooldownTriggersOnPvp` | `true` | Start a cooldown on PvP damage |
| `cooldownScope` | `PEACE_ONLY` | Which direction is blocked: `PEACE_ONLY`, `COMBAT_ONLY`, `BOTH`, `NONE` |
| `allowAdminBypassCooldown` | `true` | Whether `bypass=true` may skip the cooldown gate |

### Administration

| Setting | Default | Description |
|---|---|---|
| `adminPermissionLevel` | `2` | Level required for admin subcommands (0–4) |
| `announceAdminActionsToTarget` | `true` | Tell players when an admin changes their state |
| `sendWelcomeMessage` | `true` | One-off explanation on a player's first join |
| `playToggleSounds` | `true` | Confirmation sounds for accepted and refused toggles |

### Nameplates

| Setting | Default | Description |
|---|---|---|
| `useScoreboardTeams` | `true` | Use vanilla teams for nameplate indicators |
| `teamConflictPolicy` | `PRESERVE_EXISTING` | What to do when another mod already owns a player's team: `PRESERVE_EXISTING` or `OVERRIDE` |
| `useEmojiPrefixes` | `true` | Show nameplate prefixes |
| `combatEmoji` / `peaceEmoji` | `⚔ ` / `☕ ` | The prefixes. BMP Unicode only |
| `useNameplateColors` | `true` | Colour nameplates red (Combat) / blue (Peace) |
| `combatTeamName` / `peaceTeamName` | `ct_combat` / `ct_peace` | Team names. Validated; must differ |

### Client

| Setting | Default | Description |
|---|---|---|
| `showHud` | `true` | Show the mode indicator |
| `compactHud` | `false` | Use the small icon-only badge |
| `showHudTimers` | `true` | Show countdowns beneath the badge |
| `showInformationalCooldown` | `false` | Also show cooldowns that do not restrict your next switch |
| `hudAnchor` | `CENTER` | `LEFT`, `CENTER`, or `RIGHT` |
| `hudXOffset` / `hudYOffset` | `0` / `6` | Offsets in pixels. Clamped on screen, so the badge cannot be lost |
| `hudOpacityPercent` | `100` | Badge opacity (10–100) |

## Behavioural contract

[`docs/SEMANTICS.md`](docs/SEMANTICS.md) states the exact rules: the full PvP matrix, what counts as
an attacker (**and what does not**), where enforcement runs in the event chain, tag and force
precedence, cooldown scope, admin bypass, event cancellation, and lifecycle behaviour across death,
logout, and restart. Read it before filing a bug — several behaviours that look surprising are
specified there.

## Mod integration

`com.runecraft.combattoggle.api` and `...api.events` are the stable contract. Every other package is
internal. All API calls must be made on the server thread.

### Querying

```java
import com.runecraft.combattoggle.api.CombatToggleAPI;
import com.runecraft.combattoggle.api.ToggleDirection;

boolean inCombat  = CombatToggleAPI.isInCombatMode(player);
boolean tagged    = CombatToggleAPI.isCombatTagged(player);
long    tagMs     = CombatToggleAPI.getCombatTagRemainingMs(player);

// Mode policy only -- does not consider the damage-type denylist.
boolean modeOk    = CombatToggleAPI.isModePvpAllowed(attacker, victim);
// The whole question, for a specific hit.
boolean hitOk     = CombatToggleAPI.isPvpAllowed(attacker, victim, damageSource);

// "Is there a cooldown?" and "am I restricted?" are different questions.
boolean blocked   = CombatToggleAPI.isCooldownBlockingNextToggle(player);
boolean toPeace   = CombatToggleAPI.isCooldownActive(player, ToggleDirection.TO_PEACE);
```

### Mutating

These run the same path as the built-in commands: same guards, same events, same nameplate update,
same client sync. Do not write state through internal classes — nothing else would be told.

```java
ModeChangeResult result = CombatToggleAPI.setCombatMode(player, true);
if (result.outcome() == ModeChangeOutcome.DENIED_COOLDOWN) {
    // result also carries the remainder and its source, so you can explain it
}

TagChangeResult tag = CombatToggleAPI.applyCombatTag(player, 20 * 30L);
CombatToggleAPI.clearCombatTag(player);
```

### Events

| Event | Fires | Cancelable |
|---|---|---|
| `CombatToggleStateChangeEvent` | Before **every** real mode change. Carries old state, new state, and a `Reason` | **Yes** |
| `CombatTagAppliedEvent` | When a tag deadline moves. `getOutcome()` separates a fresh tag from an extension | No |
| `CombatTagExpiredEvent` | When a tag elapses, once. `isDeferred()` is true for the catch-up on login after an offline expiry | No |
| `CombatLoggedOutEvent` | On disconnect, with the remaining tag. `isCombatLog()` is the canonical signal | No |

```java
@SubscribeEvent
public void onModeChange(CombatToggleStateChangeEvent e) {
    if (e.isNewCombatState() && insideSafeZone(e.getServerPlayer())) {
        e.setCanceled(true);   // the player is told the change was refused
    }
}

@SubscribeEvent
public void onCombatLog(CombatLoggedOutEvent e) {
    if (e.isCombatLog()) applyPenalty(e.getServerPlayer());
}
```

## Building

```bash
git clone https://github.com/otectus/combat-toggle.git
cd combat-toggle
./gradlew build          # Linux/macOS
.\gradlew.bat build      # Windows
```

No system Gradle needed — the wrapper is committed. Output: `build/libs/combattoggle-2.0.0.jar`.

Two clean builds of the same source produce a byte-identical JAR. See
[`docs/BUILDING.md`](docs/BUILDING.md) for the toolchain, wrapper provenance and checksum, and
[`CONTRIBUTING.md`](CONTRIBUTING.md) for development workflow.

## Upgrading from 1.x

2.0.0 is a breaking release.

**Network.** Protocol v3 → v4. Clients on 1.x are refused at handshake with a version message.
Update clients and server together.

**Player data.** Capability schema v1 → v2, migrated automatically on load:

- Modes are preserved.
- A running combat tag is preserved.
- Legacy zero timestamps become an explicit "never" — which is what removes the phantom cooldown new
  players used to carry on a fresh world.
- Existing players are marked as already initialised and already welcomed, so they get neither the
  first-join mode assignment nor the welcome message.

**Config.** New options: `restoreModeAfterTag`, `defaultCombatMode`, `teamConflictPolicy`,
`adminPermissionLevel`, `announceAdminActionsToTarget`, `sendWelcomeMessage`, `playToggleSounds`,
and the client options `compactHud`, `showInformationalCooldown`, `hudXOffset`, `hudOpacityPercent`.
All existing options keep their names and defaults. New options default to the previous behaviour
except `restoreModeAfterTag`, which is new behaviour (see `docs/SEMANTICS.md` §4.2).

**API.** `ToggleDirection`, `CooldownScope`, and `CooldownSource` moved from
`com.runecraft.combattoggle.data` to `com.runecraft.combattoggle.api`. `isPvpAllowed(attacker,
victim)` is now `isModePvpAllowed`, with a source-aware `isPvpAllowed(attacker, victim, source)`
added. `CombatToggleStateChangeEvent` gained `getOldCombatState()` and its constructor now takes the
old state. Recompilation is required.

**Behaviour.** Several fixes change what the mod does, not just how. The significant ones are the
tag/force gating, the cooldown display rules, and scoreboard team conflicts — all listed in
[`CHANGELOG.md`](CHANGELOG.md) and specified in [`docs/SEMANTICS.md`](docs/SEMANTICS.md).

## Known limitations

- **One nameplate, one team.** Vanilla team membership is exclusive, so Combat Toggle nameplates and
  another team-managing mod cannot both apply. `teamConflictPolicy` chooses; it does not solve.
- **Some indirect damage is unattributable.** Vanilla snow golems, area-effect clouds, and certain
  chained effects do not retain a player owner. See `docs/SEMANTICS.md` §2.1 for the full list.
- **Offline expiry is deferred.** A tag that elapses while a player is disconnected notifies on
  their next login, not at the instant it ran out.
- **Timers pause with the server.** Game time does not advance while the server is stopped.
- **`/combattoggle debug` is unlocalised.** Diagnostic output uses stable field names on purpose.
- **Commands target online players only.**

## Reporting problems

Include the output of `/combattoggle debug <player>`, your server config, and the Forge log. See
[`SECURITY.md`](SECURITY.md) for security-sensitive reports.

## License

[GPL-3.0](LICENSE)

## Credits

Developed by Runecraft.
