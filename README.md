# Combat Toggle (1.19.2 — v2.1.0)

A lightweight, server-first Minecraft Forge mod that lets players toggle between **Peace** and **Combat** mode, controlling who can engage in PvP. Features a single authoritative PvP policy engine, named PvP regions and arenas (`FORCE_PEACE`, `FORCE_COMBAT`, `OPTIONAL_CONSENT`, `NORMAL`, plus `arenaOnlyWorld`), admin-only and permission-gated toggle policies, group/team friendly-fire rules, pet/mount AI targeting and anti-cheese enforcement, combat logging safeguards, a public API, an optional client-side HUD, and **server-installable** deployment — vanilla clients can join servers running this mod, use `/ct` to toggle, and see live combat-tag countdowns on their action bar without installing anything.

## Requirements

- Minecraft 1.19.2
- Forge 43.0.0+
- Java 17

## Installation

1. Install [Minecraft Forge](https://files.minecraftforge.net/) for 1.19.2.
2. Drop `combattoggle-forge-1.19.2-2.1.0.jar` into the `mods/` folder.
3. Launch.

See [`docs/ARENAS_AND_ADMIN_GUIDE.md`](docs/ARENAS_AND_ADMIN_GUIDE.md) for the 5-minute arena setup, six configuration recipes, and authoritative policy precedence, and [`CHANGELOG.md`](CHANGELOG.md) for full 2.1.0 changes.

The mod is **server-side optional**: install it on your dedicated server and players can use `/ct` from a vanilla client. Players who also install it client-side get a HUD indicator, on-screen timers, a `V` keybind, and an in-game settings screen on top. Players without it are told once, on join, that it exists — see [Client-side mod notice](#client-side-mod-notice).

## Player commands

All of these work the same whether you have the mod installed client-side or not.

| Command | Effect |
|---|---|
| `/ct` | Toggle Combat ↔ Peace mode |
| `/combat` | Set yourself to Combat mode |
| `/peace` | Set yourself to Peace mode |
| `/combattoggle status` | View your mode, tag, cooldown, pending change, and respawn protection |
| `/combattoggle client` | Show what the optional client-side mod adds, with a download link |
| `/combattoggle help` | List every command you can run (clickable, filtered by permission) |

## Admin commands

Require OP level 2 by default, or the matching permission node (see [Permissions](#permissions)).

| Command | Effect |
|---|---|
| `/combattoggle get <player>` | View a player's mode, tag, cooldown, and whether they have the client mod |
| `/combattoggle set <players> <combat\|peace> [bypass]` | Force-set modes. Accepts selectors (`@a[distance=..50]`). `bypass=true` overrides the cooldown and tag guards. |
| `/combattoggle resetcooldown <players>` | Clear both toggle and PvP cooldowns |
| `/combattoggle tag <players> [seconds]` | Set a combat tag to exactly this duration (1–3600s; default = `combatTagSeconds`) |
| `/combattoggle untag <players>` | Remove a combat tag |
| `/combattoggle list [combat\|peace\|tagged] [page]` | Paginated overview of everyone online |
| `/combattoggle resync` | Refresh scoreboard teams + sync HUD state for everyone online |
| `/combattoggle reload` | Re-apply the server config to live state |
| `/combattoggle region ...` | Manage PvP regions — see [Regions](#regions) |
| `/combattoggle offline <name> ...` | Edit a player who is not connected — see [Offline edits](#offline-player-edits) |

## What's enforced

Combat Toggle gates PvP at `LivingAttackEvent` (primary) and `LivingHurtEvent` (defence in depth), and resolves the responsible player through direct hits, projectiles, primed TNT, and owned entities. On top of that, 2.0.0 closes the paths that produce no attributable damage event at all:

| Vector | How it's handled |
|---|---|
| Melee, bows, tridents, pets attacking | Standard attacker resolution |
| **Splash / lingering potions** | `gatePotionsAndHooks` — a harmful potion that would land on a protected player is nullified; lingering-cloud effects are denied per-victim |
| **Fishing rods** | `gatePotionsAndHooks` — the bobber cannot attach to a protected player, so nobody gets yanked off a cliff |
| **End crystals, TNT minecarts, respawn anchors, beds** | `ExplosionEvent.Detonate` removes protected players from the affected list; recent interactions are credited to whoever caused them |
| **Pets and mounts** | `protectPeacePlayersPets` — hits resolve to the owner, or to whoever is riding |
| **Post-respawn spawn-camping** | `respawnProtectionSeconds` — a brief window that ends the moment the protected player attacks |

### Out of scope

These are **not** covered, deliberately, and the mod does not pretend otherwise:

- **Environmental and indirect kills** — lava placement, flint & steel, cactus and anvil traps, piston suffocation, drowning someone in a hole. This is grief-protection territory and belongs to a claims mod; a PvP-flag mod that half-covered it would create false confidence.
- **Riptide already in flight.** `taggedBlockRiptide` refuses the trident *use*, but a spin attack that has already started is not interrupted. Best-effort on 1.19.2.
- **Damage from other mods that bypasses both `LivingAttackEvent` and `LivingHurtEvent`.** Nothing can gate what never fires an event.

## Combat logging

Through 1.2.0, disconnecting was a complete escape: tick deadlines keep advancing while a player is offline, so a tagged player who was losing could log out, wait out the tag in real time, and log back in clean. `combatLogAction` fixes that:

| Value | Behaviour |
|---|---|
| `NONE` | 1.2.0 behaviour — the tag keeps expiring while offline. Not recommended; the mod warns at startup. |
| `FREEZE_TAG` | **Default.** The remaining tag is stored at logout and re-applied on login. Offline time stops counting. Cheap, non-punitive, and it kills the exploit outright. |
| `KILL` | Kill the player on logout while tagged; the inventory drops where they stood. |
| `KEEP_BODY` | Leave a lootable stand-in holding their inventory for the remaining tag duration. If it's killed, the loot drops and they come back empty-handed; if it expires or they reconnect first, they get everything back. Only players can destroy a body — sunlight and wandering mobs cannot. |

Opponents still in the fight are told when someone combat-logs (`announceCombatLog`).

## Escape restrictions

Applied only while combat-tagged, and all opt-out:

| Key | Default | Blocks |
|---|---|---|
| `taggedBlockedCommands` | `["home","tp","tpa","tpaccept","spawn","warp","rtp","back"]` | Matching root commands. The single highest-value setting if you also run an essentials-style mod. |
| `taggedBlockEnderTeleport` | `true` | Ender pearls and chorus fruit |
| `taggedBlockPortals` | `true` | Nether/End portal travel |
| `taggedBlockElytra` | `false` | Elytra flight |
| `taggedBlockRiptide` | `false` | Riptide trident use (best-effort) |

## Regions

Cuboid zones with their own PvP rule, stored per-dimension in the world save. No third-party dependency, and claims mods can still veto through the [API events](#api-for-mod-developers).

```
/combattoggle region add <name> <from> <to> <peace|combat|normal> [priority]
/combattoggle region remove <name>
/combattoggle region list
/combattoggle region info <name>
/combattoggle region here
```

- `peace` — everyone inside is treated as Peace in both directions, and nobody is combat-tagged there, so a safe zone can never trap someone in Combat.
- `combat` — everyone inside is treated as Combat regardless of their own mode.
- `normal` — an explicit carve-out that overrides a lower-priority region (an arena inside a safe-zoned spawn town).

Overlaps resolve by highest `priority` first. Servers that define no regions pay a single integer check on the damage path.

For a simple spawn bubble you don't need regions at all — set `spawnSafeRadius`.

## Offline player edits

```
/combattoggle offline <name> <get|combat|peace|resetcooldown|untag>
```

Reads and writes `playerdata/<uuid>.dat` directly, so a stuck cooldown can be fixed without waiting for the player to reconnect. It refuses if the player is currently online (their in-memory state would overwrite the edit on their next save), copies the original to `<uuid>.dat_ct_bak` first, and replaces the file atomically.

## Client-side mod notice

When a player joins whose client does **not** have Combat Toggle installed, that player alone receives a one-time chat message explaining that installing it adds a mode HUD, live tag and cooldown timers, a toggle keybind, and an in-game settings screen — with a clickable download link. It is never broadcast, and it never affects gameplay.

Detection is a positive handshake: clients with the mod announce themselves on join, so vanilla clients, Forge clients without the mod, and proxied connections are all handled identically.

| Key | Default | Notes |
|---|---|---|
| `clientModNotice` | `ONCE` | `OFF`, `ONCE` (per player, ever), or `EVERY_JOIN` |
| `clientModNoticeDelayTicks` | `100` | Delay after joining, so it lands after the usual join spam |
| `clientModDownloadUrl` | CurseForge page | Blank to show the notice without a link |

Players can pull it back up any time with `/combattoggle client`.

## Vanilla-client feedback

Everything here is plain server-to-client vanilla protocol — no client mod needed:

| Key | Default | Effect |
|---|---|---|
| `useActionBarTimers` | `true` | Live `⚔ Combat tag: 0:23` countdown on the action bar |
| `useTitleOnModeChange` | `false` | Brief COMBAT / PEACE title flash |
| `useBossBarTimer` | `false` | Red depleting bar for the tag duration |
| `notifyVictimOnBlockedPvp` | `false` | Tell the victim when someone tried to hit them |

## HUD (client-side, optional)

When the mod is installed client-side, a small indicator shows the player's current mode. The HUD never affects gameplay — server logic is authoritative.

**The easy way to configure it:** Mods → Combat Toggle → Config, then drag the indicator where you want it. The screen back-solves the anchor-relative offsets for you.

Or edit `config/combattoggle-client.toml`:

| Key | Default | Notes |
|---|---|---|
| `hudEnabled` | `true` | Master switch |
| `hudShowInCombatMode` | `true` | Display while in Combat |
| `hudShowInPeaceMode` | `true` | Display while in Peace |
| `hudAnchor` | `TOP_CENTER` | One of `TOP_LEFT`, `TOP_CENTER`, `TOP_RIGHT`, `CENTER_LEFT`, `CENTER`, `CENTER_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_CENTER`, `BOTTOM_RIGHT`, `CUSTOM` |
| `hudOffsetX` | `0` | Pixels from anchor (inward). Absolute screen X if `hudAnchor=CUSTOM`. |
| `hudOffsetY` | `6` | Pixels from anchor (inward). Absolute screen Y if `hudAnchor=CUSTOM`. |
| `hudScale` | `1.0` | 0.5 – 3.0 |
| `hudShowTimers` | `true` | Show tag/cooldown countdown text below the icon |
| `hudTextOnly` | `false` | Skip the icon; render text only |
| `hudTagColor` | `FF5555` | `RRGGBB` or `AARRGGBB` |
| `hudCooldownColor` | `FFAA00` | `RRGGBB` or `AARRGGBB` |
| `hudLowTimeFlash` | `true` | Pulse the tag readout during its last 5 seconds |
| `hudSoundOnModeChange` | `false` | Client-local click on mode change |
| `hudSoundOnTagExpiry` | `false` | Client-local chime when the tag expires |

Default keybind is `V`; rebind via Minecraft's Controls menu (Gameplay category).

## Server config

Per-world file: `<world>/serverconfig/combattoggle-server.toml`. Every 1.1.0 and 1.2.0 key name carries over verbatim; 2.0.0 keys are appended with safe defaults, so an untouched config needs no operator action.

### Combat & tagging

| Key | Default | Notes |
|---|---|---|
| `combatTagSeconds` | `30` | Tag duration after a PvP exchange (0 disables tagging) |
| `combatTagSecondsAttacker` | `-1` | Attacker's tag duration; `-1` inherits `combatTagSeconds` |
| `combatTagSecondsVictim` | `-1` | Victim's tag duration; `-1` inherits `combatTagSeconds` |
| `requireBothCombatEnabled` | `true` | Both attacker and victim must be in Combat for PvP to land |
| `forceCombatWhileTagged` | `true` | Auto-flip a tagged player to Combat |
| `allowToggleWhileTagged` | `false` | Permit Combat → Peace while tagged |
| `tagVictimOnlyIfInCombat` | `true` | With `requireBothCombatEnabled=false`, don't tag/flip/cooldown a Peace victim |
| `toggleWarmupSeconds` | `0` | Delay before a mode change takes effect; damage cancels it. `0` = off |
| `toggleCommandRateLimitMs` | `500` | Minimum gap between toggle requests, across every entry point |
| `defaultMode` | `PEACE` | Mode on a player's very first join |
| `resetModeOnJoin` | `false` | Reset to `defaultMode` on every login |
| `auditLog` | `true` | One INFO line per state mutation with actor, target, origin, and old → new |

### Cooldowns

| Key | Default | Notes |
|---|---|---|
| `cooldownSeconds` | `600` | Cooldown duration |
| `cooldownTriggersOnToggle` | `false` | Start cooldown on a manual toggle |
| `cooldownTriggersOnPvp` | `true` | Start cooldown on a PvP exchange |
| `cooldownAppliesToPeaceOnly` | `true` | Cooldown only blocks Combat → Peace; Peace → Combat is always allowed |
| `cooldownAppliesToVictim` | `true` | Being attacked also starts the victim's cooldown |
| `allowAdminBypassCooldown` | `true` | `/combattoggle set ... bypass=true` overrides the cooldown |
| `allowAdminBypassTag` | `true` | `/combattoggle set ... bypass=true` overrides the tag guard |

### Anti-cheese

| Key | Default | Notes |
|---|---|---|
| `combatLogAction` | `FREEZE_TAG` | `NONE`, `FREEZE_TAG`, `KILL`, `KEEP_BODY` |
| `freezeCooldownOffline` | `false` | Also pause cooldowns while offline |
| `announceCombatLog` | `true` | Tell tagged players when someone disconnects mid-fight |
| `combatLogBodyHealthMultiplier` | `1.0` | `KEEP_BODY` only |
| `combatLogBodyDurationSeconds` | `-1` | `KEEP_BODY` only; `-1` inherits the remaining tag |
| `clearTagOnDeath` | `true` | Clear the tag on death, breaking the respawn-kill loop |
| `respawnProtectionSeconds` | `10` | PvP immunity after respawning; ends early if the player attacks |
| `revertModeOnTagExpiry` | `false` | Restore the pre-tag mode when the tag expires |
| `gatePotionsAndHooks` | `true` | Gate harmful potions and fishing hooks |
| `blockUnattributedExplosionsNearPeace` | `false` | Shield Peace players from explosions with no attributable player |
| `tagOnAttemptedHit` | `true` | Tag on an allowed attempt, so shield-blocking isn't a way to fight untagged |
| `protectPeacePlayersPets` | `true` | Run the PvP check against a pet's or mount's owner |
| `taggedBlockedCommands` | see above | Root commands blocked while tagged |
| `taggedBlockEnderTeleport` / `taggedBlockPortals` | `true` | |
| `taggedBlockElytra` / `taggedBlockRiptide` | `false` | |

### Zoning

| Key | Default | Notes |
|---|---|---|
| `enabledDimensions` | `[]` | Dimension IDs where the mod is active. Empty = everywhere. |
| `spawnSafeRadius` | `0` | Blocks around the overworld spawn treated as Peace for everyone. `0` = off |

### Nameplates

| Key | Default | Notes |
|---|---|---|
| `useScoreboardTeams` | `true` | Disable to avoid conflicts with other team-managing mods |
| `useEmojiPrefixes` | `true` | |
| `combatEmoji` | `⚔ ` | BMP-only Unicode (no surrogate pairs), max 8 chars — validated at load |
| `peaceEmoji` | `☕ ` | |
| `useNameplateColors` | `true` | RED for Combat, BLUE for Peace |
| `combatTeamName` | `ct_combat` | Max 16 chars, no whitespace — validated at load |
| `peaceTeamName` | `ct_peace` | |
| `groupTabListByMode` | `false` | Ensure Combat players are listed before Peace players in the tab list |

## Config interaction matrix

A few combinations interact in ways that surprise people. The mod warns about the first two at startup.

| Combination | What happens |
|---|---|
| `allowToggleWhileTagged=true` **and** `forceCombatWhileTagged=true` | `forceCombatWhileTagged` **wins**. Combat → Peace is refused outright while tagged, with a reason. (1.2.0 allowed the toggle and then silently flipped the player back at the next login, respawn, or hit.) |
| `requireBothCombatEnabled=false` **and** `tagVictimOnlyIfInCombat=false` | One attacker can tag, force-flip, and cooldown-lock every Peace player on the server. Leave `tagVictimOnlyIfInCombat=true` unless this is deliberate. |
| `combatLogAction=NONE` | Disconnecting is a complete escape from a combat tag. |
| `combatTagSeconds=0` | Tagging is off entirely; `/combattoggle tag` then requires an explicit duration. |
| `cooldownAppliesToPeaceOnly=false` **and** a long `cooldownSeconds` | Players are locked out of *both* directions for the full duration after any PvP. |
| `useScoreboardTeams=false` | Nameplate colours and prefixes stop working; the `ct_*` teams are removed once empty. |

## Recommended hardening preset

Copy-pasteable for a serious PvP server, on top of the defaults:

```toml
[server]
    requireBothCombatEnabled = true
    forceCombatWhileTagged = true
    allowToggleWhileTagged = false
    tagVictimOnlyIfInCombat = true
    combatTagSecondsAttacker = 45
    combatTagSecondsVictim = 30
    toggleWarmupSeconds = 5

[cheese]
    combatLogAction = "FREEZE_TAG"
    freezeCooldownOffline = true
    clearTagOnDeath = true
    respawnProtectionSeconds = 10
    taggedBlockedCommands = ["home", "tp", "tpa", "tpaccept", "tpahere", "spawn", "warp", "rtp", "back", "hub", "lobby"]
    taggedBlockEnderTeleport = true
    taggedBlockPortals = true
    taggedBlockElytra = true
    gatePotionsAndHooks = true
    tagOnAttemptedHit = true
    protectPeacePlayersPets = true

[zoning]
    spawnSafeRadius = 64

[feedback]
    useActionBarTimers = true
    notifyVictimOnBlockedPvp = true
```

## Permissions

Forge `PermissionAPI` nodes, so LuckPerms / FTB Ranks work out of the box. Each falls back to its previous vanilla permission level when no permissions mod is installed, so behaviour is unchanged by default.

```
combattoggle.toggle        combattoggle.status       combattoggle.client
combattoggle.admin.get     combattoggle.admin.set    combattoggle.admin.tag
combattoggle.admin.untag   combattoggle.admin.resetcooldown
combattoggle.admin.resync  combattoggle.admin.reload combattoggle.admin.list
combattoggle.admin.region  combattoggle.admin.offline
```

## API for mod developers

```java
CombatMode mode = CombatToggleAPI.getMode(player);
boolean tagged  = CombatToggleAPI.isTagged(player);
CombatToggleAPI.setMode(player, CombatMode.PEACE, ChangeCause.API);
```

Events posted on the Forge bus:

| Event | Cancellable | Use |
|---|---|---|
| `CombatModeChangeEvent.Pre` | yes | Veto a toggle — region, minigame, and claims mods |
| `CombatModeChangeEvent.Post` | no | React to a completed change |
| `CombatTagEvent` | yes | Suppress, lengthen, or shorten a tag before it applies |
| `PvpBlockedEvent` | no | Observe refused interactions (logging, anti-cheat, stats) |

## Server-side-only deployment

The two pieces that make this work:

1. `mods.toml` declares `displayTest = "IGNORE_SERVER_VERSION"`. Vanilla clients see the server as compatible in their multiplayer list (no red ❌).
2. The network channel uses `NetworkRegistry.acceptMissingOr(PROTOCOL::equals)`. Vanilla clients pass the handshake (no "missing channel" kick); modded clients must match the protocol version exactly.

For players without the mod installed client-side, `/ct`, `/combat`, `/peace`, `/combattoggle status`, and the action-bar countdowns all work identically.

## Upgrading from 1.2.0

Nothing is lost. Mode, active tags, and cooldowns all carry over.

- **Server config:** every existing key is unchanged. New keys are appended with defaults chosen so an untouched config becomes *safer* — combat-log freezing, death clearing the tag, potion/hook gating — without changing the feel of legitimate play.
- **Player data:** the capability schema goes to version 2. Persisted `0` timestamps migrate to a "never happened" sentinel, which fixes the phantom-cooldown bug on young worlds (see the changelog).
- **Network protocol** is bumped to `"2"`. Vanilla clients are unaffected; 1.2.x modded clients get a clean handshake rejection and must update.
- **Commands:** all existing commands are unchanged. `/combattoggle reload` is no longer an alias of `resync` — it now re-applies the server config to live state.

## Upgrading from 1.1.x

In-flight combat tags and cooldowns from 1.1.x are dropped on first login (their wall-clock-millis timestamps cannot be converted to the game-tick clock). The mode flag carries over. The `showHud` server key is gone; HUD visibility is client-side.

## Architecture

```
src/main/java/com/runecraft/combattoggle/
├── CombatToggle.java                    # @Mod entry; dedicated-server safe
├── api/                                 # public surface for other mods
│   ├── CombatToggleAPI.java             #   static façade
│   ├── CombatMode.java  ChangeCause.java
│   └── event/                           #   CombatModeChangeEvent, CombatTagEvent, PvpBlockedEvent
├── common/                              # universally loadable (server, integrated, client)
│   ├── CTConfig.java                    #   SERVER_SPEC + CLIENT_SPEC
│   ├── ServerRules.java                 #   hot-path config snapshot + validation
│   ├── ClientRules.java                 #   HUD config snapshot
│   ├── PerPlayerThrottle.java  TextHelper.java  HudAnchor.java
│   ├── data/                            #   capability state (tick timers, schema 2)
│   └── network/                         #   SimpleChannel; vanilla-tolerant handshake
├── server/                              # gameplay logic; no client-class refs
│   ├── ToggleService.java               #   every state mutation goes through here
│   ├── CombatEnforcementEvents.java     #   LivingAttackEvent + LivingHurtEvent
│   ├── ProjectileGate.java              #   potions, fishing hooks, lingering clouds
│   ├── ExplosionGate.java               #   crystals, minecarts, anchors, beds
│   ├── TaggedRestrictionEvents.java     #   commands, pearls, portals, riptide
│   ├── CombatToggleTicker.java          #   the one server ticker (watch-set driven)
│   ├── ServerFeedback.java              #   action bar / title / boss bar
│   ├── ClientModPresence.java           #   who has the client mod, and the notice
│   ├── CombatLogBody.java  CombatLogBodyData.java
│   ├── OfflinePlayerEdits.java  ZoneRules.java  Permissions.java
│   ├── region/                          #   cuboid regions, persisted as SavedData
│   ├── PlayerLifecycleEvents.java  TeamManager.java  CommandRegistry.java
├── gametest/                            # in-game tests (./gradlew runGameTestServer)
└── client/                              # only loaded on physical client
    ├── ClientCombatState.java  ClientKeybinds.java  ClientHello.java  ClientSounds.java
    ├── CombatHudOverlay.java            #   anchor-aware overlay
    └── gui/CombatToggleConfigScreen.java#   in-game settings with a draggable preview
```

## Building and testing

```
./gradlew test                # JUnit; no Minecraft bootstrap, runs in seconds
./gradlew build               # compile + package
./gradlew runGameTestServer   # in-game enforcement tests
./gradlew runClient           # dev client
./gradlew runServer           # dev server
```

`tools/GenGameTestStructure.java` regenerates the GameTest structure template (`java tools/GenGameTestStructure.java` from the repo root). The generated `.nbt` is committed, so the normal build never needs it.

## Translations

`en_us` is the authoritative key set. `de_de`, `fr_fr`, `ru_ru`, `zh_cn`, and `pt_br` ship with it, and a unit test enforces that every locale defines exactly the same keys with the same placeholder counts — a missing or malformed translation fails the build rather than showing up as a raw key in someone's chat.

Corrections and new locales are welcome: add `assets/combattoggle/lang/<locale>.json`, add the locale to `LangFilesTest`, and run `./gradlew test`.

## Known limitations

- **`/combat` and `/peace` collision.** These root literals are shared namespaces. If another mod or plugin registers the same name, behaviour depends on registration order. Fall back to `/ct` and `/combattoggle <subcmd>`.
- **`/combattoggle reload` re-applies, it does not re-read.** Forge's own file watcher re-reads `combattoggle-server.toml` from disk whenever it changes; the command forces the full live-state refresh (rules snapshot, team styling, boss bars, per-player resync) so you never have to wonder whether an edit took effect.
- **Vanilla clients have no HUD or keybind.** They get action-bar countdowns and chat instead. By design.
- **Region shapes are cuboids only.** Anything more elaborate should ride on the API events.

## Source and issues

- **Bug reports and feature requests:** [github.com/otectus/combat-toggle/issues](https://github.com/otectus/combat-toggle/issues) — this is also the `issueTrackerURL` Forge shows in the Mods list.
- **Downloads:** [CurseForge](https://www.curseforge.com/minecraft/mc-mods/combat-toggle)

When filing an issue, please include the server log, your `combattoggle-server.toml`, and a minimal reproduction.

## License

[GPL-3.0](LICENSE)

## Credits

Developed by Runecraft. Original 1.1.0 port to 1.20.1 served as a structural reference.
