# Season 3 Release — QA Test List

Use on **staging Teams realm** before production. Tick boxes in order; note failures with repro steps.

**Build:** ApexCore Teams (2026-08-20) + NetworkCore hub/lobby fix  
**Est. time:** ~2–3h full pass · ~45m smoke

---

## 0. Pre-deploy

- [ ] ApexCore JAR builds clean (`mvn compile`)
- [ ] NetworkCore CORE + Velocity JARs built and staged
- [ ] `config.yml` diff reviewed on live server (KoTH schedule, outposts, hardpoint, bloodbath, locked-airdrop)
- [ ] Mongo connected on boot (`Successfully connected to MongoDB`)
- [ ] No startup errors for Bloodbath / LockedAirdrop / Tpa command registration
- [ ] `/core reload` or full restart plan agreed (prefer restart for S3)

---

## 1. Network & commands

- [ ] `/hub` from Teams → connects to hub (not stuck on “Sending you to …”)
- [ ] `/lobby` same as `/hub`
- [ ] `/spawn` teleports to **warzone spawn** (does **not** act as network hub)
- [ ] `/send <player> hub` still works (staff)
- [ ] Combat blocks `/hub`, `/lobby`, `/spawn`, `/tpa` with clear message

---

## 2. Rank `/tpa`

- [ ] Non-rank: denied with rank message
- [ ] `/tpa <player>` sends request; target sees prompt
- [ ] `/tpaccept` starts **10s** stand-still warmup; completes if no move/damage
- [ ] Move or damage during warmup → cancelled
- [ ] Combat during request or warmup → cancelled
- [ ] `/tpdeny` clears pending request
- [ ] Request expires after ~60s
- [ ] No `/tpahere` command exists

---

## 3. KoTH (Snow / End / Dino)

- [ ] **Sat-only** schedule — hills do not auto-start Mon–Fri
- [ ] Start announce: `KOTH » Now Live` with Objective, Capture time, Location, **Coordinates**, Rewards
- [ ] Title subtitle shows coordinates when enabled
- [ ] Capture pays **#1** rewards; **#2 / #3** get configured payouts + tokens
- [ ] End: **Standings** block (not “Placements” / “pts” abbreviations)
- [ ] Punch / KB enchants **do not** add velocity on cap region
- [ ] `/koth` hub + setup GUI show **Coordinates** label

---

## 4. Citadel & Conquest

- [ ] Weekend Citadel start: full rules block (Hold time, Milestones, Contested, Max duration, Rewards)
- [ ] Milestone floors apply; contested pauses timer
- [ ] Leave-floor snap + bleed after grace
- [ ] 90m hard cap ends event
- [ ] End: **Standings** + **Team Points** in reward lines
- [ ] Conquest (admin start): zones, death penalty, instant-win points in start copy
- [ ] Cap regions: no KB velocity punch

---

## 5. Hardpoint

- [ ] Upcoming warn: `Starting in X minutes` + rotation + first-place preview
- [ ] Live: Objective, Rotation, Scoring, First place, Most valuable player
- [ ] **#1** clan receives **$2,500 + 400 TP** (+ keys/tokens per config)
- [ ] MVP solo payout separate
- [ ] End: `HARDPOINT » Complete` with **points** (not “pts”)
- [ ] Action bars use `HARDPOINT »` + `·` (`Grass · Contested · Rotates 0:38`)
- [ ] `/hardpoint` live snapshot / `status` / `info` / help use `·` (no `|` in chat)

---

## 6. Target & Bloodbath

- [ ] Target start: marked player, objective, time limit, bounty ($ + **Team Points**)
- [ ] Target survive → **150 TP + tokens** + `TARGET » Complete` block
- [ ] Bounty claim → killer gets bounty + **150 TP + tokens**
- [ ] Target disconnect / safezone → cancel, no payout
- [ ] 1m warn: structured announce
- [ ] Bloodbath alternates with Target (not both at once)
- [ ] Bloodbath 10m: top 3 damage **Standings** + payouts (cash / TP / tokens)
- [ ] Bloodbath 1m warn fires

---

## 7. Supply & locked airdrop

- [ ] Envoy drop: `SUPPLY » Incoming` with cache count + duration
- [ ] 3m / 1m warns; end announce when caches remain
- [ ] Supply signal: **Coordinates** + “Drops in X seconds” on call-in; landed message full coords
- [ ] Locked airdrop: **90s** announce with coords before drop
- [ ] Announce names the loot preset (Combat / Plate / Brews / Cache / Apex)
- [ ] Two drops in a row use different presets
- [ ] **5m** global lock after land; holograms show preset name
- [ ] Despawn after configured lifetime

---

## 8. Outposts

- [ ] Capture each outpost (Arsenal, Forge, Shrine, Mint, Drip) — rewards match S3 config
- [ ] **Drip**: +75 TP on cap; team ticker +8 TP / 2m while held
- [ ] Drip neutral warn ~2m before idle neutralize
- [ ] Forge / Shrine / Mint interval rewards fire
- [ ] Outpost GUI shows **Coordinates**
- [ ] Cap region: no KB velocity

---

## 9. Fishing & MobShop

- [ ] Rare / super-rare / legendary fish grant **guaranteed TP** (amounts per tier)
- [ ] Weekly challenge **FISH_CATCHES** increments on catch
- [ ] Weekly challenge **RARE_FISH** increments on rare+ catch
- [ ] MobShop sells diamond (unenchanted), Prot/Unb books, XP
- [ ] MobShop does **not** sell finished P3+ gear or synergy weapons
- [ ] MobShop GUI lore uses typography helpers

---

## 10. Pets & consumables

- [ ] Pet activation CDs feel retuned (spot-check 2–3 pets)
- [ ] Lion: activate/give blocked with Season 3 retire message
- [ ] `/giveitem kill_money_booster` → item usable; kill-money boost lasts **10m** (`kill-money-booster.item-seconds`)
- [ ] Booster stacks or replaces per design (document actual behaviour)

---

## 11. Teams, tokens & data

- [ ] KoTH / Hardpoint / Target / outpost / boss wins grant **Team Tokens** where configured
- [ ] Team Points (CP) still non-spendable; upgrades spend **Tokens**
- [ ] Point history: old entries **not** deleted after admin CP edit
- [ ] `/team admin inspect` — history shows current CP, count, net from history
- [ ] Team vault: deposit item → restart → item still in vault
- [ ] Force-kick **leader** blocked; co-leader kick works after leadership transfer
- [ ] Clan Top podium NPC shows `#N - TeamName`
- [ ] Leaderboard / Stats / Clan Top GUI lore readable (no broken Unicode boxes)

---

## 12. Typography smoke (chat)

Spot-check one message each — should use `»` channel, `·` metadata, full words:

- [ ] KoTH live + captured
- [ ] Hardpoint live + complete
- [ ] Target live + complete
- [ ] Bloodbath live + complete
- [ ] Supply incoming + signal
- [ ] No `Coords`, `Caps`, `Win at`, or `Pts` in player-facing event copy

---

## 13. Regression (quick)

- [ ] `/kit` iron on first-login / daily; diamond only on weekly (max P2U2)
- [ ] Combat tag + combat-log death still works
- [ ] Duels / tournament lobby command blocks still work
- [ ] Boss events: contested eligibility, placements, no pay on `/boss stop`
- [ ] Vote party / weekend boost hooks still fire (if active on staging)

---

## 14. Sign-off

| Area | Tester | Pass / Fail | Notes |
|------|--------|-------------|-------|
| Network + TPA | | | |
| Warzone events | | | |
| Outposts + fishing | | | |
| Teams / Mongo | | | |
| Typography | | | |

**Release gate:** all **P0** (sections 0–1, 3–7, 11 vault/history) pass on staging before prod push.
