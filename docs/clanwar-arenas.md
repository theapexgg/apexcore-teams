# Team War arenas — staff setup

Separate from Ranked Team Wager pads. Config lives under `clanwar.arenas` in `config.yml`.

## Pads

1. Stand at side A spawn: `/cw setspawn mesa a`
2. Side B: `/cw setspawn mesa b`
3. Spec pad: `/cw setspawn mesa spec`
4. Optional WorldGuard fence: stand in the region → `/cw setarena mesa` (or `/cw setarena mesa region_id`)
5. Repeat for a second arena (semis in parallel) and optional finals pad.
6. Check: `/cw arenainfo`

## Season night

1. `/cw open 5 Season_Name $100_PayPal_+_500_Pts` (or `10` for 10v10)
2. Set kit: `/cw kit own_items` or `/cw kit gapple` (any Kit Editor / duel kit id). Panel tile cycles.
3. Teams `/cw register <tag>` — need at least `teamSize` members.
4. `/cw seed`
5. Leaders: `/cw ready` or `/cw ready p1 p2 ...` (exactly `teamSize` online)
6. Start: panel **Match** tile, or `/cw start tagA tagB`
7. Wipe / timer auto-advances. Staff override: `/cw win winner loser`. Cancel: `/cw cancel [a] [b]`

## Notes

- Match length: `clanwar.match-seconds` (default 540). Reconnect: `clanwar.reconnect-seconds` (30).
- Parallel matches need one free ready arena each.
- Pause / forfeit / end cancels live fights (no Team Points on cancel).
