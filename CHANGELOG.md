# Changelog

Player- and staff-facing notes for shipped changes. Newest first.

**Process:** update this file before every push / PR that ships gameplay or visible behaviour. See the Cursor rule `changelogs-on-push` (to be added under `.cursor/rules/`) — always include a Changelog section in the PR body.

---

## Season 3 Release — ApexCore Teams (2026-08-20)

Ship checklist: `docs/S3_RELEASE_TEST.md`

### Highlights (players)

- **Citadel** weekend hold event + full warzone rotation retune (KoTH, Hardpoint, Target, Bloodbath, Supply, locked airdrop)
- **Team Tokens** earn/spend loop, weekly challenges, outpost payouts, and KoTH #2/#3 placement rewards
- **Rank `/tpa`** (10s warmup, combat-safe) · **MobShop** progression rework · **Pet CD** retune (Lion retired)
- Warzone announces use premium `CHANNEL » status` blocks with full labels (**Coordinates**, **Standings**, **Team Points**)

### Added

- **Citadel** — weekend hold event (milestones, contested pause, bleed, 90m cap) + hub/setup/rewards
- **Boss Events** — contested team bosses, module editor, boss crates, trophy accolade
- **Bloodbath** — 10m warzone damage event (alternates with Target; top-3 cash / TP / tokens)
- **Locked airdrop** — hourly announce + coords, 5m global lock, supply holograms
- **Rank `/tpa`** + `/tpaccept` / `/tpdeny` (no `/tpahere`)
- **Kill-money booster** consumable (`/giveitem kill_money_booster`)
- KoTH **#2 / #3 payouts** + tokens on Snow, End, and Dino
- Rare fish **guaranteed TP** + weekly **FISH_CATCHES / RARE_FISH** challenge progress
- **`ApexTypography` / `GuiTypography`** — shared chat + GUI copy rules

### Changed

- KoTH hills **Sat-only** · Hardpoint **#1** pays **$2,500 / 400 TP**
- Target survive + bounty claim both pay **150 TP + target-win tokens**
- Outposts S3 retune (Arsenal / Forge / Shrine / Mint / Drip); Drip +75 TP on cap, +8 TP / 2m ticker
- **MobShop** — unenchanted diamond, Prot/Unb books, XP (no finished P3+ / synergy weapons)
- **Pet CDs** retuned; **Lion retired**
- **No Punch/KB velocity** on KoTH / outpost / Citadel cap regions
- Kit ladder: iron free/daily/247; diamond weekly max **P2U2**; monthly kits removed
- Warzone + supply announces: premium informative copy (`Now Live`, objectives, rewards preview)
- **`/spawn`** no longer aliases **`/hub`** (network hub stays NetworkCore)

### Fixed

- Team **point/token history** append-only (no 30-day auto-wipe on write)
- Team **vault items** persist across restart
- Admin **force-kick leader** blocked (transfer leadership first)
- Clan saves flush on shutdown; inspect GUIs show CP + history net

### Deploy (staff)

| Artifact | Notes |
|----------|--------|
| **ApexCore Teams** | This repo — config.yml changes (KoTH schedule, outposts, bloodbath, locked-airdrop, hardpoint rewards) |
| **NetworkCore** | Deploy with hub/lobby transfer fix (`/hub` resolves `hub` ↔ `lobby` server ids) |
| **Mongo** | Live — no wipe required for this drop |
| **Post-deploy** | Run `docs/S3_RELEASE_TEST.md` smoke on staging Teams realm first |

---

## 2026-08-20 — Premium warzone event copy

### Changed
- **KoTH** — `Now Live` blocks include objective, capture time, location, **Coordinates**, and rewards preview
- **Conquest / Citadel** — full-word metadata (no `Caps`, `Win at`, or `Coords`); clearer rules and **Standings** on end
- **Hardpoint** — richer live/upcoming copy; results use **points** and **Most valuable player**
- **Target** — survive/claim outcomes use structured `Complete` blocks with bounty lines
- **Bloodbath / Supply** — fuller objective copy; supply signals show **Coordinates** and seconds spelled out
- **GUIs** — Warp, KoTH setup, and Outpost use **Coordinates** label

## 2026-08-20 — Warzone event announcement typography

### Changed
- **KoTH / Conquest / Citadel** — unified `CHANNEL » status` titles, `·` metadata in body lines, placement rows
- **Hardpoint** — live/upcoming/results broadcasts aligned; reward summaries use `·` not `|`
- **Target** — start + mid-event lines use `TARGET »` channel helpers
- **Bloodbath** — start, 1m warn, and results use red `BLOODBATH »` block format
- **Supply caches / signals** — `SUPPLY »` channel for envoy drops, warnings, signal call-ins, and landings

## 2026-08-20 — Typography / UI consistency

### Added
- **`ApexTypography`** — chat/action-bar tokens (`»` channel, `·` metadata, `|` action bars only)
- **`GuiTypography`** — ASCII-safe GUI lore helpers (`> Label · Value`, shared dividers)

### Changed
- **Target** start broadcast uses indented `ApexTheme.announce` (no more centered spam)
- **Target / Bloodbath** action bars and chat lines follow separator rules
- **Leaderboard**, **Clan Top**, **Stats**, **MobShop** GUIs aligned to shared lore typography

## 2026-08-20 — Season 3 competitive pass (finish)

### Added
- **KoTH #2/#3 payouts** on Snow, End, and Dino with team tokens on all placements
- **Bloodbath** warzone damage event (10m, alternates with Target, top-3 payouts)
- **Locked airdrop** scheduler (90s announce + coords, 5m global lock, supply holograms)
- **Rank `/tpa`** with 10s stand-still warmup (`/tpaccept`, `/tpdeny`; no `/tpahere`)
- **Kill-money booster** consumable (`/giveitem kill_money_booster`)
- Guaranteed **rare fish team points** + weekly **FISH_CATCHES / RARE_FISH** challenge progress

### Changed
- KoTH hills **Sat-only**; Hardpoint #1 pays **$2500 / 400 TP**
- **Target** survive + bounty claim both award **150 TP + target-win tokens**; cancel still pays nothing
- **Outposts S3 retune**: Arsenal/Forge/Shrine/Mint/Drip rewards; Drip +75 TP on cap, +8 TP / 2m team ticker, ~2m neutral warn
- **MobShop** sells unenchanted diamond, Prot/Unb books, and XP — no finished P3+ / synergy weapons
- **Pet CDs** retuned; **Lion retired** (activate/give blocked)
- **No Punch/KB velocity** on KoTH/outpost/Citadel cap regions
- Supply **1m/end** broadcasts use full `ApexTheme.announce` blocks

## 2026-08-20 — Team point history & Teams data fixes

### Fixed
- **Point / token history** no longer auto-deletes entries older than 30 days on every write — audit trails are append-only (count cap only). Admin point edits will not wipe prior history.
- **Team vault items** now persist across restart (vaultBase64 was Gson-transient and never written to Mongo).
- **Admin force-kick** of a team leader is blocked; transfer leadership first so teams are not orphaned.
- Clan saves serialize per-team and flush synchronously on shutdown so recent bank/point/vault changes are not lost.

### Changed
- `/team admin inspect` Point History / Breakdown GUIs show **current CP**, entry count, and **net from history** so staff can tell when pre-audit or season balance is outside the trail.
- **Team Top podium NPCs** show the ranked team name in the header (`#1 - TeamName`) instead of rank only.
- `/team` help is a short hover/click command list instead of a full-chat dump.

## 2026-08-12 — Season 3 Citadel

### Added
- **Citadel** weekend hold event (single WorldGuard zone): win at 12:00 consecutive hold, milestones at 3:00 / 7:00
- Contested pause, leave-floor snap, soft bleed after 90s off-zone, 90-minute hard cap
- Citadel hub tile, setup controls, rewards mode, scoreboard progress (mm:ss), placeholders `citadel_next` / `citadel_progress_bar`
- Team Tokens `citadel-win` / `citadel-second` / `citadel-third` (100 / 50 / 25)

### Changed
- Sat/Sun 21:00 schedule now starts **CITADEL** instead of Conquest
- `/koth` hub weekend tile is Citadel (Conquest remains available via setup / admin start)

## 2026-08-12 — Boss Events redesign + Module Editor

### Added
- Contested Team boss events (Colosseum Warlord / Pantheon Sentinel / Apex Titan) with eligibility gates (1% HP + 90s active)
- Team Points + Team Tokens placements; personal Boss Caches / Boss Keys (no death chest, no ground loot)
- Player `/boss` hub GUI and `/bosscrate` preview
- Full in-game Boss Module Editor at `/boss edit` (create/edit HP, pads, schedule, abilities, rewards)
- Boss + Premium Boss crates (cosmetic/economy loot only)
- `Boss Trophy` team accolade for #1 individual damage

### Changed
- Replaced legacy tier1/2/3 individual-damage boss stack
- Timeout / `/boss stop` no longer pays placements

### Removed
- T3 death chest and absolute min-contribution as the primary reward gate

## 2026-08-10 — Economy, progression & kit ladder

### Added
- Kit seed-version migration (`seed-version: 3`) so live `kits.yml` rewrites managed loadouts on upgrade
- Always-apply Cursor rule for economy / kit ladder / immersion (`.cursor/rules/economy-progression-kits.mdc`)
- Detailed report: `docs/ECONOMY_PROGRESSION_REPORT.md`

### Changed
- Starter / 247 / daily kits are **Iron only** (default = full Protection I); diamond only on **weekly** kits, max **P2U2**
- Rank kits climb piece-by-piece (armor / Sharp / bow / supplies); APEX weekly is the diamond ceiling
- Special kits (`specialkit`, easter, summer, partner) capped at P2U2 with long cooldowns
- Monthly kit vouchers remap to weekly equivalents; battle pass grand prizes use weekly vouchers
- Season welcome / MOTD set to Season 3; vote autobroadcast matches `$125` reward
- Clan Top / upgrade / tokens / assist / Discord / bundle copy shortened for immersion

### Removed
- All monthly kits (`defaultmonthly`, `*monthly` rank kits) from seed, menus, and reminders

## 2026-08-10 — Team Tokens restore

### Added
- Team Tokens as the spendable Team upgrade currency (separate from Team Points)
- Team upgrade tree, weekly challenges, and accolades
- Token earn paths for KoTH, Hardpoint, event wins, votes, and high killstreak milestones (100–1000)

### Changed
- Team Points remain non-spendable leaderboard score; upgrades spend Tokens only
