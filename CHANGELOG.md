# Changelog

Player- and staff-facing notes for shipped changes. Newest first.

**Process:** update this file before every push / PR that ships gameplay or visible behaviour. See the Cursor rule `changelogs-on-push` (to be added under `.cursor/rules/`) — always include a Changelog section in the PR body.

## 2026-08-21 — S3 crate tables

### Changed
- Crate armor ceiling is **P4U3**. Diamond P5U5 is gone from Vote, Parkour, Kill, KoTH, Spring, Event, and APEX.
- Sharpness IV sits next to Sharpness V in those crates (not S5-only).
- Money pouches, crate keys, battle pass, rank tags, combat webs, and KoTH starters now use real NBT items instead of dummy chests / lore-only copies.
- PvP blades advertise **+5%** (the actual cap). Axes are rarer than matching swords. Shrine and Citadel pieces now roll in KoTH, Spring, and Event — not only APEX.
- Spring is P4U3 God armor, not a P5 faucet. Parkour god apples are a single apple at low chance.

## 2026-08-21 — S3 set and weapon names

### Changed
- Legendary sets now use Apex map names: **Arsenal** (damage), **Mint** (kill coins), **Leviathan** (fish), **Titan** (nether stars), **Shrine** (tank), **Citadel** (max tank), **Drip** (dealt + taken).
- Synergy weapons match: Arsenal Blade / Axe, Drip Blade / Axe, Titan Blade.
- Old pirate pieces still work. Names and colors update on login (inventory, armor, ender chest) and in the mob shop.
- Crate previews and `/sets` catalog show the new names. `giveitem` ids stay the same (`set_blackbeard_random`, `blackbeardsword`, …); new aliases like `set_arsenal_random` / `arsenalblade` also work.

## 2026-08-21 — TAB outpost / events / missions contrast

### Changed
- Outpost TAB lines keep site names readable (white / yellow contest / green if your team holds). Status still shows owner, cap %, or Neutral.
- Upcoming event rows use `»` separators, yellow ETAs (`2h 15m`), and `LIVE` in green.
- Daily mission progress is white numbers (`5,441/10,000`) instead of dark gray.

## 2026-08-21 — Global PM via NetworkCore

### Changed
- Private messages (`/msg`, `/r`, `/ignore`) are no longer realm-local in ApexCore. NetworkCore owns the global PM system across the network.
- Apex Teams no longer registers `/msg`, `/r`, `/ignore`, or `/spy` — use NetworkCore MessagingCore (same commands / aliases).

### Removed
- ApexCore `MessageManager` and local msg/reply/ignore/social-spy commands (design moved to NetworkCore as `PM »` channel copy).

## 2026-08-21 — Tags admin editor

### Added
- `/tags edit` admin GUI to create, edit, save, reload, and delete chat tags in `tags.yml` (display, chat suffix, description, cost, free / purchaseable / voucher flags).
- Documented `tags.yml` unlock types: store/voucher, buy in `/tags`, unlock-only (`/tags give`), free starters.
- Packed `tags.yml` with competitive, OG faction, slang/2026, trash-talk, and event unlock tags.

### Fixed
- Mojibake in `/tags` menu messages and lore dividers (`Â»` / corrupted box lines).
- Player `/tags` lore now shows unlock-only tags clearly (not blank when neither buyable nor voucher).
- Cosmetic chat tags no longer appear on Lunar nametags (chat only).

## 2026-08-21 — Chat name hover profile

### Changed
- Hovering a player's name in public chat shows a tighter Apex-style profile card (level, K/D/KDR, streak + best, team tag, bounty if set, real IGN when nicknamed) with click-to-message.

## 2026-08-21 — Sidebar copy in scoreboard.yml

### Changed
- BoardTask sidebar lines (title, season, stats, combat, clan, events, footer) load from `scoreboard.yml` with `{placeholders}`. Reloads with `/apex` config reload.

## 2026-08-21 — Locked Airdrop polish

### Added
- `/airdrop edit` loot editor (weighted rolls; empty table still uses envoy legendary). Also `/airdrop start|stop|reload`.

### Changed
- Drop is an **ender chest** (matches hologram). Click left or right after unlock — loot explodes at the site (no inventory open).
- Seal after landing: **45s** (was 5m). Set `locked-airdrop.lock-seconds` if your live config still has 300.
- Hologram raised slightly; portal / witch / glyph aura around the drop (fall trail + site ring).

## 2026-08-21 — Scoreboard date wording

### Changed
- Sidebar Season line uses ordinal full dates (e.g. `21st August`) instead of short `Aug 21`.

## 2026-08-21 — Kit preview shows real loadouts

### Fixed
- `/kit` right-click preview now reads kits.yml array loadouts (armor + inventory). It was still looking at empty legacy builder fields, so previews looked blank / wrong.

## 2026-08-21 — Chat game + retention typography

### Changed
- `/team` help is a readable vertical list (`/team create — …`) instead of packed chip rows; hover/click kept.
- Chat games use a 4-line centered stack: **Trivia** / Answer this question / yellow prompt / You have 30 seconds (prize on hover). Same pattern for Unscramble / Math / Type Race.
- Win / timeout copy uses full sentences (`won in 2.45s.` / `The answer was …` / `Prize: …`) instead of compact `Prize »` lines.
- Chat game loot no longer includes StatTrak Module (cash / XP bottles / books / Supply Signal only).
- Daily / playtime ready lines keep quiet channel tags, but read as normal sentences again (not telegram-compact). Blank line between the two blocks when both fire together.
- Same treatment for weekly quests, quest complete, team challenges reset, and kit-ready reminders.

## 2026-08-21 — Lunar staff tags + AFK Pool rewrite

### Added
- Lunar staff nametags / freeze tags / staff waypoints via Apollo (`LunarStaffHook`), plus NMS invis reveal for staff (`StaffVisibilityUtil`).
- `/afkpool` admin flow — WorldEdit claim regions, reward GUI, `afk-pools.yml` persistence.

### Changed
- AFK Pool is now water + claimed region, minute reward rolls from an editable item table (old WG hourly lottery config retired).
- `/afk rewards` shows the new timer / chance / entry summary.

## 2026-08-20 — Team Top leader names / skulls

### Fixed
- `/team top` no longer shows **Leader » Unknown** and Steve heads when the clan leader is offline or the world usercache was wiped. Standings now use the clan name cache (same path as `/team info`) instead of requiring `hasPlayedBefore()`.

## 2026-08-20 — Chat games rewrite

### Changed
- Trivia bank rewritten — short KitPvP prompts, no AI filler / "what tap?" essay questions / GG-AFK baby quiz.
- Chat game start / win / timeout use the same centered stack as other events; prize details on hover.
- Unscramble no longer click-suggests the answer (that was free wins).

## 2026-08-20 — Centered event announce typography

### Changed
- Major event start chats use the same centered stack as minigames (header / punchline / detail), with rewards & rules on hover:
  - KoTH (`King Of The Hill` / `{name} Has Begun` / `Coordinates: X Y Z`)
  - Citadel, Conquest, Target, Bloodbath, Hardpoint, Locked Airdrop, Supply Caches, LMS, Fishing, Silverfish
- Minigame join announce now shares the same `BroadcastUtil.centeredStack*` helper.

## 2026-08-20 — Minigame start announce polish

### Changed
- Minigame open announce is now a centered 3-line stack: **MINIGAMES** header, "A minigame of X is starting soon.", then **[Click to join]** under it (still clickable + hover details).

## 2026-08-20 — Crate ambient particles

### Added
- Soft idle particles on placed crates (orbiting sparks, no green). Apex crate is excluded — it already has the 3D open show.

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
