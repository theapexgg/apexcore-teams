# Changelog

Player- and staff-facing notes for shipped changes. Newest first.

**Process:** update this file before every push / PR that ships gameplay or visible behaviour. See the Cursor rule `changelogs-on-push` (to be added under `.cursor/rules/`) — always include a Changelog section in the PR body.

## 2026-08-20 — S3 events wave: Bloodbath, Target rework, boosters, locked airdrop

### Added
- **BLOODBATH** — 10-minute most-player-damage race in the warzone, strictly alternating with the Target event (never both at once). Podium pays $2500 / $1500 / $800 + 100 / 60 / 35 Team Points + `bloodbath-*` tokens. Same-team and same-IP hits never count; overkill damage doesn't pad totals. `/forcebloodbath [stop]` for staff.
- **Locked Airdrop** — announced with exact coords 90s ahead, crashes into the warzone, stays **sealed for 5 minutes** while everyone fights over the site, then first punch takes legendary-tier loot (+25 TP to the claiming team). Live countdown hologram + flame-ring particles. `/forceairdrop` for staff.
- **Booster consumables** (rare/expensive clutch items — in crates, mobshop rotation, and `giveitem`):
  - `2x Kill Money Booster` (10m, personal) — capped at 2x total, never stacks with Barbossa.
  - `Team Point Booster` (+25% team points, 15m, whole team) — pop it before a Hardpoint or KoTH.
  - `Team Token Booster` (2x tokens, 15m, whole team). One of each active per team at a time.
- **Target streaks** — consecutive survive streaks and hunter streaks (broken when someone else claims, or when you die as the Target). x2 / x3 / x4+ pay +50/+100/+150 TP and +10/+20/+30 tokens extra, called out in chat.
- Punch/Knockback enchant velocity is **clamped to normal-hit knockback** while the victim stands on a live cap (running KoTH / Conquest / Citadel, any outpost, active Hardpoint) — no more yeeting defenders off points.

### Changed
- **Target event** pays 150 Team Points + 25 tokens on **both** survive and bounty claim; cancelled hunts (safezone / disconnect) pay nothing; same-team / same-IP claims pay nothing. Start announce is one compact block instead of the centered wall.
- **Supply caches** now beacon while unclaimed: rarity-tinted rotating ring (green / aqua crit / flame) plus a rising spark column visible across the warzone; legendary chests spit lava embers.
- Mobshop rotation can now stock the three boosters; Prot I–IV / Unb III books use real stored-enchant books.

### Removed
- Old tier-rolled Target clan points (200–300 display) — the action bar now shows the flat amount actually paid.

## 2026-08-20 — Merchant sell confirm GUIs

### Changed
- **Fish / Emerald / Star Merchant** NPCs open a Sell All confirmation menu instead of selling on click. Confirm in the GUI to sell.
- Legacy Fish Merchant villagers also open the same menu.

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
