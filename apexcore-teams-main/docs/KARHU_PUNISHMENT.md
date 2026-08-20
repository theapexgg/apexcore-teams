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

**Important:** Disable Karhu's announce — ApexCore broadcasts from `punishments.yml` → `announce.cheating`.

## What players see

```
Armani has been sent to the mining camp for 7 days.
(Unfair Advantage)
```

Tier ladder (Cheating): **1d → 3d → 7d → 14d → perm** (jail/prison, not blacklist).

## Server checklist

1. Remove LiteBans from `plugins/`
2. Set Karhu `Execute` to `acban %PLAYER% Cheating`
3. Ensure `config.yml` has `punishments.storage: mongo` (or `json` fallback)
4. Copy `announce.cheating` from bundled `punishments.yml` if your live file is old
5. Restart ApexCore after config changes

## Commands (reference)

| Command | Who | Purpose |
|---------|-----|---------|
| `acban <player> [category]` | Console / Karhu | Auto-tier jail ban |
| `blacklist <player>` | Staff | Login deny (not anticheat) |
| `unban <player> -f` | Staff | False positive — does not escalate next tier |

## Ban vs blacklist

- **Ban / acban** — sent to mining camp, can rejoin and mine
- **Blacklist** — cannot join at all
