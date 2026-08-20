package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Timed 2x kill-money booster. Caps at 2x total with Barbossa (KillListener skips set double when this is active).
 *
 * <p>S3 remaining (WIP was interrupted — finish on next machine):
 * <ul>
 *   <li>Outposts: Arsenal loot 20–30m / first 10m (gapples, pearls, XP, splash IH) — never sets/gheads/keys/P5U3.
 *       Forge keys + points_boost 15% only. Shrine XP+DR only (strip clan_points_drip + extra points_boost).
 *       Mint coin_boost 20% only (strip $2400 + clan_points_drip). Drip: +75 TP on capture, +8/2min team chat,
 *       global ping on cap + ~2min before 45m auto-neutral; strip 5% coin and $2400.</li>
 *   <li>KoTH: pay #2/#3 on all hills (KothEvent Math.min(1,…) → 3); S3 payouts Snow/End/Dino/Citadel Sat-only;
 *       Hardpoint #1 $2500 / 400 TP. Wire koth-second / koth-third tokens.</li>
 *   <li>Broadcasts: ApexTheme.announce only (Supply 1m/end, minigame cancel, fishing empty end).</li>
 *   <li>Fishing: guaranteed TP on rare/super-rare/legendary; hook FISH_CATCHES / RARE_FISH challenges.</li>
 *   <li>Pets: retire Lion (keep enum, refuse activate, strip crates /pet give). CDs Cheetah 180 / Rhino 300 / Cage 300→270 L3.</li>
 *   <li>Mobshop: unenchanted diamond + Prot/Unb books + XP, no finished P3U3/Blackbeard/synergy weapons. Earn nerf via cap/chance.</li>
 *   <li>Target: 150 TP + target-win tokens on survive AND claim; cancel pays 0; consecutive survive/hunter streaks.</li>
 *   <li>Bloodbath: 10m most player damage warzone, rotate with Target; top 3 payouts; anti-farm.</li>
 *   <li>Rank /tpa 10s stand-still warmup, combat cancel, apex.tpa; no /tpahere.</li>
 *   <li>No Punch/KB velocity on live KoTH/Outpost/Citadel/Conquest caps.</li>
 *   <li>This booster: consumable item + giveitem; 2x cap already sketched in KillListener.</li>
 *   <li>Locked airdrop: announce 1m30s + coords, drop, locked 5m, reuse supply holograms.</li>
 * </ul>
 */
public class KillMoneyBoosterManager {

    private final ApexCore plugin;
    private final Map<UUID, Long> untilMs = new ConcurrentHashMap<UUID, Long>();

    public KillMoneyBoosterManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public ApexCore getPlugin() {
        return plugin;
    }

    public boolean isActive(Player player) {
        if (player == null) return false;
        Long until = untilMs.get(player.getUniqueId());
        if (until == null) return false;
        if (until <= System.currentTimeMillis()) {
            untilMs.remove(player.getUniqueId());
            return false;
        }
        return true;
    }

    public void activate(Player player, int seconds) {
        if (player == null || seconds <= 0) return;
        long add = seconds * 1000L;
        long now = System.currentTimeMillis();
        Long current = untilMs.get(player.getUniqueId());
        long base = (current != null && current > now) ? current : now;
        untilMs.put(player.getUniqueId(), base + add);
    }
}
