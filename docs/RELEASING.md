# Releasing Combat Toggle

## 1. Decide the version

Semantic versioning, where "the API" means `com.runecraft.combattoggle.api` and `...api.events`, the
network protocol, and the capability NBT schema.

| Change | Bump |
|---|---|
| API signature/enum change, protocol bump, schema change, or a behavioural contract change | **major** |
| New feature, new config option, new API method | **minor** |
| Bug fix with no contract change | **patch** |

Set `mod_version` in `gradle.properties`. Nothing else carries the version — `build.gradle`,
`mods.toml`, and the artifact name all expand from there.

## 2. Pre-release checklist

- [ ] `./gradlew clean build --warning-mode all` passes, with no new warnings.
- [ ] `CHANGELOG.md` has a section for this version; `Unreleased` is empty or removed.
- [ ] `docs/SEMANTICS.md` matches the shipped behaviour for anything that changed.
- [ ] `README.md` config tables match `CTConfig`, including defaults.
- [ ] New config options document their default and their migration behaviour.
- [ ] Protocol bumped **and documented** if the packet shape changed.
- [ ] Capability schema bumped, migration written, and migration **tests** added, if fields changed.
- [ ] API changes reflected in `CombatToggleAPI` Javadoc and the README integration section.
- [ ] No claim in the docs describes coverage the mod does not have.
- [ ] Build is reproducible:
      ```bash
      ./gradlew clean build && sha256sum build/libs/combattoggle-*.jar
      ./gradlew clean build && sha256sum build/libs/combattoggle-*.jar   # must match
      ```
- [ ] JAR contains `META-INF/LICENSE`, `logo.png`, and correctly expanded `mods.toml`.
- [ ] Manual matrix below completed.

## 3. Manual test matrix

Automated tests cover the decision logic; these cover what only a running game can show.

**Two clients against a dedicated server**

- [ ] Peace player cannot be hit by a Combat player, and the attacker gets one explanatory message,
      not a stream.
- [ ] Combat vs Combat works, tags both, and the HUD countdown appears for both.
- [ ] Tag expiry fires exactly once, at the right moment, with no early message from extensions.
- [ ] With `restoreModeAfterTag`, a force-flipped player returns to their previous mode at expiry —
      and does **not** if they deliberately switched during the tag.

**Delayed damage**

- [ ] Shoot an arrow at a Peace player, disconnect before impact: blocked, no crash, no exception.
- [ ] Light TNT, disconnect before detonation, Peace player in the blast: policy-consistent, no crash.
- [ ] Same two with a Combat-mode target: the hit lands.
- [ ] Tamed wolf attacking a Peace player is blocked.

**Client and HUD**

- [ ] Press <kbd>V</kbd> repeatedly in chat and in an inventory, then close it: **no** toggle fires.
- [ ] Reconnect to a different server: no stale mode, tag, or cooldown on the HUD.
- [ ] HUD is hidden until the first sync — no PEACE badge flash during login.
- [ ] GUI scales 1–4, all three anchors, and extreme offsets: badge and timers stay on screen.
- [ ] `compactHud` badges are legible and the timers line up with the wide ones.
- [ ] Cooldown timer appears only when it restricts the next switch, unless
      `showInformationalCooldown` is on.

**Compatibility and administration**

- [ ] With another team-managing mod: `PRESERVE_EXISTING` leaves its teams alone; `OVERRIDE` takes
      over as documented.
- [ ] Rename the team names in the config: old teams are cleaned up, members released.
- [ ] Create a team by hand with a configured name: reported as a collision, not repainted.
- [ ] Edit the config while players are online and tagged: teams reconcile, HUDs resync, no errors.
- [ ] A 1.x client is refused at handshake with a version message.
- [ ] Upgrade a 1.2.1 world: modes preserved, running tags preserved, **no** phantom cooldown, no
      welcome message for existing players.
- [ ] Forge recommended (47.4.10) and latest (47.4.22) builds both load and run.

**Dedicated server**

- [ ] Server starts with no client classes loaded — no `NoClassDefFoundError` in the log.

## 4. Tag and publish

```bash
git commit -am "Release 2.0.0"
git tag v2.0.0
git push origin main --tags
```

The release workflow verifies the tag matches `mod_version`, builds once from the tag, produces
`SHA256SUMS.txt`, and attaches the exact tested artifact to the GitHub release. Publish only that
build — never a locally produced JAR, which cannot be shown to correspond to the tag.

## 5. After release

- [ ] Add an empty `Unreleased` section to `CHANGELOG.md`.
- [ ] Record the Forge builds actually tested in the README requirements table.
- [ ] Verify the published checksum matches a local reproduction of the tagged build.
