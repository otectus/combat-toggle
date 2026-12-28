# Compatibility & Ports

Combat Toggle `2.1.0` has **zero required external dependencies** across **Forge 1.19.2**,
**Forge 1.20.1**, and **NeoForge 1.21.1**. This page documents optional client support, network
protocols, loader/version differences, optional soft mod integrations, scoreboard coexistence,
and automation/FakePlayer handling.

![Combat Toggle screenshot showing status debug chat in Minecraft](/screenshots/docs/combat-toggle/combattoggle-status-debug-chat.webp "Diagnostic commands let server administrators inspect live effective policy, group membership, scoreboard teams, and metrics.")

---

## Platform & network protocol matrix (v2.1.0)

| Platform | Minecraft | Loader Floor | Java | Network Protocol | Client Required? | Dedicated-Server Isolation |
|---|---|---|---|---|---|---|
| **Forge 1.19.2** | `1.19.2` (`[1.19.2,1.20)`) | Forge `43.0.0+` | 17 | `"3"` (`SimpleChannel` + `acceptMissingOr`, `IGNORE_SERVER_VERSION`) | **No (optional)** | `verifyServerSafety` + `Dist.CLIENT` |
| **Forge 1.20.1** | `1.20.1` (`[1.20.1]`) | Forge `47.3.0` – `47.x` | 17+ | `"5"` (`SimpleChannel` + `acceptMissingOr`, `IGNORE_SERVER_VERSION`) | **No (optional)** | `verifyServerSafety` + `Dist.CLIENT` |
| **NeoForge 1.21.1** | `1.21.1` (`[1.21.1,1.21.2)`) | NeoForge `21.1.248` – `21.1.x` | 21+ | `"5"` (`CustomPacketPayload` + `PayloadRegistrar#optional()` + `hasChannel(...)`) | **No (optional)** | `verifyServerSafety` + `Dist.CLIENT` |

### Optional client handshake details

- **Vanilla clients & modded clients without Combat Toggle:** Connect freely on **all three
  platforms** with no red version mismatch in the server list. The server sends no custom payloads
  to unsupported peers (`hasChannel(...)` check on NeoForge 1.21.1; silent drop on Forge
  `SimpleChannel`), while delivering full gameplay and action-bar/title/boss-bar feedback over
  standard vanilla packets.
- **Modded clients with Combat Toggle:** Send `C2SClientHelloPacket` on join so the server
  suppresses `clientModNotice` and reports their installed version in `/combattoggle get` and
  `/combattoggle list`. Outdated Combat Toggle clients (e.g. `2.0.0` on protocol `4` or `2`)
  receive a clean handshake rejection and must update to `2.1.0`.
- **State sync packet (`S2CSyncStatePacket`):** Carries preferred mode, effective mode, override
  kind & label (clamped to 64 chars), self-toggle permission flag, clamped countdown seconds
  (`[0, 86400]`), warm-up state, and grace/protection timer (plus `cooldownBlocksNextToggle` and
  `cooldownSource` on 1.20.1 & 1.21.1).

---

## Loader & architecture differences

| Aspect | Forge 1.19.2 | Forge 1.20.1 | NeoForge 1.21.1 |
|---|---|---|---|
| **Player persistence** | Forge Capability (`ForgeCaps/combattoggle:state`, schema `v3`) | Forge Capability (`ForgeCaps/combattoggle:state`, schema `v3`) | NeoForge `AttachmentType` (`neoforge:attachments/combattoggle:combat_toggle_data`, schema `v3`, with legacy `ForgeCaps` read fallback in `OfflinePlayerEdits`) |
| **Damage hooks** | `LivingAttackEvent` (`HIGH`/`LOWEST`), `LivingHurtEvent` (`LOWEST`) | `LivingAttackEvent` (`HIGH`/`LOWEST`), `LivingHurtEvent` (`LOWEST`) | `LivingIncomingDamageEvent` (`HIGH`/`LOWEST`), `LivingDamageEvent.Pre`/`.Post` (`LOWEST`) |
| **HUD registration** | `RegisterGuiOverlaysEvent` (`combat_toggle`) + in-game drag config GUI | `RegisterGuiOverlaysEvent` (`combat_toggle`) | `RegisterGuiLayersEvent` (`aboveAll`) |
| **Resource pack format** | `pack_format = 9` | `pack_format = 15` | `pack_format = 34` |
| **Shipped locales** | 6 locales (`205` keys each) | 6 locales (`209` keys each) | 6 locales (`209` keys each) |
| **Damage-type denylist** | `DamageSource#getMsgId()` strings | Data-driven `DamageType` resource IDs | Data-driven `DamageType` resource IDs |
| **Java API event package** | `com.runecraft.combattoggle.api.event` | `com.runecraft.combattoggle.api.events` | `com.runecraft.combattoggle.api.events` (`ICancellableEvent` on `CombatToggleStateChangeEvent`) |

---

## Optional mod integrations (zero hard dependencies)

Combat Toggle automatically detects the following mods at runtime via `ModList` + cached reflection
and degrades silently with zero crashes when they are absent or on an incompatible version:

| Optional Mod | Mod ID | Integration Behaviour | When Absent |
|---|---|---|---|
| **FTB Teams** | `ftbteams` | Reads party and server team memberships (`ftbteams:<uuid>`) for group friendly-fire policies and group-restricted arenas. Single-player personal FTB teams are ignored. | Silently skipped; group-restricted arenas fail closed for non-members. |
| **Ars Nouveau** | *(native)* | `ISummon` implements vanilla `OwnableEntity`, so summons automatically obey owner PvP rules, offline owner protection, and `LivingChangeTargetEvent` AI suppression. | Native `OwnableEntity` path. |
| **Iron's Spells 'n Spellbooks** | `irons_spellbooks` | Soft reflection on `IMagicSummon#getSummoner()` attributes summoned mobs to their caster for both damage enforcement and pet AI target suppression. | Silently skipped. |
| **Villager Recruits** | `recruits` | Soft reflection on `AbstractRecruitEntity#getOwner()` / `getOwnerUUID()` attributes hired recruits to their player owner (including offline owner protection). | Silently skipped. |
| **LuckPerms / FTB Ranks** | *(PermissionAPI)* | All 18 `combattoggle.*` boolean permission nodes register via Forge/NeoForge `PermissionGatherEvent.Nodes`. | Falls back to `toggleAccessPolicy` and `adminPermissionLevel`. |

---

## Scoreboard & nameplate coexistence

Vanilla Minecraft allows each player to belong to **at most one scoreboard team**. On **all three
platforms** in `2.1.0`:

- **Default `teamConflictPolicy = PRESERVE_EXISTING`:** Combat Toggle records which teams it
  created in `TeamOwnershipData` (`combattoggle_teams.dat`). Players already on a vanilla `/team`
  or third-party mod scoreboard team (factions, minigames, permissions/tab mods) are **never
  evicted**; Combat Toggle skips applying its visual nameplate for those players.
- **Strict exclusion from groups:** Combat Toggle's own visual teams (`ct_combat`, `ct_peace`, and
  any team tracked in `TeamOwnershipData`) are strictly excluded by `GroupService` so visual
  indicators are never mistaken for factions or friendly-fire groups.
- **Pre-existing team-name collisions:** If a foreign team already uses `combatTeamName` or
  `peaceTeamName`, Combat Toggle refuses to repaint it under `PRESERVE_EXISTING` and logs a warning.
- **Disabling teams completely:** Set `useScoreboardTeams = false` to keep Combat Toggle out of
  the scoreboard entirely; empty Combat Toggle teams are cleaned up automatically.

---

## Automation, FakePlayers & modded damage

- **Forge / NeoForge `FakePlayer` (Create deployers, AE2, mechanical attackers):** Explicitly
  excluded in `DamageAttribution` on all three platforms so automation returns `DEFER_TO_VANILLA`
  and never impersonates human PvP opt-in or triggers NPEs on null connections.
- **Claims & land-protection mods:** Combat Toggle runs refusal at `HIGH` (skipping already
  cancelled events) and tagging at `LOWEST` (non-cancelled only). Upstream claim or safe-zone
  cancellations are **never overridden** and **never apply combat tags or cooldowns**.
- **Modded `DamageType` denylist:** Any vanilla or modded damage-type ID (e.g.
  `ars_nouveau:spell`, `irons_spellbooks:fire_magic`, `minecraft:magic` on 1.20.1/1.21.1, or
  `msgId` on 1.19.2) can be listed in `blockedDamageTypes`.
- **Modded custom health mutations:** Combat Toggle governs loader living-damage events, projectile
  impacts, potion applications, explosions, and `LivingChangeTargetEvent`. Third-party mods that
  directly call `setHealth()` without firing damage events — and pure terrain griefing (lava,
  flint & steel, cactus, dripstone, anvil traps) — cannot be intercepted universally; pair with a
  dedicated land-claims mod for terrain protection.
- **Vanilla `SnowGolem`:** Does not implement `OwnableEntity` and stores no creator UUID, so
  snow-golem attacks remain unattributed PvE.

---

## Integration hooks for other mods

Other mods can query `CombatToggleAPI` (server thread only) or subscribe to Combat Toggle's event
bus events:

- **Veto mode switches:** Cancel `CombatToggleStateChangeEvent` (Forge 1.20.1 / NeoForge 1.21.1)
  or `CombatModeChangeEvent.Pre` (Forge 1.19.2).
- **Observe policy, region & group changes:** Subscribe to `PvpBlockedEvent`,
  `CombatRegionChangedEvent`, `CombatGroupPolicyChangedEvent`, and `CombatPolicyReloadedEvent`.
- **Custom disconnect logic (1.20.1 & 1.21.1):** Subscribe to `CombatLoggedOutEvent` and check
  `isCombatLog()`, or use the built-in `combatLogAction` (`FREEZE_TAG`, `KILL`, `KEEP_BODY`).

See [Pack Authors & API](PACK_AUTHORS.md) for code examples and migration guidance.
