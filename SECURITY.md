# Security policy

## Supported versions

| Version | Supported |
|---|---|
| 2.0.x | Yes |
| 1.x | No — upgrade to 2.0.0 |

## What counts as a security issue here

Combat Toggle is a server-side gameplay mod. A report is security-sensitive if it lets a player do
something the server's configuration is meant to prevent, or lets them affect other players or the
server itself. For example:

- **Enforcement bypass** — landing damage on a player the configured policy protects, by any route:
  a damage source the attribution walk misses, an ownership chain it fails to follow, or a timing
  window in the event chain.
- **Guard bypass** — reaching a mode the tag or cooldown guard should refuse, or affecting another
  player's state through a packet.
- **Crash or hang from untrusted input** — a crafted or replayed packet, a malformed config value,
  or corrupt player NBT that takes down the server or wedges a tick.
- **Resource exhaustion** — a request pattern that makes the server do unbounded work or send
  unbounded traffic.

Ordinary bugs — a wrong message, a HUD glitch, a mis-stated document — are not security issues.
Open a normal issue for those.

## Reporting

**Do not open a public issue for an enforcement or crash bypass.** On a live PvP server, a public
report is a working exploit until every operator has updated.

Use GitHub's private vulnerability reporting on
[the repository's Security tab](https://github.com/otectus/combat-toggle/security/advisories/new),
or contact the maintainer privately.

Please include:

- Minecraft, Forge, and Combat Toggle versions;
- the relevant `combattoggle-server.toml` settings;
- reproduction steps, ideally with `/combattoggle debug <player>` output before and after;
- the log, if it crashed.

## What to expect

An acknowledgement, an assessment of scope and affected versions, a fix with a regression test, and
a release. Enforcement bypasses are fixed before other work. You will be credited in the changelog
unless you would rather not be.

## For operators

If you cannot update immediately, most enforcement risk can be reduced with configuration:
`requireBothCombatEnabled = true` makes Peace mode protective rather than advisory, and
`blockedDamageTypes` can shut off a specific vector while a fix is prepared.
