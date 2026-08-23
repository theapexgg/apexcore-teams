# Changelog

Player- and staff-facing notes for shipped changes. Newest first.

**Process:** update this file before every push / PR that ships gameplay or visible behaviour. See the Cursor rule `changelogs-on-push` (to be added under `.cursor/rules/`) — always include a Changelog section in the PR body.

---

## 2026-08-23 — No Team Points on kill/death

### Changed
- **Team Points** — KitPvP kills and deaths no longer add or subtract Top Team score. Clan kill/death stats still track.

---

## 2026-08-23 — Axe armor shred

### Changed
- **Axes** — armor drain is a flat **2 per piece** (2x swords). Set chests no longer take 3. Vanilla 1.8 `damage/4` drain is zeroed so it cannot stack on top.

---

## 2026-08-23 — Enchant Guide book shop

### Added
- **/ce** — buy Common, Rare, and Legendary mystery books from the bottom row (shop prices, rank discount). Right-click the book to reveal a random custom enchant of that tier.

---

## 2026-08-23 — God apple cooldown

### Fixed
- **God apple** — eat cooldown now uses `combat.god-apple-cooldown-seconds` (105s) instead of a hardcoded 10 minutes.

---

## 2026-08-23 — Sumo winner-stays

### Fixed
- **Sumo** — a round win no longer puts you straight into the next fight. Winner goes to the back of the queue so the rest of the lobby plays; you fight again after they do. Last player standing still wins.

---

## 2026-08-23 — Minigame XP restore

### Fixed
- **Minigames** — joining Sumo (and other events) no longer wipes your vanilla XP bar. Levels are stashed on join and restored when you leave, lose, or the match ends.

---

## 2026-08-23 — Fishing area chat

### Changed
- **Fishing** — outside the fishing region, the catch is still cancelled, but the "must be inside the fishing area" chat line is gone.

---

## 2026-08-23 — Forge outpost no lock

### Changed
- **The Forge** — no post-capture lock. After a take it stays contestable immediately (same as Shrine / Drip).

---

## 2026-08-23 — Autobroadcast copy (S3)

### Changed
- **Autobroadcast** — Season 3 copy: vote store credit, NameMC Vote/Kill/Event keys, daily Parkour Key, silvermite contests, plus leaderboards, teams, outposts, and `/guide`.

---

## 2026-08-23 — Outpost sounds

### Changed
- **Outposts** — capture, upcoming-reward, and payout sounds are off. Chat announces stay.

---

## 2026-08-23 — Supply Signal chat

### Changed
- **Supply Signal** — no more global `SUPPLY »` call-in / landing spam. Nearby fireworks, lightning, and holograms still mark the drop. Envoy and locked airdrop announces are unchanged.

---

## 2026-08-23 — Web names

### Changed
- **Webs** — dropped "Combat Web" / "Rare Combat Web" and the filler lore. Common is **Web** (1 block, 3s). Rare is **Web Field** (3x3, 3s). Old named items still place.

---

## 2026-08-23 — Boss Apex typography

### Changed
- **Boss** — nametags, announces, action bars, `/boss`, `/bosscrate`, cache rolls, and hub lore use `BOSS »` + `·` metadata (no `|` in chat), matching Outposts / KoTH / Hardpoint

---

## 2026-08-23 — Season 3 fishing loot

### Changed
- **Fishing loot** — no more Prot IV / Sharp V from the rod. Specials are heals, Strength I, apples, steak, cobwebs, and sparse Vote/Kill keys (~4% of bites). Rare jackpot (~0.8%) is worn Prot II / Sharp II plus diamonds and apples (weekly-kit power).
- **Fish sell** — common ~$12–28 through legendary ~$220–480 (sell multiplier 1.0). Chill money, not a set-upgrade printer now that bites actually land.
- **Bites** — 4–10s wait (was coded 2–8s). Lure/QuickBite still shave that.
- **Team Points** — rare/super/legendary fish pay 1 / 3 / 8 (was 5 / 15 / 40). Catch chance 15%. Safe fishing cannot pad Top Team.

---

## 2026-08-23 — Locked airdrop loot presets

### Added
- **Locked airdrop** — each drop picks a different loot table (`loot-1` Combat, `loot-2` Plate, `loot-3` Brews, `loot-4` Cache, `loot-5` Apex). Announce and hologram name the crate. Edit tables in `supply.yml` under `airdrop.presets`.

---

## 2026-08-23 — Fishing bites with Lure V

### Fixed
- **Fishing** — God Rods with Lure V could sit for minutes without a bite. Vanilla 1.8 subtracts 25s/level from the wait, so Lure V often hits 0 and Carbon never starts the timer. Wait is now written to the real hook field (`aw`) after the bobber is in water. Lure/Luck V stay on the rod.

---

## 2026-08-23 — /gifts claim CE books

### Fixed
- **`/gifts`** — clicking a mystery CE book (plain `BOOK`) did nothing because the inbox treated every book as the info button. Claim now uses the slot, so books and glass panes in gifts can be taken.

---

## 2026-08-23 — Fishing rods keep Lure/Luck V

### Changed
- **Fishing** — Lure/Luck above III are no longer clamped on cast (God Rods stay at V)

---

## 2026-08-22 — NameMC like broadcast

### Added
- **`/namemc`** — successful claims now broadcast `NAMEMC » {player} liked us and received $500 and 1x {key}! (/namemc)`

---

## 2026-08-22 — Hardpoint Apex typography

### Changed
- **`/hardpoint`** — live standings, status, info, and help use `HARDPOINT »` + `·` metadata (no `|` in chat)
- **Hardpoint HUD** — zone action bar matches KoTH (`HARDPOINT » Grass · Contested · Rotates 0:38`)
- **Hardpoint rewards / starter** — payout lines and Hardpoint Starter broadcast use the same separators; MVP title says **points**

---

## 2026-08-22 — Disable /me

### Changed
- **`/me`** — blocked for every player (including staff / `*` LuckPerms groups). Namespaced forms (`/minecraft:me`, `/bukkit:me`) are included.

---

## 2026-08-22 — Spawn Team Top hologram (S3 prizes)

### Changed
- **Spawn Team Top hologram** — restyled for Season 3. Season podium keeps map-end prizes ($200+$150 / $75+$100 / $25+$50). Footer is the weekly sprint ($150 every Monday: #1 $110, #2 $40) with live names and a reset countdown. Copy: `docs/holograms/teams-top.yml`.

### Added
- **`%apex_top_weekly_clan_name_n%` / `%apex_top_weekly_clan_value_n%`** — weekly sprint standings
- **`%apex_sprint_reset%`** — time until the next Monday reset

---

## 2026-08-22 — Minigame inventory wipe (OITC)

### Fixed
- **Minigame leave while dead** — quitting or reloading on the OITC death screen deferred inventory restore by 1 tick, so `player.dat` / Mongo saved the empty event kit. Disconnect and disable now restore the stashed PvP loadout on the same tick.
- **Autosave / death rollback** — periodic saves and death backups no longer persist the OITC bow/sword. They write the stashed spawn inventory instead (LMS unchanged).

---

## 2026-08-22 — KoTH sidebar timer visible

### Fixed
- **KoTH / Citadel / Conquest scoreboard** — `#1` time sat after the team name, so 1.8's 32-char line cap cut it off. Rank and timer now come first; long names shrink to fit.

---

## 2026-08-22 — ApexCore owns /warp on Teams

### Fixed
- **`/warp` / `/setwarp`** — NetworkCore loaded first and kept the unprefixed commands. ApexCore now claims them so Citadel and other warps use the Teams warp list (`warps.yml`), not NetworkCore.

### Changed
- **`/setwarp <name>`** — also creates a warp (same as `/setwarp set <name>`)

---

## 2026-08-22 — Warrior QoL (shop, vault, reclaim)

### Changed
- **Warrior shop discount** — 2% off (was falling through to 0%)
- **Warrior vault cooldown** — 3s (was the free-player 5s)
- **`/reclaim`** — Warrior (`apex.rank.warrior`) is on the allow-list; pack is **vote + kill** keys instead of TEST-KEY crates

---

## 2026-08-22 — Prot applies to Apex melee writes

### Fixed
- **Melee through Prot V** — Apex combat writes now scale BASE + ARMOR/MAGIC together. Aggregate `setDamage(double)` on AzuriteSpigot was freezing armor modifiers, so Sharp 5 landed as true damage (18 HP two-shot / crit one-tap in P5).

### Changed
- **PvP melee multiplier** — `combat-balance.pvp-melee-damage-multiplier` is **1.00** (vanilla 1.8). The old **1.28** leftover was still applying a hidden +28% on every melee hit.
- **`/combatdebug`** — shows post-armor `final` as well as base, so staff can confirm Prot is applying.

## 2026-08-22 — Interactive player onboarding

### Added
- **New-player tour** — 6-step GUI walkthrough auto-opens on first join (`/guide start` to replay)
- **Guide hub redesign** — clickable topics (Warzone, Teams, Economy, Events, Progression, Links) with **Try /command** buttons
- **Starter bonus** — configurable cash reward on tour completion (`onboarding.complete-reward-money`)

### Changed
- **Onboarding tour rewrite** — 7-step first-session path (gear → warzone route → shop → teams → events chat); `/warp` not `/spawn`; skip pays smaller bonus; finish closes to world instead of hub
- **First-login welcome loadout** — unenchanted **diamond armor** (iron sword; `/kit` respawn ladder unchanged)
- **Join flow** — quieter kit chat when tour is enabled; two-line GUIDE welcome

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
