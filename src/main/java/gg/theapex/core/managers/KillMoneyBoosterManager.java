package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Timed 2x kill-money booster (personal). Caps at 2x total with Barbossa —
 * KillListener skips the set double while this is active. Activated via the
 * consumable from {@code ItemManager.createKillMoneyBooster()} (crates, mobshop,
 * {@code giveitem kill_money_booster}).
 *
 * <p>S3 remaining: rank /tpa (10s stand-still warmup, combat cancel, apex.tpa, no /tpahere).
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
