# Economy, Progression & Kit Ladder Report

**Date:** 2026-08-10  
**Server:** CarbonSpigot 1.8.9 / Spigot 1.8.8 API / Java 8  
**Season:** 3 (map end 2026-09-21)

---

## 1. Executive summary

Season 3 economy and team progression were audited and polished. The kit ladder was redesigned so free and always-on loadouts are **Iron Protection I**, rank kits climb through iron upgrades, and **diamond from kits is capped at Protection II Unbreaking II on weekly (long) cooldowns only**. Monthly kits were removed. Immersion copy was tightened. An always-apply Cursor rule documents these invariants for future work.

---

## 2. Current-state audit (currencies & progression)

| Currency / track | Role | Notes |
|------------------|------|--------|
| Vault `$` | Primary spendable | Kill band ~$9.45–$18.05; death tax **off** (intentional) |
| MobCoins | Mob shop | Global earn multiplier 0.75; daily cap |
| Team Points | Top Team score | Never spent; +1 kill / −5 death; weekly sprint mirror |
| Team Tokens | Team upgrades | KoTH / Hardpoint / events / votes / high streaks |
| Profile XP / Apex Pass | Personal progression | Separate from kits |
| Clan bank | Team `$` storage | Deposit / withdraw |

**Confirmed intentional Season 3 economy choices (unchanged):**
- `death-tax-percent: 0`
- Silvermite baseline Team Points = **0** (contests still pay)
- Nether star drop **15%**, sell price **$12**

---

## 3. Bugs / inconsistencies fixed

| Issue | Fix |
|-------|-----|
| Welcome / MOTD still Season 1 or Season II | Updated to **Season 3** |
| Vote autobroadcast said `$100` while config pays `$125` | Broadcast aligned to **$125** |
| Kit hub / reminders referenced monthly kits | Monthly removed from menus, reminders, rank arrays |
| Monthly kit vouchers pointed at deleted kits | Remapped to **weekly** kits / `specialkit` |
| Corporate / AI-flavored GUI & chat copy | Rewritten to short Apex channel style |
| Fancy Unicode in ClanTop reward lines | Replaced with ASCII `»` / `-` |

**Deploy note:** `config.yml` may contain a live-looking Tebex secret. Rotate if the tree is shared; do not commit secret rotations casually.

---

## 4. Kit ladder — before → after

### Rules (seed-version 3)

| Cadence | Material | Cap |
|---------|----------|-----|
| First login + `*247` | Iron only | — |
| `*daily` | Iron only | — |
| `*weekly` | Diamond allowed | **P2U2 max** |
| `*monthly` | **Removed** | — |

### Free path

| Kit | Before | After |
|-----|--------|-------|
| First login / `default` | Diamond mixed P1 | **Full Iron Prot I**, Iron Sharp I, Power I, gapples + beef |
| `defaultweekly` | Diamond mixed | Diamond helm P1 + Iron rest, Power II, 7d CD |
| `defaultmonthly` | Diamond P2 mix | **Removed** |

### Rank path (summary)

| Tier | 247 (Iron) | Daily (Iron) | Weekly (Diamond ≤ P2U2) |
|------|------------|--------------|-------------------------|
| Warrior | P1; Sharp I; Power II | P1U1; Sharp II; Power II | Diamond helm P1 + Iron; Diamond Sharp I; Power III |
| Vanguard | P1U1; Sharp II; Power II | P1U2; Sharp II; Power III | Diamond helm+boots P1U1; Sharp II; Power III Punch I |
| Serpent | P2; Sharp II; Power III | P2U1; Sharp III; Power III | Full Diamond P2U1; Sharp III; Power III Punch I |
| APEX | P2U1; Sharp III; Power III | P2U2; Sharp III; Power III+ | **Ceiling:** full Diamond **P2U2**; Sharp III; Power IV Punch II |

### Special kits

`specialkit`, `easter`, `summer`, `partner` capped at **P2U2** with long (7d) cooldowns so they do not break the diamond ceiling.

### Migration

`KitManager` writes `seed-version: 3` into live `plugins/ApexCore/kits.yml`. On mismatch it:
1. Deletes orphan monthly kit IDs  
2. Rewrites managed default/rank/special loadouts  
3. Preserves custom admin-created kits  

After deploy: restart or `/kit reload` (migration runs on load).

---

## 5. Economy balance notes

- Removing free diamond 247 kits increases grind / shop / crate demand for high-end armor — intentional.
- Death tax remains off; Team Points −5 on death still pressures reckless PvP.
- Assist payout (~33% of killer cash) unchanged; message shortened only.
- Safe PvE (silvermites) does not pad Top Team; contests remain the PvE competitive spike.

---

## 6. Immersion copy changes

| Location | Change |
|----------|--------|
| `ClanTopGUI` | Dropped “competitive ladder / Cashout / prize pool”; ASCII dividers |
| `ClanUpgradeGUI` | Dropped “lifecycle / never spent / How the tree works” |
| `ClanCommand` `/team tokens` | Short Points vs Tokens line; ASCII +/- prefixes |
| `KillListener` assist | `Assist » +$X.XX` |
| `DiscordLinkManager` | `Linked — reward claimed.` |
| `WebsiteVerifyManager` | `Checking code...` |
| `TeamBundleManager` | `Bundle » In the team vault.` |
| `ApexTheme` contests | “Top finishes pay $ + team points” |
| First-login kit message | Short welcome; Iron Prot I callout |

---

## 7. 1.8.9 compatibility checklist

- [x] No off-hand / `EquipmentSlot` / Adventure API in touched kit code  
- [x] Java 8 only (no `var`, records, switch expressions)  
- [x] Legacy materials (`IRON_*`, `DIAMOND_*`, `COOKED_BEEF`, `GOLDEN_APPLE`)  
- [x] Fancy Unicode reduced in player-facing clan/kit strings  
- [x] Starter gear still tagged via `ItemSinkUtil` for anvil rules  

---

## 8. Cursor rules

Added always-apply rule: [`.cursor/rules/economy-progression-kits.mdc`](../.cursor/rules/economy-progression-kits.mdc)  
Existing: [`.cursor/rules/minecraft-1.8.9.mdc`](../.cursor/rules/minecraft-1.8.9.mdc)

---

## 9. Files touched (primary)

- `src/main/java/gg/theapex/core/managers/KitManager.java`
- `src/main/resources/kits.yml`
- `ItemManager.java`, `GiveItemCommand.java`, `AdminItemGUI.java`, `BattlePassRewardTable.java`
- `config.yml` (season MOTD / vote broadcast)
- `ClanTopGUI.java`, `ClanUpgradeGUI.java`, `ClanCommand.java`
- `KillListener.java`, `DiscordLinkManager.java`, `WebsiteVerifyManager.java`, `TeamBundleManager.java`, `ApexTheme.java`
- `.cursor/rules/economy-progression-kits.mdc`
- `CHANGELOG.md`

---

## 10. Deploy checklist

1. Deploy JAR + updated `config.yml` resource (or merge MOTD/vote lines into live config)  
2. Restart (preferred) or `/kit reload` so `seed-version` migrates live `kits.yml`  
3. Spot-check: free player respawns in Iron P1; APEX weekly is Diamond P2U2; no monthly kits in `/kit`  
4. Spot-check vouchers: `voucher_apex_weekly` / legacy `voucher_apex_monthly` → `apexweekly`  
5. Confirm Clan Top lore reads Season 3 standings without “cashout” language  
