# Building Combat Toggle

Combat Toggle `2.1.0` builds independently for three loader/version targets from this repository.
Only the matching JDK is needed — each variant commits its own Gradle wrapper.

---

## Supported build targets

| Target | Directory | JDK | Gradle (wrapper) | Plugin | Minecraft / Loader | Output JAR |
|---|---|---|---|---|---|---|
| **Forge 1.20.1** | `.` *(repo root)* | **17** (Temurin recommended) | `8.1.1` | ForgeGradle `6.0.24` | `1.20.1` / Forge `47.3.0` | `build/libs/combattoggle-forge-1.20.1-2.1.0.jar` |
| **Forge 1.19.2** | `forge-1.19.2/` | **17** | committed wrapper | ForgeGradle `6.0.24` | `1.19.2` / Forge `43.3.0` | `forge-1.19.2/build/libs/combattoggle-forge-1.19.2-2.1.0.jar` |
| **NeoForge 1.21.1** | `neoforge-1.21.1/` | **21** | `8.10.2` | ModDevGradle `2.0.141` | `1.21.1` / NeoForge `21.1.248` | `neoforge-1.21.1/build/libs/combattoggle-neoforge-1.21.1-2.1.0.jar` |

All three variants use official Mojang mappings (`official` / Mojmap) and UTF-8 compilation/test
encoding (required for the literal BMP `⚔ ` and `☕ ` defaults and multi-locale JSON files).

---

## Commands

Run inside the desired target directory (root for Forge 1.20.1, `forge-1.19.2/` for Forge 1.19.2,
or `neoforge-1.21.1/` for NeoForge 1.21.1):

```bash
./gradlew build              # compile, unit tests, verification tasks, produce the JAR
./gradlew compileJava        # compile only
./gradlew test               # JUnit 5 unit tests (no Minecraft bootstrap required)
./gradlew check              # unit tests + verifyTranslations + verifyServerSafety
./gradlew runGameTestServer  # headless in-game GameTest suite
./gradlew runClient          # dev client
./gradlew runServer          # dev server
```

On Windows use `.\gradlew.bat`. The first build downloads and prepares Minecraft assets and takes a
few minutes; subsequent builds take seconds.

---

## The wrapper JAR

`gradle/wrapper/gradle-wrapper.jar` **is committed** in every variant directory and must stay
committed. Both wrapper scripts place it on the bootstrap classpath.

**Root (Forge 1.20.1) wrapper provenance:** Extracted from the official Gradle `8.1.1` binary
distribution (`gradle-8.1.1/lib/plugins/gradle-wrapper-8.1.1.jar`):

| | |
|---|---|
| Version | `8.1.1` |
| SHA-256 | `ed2c26eba7cfb93cc2b7785d05e534f07b5b48b5e7fc941921cd098628abca58` |

Verify locally with:
```bash
sha256sum gradle/wrapper/gradle-wrapper.jar
```

`.gitattributes` pins `gradlew` to LF, `gradlew.bat` to CRLF, and marks wrapper JARs as binary.

---

## Automated verification & tests

Running `./gradlew check` executes:

- **JUnit 5 suite:** Pure policy, cooldown, tag, spatial-index, region precedence, migration, and
  locale checks (`125` tests on Forge 1.20.1, `115` on Forge 1.19.2, `110` on NeoForge 1.21.1).
- **`verifyTranslations` (1.20.1 & 1.21.1) / `LangFilesTest` (1.19.2):** Enforces that all six
  shipped locales (`en_us`, `de_de`, `fr_fr`, `pt_br`, `ru_ru`, `zh_cn`) have identical keys, zero
  duplicates, and matching `%s` placeholder counts (`209` keys on 1.20.1/1.21.1; `205` keys on
  1.19.2).
- **`verifyServerSafety`:** Fails the build if any Java file outside the `client/` package imports
  client-only Minecraft, Blaze3D, Forge/NeoForge client, or LWJGL classes.
- **`./gradlew runGameTestServer`:** Runs in-game enforcement, arena, pet/mount, and lifecycle
  GameTests (`11` on Forge 1.20.1, `18` on Forge 1.19.2, `11` on NeoForge 1.21.1).

---

## Reproducible builds

All three variants configure `preserveFileTimestamps = false`, `reproducibleFileOrder = true`, no
volatile manifest timestamp, and pinned UTF-8 encoding so two clean builds of identical source
produce byte-identical JARs:

```bash
./gradlew clean build && sha256sum build/libs/combattoggle-*.jar
./gradlew clean build && sha256sum build/libs/combattoggle-*.jar   # must match
```

---

## Project coordinates & regenerating art

- **Forge 1.20.1** and **NeoForge 1.21.1** centralize version and dependency ranges in
  `gradle.properties` and expand them into `META-INF/mods.toml` / `META-INF/neoforge.mods.toml`
  (and `pack.mcmeta` on 1.20.1).
- **Forge 1.19.2** defines `version` in `forge-1.19.2/build.gradle` and `forge-1.19.2/src/main/resources/META-INF/mods.toml`.
- Asset generators (require only a JDK):
  ```bash
  java tools/GenerateLogo.java src/main/resources/logo.png
  java tools/GenerateCompactHudTextures.java src/main/resources/assets/combattoggle/textures/gui
  ```
  The wide `51×19` badges (`combat.png`, `peace.png`) are hand-authored.
