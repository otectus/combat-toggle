# Combat Toggle Documentation

Welcome to the documentation hub for **Combat Toggle** (`combattoggle`), a server-first PvP opt-in utility (`2.1.0`) supporting **Forge 1.19.2**, **Forge 1.20.1**, and **NeoForge 1.21.1**.

Players switch between **Peace** mode (PvP disabled) and **Combat** mode (PvP enabled), backed by server-authoritative combat tagging, cooldowns, nameplate indicators, and on-screen HUD timers.

## For players

Read these in order the first time; each page also stands on its own as a reference.

| Guide | What it covers |
|---|---|
| [Getting Started](GETTING_STARTED.md) | Requirements for 1.20.1 and 1.19.2 Forge, keybinds and chat controls, and a first 10 minutes walkthrough |
| [PvP, Tags & Cooldowns](PVP_AND_TAGGING.md) | Peace vs. Combat rules, attacker attribution, combat tagging, cooldown scopes, and 1.19.2 anti-cheese & PvP regions |
| [HUD & Nameplates](HUD_AND_NAMEPLATES.md) | Mode badges, compact and text-only modes, timer layout, nameplate teams, sound cues, and vanilla-client feedback |
| [FAQ & Troubleshooting](FAQ.md) | Answers to common mode, cooldown, protection, HUD, and 1.19.2 region questions, plus a bug-report checklist |

## For server owners and pack makers

| Guide | What it covers |
|---|---|
| [Arenas, Groups, Permissions & Recipes (2.1.0)](ARENAS_AND_ADMIN_GUIDE.md) | 5-minute vanilla-client arena setup, 6 ready-to-use server configs, authoritative precedence table, combat-logging invariants, and platform parity matrix |
| [Commands](COMMANDS.md) | Every player and admin command, arguments, bypass rules, permission levels/nodes, and region/group/offline tools |
| [Configuration](CONFIGURATION.md) | File locations, live reload behaviour, `defaultconfigs/`, and complete key tables for both 1.20.1 and 1.19.2 |
| [Compatibility & Ports](COMPATIBILITY.md) | Side requirements, network handshake differences, scoreboard team conflicts, FakePlayers, modded damage, and permissions mods |
| [Pack Authors & API](PACK_AUTHORS.md) | Resource pack overrides, copy-pasteable config presets, world migration notes, and the `CombatToggleAPI` event surface |

## Reference

| Document | What it covers |
|---|---|
| [Behavioural Contract (1.20.1)](SEMANTICS.md) | Exact 1.20.1 PvP matrix, attribution snapshots, tag/force precedence, lifecycle rules, and deliberate non-goals |
| [Building from Source](BUILDING.md) | JDK 17 setup, committed Gradle wrapper verification, automated checks, and reproducible JAR builds |
| [Releasing](RELEASING.md) | Semantic versioning policy, pre-release checklist, and manual dedicated-server verification matrix |
