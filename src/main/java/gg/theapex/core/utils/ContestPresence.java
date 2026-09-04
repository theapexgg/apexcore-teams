package gg.theapex.core.utils;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import org.bukkit.configuration.ConfigurationSection;

import java.util.Map;
import java.util.UUID;

/**
 * Scales hill Team Points by how many teammates actually stood on the objective.
 */
public final class ContestPresence {

    private ContestPresence() {}

    public static int minSeconds(ApexCore plugin) {
        if (plugin == null) return 5;
        return Math.max(1, plugin.getConfig().getInt("contest-presence.min-seconds", 5));
    }

    public static boolean enabled(ApexCore plugin) {
        return plugin == null || plugin.getConfig().getBoolean("contest-presence.enabled", true);
    }

    public static int countClanMembers(Map<UUID, Integer> secondsByPlayer, Clan clan, int minSeconds) {
        if (secondsByPlayer == null || secondsByPlayer.isEmpty() || clan == null) return 0;
        int count = 0;
        for (UUID member : clan.getMembers().keySet()) {
            Integer seconds = secondsByPlayer.get(member);
            if (seconds != null && seconds.intValue() >= minSeconds) count++;
        }
        return count;
    }

    public static void tick(Map<UUID, Integer> secondsByPlayer, UUID playerId) {
        if (secondsByPlayer == null || playerId == null) return;
        Integer current = secondsByPlayer.get(playerId);
        secondsByPlayer.put(playerId, current == null ? 1 : current.intValue() + 1);
    }

    /**
     * 1 present = 50%, 2 = 75%, 3+ = 100%. Cash and keys are not scaled here.
     */
    public static double scaleTeamPoints(ApexCore plugin, double points, int uniquePresent) {
        if (points == 0 || !enabled(plugin)) return points;
        if (uniquePresent <= 0) return 0;
        double factor = factorFor(plugin, uniquePresent);
        return points * factor;
    }

    private static double factorFor(ApexCore plugin, int uniquePresent) {
        int n = Math.max(1, uniquePresent);
        if (plugin == null) return defaultFactor(n);
        ConfigurationSection scale = plugin.getConfig().getConfigurationSection("contest-presence.scale");
        if (scale == null) return defaultFactor(n);
        if (n >= 3 && scale.contains("3")) return clampFactor(scale.getDouble("3", 1.0));
        if (n == 2 && scale.contains("2")) return clampFactor(scale.getDouble("2", 0.75));
        if (scale.contains("1")) return clampFactor(scale.getDouble("1", 0.50));
        return defaultFactor(n);
    }

    private static double defaultFactor(int uniquePresent) {
        if (uniquePresent >= 3) return 1.0;
        if (uniquePresent == 2) return 0.75;
        return 0.50;
    }

    private static double clampFactor(double factor) {
        if (factor < 0) return 0;
        if (factor > 1) return 1;
        return factor;
    }
}
