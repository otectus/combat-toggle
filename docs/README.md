# Combat Toggle Documentation

Welcome to the documentation hub for **Combat Toggle** (`combattoggle` `v2.1.0`), a lightweight,
server-first mutual-consent PvP utility supporting **Forge 1.19.2**, **Forge 1.20.1**, and
**NeoForge 1.21.1**.

Players switch between **Peace** mode (PvP disabled) and **Combat** mode (PvP enabled), backed by
a single authoritative PvP policy engine, named PvP regions and arenas, admin-only or
permission-gated toggle controls, lightweight groups and friendly-fire rules, pet/mount and
indirect-damage protection, combat-logging safeguards, nameplate indicators, and optional
client-side HUD overlays.

## For players

Read these in order the first time; each page also stands on its own as a reference.

| Guide | What it covers |
|---|---|
| [Getting Started](GETTING_STARTED.md) | Requirements for Forge 1.19.2, Forge 1.20.1, and NeoForge 1.21.1, optional client installation, controls, and a first 10 minutes walkthrough |
| [PvP, Tags & Cooldowns](PVP_AND_TAGGING.md) | Authoritative PvP precedence, regions & arenas, groups & friendly fire, pet/indirect protection, combat logging, tagging, and cooldowns |
| [HUD & Nameplates](HUD_AND_NAMEPLATES.md) | Truthful effective-mode HUD badges, arena/group/lock cues, timer layout, scoreboard team nameplates, sound cues, and vanilla-client feedback |
| [FAQ & Troubleshooting](FAQ.md) | Answers to common mode, permission, arena, friendly-fire, combat-log, HUD, and upgrade questions, plus a bug-report checklist |

## For server owners and pack makers

| Guide | What it covers |
|---|---|
| [Arenas, Groups, Permissions & Recipes (2.1.0)](ARENAS_AND_ADMIN_GUIDE.md) | 5-minute vanilla-client arena setup, 6 ready-to-use server configs, authoritative precedence table, combat-logging invariants, and platform parity matrix |
| [Commands](COMMANDS.md) | Every player and admin command, arguments, bypass separation, 18 permission nodes, regions, groups, debug, and offline playerdata edits |
| [Configuration](CONFIGURATION.md) | File locations, atomic live reloads, `defaultconfigs/`, and complete key tables for Forge 1.20.1, NeoForge 1.21.1, and Forge 1.19.2 |
| [Compatibility & Ports](COMPATIBILITY.md) | Optional client handshakes, platform differences, FTB Teams, Iron's Spells, Recruits, scoreboard team preservation, FakePlayers, and permissions mods |
| [Pack Authors & API](PACK_AUTHORS.md) | Resource pack texture and 6-locale overrides, copy-pasteable `defaultconfigs/` presets, world migration notes, and the `CombatToggleAPI` & event surface |

## Reference

| Document | What it covers |
|---|---|
| [Behavioural Contract](SEMANTICS.md) | Exact PvP matrix, attribution snapshots, tag/force precedence, lifecycle rules, 2.1.0 policy extensions, and deliberate non-goals |
| [Building from Source](BUILDING.md) | JDK 17 / JDK 21 setup, committed Gradle wrappers, verification tasks, and reproducible JAR builds across all three variants |
| [Releasing](RELEASING.md) | Semantic versioning policy, pre-release checklist, and manual dedicated-server verification matrix |
