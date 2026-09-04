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
- [ ] No startup errors for Bloodbath / LockedAirdrop command registration
- [ ] `/core reload` or full restart plan agreed (prefer restart for S3)

---

## 1. Network & commands

- [ ] `/hub` from Teams → connects to hub (not stuck on “Sending you to …”)
- [ ] `/lobby` same as `/hub`
- [ ] `/spawn` teleports to **warzone spawn** (does **not** act as network hub)
- [ ] `/send <player> hub` still works (staff)
- [ ] Combat blocks `/hub`, `/lobby`, `/spawn` with clear message

---

## 2. KoTH (Snow / End / Dino)

- [ ] **Daily + NA overnight** schedule — hills auto-start through EU peak and Berlin overnight (NA evening); live `config.yml` merged and restarted
- [ ] Start announce: centered `KOTH` / `{hill} is now live.` Capture time, coordinates, rewards on hover
- [ ] Title subtitle shows coordinates when enabled
- [ ] Capture pays **#1** rewards; **#2 / #3** get configured payouts + tokens
- [ ] Capture: centered `KOTH CAPTURED` / `{team} has captured {hill}.` Standings and rewards on hover
- [ ] Punch / KB enchants **do not** add velocity on cap region
- [ ] `/koth` hub + setup GUI show **Coordinates** label

---

## 4. Citadel

- [ ] Weekend Citadel start: centered `CITADEL` / `{name} is now active.` Rules and rewards on hover
- [ ] Milestone floors apply; contested pauses timer
- [ ] Leave-floor snap + bleed after grace
- [ ] 90m hard cap ends event
- [ ] End: centered `CITADEL CAPTURED` / `{team} has captured the Citadel.` Standings + Team Points on hover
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
- [ ] Loot comes from `/airdrop edit` (config `locked-airdrop.loot`), not supply.yml presets
- [ ] `/airdrop schedule` lists/edits daily times; next drop matches timezone
- [ ] Empty editor table falls back to envoy jackpot
- [ ] Seal after land uses `lock-seconds` (default 45s); hologram says Locked Drop
- [ ] Despawn after configured lifetime

---

## 8. Outposts

- [ ] Capture each outpost (Arsenal, Forge, Shrine, Mint) — rewards match S3 config
- [ ] **Clash**: 90s consecutive hold on `outpost_drip`; chat/holo say Clash, never The Drip
- [ ] After an outpost take, winning-team players on the plate cannot contest other sites for 10m (defend owned still works)
- [ ] Arsenal +5% dmg and Shrine DR only on live capture points
- [ ] Arsenal loot: mix plate + one util (loot-seed 1)
- [ ] Hill Team Points scale by teammates on the objective ≥5s (1=50%, 2=75%, 3+=100%)
- [ ] Weekly $ only from contested sources (hills / Clash / events / bosses), not outpost tickers or votes
- [ ] Forge / Shrine / Mint interval rewards fire
- [ ] Outpost GUI shows **Coordinates**
- [ ] Cap region: no KB velocity

---

## 9. Fishing & MobShop

- [ ] Rare / super-rare / legendary fish grant **guaranteed TP** (amounts per tier)
- [ ] Weekly challenge **FISH_CATCHES** increments on catch
- [ ] Weekly challenge **RARE_FISH** increments on rare+ catch
- [ ] MobShop Armor sells finished **P3U3** plus Prot III/IV / Unb III books and XP
- [ ] MobShop does **not** sell finished P4U3 / P5 / named sets or synergy weapons
- [ ] MobShop Weapons sells Sharp III sword + Sharp V / Power IV / CE books (no clean diamond junk)
- [ ] MobShop Util always shows heals x8, pearls x4, Web Field (not rotation-only)
- [ ] Gods are **`/shop` only** (not MobShop)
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

- [ ] First-login: diamond P2 U1 (one-time, Starter-tagged); `/kit` 247 iron; daily/weekly diamond (weekly/special max P3U2); P4+ not from kits
- [ ] Combat tag + combat-log death still works
- [ ] Duels / tournament lobby command blocks still work
- [ ] Boss events: contested eligibility, placements, no pay on `/boss stop`
- [ ] Vote party / weekend boost hooks still fire (if active on staging)

---

## 14. Sign-off

| Area | Tester | Pass / Fail | Notes |
|------|--------|-------------|-------|
| Network | | | |
| Warzone events | | | |
| Outposts + fishing | | | |
| Teams / Mongo | | | |
| Typography | | | |

**Release gate:** all **P0** (sections 0–1, 3–7, 11 vault/history) pass on staging before prod push.
