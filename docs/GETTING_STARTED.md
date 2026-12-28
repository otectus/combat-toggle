# Getting Started

**Combat Toggle** (`v2.1.0`) lets each player on a server or single-player world opt in to PvP
individually. Every player has a saved preference — **Peace** mode (PvP off) or **Combat** mode
(PvP on) — enforced server-side alongside optional PvP arenas and safe zones, lightweight groups
and friendly-fire rules, pet/mount and indirect-damage protection, combat tagging, cooldowns,
nameplate indicators, and an optional on-screen HUD badge.

![Combat Toggle screenshot showing peace courtyard scene in Minecraft](/screenshots/docs/combat-toggle/combattoggle-peace-courtyard-scene.webp "Peace mode protects players in shared courtyards and town hubs without disabling normal PvE.")

> [!NOTE]
> As of **2.1.0**, Combat Toggle ships with full feature parity across **Forge 1.19.2**,
> **Forge 1.20.1**, and **NeoForge 1.21.1**, and is **server-installable (client-optional)** on
> all three platforms. Platform-specific defaults and small CLI/HUD differences are called out
> clearly throughout these guides.

---

## Requirements

No third-party libraries or companion mods are required on any platform.

| Platform | Minecraft | Loader | Java | Output JAR | Client install | Server install |
|---|---|---|---|---|---|---|
| **Forge 1.19.2** | `1.19.2` (`[1.19.2,1.20)`) | Forge `43.0.0+` (built on `43.3.0`) | 17 | `combattoggle-forge-1.19.2-2.1.0.jar` | **Optional** (protocol `3`) | **Required** |
| **Forge 1.20.1** | `1.20.1` (exact `[1.20.1]`) | Forge `47.3.0` – `47.x` (`[47.3.0,48)`) | 17+ | `combattoggle-forge-1.20.1-2.1.0.jar` | **Optional** (protocol `5`) | **Required** |
| **NeoForge 1.21.1** | `1.21.1` (`[1.21.1,1.21.2)`) | NeoForge `21.1.248` – `21.1.x` (`[21.1.248,21.2)`) | 21+ | `combattoggle-neoforge-1.21.1-2.1.0.jar` | **Optional** (protocol `5`) | **Required** |

### Client vs. server installation

- **Server-only install works everywhere (1.19.2, 1.20.1, 1.21.1):** Drop the matching `2.1.0` JAR
  into your server's `mods/` folder and launch. Vanilla clients and modded clients without Combat
  Toggle connect freely, switch modes via `/ct`, `/combat`, `/peace` (or `/combattoggle toggle|combat|peace`),
  inspect their state with `/combattoggle status`, and see live combat-tag / warm-up countdowns on
  the action bar.
- **Optional client install adds UX on top:** Installing the matching `2.1.0` JAR on the client
  adds the on-screen effective-mode HUD badge, arena/group/lock cues, stacked countdown timers,
  and the rebindable <kbd>V</kbd> toggle keybind (plus an in-game draggable HUD settings screen on
  Forge 1.19.2).
- **Version matching for modded clients:** Vanilla clients and clients without Combat Toggle always
  pass the handshake. Clients that *do* have an older Combat Toggle version installed (for example
  `2.0.0`) must update to `2.1.0` to connect to a `2.1.0` server.

---

## Keybinds and controls

| Input | Default | Availability | What it does |
|---|---|---|---|
| **Toggle Combat Mode** | <kbd>V</kbd> | All 3 platforms (client mod) | Asks the server to flip between Peace and Combat mode (rebindable under **Options → Controls → Key Binds → Gameplay**). |
| `/ct` or `/combattoggle toggle` | — | All 3 platforms (vanilla & modded) | Chat command equivalent of pressing <kbd>V</kbd> (cancels an active warm-up if toggled back). |
| `/combat` or `/combattoggle combat` | — | All 3 platforms (vanilla & modded) | Explicitly switch your saved preference to **Combat** mode. |
| `/peace` or `/combattoggle peace` | — | All 3 platforms (vanilla & modded) | Explicitly switch your saved preference to **Peace** mode. |
| `/combattoggle status` | — | All 3 platforms | Shows your mode, active region/group override (if any), self-toggle lock, groups, combat tag, blocking cooldown, pending warm-up, respawn protection, and arena entry grace. |
| `/combattoggle group status` | — | Forge 1.20.1 & NeoForge 1.21.1 | Lists your active groups, friendly-fire status, and group policy mode (on 1.19.2, groups appear in `/combattoggle status`). |
| `/combattoggle client` | — | All 3 platforms | Shows your installed client-mod version, or explains what the optional client mod adds with the configured download link. |
| `/combattoggle help` | — | All 3 platforms | Clickable, permission-filtered list of every command you can run. Bare `/combattoggle` also shows help on 1.20.1 & 1.21.1. |
| **Mods → Combat Toggle → Config** | — | Forge 1.19.2 (client mod) | Opens the in-game HUD settings screen with a drag-to-position live preview. |

> [!TIP]
> On **Forge 1.20.1** and **NeoForge 1.21.1**, presses of <kbd>V</kbd> made while chat, an
> inventory, or any other screen is open are drained and discarded so closing a menu never causes
> an accidental toggle. On **Forge 1.19.2**, presses are ignored while any screen is open.

> [!NOTE]
> Server administrators can restrict self-toggling using `toggleAccessPolicy` (`SELF_SERVICE`,
> `PERMISSION_GATED`, or `ADMIN_ONLY`). If a server runs `ADMIN_ONLY`, `/ct`, `/combat`, `/peace`,
> and <kbd>V</kbd> are refused and the HUD displays a lock indicator.

---

## First 10 minutes

Follow these steps when joining a world or server with Combat Toggle for the first time:

![Centered emerald PEACE pill rendered cleanly on the HUD above the crosshairs and hotbar](/screenshots/docs/combat-toggle/peace-mode-hud-pill.webp "The clean PEACE HUD pill confirms safe non-hostile status while exploring or building.")

1. **Check your starting mode.**
   - By default, new players start in **Peace** mode (`defaultCombatMode = false` on 1.20.1/1.21.1;
     `defaultMode = PEACE` on 1.19.2).
   - If you have the client mod installed, the mode badge appears once the server sends your first
     sync packet (`PEACE` in blue/green or `COMBAT` in red). On 1.20.1 and 1.21.1, first-time
     players also receive a one-off welcome message explaining their starting mode and controls.
   - If you join without the client mod, you receive a one-time private chat notice (when
     `clientModNotice = ONCE`, default) letting you know the optional HUD/keybind download exists.
2. **Test Peace protection.**
   - While you or another player is in Peace mode (under default `requireBothCombatEnabled = true`),
     direct hits, arrows, harmful splash/lingering potions, fishing-rod hooks, player-triggered
     explosions, and tamed pets/summons are blocked before knockback, hurt sound, or advancement
     triggers fire.
   - Normal PvE (fighting hostile mobs) is completely unaffected.
   - The attacker receives a throttled chat hint explaining why the hit did nothing.
3. **Inspect your status before switching.**
   - Run `/combattoggle status` in chat to verify your mode, whether a safe zone, arena, or group
     policy is currently overriding it, and whether any tag or cooldown applies to your next switch.
4. **Opt in to Combat mode.**
   - Press <kbd>V</kbd> or run `/ct` or `/combat` to enter **Combat** mode.
   - Your badge updates to **Combat**, a confirmation sound plays (if enabled), and your nameplate
     updates to red with the `⚔ ` prefix (unless another scoreboard team already owns your
     nameplate under the default `teamConflictPolicy = PRESERVE_EXISTING`).
   - If the server enabled `toggleWarmupSeconds > 0`, a countdown runs on your action bar and HUD;
     wait it out without taking or dealing damage, or toggle again to cancel it.
5. **Experience tagging, cooldowns, and arenas.**
   - When two Combat-mode players fight, both receive a **30-second combat tag** (`Tag: 00:30`
     under your HUD badge and on the action bar).
   - While tagged, you cannot switch back to Peace mode until the tag expires (and if you were
     force-flipped into Combat by a tag outside an arena, `restoreModeAfterTag = true` on
     1.20.1/1.21.1 returns you to your prior mode when the tag expires).
   - By default (`cooldownTriggersOnPvp = true`, `cooldownSeconds = 600`), PvP starts a
     **10-minute cooldown** that prevents leaving Combat (`PEACE_ONLY`), shown as `CD: 10:00`.
     Toggling without fighting does **not** start a cooldown by default (`cooldownTriggersOnToggle = false`).
   - If you walk into a server-defined `FORCE_COMBAT` arena, your HUD flips truthfully to **Combat**
     while displaying the arena name and your saved `Peace` preference underneath — leaving the
     arena restores your saved preference automatically.
6. **Return to Peace mode when safe.**
   - Once your tag and cooldown finish, press <kbd>V</kbd> or run `/peace` (or `/ct`) to return to
     Peace mode.
7. **Adjust the HUD to taste.**
   - On **Forge 1.20.1** and **NeoForge 1.21.1**, edit `config/combattoggle-client.toml` to enable
     `compactHud = true` (`19×19` icon-only badge), change `hudAnchor` (`LEFT`, `CENTER`, `RIGHT`),
     adjust `hudXOffset` / `hudYOffset` / `hudOpacityPercent`, or toggle `showRegionAndPolicyStatus`.
   - On **Forge 1.19.2**, open **Mods → Combat Toggle → Config** from the client menu and drag the
     preview badge directly to where you want it.

---

## Platform defaults at a glance (v2.1.0)

All three platforms run the same `CombatPolicyEngine`, region/arena system, group system,
`PermissionAPI` nodes, indirect-damage gates, pet AI suppression, and combat-logging engine. To
preserve seamless upgrades for existing `2.0.0` worlds, a handful of default config values differ
between the **Forge 1.20.1 / NeoForge 1.21.1** line and the **Forge 1.19.2** line:

| Behaviour | Forge 1.20.1 & NeoForge 1.21.1 defaults | Forge 1.19.2 defaults |
|---|---|---|
| `combatLogAction` | `NONE` *(opt-in to `FREEZE_TAG` / `KILL` / `KEEP_BODY`)* | `FREEZE_TAG` |
| `clearTagOnDeath` | `false` | `true` |
| `respawnProtectionSeconds` | `0` | `10` |
| `tagOnAttemptedHit` | `false` *(positive landed damage tags)* | `true` *(authorized attempts tag even through shields)* |
| `restoreModeAfterTag` / `revertModeOnTagExpiry` | `restoreModeAfterTag = true` | `revertModeOnTagExpiry = false` |
| `taggedBlockedCommands` | `[]` *(empty; opt-in)* | `["home","tp","tpa","tpaccept","spawn","warp","rtp","back"]` |
| `taggedBlockEnderTeleport` / `taggedBlockPortals` | `false` / `false` | `true` / `true` |
| Client HUD extras | `compactHud` (`19×19`), opacity, `showInformationalCooldown`, `showRegionAndPolicyStatus` | 10-anchor + `CUSTOM` drag GUI, scale `0.5–3.0`, `hudTextOnly`, custom hex colors, low-time flash |

For full gameplay details, continue to [PvP, Tags & Cooldowns](PVP_AND_TAGGING.md), or jump
straight to [Arenas, Groups, Permissions & Recipes](ARENAS_AND_ADMIN_GUIDE.md) for server setup.
