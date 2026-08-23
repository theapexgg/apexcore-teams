package gg.theapex.core.util;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-wide online gate for auto-scheduled world events.
 * Two-to-four people should not farm supply drops, airdrops, minigames, etc.
 * Admin force-starts skip this check.
 */
public final class OnlinePopulation {

    public static final int DEFAULT_MIN = 6;
    public static final String CONFIG_PATH = "events.auto-start.min-online";

    private static final long SKIP_LOG_COOLDOWN_MS = 10L * 60L * 1000L;
    private static final Map<String, Long> LAST_SKIP_LOG = new ConcurrentHashMap<String, Long>();

    private OnlinePopulation() {}

    public static int online() {
        return Bukkit.getOnlinePlayers().size();
    }

    public static int minRequired(ApexCore plugin) {
        if (plugin == null) return DEFAULT_MIN;
        return Math.max(1, plugin.getConfig().getInt(CONFIG_PATH, DEFAULT_MIN));
    }

    public static boolean enough(ApexCore plugin) {
        return online() >= minRequired(plugin);
    }

    /**
     * @return true if a scheduled start may proceed
     */
    public static boolean allow(ApexCore plugin, String feature) {
        if (enough(plugin)) return true;
        logSkip(plugin, feature);
        return false;
    }

    private static void logSkip(ApexCore plugin, String feature) {
        if (plugin == null) return;
        long now = System.currentTimeMillis();
        String key = feature == null ? "EVENT" : feature;
        Long last = LAST_SKIP_LOG.get(key);
        if (last != null && now - last < SKIP_LOG_COOLDOWN_MS) return;
        LAST_SKIP_LOG.put(key, now);
        plugin.getLogger().info("[" + key + "] Skipped — " + online()
                + " online, need " + minRequired(plugin) + ".");
    }
}
