# Commands

As of **Combat Toggle 2.1.0**, **Forge 1.19.2**, **Forge 1.20.1**, and **NeoForge 1.21.1** all
share the full canonical `/combattoggle` command suite, optional short aliases (`/ct`, `/combat`,
`/peace`), multi-target player selectors, granular `PermissionAPI` nodes (LuckPerms / FTB Ranks
compatible out of the box), vanilla-client region/arena tools, group management, live reloads,
and atomic offline playerdata editing.

![Combat Toggle screenshot showing resync reload chat in Minecraft](/screenshots/docs/combat-toggle/combattoggle-resync-reload-chat.webp "Admin commands such as /combattoggle resync and /combattoggle reload apply config and scoreboard updates live.")

---

## Player commands (all 3 platforms)

Every self-toggle command is governed by `toggleAccessPolicy` (`SELF_SERVICE`, `PERMISSION_GATED`,
or `ADMIN_ONLY`), re-checked inside execution alongside the matching permission node so stale
command trees or keybinds can never bypass server policy.

| Command | Permission node | Default fallback | Platforms | Effect |
|---|---|---|---|---|
| `/ct` | `combattoggle.toggle` | Follows `toggleAccessPolicy` | All 3 *(when `enableShortCommandAliases = true`)* | Toggles between Peace and Combat mode (or cancels a pending warm-up if toggling back). |
| `/combat` | `combattoggle.toggle` + `combattoggle.self_set` *(1.20.1/1.21.1)* or `combattoggle.self.set` *(1.19.2)* | Follows `toggleAccessPolicy` | All 3 *(when `enableShortCommandAliases = true`)* | Explicitly sets your saved mode to Combat. |
| `/peace` | Same as `/combat` | Follows `toggleAccessPolicy` | All 3 *(when `enableShortCommandAliases = true`)* | Explicitly sets your saved mode to Peace. |
| `/combattoggle toggle` | `combattoggle.toggle` | Follows `toggleAccessPolicy` | All 3 | Canonical alias of `/ct`. |
| `/combattoggle combat` | Same as `/combat` | Follows `toggleAccessPolicy` | All 3 | Canonical alias of `/combat`. |
| `/combattoggle peace` | Same as `/peace` | Follows `toggleAccessPolicy` | All 3 | Canonical alias of `/peace`. |
| `/combattoggle status` | `combattoggle.status` | All players (`0`) | All 3 | Shows saved & effective mode, active region/group override, self-toggle lock, groups, combat tag, blocking cooldown, pending warm-up, respawn protection, and arena entry grace. |
| `/combattoggle group status` | `combattoggle.status` | All players (`0`) | Forge 1.20.1 & NeoForge 1.21.1 | Lists your active groups, friendly-fire status, and group policy mode *(on 1.19.2, groups appear in `/combattoggle status`)*. |
| `/combattoggle client` | `combattoggle.client` | All players (`0`) | All 3 | Shows your installed client-mod version, or explains what the optional client mod adds with the configured download link. |
| `/combattoggle help` | `combattoggle.help` | All players (`0`) | All 3 | Clickable, permission-filtered list of commands you can run. Bare `/combattoggle` also runs help on Forge 1.20.1 & NeoForge 1.21.1. |

> [!TIP]
> `/combat` and `/peace` are common literal names. If another mod or plugin claims them, set
> `enableShortCommandAliases = false` (takes effect on command-tree registration / restart) and
> use `/combattoggle toggle`, `/combattoggle combat`, and `/combattoggle peace`.

![Combat Toggle screenshot showing help chat in Minecraft](/screenshots/docs/combat-toggle/combattoggle-help-chat.webp "Clickable /combattoggle help output filters administrative entries automatically based on your permissions.")

---

## Admin player-management commands

All admin subcommands check their individual `PermissionAPI` node first and fall back to
`adminPermissionLevel` (default `2`) when no permissions mod overrides the node.

| Command | Permission node | Effect |
|---|---|---|
| `/combattoggle get <player>` | `combattoggle.admin.get` | Shows saved mode, effective mode & override, combat tag, cooldown, force-combat status (1.20.1/1.21.1), client-mod presence/version, and groups. |
| `/combattoggle set <players> <combat\|peace> [bypass]` | `combattoggle.admin.set` *(+ `combattoggle.admin.bypass` when `bypass=true`)* | Sets saved mode for one or more players (accepts selectors like `@a[distance=..50]`). Setting a mode already held reports unchanged without firing events or cooldowns. |
| `/combattoggle resetcooldown <players>` | `combattoggle.admin.resetcooldown` | Clears both toggle and PvP cooldowns (and any frozen offline remainders) for selected players. |
| `/combattoggle tag <players> [seconds]` | `combattoggle.admin.tag` | Applies a combat tag (`1`–`3600`s; defaults to `combatTagSeconds`). **Forge 1.20.1 & NeoForge 1.21.1:** extend-only (keeps a longer existing tag). **Forge 1.19.2:** set-exact (can shorten or extend). Forces Combat if `forceCombatWhileTagged = true`. |
| `/combattoggle untag <players>` | `combattoggle.admin.untag` | Clears combat tags without firing expiry notifications or mode restoration. |
| `/combattoggle list` or `/combattoggle list <combat\|peace\|tagged> [page]` | `combattoggle.admin.list` | Paginated (8 per page) overview of online players showing effective mode, tag, cooldown, and client-mod presence (`Y`/`-`). |
| `/combattoggle resync` | `combattoggle.admin.resync` | Reconciles scoreboard teams and resyncs HUD state for all online players. |
| `/combattoggle reload` | `combattoggle.admin.reload` | Atomically rebuilds and validates the server settings snapshot (retaining last-known-good settings on error), reconciles teams/bossbars, re-evaluates regions, and resyncs all online players. |
| `/combattoggle debug <player>` *(1.20.1 & 1.21.1)* | `combattoggle.admin.debug` | Prints an unlocalised diagnostic dump: schema version, game time, region count, preferred vs. effective mode, tag/tracker deadlines, cooldowns, active policy flags, groups, scoreboard team, and `CombatMetrics` counters. |
| `/combattoggle debug` & `/combattoggle debug <attacker> <victim>` *(1.19.2)* | `combattoggle.admin.debug` | Bare form prints active policy summary and allow/deny/defer counts; two-player form evaluates a live side-effect-free `CombatDecision` (verdict, `DenialReason`, region, and group). |

### What `bypass=true` does (and bypass permission separation)

Supplying `bypass = true` on `/combattoggle set` (or group bulk set) requires a **separate**
permission node (`combattoggle.admin.bypass`) so delegated moderators with `combattoggle.admin.set`
cannot override combat tags or cooldowns unless explicitly granted. When permitted:

1. Skips the cooldown gate — only if `allowAdminBypassCooldown = true`.
2. Skips the tagged-player gate — only if `allowAdminBypassTag = true` (and on 1.20.1/1.21.1, when
   switching a tagged player to Peace under `forceCombatWhileTagged`, **atomically clears their
   combat tag** after `CombatToggleStateChangeEvent` succeeds).

`bypass=true` never overrides another mod cancelling a mode-change event.

---

## Region & arena commands

Require `combattoggle.admin.region` (fallback `adminPermissionLevel`) and operate on the caller's
current dimension. Region IDs are normalized to lowercase slugs (`[a-z0-9_-]`, max 48 chars), and
priorities span **`-1000` to `1000`** (default `0`).

| Command | Platforms | Effect |
|---|---|---|
| `/combattoggle region pos1 [pos]` | All 3 | Records corner 1 (your current block position or explicit `<x> <y> <z>`) for vanilla-client selection. |
| `/combattoggle region pos2 [pos]` | All 3 | Records corner 2 and previews the selection bounds. |
| `/combattoggle region create <id> <policy> [priority]` | All 3 | Creates a region from your `pos1`/`pos2` selection in the current dimension. Warns on ambiguous same-priority overlaps. |
| `/combattoggle region add <id> <from> <to> <policy> [priority]` | All 3 | Creates a region directly from explicit block coordinates (console-friendly). |
| `/combattoggle region rename <id> <displayName>` | All 3 | Sets a friendly display name (up to 64 chars, spaces allowed) shown in enter/leave notices and HUD. |
| `/combattoggle region edit <id> policy <policy>` | All 3 | Changes the region's policy. |
| `/combattoggle region edit <id> priority <int>` | All 3 | Changes overlap priority (`-1000`..`1000`). |
| `/combattoggle region edit <id> bounds <from> <to>` | Forge 1.20.1 & NeoForge 1.21.1 | Updates cuboid coordinates in place. |
| `/combattoggle region edit <id> exitguard <true\|false>` | Forge 1.20.1 & NeoForge 1.21.1 | Enables/disables tagged arena exit pull-back for this `FORCE_COMBAT` arena. |
| `/combattoggle region edit <id> exitlock <true\|false>` | Forge 1.19.2 | Marks this arena as exit-restricted while tagged *(also requires `[zoning] taggedBlockArenaExit = true` on 1.19.2)*. |
| `/combattoggle region group <id> add <groupId>` | All 3 | Restricts arena eligibility to listed group IDs. Use bare group ID (e.g. `knights`) on 1.20.1/1.21.1 (`word()` argument); 1.19.2 accepts bare IDs or quoted qualified IDs like `"ct:knights"` (`string()` argument). |
| `/combattoggle region group <id> remove <groupId>` | All 3 | Removes a group from the region's allowlist. |
| `/combattoggle region group <id> clear` | All 3 | Clears group restrictions so all players are eligible again. |
| `/combattoggle region remove <id>` | All 3 | Deletes the region from the current dimension. |
| `/combattoggle region list [page]` | All 3 | Paginated (8 per page) list of regions in the current dimension in deterministic precedence order. |
| `/combattoggle region info <id>` | All 3 | Displays policy, priority, coordinates, block volume, allowed groups, exit-guard flag, and overlapping regions (1.20.1/1.21.1). |
| `/combattoggle region here` | All 3 | Reports the winning region (or spawn safe zone) at your position plus an effective-mode preview. |

**Valid `<policy>` literals:**
- `peace` (`FORCE_PEACE`), `combat` (`FORCE_COMBAT`), `optional` (`OPTIONAL_CONSENT`), `normal` (`NORMAL`).
- On **Forge 1.19.2** only, `arena` is also accepted as an alias for `combat` (`FORCE_COMBAT`).

---

## Group commands

Require `combattoggle.admin.group` (except player `group status` and leader `group mode` when
enabled). Managed groups are persisted in world save data (`combattoggle_groups.dat`) with
qualified IDs `ct:<id>`.

| Command | Platforms | Effect |
|---|---|---|
| `/combattoggle group status` | Forge 1.20.1 & NeoForge 1.21.1 | Player command (`combattoggle.status`): shows your resolved groups, friendly fire, and policy mode. |
| `/combattoggle group create <id> [displayName]` | All 3 | Creates an administrator-managed group. |
| `/combattoggle group delete <id>` | All 3 | Deletes the group and resyncs online members. |
| `/combattoggle group list` | All 3 | Lists all managed groups, member counts, friendly fire, and policy mode. |
| `/combattoggle group info <id>` | All 3 | Shows full details (members, leaders, friendly fire, policy mode) for one group. |
| `/combattoggle group add <id> <players>` | All 3 | Adds selected players to the group. |
| `/combattoggle group remove <id> <players>` | All 3 | Removes selected players from the group. |
| `/combattoggle group leader <id> add\|remove <player>` | All 3 | Designates or revokes a group leader (used when `groupModePolicy = GROUP_CONTROLLED` and `allowGroupLeadersToggleGroupMode = true`). |
| `/combattoggle group friendlyfire <id> default\|allow\|deny` | Forge 1.20.1 & NeoForge 1.21.1 | Sets per-group friendly-fire override (`default` inherits `groupFriendlyFireEnabled`). |
| `/combattoggle group friendlyfire <id> default\|on\|off` | Forge 1.19.2 | Sets per-group friendly-fire override (`on`/`off`/`default`). |
| `/combattoggle group policy <id> individual\|combat\|peace` | Forge 1.20.1 & NeoForge 1.21.1 | Admin command setting the group's `GROUP_CONTROLLED` overlay mode and notifying online members. |
| `/combattoggle group mode <id> individual\|combat\|peace` | All 3 | On **1.20.1 & 1.21.1**: group-leader command (requires `GROUP_CONTROLLED` + `allowGroupLeadersToggleGroupMode = true`). On **1.19.2**: usable by both admins (`admin.group`) and authorized group leaders. |
| `/combattoggle group setmode <id> <combat\|peace> [bypass]` | Forge 1.20.1 & NeoForge 1.21.1 | Admin bulk-sets all online members' saved preference (requires `admin.group` + `admin.set`, plus `admin.bypass` if `bypass=true`). |
| `/combattoggle group setall <id> <combat\|peace> [bypass]` | Forge 1.19.2 | Admin bulk-sets all online members' saved preference (requires `admin.set`, plus `admin.bypass` if `bypass=true`). |

---

## Offline player commands (all 3 platforms)

Require `combattoggle.admin.offline` (fallback `adminPermissionLevel`):

| Command | Effect |
|---|---|
| `/combattoggle offline <name> get` | Reads `<world>/playerdata/<uuid>.dat` via the server profile cache and reports the offline player's saved mode. |
| `/combattoggle offline <name> combat` | Sets the offline player's saved mode to Combat. |
| `/combattoggle offline <name> peace` | Sets the offline player's saved mode to Peace. |
| `/combattoggle offline <name> resetcooldown` | Clears both cooldown timestamps (and frozen cooldown remainders) in saved playerdata. |
| `/combattoggle offline <name> untag` | Clears saved and frozen combat tags in saved playerdata. |

Offline edits refuse if the target is currently online (preventing in-memory overwrites), back up
the original file to `<uuid>.dat_ct_bak`, and write atomically via a `.dat_ct_tmp` sibling file.
On **NeoForge 1.21.1**, `OfflinePlayerEdits` reads and writes `neoforge:attachments/combattoggle:combat_toggle_data`
and includes a legacy read fallback for Forge `ForgeCaps/combattoggle:state`.

---

## Complete PermissionAPI node reference (18 nodes)

Works with **LuckPerms**, **FTB Ranks**, and any Forge/NeoForge `PermissionAPI` provider:

| Node | Default / Fallback | Grants |
|---|---|---|
| `combattoggle.toggle` | Follows `toggleAccessPolicy` | `/ct`, `/combattoggle toggle`, <kbd>V</kbd> keybind, and player self-toggle API |
| `combattoggle.self_set` *(1.20.1 & 1.21.1)* / `combattoggle.self.set` *(1.19.2)* | Follows `toggleAccessPolicy` *(requires `toggle` too)* | Explicit `/combat`, `/peace`, `/combattoggle combat`, `/combattoggle peace` |
| `combattoggle.status` | `true` (all players) | `/combattoggle status` (and `group status` on 1.20.1/1.21.1) |
| `combattoggle.client` | `true` (all players) | `/combattoggle client` |
| `combattoggle.help` | `true` (all players) | `/combattoggle help` |
| `combattoggle.admin.get` | OP `adminPermissionLevel` | `/combattoggle get` |
| `combattoggle.admin.set` | OP `adminPermissionLevel` | `/combattoggle set` (without bypass) and group bulk set |
| `combattoggle.admin.bypass` | OP `adminPermissionLevel` | `bypass=true` on `set` / group bulk set, and arena exit-guard exemption |
| `combattoggle.admin.tag` | OP `adminPermissionLevel` | `/combattoggle tag` |
| `combattoggle.admin.untag` | OP `adminPermissionLevel` | `/combattoggle untag` |
| `combattoggle.admin.resetcooldown` | OP `adminPermissionLevel` | `/combattoggle resetcooldown` |
| `combattoggle.admin.list` | OP `adminPermissionLevel` | `/combattoggle list` |
| `combattoggle.admin.resync` | OP `adminPermissionLevel` | `/combattoggle resync` |
| `combattoggle.admin.reload` | OP `adminPermissionLevel` | `/combattoggle reload` |
| `combattoggle.admin.debug` | OP `adminPermissionLevel` | `/combattoggle debug` |
| `combattoggle.admin.region` | OP `adminPermissionLevel` | `/combattoggle region ...` |
| `combattoggle.admin.group` | OP `adminPermissionLevel` | `/combattoggle group ...` admin subcommands |
| `combattoggle.admin.offline` | OP `adminPermissionLevel` | `/combattoggle offline ...` |

---

## Quick platform CLI diff table

| Difference | Forge 1.20.1 & NeoForge 1.21.1 | Forge 1.19.2 |
|---|---|---|
| Explicit self-set node | `combattoggle.self_set` | `combattoggle.self.set` |
| Bare `/combattoggle` | Prints help | Brigadier root (use `/combattoggle help`) |
| `/combattoggle tag` | Extend-only | Set-exact (can shorten or extend) |
| `/combattoggle debug` | `debug <player>` | `debug` and `debug <attacker> <victim>` |
| Region `FORCE_COMBAT` literal | `combat` | `combat` or `arena` |
| Region edit extras | `bounds <from> <to>`, `exitguard <bool>` | `exitlock <bool>` *(+ `taggedBlockArenaExit` config)* |
| Group friendly-fire literals | `default \| allow \| deny` | `default \| on \| off` |
| Group admin overlay & bulk set | `group policy`, `group setmode`, `group status` | `group mode`, `group setall` |
