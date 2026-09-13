# Changelog

Player- and staff-facing notes for shipped changes. Newest first.

## 2026-09-12 — Series (ships with the S4 wipe)

The Teams realm becomes two loops: **FFA** (freeroam KitPvP — loot, keys, store
credit, building the loadout) and **Series** (the only team ladder and the only
cash path). Deploy this with the S4 wipe, not mid-map.

### Added
- **`/series`** — the weekly 4v4 ladder. Own kit with Apex specials ON, first
  to 2 rounds, kit snapshots at the start and refills every round (the
  snapshot is a copy — dying on the pad never deletes the FFA kit). Stack
  caps on the pads: 8 webs, 2 Web Field, 4 switch snowballs, **one cage per
  player per round**; god apples, event flares, and P5 trophy pieces stay in
  the bank.
- **Slate** — exactly 4 fighters picked from the clan of 8. Leader/captains
  rotate it through the week (`/series slate add|remove`), never mid-fight.
  Slates freeze Sunday 20:00; tenure, alt-family, and live same-IP checks run
  on every slate.
- **Counted series** — one per rolling 20h, max 5 a week, one counted series
  per opponent tag per week, minimum 3 to make Sunday. Extra queue time is
  practice: no board, no keys. Challenges (`/series challenge <team>`) are
  first-class; the queue prefers similar records.
- **Keys** — counted win pays **1 Kill key** to each of the 4 who played
  (cap 5/player/week). Tag streaks **3** and **5** pay **+1 Event key** each,
  once (cap 2/player/week). Losers, practice, DC wins, and forfeits pay 0.
- **Sunday final** — top 8 (min 4 qualified tags), seeded off the week board.
  **Money Sunday every 2nd week: $300 cash / $100 credit / $50 credit** on the
  existing `/giftcard` path, double-elim, final can run first-to-3. Off-week
  is single-elim for the title plus Event keys. Staff on a slate take no cash.
- Staff tools under `apex.series.admin`: `setspawn a|b|spec`, `setarena`,
  `setnpc`, `arenainfo`, `status`, `seed`, `start`, `win`, `cancel`, `skip`,
  `prize auto|money|off`, `resetcd`, `freeze`/`unfreeze`, `forfeitteam`,
  `pause`/`resume`, `next`, `restore`, `bracket`, `advance`, `panel`.
  Spawn NPC (`/series setnpc`) opens the Series panel. Specs stash the FFA
  kit, sit in spectator, and stay hidden from fighters (`/leave` out).
- Spawn hologram template: `docs/holograms/teams-series.yml` (replaces
  `teams-sprint.yml` / `teams-ranked.yml`). New placeholders:
  `%apex_series_top_name_N%`, `%apex_series_top_value_N%`,
  `%apex_series_sunday%`, `%apex_series_place%`, `%apex_series_record%`.

### Changed
- **Team Points are retired.** No event, hill, boss, contest, or chat game
  moves the old board (`team-points.enabled: false` gates every award and the
  "+N Team Points" copy). `/team top` now shows the **Series week** (wins →
  round diff → head-to-head), the **last Sunday podium**, and an **FFA store-
  credit** vanity page (gift cards via `/giftcard`); the sideboard
  shows Series place and record; Team Top NPCs mirror the Series board.
- **Rosters cap at 8.** Expanded Roster (12/16) is retired — the upgrade tiles
  are gone and the purchase path is closed. Oversized clans keep members but
  cannot invite past 8.
- **Ranked/wager retired.** `/team wager` points at `/series` (staff keep
  `cancel`/`reverse` for legacy cleanup). Remove or repoint the old Ranked NPC.
- Apex specials are ON on the pads: combat webs place, switch snowballs and
  combat pets fire inside a live round even if the arena region inherits
  pvp-deny (they stay off between rounds and for eliminated fighters), and the
  anti-abuse bones carry over: reconnect grace, DC at 0-0/1-0 voids the
  series, walking at 2-0 down gives the board win but no keys, ready-dodge is
  a 30m lock, disband voids the tag's week, and a cheat jail voids the tag's
  board wins.

### Notes
- FFA events keep paying loot and keys; Saturday Citadel is the store-credit
  spike (staff pays winners on `/giftcard`). No PayPal anywhere in FFA.
- First Money Sunday: **27 Sep 2026** (wipe week — `series.money-week-anchor`).

---

## 2026-09-12 — Season 3 custom enchants

### Added
- **Snare** (Rare, sword/axe): melee chance of Slow I. Fills the hole after Execute retired.
- **Frost** (Rare, armor): chance to Slow I the attacker. Uses the highest Frost piece, not a 4-piece stack. Fills the hole after Repulse retired.

### Changed
- **JumpBoost** caps at **II**. Existing III boots run as Jump II.
- **Explosive** still pops FX on live caps (KoTH, outposts, Hardpoint, DTC) but no longer launches you off the plate.
- Fishing CE roll weights dropped so mystery Legendaries are not mostly Multi-Catch / QuickBite (Multi-Catch 75→18, QuickBite 40→16, Looter 50→28). Live `enchants.yml` rewrites on table-seed **6**. **`/shop` Enchant Shop** lists Snare and Frost. Live `shop.yml` rewrites on seed-version **6**.

### Unchanged
- Execute, Combo, Repulse, and Berserker stay retired. No Strength-on-armor, no extra DR stack, no hill knockback CE.

---

## 2026-09-10 — Outpost locks removed

### Changed
- Outposts are contestable the moment they flip. No post-capture seal, and taking a site no longer locks you off other plates. Max hold and The Well's online gate are unchanged.

---

## 2026-09-10 — /warp is staff-only

### Changed
- **`/warp`** is staff-only. Players use `/spawn` and world routes. `/setwarp` stays admin.

---

## 2026-09-09 — Cheat jail hits the last team

### Changed
- **Standing strike tax** is **−20% / −40%** (was −10% / −20%). Third strike still force-disbands.
- A **cheat jail** (Cheating, Exploiting, Refusing SS, Botting, Combat Cheating) now strikes the last real team automatically. Leaving or getting kicked in the last **7 days** does not dodge it. Same player does not eat two strikes on that tag.
- That player is **booted** and **cannot rejoin that tag this season**. Staff `/unban -f` undoes the auto-strike and the lock. `/team admin unlock <player> [team]` clears a lock only.
- Strike hits the team they actually play for (current roster, or last tag if they hopped under an hour). A fresh recruit still counts. Staff cannot stack another cheat strike for that same jail.

---

## 2026-09-08 — Catch-up books only

### Changed
- **`/shop` Enchant Shop** dropped Prot I–III, Sharp I–II, Unb I–II, Power I–II, Fire Aspect I, and Knockback I. Page 2 is Prot IV / Unb III / Sharp III / Fire Aspect II / Knockback II / Power III / Infinity, plus mystery and named Common/Rare CEs. Live `shop.yml` rewrites on seed-version **5**.
- **Vote / Parkour** crate previews no longer list a Prot I book. That roll is **Prot IV** now (`book_prot4`). Live `crates.yml` rewrites on `enchant-book-seed` **1**.
- **Free weekly** kit menu/loadout hands a Prot IV book instead of Prot I. Spring / Easter set boxes mint **P4U3**.

---

## 2026-09-08 — Bosses are a loot path

### Changed
- Boss **Team Points** are a Bloodbath-sized sprinkle: **50 / 25 / 15** for #1–3. Rarity no longer multiplies TP (Apex #1 stays 50, not 800). Tokens and cash still scale.
- Top damage keys scale with rarity (Elite/Apex #1 get **2** premium keys). Boss Cache can roll a Boss Key on Standard now.
- **Boss** crate: mergeable **P4U3** scraps plus a small named-set chance. **Premium Boss**: more scraps, Arsenal/Mint/Titan/Drip pieces, rare **P5U5** trophy. Event crate still beats them on named sets.
- `/boss` and `/team top` stop selling bosses as a hill. Live: restart. `boss.s3-loot-seed` **1** and `crates.boss.s3-loot-seed` **1** rewrite the live files.

---

## 2026-09-08 — Private vault double-open dupe

### Fixed
- Spam-clicking a vault from the menu could open a stale copy and write it back. Only one load runs at a time. Esc-to-menu waits 2 ticks and skips if an item is still on the cursor.

---

## 2026-09-08 — What pays Team Points

### Changed
- **`/team top` scoring** lists the real board: hills / Citadel, The Well, Target, Bloodbath / Boss 50, minigame 25. No kills, contests, votes, or quests.
- **Chat games** no longer fall back to **+50 Team Points** when the table is 0, and stop advertising them.
- **`/vote`** dropped the fake **+10 Team Points** line (tokens stay). **`/quests`** and **`/team challenges`** help no longer promise Team Points.

---

## 2026-09-08 — Denser KoTH clock, Clash off the board

### Changed
- **Clash** times are gone. Colosseum / End fill the day instead. **Dinosaur** is daily **16:30**, **Mesa** is **20:45** every day except Saturday (Citadel **21:00**).
- Extra hills in the EU gaps: **12:00** End, **13:15** / **15:15** Colosseum, then **21:30** Colosseum and **22:30** End after Mesa.
- Live server: restart. `koth.schedule-seed` **1** rewrites `koth.schedules`. Paste the dino / mesa spawn hologram times if you use those files.

---

## 2026-09-08 — Cage victim lock

### Changed
- **Cage pet** still 120s for the caster. After a trap, that player cannot be caged again for **120s** (anyone, including teammates). Stops five pets chaining the same guy.
- Cannot cage a teammate. Last-hit that is still immune does not fall through to a random nearby player.

---

## 2026-09-08 — Minigame wins sprinkle Team Points again

### Changed
- **Minigames** pay **+25 Team Points** to the winner's team (once per match, not per TDM/Red Rover roster). Counts on weekly `/team top`. Host chat shows it again. Restart rewrites live `clan-points.minigame-win` to **25**.
- **Fishing / Silverfish** contests stay cash + keys. They do not take the minigame sprinkle.

---

## 2026-09-08 — Red Rover wiping kill no longer resets KS

### Fixed
- **Red Rover** last-man-on-a-team deaths no longer count as KitPvP. The match used to end on that same tick, so killstreak, bounty, and clan deaths could fire. Mid-match Red Rover deaths were already sandboxed.

---

## 2026-09-08 — Apex Stim is Regen 4 / Res 3 again

### Fixed
- **Apex Stim** applies **Regen IV + Resistance III** for **0:45** (plus Strength I for **10:00**). Drink finish used to strip Regen / Res, so leftover bottles did nothing.
- **Stims** land on right-click. No drink animation, so spawn / looking at a player cannot eat the click.

---

## 2026-09-08 — Contest start is cash only

### Changed
- **Fishing / Silverfish** start chat lists **$** again (`» 1st Place: $2,500`) with no Team Points. Hover is the full cash five. Finish and personal lines match. Silverfish autobroadcast no longer teases contest Team Points.

---

## 2026-09-08 — /team contrib matches weekly board

### Fixed
- **Weekly `/team contrib`** (and `/team info` name hover) only counts fight sources — same list as `/team top` weekly. Fishing / silverfish contest leftovers no longer pad a member's week.

---

## 2026-09-07 — Esc from /pv returns to the vault menu

### Changed
- Closing a personal vault (Esc or `/pv 6`) opens **Private Vaults** again instead of dumping you into the world. Staff inspect (`/pv 6 <player>`) still closes. Combat, death, and quit skip the return.

---

## 2026-09-07 — APEX unlocks vault 6

### Fixed
- **APEX `/pv 6`** now opens. Vault count (and APEX's no-cooldown) follows `apex.rank.*` like `/kit` and `/ec`, not only the leftover `apex.vault.*` nodes. `/ranks` already advertised 6 vaults.

---

## 2026-09-06 — XP bottles only on daily / weekly kits

### Changed
- **XP bottles** stay on daily and weekly kits. 247 / default, first-join, Special, Easter, Summer, and Partner no longer dump XP. `kits.yml` seed-version **16**.

---

## 2026-09-06 — Silverfish contest is 5 minutes

### Changed
- **Silverfish contest** runs **5 minutes**, same as fishing. Staff `/silverfishcontest start` used to default to 20 minutes. Restart rewrites live `events.silverfishcontest.duration`.

---

## 2026-09-06 — Fishing win chat

### Fixed
- **Fishing / Silverfish #1** win chat no longer dumps stale Team Points (placement + minigame-win stacked, e.g. 1437.5 and 287.5). Payout is **$ + Event Key + MobCoins**. Live `clan-points.minigame-win` and contest TP tables rewrite to **0** on restart.

---

## 2026-09-06 — Citadel is the weekly exclusive

### Changed
- **Citadel** weekend payout is the board spike: **$15,000 / 5,000 TP / 5–6 keys / 200 Tokens** on #1 (was $8k / 2k / 3–4 / 100). #2 is **$7,500 / 2,000 / 3 keys / 80**. #3 is **$4,000 / 1,000 / 2 keys / 40**. Live server: merge `koth.rewards.citadel` and `team-tokens.rewards.citadel-*`.

---

## 2026-09-06 — Clash retired for The Well

### Changed
- **Clash** is gone. The Well is the warzone hold. `/koth` no longer shows a Clash tile, Clash times are stripped from the schedule, and `/koth start clash` points at `/outpost`. Delete the old Clash hologram on the Drip pad.

---

## 2026-09-06 — Citadel sidebar in combat

### Fixed
- **Citadel / KoTH / Clash / Hardpoint / boss** stay on the scoreboard while combat tagged (same as DTC). Combat timer stays as one line.

---

## 2026-09-06 — /koth menu

### Changed
- **`/koth`** layout is grouped: four hills, then Clash / Citadel, then schedule / standings / how to play. Live event gets **`[ACTIVE]`** on the header and that tile, lime top glass, and glow. Standings stay visible when idle. Citadel lore shows floor lock times.

---

## 2026-09-06 — APEX crate sets are P5U5

### Changed
- **APEX crate** named set pieces (Arsenal, Mint, Titan, Shrine, Drip, Leviathan, Citadel, Spring) mint **P5U5**, not P4U3. Spring / Event crates stay P4U3.

---

## 2026-09-06 — Logout no longer freezes you in the air

### Fixed
- **Logout** no longer leaves a frozen player model where you jumped / disconnected, in or out of combat.

---

## 2026-09-06 — Weekly reset Monday 20:00

### Changed
- Weekly Team Points now reset **Monday 20:00 CEST**, not midnight. Week 2 stays live until **7 Sep 20:00**; then 14 Sep / 21 Sep at 20:00. `/team top` copy matches.

---

## 2026-09-06 — Bloodbath and The Well pulled back

### Changed
- **Bloodbath** Team Points are a warzone sprinkle: **50 / 25 / 15** (was 100–150 on #1). Clash and hills stay the board.
- **The Well** pays **+20 / 10 minutes** (was +12 / 2m). A full 30-minute hold is two or three ticks, not a spam printer.

---

## 2026-09-06 — APEX 3D crate tighter

### Changed
- **APEX crate** still does the orbit / vortex / pop, then fans all 4–6 prizes at once and flies them in overlapping. Full open is closer to **14s** instead of ~25s.
- Only **one lightning** at the pop. Extra opens wait (or sneak-click to skip) instead of falling back to the chest GUI. Rings bias toward named / broadcast loot. Stands are marker FX — no walking through them, no stripping gear off them.

---

## 2026-09-05 — Team Points on fight objectives

### Changed
- **Team Points** sit on the fights: KoTH, Citadel, Clash, Hardpoint, DTC, bosses. Fishing / silverfish contests, KOTL, chat games, quests, minigames, and votes pay **0**. Cash and tokens on those stay.
- **The Well** is a 30-minute hold outpost. **+20 Team Points / 10 minutes** while your team is on the plate (1 body 50%, 2 75%, 3+ full). Closed below 5 online. No capture bonus. Flips after 30 minutes. Bind the pad: `/outpost admin setregion well <region>`.
- Weekly `$` follows those fight sources plus The Well. Contest placements are off that board.

---

## 2026-09-05 — Contest Team Points actually apply

### Fixed
- **Fishing / Silverfish contests** no longer keep the old **1,000 / 800** Team Point jackpots on a live `config.yml`. Restart rewrites those tables to **200 / 120 / 75 / 45 / 25** and **150 / 90 / 55 / 35 / 20**. Payouts also cap at that table so a stale file cannot pay the jackpot.

---

## 2026-09-05 — Paid /fix a bit cheaper

### Changed
- Paid `/fix` (and shift-click anvil) is **$50** cheaper: unranked **$450**, Warrior **$400**, Vanguard **$350**, Serpent **$300**, APEX **$250**. Free repairs per 12 hours are unchanged.

---

## 2026-09-05 — Parkour chains to next course

### Changed
- Finishing a parkour chest now warps you to the **next course** (1 → 2 → 3 → 1) instead of spawn. Last daily key still pays, then you keep running for practice.
- Wrong-course finish sends you to the course that still pays a key.

---

## 2026-09-05 — Event chat typography

### Changed
- **Hardpoint** start / upcoming / finish match KoTH: centered **HARDPOINT** header, one sentence, rotation and payouts on hover. No more indented reward wall.
- **Target, King of the Ladder, fishing, silverfish** use the same stack. Contest prize lists sit on hover.
- Channel tags in those chats use `»`. `|` stays on action bars.

---

## 2026-09-05 — Weekly kit keys

### Added
- **Weekly kits** drip Kill Keys on claim (once per 7 days): free/Warrior **1**, Vanguard **2**, Serpent **2**, APEX **3**. Serpent and APEX also get **1 Spring Key**. Vote / Event / APEX keys stay off `/kit`.

---

## 2026-09-05 — Daily claim chat

### Changed
- **`/daily` claims** no longer list cash, keys, and items in public chat. It's `Maldivians claimed Day 1 (/daily)`.
- **`/playtime` claims** match that: `Maldivians claimed 1d playtime (/playtime)`. The claimer still sees the loot line.

---

## 2026-09-05 — Duel practice webs

### Added
- **1v1 duels** give **Web x32** on every combat kit (not Web Field). They place in the arena while the fight is live — same 4s delay / 2s trap as world webs. Tournaments and clan wars stay unchanged.

---

## 2026-09-05 — Hardpoint lasts longer

### Changed
- **Hardpoint** hills stay up **2 minutes** (was 60s) and the event runs **10 minutes** (was 5.5). Five rotates, same as before — enough time to pearl in and actually fight. Live `config.yml` still on 60s / 5.5m rewrites on boot.

---

## 2026-09-05 — Enchant Shop books

### Fixed
- **`/shop` Enchant Shop** shows vanilla books again (Prot / Sharp / Unbreaking / Fire Aspect / Knockback / Power / Infinity) plus last-resort custom enchants. The book page had been left empty.
- Survival players can see those book icons. Staff in creative still saw custom-enchant books with no stored vanilla NBT; 1.8 survival skipped them.

---

## 2026-09-05 — DTC idle regen

### Changed
- **DTC:** if the core is not mined for **27 seconds**, lives restore to full. A pick swinging on it or a completed break resets the timer. Nearby HUD shows the regen countdown after a few seconds of idle.

---

## 2026-09-05 — Bug hunt

### Fixed
- **Pets:** `/pet upgrade` and `/pet repair` no longer say "That is not a pet item" after rebaking the skull. Custom NBT is written last so 1.8 `setItemMeta` cannot strip `apex_pet`. Healthy pets are left alone; lore-only lookalikes still migrate.
- **Team vault:** upgrading rows no longer clones stash into an orphan GUI. Staff rename no longer rebuilds the vault.
- **`/kit`:** rank dailies and weeklies follow your rank. Warrior cannot claim APEX kits with a shared donator node.
- **Ranked:** specs cannot `/spawn` or `/home` out. Death no longer dumps your kit at spawn.
- **Cap knockback:** Punch/KB comes back on the sword you hit with, not whatever is in hand a tick later.
- **Poison / Wither:** procs are I, not II. Duration still scales with the book.
- **Stims:** delayed Strength cannot land in a duel, tournament, or minigame.
- **3D crate:** quitting mid-reveal still pays remaining prizes once, not a skipped index.
- **Hills:** dead / spec / creative bodies do not contest Hardpoint or outposts.
- **Schedule:** Hardpoint, DTC, fishing, silverfish, and locked drops retry for **90 minutes** instead of burning the slot. Hardpoint waits if a hill is live.
- **Events:** outsiders cannot shoot into Ranked, Hunger Games, Relic, LMS, FFA, or TDM.
- **Challenges:** kill boards pay Team Tokens only. Team Points stay off farmable kill quests.
- **`/mobshop`:** armor is mergeable P4U3 with a Prot IV book, matching `/shop`.
- **`/ec`:** shrinking from a higher rank spills extra rows to inventory instead of deleting them.
- **Lion pet:** crate rolls give Rhino. Repair is blocked. Copy no longer points at salvage.
- **Invsee:** spare GUI slots are filler and cannot eat items.
- **Combat log:** logout no longer leaves a hanging player model. Gear saves after the combat-log death so drops are not cloned on rejoin.

---

## 2026-09-04 — Bug hunt

### Fixed
- **Hunger Games:** death bags drop on the ground again (event guard was wiping them).
- **Vault / `/ec`:** crash/kick with the GUI open saves before unload, so items no longer clone.
- **Hills:** Team Points stay at 0 when nobody stood on the plate for 5s. One body is still 50%.
- **Outposts:** a 10m capture lock no longer freezes the bar. Locked bodies cannot fill or drain.
- **Clash:** a live hill, Hardpoint, or pop gate no longer burns the slot. It retries for **90 minutes** so Saturday Citadel cannot skip Clash.
- **Team War:** DC restore no longer skips KitPvP auto-kit forever. `/networkcore:spawn` cannot leave the fight.
- **Arsenal:** loot is mix plate biased to helm/boots (the weekly gaps) plus shop-scale pearls / XP / gapples / webs. Combat buff is the plate (`thearsenal_cap`), not the whole building.

---

## 2026-09-04 — Scoreboard coords fit

### Changed
- KoTH, Hardpoint, DTC, and King of the Ladder sidebars show **X:** and **Z:** on two lines instead of one long `At: x, y, z`.

---

## 2026-09-04 — Hunger Games BR

### Changed
- **Hunger Games** is a full bowl fight now: loot, hunger, death bags, combat webs in the bowl, chest refill every few minutes, feast at first shrink, deathmatch when three are left or the border bottoms out. Ten minute cap. Compass tracks the nearest alive player.
- Minigame sidebars show the match and who is in it. Warzone stats and personal `#1` / `You` lines stay off those boards.

---

## 2026-09-04 — Team War / HG / stim cleanup

### Fixed
- **Team War:** DC during match end no longer eats the kit stash. `/cw win` stops the live fight first. Dead specs cannot `/spawn` out. Cross-match hits are blocked.
- **Hunger Games:** combat webs place in the bowl, ground loot and hunger work, Switch Snowballs only swap alive HG fighters. Empty loot region warns instead of silent empty chests.
- **Relic:** full inventory no longer bounces the star.
- **Stims:** delayed Strength restore cannot land in a duel, tournament, or minigame. Chugs are blocked there. LMS still allows them.
- **Bounty:** a bounty star no longer stacks with the 7% grind-star roll.

---

## 2026-09-04 — Outposts + Clash

### Changed
- **The Drip outpost is gone.** The pad is **Clash** now: 90s consecutive hold, ~9 times a day in KoTH gaps. Copy is `CLASH`. Drip set / blade / axe / tag stay.
- Taking an outpost locks **you** for **10 minutes** from filling or draining other sites. You can still defend a site your team already owns.
- Arsenal +5% damage and Shrine DR only apply **on live capture points** (outpost plates, KoTH / Clash / Citadel, Hardpoint, DTC core). Mint / Forge money and Shrine XP stay always-on.
- Arsenal drops a **mix plate** (P3 or P4) plus one util, not a junk pile.
- Hill Team Points scale with bodies on the objective for 5s+: 1 teammate 50%, 2 75%, 3+ full. Cash and keys are unchanged.
- Weekly `$` follows contested score only (hills, Clash, events, bosses). Outpost tickers and votes still add season totals, not the weekly board.

---

## 2026-09-04 — Combo and Repulse retired

### Changed
- **Combo** and **Repulse** are gone. They no longer apply in combat, and existing lore/NBT is stripped on join, reload, vaults, chests, and pickup. Leftover books become a same-tier mystery book.
- **Plasma** is **I only**. Existing Plasma II downranks to I.

---

## 2026-09-04 — Weekly kits drip a loadout

### Changed
- **Daily kits** are fight-back only (pearls, heals, XP, gapples). Rank dailies no longer dump a second full diamond set.
- **Weekly kits** hand mergeable pieces, not a finished 4/4. Default is chest + legs P3 and Sharp III. Ranks scale up to 3/4 P4. Helm/boots still come from `/shop`, loot, or later weeks. `kits.yml` seed-version **15**.

---

## 2026-09-04 — Relic: grab it, hold it

### Changed
- **Relic** now teaches the mode: join line, 5s countdown titles, GO chat, and scoreboard `Hold to: 45s`.
- The star sits half a block up with a **Relic / Hold this item** hologram and a spark column so it is not lost in woods. Compass points at it (or the holder).
- Holder is obvious: slowness swirl, spark trail, gold `[RELIC]` nametag. Kill them to steal it.

---

## 2026-09-04 — Vault / ender chest dupe patch

### Fixed
- Personal vaults and `/ec` now save on quit, autosave, and plugin disable — not only when the GUI closes. Taking items out then crashing or restarting the server no longer cloned them.
- Staff offline ender-chest edit is locked while the owner (or another staff) has that chest open. Online players cannot be edited through the offline copy.
- Set / sword upgrade menus block number-key, double-click collect, and hotbar swap — 1.8 click styles that pull display clones out of those GUIs.

---

## 2026-09-04 — Stars replace heads and emeralds

### Changed
- **Kills** (7%) and **bounty claims** drop a grind Nether Star instead of a player head.
- **Supply caches** drop grind stars instead of emeralds. Sell at the **Star Merchant** for **$50** each (was $12).
- Leftover heads and emeralds still sell — Star Merchant takes those too. Right-click heads and Emerald Merchant still work.

---

## 2026-09-04 — Team War arenas

### Added
- **Team War fights** are real now — multi-arena pads, last team standing, auto bracket advance.
- Staff picks **Own Items** or a Kit Editor preset (`/cw kit`, panel tile). Wipe or timer → win. `/cw win` stays for disputes.
- Leaders lock a fight slate with `/cw ready` (or first N online). Staff: `/cw start`, `/cw cancel`, `/cw setspawn`, `/cw setarena`, `/cw arenainfo`.

### Staff setup
1. Place 1–2 arenas (5v5), optional third for finals: `/cw setspawn <name> a`, `b`, `spec`, then `/cw setarena <name>`.
2. Open season, set kit, seed, Start from the panel or `/cw start <a> <b>`.
3. Separate from Ranked pads (`clanwar.arenas` vs Team Wager). See `docs/clanwar-arenas.md`.

---

## 2026-09-04 — Stims are chugs

### Changed
- **Titan Stimulant** is a Strength I chug for **5:00**. **Rage Serum** is **7:00**. **Apex Stim** is **10:00**. No more 3–5s bursts. Apex dropped Regen / Resist / Slow.

---

## 2026-09-04 — Strength I only

### Changed
- **Strength I is the cap.** Strength II and III no longer apply. Leftover II/III bottles convert to Strength I, including splash. Stimulants, shop, crates, and fishing already mint I.

---

## 2026-09-04 — LMS keeps pots

### Fixed
- **LMS** no longer wipes Strength, Speed, gapple hearts, or other buffs at start. Minigame lobby join still strips them.

---

## 2026-09-03 — First-join ping is staff-only

### Changed
- **First join:** `#N joined APEX` no longer hits the whole server. Staff still see it.

---
## 2026-09-03 — Relic picks up again

### Fixed
- **Relic:** walking over the star now gives it. Event pickup-block was eating the Relic.

---
## 2026-09-03 — Prestige is +0.5 / +0.5% per 100

### Changed
- Prestige is **+0.5 HP and +0.5% PvP damage per 100 levels** (was +1 / +1%). Cap still 3 steps — 1.5 HP and 1.5% at 300+.

---
## 2026-09-03 — Weekly $ is the map, not Ranked

### Changed
- Weekly `$` follows **this week's Team Points** (hills / events / bosses). Not Ranked Elo. Not the queue.
- Scoreboard shows weekly rank + points again. `/team show` no longer lists Elo.
- Team Wager stays: own kit, last standing, keep items, optional stake. Hidden Elo is matchmaking only.

---
## 2026-09-02 — Ranked anti-abuse

### Added
- Ranked **ban unwind**: if a fighter is banned or blacklisted, recent wins with them on the winning slate are reversed (Elo + chip). Losing-side bans stay.
- **Alt family** checks via `/alts` IP history (14 days). Same-slate boxing and overlap vs the other tag are refused. A banned linked account also blocks the slate.
- Fighters need **24h on the roster** (leader exempt). Team must be **24h old**.
- **2 wins vs the same tag per week** after the 12h pair cooldown.

### Changed
- Pair / clan Ranked cooldowns **persist** across restarts.
- `/team wager reverse` now refunds the chip (`±stake`), not the pot. Team Point boosters no longer multiply Ranked pots.
- Instant Ranked wipes ping staff.
- Ranked deaths **keep your kit**. Last-man wipe and spawn auto-kit no longer eat it. Pearls work. Disconnect has the 30s reconnect window.

---

## 2026-09-02 — Tab list is Name [TAG]

### Changed
- **Tab list:** `Mixtray [APEX]`. Same as the nametag. Team nametag colour on both.

---

## 2026-09-02 — Shop sells P4U3

### Changed
- **`/shop` armor is P4U3** (helm $450 / chest $650 / legs $520 / boots $450). Not Starter, not a named set. One Snow KoTH #1 covers a set and leaves util money.
- Prot **IV** book $400 (was Prot III). 247 / first-join stays P3.

---

## 2026-09-02 — Tab list uses team nametag colour

### Changed
- After `[TAG]` the IGN is **team nametag colour** (the `/team` upgrade), not rank. Same colour on the above-head name. No colour unlocked yet is `&7`. Solo players stay rank / `/rankcolor`.

---

## 2026-09-02 — Ops dashboard (v2)

### Added
- Staff **Ops** is a real board now: today-by-hour, occupancy heatmap, unique-join trend, this-period vs last-period, and a day table. Also crates, kits, minigames, KoTH, KDR, unique killers. Days before rollups shipped stay marked as backfill.

---

### Added
- **Ranked** — captains pick 3, 4, or 5, then queue or challenge a tag. Same size only. Own kit, last team standing, keep items. One Elo board. **500 Team Points** to play. Stake 250 / 500 / 1000 Pts. NPC or `/team wager`.
- Staff: `/team wager setspawn a|b|spec`, `setarena`, `setnpc`, `arenainfo`. Queue refuses until A, B, and spec are set.
- Ranked hologram: `docs/holograms/teams-ranked.yml`. Placeholders `%apex_top_ranked_clan_name_1%` … `_10%` plus `_tag_` / `_value_` / `_record_`. Your team: `%apex_ranked%`, `%apex_ranked_record%`, `%apex_ranked_place%`.

### Changed
- **Default 247** is P3U3 Starter (Sharp II, 4 pearls, 24 gapples, 8 heals, 16 XP) so first death is not a slap. Free **Daily** is util only. Warrior 247 stays ahead on util. Vanguard+ 247 pearls bump a step.
- Start cash **$500**. Shop P3 armor about 20% cheaper. Gods stay `/shop` at $1,350.
- Weekly `$` follows **Ranked place**, not Team Points. Sprint hologram is the grind / qualify board.
- Scoreboard shows **Ranked** (Elo + W-L). Team Points stay the qualify chip.

---

## 2026-09-02 — Famous is white, not APEX gold

### Changed
- **Famous** name colour is white (`&f`). APEX stays gold (`&6`). LuckPerms prefix if you still use one: `&8[&fFamous&8] &f`.
- Famous / Media win over inherited APEX for chat colour and hover rank, so a creator with APEX perks does not show as APEX.

---

## 2026-09-02 — Mesa KoTH

### Added
- **Mesa KoTH** — fourth standard hill, same capture as Dino. `/koth` tile teleports in while it is live (5s warmup, random spawn). Cap region `mesa_koth_cap`. Payouts match Dino ($4500 / $2000 / $1000). No auto-start until you add times in `/koth schedule`.
- Staff: `/koth start mesa`, `/koth setregion mesa`, `/koth setmesaspawn add|list|remove|clear`, or the editor.

---

## 2026-09-02 — Broken pets and unloaded head skins

### Fixed
- Combat pets that lost their NBT (Steve head, would not activate) restore on login, `/ec`, personal vault, and team vault. Right-click / `/pet info` also rebuilds them in hand.
- Pet skulls and kill/bounty heads bake the skin into the item so they no longer sit unloaded after an NBT clone. Existing Steve heads refresh when that player is online.

---

## 2026-09-02 — Hunger Games pad countdown

### Added
- Hunger Games starts with a **3-2-1** pad lock (titles). You cannot leave the pad or open chests until **GO!** Then grace/loot begins. `events.hungergames.start-countdown-seconds` in `config.yml` (default 3).
- **Join** seats you on an L1–L8 pad (not the TDM lobby). You stay frozen there until GO. Same pad through the countdown.

### Changed
- Grace is **12s** (10–15). Chests roll Apex toys: combat webs, Switch Snowballs, Web Breaker, splash heals, speed, P3 armor, Sharp III / Power III, and a rare seasonal set piece. Switch Snowballs work in live Hunger Games.

---

## 2026-09-02 — Team tag on the tab list

### Changed
- Tab list is `&8[&xTAG&8] &xName`. Rank / `/rankcolor` always tints the IGN after the tag. Above-head nametag stays rank colour only (bounty suffix). Lunar still uses the line above the name.
- Owner / Admin / Mod name colour is italic (`&4&o` / `&c&o` / `&3&o`) on tab, nametag, and chat.
- TAB paste: `docs/tab-groups.yml` — `tabprefix: '%apex_tab_prefix%'`, `tagprefix: '%apex_prefix%'`.

---

**Process:** update this file before every push / PR that ships gameplay or visible behaviour. See the Cursor rule `changelogs-on-push` (to be added under `.cursor/rules/`) — always include a Changelog section in the PR body.

---

## 2026-09-02 — #1 stat NPCs (playtime / KDR / target / silvermite)

### Added
- **`/npc top spawn`** now also places **playtime**, **K/D**, **target**, and **silvermite** #1 NPCs. Same stand-and-spawn flow as kills / KS / fishing. Playtime click opens `/playtime`.

---

## 2026-09-02 — Bow-boost does not pop armor

### Fixed
- **Bow-boost** no longer drains or deletes your own armor. A worn P5 helmet on low dura could pop from one self-arrow.

---

## 2026-09-02 — APEX crates, Switch Snowballs, Web Breaker

### Changed
- **APEX crate** opens roll **4–6** rewards (was 3–6). Broadcasts say **APEX**, not "Apex Crate".
- APEX loot hits harder: fewer filler set pieces and vault unlockers. Adds Enchant Removal Tokens, CE books, combat webs, **Switch Snowballs**, and **Web Breaker**.
- **Switch Snowballs** and **Web Breaker** also roll on Vote, Kill, KoTH, and Event (rarer than APEX).
- Enchant Removal Tokens also sit on Kill and Event crates at a lower rate.
- Crate pets drop at your feet if your inventory is full. They used to vanish.

### Added
- **Switch Snowballs** — hit a player within **10 blocks** to swap places. 10s throw cooldown. Blocked in spawn, events, and duels. `/giveitem switch_snowball`
- **Web Breaker** — right-click shears that cut nearby combat webs. `/giveitem web_breaker`

---

## 2026-09-02 — Restart pulls the core jar

### Changed
- Push `main` (or `scripts/publish-jar.sh`) publishes `ApexCore.jar` to a rolling GitHub Release `latest`. Pterodactyl startup can pull that jar on restart.

---

## 2026-09-02 — Staff combat profiler

### Added
- **`/combatdebug profiler`** — watch PvP in your chat without being in the fight. Subjects never see it.
  - `<player>` — that player's incoming and outgoing hits
  - `<p1> <p2>` — only that 1v1
  - `radius [blocks]` — anyone fighting near you (default 48, 8–128)
  - `global` — every PvP hit on the server (noisy)
  - `off` — stop and print a short summary (hit count, avg/min/max final)

---

## 2026-09-02 — Drip drops sooner

### Changed
- **The Drip** auto-neutralizes after **30 minutes** of control (was 45). Other sites stay at 60. `/outpost` copy matches. Live `config.yml` with 45 is rewritten on boot.

---

## 2026-09-02 — Cobwebs weaker

### Changed
- **Web** has a **4s** delay between places and lasts **2s**. Punch or mine it to clear (no string).
- **Web Field** is still **9s** / **3x3**, now **2s** and the same punch-out.
- Bow **Web** CE floors stay **3x3 / 4x4 / 5x5**; they last **2 / 2 / 3s** instead of 4 / 5 / 6s.

---

## 2026-09-02 — Staff ops analytics

### Added
- Teams writes a **daily occupancy rollup** (unique joins, new players, peak online, playtime, counted kills, votes, TPS) for the staff ops page on theapex.gg. Players never see it. Unique-join history starts today; the last 90 days of new players and counted fights are filled in on first boot.

---

## 2026-09-02 — Shop and MobShop P3 catch-up

### Changed
- **`/shop`** sells mergeable **P3U3** armor, a Sharp III sword, and a Power III bow instead of empty diamond. Prot III book, pearl x2/x8/x16, heal/gapple/speed packs, Web Field, Titan Stim, and XP x16 sit next to gods ($1,350). Live `shop.yml` rewrites on `seed-version` 1.
- **`/mobshop`** Armor is P3U3 + books + XP — finished P4U3 and clean diamond are gone. Weapons: Sharp III sword, no junk blades. Util always stocks heals x8, pearls x4, and a Web Field; stims/signals/boosters still rotate.

---

## 2026-09-02 — Combiner keeps sets, takes vanilla books

### Fixed
- **Combine** — a special set merged with plain P5U5 keeps the set no matter which slot it was in. Two different sets are refused. Starter kit gear cannot be combined onto a set.
- **`/combine`** (and right-click anvil) accepts normal Minecraft enchanted books onto gear again.

---

## 2026-09-02 — Fight-back loot on daily kits, parkour, vote

### Changed
- **Daily / weekly kits** dump fight-back extras: Common mystery book, Prot I book, Sharp V book, XP bottles, and a spare chest (P3 on dailies, P4U3 on weeklies). Vanguard+ weeklies add Rare. No gods. `kits.yml` seed-version **13**.
- **Parkour** finish still pays a Parkour Key, plus a **Common book** and **16 XP bottles** (3 claims / 24h).
- **Vote** still pays cash + Vote Key, plus a **Common book** (not weekend-doubled) and **16 XP bottles** (weekend-doubled).
- **Vote / Parkour crates** roll Common / Rare mystery books, Sharp V and Prot I books, and extra XP. Live server: merge those reward lines into `crates.yml` and `/crate reload`. Vote/parkour item amounts have JAR defaults if `config.yml` is not merged.

---

## 2026-09-02 — PvP set surges

### Changed
- **Arsenal / Mint / Shrine / Citadel / Drip** PvP % is a **surge** (~25% to start, 2.5s on, 6s cooldown) instead of every hit. Kill coins, fishing, nether stars, and Spring/Easter kill effects stay as they were.

---

## 2026-09-02 — PvP armor Unbreaking

### Changed
- **Armor Unbreaking** now reduces PvP wear (tool formula, not vanilla armor). Kit U2 lasts ~3x, U3 ~4x, P5 U5 ~6x. Axes still extra-shred before the roll. Weapon drain and silvermite bites unchanged.

---

## 2026-09-02 — Supply loot to the kit floor

### Changed
- **Envoy / Supply Signal / Locked Airdrop** sit above spawn P3 mix. **Plate is easy** — P3/P4 mix on common rolls, P4U3 on lucky/jackpot (helm / chest / legs / boots). Pearls, gapples, pots, webs, and keys stay scarce. No gods, no P5.
- **Envoy** — common rolls are mix plate, not gapples. 4–6 rolls.
- **Supply Signal** — mix chest/legs on the crate plus 5–8 rolls. Common / Rare / Jackpot hologram. 7s first claim. Worth the inbound fight.
- **Locked Airdrop** — 8 rolls, plate-heavy P4U3. Fight loot is the rare hit. Live `/airdrop edit` rewrites on `loot-seed` 2.

---

## 2026-09-02 — Bow-boost combat tag 10s

### Changed
- Own **bow-boost** combat tag is **10s** (was 7.5). Real hits stay 15s. Boosting still does not shorten an existing fight tag.

---

## 2026-09-02 — Cage pet cooldown behind god

### Changed
- **Cage pet** cooldown is **120s** (was 90). Trap stays 4s / 5s / 6s. Recast can no longer land while the victim's god apple is still on cooldown (105s).

---

## 2026-09-02 — Mining camp announce typography

### Changed
- Jail / ban (including Karhu `acban`) use a centered stack: **JAILED** header, one sentence (`Armani has been sent to the mines for 7 days.`). Offence sits on hover — Unfair Advantage for anticheat, ladder category for staff `/ban`. YAML `announce.ban` / `announce.cheating` are no longer used.

---

## 2026-09-02 — Supply Signal chat (again)

### Fixed
- **Supply Signal** — call-in and landing are both silent. No global stack when a flare is used or when the cache touches down. Fireworks, lightning, and holograms still mark it.
- **Locked Drop** — land line is silent too. Inbound, unseal, and claim still announce. Envoy cache waves are unchanged.

---

## 2026-09-02 — Rank is name color; title on chat hover

### Changed
- Tab, nametag, and chat no longer show `[APEX]` / `[Serpent]` style labels. The IGN is one color (`&4MIXTRAY`). Hover the name in chat for **Rank**, stats, and team.
- `/rankcolor` tints the IGN (not bracket text). Red is Admin and is not in the picker.
- Rank colors are unique: Owner `&4`, Admin `&c`, Mod `&3`, APEX `&6`, Serpent `&a`, Vanguard `&d`, Warrior `&b`, Famous `&e`, Media `&5`, default `&7`.
- TAB paste: `docs/tab-groups.yml`. `%apex_prefix%` is name color only (alias `%apex_namecolor%`).

---

## 2026-09-01 — Faster outpost caps

### Changed
- Outpost plates fill and drain in **20s** (was 45s). Neutral take is 20s; peeling an owned site is ~40s. Entrenchment still halves drain (~40s peel, then 20s recap).

---

## 2026-09-01 — Drip closed at low pop

### Changed
- **The Drip** stays closed until **5 players** are online (`outposts.drip.min-online`). The Team Points ticker cannot be farmed on a quiet server. Holos, `/outpost`, TAB, and the plate say Closed. Arsenal / Mint / Forge / Shrine stay up.

---

## 2026-09-01 — Chat filter removed

### Changed
- Public and team chat no longer auto-mute or rewrite for slurs, ads, caps, spam, or repeats. Staff `/chat` lock, slow, and clear still work. Mutes still block chat.

---

## 2026-09-01 — Drip Axe does not stack

### Changed
- **Drip Axe** is standalone. It no longer stacks with Drip set damage, sits at **+2%** (was +5%), and shreds armor at **sword rate**. Drip Blade still stacks. Live axes recap on hit; lore restyles on join.

---

## 2026-09-01 — Spleef snowballs

### Fixed
- **Spleef** — snowballs knock players (no HP) and break the snow they land on, including side hits and shots that clip a player. They used to vanish with no knockback and often missed the floor. You also start with a stack of 16.

---

## 2026-09-01 — Block Party floor FPS

### Fixed
- **Block Party** color changes and drops no longer spam a block packet per player per wool. The floor updates in one chunk snap so FPS should stay up when the round flips.

---

## 2026-09-01 — Team Top hologram + payout dates

### Changed
- Spawn **Team Top** hologram (`docs/holograms/teams-top.yml`) drops the strike rails; Apex `»` / `·` layout.
- Sprint payout lines use full month names. Paid Mondays strike through; remaining dates are `next >` with the soonest in yellow (`%apex_sprint_pay_N%`).

### Added
- Companion **payout dates** hologram beside Team Top (`docs/holograms/teams-top-dates.yml`). Paste at `3997.5 184.5 4739.5`. Needs the new JAR.

---

## 2026-09-01 — Spawn P3/P4 mix floor

### Changed
- Spawn / `/kit` is no longer P1/P2. Respawn is **P3 mix**; weeklies are **P3/P4 mix** (chest/legs P4U3). First join is diamond **P3U3 + Sharp III**. 247 stays Starter-tagged. `kits.yml` seed-version **12**.
- **MobShop** sells finished P3U3 and P4U3 pieces. Prot I/II books are gone. Prot IV book is **100** MobCoins.
- Supply scraps are **70% P3 / 30% P4** (Unb III). Fishing rare worn armor is Prot III (seed **4**).
- **Set upgrade** mints **P4U3**. Pieces that are already Prot V stay P5. Arsenal +5% and axe shred are unchanged.

---

## 2026-09-01 — Vote 5 for Warrior tag

### Added
- **Vote 5 times** (once) and a **Warrior Rank (30d)** nametag lands in `/gifts`. Same tag as crates. Already Warrior+ is skipped so the tag is not dumped on people who paid.

---

## 2026-09-01 — #1 stat NPCs (kills / KS / fishing)

### Added
- **`/npc top spawn <kills|ks|fishing>`** — stand where you want it, same as Team Top. The NPC wears the #1 player's skin, shows their name and score, and click opens `/stats top`. Move / remove / refresh work the same way.

---

## 2026-09-01 — Axe armor shred nerf

### Changed
- **Axes** — armor drain is no longer 2 on every piece. Half the worn pieces take **2**, the rest take **1** (~1.5x swords). Unbreaking still does not reduce PvP drain.

---

## 2026-09-01 — Offline unban lands at spawn

### Fixed
- **Jail** — `/unban` / `/unjail` while they are offline now sends them to spawn on the next join. They used to log back in at their last jail logout.

---

## 2026-09-01 — Duels do not combat tag

### Fixed
- **Duels** no longer apply KitPvP combat tag. Hits in the arena do not lock commands, overlay the combat sidebar, or block spawn after the fight. You still cannot send or accept a duel while tagged in the warzone.

---

## 2026-09-01 — Playtime 3d+ actually pays

### Changed
- **`/playtime`** long steps are the payday. 3d is **$6k + Spring + Kill + Titan** (was $3.6k + Spring only). Event key moves to **6d** so a ~5h/day map can still hit it. Apex key moves to **9d**.
- New claims at **4d** (2 Kill + Rare book), **6d** (Event + 2 Titan), **9d** (Apex + Legendary). 5d / 7d / 10d / 14d / 21d / 30d cash and keys go up with the hours.
- 30d is **$40k + 2 Apex keys + 2 Apex Stim**. Still no gods, pots, pearls, or kits on the track.
- Cash is **~$34k** through 5d (was ~$17k), **~$58k** through 7d, **~$114k** through 14d, **~$182k** for the full 30d track.
- Live `retention.yml` migrates on `seed-version` **5** (restart or `/retention reset`). Already-claimed 1h–2d / 3d / 5d / 7d / 10d / 14d / 21d / 30d do not re-pay; 4d / 6d / 9d are new.

---

## 2026-09-01 — /tags clear drops the nametag

### Fixed
- **`/tags clear`** (and **None** in `/tags`) actually unequips. It used to set a `default` tag that does not exist, so the word stayed on chat and the Lunar nametag. Clear now wipes the equipped tag, saves it, and refreshes the nametag immediately.

---

## 2026-09-01 — KoTH Team Points

### Changed
- **KoTH** — Team Points up a notch so hills sit above Hardpoint and the contests. Colosseum / End are **500 / 200 / 100** (was 400 / 150 / 75). Dino is **1000 / 400 / 200** (was 800 / 300 / 150). Cash, keys, and Citadel are unchanged. Live server: merge `koth.rewards`.

---

## 2026-09-01 — Contest Team Points

### Changed
- **Fishing / Silverfish contests** — Team Points dropped so safe PvE cannot outrun KoTH. Fishing is **200 / 120 / 75 / 45 / 25** (was 1000 / 650 / 400 / 250 / 150). Silverfish is **150 / 90 / 55 / 35 / 20** (was 800 / 500 / 325 / 200 / 125). Cash is unchanged. Live server: merge `events.fishingcontest.placement-clan-points` and `events.silverfishcontest.placement-clan-points`.

---

## 2026-09-01 — Season 3 Team Bundles (Small / Medium / Large / Tailored)

### Changed
- Verified-team starter is no longer one flat pack. Staff give **small**, **medium**, **large**, or **tailored** (`/team admin bundles give <team> <id>`).
- **Small** — leader 30d Vanguard, 4 Vote + 1 Spring, Small Pouch.
- **Medium** — leader 30d APEX, 1 Vanguard nametag, 1 APEX + 2 Spring + 4 Vote, Medium Pouch.
- **Large** — leader 30d APEX, 2 Vanguard nametags, Team Token Booster, 2 APEX + 4 Spring + 8 Vote, Large Pouch.
- **Tailored** — empty template. Edit rewards in the GUI before giving.
- Bundle items now accept `item <giveitem id> [qty]` (vault deposit). Lore uses Apex `»` lists (no strikethrough rails). Claim still needs 75% of the roster online.
- Live server: merge `team-bundles` into `plugins/ApexCore/config.yml` and `/team admin bundles reload`. Old `season3` items in vaults will not claim.

---

## 2026-09-01 — Cage pet: shorter trap, faster cooldown

### Changed
- **Cage pet** lock is **4s / 5s / 6s** (was 6 / 8 / 10). Cooldown is **90s** at every level (was 150 / 165 / 270).

---

## 2026-08-31 — Wisdom lore

### Changed
- **Wisdom** lore no longer says Minecraft. It now reads: Grants extra XP when you kill silvermites.

---

## 2026-08-31 — DTC hologram placeholders

### Added
- Destroy The Core hologram placeholders, same idea as KoTH / Hardpoint. `%apex_dtc_next%`, `%apex_dtc_status%`, `%apex_dtc_lives%`, `%apex_dtc_progress_bar%`, `%apex_dtc_top%`. Per-core boards: add `_1` / `_2`. Paste `docs/holograms/dtc-1.yml` and `dtc-2.yml`, then `/dh movehere` on each core.

---

## 2026-08-31 — Autobroadcast encoding

### Fixed
- **Autobroadcast / MOTD / crate names** — channel chevrons show `»` again instead of box-drawing garbage. Same restore on welcome tips, lottery prefix, kill line, and crate keys (Vote through Boss / Premium Boss). Parkour tip color for Spring keys is gold again.

---

## 2026-08-31 — DTC HUD while you fight

### Fixed
- **Destroy The Core** stays on the sidebar when you are combat tagged — lives, coords, and top breaker. Combat timer stays as one line.
- Nearby action bar matches KoTH: `DTC » 187/250 lives · #1 Name` (or `mine the core` before the first break).

---

## 2026-08-31 — Kill hitch / disconnect ghost

### Fixed
- **PvP kill hitch** — player heads no longer ask Mojang on the tick (`setOwner`). Team kill/death writes wait 1s instead of serializing the whole team vault on every kill.
- **Disconnect ghost** — combat-log death runs before the quit save, then the model is force-removed. Logging out mid-fight no longer leaves you standing in the world.

---

## 2026-08-31 — No dropping items in duels

### Fixed
- **Duels** — you cannot drop items during the fight (Q, inventory Q, click-outside). Drops were only blocked on countdown / loot before, so kits could hit the floor once the match started.

---

## 2026-08-31 — Ender pearl cooldown restored

### Fixed
- **15s ender pearl cooldown** is back. It was stripped by accident with the Relic / Hunger Games ship. Throw starts the timer; a pearl that cannot land safely refunds it. `/cooldown` and `/cda` show it again.

---

## 2026-08-31 — DTC more often, EU weekdays / EU+NA weekends

### Changed
- **Destroy The Core** sits in the gaps between KoTH and Hardpoint instead of sharing their four clock times.
- **Weekdays (Berlin):** **10:00**, **12:15**, **16:00**, **18:15**, **21:15**. EU morning through late evening — no overnight NA slots.
- **Weekends:** those five plus **01:30** and **05:30** (NA evening ET/PT). Same 3-minute walk-up; still skips if KoTH, Hardpoint, Target, or Bloodbath is live (or fewer than 6 online).
- Live server: merge `dtc.schedule` and `dtc.schedule-weekend` into `plugins/ApexCore/config.yml` and `/dtc reload`.

---

## 2026-08-31 — MobShop editor + Enchant Removal

### Added
- **Enchant Removal Token** on `/mobshop` Weapons for **180 MobCoins**. Strip one CE or vanilla enchant, get it back as a book.
- **`/mobshop editor`** (`apex.admin`) — Armor / Weapons / Util / Keys. Drop an item on an empty slot to add, left/right to change price, Q to remove. Saves `mobshop.yml`. Also `/mobshop reload` and `/mobshop rotate`.

---

## 2026-08-31 — Boss player TP pads

### Added
- **`/boss tp`** (and hub **Teleport** tile) — 5s stand-still warp to the live boss. Combat-tagged blocks it.
- **Player TP pads** in `/boss edit` → Spawns. Separate from boss entity pads. Staff stand where fighters should land and click **Add player TP at feet**.

### Changed
- Boss announce hover points to `/boss tp`. If no player pads exist yet, TP falls back near the boss pad.

---

## 2026-08-31 — Anonymous nametags in FFA / Hunger Games

### Changed
- **FFA** and **Hunger Games** strip clan identity while the match runs: no clan tag, no green teammate colour, no Lunar GPS pins, no TAB clan suffix. Real IGNs stay. Staff mode still sees normal tags.
- Lobby line: nametags are anonymous this match. Does not scramble skins or block Discord — just the in-world clan HUD.

---

## 2026-08-31 — /team top Monday prize map

### Changed
- **`/team top`** matches the Season 3 prize map: **$150 cash / $100 credit / $50 credit** every Monday. Opens on the weekly board. Season tab is totals only — no map-end cash. $600 cash and $600 credit across 4 weeks, 8-man roster, reset Monday 00:00 CEST.

---

## 2026-08-31 — Red Rover in /event admin

### Added
- **Red Rover** is on `/event admin` (host) and `/event manage` (map editor). Captain draft, then RED vs BLUE. Needs `team1` / `team2` / lobby / spectator plus a WorldGuard region, same as Sumo.

---

## 2026-08-31 — Week 2 standings are this week's points

### Changed
- **`%apex_top_clan_name/value_N%`** now ranks by **this sprint week**, not season totals. The Week 2 spawn/TAB board can keep those placeholders.
- Season map-end podium uses **`%apex_top_season_clan_name/value_N%`**. Copy `docs/holograms/teams-top.yml` if that hologram is live.

---

## 2026-08-31 — God apples are /shop only

### Changed
- Enchanted golden apples (gods) come from **`/shop` only**. Kits, playtime, parkour crate, supply caches, and `/mobshop` no longer give them. Regular gapples stay on kits and loot.
- Live server: kits / playtime / supply migrate on restart. Merge `crates.yml` so parkour's old god line becomes a Kill Key (leftover god lines pay a normal gapple until you do).

---

## 2026-08-31 — Reclaim on rank-up

### Changed
- **`/reclaim`** is per rank, per map. Serpent → APEX (or any rank-up) unlocks the **new pack** on the same map. Same rank stays one claim.
- Staff: **`/reclaim reset <player>`**, **`/reclaim give <player> [pack]`**, **`/reclaim status <player>`**, **`/reclaim editor`** (same GUI as `/apexcore manage` → Reclaim). Claims from before this patch have no pack stored — those stay locked until a reset.

---

## 2026-08-31 — Who grinded this week

### Changed
- **`/team contributions`** is for the whole roster now (members, captains, leaders) — not leader-only. Opens on **this week**; hopper still flips to season. Own-team `/team info` name hover shows that player's week points; click Points to open the board.

---

## 2026-08-31 — Silvermites wait for the first hit

### Changed
- Silvermite pit mites no longer rush you on sight. Walk through freely; a mite only fights back after **you** hit it, and it will not bite bystanders who never swung.

---

## 2026-08-31 — Scheduled events fire on time

### Fixed
- Clock events (KoTH especially) could skip a slot after lag, or never run that same time again until a restart. Starts now catch up within two minutes, and retry during the minute if the server was just shy of 6 online.
- Live server: **restart** (KoTH schedule is not hot-reloaded).

---

## 2026-08-31 — DTC two cores + weekly standings

### Changed
- **Destroy The Core** now has two cores. Each clock start (and `/dtc start`) picks one at random and will not repeat the last site while both are set. Staff: `/dtc setblock 1` / `/dtc setblock 2`, matching `setspawn` / `tp` / `start`.
- Weekly spawn board copy uses `%apex_top_weekly_clan_*%` and `%apex_sprint_week%` so it shows this week's points, not season totals.

---

## 2026-08-31 — `/team leader`

### Added
- Team leaders can hand off the team with **`/team leader <player>`**. You drop to Captain. Leave still needs a transfer first.

---

## 2026-08-31 — Life Leech drains, no self-heal

### Changed
- **Life Leech** takes that HP off the enemy on proc. It does not heal you.
- Same amounts (I 0.3 / II 0.5 half-hearts). Gear lore: drains health from enemies you hit.

---

## 2026-08-31 — `/parkour` from spawn

### Changed
- **`/parkour`** teleports immediately if you are in the spawn region. Out of spawn still has the 3s stand-still.

---

## 2026-08-31 — DTC on the clock

### Added
- **Destroy The Core** now auto-starts on the same Berlin clock as KoTH / Hardpoint: **01:30**, **05:30**, **10:00**, **16:00**. Three-minute walk-up, then it goes live. Skips if KoTH, Hardpoint, Target, or Bloodbath is already up (or fewer than 6 online).

### Changed
- Announces match KoTH / Outpost: gold `DTC` stack with coordinates, green `CORE DESTROYED` one-liner (top breaks on hover).
- Live **sidebar** stays (lives, coords, top breaker) — same idea as KoTH / Hardpoint, not Target.
- Payout is daily-hill: **$4,000 / 600 Team Points / 40 Tokens**. TAB shows the next slot when idle.
- Live server: merge `dtc.schedule` / `dtc.timezone` / rewards into `plugins/ApexCore/config.yml` and reload.

---

## 2026-08-31 — Night vision removed

### Removed
- **`/nv`** (`/nightvision`, `/vision`) and the toggle that kept night vision on forever.
- Staff-mode **Better View** carpet (hold-to-night-vision).

---

## 2026-08-31 — Strength II leftover

### Fixed
- Fishing no longer can mint vanilla **Strength II** (data 8233). That leftover table now gives **Strength I (8:00)** like the live specials.
- Old Strength II bottles still in vaults drink as **Strength I** for the remaining duration.
- The leftover melee `/1.30` Strength II combat nerf is actually gone (it only half-cut leftover pots and still scaled Sharp/crits).

---

## 2026-08-31 — Playtime rewards worth claiming

### Changed
- `/playtime` every step now has a **crate key**. Early hours are Vote; Kill at 12h; Spring at 3d / 7d; Event at 10d / 21d; Apex at 14d / 30d.
- Chase moved up: Titan Stim at **6h**, Rare book at **1d**, Legendary book at **5d**, 1 god apple at **7d**, Apex Stim at **10d**. 14d stays Apex key + 2 gods.
- Track extends to **21d** (Event key + Legendary book) and **30d** (Apex key + 2 gods). Cash is **~$38.6k** through 14d (was ~$24.4k), **~$61k** for the full 30d track.
- Hourly bonus: **3 MobCoins** (was 1) and **12** progression XP (was 8). Daily MobCoin cap 60 still binds AFK.
- Live `retention.yml` migrates on `seed-version` **3** (restart or `/retention reset`). Already-claimed 1h–14d do not re-pay; 21d / 30d are new claims.

---

## 2026-08-31 — Destroy The Core is walk-in

### Changed
- **Destroy The Core** is a free-roam Warzone event. Walk to the core when it goes live — `/dtc join` is gone.
- Start announce shows coordinates. Nearby action bar (~80 blocks) and a sidebar (lives, coords, top breaker) while it is up. TAB shows **LIVE**.
- Winner still takes the last break. Finish lists top 3 breakers. Team Tokens: **40** (`dtc-win`), same as daily KoTH.
- `/dtc` is status. Staff still use `setblock` / `setspawn` / `start` / `stop` / `tp`.

---

## 2026-08-30 — Citadel stays, Conquest goes

### Removed
- **Conquest** as a game mode (calendar, `/koth` hub, editor start, admin `/koth start conquest`). Weekend event is **Citadel** only.
- `/warp conquest`. Use `/warp citadel` (same landing). WorldGuard `conquest_zone` is unchanged — that is still the Citadel cap.

### Changed
- Citadel menu teleport uses `koth.citadel-spawn-points` (copied from the old Conquest list). Staff: `/koth setcitadelspawn add`.
- Citadel keys still use crate id `conquest` so existing keys keep working.

---

## 2026-08-30 — AFK Pool actually pays

### Changed
- AFK Pool interval is **30 minutes** (`reward-seconds: 1800`). 59 minutes for four pearls or a $12 star was not worth sitting.
- Common hits are fight supplies in real stacks: pearls x8, gaps x8, XP x32, Instant Health II x8, Combat Webs x8, Small Money Pouch.
- Prize layer: Vote Key, Titan Stim, Rename Token, Kill Key, Rare book, Supply Signal, Medium Money Pouch. Legendary book stays rare (~1%).
- Dropped nether stars from the table (warzone grind, not an AFK prize). Vote / Kill daily caps stay **2 / 1**.
- Live `config.yml` reseeds on `afk-pool.seed-version` **1** (restart or `/afkpool reload`).

---

## 2026-08-30 — Relic + Hunger Games

### Added
- **Relic** — spawn minigame. Hold the nether-star Relic to score; first to 45s (or most hold at 4:00) wins. Iron kit, no pearls, OITC-style respawns. Reuses the FFA woods arena.
- **Hunger Games** — loot last-standing minigame. Fist at drop, chests, grace, shrinking fake circle (does not touch the warzone WorldBorder). Hostable after staff set a bowl map + WorldGuard region. Not in the auto-wheel until a map exists.

---

## 2026-08-30 — Spring is a real set

### Changed
- **Spring** is a full armor set (4 matching pieces). Bonus: Regeneration II for 3s on a PvP kill (8s cooldown). New Spring pieces from crates and events are **P4U3**, same as Arsenal / Drip.
- **Easter** no longer drops from Spring or APEX crates. Existing Easter pieces still work as a retired set (Saturation on kill).
- `/sets` lists both under Seasonal Sets. Wear 4 matching pieces to activate.

---

## 2026-08-30 — Minigame effect strip

### Fixed
- Joining a minigame (or LMS start) now clears Strength, Speed, gapple hearts, and other PvP buffs.

---

## 2026-08-30 — End portal hologram

### Changed
- Spawn End portal sign drops the `! UPDATED !` banner. Rails + End purple wave, `»` rows for KoTH / Drip / grind, quiet PvP footer. Paste `docs/holograms/end-world-portal.yml`.

---

## 2026-08-29 — Wisdom (silvermite XP)

### Added
- **Wisdom** — Common sword/axe custom enchant. Extra Minecraft XP (green bar) on each silvermite kill, including stack peels. I / II / III = **+5 / +10 / +15**.

### Changed
- Silvermite green-bar XP is now **4–8** per kill (was 1–4). Pit still feeds the table; shop bottles stay the skip.

---

## 2026-08-29 — Season 3 Week 2 Boss Pass

### Changed
- Bosses renamed for Season 3: **Warzone Warden**, **Forge Colossus**, **End Warden** (config ids unchanged).
- Look pass — Warden in full diamond, Colossus no longer Slow, End Warden is a wither skeleton. Phase on the action bar; spawn lightning + sound.
- Team payouts raised so teams fight for them (base #1 **400 TP / 60 tokens / $3,000** — Snow KoTH parity; Elite ×1.5, Apex ×2). #4–#5 still pay TP + bank cash.
- Apex Boss Cache bumped (~$1,200–1,800).
- `/boss` hub uses ASCII lore. Guide Events tile calls out Boss as a team war.
- Boss kits pressure **gear and space**, not one-shots: Warden mini-zombie swarms, Colossus slam/pull/sparks, End Warden web bombs + fire arrows. Abilities chip armor durability.
- Individual payouts: **top 5 damage** (cash + keys) plus a **kill share** ($600 base, rarity-scaled) and Boss Cache for every eligible fighter.

### Added
- **Boss** + **Premium Boss** crates (economy / keys / books — no P4 sets).
- Spawn pad fallback — Elite/Apex borrow another module's pad when theirs is empty (Week 2 Warzone arena).

### Fixed
- Placement keys no longer silent no-ops (crates were missing from `crates.yml`).
- 10% enrage title uses the live boss name.

---

## 2026-08-30 — Jail keeps your loadout

### Fixed
- Ban/jail mid-duel or mid-minigame restores your **real PvP gear** on release, not the temp kit.

---

## 2026-08-30 — Minigame scoreboards

### Added
- **Minigames** — dedicated sidebars while you are in the lobby or the match: FFA (alive / time / top kills), Sumo (current fight + queue), Spleef, Block Party (round + color), and Red Rover (draft or RED vs BLUE). TDM, OITC, and LMS keep their boards.

---

## 2026-08-30 — Weekly sprint hologram

### Changed
- Spawn weekly board uses Apex channel type (`WEEKLY »`, `·` meta, no strikethrough rails). Podium is **$150 PayPal / $100 Gift Card / $50 Gift Card**. Paste `docs/holograms/teams-sprint.yml`.
- Companion pay-dates hologram (`docs/holograms/teams-sprint-dates.yml`) lists **31 Aug / 7 Sep / 14 Sep / 21 Sep**. Each Monday strikes through after it hits (`%apex_sprint_pay_1%` … `_4%`).

---

## 2026-08-30 — Kick NPC injector

### Fixed
- Kicking a player no longer errors with `apex_npc_injector` (Netty already removed the handler during disconnect).

---

## 2026-08-30 — Jump Boost III leak

### Fixed
- **JumpBoost / AutoSpeed / Blaze** no longer stick after you take the gear off, log out, or reload. They were applied as infinite effects, then the plugin forgot it owned them.

---

## 2026-08-30 — Scoreboard VoteParty footer

### Changed
- Sidebar footer is **VoteParty current/50** instead of `play.theapex.gg`. Existing `scoreboard.yml` with the old IP line is rewritten on load.
- TAB can use `%apex_vote_party%` (`12/50`) or `%apex_vote_party_line%` for the same meter.

---

## 2026-08-30 — KoTH capture chat delay

### Changed
- **"X is capturing"** waits 3s of uncontested hold, then follows Hardpoint: same team hopping on/off stays silent, and any capture line is on a 15s cooldown.

---

## 2026-08-30 — /stats and event payouts

### Changed
- **`/stats`** is a short chat card (`STATS »` plus rank, team, combat, streak, level, balance). `/stats top` still opens leaderboards.
- Competitive event payouts are about **+50%** (cash, Team Points, Team Tokens). Daily KoTH #1 is **$4,000 / 600 TP / 2 keys**. Dino, Conquest, and Citadel stay clearly above that.
- Live server: merge these payouts into `plugins/ApexCore/config.yml`.

---

## 2026-08-28 — TDM Team View and scoreboard

### Added
- **TDM** — Lunar Team View now marks same-side RED/BLUE teammates (like clan Team View). Nametags use `[RED]` / `[BLUE]` for the match.
- **TDM scoreboard** — in-match sidebar shows RED vs BLUE kills, time, your side, alive counts, and your kills.

---

## 2026-08-28 — Team booster chat typography

### Changed
- Team Point / Team Token Boosters now announce with the same centered stack as outposts (ALL-CAPS header + one sentence). Who popped it sits on hover.

---

## 2026-08-27 — Cage pet head

### Changed
- Cage pet item is an iron-bar cage head again. The old `_Skoda_Octavia_` skin had changed, and the baked texture URL was dead (Steve / purple head). Existing cage pets refresh on login.

---

## 2026-08-26 — Fishing captcha accidental close

### Fixed
- Fishing colour check no longer fishing-bans you for closing the menu in the first moments (reel click / panic ESC). Menu opens a beat after the catch; early close reopens. Leave after that still bans.
- Getting combat tagged closes the colour menu immediately (no fishing ban) so you can fight.

---

## 2026-08-26 — Enchant Removal returns a book

### Changed
- Enchant Removal Token still strips one CE or vanilla enchant from gear, and now gives you that enchant back as a book (same level). Full inventory drops it at your feet.

---

## 2026-08-26 — Co-dev: anvil combiner, AFK rewards, punish inspect

Kept our kits/shop/config/scoreboard YAML. Brought in his Java on top of today's Season 3 work.

### Added
- `/combine` (and right-click anvil) opens the custom-enchant combiner. Shift-right-click anvil still runs `/fix` with the float-and-spark repair animation.
- `/afk rewards` opens the AFK Pool loot preview. `/setinv` / `/copyinv` for admin inventory copy.
- Staff inspect can open punish / warn confirm from the player menu. Freeze history is stored for that inspect view.

### Changed
- Capture-point knockback strips Punch / Knockback extra only — vanilla hit knockback stays. Combat tag tick skips when nobody is tagged.

---

## 2026-08-26 — NA evening event schedule

### Added
- Overnight **Europe/Berlin** slots so NA evening gets KoTH, Hardpoint, silverfish, fishing, locked airdrops, and bosses (clock stays Berlin — EU peak times unchanged). Examples while DST lines up: KoTH **00:30** ≈ 6:30 PM ET / 3:30 PM PT; Hardpoint **01:00**; silverfish **01:00** / **05:00**; fishing **03:00** / **07:00**; airdrop **01:45** / **05:15**.
- Tuesday **02:30** Dinosaur (Monday NA evening) and Sunday **03:30** Citadel (Saturday NA evening). Boss NA windows: Warlord **00:00**, Pantheon **04:30**, Titan **07:30**.

### Changed
- KoTH / Hardpoint / Boss / KOTL schedulers now use **Europe/Berlin** explicitly (same as contests and airdrop), not host JVM local time.
- KOTL random window starts at hour **0** so overnight hills can roll.
- Live server: merge these times into `plugins/ApexCore/config.yml` and **restart** (KoTH schedule is not hot-reloaded).

---

## 2026-08-26 — Outpost lock holograms

### Added
- Outpost boards show **Locked** plus remaining time while a site is sealed (`%apex_outpost_holo_lock_<id>%` on spawn, `%apex_outpost_lock_line_<id>%` on in-world plates). Split: `%apex_outpost_locked_<id>%` / `%apex_outpost_lock_time_<id>%`.
- In-world control-point hologram templates for Mint, Forge, Drip, and Shrine (same lock line as Arsenal).

### Fixed
- Post-capture lock now survives restart (`lock-until` in `outposts_state.yml`).

---

## 2026-08-26 — Playtime track cleanup

### Changed
- `/playtime` is back to **11** steps (Aug 22 fillers at 2h / 4h / 8h / 18h / 4d / 6d / 12d removed).
- Fight staples are off the track (pots, pearls, speed, gaps, webs, Strength, XP bottles). Claims are **cash + keys + chase** only: Titan Stim (1d), Rare book (5d), **1 Apex key + 2 god apples (14d)**.
- Track cash stays **~$24.4k** over 14d. Vote / Kill / Spring keys unchanged; 14d Event key → Apex.
- Live `retention.yml` migrates on `seed-version` **2** (restart or `/retention reset`).

## 2026-08-26 — KoTH capture sidebar

### Changed
- Standard KoTH scoreboard is now Status / Capper / Capture / At (no more Time + #1/#2/#3 hold race). Open hills show `---` instead of a fake 05:00.
- Hardpoint scoreboard shows **At:** coordinates for the live zone.
- Citadel and Conquest keep Time + top 3. Hold placements for #2/#3 stay on `/koth`.

## 2026-08-26 — Entrenchment: slow drain

### Changed
- **Entrenchment** no longer needs a +2 body advantage to peel your outposts. Enemies still need the normal +1 edge, but drain runs at **half speed** (45s sites → ~90s). A solo can take an empty Entrenched site again.

## 2026-08-26 — Parkour 3 courses

### Changed
- Daily `/parkour` sends you to a different course per key: **1st claim → course 1**, **2nd → course 2**, **3rd → course 3**. After 3 keys, practice warps to course 1.
- Only the finish chest for your **next** course pays a key (skipping ahead does nothing).
- Staff: `/parkour setstart [1-3]` and `/parkour setend [1-3]` (default 1). Set courses 2 and 3 in-world after deploy.

---

## 2026-08-26 — Crate P5U5 seasonal pieces + denser preview

### Added
- APEX and Spring crates can roll named **Spring** / **Easter** P5U5 pieces (`giveitem spring_piece` / `easter_piece`). Event crate has a rare Spring piece. Legendary set grants stay P4U3.

### Changed
- Crate preview and the reward editor drop the glass border so **45** rewards fit on one page (nav stays on the bottom row).
- Key rewards in crate preview no longer print `%player%` as the key name (`crate key %player% spring 1` shows Spring Key).

---

## 2026-08-26 — Diamond kit floor (iron armor wall removed)

### Changed
- Every seeded `/kit` loadout is **full diamond** (armor + sword) on 247 / daily / weekly / special. No iron gear on respawn.
- Kit enchant ceiling stays **P2U2**. World loot still owns **P4U3 / P4U3 sets / P5U5 / P5U5 sets**.
- 247 / default gear stays **Starter-tagged** (cannot anvil-merge toward P4).
- Food is **golden carrots**. All cadences get **XP + pearls**; Speed II stacks climb on daily/weekly.
- **Paid weeklies** clearly beat their daily: Warrior → Dia P2U1 + 1 god; Vanguard → P2U2 + 2 gods; Serpent → P2U2 + 4 gods; APEX → P2U2 + 8 gods + mystery book. All dump pearls / Speed II / XP. Seed-version **10**.
- First-join matches the diamond floor. Hub copy updated. `kits.yml` seed-version **10**.

---

## 2026-08-26 — Team leader contributions

### Added
- Team leaders can open **`/team contributions`** to see which members brought in the most Team Points (season or weekly). Outpost ticks and staff edits stay under Team awards, not on a player. Own-team `/team info` hover shows each member's points; click the Points line to open the board.

---

## 2026-08-26 — Team strike chat typography

### Changed
- Team strike / force-disband now use the same centered stack as outposts (ALL-CAPS header + one sentence). Reason and standing tax sit on hover.

---

## 2026-08-26 — /koth hub cleanup

### Changed
- `/koth` now has separate tiles for **Colosseum**, **End**, **Dinosaur**, and **Citadel** (no more one mixed KoTH button).
- **Dinosaur** and **Citadel** teleport only while that event is live (5s warmup). Colosseum / End stay walk-in Warzone hills with coordinates when live.
- Header shows now-live / next from the real schedule (no hardcoded slot times).

---

## 2026-08-26 — AFK Pool reward rebalance

### Changed
- AFK Pool interval is **59 minutes** again (`reward-seconds: 3540`). The table had drifted to 10 minutes.
- Weights are filler-heavy: pearls x4 / grind stars / XP bottles / Combat Web x2 are the common hits. Rename, Small Money Pouch, Supply Signal, Rare books, and keys are uncommon. Legendary books are ~0.5%.
- Vote Key (daily cap 2) and Kill Key (daily cap 1) are back on the table. Extra key rolls still convert to filler.
- Removed Serpent / APEX weekly loadout vouchers from AFK (paid kits stay on crates / `/kit`). Dropped Combat Web x4 and the star x3 row.

---

## 2026-08-26 — Team booster chat notify

### Added
- Using a Team Point or Team Token Booster now broadcasts `TEAM BOOSTER »` to the server (same channel style as money pouches), including the player, team, bonus, and duration.

---

## 2026-08-25 — Bloodbath / Target warzone regions

### Changed
- Bloodbath and Target now share `warzone.regions` in `config.yml` (any listed WorldGuard region counts). Defaults include Colosseum / End / Dino KoTH, outposts, and Hardpoint zones — not only `arena` + `koth1`. Add IDs and `/apexcore reload`.

---

## 2026-08-26 — Daily / weekly kit bump

### Changed
- Superseded by **Diamond kit floor** (same day): full diamond on 247/daily/weekly at **P2U2** max, not P3U2.

---

## 2026-08-25 — First-login starter bump

### Changed
- First-join loadout is now **diamond Prot II Unb I**, iron Sharp II, Power II, plus a few extra gapples/heals. Still one-time, Starter-tagged. Respawn kits are diamond as of the diamond kit floor.

---

## 2026-08-25 — Hardpoint secure chat cooldown

### Changed
- Stepping on and off a Hardpoint no longer spam-broadcasts "secured". Same clan on the same zone is silent after the first line; any secure announce is also on a 15s cooldown.

---

## 2026-08-25 — Hardpoint zone hologram status

### Changed
- `%apex_hardpoint_zone_status_<zone>%` is just `&a&lActive` or `&7Inactive` (no zone name in the line).

---

## 2026-08-25 — Money pouch chat channel

### Changed
- Pouch payouts now broadcast as `MONEY POUCH »` instead of stacking `APEX » MONEY POUCH »`.

---

## 2026-08-25 — /player setkillstreak

### Added
- `/player <target> setkillstreak <amount>` (`setks`) sets current killstreak. Offline OK. Best streak updates if the new value is higher.

---

## 2026-08-25 — Web place delay

### Changed
- **Web** has a **2s** delay between places (was instant until 3 dumps, then 18s). Lasts 3s.
- **Web Field** stays **9s** between places.
- Plain cobwebs from loot now use the same trap (2s delay, 3s, then gone) instead of sitting as real blocks.

---

## 2026-08-25 — KoTH cap no longer resets at 5:00

### Fixed
- Standard KoTH (End / Colosseum / Dino) no longer wipes a full consecutive hold if someone leaves the zone for a tick (tight End pillar, pearl, WorldGuard miss). Streak pauses for **3s** off-cap, then resets. Same team walking back on keeps their time.
- Hill holograms follow the **consecutive** capture streak, not total time held. Scoreboard now shows time left to capture (not only #1/#2/#3 totals).

---

## 2026-08-25 — Boss announce typography

### Changed
- Boss incoming, live, phase, enrage, critical, ended, and defeated broadcasts use the same centered stack as outposts (ALL-CAPS header + one sentence; `/boss` and standings on hover).

---

## 2026-08-25 — Fewer client packets + async quit save

### Fixed
- Quit no longer blocks the server thread on a full Mongo profile upsert. Inventory is snapshotted on quit; the write goes on a dedicated **Apex-Mongo-IO** executor (disable still force-flushes, then drains the pool).
- Join never runs `loadProfile` on the main thread. Pre-login loads async; if the profile is still missing at join, the player is kicked to rejoin instead of hanging the tick.
- Removed a duplicate pre-login Mongo load from SpawnListener.
- Jail backup clear on unjail is async too.

### Changed
- Sidebar only rewrites scoreboard team lines when the text actually changed.
- Lunar nametag full refresh slowed to 5s (clan/staff/join still push immediately).
- Enchant passives update on armor change; slow 2s fallback instead of every 0.2s.
- NPC look packets skip when yaw/pitch bytes are unchanged.
- Portal WG poll default 20 ticks; pearl/teleport also triggers portals.
- Crate ambient sparks task stops when there are no particle crates.
- Staff hotbar / jail labor bar / merchant freeze / empty outpost buff walks do less idle work.

---

## 2026-08-25 — Yield team upgrades

### Added
- **Yield branch** on `/team upgrades`: **Mint Press** (400), **Forge Surplus** (450), **Outpost Keys** (650). Linear, hold-gated, no combat stats.
- **Mint Press** — while you hold The Mint, **$250** drops to the team bank every **5 minutes** (first drop at 4m). Skipped if the bank is full.
- **Forge Surplus** — while you hold The Forge, each key tick grants **+1 extra** crate key from the same pool.
- **Outpost Keys** — hold any site: a **Vote key** goes to the team leader after **30m**, then every **60m** while you keep it. (30m first drop so Drip's 45m max hold still pays.)

### Changed
- Accolade **Hold Masters** for finishing Yield. Fully Upgraded now requires all three branches.

## 2026-08-25 — RPS lobby refresh

### Changed
- `/rps` lobby is now **Rock, Paper, Scissor** with coinflip-style glass, in-place refresh, and Apex wager lore.
- Host from the menu: preset chips ($100–$100k) plus Custom (type amount in chat). `/rps <amount>` still works.
- Tab-complete for `cancel`. Open wagers refresh for everyone looking at the menu.

---

## 2026-08-25 — Duel spectate lock + post-duel inventories

### Fixed
- **Duel spectators** can no longer `/parkour`, `/warp`, or other commands while watching. Leave with `/leave`, `/spawn`, or `/duel spectate`.

### Changed
- Spectating a duel tells the fighters: `&6Name &7is spectating...` / `&6Name &7stopped spectating.`
- After a duel ends, click a name in the result line (or `/duel view <player>`) to open a frozen practice-style inventory for 60s — pots, armor, health, duration.

---

## 2026-08-25 — Outpost / Citadel keys go to the team leader

### Changed
- Outpost crate keys (Arsenal loot keys, Forge weighted keys, etc.) are **virtual keys on the team leader**, not physical hooks in the team vault. Offline leaders still get them on login. Combat supplies still go to the vault.
- Citadel keys follow the same rule. Solo holders still get keys on the player.

---

## 2026-08-25 — Recycle accepts CE gear

### Changed
- Recycle on `/ce` now takes **gear that already has custom enchants**, not just leftover books. Same scrap rates (1 common/rare, 2 legendary per CE). The item is destroyed; Enchant Removal Token still strips one CE and keeps the piece.

---

## 2026-08-25 — Loadout vouchers claim at spawn

### Fixed
- Right-clicking a loadout voucher at spawn works for players, not just staff. WorldGuard `use`/`build` deny was eating the click, and aiming at NPCs/holograms never hit the redeem handler.

---

## 2026-08-24 — Target TAB no longer stuck at under 1 minute

### Fixed
- Events TAB showed Target/Bloodbath as `1m` / `<1m` forever: it took the shortest clock of three managers, and the unused Bloodbath copy always reported 60s. The row now uses the next event's real cooldown, then **Soon** until it actually starts (LIVE only when marked).
- After Bloodbath, Target could stay blocked because two rotation flags drifted. BloodbathManager owns the turn; handing it back unblocks Target.

---

## 2026-08-24 — Equipped tags survive restart

### Fixed
- Equipped `/tags` selection was only held in memory, so a reboot (or relog after restart) reset everyone to default. Active tag now saves with the player profile.

---

## 2026-08-24 — OITC no longer replaces your gear with a spawn kit

### Fixed
- Ending One in the Chamber (or leaving on the death screen) could apply the normal respawn kit one tick later and wipe the loadout we just restored. That kit is skipped for minigame respawns; your stashed PvP gear is kept.

---

## 2026-08-24 — Locked airdrop uses `/airdrop edit`

### Changed
- Locked airdrop loot comes from **`/airdrop edit`** (`locked-airdrop.loot`). Supply.yml Combat/Plate presets no longer fill the crate. Empty editor table still falls back to envoy jackpot.
- **`/airdrop schedule`** edits daily clock times (GUI in-game, `add`/`remove`/`list` from console). Warn and seal lengths sit on that GUI.
- **`/airdrop info`** shows next drop, times, timezone, and loot count. **`/airdrop reload`** reloads loot and reschedules.
- Duplicate `locked-airdrop` key in `config.yml` is gone so `times` / `timezone` / loot are not wiped on load.

---

## 2026-08-25 — Colosseum KoTH start coords

### Changed
- **Colosseum KoTH** start chat prints `Coordinates: 3847 / 4803` so players know where to go. Capture time and rewards stay on hover.
- KoTH / Conquest / Citadel start copy says **Active**, not Live.

---

## 2026-08-24 — `/team show` Apex card

### Changed
- **`/team show`** puts the team name in the top strikethrough rail with `[online/total] · #weekly`, keeps the HCF roster body, and adds an Outposts line.
- Face drops Invite-Only, Vault, Nametag, Accolades, FF, Strikes, and KoTH rows. Those live on hover; live point boosters suffix Points; 3+ outposts tint gold.
- Staff inspect is click-on-name (no `[Inspect]` button).

---

## 2026-08-24 — Recycle is CE-menu only

### Changed
- **`/ce recycle`** no longer opens salvage. Use Recycle on the `/ce` menu.

---

## 2026-08-24 — KoTH capture chat

### Changed
- KoTH start, cap, capture, cancel, and timeout use the centered `KOTH` / `KOTH CAPTURED` stack (same as outposts). Capture time, coordinates, rewards, and standings sit on hover.
- Citadel and Conquest start/end/milestones match that stack.

---

## 2026-08-24 — Guide copy

### Fixed
- **`/help` / `/guide`** no longer stuffs `action:/shop` (and friends) into item lore. Clicks run from the menu holder.

### Changed
- Hub, topic pages, and the new-player tour are short command lines. No "interactive walkthrough", glow books, or wiki sections.

---

## 2026-08-24 — Merchant sell is NPC-only

### Changed
- **`/sellfish`**, **`/starmerchant`**, and **`/emeraldmerchant`** no longer open sell menus from chat. Click the merchant NPC. Console `sell <player>` still works.

---

## 2026-08-24 — Chat filter catches slurs again

### Fixed
- Public chat skipped the Apex blacklist whenever NetworkCore was loaded, so the word list in `config.yml` never ran on Teams.
- Phrases like `kill yourself` never matched (spaces stripped from the message but not the list). `kys` no longer hits inside words like skyscraper.

### Changed
- Filter folds spacing, punctuation, color codes, leetspeak, and repeated letters. Slur auto-mute is **15m** (`filter.slur-mute-minutes`). Spam stays 1m. Team chat (`/cc`, `/team chat`) uses the same list.

---

## 2026-08-24 — CE recycle is salvage, not an XP farm

### Changed
- **`/ce recycle`** pays **1 level** (common/rare) or **2** (legendary) per book, hard-capped at 2. CE level no longer multiplies the payout. Enchanting books at 30 then recycling cannot print levels.

---

## 2026-08-24 — Bold gold bounty nametags

### Changed
- **Bounties** on nametags are always `&6&l` (gold bold), including amounts under $1,000.

---

## 2026-08-24 — Standing strike tax on Team Points

### Changed
- Team strikes are a **standing board tax**, not a one-time cut. 1st strike = **−10% of earned Team Points at all times**. 2nd = **−20%**. Removing a strike restores that slice immediately.
- Leaderboards, `/team info`, holograms, and scoreboard use the taxed total. Earned points still store in full.
- Teams that already took a one-shot strike cut get that amount restored on load, then the standing tax applies so they are not taxed twice.

---

## 2026-08-24 — Grouped custom enchant lore

### Changed
- Gear CE tooltips list **all names first** (under vanilla enchants), then one blank line, then all `* description` bullets. Existing gear restyles on login.

---

## 2026-08-24 — CE table is a roll again

### Changed
- First CE is no longer guaranteed every click. Blank **gear** is **~75%** at cost 8+ (55% + 20%). Books use the 55% rate with no blank bonus.
- Pity is back to **2 misses** (3rd enchant), not every other click.

---

## 2026-08-24 — Outpost capture chat

### Changed
- Outpost capture broadcasts use the centered `OUTPOST CAPTURED` stack again (killstreak style). Lock time and capture points sit on hover, not extra chat lines.

---

## 2026-08-24 — Staff-only red chat color

### Changed
- **`/chatcolor`** — `&c` (red) is staff-only (`apex.staff` / `apex.admin`). Non-staff never see the dye. Saved red falls back to white in chat. Staff can open the menu without Serpent/APEX.

---

## 2026-08-24 — Silent fishing blacklist

### Changed
- **Fishing** — rod casts in blocked WorldGuard regions (spawn by default) still do nothing. The "You can't fish here" chat line is gone.

---

## 2026-08-24 — Fewer grind emeralds in caches

### Changed
- **Supply caches** — grind emeralds are junk filler, not a cash printer. Envoy/signal junk weight **25 → 10** (about 1 in 6 chests instead of 1 in 3). Locked airdrop Cache no longer always dumps 8–16; **40%** chance of **4–8**. Live `supply.yml` rewrites on `loot-seed` 3.

---

## 2026-08-24 — Fishing sell prices

### Changed
- **Fish sell** — commons $20–42 through legendaries $330–720 (was $12–28 / $220–480). Same loot table; the pond pays closer to a shop session without printing set upgrades.

---

## 2026-08-24 — Lottery typography

### Changed
- **Lottery** global chat matches Outpost: centered `LOTTERY` stack, one sentence for pot pings / countdown / winner / rollover. Chance and ticket split sit on hover. Menu title is `LOTTERY`; buy confirmations use the same ALL-CAPS header.

---

## 2026-08-24 — Fishing captcha GUI

### Changed
- **Fishing check** is a menu now: **Click the (random colour)** wool. Chat codes are gone.
- Closing the menu, taking too long, three wrong colours, or disconnecting mid-check **fishing-bans for 10 minutes**.

---

## 2026-08-24 — NetworkCore punish subscribe

### Fixed
- **Punishments** — Apex can subscribe to NetworkCore's punish bus again. The reflective listener proxy returned null from `equals()`, which crashed subscribe when NetworkCore already had a listener on that channel. Cross-server apply (ban/mute/kick landing on Colosseum) was dead after boot.

---

## 2026-08-24 — Duel pre-pearl kit leak

### Fixed
- **Duels** — a pearl thrown before the match can no longer land after you are given the duel kit and pull you out of the arena. In-flight pearls are cleared on enter, and pearl teleports that land outside the arena are cancelled.

---

## 2026-08-24 — Right-click sell player heads

### Added
- **Player heads** dropped from kills and bounty claims can be **right-clicked** to sell instantly for **$50** each (`economy.head-sell-price`). Held stacks sell in one click. Pet heads are ignored.

---

## 2026-08-24 — Drip capture TP removed

### Changed
- **The Drip** no longer pays **+75 Team Points** on capture. The site is unlocked, so that bonus was a flip farm. Hold ticker stays **+8 TP / 2m**. Capture announce no longer mentions a capture bonus.

---

## 2026-08-24 — /r after a real PM

### Fixed
- **`/r`** — a live private message no longer answers "You have no recent conversation to reply to." Teams had kept a local `/r` that never saw NetworkCore PMs, so reply always looked empty.

---

## 2026-08-24 — Bloodbath / Supply Caches typography

### Changed
- **Bloodbath** global chat matches Outpost: centered `BLOODBATH` stack, one sentence on start/warn, podium on finish with payouts on hover.
- **Supply Caches** (Envoy) start, 3m/1m warnings, all-claimed, and expired use the same centered `SUPPLY CACHES` stack. Per-cache claim lines stay inline.
- **Supply Signal** call/land uses the same centered `SUPPLY SIGNAL` stack.

---

## 2026-08-24 — CE table: get going faster

### Changed
- **Spawn tables were the 14% trap.** 1.8 without 15 bookshelves caps around displayed cost **8**, so every click used the old cheap-slot rate. Flaynt-style "$4k XP, 0 CEs" was that bucket, not a 30-level roll. Full rate now starts at **cost 8+** (55%). 4–7 ≈ 48%. Only 1–3 stay cheap (~38%).
- **Blank gear** — **+20%** first-CE bonus on armor/weapons only (~75% at cost 8+). Books stay on the base rate.
- **Pity** — after **2** misses, the next valid roll is guaranteed.
- **Stamps actually land** — won rolls retry over a few ticks and trust the table slot. A silent miss no longer eats the pity.
- **Mystery books** — level mix is **35 / 50 / 15** (I / II / III). II is the typical first book, not I.
- **Enchanter prices** — **$450 / $1,350 / $2,700**, same as `/shop` mystery books (was $1,200 / $3,500 / $10,000).
- Live `enchants.yml` still on seed 2/3 stock values migrates on load. `/ce editor` can tune blank-gear bonus and pity.

---

## 2026-08-24 — Bloodbath / Supply Caches typography

### Changed
- **Bloodbath** global chat matches Outpost: centered `BLOODBATH` stack, one sentence on start/warn, podium on finish with payouts on hover.
- **Supply Caches** (Envoy) start, 3m/1m warnings, all-claimed, and expired use the same centered `SUPPLY CACHES` stack. Per-cache claim lines stay inline.

---

## 2026-08-23 — Remove rank /tpa

### Removed
- **Rank `/tpa`** — `/tpa`, `/tpaccept`, and `/tpdeny` removed from KitPvP.

---

## 2026-08-23 — Minigame /spawn loot leak

### Fixed
- **FFA / TDM `/spawn`** — NetworkCore could own `/spawn` and teleport you out still wearing the event diamond kit. ApexCore now claims `/spawn` and `/home` (same as `/warp`), routes `/networkcore:spawn`, and always strips the live kit before restoring your stashed PvP gear.

---

## 2026-08-23 — Battle pass editor

### Added
- **`/pass editor`** — in-game admin editor for live `battlepass_rewards.yml` (names, icons, payout commands, test give, reset to S3 default). Also on `/apexcore manage`.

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


## 2026-08-22 — Refund, cooldown admin, tabs (other-dev port)

### Added
- **`/refund`** (`/restore`) — staff death-inventory refund menu (2-day pool). Perms: `core.command.refund` / `apex.staff.refund`.
- **`/cooldownadmin`** (`/cda`, `/cdadmin`) — clear or set pearl, godapple, combat, or generic cooldowns. Perm: `apex.admin.cooldown`. Pearl safety listener stays.
- **`/afkpool setspawn`** — save AFK teleport location; `/afk` still prefers the warp, then falls back to that spawn. Aliases: `pool`, `afkzone`.
- Outpost centers auto-refresh from **WorldGuard** regions on load and when opening `/outpost`.
- Tab completion on alts, coins, pass, AH, clan war, CE list, giveitem, player admin, AFK, bounty, clan, clearlag, coinflip, combatdebug, duel, invsee, kit, nick, pay, pet, setwarp, tags, and warp.

## 2026-08-22 — Battle Pass S3 rehaul

### Changed
- Regenerated all **200** free + premium tiers (`battlepass_rewards.yml`).
- Free stays scarce (cash / XP / webs / common books + Vote–KoTH keys on decades).
- Premium feels like a paid Spring-tier pass: stims, pouches, rare/legendary books, Event/Spring/KoTH keys.
- Set grants are **P4U3** (`setp4u3_*`) — Drip / Arsenal / Shrine / Citadel Pieces — not P5U5.
- Capstones 100 / 200: real **APEX key** + **APEX Weekly** voucher (no monthly).
- Sparse L1 pets (Cheetah 160, Rhino 190). Special Kit + Serpent Weekly vouchers only.
- Java + `scripts/battlepass_reward_logic.mjs` kept in sync. Deploy YAML + `/pass reload`.

## 2026-08-22 — [inv] / [inventory] in chat

### Fixed
- Typing `[inv]` or `[inventory]` in public chat no longer prints as plain text. NetworkCore was sending the line first (Apex-looking format, no showcase tokens). Apex now formats chat before that, and NetworkCore defers whenever ApexCore is on the server — not only when the node id starts with `teams`.
- Team tags are back in public chat between profile level and rank: `[12] [TAG] VIP Name`.

## 2026-08-22 — 247 kits reclaimable this life

### Changed
- Default / rank 247 kits are no longer once-per-life. After respawn (or a dropped starter) you can claim again on the normal **10s** cooldown.

## 2026-08-22 — Stacked Silvermites

### Changed
- Silvermite pit spawns **stacked** mites (nametag `x5`–`x10`) with only **4–8** live entities instead of a swarm. Each lethal hit peels one off the stack; rewards / quests / contest kills stay **1× per peel**. Config: `silvermite.stack-size-*` / `min-entities` / `max-entities`.

## 2026-08-22 — Supply caches are not Legendary

### Changed
- Top supply-cache hologram rarity is **Jackpot**, not Legendary. Prot I/II Supply armor is mid-tier fight loot — Legendary stays on sets and CE books.
- Supply armor names drop the `P1` / `P2` prefix again (**Supply Helmet**, etc.). Existing `P# Supply …` and **Legendary Loot** diamond pieces rename on next login.

## 2026-08-22 — Citadel keys go to the team vault

### Changed
- Citadel keys now drop into the **team vault** (same as outpost keys). Cash / Team Points / Tokens were already team-side. Vault-full leftovers queue as pending. Solo holders still get keys on the player.
- Key count uses the configured 3–4 roll instead of 1-per-player-on-zone (max 4).

## 2026-08-22 — Citadel hologram milestone bar

### Changed
- `%apex_citadel_progress_bar%` now shows hold progress with `::` floor ticks at **3:00 / 7:00 / 12:00** (`[----::-----::------::]`). Gold ticks are locked; purple ticks are still ahead. Contested fill goes red. Idle holos still draw the ticks.
- `%apex_citadel_progress_bar%` / `%apex_citadel_next%` (and the Conquest twins) actually resolve — they were nested under `koth_*` and never matched.

## 2026-08-22 — %apex_prefix% for TAB

### Added
- `%apex_prefix%` (alias `%apex_rank_prefix%`) — Vault/LuckPerms rank prefix after `/rankcolor` overlay. Point TAB tablist/nametag layouts at this instead of `%luckperms_prefix%` so Serpent/APEX rank colors match chat.

## 2026-08-22 — Auto-broadcasts more often

### Changed
- Rotating tips fire every **3 minutes** instead of ~8. All 10 messages still rotate (vote, pass, reports, Discord, NameMC, gambling, AH, silverfish, parkour, mob shop).

## 2026-08-22 — Duel losses do not end killstreaks

### Fixed
- Losing a duel no longer resets KitPvP killstreak or broadcasts "ended X's killstreak". Duel deaths stay sandboxed through the loot/teardown tick.

## 2026-08-22 — Table CE rates

### Fixed
- Level-30 swords were a Poison faucet. Stamp chance was a flat **12%** (so 16 swords ≈ 2 CEs), and Poison is the only Common weapon CE, so the 70/24/6 rarity bias made ~3/4 of those stamps Poison.

### Changed
- Table stamp chance is now the **level 30** rate at **35%** (16–29 ≈ 24%, cheap slots ≈ 14%).
- Rarity bias flattened to 48/36/22. Combat divisor only applies when a book pool mixes combat + utility.
- Sword CE mix is no longer Poison-only: Wither / Combo / Life Leech / Thunderstrike / Plasma actually show up. Live `enchants.yml` still on the old 12% + 70/24/6 stock values migrates on load.

## 2026-08-22 — S3 crate identity

### Fixed
- Set-piece crate previews now say **Arsenal Piece** (etc.), not **Arsenal Chestplate**. The drop was already a random armor slot; only the title lied.

### Changed
- Full S3 retune of Vote / Parkour / Kill / KoTH / Spring / Event / APEX.
- Diamond God + set grants are **P4U3** (`setp4u3_*_random`). No P5U5 faucet.
- Dummy lore-only keys, ranks, pouches, Battle Pass rods, and starters replaced with real `giveitem` / `crate key` / `pet give`.
- Vote: diamond Vote set + Sharp IV/V, real flares/ranks/pouches, Cheetah L1 + Special Kit voucher chase. Iron P5 set cut.
- Kill: chance sum filled, Kill Money Booster + Rhino L1, real pouches/keys. Worth opening again.
- KoTH: less named armor weight; Arsenal–Citadel Pieces; pets L1; +5% blade (no fake +10%).
- Event: one God P4U3 tier; Team Point Booster + L1 pets + Special Kit voucher + Arsenal/Drip Piece.
- Spring (€2.5): God P4U3, pets L1 ~2%, Shrine/Citadel pieces, Serpent Weekly voucher, real APEX key/ranks.
- APEX (€10): Piece titles, `setp4u3_*`, L3 pets, weekly vouchers, real pass/pouch; multi-roll 3–6 stays.

## 2026-08-22 — Colosseum KoTH hologram placeholders

### Added
- `%apex_colosseum_koth_progress_bar%` and `%apex_colosseum_koth_next%` — same hill as the old snow placeholders. `%apex_snow_koth_*%` still works.

## 2026-08-22 — Fishing / Silverfish contest start

### Changed
- Start chat is **FISHING CONTEST** / **SILVERFISH CONTEST**: centered hook (`Head to a lake…`) and `The contest runs for 5 minutes!`, then a lined-up `» 1st Place: $2,500 and 1,000 Team Points` list. Hover still shows 4th and 5th. Screen titles match.

## 2026-08-22 — /ce editor

### Added
- `/ce editor` (also `/ce admin`, `/ce gui`) — live CE console. Tune table stamp chance, rarity bias, enchanter prices, book level mix, per-enchant roll weights, and proc chances/cooldowns. Changes save to `enchants.yml` without a restart. Give books from the same GUI.

### Changed
- Cripple / Web / Explosive / Multi-Catch proc rates are config-driven (no longer hardcoded-only).
- Enchanter table book prices follow live settings.


### Fixed
- Dying in FFA / TDM / LMS / Red Rover then `/spawn` (or `/leave`) while spectating no longer keeps you in spectator. The next-tick "put them in spec" task ignored the leave, so you teleported out still flying through blocks. Spawn now strips spectator + fly, and that delayed task no-ops if you already left.

## 2026-08-22 — Chat color + rank color

### Fixed
- `/chatcolor` works again for Serpent / APEX (the selector was still in ApexCore; only the command registration had been turned off).

### Added
- `/rankcolor` (`/rcolor`, `/rankcolour`) — Serpent / APEX pick the color of their rank **text** inside the brackets (brackets stay gray). Overlay at chat format time; LuckPerms prefixes are not rewritten.

## 2026-08-22 — CE Recycle + enchant menu typography

### Added
- **`/ce recycle`** (also Recycle on the `/ce` menu) — dump leftover named CE books and unopened mystery books for **XP levels added to your bar** on confirm. Rates in `enchanting.recycle`. Gear stays on the Enchant Removal Token. Hybrid table books pay for the CE only; stored vanilla enchants on that book are lost.

### Changed
- `/ce`, Enchanter table shop, `/ce admin`, and the Enchant Removal picker match current Apex GUI type: `GuiTitles` gold titles, `»` lore rows, gray/black chrome.
- Secure CE books stamp `apex_ce_*` NBT and drop strikethrough lore rails. Apply still requires the lore line `Drag & Drop to Apply!`.

## 2026-08-22 — Enchant Removal Token

### Added
- `/giveitem enchant_removal` (aliases `ceremoval`, `disenchant`) — drag onto gear to open a picker and strip one CE or vanilla enchant. Closing without a pick returns the token.

## 2026-08-22 — AFK Pool reward rebalance

### Changed
- AFK Pool interval is **59 minutes** again (`reward-seconds: 3540`). The table had drifted to 60 seconds.
- Weights are no longer flat: pearls / XP / stars / combat webs are the common hits. Rename tokens, Supply Signals, Rare books, and keys are uncommon. Legendary books are the rare pull (~0.5%).
- Vote Key (daily cap 2) and Kill Key (daily cap 1) are back on the table at low weight. Extra key rolls still convert to filler.
- Dropped XP 48/64 stacks and Combat Web x4. Pearls pay **x4** (shop pack). Titan Stimulant lore is Strength I.

### Fixed
- Small Money Pouches from AFK now roll a real cash amount instead of a named ender chest that would not open.
- Titan Stimulant from AFK is the real 3–5s burst item, not a vanilla 3-minute Strength drink.

## 2026-08-22 — [item] / [inv] in chat

### Fixed
- `[item]` and `[inv]` in public chat are click/hover tokens again, even with punctuation, colour codes, or NetworkCore touching the message first. Inventory clicks use `/apexshowcase` (Lunar / NetworkCore were eating `/#showcase`).

## 2026-08-22 — Spawn kit hotbar

### Changed
- Starter / respawn hotbar is now **sword, gapples, bow, rod, then health pots**. Arrows and steak go in the inventory with leftover pots. Kit seed-version 5 rewrites managed loadouts on upgrade.

## 2026-08-22 — Fishing contest start shows payout

### Changed
- Fishing and Silverfish start chat show cash + Team Points on the board so teams can tell if it is worth a slot.


## 2026-08-22 — Retention editor

### Added
- `/retention editor` edits daily and playtime rewards in-game (cash, crate keys, items). `/retention reload` and `/retention reset` reload or restore the built-in tables. Saved to `retention.yml`.

## 2026-08-22 — Team tags in public chat

### Fixed
- Public chat shows the short team tag again (`[APEX]`), matching nametags. It was printing the full team name in that slot. `%apex_clan_tag%` now returns the tag too. New teams seed a tag from their name.

## 2026-08-22 — Reclaim pack editor

### Added
- `/apexcore manage` → Reclaim now edits rank packs in-game: toggle, map-id, bump map-id, per-rank keys (amount ┬▒, Q to remove, crate picker or drop a key). Shift-click a pack (or Give Yourself) grants the keys without claiming.

## 2026-08-22 — Teams jail BAN vs Hub blacklist

### Fixed
- Teams `/ban` / `/acban` no longer publishes a NetworkCore **BAN**, so Velocity stops kicking players from Hub with "banned from this network." Jail stays on Teams: Hub OK → join Teams → mining camp.
- **BLACKLIST** still syncs to NetworkCore and is the only network deny (`proxy-owns-blacklist`).
- Jail credits/labor reduce the local Teams ban again when there is no NetworkCore BAN. `/unban` still revokes leftover network BANs and always saves local jail state.
- `/migratepunishments` skips BAN so it cannot re-plant Hub-blocking network bans.

### Added
- `/punishments` (`/banlist`, `/activelist`) — staff GUI of **network** blacklists/mutes (NetworkCore) plus this server's Teams jail BANs. Optional filter: `BAN`, `MUTE`, `BLACKLIST`. Console prints the list.

## 2026-08-22 — Outpost menu typography

### Changed
- `/outpost` menu matches current Apex GUI type: `&6&lOUTPOSTS` title, `»` rows, gray/black chrome (no S1 stars or gold frame). Taglines cover Drip / Shrine correctly; capture guide no longer mentions config.yml.

## 2026-08-22 — Warrior reclaim

### Added
- **Warrior** can `/reclaim` once per map. Pack is **2 Vote** keys (below Vanguard's 3 Vote + 1 Event). Highest qualifying pack still wins.

## 2026-08-22 — Duels do not change KitPvP stats

### Fixed
- Duel kills no longer count as KitPvP kills/deaths, streak, assists, clan K/D, bounty claims, or StatTrak. The fight still records duel W/L and win XP.

## 2026-08-22 — OITC respawn is faster

### Changed
- OITC auto-respawn is **0.4s** (`events.oitc.respawn-delay-ticks: 8`) instead of the 2s global death delay. Death pose still flashes; kit/teleport follows on the next tick.

## 2026-08-22 — Leave minigame spectate after death

### Added
- After you die in a minigame you get **[Leave]** / **[Stay]** in chat, a title, and an action bar (`/leave` or `/spawn`). Click **Leave**, type `/leave`, `/event leave`, or `/spawn` (instant, no 5s warmup). `/event spectate leave` also works if you were only watching.
- `/leave` (aliases `/unspec`, `/unspectate`) also drops duel and tournament spectate.

### Changed
- Sumo lobby command lock no longer blocks `/spawn` or `/leave`, so eliminated players can actually exit.

## 2026-08-22 — Playtime filler milestones

### Changed
- `/playtime` now has **18** steps (was 11). New in-between claims at **2h / 4h / 8h / 18h / 4d / 6d / 12d** with usable filler: Speed II, gaps, pearls, pots, combat webs, Strength I (3:00). Original 11 rewards and keys are unchanged.
- Track cash is **~$27.8k** over 14d (was ~$24.4k). Fillers are modest cash + consumables; still no Apex key from playtime.
- Claim ids are milestone time (`pt_3600`) so inserting fillers does not remap existing claims. GUI is three rows of six.

## 2026-08-22 — Supply / Locked Drop chat typography

### Changed
- Supply Caches (envoy start, warnings, all-claimed, expired), Supply Signal (called / landed), and Locked Drop (inbound, land, unseal, claim, fade) use the same centered stack as killstreaks. Per-cache claim lines stay inline.

## 2026-08-22 — Outpost / Hardpoint chat typography

### Changed
- Outpost Captured, Neutralized, Contested, Dominance, and max-hold warnings use the same centered stack as killstreaks (ALL-CAPS header + one sentence; lock / reason on hover).
- Hardpoint start, zone rotate, secured, force-end, and results match that stack; placement rewards sit on hover. Action bars and personal payout lines are unchanged.

## 2026-08-22 — Team roster 8 → 16

### Changed
- Teams start at **8** members (was 6). Expanded Roster I is **12**, II is **16**.
- Roster nodes are cheap: **25** / **50** tokens (was 125 / 325). Existing teams bump on next load.

## 2026-08-22 — AFK Pool keys + 59m payout

### Changed
- AFK Pool pays **exactly 1** weighted reward every **59 minutes** (`reward-seconds: 3540`). The old "chance each minute" miss roll is gone.
- Vote / Kill (and other) crate keys can sit on the AFK table as **virtual** grants (`crate-key` entries, `/afkpool addkey`, or dropping a key into `/afkpool edit`).
- Daily AFK key caps default to **2 Vote + 1 Kill** per account; extra key rolls become filler instead.

## 2026-08-22 — Trivia multiple choice

### Added
- Most trivia is now **A B C D**: general knowledge (capitals, planets, animals) plus some Minecraft / KitPvP. Type the letter or the word. Old short-answer trivia still rolls sometimes.

## 2026-08-22 — Vanilla melee (armor-bypass fix)

### Fixed
- Melee is **vanilla 1.8** again — removed the global `pvp-melee-damage-multiplier` (1.28) that inflated BASE and, on CarbonSpigot, leaked past armor/Protection as true damage (11 HP one-shots).
- Custom percent bonuses (blade / set / outpost / prestige) and Plasma/Combo flats now scale **all** damage modifiers via `DamageUtil`, so nothing lands as true damage.
- Stimulant bursts (Rage Serum, Titan, Apex Stim) and KoTH crate Strength potions are **Strength I** only. Removed the unused Str II "normalize" path.

### Changed
- `/combatdebug` prints post-armor `final` damage (hearts through Prot), not only pre-armor BASE.

## 2026-08-22 — FFA / TDM kit sustain

### Changed
- FFA and TDM kits are **Prot II Unbreaking II** diamond (Feather Falling II on boots), **16 gapples**, **6 splash Health II**, and extra Speed / arrows. Sword stays unsharpened so fights last longer instead of hitting harder.

## 2026-08-22 — Live chat games

### Added
- Chat games can ask **who is #1–#3 Top Team** (name or tag), **what day/month it is** (Berlin time), **who is #1–#3 kills**, the current **Target**, or the highest live killstreak.

## 2026-08-22 — Live config reload

### Added
- **`/apexcore reload`** (alias **`/apex reload`**) re-reads `config.yml` from disk. Nobody is kicked. MobCoin chances, economy numbers, broadcasts, scoreboard, chat filter, portals, hardpoint, and boss modules pick up the new values. Mongo / Discord bind / worlds still need a restart.

## 2026-08-22 — More chat games

### Added
- Chat game rotation: **Fill**, **Decode**, **Sequence**, **Colors**, and **Count** (answers still aren't the chat line — Lunar paste doesn't win).

## 2026-08-22 — Supply diamond Prot mix

### Changed
- Supply cache diamond pieces are **80% Prot I / 20% Prot II** (Unbreaking matches). No P3+.

## 2026-08-22 — /keys

### Added
- `/keys` shows your crate key balances (same list as `/crate keys`). Header is **MY KEYS**; staff can still `/keys <player>`.

## 2026-08-22 — Crate set pieces and pet skulls

### Fixed
- Apex / KoTH / Spring `set_<family>_random` crate rewards now grant a **random armor piece** (helm, chest, legs, or boots) from that set family instead of always a chestplate.
- Crate pet heads keep their baked skins in preview, roll GUI, and 3D Apex opens (1.8 lore rewrite was stripping the skull GameProfile into Steve; player heads now sit on the armor-stand helmet).

## 2026-08-22 — Crate holograms after restart

### Fixed
- Crate holograms come back after a reboot. The chest still opened because crate locations load immediately; holograms were spawned too early (DecentHolograms not ready yet, and spawn crates sit outside loaded chunks).

## 2026-08-22 — NetworkCore owns /punish

### Changed
- Staff `/punish` / `/ban` / `/mute` is the Apex ladder GUI, but it now lives **on NetworkCore** so every server uses the same menu. Teams still jails banned players and `/acban` still runs here.

## 2026-08-22 — Parkour 3 keys / day

### Changed
- Daily parkour pays up to **3 Parkour keys** per 24 hours (was 1). Extra finishes after that stay for practice and no longer boot you to spawn.
- Claim times now save on the player profile (the old lock was session-only).
- The 3-key cap is **IP-locked**. Alts on the same connection share the same 3 keys (`parkour.ip-lock`).

## 2026-08-22 — Outpost max hold

### Changed
- **Arsenal, Mint, Forge, and Shrine** auto-neutralize after **60 minutes** of control, even if camped. **Drip** stays **45 minutes**. The timer now ticks while the plate is occupied (it used to only run on empty Drip). Spawn holograms and `/outpost` show time remaining.

## 2026-08-22 — Table enchant CEs

### Fixed
- Vanilla table CE bless no longer wipes Sharpness / Protection / etc. The table result keeps its vanilla enchants and the CE.
- CE level now scales with table cost. A level-30 pull never rolls CE I when that enchant can go to II+.
- Book CEs were being wiped: 1.8 replaces the table slot with a fresh enchanted book after the event. CE now stamps next tick onto the final book (table slot, cursor, or inventory).

### Added
- Enchanting a blank book at a vanilla table can also roll a CE onto that book (same chance as gear). The book keeps its stored vanilla enchants and can be anvil-merged or drag-dropped onto matching gear. CE type follows the vanilla family (Sharpness → weapon, Protection → armor, etc.).

## 2026-08-22 — Rank perks menu

### Added
- `/ranks` (`/perks`, `/rank`) lists each rank's commands and features. Your row shows live vaults, shop off, free `/fix`, and extra commands. Also in `/help`.

## 2026-08-22 — Team Challenge points

### Added
- Weekly Team Challenges can pay **Team Points** (Top Team score) as well as tokens. KoTH wins, Hardpoint wins, and outpost captures are in the pool; harder kill goals also pay a few points. Fishing and online-muster stay token-only. Each week offers at least one points challenge.

## 2026-08-22 — Team Top heads

### Fixed
- `/team top` skulls bake the leader skin into the item (same Steve bug as pets: `setOwner` was async and the GUI cloned it too early). Podium NPCs reuse that texture.

## 2026-08-22 — Events need 6 online

### Changed
- Auto supply drops, locked airdrops, minigames, contests, KoTH, Hardpoint, bosses, KoTL, and chat games wait until **6 players** are online (`events.auto-start.min-online`). A quiet server of 2–4 cannot farm them. Staff force-starts still work.

## 2026-08-22 — Auto-broadcasts back

### Fixed
- Rotating server tips (`autobroadcast` in `config.yml`) start again. They were left unwired after a task-loop refactor.

## 2026-08-22 — Fishing blacklist spawn

### Changed
- Fishing still works in any water, except WorldGuard regions in `fishing.blocked-regions` (defaults to `spawn`). Add more ids there to keep extra zones rod-free.

## 2026-08-22 — Team help matches friends

### Changed
- `/team` help is a flat `/friends`-style list: `TEAM » Help Menu`, then clickable `/team create » Start a team.` rows. No category headers.

## 2026-08-22 — No set/weapon upgrades

### Changed
- `/upgrade` and `/setupgrade` are retired. Sets and weapons cannot be upgraded. Pets still use `/pet upgrade`. Existing leveled pieces keep their bonus.

## 2026-08-22 — Custom enchant lore

### Changed
- Custom enchant tooltips on gear are now **name, blank line, then `* description`** instead of italic wrap under the name. Books use the same bullet lines. Existing gear restyles on login.

## 2026-08-22 — Pet heads + Web floor

### Fixed
- Pet items bake the skull skin into the item (Lion account was gone; `setOwner` plus NBT clone was showing Steve). Existing pets refresh on login.

### Changed
- **Web** CE places a **1-block-high** cobweb floor: **3x3** (I) / **4x4** (II) / **5x5** (III). No head-height webs.

## 2026-08-22 — Enchant list how-to

### Changed
- `/enchants` **How to Get Books** now says CEs roll onto gear at Enchanting Tables, with `/shop` as the last-resort book buy.

## 2026-08-22 — Weekly sprint hologram

### Changed
- Spawn team board is the **weekly sprint** (Monday $110 / $40), not the S2 season prize list. Live names, weekly points, week number, and payout countdown. Season #1 sits on a footer with map-end date. Paste `docs/holograms/teams-sprint.yml` into DecentHolograms.

### Added
- Placeholders: `%apex_top_weekly_clan_name_N%` / `%apex_top_weekly_clan_value_N%`, `%apex_sprint_week%`, `%apex_sprint_reset%`, `%apex_clan_weekly%`.

## 2026-08-22 — Chat game Backwards

### Changed
- Chat games drop **Type Race** (Lunar can click the line and paste it). Replacement is **Backwards**: type the KitPvP word reversed.

## 2026-08-22 — Minigame join CTA

### Changed
- Minigame host and countdown chat no longer say to type `/event join`. Click **Click here to participate** (still requires spawn).

## 2026-08-22 — Shop last-resort custom enchants

### Added
- Enchant shop now sells **named Common/Rare CE books (I)** so you can buy the one you need: Poison, Cripple, AutoSpeed, JumpBoost ($2,500) and Wither, Web, Blaze, Repulse ($6,500).
- **Mystery books** are the last-resort lottery: Common $1,500 / Rare $4,000 / Legendary $12,000. Purchase reveals a random CE of that tier. Named Legendaries stay off the list — table rolls or a Legendary mystery book.

## 2026-08-22 — Crate hologram key count

### Changed
- Crate holograms show your virtual key balance (`You have 2 keys` / `1 key`). Each player sees their own count.

## 2026-08-22 — Fishing works anywhere

### Fixed
- Fishing is no longer locked to a WorldGuard region (`fishing.region` / `arena`). Cast in any water.
- WorldGuard `use deny` (spawn) no longer eats rod casts, which looked like fishing was broken even in the pond.
- Lure wait-time NMS override is off — that write hit the wrong 1.8 hook field and stalled bites.

## 2026-08-22 — Silverfish MobCoins

### Changed
- Silvermite kills can drop MobCoins again: **15%** chance for 1 coin (then the global 0.5x earn scale). Daily cap still applies. Team Points on baseline pit kills stay **0**.

## 2026-08-21 — Weekly quest Team Points

### Changed
- Weekly **2,000 Team Points** only on contested events: KoTH, Hardpoint, join events, and world bosses. Kill / damage / silvermite / crate / vote weeklies no longer roll, and leftover ones no longer pay Top Team (alts).

## 2026-08-21 — Apex punish is network-wide

### Changed
- `/punish` / `/ban` / `/mute` on Teams is Apex again (ladders, jail, the real GUI). NetworkCore no longer steals those commands on Apex servers.
- Apex punishments still sync across the network (other game servers, mutes, Velocity blacklist). NetworkCore is only the bus, not the staff menu.


### Fixed
- Public chat on Teams now honors NetworkCore `/chatlock`, `/slowchat`, `/clearchat`, and anti-swear. Apex still formats the line; lock/slow were being skipped because NetworkCore deferred the whole chat pipeline.
- Staff `/chat lock|unlock|clear|slow` and the staff-mode chat book talk to NetworkCore again (those commands had been unregistered).

## 2026-08-21 — Anvil combine result

### Fixed
- Anvils show a result again for vanilla combines (Infinity I bow + Punch II bow, books onto gear, etc.). The 1.8 client was hiding slot 2 because the cost packet never went out. Renaming with one item in the anvil also works again.

## 2026-08-21 — Hidden item lore tags

### Changed
- Crate / supply / voucher items no longer show internal tags (`apex_lucky`, `Crate Info / From:`, `SpecialPotion:...`, `SecureTxID`, etc.). The same data lives on NBT, so lucky pulls, vouchers, and potions still work. Existing items clean up on next login.

## 2026-08-21 — Supply cache hologram + loot

### Changed
- Supply cache holograms sit higher above the chest (item icon no longer clips the lid).
- Envoy / signal loot pulled back: 4–6 rolls (was 7–12), fewer legendaries, diamond capped at Prot II, no KoTH keys, Kill keys jackpot-only. Live `supply.yml` rewrites on `loot-seed` 2.


## 2026-08-21 — Item names (no P2/P3 codes)

### Changed
- Supply cache armor is **Supply Helmet / Chestplate / …**, not `P2 HELMET`. Bows are **Supply Bow**.
- Event / admin diamond pieces drop as **Diamond Helmet** (etc.), not `P4U3` / `P5U5`.
- Crate pieces use full names (Parkour Chestplate, KoTH Helmet, God Leggings). Relic chestplate dropped the P4 prefix.

## 2026-08-21 — Unrepairable tag scope

### Fixed
- Set armor and synergy weapons no longer spawn with **Unrepairable**. That sink is only for disposable supply-cache swords. Existing legendary pieces lose the tag on next login (`/fix` and anvils work again).

## 2026-08-21 — Minigame host + Spleef win copy

### Changed
- Spleef win chat now matches Block Party: **★ SPLEEF WINNER ★** then the player name, instead of a mashed `{name} WINS SPLEEF!` headline.
- Minigame host announce teases the payout in chat (`Winner takes Event Keys, MobCoins & Team Points`). Hover still has the exact amounts, plus a bonus-loot hint when that roll is enabled.

## 2026-08-21 — Spawn kit hotbar

### Changed
- Starter / respawn kits no longer leave an empty pearl hole in the hotbar. Order is sword, rod, gapples, steak, bow, arrows, speed, heals — leftover pots sit in a block on the first inventory row. Kit seed-version 4 rewrites managed loadouts on upgrade.

## 2026-08-21 — Apex crate 3-6 prizes

### Fixed
- Apex keys were hardcoded to **2-3** prizes (comment said 4-6). They pay **3-6** again.
- Count is now `rewards-min` / `rewards-max` on the crate in `crates.yml`. After this plugin is on the server, change those numbers and run `/crate reload` — no full restart.

## 2026-08-21 — Kit claim keeps inventory

### Fixed
- Claiming a kit (`/kit` or the kit menu) now **adds** the loadout to your inventory instead of wiping it. Overflow drops at your feet. Empty armor slots still get filled; worn armor is not replaced. Respawn / first-login kits still restore a fresh loadout.

## 2026-08-21 — Supply cache spawn

### Fixed
- `/envoy start` actually drops caches. The Y20 ceiling skipped warzone ground (map sits well above that); it now follows the `arena_envoy` region height (`max-spawn-y: 0`). The command reports the real failure (missing region, no ground) instead of always saying it started.
- Region lookup searches every world, not only `worlds.get(0)`. `/envoy setregion` prints ground-spot count so a bad cuboid is obvious.

## 2026-08-21 — Crate preview enchants

### Fixed
- Crate preview now lists vanilla enchants on named gear (God Helm, Parkour armor, bows, etc.). Rare glow no longer hides or overwrites Protection / Unbreaking.

## 2026-08-21 — KoTH editor names

### Added
- `/koth editor` **Rename events** — set player-facing names for Snow, End, Dinosaur, Conquest, and Citadel (chat prompt, `&` colors). Live events keep the name they started with until the next start.

## 2026-08-21 — Hardpoint editor

### Added
- `/hardpoint editor` (alias `setup`) — in-game hub for zones, timings, start/stop, daily times, and payouts. `/hardpoint rewards` and `/hardpoint schedule` open those screens directly.

## 2026-08-21 — Set / sword upgrade costs

### Changed
- Set piece upgrades are **$13,500 (L2)** / **$16,500 (L3)** per piece (was $45k / $55k). Full L2 set is $54k; L2+L3 is $120k.
- Sword forge is **$12,000 per +1%** (was $35k). Cap stays +5%.

## 2026-08-21 — Activity vanilla XP drip

### Added
- Small Minecraft (green bar) XP on outpost capture, KoTH win, Hardpoint places, minigame/event wins, chat-game wins, and votes. Tunable under `vanilla-xp.*` — `/shop` bottles stay the rich bailout.

## 2026-08-21 — Kill chat typography

### Changed
- Killer gets a personal gold-arrow line: `» You killed Name and received $X.` (config: `economy.kill-message`).
- Public kill feed stays the classic `&6&l»` style (not `KILL »` channel tags). Killer skips the duplicate third-person line.
- Streak milestones use the centered event stack (`25 KILLSTREAK` + name), with reward details on hover. Streak ends / assists stay on the gold `»` line.
- StatTrak kill lines no longer append `(%kills% Kills)` at the end (inline `#%kills%` lines kept).

## 2026-08-21 — Kill Team Points retune

### Changed
- Eligible PvP kills now award **+5 Team Points** (was +1). Death tax softened to **-3** (was -5) so aggression nets positive Top Team. Still gated by KillFarmGuard; Tokens stay off per-kill. Tunable via `clan-points.pvp-kill` / `clan-points.pvp-death`.

## 2026-08-21 — Scoreboard footer left-aligned

### Changed
- Sidebar footer (`play.theapex.gg`) is left-aligned like the other lines instead of padded center.

## 2026-08-21 — Combat Tag command holes

### Changed
- Combat Tag now blocks `/trash` and aliases of already-blocked commands (`/1v1`, `/duels`, `/mg`, `/minigame`, `/hp`, `/warboss`, `/outposts`, …).
- Namespaced forms like `/apexcore:spawn` no longer bypass the combat command list.
- `/fix` and `/repair` were already blocked (no change).

## 2026-08-21 — Event payout leftovers (S3)

### Changed
- Hardpoint ladder now mirrors daily KoTH: **$2,500 / $1,200 / $600** (2nd used to equal 1st at $2,500). MVP is **$1,500** (was $3,000 — it out-earned the win).
- Conquest (admin-run only, off the S3 calendar) pays like Citadel: **$8,000 / $4,000 / $2,000**, 2000/800/400 Team Points, 3-4/2/1 Conquest keys. The old $20,000 / 5,000 CP jackpot is gone from config and from the code fallback tables.
- Legacy `economy.koth-win-payout` synced to the live Snow #1 payout ($2,500, was $6,500). Dead keys removed: `economy.hardpoint-win-payout`, `set-upgrades.level2/level3` (the GUI reads `set-upgrades.costs.*`).
- `/reclaim` is now **per-rank**: Vanguard / Serpent / Apex each have their own key pack (highest qualifying pack wins). Replaces the broken flat `TEST-KEY` / single-pack setup.

## 2026-08-21 — Locked Drop rarity + team payout

### Changed
- Locked Drop now uses **real-world** `HH:mm` (`Europe/Berlin`), not Minecraft day ticks. It was repeating every ~20 minutes; default slots are **20:15** and **22:45** (two peak drops a day).
- Chat is quieter and more exclusive: one inbound stack, land line, unseal line, claim block. Inbound/15s spam is gone.
- Claimer's team gets **+75 Team Points** (was 25) and **+15 Tokens** (`team-tokens.rewards.locked-airdrop`). Solo claimers still get the loot only.
- Copy is **Locked Drop** / `DROP »` so it reads as a rare sealed crate, not another Supply Cache wave.

## 2026-08-21 — Daily + playtime S3 retune

### Changed
- `/daily` week is **$4,450** (was $2,450). Day 1 is **$200** so it beats a vote ($125); Day 7 is **$1,500** + Kill key + Rare Mystery Book.
- Every daily day now has an item (pots / gaps / XP / Titan Stim / pearls / Rare book). Same key cadence: Vote on 1/3/5, Kill on 7. No god apples on the login track.
- `/playtime` cash is **~$24.4k** over 14d playtime (was ~$16k). 3d Vote key and 10d Apex Stim are back. 5d book is Rare. 14d is Event key + 2 god apples (still no Apex key).
- Playtime 6h is 8 golden apples (was 1). Empty 2d item slot filled with pearls + gaps.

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
- Mojibake in `/tags` menu messages and lore dividers (`├é»` / corrupted box lines).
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
