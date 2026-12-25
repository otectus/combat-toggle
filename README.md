# Combat Toggle — NeoForge 1.21.1 (v2.1.0)

Full 2.1.0 parity release of **Combat Toggle** for **Minecraft 1.21.1 / NeoForge 21.1.248+ (Java 21)**.

## Requirements

| | |
|---|---|
| Minecraft | `1.21.1` |
| NeoForge | `21.1.248` – `21.1.x` |
| Java | 21+ |
| Side | Server-first; **optional on clients** (`PayloadRegistrar#optional()` + `hasChannel(...)`) |

## Architecture Highlights (NeoForge 1.21.1)

- **Persistence:** NeoForge `AttachmentType<CombatToggleData>` (`combattoggle:combat_toggle_data`)
  sharing the exact schema-v3 NBT format as Forge 1.20.1, with `PlayerEvent.Clone` honoring
  `clearTagOnDeath`.
- **Optional Networking:** `CustomPacketPayload` + `StreamCodec` registered with
  `event.registrar("5").optional()`. The server checks `player.connection.hasChannel(payload.type())`
  before sending state sync packets, and clients check `hasChannel(...)` before sending keybind or
  hello payloads.
- **Event Ordering:** `LivingIncomingDamageEvent` (`HIGH` refusal + `LOWEST` authorized attempt),
  `LivingDamageEvent.Pre` (`LOWEST` defense-in-depth), `LivingDamageEvent.Post` (`LOWEST` damage
  commit), `LivingChangeTargetEvent` (pet AI targeting suppression), `ServerTickEvent.Post`, and
  `RegisterGuiLayersEvent`.
- **Full 2.1.0 Feature Parity:** Shares the pure `CombatPolicyEngine`, `RegionSpatialIndex`,
  vanilla-client region/arena commands, `ToggleAccessPolicy` + `PermissionAPI`, managed/FTB/vanilla
  groups, indirect potion/cloud/hook/explosion gates, hardened `KEEP_BODY`, `/combattoggle offline`,
  and 6 verified locales (209 keys each).

## World Upgrade Warning

Always **back up your world** before upgrading an existing Minecraft 1.20.1 Forge world to
Minecraft 1.21.1 NeoForge. NeoForge stores entity attachments under `neoforge:attachments` rather
than Forge's `ForgeCaps`; `OfflinePlayerEdits` includes a legacy `ForgeCaps` fallback reader for
inspecting migrated offline playerdata files.

See [`docs/ARENAS_AND_ADMIN_GUIDE.md`](docs/ARENAS_AND_ADMIN_GUIDE.md) for the complete
five-minute arena setup, six configuration recipes, and authoritative precedence reference.
