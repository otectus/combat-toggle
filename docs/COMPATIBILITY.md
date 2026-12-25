# Compatibility & Ports

Combat Toggle has **no required external mod dependencies** on either 1.20.1 Forge or 1.19.2 Forge. This page covers multiplayer handshake rules, interactions with scoreboard/claims/automation mods, and version differences between the two Forge ports.

---

## Side requirements & network protocol

| Port | Network protocol | Client required? | Vanilla clients allowed? | Dedicated-server safety |
|---|---|---|---|---|
| **1.20.1 Forge** | `v4` (`PROTOCOL::equals`) | **Yes** | **No** (rejected at handshake) | Strictly isolated `client/` package verified by Gradle `verifyServerSafety` task |
| **1.19.2 Forge** | `v2` (`acceptMissingOr(PROTOCOL::equals)`) | **No** (optional) | **Yes** (`displayTest = "IGNORE_SERVER_VERSION"`) | `@Mod.EventBusSubscriber(Dist.CLIENT)` isolation + `player.connection == null` guards |

- **1.20.1 `S2CSyncStatePacket` (v4):** Sends `enabled`, `tagRemainingSec`, `cooldownRemainingSec`, `cooldownBlocksNextToggle`, and `cooldownSource` so the HUD hides non-restricting cooldowns accurately. Clients on 1.x (protocol v3 or older) are rejected cleanly at handshake.
- **1.19.2 `S2CSyncStatePacket` (v2):** Sends `enabled`, `tagSec`, `cooldownSec`, `warmupSec`, and `pendingCombat` (clamped to `[0, 86400]` seconds). Modded clients also send `C2SClientHelloPacket` on login so the server knows whether to suppress `clientModNotice` and display client versions in `/combattoggle list` / `/get`.

---

## Scoreboard & nameplate mods

Vanilla Minecraft allows each player to belong to **at most one scoreboard team**. When another mod (such as FTB Teams, factions, minigames, or permissions/tab plugins) manages scoreboard teams:

- **On 1.20.1 Forge:**
  - `teamConflictPolicy = PRESERVE_EXISTING` *(default)* automatically detects when a player is already on a team not owned by Combat Toggle (`TeamOwnershipData` SavedData) and leaves that team untouched instead of displacing them.
  - Set `teamConflictPolicy = OVERRIDE` if Combat Toggle should take precedence over external teams.
  - If a pre-existing manual or third-party team already uses `combatTeamName` or `peaceTeamName`, Combat Toggle refuses to repaint it and disables nameplates for that session until renamed.
- **On 1.19.2 Forge:**
  - Because `addPlayerToTeam` evicts a player from any previous team, set `useScoreboardTeams = false` if another mod owns your scoreboard teams. Turning it off removes empty `ct_combat` / `ct_peace` teams cleanly.

---

## Automation, FakePlayers & modded damage

- **Forge `FakePlayer` (Create deployers, AE2, mechanical attackers):**
  - On **1.20.1**, `DamageAttribution` verifies every resolved player against `server.getPlayerList().getPlayer(uuid)`. Since `FakePlayer` entities are not connected players in the player list, they are treated as `UNATTRIBUTED` and never blocked or tagged as Peace players.
  - On **1.19.2**, outbound packets (`PacketHandler.sendToPlayer`) and messages (`ServerFeedback.canReceive`) explicitly guard `player.connection == null` so `FakePlayer` attackers never throw a `NullPointerException`.
- **Modded summons & pets:** Any entity implementing Forge/vanilla `OwnableEntity` is resolved to its owner. On 1.20.1, ownership resolution walks up to `8` links with cycle detection so projectile → summon → player chains resolve safely.
- **Modded `DamageType` denylist (1.20.1):** Any vanilla or modded damage type ID (e.g. `ars_nouveau:spell`, `irons_spellbooks:fire_magic`, `minecraft:magic`) can be added to `blockedDamageTypes` in `combattoggle-server.toml`. Invalid resource locations are logged and ignored on load.
- **Custom mixin damage sources:** Combat Toggle enforces PvP via `LivingAttackEvent` (`HIGH` priority) and `LivingHurtEvent` (`LOWEST` on 1.20.1; normal fallback on 1.19.2). Damage applied by another mod through a custom mixin that bypasses both events cannot be intercepted.
- **Unattributable vanilla mechanics:**
  - On **1.20.1**, vanilla `SnowGolem` (does not implement `OwnableEntity`), `AreaEffectCloud`, lingering potions, and environmental hazards (lava, cactus, flint & steel, suffocation) do not retain player attribution and are outside scope.
  - On **1.19.2**, splash/lingering potions, area-effect clouds, fishing hooks, end crystals, TNT minecarts, beds, and respawn anchors are explicitly gated via `ProjectileGate` and `ExplosionGate`, while environmental traps remain out of scope (use a claims mod for block-grief protection).

---

## Permissions & command integrations

- **1.19.2 Forge (`PermissionAPI`):** Registers 13 Boolean permission nodes (`combattoggle.toggle`, `combattoggle.status`, `combattoggle.client`, `combattoggle.admin.get`, `.set`, `.tag`, `.untag`, `.resetcooldown`, `.resync`, `.reload`, `.list`, `.region`, `.offline`) compatible with **LuckPerms**, **FTB Ranks**, and any Forge `PermissionAPI` provider.
- **1.19.2 root command literals:** `/combat` and `/peace` may collide with other PvP or admin mods that register the same root names; `/ct` and `/combattoggle <subcommand>` are safer fallbacks.
- **1.20.1 Forge:** Uses configurable `adminPermissionLevel` (`0`–`4`, default `2`) checked on every invocation.

---

## Claims, minigame & penalty mod integration

Other mods can listen to Combat Toggle's Forge bus events or call `CombatToggleAPI` directly on the server thread:

- **Safe-zone / claims / arena mods:** Cancel `CombatToggleStateChangeEvent` (1.20.1) or `CombatModeChangeEvent.Pre` (1.19.2) to block toggling in protected zones; on 1.19.2 you can also cancel or adjust `CombatTagEvent`.
- **Combat-log penalty mods (1.20.1):** Subscribe to `CombatLoggedOutEvent` and check `event.isCombatLog()` (`tagRemainingTicks > 0`) to apply custom disconnect penalties (on 1.19.2, this is built in via `combatLogAction`).
- **Anti-cheat / logging mods (1.19.2):** Subscribe to `PvpBlockedEvent` to inspect refused hits (`ATTACKER_PEACE`, `VICTIM_PEACE`, `RESPAWN_PROTECTION`, `REGION`, `SPAWN_SAFE_ZONE`).

See [Pack Authors & API](PACK_AUTHORS.md) for method signatures and code examples.
