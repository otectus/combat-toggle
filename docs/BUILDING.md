# Building Combat Toggle

## Requirements

Only a JDK. Everything else, including Gradle itself, is fetched by the committed wrapper.

| | |
|---|---|
| JDK | 17 (Temurin recommended) |
| Gradle | 8.1.1, via the committed wrapper — **do not** rely on a system Gradle |
| ForgeGradle | 6.0.24 |
| Minecraft / Forge | 1.20.1 / 47.3.0 |
| Mappings | official, 1.20.1 |

## Commands

```bash
./gradlew build            # compile, test, verify resources, produce the JAR
./gradlew compileJava      # compile only
./gradlew test             # unit tests only
./gradlew check            # tests + resource verification
./gradlew runClient        # dev client
./gradlew runServer        # dev server
./gradlew genIntellijRuns  # IDE run configurations
./gradlew genEclipseRuns
```

On Windows use `.\gradlew.bat`. The first build downloads and decompiles Minecraft and takes several
minutes; later builds are seconds.

## The wrapper JAR

`gradle/wrapper/gradle-wrapper.jar` **is committed**, and must stay committed. Both wrapper scripts
put it on the bootstrap classpath, so without it a clean clone fails before Gradle starts with
`ClassNotFoundException: org.gradle.wrapper.GradleWrapperMain`. Gradle
[documents this file as version-controlled](https://docs.gradle.org/current/userguide/gradle_wrapper.html);
a `.gitignore` entry for it was the reason a fresh clone of this repository was unbuildable before
2.0.0.

**Provenance.** Extracted from the official Gradle 8.1.1 binary distribution
(`gradle-8.1.1/lib/plugins/gradle-wrapper-8.1.1.jar`), not downloaded from a third-party host.

| | |
|---|---|
| Version | 8.1.1 |
| SHA-256 | `ed2c26eba7cfb93cc2b7785d05e534f07b5b48b5e7fc941921cd098628abca58` |

Verify locally with:

```bash
sha256sum gradle/wrapper/gradle-wrapper.jar
```

CI validates it independently: `gradle/actions/setup-gradle` checks the wrapper JAR against Gradle's
published checksum list on every run, before any build logic executes.

To upgrade Gradle, run `gradle wrapper --gradle-version <version>` from a trusted Gradle
installation, commit all four wrapper files, and update the checksum above.

## Line endings

`.gitattributes` pins `gradlew` to LF and `gradlew.bat` to CRLF, and marks the wrapper JAR binary.
Both scripts break if their line endings are rewritten, and the JAR is corrupted by any text filter.

## Verification tasks

`check` runs two project-specific checks in addition to the unit tests:

* **`verifyTranslations`** — every `combattoggle.*` key used in Java exists in `en_us.json`, every
  declared key is used, and there are no duplicates. Catches the class of bug where chat shows a raw
  key instead of a message.
* **`verifyServerSafety`** — no class outside `com.runecraft.combattoggle.client` imports
  `net.minecraft.client.*`, `com.mojang.blaze3d.*`, `net.minecraftforge.client.*`, or `org.lwjgl.*`.
  Catches accidental client-class loading, which fails only on a dedicated server.

Neither replaces running a dedicated server against a real client, which stays a manual step in
[`docs/RELEASING.md`](RELEASING.md).

## Reproducible builds

Two clean builds of identical sources produce a byte-identical JAR. This is verified, not aspirational:

```bash
./gradlew clean build && sha256sum build/libs/combattoggle-*.jar
./gradlew clean build && sha256sum build/libs/combattoggle-*.jar   # must match
```

Three things make it hold. Archive tasks set `preserveFileTimestamps = false` and
`reproducibleFileOrder = true`; the manifest carries no build timestamp (an
`Implementation-Timestamp` guaranteed a different hash for identical sources, so it was removed);
and compiler and resource encoding are pinned to UTF-8 rather than inheriting the platform default.

## Project coordinates

`gradle.properties` is the single source of truth for the version, the supported platform range, and
the mod metadata. `processResources` expands those values into `META-INF/mods.toml` and
`pack.mcmeta`, so the build, the artifact name, and the mod metadata cannot drift apart. Change the
version in `gradle.properties` only.

## Regenerating art

Both generators are committed so the assets are editable rather than opaque binaries. They need only
a JDK:

```bash
java tools/GenerateLogo.java src/main/resources/logo.png
java tools/GenerateCompactHudTextures.java src/main/resources/assets/combattoggle/textures/gui
```

The wide 51×19 badges (`combat.png`, `peace.png`) are hand-authored and have no generator.
