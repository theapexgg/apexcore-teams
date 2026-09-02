# ApexCore — Teams

Server core for **The Apex Teams** realm — a CarbonSpigot **1.8.9** KitPvP network plugin. Economy, teams, events, staff tools, seasons, and progression live in one Maven module (`gg.theapex.core`).

| | |
|---|---|
| **MC / API** | CarbonSpigot 1.8.9 · Spigot `1.8.8-R0.1-SNAPSHOT` |
| **Language** | Java 8 |
| **Build** | Maven (`mvn clean package`) |
| **Artifact** | `target/ApexCore.jar` |
| **Main** | `gg.theapex.core.ApexCore` |
| **Storage** | MongoDB (players, clans, auctions, punishments, staff logs, season archives, …) |

---

## Requirements

**Hard**
- [Vault](https://www.spigotmc.org/resources/vault.34315/) — ApexCore registers its own Vault economy provider (`ApexEconomy`) when no external economy is present
- MongoDB reachable via `mongodb.uri` in `config.yml`

**Soft (recommended)**
- WorldGuard (+ WorldEdit) — regions, outposts, portals, event arenas
- PlaceholderAPI — `%apex_*%` expansion
- DecentHolograms — event / arena holograms
- Lunar Client Apollo (`Apollo-Bukkit`) — nametag overrides for Lunar users
- NuVotifier — vote rewards
- TAB — scoreboard / nametag integration (API compile-time)

**Local `libs/` (system-scoped Maven deps)**  
Place these jars next to the project so the build can compile:

- `libs/DecentHolograms-2.9.9.jar`
- `libs/worldedit-bukkit-6.1.5.jar`
- `libs/worldguard-6.2.jar`

---

## Build & deploy

```bash
git clone <repo-url>
cd apexcore-teams
mvn clean package
```

Artifact is `target/ApexCore.jar`.

**Live Teams (Pterodactyl):** push `main` (or run `scripts/publish-jar.sh` after a local package). CI / the script clobbers the rolling GitHub Release `latest`. Restart the server — startup runs `scripts/ptero-pull-apexcore.sh` and swaps `plugins/ApexCore.jar` before Java boots. Live YAML under `plugins/ApexCore/` is not overwritten. `/reload` is still unsupported.

One-time panel setup: copy the pull script to `/home/container/apex-pull.sh`, prefix the egg startup with `bash /home/container/apex-pull.sh &&`, add a **Contents: Read** PAT as hidden `GITHUB_TOKEN` (optional `APEXCORE_PULL` / `APEXCORE_REPO`). Set `APEXCORE_PULL=0` to pin the current jar.

On enable you should see Mongo connect + `ApexCore successfully initialized in …ms`.

First run writes defaults under `plugins/ApexCore/` (`config.yml`, `shop.yml`, `crates.yml`, kits, warps, punishments, etc.). Point `mongodb` at your instance before going live:

```yaml
mongodb:
  uri: mongodb://localhost:27017
  database: apexcore
  backup-interval: 12h
```

Admin entrypoint: `/apexcore <manage|seasonend|seasonreset>`.

---

## What it covers

### Economy & progression
- Vault-backed **ApexEconomy** (Mongo + in-memory cache), `/pay`, `/balance`, `/baltop`
- Shops, MobCoins, auction house, trades, gifts, lottery, coinflip / RPS
- Kits + kit editor, player vaults, repair, money pouches
- Daily / playtime / AFK pool / reclaim / vote / NameMC rewards
- **Apex Pass** (battle pass), daily & competitive quests, team challenges & tokens
- Crates, custom enchants, legendary sets / upgrades, pets

### Combat & PvP systems
- Combat tag, cooldowns (egap / pearls / pets), kill-farm guard
- Duels, tournaments, clan wars (team brackets)
- Bounties, outposts, supply signals / caches, envoys

### Events
- KoTH, Hardpoint, King of the Ladder
- Tiered bosses (`/boss` — Warden Scout / Iron Sovereign / APEX Overlord; legacy Gorlock)
- Queued minigames: LMS, TDM, Sumo, FFA, OITC, and related event admin (`/event`)
- Fishing contest, silverfish contest
- Chat games, parkour, grinding mobs (silvermites) + merchants

### Teams
- `/team` (aliases: `/clan`, `/c`, `/f`) — members, upgrades, permissions, vault logs
- Accolades, team challenges, clan points / tops, team chat (`/cc`)

### Seasons
- Season number + map end metadata in config
- Season archive + wipe flow (`SeasonArchiveManager` / `SeasonResetManager`, `/apexcore seasonend`)
- Season finale host tools (e.g. host LMS)

### Staff & moderation
- Staff mode, vanish, freeze, jail (+ jail credits), reports
- Full punish stack: ban / mute / kick / warn / blacklist, alts, history, staff logs
- Invsee, rollback, clearlag, gamemode / tp / give shortcuts
- Chat filter, staff chat, social spy

---

## Layout

```
src/main/java/gg/theapex/core/
├── ApexCore.java          # bootstrap, managers, commands, listeners
├── commands/              # executors (registered in plugin.yml)
├── managers/              # domain logic + Mongo-backed state
├── listeners/             # Bukkit listeners
├── events/                # KoTH, LMS, contests, bosses, …
├── gui/ + menus/          # inventory UIs
├── clans/                 # team upgrades, challenges, permissions, accolades
├── quests/                # quest templates & multipliers
├── economy/               # ApexEconomy (Vault)
├── hooks/                 # PlaceholderAPI, nametags
├── data/                  # Clan, PlayerData, …
└── utils/                 # chat, items, theme helpers

src/main/resources/        # config.yml + feature YAMLs (shop, crates, kits, …)
docs/                      # network rules, hologram snippets, Karhu notes
```

Managers are constructed from `ApexCore` (`setupDatabases` → `setupManagers` → GUIs → listeners → commands → tasks → hooks). Shutdown saves players/clans, stops events, then closes Mongo.

Access pattern:

```java
ApexCore plugin = ApexCore.getInstance();
plugin.getClanManager();
plugin.getPlayerDataManager().getData(uuid);
```

---

## 1.8.9 constraints

This repo targets **CarbonSpigot 1.8.9** only. Do not introduce 1.9+ APIs (off-hand, modern materials/sounds, Adventure boss bars) or Java 9+ language features (`var`, records, switch expressions, etc.). Use `player.getItemInHand()`, legacy item data, and the patterns already in the codebase. See `.cursor/rules/minecraft-1.8.9.mdc`.

---

## Config & commands

- Primary config: `src/main/resources/config.yml` (events, season, spawn, boss tiers, mongodb, staff-logs, …)
- Feature files beside it: `shop.yml`, `crates.yml`, `kits.yml`, `events.yml`, `punishments.yml`, `battlepass_rewards.yml`, `supply.yml`, …
- Full command list and permissions: `src/main/resources/plugin.yml`

Common player commands: `/spawn`, `/warp`, `/kit`, `/shop`, `/ah`, `/team`, `/quests`, `/apexpass`, `/duel`, `/stats`, `/vote`, `/daily`, `/rewards`.  
Common admin: `/apexcore`, `/event`, `/koth`, `/hardpoint`, `/boss`, `/crate`, `/giveitem`, `/season`-related via `/apexcore`.

---

## Notes

- Reloading with `/reload` is unsupported for this plugin; restart the server after jar updates.
- Essentials balance one-shot import: `/economyimport <essentials-userdata-folder>` (`apex.admin.economyimport`).
- Extra docs under `docs/` (rules, hologram YAMLs, anticheat punishment notes).
