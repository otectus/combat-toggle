# Releasing Combat Toggle

## 1. Decide the version

Semantic versioning, where "the API" means `com.runecraft.combattoggle.api` and
`...api.events` / `...api.event`, the network protocol, and the saved player-state NBT schema.

| Change | Bump |
|---|---|
| Breaking API signature/enum change or breaking behavioural contract change | **major** |
| New feature, new config option, new API method, backward-compatible schema migration | **minor** |
| Bug fix with no contract change | **patch** |

Update version coordinates in all three release variants:
- Forge 1.20.1: `mod_version` in `gradle.properties`
- Forge 1.19.2: `version` in `forge-1.19.2/build.gradle` and `forge-1.19.2/src/main/resources/META-INF/mods.toml`
- NeoForge 1.21.1: `mod_version` in `neoforge-1.21.1/gradle.properties`

---

## 2. Pre-release checklist (per variant)

- [ ] `./gradlew clean build --warning-mode all` passes on Forge 1.20.1 (JDK 17), Forge 1.19.2 (JDK 17), and NeoForge 1.21.1 (JDK 21).
- [ ] `./gradlew runGameTestServer` passes all GameTests on all three variants.
- [ ] `CHANGELOG.md`, `forge-1.19.2/CHANGELOG.md`, and `neoforge-1.21.1/CHANGELOG.md` document this release accurately.
- [ ] `docs/SEMANTICS.md`, `docs/ARENAS_AND_ADMIN_GUIDE.md`, `docs/*.md`, `docs/manifest.json`, and variant `README.md` files match shipped source code, defaults, commands, and permission nodes.
- [ ] Network protocol version is bumped and documented if wire formats changed (`"5"` on 1.20.1/1.21.1, `"3"` on 1.19.2).
- [ ] Player-data schema migration is tested if persisted fields changed (currently schema `v3`).
- [ ] All 6 locales (`en_us`, `de_de`, `fr_fr`, `pt_br`, `ru_ru`, `zh_cn`) pass translation key & placeholder verification.
- [ ] Builds are reproducible across two consecutive `./gradlew clean build` runs (`sha256sum` matches).
- [ ] Output JARs carry `logo.png`, valid `mods.toml` / `neoforge.mods.toml`, and license metadata (`combattoggle-forge-1.19.2-<ver>.jar`, `combattoggle-forge-1.20.1-<ver>.jar`, `combattoggle-neoforge-1.21.1-<ver>.jar`).
- [ ] Manual test matrix below completed.

---

## 3. Manual test matrix

**Optional client & dedicated server (all 3 platforms)**

- [ ] Dedicated server boots cleanly with zero client classes loaded (`NoClassDefFoundError` absent).
- [ ] Unmodded vanilla client connects with no red version mismatch, runs `/ct`, `/combat`, `/peace`, `/combattoggle status`, sees action-bar countdowns, and receives private `clientModNotice` (when enabled).
- [ ] Modded `2.1.0` client connects, sends `C2SClientHelloPacket`, suppresses `clientModNotice`, renders effective-mode HUD only after initial sync, and works with <kbd>V</kbd> keybind.
- [ ] Outdated modded client (`2.0.0`) receives a clean protocol-mismatch refusal.

**PvP policy, arenas, groups & indirect vectors**

- [ ] Mutual Peace/Combat matrix blocks knockback, hurt sound, and advancements before damage.
- [ ] `FORCE_PEACE` and `spawnSafeRadius` block hits in both directions including projectiles and explosions launched across the border.
- [ ] `FORCE_COMBAT` arena forces PvP only inside the same arena (`allowCrossBorderArenaPvp=false`), preserves saved Peace preference on exit, and displays truthful effective mode on HUD.
- [ ] Shared managed group / vanilla team / FTB Teams party honors `groupFriendlyFireEnabled=false` and excludes Combat Toggle visual teams (`ct_combat` / `ct_peace`) from group identity.
- [ ] Tamed wolves, horses (including 1.19.2 unridden `AbstractHorse`), offline owners' pets, harmful potions/clouds, fishing hooks, and crystal/anchor/bed explosions obey `CombatPolicyEngine`; pet AI targeting stays suppressed against protected players while normal PvE works.

**Administration, combat logging & upgrades**

- [ ] `toggleAccessPolicy = ADMIN_ONLY` blocks `/ct`, `/combat`, `/peace`, <kbd>V</kbd>, and player API uniformly.
- [ ] Delegated staff with `combattoggle.admin.set` (without `combattoggle.admin.bypass`) cannot run `bypass=true`.
- [ ] `combatLogAction = FREEZE_TAG` / `KILL` / `KEEP_BODY` (including `keepInventory=true` safety and login inventory merge) behave without dupes or item loss.
- [ ] `teamConflictPolicy = PRESERVE_EXISTING` leaves foreign scoreboard teams untouched.
- [ ] `/combattoggle reload` atomically applies valid edits and retains last-known-good settings on invalid config.
- [ ] Upgrading an existing `2.0.0` world migrates schema `v2 → v3` cleanly with no phantom cooldowns or lost modes.

---

## 4. Tag and publish

Verify git tags match the release version across artifacts, generate `SHA256SUMS.txt` for all
three JARs, and publish the exact tested artifacts with matching CurseForge/GitHub metadata.
