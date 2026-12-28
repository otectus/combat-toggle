# HUD & Nameplates

Combat Toggle gives both modded and vanilla clients truthful visual and audio feedback about their
**effective** PvP mode, active arenas or safe zones, group policy overrides, self-toggle locks,
and countdown timers.

![Combat Toggle screenshot showing tagged timer HUD overlay in Minecraft](/screenshots/docs/combat-toggle/combattoggle-tagged-timer-hud.webp "The HUD renders your effective PvP badge alongside live combat-tag and cooldown countdowns beneath it.")

---

## Truthful client HUD overlay (optional client mod)

When installed on the client, Combat Toggle renders a mode badge and context/timer lines above
vanilla HUD layers and hides automatically when `F1` (`hideGui`) is active, a GUI screen is open,
or before the server sends the first sync packet (`ClientCombatState.isInitialized()` — preventing
a false `PEACE` badge flash on login).

> [!IMPORTANT]
> **Effective mode truth (2.1.0):** The HUD always renders your **effective** PvP mode — never a
> misleading Peace shield while you are standing inside a `FORCE_COMBAT` arena. When a region,
> spawn safe zone, `arenaOnlyWorld`, or `GROUP_CONTROLLED` group overrides your saved preference,
> the HUD shows the active policy label plus a `Saved: <MODE>` subline underneath.

### Forge 1.20.1 & NeoForge 1.21.1 client HUD

Configured in `config/combattoggle-client.toml` under `[client]`:

- **Wide vs. compact badge:**
  - `compactHud = false` *(default)*: Wide `51×19` pixel-art badge (`peace.png` shield or `combat.png` crossed swords).
  - `compactHud = true`: Small `19×19` icon-only badge (`peace_compact.png` / `combat_compact.png`).
- **Position & opacity:**
  - `hudAnchor`: `LEFT`, `CENTER` *(default)*, or `RIGHT`.
  - `hudXOffset` (default `0`) and `hudYOffset` (default `6`), range `-1024..1024`. Both the badge
    and every text line are **clamped to current screen bounds** so extreme offsets or GUI scale
    changes can never hide the HUD off-screen.
  - `hudOpacityPercent`: `10` to `100` (default `100`).
- **Region, group & lock sublines (`showRegionAndPolicyStatus = true`):**
  - Displays active region/arena (`COMBAT_ARENA` in warm orange `#FFB070`; `SAFE_REGION`,
    `SPAWN_SAFE`, `OPTIONAL_ARENA`, `GROUP_POLICY`, and `ARENA_ONLY_WORLD` in light gray `#E6E6E6`),
    your saved preference whenever effective mode differs from preferred mode, and a locked cue
    whenever `canSelfToggle` is `false` (e.g. `ADMIN_ONLY`).
- **Countdowns (`showHudTimers = true`):**
  - **Combat tag:** `Tag: MM:SS` (or `H:MM:SS` over an hour) in `#FF6B6B`, rounded **up** so an
    active sub-second restriction never displays `00:00`.
  - **Cooldown:** `CD: MM:SS` in `#FFD35C`. By default (`showInformationalCooldown = false`), only
    appears when the cooldown actually blocks your **next** toggle.
  - **Warm-up:** `<MODE> in MM:SS` in `#AAFFAA` when `toggleWarmupSeconds > 0` is pending.
  - **Grace / Protection:** `Grace: MM:SS` in `#7FD8FF` during active respawn protection or arena
    entry grace.

### Forge 1.19.2 client HUD

Configured via the in-game screen **Mods → Combat Toggle → Config** (with live drag-to-position
preview that back-solves anchor offsets automatically) or in `config/combattoggle-client.toml`:

- **Visibility & layout:**
  - `hudEnabled` (`true`), `hudShowInCombatMode` (`true`), `hudShowInPeaceMode` (`true`),
    `hudTextOnly` (`false` — skips the `51×19` badge and renders mode text + sublines/timers only).
  - **10 anchors (`hudAnchor`):** `TOP_LEFT`, `TOP_CENTER` *(default)*, `TOP_RIGHT`, `CENTER_LEFT`,
    `CENTER`, `CENTER_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_CENTER`, `BOTTOM_RIGHT`, and `CUSTOM`
    (treats `hudOffsetX` / `hudOffsetY` as absolute screen coordinates; range `-8192..8192`).
  - `hudScale`: `0.5` – `3.0` (default `1.0`).
- **Context sublines & timers (`hudShowTimers = true`):**
  - Renders the same 2.1.0 region/group override cues, saved-preference line when overridden, and
    self-toggle lock cue beneath the badge.
  - Displays arena entry grace (`#77FFCC`), combat tag (`hudTagColor`, default `FF5555`, pulsing
    white every 250 ms during the last 5 seconds when `hudLowTimeFlash = true`), cooldown
    (`hudCooldownColor`, default `FFAA00`), and warm-up (`#AAFFAA`). Both color keys accept
    `RRGGBB` or `AARRGGBB` hex.

![Red COMBAT HUD pill paired with chat notification announcing combat readiness](/screenshots/docs/combat-toggle/combat-mode-hud-notice.webp "Switching to COMBAT mode alerts you via the red HUD pill and chat confirmation.")

---

## Vanilla-client feedback (all 3 platforms)

Because **Forge 1.19.2**, **Forge 1.20.1**, and **NeoForge 1.21.1** all allow vanilla clients and
unmodded clients to connect, the server can deliver mode and timer feedback over standard vanilla
channels (under `[feedback]` on 1.20.1/1.21.1; `[feedback]` + `[client_notice]` on 1.19.2):

| Feature | Config key | Default | Behaviour |
|---|---|---|---|
| **Action-bar timers** | `useActionBarTimers` | `true` | Shows live combat-tag and warm-up countdowns once per second above the hotbar, clearing cleanly on expiry. |
| **Title flash** | `useTitleOnModeChange` | `false` | Briefly displays `COMBAT` / `PEACE` with subtitle (`PvP enabled` / `PvP disabled`) on mode changes. |
| **Boss bar timer** | `useBossBarTimer` | `false` | Displays a red depleting boss bar (`Combat Tag`) while tagged. |
| **Blocked-hit alert** | `notifyVictimOnBlockedPvp` | `false` | Sends a throttled chat notice to the victim when a blocked attack targets them. |
| **Optional client-mod notice** | `clientModNotice` | `ONCE` | Sends a private delayed chat message (`clientModNoticeDelayTicks = 100`) to clients without Combat Toggle explaining the optional HUD/keybind download (`clientModDownloadUrl`). Values: `OFF`, `ONCE`, `EVERY_JOIN`. Players can re-open it anytime with `/combattoggle client`. |

---

## Nameplates & scoreboard teams

When `useScoreboardTeams = true` (default on all three platforms), Combat Toggle manages two
vanilla scoreboard teams reflecting each player's **effective** PvP mode:

| Team setting | Combat default | Peace default | Config keys |
|---|---|---|---|
| **Team name** | `ct_combat` | `ct_peace` | `combatTeamName`, `peaceTeamName` |
| **Colour** | Red (`ChatFormatting.RED`) | Blue (`ChatFormatting.BLUE`) | `useNameplateColors` |
| **Prefix** | `⚔ ` | `☕ ` | `useEmojiPrefixes`, `combatEmoji`, `peaceEmoji` |

> [!IMPORTANT]
> Prefix strings must use **Basic Multilingual Plane (BMP) Unicode only** (`U+0000`–`U+FFFF`,
> max `8` characters). Supplementary emoji (surrogate pairs) cannot be rendered by Minecraft's font
> and fall back to defaults with a startup warning.

### Foreign scoreboard team preservation & safety (all 3 platforms)

Vanilla scoreboard membership is exclusive (a player can belong to only one team). As of **2.1.0**,
**all three platforms** track Combat Toggle's owned teams in world `SavedData`
(`TeamOwnershipData` / `combattoggle_teams.dat`) and default to **`teamConflictPolicy = PRESERVE_EXISTING`**:

- **`PRESERVE_EXISTING` *(default everywhere)*:** If a player already belongs to a vanilla `/team`
  or third-party mod scoreboard team (factions, minigames, permissions/tab teams), Combat Toggle
  leaves that team intact and skips applying its visual nameplate for that player.
- **Override option:**
  - On **Forge 1.20.1 & NeoForge 1.21.1:** `teamConflictPolicy = OVERRIDE` moves the player onto
    the Combat Toggle team, evicting them from the foreign team (logs a config warning).
  - On **Forge 1.19.2:** `teamConflictPolicy = OVERRIDE_WITH_WARNING` moves the player onto the
    Combat Toggle team and logs a warning per eviction.
- **Excluded from gameplay groups:** Combat Toggle's own visual teams (`ct_combat`, `ct_peace`, and
  any team tracked in `TeamOwnershipData`) are strictly ignored by the `[groups]` friendly-fire
  and arena-admission resolver.
- **Dirty-checked styling & cleanup:** Teams are created and styled at server start, config reload,
  and `/combattoggle resync` — never on every toggle — and setters run only when appearance values
  differ. Both teams keep `allowFriendlyFire = true` and `seeFriendlyInvisibles = false`. Renaming
  teams or setting `useScoreboardTeams = false` cleans up empty Combat Toggle teams automatically.
- **Forge 1.19.2 tab-list grouping (`groupTabListByMode`):** When `true` (default `false`), ensures
  `combatTeamName` sorts alphabetically before `peaceTeamName` (prepending `!` internally if
  needed, capped at 16 chars) so Combat players appear above Peace players in the player tab list.

---

## Audio cues

- **Forge 1.20.1 & NeoForge 1.21.1 (`playToggleSounds = true` in `[admin]`):** Server-controlled.
  Accepted mode switches play `EXPERIENCE_ORB_PICKUP` (`0.5` volume, `1.4` pitch), and refused
  toggles play `VILLAGER_NO` (`0.4` volume, `1.2` pitch).
- **Forge 1.19.2 (`hudSoundOnModeChange = false`, `hudSoundOnTagExpiry = false` in `[client]`):**
  Client-local UI sound cues (`UI_BUTTON_CLICK` on mode change, `NOTE_BLOCK_CHIME` when a tag ends).
