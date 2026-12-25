# HUD & Nameplates

Combat Toggle gives players clear visual and audio feedback about their own mode, active restrictions, and other players' PvP states.

---

## HUD mode indicator

When installed on the client, Combat Toggle renders a status badge and optional countdown timers above all vanilla GUI overlays (and hides automatically when `F1` / `hideGui` is active or a GUI screen is open).

![Red COMBAT HUD pill paired with chat notification announcing combat readiness](/screenshots/docs/combat-toggle/combat-mode-hud-notice.webp "Switching to COMBAT mode alerts you via the red HUD pill and status message.")

### On 1.20.1 Forge

- **Login safety:** Nothing is painted until the server sends the first sync packet (`ClientCombatState.isInitialized()`), preventing a false `PEACE` badge flash for players who log in while in Combat mode.
- **Wide vs. compact badge:**
  - `compactHud = false` *(default)*: Wide `51×19` pixel-art badge (`peace.png` shield or `combat.png` crossed swords).
  - `compactHud = true`: Small `19×19` icon-only badge (`peace_compact.png` / `combat_compact.png`).
- **Position & opacity:**
  - `hudAnchor`: `LEFT`, `CENTER` *(default)*, or `RIGHT`.
  - `hudXOffset` (default `0`) and `hudYOffset` (default `6`), range `-1024..1024`. Both the badge and timer lines are **clamped to the current screen bounds** so extreme offsets or GUI scale changes can never push them off-screen.
  - `hudOpacityPercent`: `10` to `100` (default `100`).
- **Countdowns (`showHudTimers = true`):**
  - **Combat tag:** `Tag: MM:SS` (or `H:MM:SS` over an hour) in `#FF6B6B` (red), rounded **up** so an active sub-second tag never reads `00:00`.
  - **Cooldown:** `CD: MM:SS` in `#FFD35C` (warm yellow). By default (`showInformationalCooldown = false`), the cooldown timer **only appears when it blocks your next toggle** (for instance, under `PEACE_ONLY`, it hides while you are in Peace mode). Set `showInformationalCooldown = true` to display non-blocking cooldowns too.

### On 1.19.2 Forge

- **In-game config screen with live drag preview:** Open **Mods → Combat Toggle → Config** in the client menu to toggle options, adjust scale (`0.5` – `3.0`), toggle preview mode, reset position, and **drag the badge directly on screen** — the screen automatically computes the matching offsets for your chosen anchor.
- **Visibility & layout options:**
  - `hudEnabled` (`true`), `hudShowInCombatMode` (`true`), `hudShowInPeaceMode` (`true`), `hudTextOnly` (`false` — skips the `51×19` badge and renders mode text + timers only).
  - **10 anchors (`hudAnchor`):** `TOP_LEFT`, `TOP_CENTER` *(default)*, `TOP_RIGHT`, `CENTER_LEFT`, `CENTER`, `CENTER_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_CENTER`, `BOTTOM_RIGHT`, and `CUSTOM` (treats `hudOffsetX` / `hudOffsetY` as absolute screen coordinates; range `-8192..8192`).
  - `hudScale`: `0.5` – `3.0` (default `1.0`).
- **Timers & colours (`hudShowTimers = true`):**
  - `hudTagColor` (default `FF5555`) and `hudCooldownColor` (default `FFAA00`), accepting `RRGGBB` or `AARRGGBB` hex.
  - `hudLowTimeFlash = true`: Pulses the tag timer white every 250 ms during the final 5 seconds.
  - Also renders a green `<MODE> in MM:SS` warm-up line whenever `toggleWarmupSeconds > 0` is active.

---

## Vanilla-client feedback (1.19.2 Forge)

Because 1.19.2 allows vanilla clients (and Forge clients without Combat Toggle) to connect, the server can deliver mode and timer feedback over standard vanilla channels (`[feedback]` and `[client_notice]` in `combattoggle-server.toml`):

| Feature | Config key | Default | Behaviour |
|---|---|---|---|
| **Action-bar timers** | `useActionBarTimers` | `true` | Shows `⚔ Combat tag: MM:SS` (and warm-up countdowns) once per second above the hotbar, clearing cleanly on expiry. |
| **Title flash** | `useTitleOnModeChange` | `false` | Briefly displays `COMBAT` / `PEACE` with subtitle (`PvP enabled` / `PvP disabled`) on mode changes. |
| **Boss bar timer** | `useBossBarTimer` | `false` | Shows a red depleting boss bar (`Combat Tag`) while tagged. |
| **Blocked-hit alert** | `notifyVictimOnBlockedPvp` | `false` | Sends a throttled chat notice to the victim when someone tries to hit them and is blocked. |
| **Optional client-mod notice** | `clientModNotice` | `ONCE` | Sends a private delayed chat message (`clientModNoticeDelayTicks = 100`) to clients without Combat Toggle explaining the optional HUD/keybind download (`clientModDownloadUrl`). Values: `OFF`, `ONCE`, `EVERY_JOIN`. Players can re-open it anytime with `/combattoggle client`. |

---

## Nameplates & scoreboard teams

When `useScoreboardTeams = true` (default on both editions), Combat Toggle manages two vanilla scoreboard teams so other players can tell your PvP mode at a glance above your head and in chat/tab:

| Team setting | Combat default | Peace default | Config keys |
|---|---|---|---|
| **Team name** | `ct_combat` | `ct_peace` | `combatTeamName`, `peaceTeamName` |
| **Colour** | Red (`ChatFormatting.RED`) | Blue (`ChatFormatting.BLUE`) | `useNameplateColors` |
| **Prefix** | `⚔ ` | `☕ ` | `useEmojiPrefixes`, `combatEmoji`, `peaceEmoji` |

> [!IMPORTANT]
> Prefix strings must use **Basic Multilingual Plane (BMP) Unicode only** (`U+0000`–`U+FFFF`). Supplementary emoji (surrogate pairs) cannot be rendered by Minecraft's font; 1.19.2 explicitly rejects non-BMP strings or prefixes over 8 characters at config load.

### Team safety, packet optimization & conflicts

- **Dirty-checked team styling:** Teams are created and styled at server start, config reload, and `/combattoggle resync` — not on every toggle — and setters only fire when an appearance value actually differs, avoiding unnecessary full-server scoreboard packet broadcasts.
- **Friendly fire stays enabled on the team:** Both teams keep `allowFriendlyFire = true` and `seeFriendlyInvisibles = false` so vanilla scoreboard rules never add an unintended layer over Combat Toggle's PvP rules.
- **1.20.1 `teamConflictPolicy` & ownership tracking:** Vanilla scoreboard team membership is exclusive (a player can belong to only one team). Combat Toggle 1.20.1 records which teams it owns in world `SavedData` (`TeamOwnershipData`):
  - `PRESERVE_EXISTING` *(default)*: If a player is already on a team not owned by Combat Toggle (e.g., Factions, minigame, or permissions teams), Combat Toggle leaves them on that team and skips applying its nameplate for that player.
  - `OVERRIDE`: Moves the player onto the Combat Toggle team, evicting them from the foreign team.
  - **Pre-existing team names:** If a team with the same name as `combatTeamName` or `peaceTeamName` already exists and is not owned by Combat Toggle, Combat Toggle refuses to overwrite it and disables nameplate teams for that session until renamed and `/combattoggle resync` is run.
  - **Clean removal:** Renaming teams or setting `useScoreboardTeams = false` automatically releases members and deletes orphaned Combat Toggle teams.
- **1.19.2 `groupTabListByMode`:** When `true` (false by default), ensures `combatTeamName` sorts alphabetically before `peaceTeamName` (prepending `!` internally if needed, truncated to 16 chars) so Combat-mode players appear above Peace-mode players in the player tab list. Note that in 1.19.2, assigning a player to `ct_combat` / `ct_peace` uses vanilla `addPlayerToTeam`, which moves them off any existing team if `useScoreboardTeams = true`.

---

## Audio cues

- **1.20.1 (`playToggleSounds = true` in `[admin]`):** Controlled by the server. Accepted mode switches (when `notifiesTarget` is true) play `EXPERIENCE_ORB_PICKUP` (`0.5` volume, `1.4` pitch), and refused toggles play `VILLAGER_NO` (`0.4` volume, `1.2` pitch).
- **1.19.2 (`hudSoundOnModeChange = false`, `hudSoundOnTagExpiry = false` in `[client]`):** Client-local only UI sound cues (`UI_BUTTON_CLICK` on mode change, `NOTE_BLOCK_CHIME` when a tag ends).
