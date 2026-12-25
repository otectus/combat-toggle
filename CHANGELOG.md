# Changelog — NeoForge 1.21.1

## 2.1.0

Initial **NeoForge 1.21.1** (`21.1.248+`, Java 21) parity release matching Combat Toggle 2.1.0 on
Forge 1.20.1 and Forge 1.19.2.

### Implemented
- Full port of the pure `CombatPolicyEngine`, `RegionSpatialIndex`, `TogglePolicy`, `CooldownPolicy`,
  and `TagPolicy` core with zero Forge-only imports.
- NeoForge `AttachmentType` persistence (`combattoggle:combat_toggle_data`) using schema v3 NBT,
  plus legacy `ForgeCaps` fallback reading in `OfflinePlayerEdits`.
- Optional `CustomPacketPayload` + `StreamCodec` networking (`event.registrar("5").optional()`)
  guarded by `hasChannel(...)` on both server and client so vanilla and unmodded clients never
  receive custom payloads on an absent channel.
- Native NeoForge 1.21.1 combat hooks (`LivingIncomingDamageEvent`, `LivingDamageEvent.Pre`/`.Post`,
  `LivingChangeTargetEvent`, `ProjectileImpactEvent`, `MobEffectEvent.Applicable`,
  `ExplosionEvent.Detonate`, `ServerTickEvent.Post`) and `RegisterGuiLayersEvent` HUD overlay.
- Full 2.1.0 regions/arenas, `ToggleAccessPolicy` + `PermissionAPI`, managed/FTB/vanilla groups,
  soft Iron's Spells / Recruits summon adapters, hardened `KEEP_BODY`, and 6 verified locales (209 keys).
- Verified with `check_mod.py` (0 errors, 0 warnings), **110 JUnit tests**, **11 NeoForge GameTests**
  (`runGameTestServer`), and an isolated dedicated-server boot on NeoForge `21.1.250`.
