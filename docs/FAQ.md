# FAQ & Troubleshooting

![Combat Toggle screenshot showing keybind toggle HUD overlay in Minecraft](/screenshots/docs/combat-toggle/combattoggle-keybind-toggle-hud.webp "Pressing V on a modded client — or running /ct on any vanilla or modded client — switches between Peace and Combat mode.")

---

## Installation & connecting

**Can vanilla clients (or modded clients without Combat Toggle) join my server?**
**Yes — on all three platforms in `2.1.0`** (**Forge 1.19.2**, **Forge 1.20.1**, and **NeoForge
1.21.1**). Install the matching `2.1.0` JAR on the server only; vanilla clients pass the handshake,
can use `/ct`, `/combat`, `/peace`, `/combattoggle status`, and `/combattoggle help`, and see live
combat-tag countdowns on the action bar.

**Why did a modded client get disconnected with a network/protocol mismatch?**
Vanilla clients and clients without Combat Toggle pass through freely, but clients that *do* have
an older Combat Toggle JAR installed (such as `2.0.0` on protocol `4` for 1.20.1 or protocol `2`
for 1.19.2) must update to `2.1.0` (protocol `5` on 1.20.1/1.21.1; protocol `3` on 1.19.2) so
their HUD and packets match the server.

**Does Combat Toggle work in single-player?**
Yes, on all three platforms. You can test the HUD, keybind, regions, groups, commands (with cheats
enabled), and LAN multiplayer.

---

## Toggling, permissions & cooldowns

**Why do `/ct`, `/combat`, `/peace`, and <kbd>V</kbd> say self-toggling is disabled or locked?**
The server has `toggleAccessPolicy` set to `ADMIN_ONLY` or `PERMISSION_GATED` (in `[admin]` on
1.20.1/1.21.1; `[server]` on 1.19.2), or a permissions mod denied `combattoggle.toggle` /
`combattoggle.self_set` (`combattoggle.self.set` on 1.19.2). Ask an administrator or check
`/combattoggle status`.

**Why can't a moderator with `combattoggle.admin.set` use `bypass=true`?**
In `2.1.0`, bypass authority is deliberately separated into its own permission node:
**`combattoggle.admin.bypass`**. Grant that node only to staff who should be allowed to override
combat tags and cooldowns (and note `allowAdminBypassCooldown` / `allowAdminBypassTag` must also be
`true`).

**Why can't I switch back to Peace mode after hitting someone?**
You have either an active **combat tag** (default 30s) or an active **cooldown** (default 10 min
from PvP). Run `/combattoggle status` to see which restriction is blocking you and how much time
remains.

**Why doesn't the `CD:` timer show under my badge while I'm in Peace mode on 1.20.1 / 1.21.1?**
Under default `cooldownScope = PEACE_ONLY`, your cooldown only blocks `Combat → Peace`, never
`Peace → Combat`. The HUD only displays cooldowns that restrict your **next** switch. Set
`showInformationalCooldown = true` in `config/combattoggle-client.toml` if you want to view
non-blocking cooldowns too.

**I set both `forceCombatWhileTagged = true` and `allowToggleWhileTagged = true`, why can't tagged players enter Peace?**
`forceCombatWhileTagged` always wins over `allowToggleWhileTagged`. To allow tagged players to
toggle to Peace, set `forceCombatWhileTagged = false` and `allowToggleWhileTagged = true`.

**Why didn't my cooldown or tag count down while the server was stopped?**
All persisted timers run on **overworld game ticks** (20 ticks/second). When the server stops, game
time pauses. If `combatLogAction = FREEZE_TAG` (default on 1.19.2; opt-in on 1.20.1/1.21.1) or
`freezeCooldownOffline = true`, timers also pause while *you* are offline even when the server
stays running.

**My tag expired — why didn't my mode revert to Peace?**
- On **Forge 1.20.1 & NeoForge 1.21.1**, `restoreModeAfterTag` defaults to `true`, only reverts if
  you were force-flipped into Combat by a tag, and cancels the restore if you or an admin
  deliberately changed your mode during the tag (or if `/combattoggle untag` was used).
- On **Forge 1.19.2**, `revertModeOnTagExpiry` defaults to `false` — enable it in `[cheese]` if you
  want natural online tag expiries to revert mode.
- Note: Tags earned inside a `FORCE_COMBAT` arena never overwrite your saved Peace preference in
  the first place — leaving the arena restores Peace automatically.

---

## Combat rules, arenas, groups & protection

**Why did someone hit me while my saved preference is Peace?**
Run `/combattoggle status` (or ask an admin to run `/combattoggle debug <player>` on 1.20.1/1.21.1
or `/combattoggle debug <attacker> <victim>` on 1.19.2) and check:
1. **Forced arena (`FORCE_COMBAT`):** Standing inside a PvP arena overrides your effective mode to
   Combat while you are inside (your saved Peace preference returns automatically when you exit).
2. **`GROUP_CONTROLLED` mode:** If the server enabled `groupModePolicy = GROUP_CONTROLLED`, your
   group's `COMBAT` policy can override individual preference (shown on HUD and in chat).
3. **`requireBothCombatEnabled = false`:** Asymmetric mode lets Combat attackers hit Peace players.
4. **`enabledDimensions`:** The current dimension may be outside the server's configured list.
5. **Out-of-scope damage:** Pure environmental griefing (lava, fire, cactus, anvil traps), vanilla
   `SnowGolem` snowballs, or third-party mods that mutate health directly via `setHealth()` without
   firing loader damage events.

**Why can't two Combat-mode players hurt each other?**
Check `/combattoggle status` and `/combattoggle region here` for:
1. Vanilla `server.properties` `pvp=false`, or another land-claim/protection mod cancelling hits.
2. Hard safe zone (`FORCE_PEACE` region or `spawnSafeRadius`) at the attacker, victim, or
   projectile launch origin.
3. Cross-border arena protection (`allowCrossBorderArenaPvp = false` blocks hitting across the edge
   of a `FORCE_COMBAT` arena), group-restricted arena admission, or `arenaOnlyWorld = true`.
4. Shared group with friendly fire disabled (`groupFriendlyFireEnabled = false`, per-group
   `deny`/`off`, FTB Teams party/server team, or vanilla scoreboard team with `friendlyFire=false`).
5. Active `respawnProtectionSeconds` or `arenaEntryGraceSeconds`, or a damage type listed in
   `blockedDamageTypes`.

**Why didn't a shield-blocked hit start a combat tag?**
Check `tagOnAttemptedHit` (`[enforcement]` on 1.20.1/1.21.1, default `false`; `[cheese]` on 1.19.2,
default `true`). When `true`, authorized attacks that survive upstream claim/region checks tag even
if absorbed by a shield.

**Are my wolves, horses, and modded summons protected?**
Yes, when `protectPeacePlayersPets = true` (default) and `protectOfflineOwnersPets = true`
(default). Tamed `OwnableEntity` pets, tamed horses (including the 2.1.0 Forge 1.19.2
`AbstractHorse` fix), ridden mounts, Ars Nouveau summons, Iron's Spells 'n Spellbooks summons, and
Villager Recruits companions are all protected — and `suppressPetPvpTargeting = true` stops pets
from retaliating against protected players while leaving PvE untouched.

---

## Combat logging & escape restrictions

**Why can't I run `/home`, `/tp`, throw ender pearls, or use portals while tagged?**
The server has tagged escape restrictions enabled (`taggedBlockedCommands`,
`taggedBlockEnderTeleport`, `taggedBlockPortals`, `taggedBlockElytra`, `taggedBlockRiptide`) under
`[lifecycle]` (1.20.1/1.21.1) or `[cheese]` (1.19.2). On 1.19.2, command/pearl/portal blocking is
enabled by default; on 1.20.1/1.21.1 it is opt-in.

**I logged out while tagged and saw a zombie with my name (or lost my items)!**
The server set `combatLogAction` to `KILL` or `KEEP_BODY`. Under `KEEP_BODY`, a no-AI stand-in
zombie holds your inventory for the remaining tag duration (only killable by players, skipped if
`keepInventory = true`). If nobody killed it before it expired or you reconnected, your items are
merged safely back into your inventory on login.

---

## HUD & nameplates

**Why isn't my nameplate changing colour or showing `⚔` / `☕`?**
1. Check `useScoreboardTeams = true`.
2. Under the default `teamConflictPolicy = PRESERVE_EXISTING` (on all three platforms in 2.1.0), if
   you already belong to a vanilla `/team` or another mod's scoreboard team, Combat Toggle leaves
   that team intact and skips applying its nameplate.
3. If a non-Combat-Toggle team already uses `combatTeamName` / `peaceTeamName`, Combat Toggle
   refuses to overwrite it — rename the team names in config and run `/combattoggle reload` or
   `/combattoggle resync`.
4. Ensure `combatEmoji` / `peaceEmoji` use BMP Unicode characters (`U+0000`–`U+FFFF`, max 8 chars).

**My HUD badge shows COMBAT even though I'm in Peace mode!**
In `2.1.0`, the HUD truthfully shows your **effective** mode. Look beneath the badge: you are
inside a `FORCE_COMBAT` arena or a `GROUP_CONTROLLED` Combat group, and your `Saved: Peace`
preference is shown right below it and preserved automatically when you leave.

---

## Upgrading & world migration

**What changes when upgrading from 2.0.0 to 2.1.0?**
All `2.0.0` config keys, platform defaults, regions, and saved player modes carry forward
automatically (`schema v2 → v3`). Network protocols bumped (`4 → 5` on 1.20.1; `2 → 3` on 1.19.2)
and vanilla clients are now supported on **all three platforms**; `2.0.0` modded clients need to
update to `2.1.0`.

**Can I upgrade an existing Forge 1.20.1 world to NeoForge 1.21.1?**
Back up your world before upgrading Minecraft versions. NeoForge 1.21.1 stores player state in
`neoforge:attachments/combattoggle:combat_toggle_data` instead of Forge's
`ForgeCaps/combattoggle:state`; `/combattoggle offline` includes a legacy `ForgeCaps` read fallback
for inspecting upgraded offline playerdata files.

---

## Bug-report checklist

When opening an issue at [github.com/otectus/combat-toggle/issues](https://github.com/otectus/combat-toggle/issues), please include:

1. **Versions:** Minecraft version (`1.19.2`, `1.20.1`, or `1.21.1`), loader & version
   (Forge / NeoForge), Java version (`17` or `21`), and Combat Toggle version (`2.1.0`).
2. **Diagnostics:**
   - **Forge 1.20.1 / NeoForge 1.21.1:** Output of `/combattoggle debug <player>` and `/combattoggle region here`.
   - **Forge 1.19.2:** Output of `/combattoggle debug`, `/combattoggle debug <attacker> <victim>`, and `/combattoggle get <player>`.
3. **Config files:** `<world>/serverconfig/combattoggle-server.toml` (and `config/combattoggle-client.toml` for HUD issues).
4. **Logs & reproduction:** `logs/latest.log` / `logs/debug.log` and minimal steps to reproduce.
