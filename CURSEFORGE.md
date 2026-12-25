# Combat Toggle

**A lightweight, server-first mutual-consent PvP utility with PvP regions & arenas, admin-only controls, group friendly-fire policies, pet/mount & indirect-damage protection, and combat-logging safeguards — for Forge 1.19.2, Forge 1.20.1, and NeoForge 1.21.1.**

Combat Toggle lets every player choose whether they participate in PvP (**Peace** vs. **Combat**), while giving server operators dependable arenas, permission-gated or admin-only toggling, and team/group friendly-fire rules — without turning into a heavy claims or factions overhaul. **Install it on your dedicated server and vanilla clients can join freely across all three platforms, use `/ct`, `/combat`, `/peace`, and see live action-bar countdowns with no client install required.**

> **2.1.0 is out across Forge 1.19.2, Forge 1.20.1, and NeoForge 1.21.1!**
> - **PvP Arenas & Regions:** Named `FORCE_PEACE`, `FORCE_COMBAT` (same-arena boundary protection that never overwrites your saved Peace preference), `OPTIONAL_CONSENT`, and `NORMAL` cuboids, plus an opt-in `arenaOnlyWorld` preset and vanilla-client `/combattoggle region pos1` / `pos2` / `create` setup.
> - **Admin-Only & Permission-Gated Toggling:** Choose `SELF_SERVICE`, `PERMISSION_GATED`, or `ADMIN_ONLY`, enforced identically across commands, keybinds, and API, with granular `PermissionAPI` nodes separating `combattoggle.admin.bypass` from `combattoggle.admin.set`.
> - **Groups, Teams & Friendly Fire:** Admin-managed groups (`/combattoggle group`), vanilla scoreboard teams (strictly excluding Combat Toggle's own visual nameplate teams and preserving foreign teams by default), and optional soft FTB Teams integration.
> - **Pet, Mount & Indirect Protection:** Blocks unauthorized PvP damage *and* suppresses unauthorized wolf/pet AI retaliation (`LivingChangeTargetEvent`) while keeping normal PvE untouched — including the Forge 1.19.2 `AbstractHorse` fix and soft adapters for Ars Nouveau, Iron's Spells 'n Spellbooks, and Villager Recruits.
> - **Optional Client Mod Everywhere:** Forge 1.20.1 and NeoForge 1.21.1 now join Forge 1.19.2 as server-installable / vanilla-client-tolerant, with a truthful HUD showing effective mode, arena/group context, lock status, and timers.

### Platform Notes (v2.1.0)
- **Forge 1.19.2** (`combattoggle-forge-1.19.2-2.1.0.jar`, Java 17): Preserves 2.0.0 defaults (`tagOnAttemptedHit=true`, `combatLogAction=FREEZE_TAG`, `clearTagOnDeath=true`, `respawnProtectionSeconds=10`) and includes the in-game HUD settings screen.
- **Forge 1.20.1** (`combattoggle-forge-1.20.1-2.1.0.jar`, Java 17): Preserves 2.0.0 defaults (`tagOnAttemptedHit=false`, `combatLogAction=NONE`, `clearTagOnDeath=false`, `restoreModeAfterTag=true`), gains full 2.1.0 arenas, groups, combat-logging options, pet AI suppression, and optional vanilla-client support.
- **NeoForge 1.21.1** (`combattoggle-neoforge-1.21.1-2.1.0.jar`, Java 21, NeoForge `21.1.248+`): Full 2.1.0 parity using NeoForge `AttachmentType` and optional `CustomPacketPayload` channels. Back up worlds before upgrading from 1.20.1 Forge.

***

## What it does

*   **Peace mode** — PvP is off. Other players' arrows, swords, potions, and projectiles pass harmlessly.
*   **Combat mode** — PvP is on. You can be hit, and you can hit back.
*   Each player decides independently. The default is Peace — new players must opt in.
*   **Server-installable.** Vanilla clients can join, use `/ct` to flip modes, and see live action-bar countdowns with no client install. Modded clients additionally get a rebindable `V` keybind, an on-screen HUD indicator, and an in-game settings screen — and players who don't have it are told once, privately, that it exists.

***

## Features

### Core

*   **Universal commands.** `/ct`, `/combat`, `/peace`, and `/combattoggle status` work from any client — modded or vanilla.
*   **One-key toggle.** Default keybind: `V` (modded clients only). Fully rebindable per-client.
*   **HUD overlay.** 51×19 pixel-art icon (shield for Peace, crossed swords for Combat). Configurable position (9-anchor + custom XY), scale, and per-mode visibility. Hides automatically in inventories and when the HUD is toggled off with `F1`.
*   **Combat tagging.** Any PvP engagement tags both attacker and victim for a configurable duration (default 30s). While tagged, a player cannot switch to Peace mode — no combat-logging via the toggle.
*   **Smart cooldowns.** By default, the cooldown starts only when PvP actually happens, not when players toggle. Players can freely switch modes while farming, building, or exploring.
*   **Persistent state.** Mode, tag timer, and cooldown survive logouts, respawns, dimension changes, and server restarts. Stored on a Forge capability serialized to player data.
*   **Dual-event PvP enforcement.** Primary cancel at `LivingAttackEvent` (HIGH priority) — knockback, hurt sound, and the `PLAYER_HURT_ENTITY` advancement criterion never fire on Peace targets. `LivingHurtEvent` runs as defence-in-depth. Attacker resolution walks projectile owners, primed-TNT owners, and tamed pets, so wolves, snow golems, and ignited TNT are correctly attributed.

### Anti-cheese (new in 2.0.0)

*   **Combat logging is dead.** Tick deadlines keep running while a player is offline, so disconnecting used to be a complete escape from a losing fight. Choose your policy with `combatLogAction`: **freeze the tag** (default — offline time stops counting), **kill** the logger, or **leave a lootable body** holding their inventory for the remaining tag.
*   **No teleporting out of a fight.** While combat-tagged, a configurable list of commands (`/home`, `/tp`, `/spawn`, `/back`, …) is refused, along with ender pearls, chorus fruit, portal travel, and optionally elytra and riptide.
*   **The sneaky damage paths are closed.** Harmful splash and lingering potions, fishing-rod yanks, and explosions from end crystals, TNT minecarts, respawn anchors, and beds are all gated through the same PvP check — none of them produce an attributable damage event on their own.
*   **Pets and mounts count.** Killing a Peace player's wolf, cat, parrot, or horse — or the mount they're riding — resolves to the owner and is refused.
*   **No shield-camping.** Tags apply the moment an allowed attack is attempted, not only when damage lands, so a player whose hits are fully blocked can't fight a whole engagement and then `/peace` out.
*   **No spawn-camping.** Combat tags clear on death, and respawning grants a short protection window that ends the instant the protected player attacks anyone.
*   **Optional toggle warm-up.** Set `toggleWarmupSeconds` and a mode change takes effect after a delay, cancelled by taking or dealing damage — the standard PvP-flag anti-cheese.

### Zones and regions (new in 2.0.0)

*   **`/combattoggle region`** defines named cuboids that force Peace, force Combat, or explicitly restore normal rules. Persisted per-dimension in the world save, resolved by priority, no third-party dependency.
*   **`spawnSafeRadius`** covers the common case in one setting: everyone within N blocks of world spawn is treated as Peace, in both directions.
*   **`enabledDimensions`** switches the whole system off in a creative or build world.

### Social

*   **Nameplate coloring.** Players in Combat mode get red nameplates; Peace players get blue. Disable if you already use scoreboard teams for something else.
*   **Emoji/text prefixes.** Configurable glyphs (defaults: crossed swords and a coffee mug) appear before the player name so the state is unmistakable from any angle.
*   **Throttled feedback.** Attackers who hit a peace-mode target get a one-line chat message explaining why nothing happened (throttled so it never spams).

### Player commands

No permissions required.

| Command                                       |Purpose                                           |
| --------------------------------------------- |------------------------------------------------- |
| <code>/ct</code>                              |Toggle Combat ↔ Peace.                            |
| <code>/combat</code>                          |Set yourself to Combat mode.                      |
| <code>/peace</code>                           |Set yourself to Peace mode.                       |
| <code>/combattoggle status</code>             |Show your own mode, tag, cooldown, and any pending change. |
| <code>/combattoggle client</code>             |What the optional client-side mod adds, with a download link. |
| <code>/combattoggle help</code>               |List every command you can run — clickable, admin entries hidden for non-OP. |

### Admin commands

Require OP level 2, or the matching permission node (LuckPerms / FTB Ranks supported out of the box).

| Command                                                    |Purpose                                                 |
| ---------------------------------------------------------- |------------------------------------------------------- |
| <code>/combattoggle get &lt;player&gt;</code>              |Inspect another player's state, including whether they have the client mod. |
| <code>/combattoggle set &lt;players&gt; &lt;peace\|combat&gt; [bypass]</code> |Force a mode. Accepts selectors. <code>bypass=true</code> overrides cooldown + tag guard. |
| <code>/combattoggle tag &lt;players&gt; [seconds]</code>   |Set a combat tag to exactly this duration (1–3600s).    |
| <code>/combattoggle untag &lt;players&gt;</code>           |Clear a combat tag.                                     |
| <code>/combattoggle resetcooldown &lt;players&gt;</code>   |Clear both toggle and PvP cooldowns.                    |
| <code>/combattoggle list [combat\|peace\|tagged] [page]</code> |Paginated overview of everyone online.               |
| <code>/combattoggle region add\|remove\|list\|info\|here</code> |Manage PvP regions.                                 |
| <code>/combattoggle offline &lt;name&gt; ...</code>        |Edit a player who isn't connected (backed up, atomic write). |
| <code>/combattoggle resync</code>                          |Refresh scoreboard teams and resync HUD state for everyone online. |
| <code>/combattoggle reload</code>                          |Re-apply the server config to live state.               |

### For server owners and modpack authors

*   **Capability-backed state.** Player data lives on a Forge capability (`CombatToggleData`); same in-memory instance for the player's whole session, no per-call NBT churn.
*   **Public API and events.** `CombatToggleAPI` for reads and writes, plus `CombatModeChangeEvent.Pre` (cancellable — veto a toggle from a minigame or claims mod), `.Post`, `CombatTagEvent` (cancellable, mutable duration), and `PvpBlockedEvent` for logging and anti-cheat.
*   **Permission nodes** for every command, each falling back to its previous vanilla level so nothing changes without a permissions mod.
*   **Audit log.** One line per state mutation with actor, target, origin, and old → new — enough to settle a "I never toggled combat" dispute from the server log alone.
*   **Config is validated at load.** Bad team names, unrenderable emoji, and contradictory flag combinations are caught and reported at startup rather than discovered by your players.
*   **Built for throughput.** Scoreboard teams are styled once instead of on every toggle (a single `/ct` used to cost roughly eight full-server packet broadcasts), config reads are off the damage path entirely, and the tick handler does nothing at all unless someone actually has a live timer.
*   **Translation-driven messages.** Every player-facing string is a translation key. Ships with English, German, French, Russian, Simplified Chinese, and Brazilian Portuguese.
*   **Vanilla-tolerant network handshake.** The channel uses `NetworkRegistry.acceptMissingOr(PROTOCOL::equals)`; vanilla clients pass through, sync packets are dropped silently to peers without the channel.
*   **Tested.** A JUnit suite for the timer, cooldown, and migration logic plus in-game Forge GameTests for the PvP matrix, respawn protection, and pet/mount protection — both run in CI.

***

## Installation

1.  Install [Minecraft Forge 43.3.0+](https://files.minecraftforge.net/) for Minecraft 1.19.2.
2.  Drop `combattoggle-2.0.0.jar` into your server's (or client's) `mods/` folder.
3.  Launch. On first run, `combattoggle-server.toml` is generated in your world's `serverconfig/` directory and `combattoggle-client.toml` in the client config folder.

**Server-installable?** Yes. Install on the dedicated server only and vanilla clients can join and use `/ct`, `/combat`, `/peace`, and `/combattoggle status` with no client-side install — and they get live combat-tag countdowns on the action bar too. Players who additionally install the mod client-side get the `V` keybind, the HUD indicator, and an in-game settings screen on top — eye candy over the same server-authoritative logic.

***

## Configuration

### `combattoggle-server.toml`

| Key                                   |Default              |What it does                                                         |
| ------------------------------------- |-------------------- |-------------------------------------------------------------------- |
| <code>cooldownSeconds</code>          |<code>600</code>     |Cooldown duration (10 min). Set to <code>0</code> to disable cooldown entirely. |
| <code>combatTagSeconds</code>         |<code>30</code>      |How long a combat tag lasts after a PvP event.                       |
| <code>requireBothCombatEnabled</code> |<code>true</code>    |If <code>true</code>, PvP only works when both attacker <strong>and</strong> target are in Combat. |
| <code>forceCombatWhileTagged</code>   |<code>true</code>    |Force tagged players into Combat mode.                               |
| <code>allowToggleWhileTagged</code>   |<code>false</code>   |If <code>false</code>, Combat-tagged players cannot switch to Peace. |
| <code>cooldownTriggersOnPvp</code>    |<code>true</code>    |Cooldown starts when a player deals or takes PvP damage.             |
| <code>cooldownTriggersOnToggle</code> |<code>false</code>   |Cooldown starts when a player toggles.                               |
| <code>cooldownAppliesToPeaceOnly</code> |<code>true</code>    |Cooldown only blocks Combat→Peace; Peace→Combat is always instant.   |
| <code>allowAdminBypassCooldown</code> |<code>true</code>    |<code>bypass=true</code> on <code>/combattoggle set</code> actually works. |
| <code>useScoreboardTeams</code>       |<code>true</code>    |Disable to keep Combat Toggle out of the scoreboard entirely.        |
| <code>useEmojiPrefixes</code> / <code>useNameplateColors</code> |<code>true</code> / <code>true</code> |Independent toggles for the two visual effects.                      |
| <code>combatEmoji</code> / <code>peaceEmoji</code> |<code>⚔</code> / <code>☕</code> |Any BMP Unicode.                                                     |
| <code>combatTeamName</code> / <code>peaceTeamName</code> |<code>ct_combat</code> / <code>ct_peace</code> |Rename to avoid clashes. Validated at load.                          |

### `combattoggle-server.toml` — 2.0.0 additions

Every one of these has a safe default; an untouched 1.2.0 config needs no edits.

| Key                                   |Default              |What it does                                                         |
| ------------------------------------- |-------------------- |-------------------------------------------------------------------- |
| <code>combatLogAction</code>          |<code>FREEZE_TAG</code> |What happens when a tagged player disconnects: <code>NONE</code>, <code>FREEZE_TAG</code>, <code>KILL</code>, or <code>KEEP_BODY</code>. |
| <code>clearTagOnDeath</code>          |<code>true</code>    |Clear the combat tag on death, so nobody can be chain-killed at their bed. |
| <code>respawnProtectionSeconds</code> |<code>10</code>      |PvP immunity after respawning; ends early if the protected player attacks. |
| <code>taggedBlockedCommands</code>    |<code>["home","tp","tpa","tpaccept","spawn","warp","rtp","back"]</code> |Root commands refused while combat-tagged.       |
| <code>taggedBlockEnderTeleport</code> / <code>taggedBlockPortals</code> |<code>true</code> |Block pearls, chorus fruit, and dimension travel while tagged. |
| <code>taggedBlockElytra</code> / <code>taggedBlockRiptide</code> |<code>false</code> |Block flight and riptide while tagged.                 |
| <code>gatePotionsAndHooks</code>      |<code>true</code>    |Run harmful potions and fishing hooks through the PvP check.         |
| <code>protectPeacePlayersPets</code>  |<code>true</code>    |Protect pets and mounts by resolving to their owner.                 |
| <code>tagOnAttemptedHit</code>        |<code>true</code>    |Tag on an allowed attempt, so shield-blocking isn't a loophole.      |
| <code>tagVictimOnlyIfInCombat</code>  |<code>true</code>    |With <code>requireBothCombatEnabled=false</code>, don't drag a Peace victim into PvP. |
| <code>toggleWarmupSeconds</code>      |<code>0</code>       |Delay before a mode change applies; damage cancels it. 0 = off.      |
| <code>combatTagSecondsAttacker</code> / <code>...Victim</code> |<code>-1</code> |Separate durations per side; -1 inherits <code>combatTagSeconds</code>. |
| <code>cooldownAppliesToVictim</code>  |<code>true</code>    |Whether being attacked also starts the victim's cooldown.            |
| <code>spawnSafeRadius</code>          |<code>0</code>       |Blocks around world spawn treated as Peace for everyone. 0 = off.    |
| <code>enabledDimensions</code>        |<code>[]</code>      |Dimensions where the mod is active. Empty = everywhere.              |
| <code>useActionBarTimers</code>       |<code>true</code>    |Live combat-tag countdown on the action bar — works on vanilla clients. |
| <code>useTitleOnModeChange</code> / <code>useBossBarTimer</code> |<code>false</code> |Optional title flash and boss bar.                       |
| <code>notifyVictimOnBlockedPvp</code> |<code>false</code>   |Tell the victim when someone tried to hit them.                      |
| <code>clientModNotice</code>          |<code>ONCE</code>    |Tell players without the client mod that it exists: <code>OFF</code>, <code>ONCE</code>, <code>EVERY_JOIN</code>. |
| <code>defaultMode</code> / <code>resetModeOnJoin</code> |<code>PEACE</code> / <code>false</code> |Starting mode, and whether every login resets to it. |
| <code>groupTabListByMode</code>       |<code>false</code>   |List Combat players before Peace players in the tab list.            |
| <code>auditLog</code>                 |<code>true</code>    |One log line per state mutation.                                     |

### `combattoggle-client.toml`

| Key                                  |Default              |What it does                                                              |
| ------------------------------------ |-------------------- |------------------------------------------------------------------------- |
| <code>hudEnabled</code>              |<code>true</code>    |Master switch for the HUD icon.                                           |
| <code>hudShowInCombatMode</code>     |<code>true</code>    |Show the icon while in Combat mode.                                       |
| <code>hudShowInPeaceMode</code>      |<code>true</code>    |Show the icon while in Peace mode.                                        |
| <code>hudAnchor</code>               |<code>TOP_CENTER</code> |One of <code>TOP_LEFT</code>, <code>TOP_CENTER</code>, <code>TOP_RIGHT</code>, <code>CENTER_LEFT</code>, <code>CENTER</code>, <code>CENTER_RIGHT</code>, <code>BOTTOM_LEFT</code>, <code>BOTTOM_CENTER</code>, <code>BOTTOM_RIGHT</code>, <code>CUSTOM</code>. |
| <code>hudOffsetX</code>              |<code>0</code>       |Inward pixel offset from the anchor. Absolute screen X if <code>hudAnchor=CUSTOM</code>. |
| <code>hudOffsetY</code>              |<code>6</code>       |Inward pixel offset from the anchor. Absolute screen Y if <code>hudAnchor=CUSTOM</code>. |
| <code>hudScale</code>                |<code>1.0</code>     |Range 0.5–3.0.                                                            |
| <code>hudShowTimers</code>           |<code>true</code>    |Show tag/cooldown countdown text below the icon.                          |
| <code>hudTextOnly</code>             |<code>false</code>   |Skip the icon and render text only.                                       |
| <code>hudTagColor</code> / <code>hudCooldownColor</code> |<code>FF5555</code> / <code>FFAA00</code> |Timer colours as <code>RRGGBB</code> or <code>AARRGGBB</code>. |
| <code>hudLowTimeFlash</code>         |<code>true</code>    |Pulse the tag readout during its last 5 seconds.                          |
| <code>hudSoundOnModeChange</code> / <code>hudSoundOnTagExpiry</code> |<code>false</code> |Optional client-local audio cues.                     |

**Easier than editing TOML:** open **Mods → Combat Toggle → Config** and drag the indicator to where you want it. The screen works out the anchor-relative offsets for you.

***

## Upgrading from 1.2.0

Nothing is lost — mode, active tags, and cooldowns all carry over.

*   **No config changes needed.** Every existing key keeps its name and meaning. New keys are appended with defaults chosen so an untouched config becomes *safer* (combat-log freezing, tags clearing on death, potion and hook gating) without changing the feel of legitimate play.
*   **Player data migrates automatically.** The capability schema goes to version 2; persisted `0` timestamps become an explicit "never happened" sentinel, which is what fixes the phantom-cooldown bug on young worlds.
*   **Network protocol is now `"2"`.** Vanilla clients are unaffected. 1.2.x modded clients get a clean handshake rejection and must update.
*   **`/combattoggle reload` is no longer an alias of `resync`** — it re-applies the server config to live state.

***

## Upgrading from 1.1.x

*   **Mode is preserved.** Whatever mode (Combat or Peace) each player was last in carries through on first 1.2.0 login.
*   **In-flight tags and cooldowns reset on first 1.2.0 login.** The 1.1.x persistent timers were wall-clock milliseconds with no clock-source guarantee; converting them to the new game-tick clock isn't safe, so they're dropped. New tags/cooldowns from 1.2.0 onward use a monotonic, restart-safe game-tick deadline.
*   **The `showHud` server config key is gone.** HUD visibility is purely client-side now via `hudEnabled` in `combattoggle-client.toml`. Existing operator configs keep the orphan key on first read; Forge logs an unused-key warning. Harmless.
*   **Network protocol is `"1"` for the 1.2.x line.** 1.1.x modded clients cannot connect to a 1.2.0 server (handshake rejects); they need to upgrade. Vanilla clients are unaffected.

***

## Compatibility

*   **Minecraft:** 1.19.2
*   **Forge:** 43.3.0 or newer
*   **Java:** 17
*   **Dependencies:** None. No Kotlin, no Architectury, no Cloth Config.
*   **Other PvP mods:** Should coexist with anti-cheat, region protection, and KubeJS. `useScoreboardTeams=false` resolves conflicts with mods that own the scoreboard. Claims and minigame mods can veto toggles through `CombatModeChangeEvent.Pre`.
*   **Permissions:** LuckPerms, FTB Ranks, or any Forge `PermissionAPI` provider.
*   **Multiplayer-only?** No. Single-player works; the toggle still applies to damage interactions with hostile iron golems, etc. (as you'd expect for "PvP enabled/disabled").

***

## Known limitations

*   **Mixin-based damage sources may bypass enforcement.** Combat Toggle cancels at both `LivingAttackEvent` (primary) and `LivingHurtEvent` (fallback). A handful of mods route damage through custom mixins that bypass *both* — those will hit Peace targets. Open an issue with a reproduction if you hit this.
*   **Environmental and indirect kills are out of scope.** Lava placement, flint & steel, cactus and anvil traps, suffocation — that's grief-protection territory and belongs to a claims mod. A PvP-flag mod that half-covered it would create false confidence, so it doesn't pretend to.
*   **Riptide blocking is best-effort.** The trident use is refused while tagged, but a spin attack already in flight is not interrupted.
*   **`/combat` and `/peace` are common literal namespaces.** If another mod or plugin registers the same root, behavior depends on registration order — fall back to `/ct` and `/combattoggle <subcmd>`.
*   **Regions are cuboids only.** Anything more elaborate should ride on the public events.
*   **Vanilla clients have no HUD or keybind.** They get action-bar countdowns and chat instead. By design.

***

## License & Source

*   **License:** GPL-3.0
*   **Source & issues:** [https://github.com/otectus/combat-toggle](https://github.com/otectus/combat-toggle)
*   **Modpack home:** Built for the Runecraft 1.19.2 Forge modpack. Drop it into anything else — it's standalone.

Pull requests and bug reports welcome. Please include server logs, your `combattoggle-server.toml`, and a minimal repro when filing an issue.
