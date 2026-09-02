# Karhu → ApexCore Anticheat Setup

Karhu runs **`acban`** on the main thread via console. ApexCore handles tier escalation, jail, Mongo persistence, and chat announce.

## Karhu config

```yaml
Punishment:
  AutoBan:
    Enabled: true
  Command:
    Enabled: true
    Global: true
    Execute:
      - acban %PLAYER% Cheating
  Announce:
    Enabled: false
```

**Important:** Disable Karhu's announce — ApexCore broadcasts the jail stack from the JAR. YAML `announce.ban` / `announce.cheating` are ignored.

## What players see

```
                 JAILED
  Armani has been sent to the mines for 7 days.
```

Hover: `Offence · Unfair Advantage`. Staff `/ban` uses the ladder category on hover instead.

Tier ladder (Cheating): **1d → 3d → 7d → 14d → perm** (jail/prison, not blacklist).

## Server checklist

1. Remove LiteBans from `plugins/`
2. Set Karhu `Execute` to `acban %PLAYER% Cheating`
3. Ensure `config.yml` has `punishments.storage: mongo` (or `json` fallback)
4. Restart ApexCore after config changes

## Commands (reference)

| Command | Who | Purpose |
|---------|-----|---------|
| `acban <player> [category]` | Console / Karhu | Auto-tier jail ban |
| `blacklist <player>` | Staff | Login deny (not anticheat) |
| `unban <player> -f` | Staff | False positive — does not escalate next tier |
| `punishments` / `banlist` | Staff | Network actives (blacklist/mute) + Teams jail BANs |

## Ban vs blacklist

- **Ban / acban** — Teams jail (mining camp). Player **can** join Hub, then connect to Teams and mine out the sentence. Not published as a NetworkCore network BAN (Velocity would block Hub).
- **Blacklist** — cannot join Hub or any server (proxy deny when `proxy-owns-blacklist` is true)

If someone already has a Hub kick from an older Teams BAN, `/unban` them (clears leftover NetworkCore BAN) then re-issue the Teams jail with `/acban` or `/ban`.

Use `/punishments` or `/banlist` to see who is network-blacklisted/muted and who is in the Teams jail mine.
