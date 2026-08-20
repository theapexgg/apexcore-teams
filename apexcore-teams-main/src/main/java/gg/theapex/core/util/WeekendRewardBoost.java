package gg.theapex.core.util;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.entity.Player;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.Locale;

/**
 * Weekend double-reward boosts for vote and competitive event payouts.
 */
public final class WeekendRewardBoost {

    public static final String VOTE_CFG = "settings.double-vote-rewards-weekend";
    public static final String EVENT_CFG = "settings.double-event-rewards-weekend";

    private WeekendRewardBoost() {}

    public static boolean isVoteActive(ApexCore plugin) {
        return isActive(plugin, VOTE_CFG);
    }

    public static boolean isEventActive(ApexCore plugin) {
        return isActive(plugin, EVENT_CFG);
    }

    public static boolean isActive(ApexCore plugin, String basePath) {
        return isEnabled(plugin, basePath) && isWeekend(plugin, basePath);
    }

    public static boolean isEnabled(ApexCore plugin, String basePath) {
        return plugin != null && plugin.getConfig().getBoolean(basePath + ".enabled", false);
    }

    public static boolean isWeekend(ApexCore plugin, String basePath) {
        ZoneId zone = zone(plugin, basePath);
        DayOfWeek dow = LocalDate.now(zone).getDayOfWeek();
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
    }

    public static int multiplier(ApexCore plugin, String basePath) {
        if (!isActive(plugin, basePath)) return 1;
        int configured = plugin.getConfig().getInt(basePath + ".multiplier", 2);
        return Math.max(1, configured);
    }

    public static int scaleInt(ApexCore plugin, String basePath, int base) {
        if (base <= 0) return base;
        return base * multiplier(plugin, basePath);
    }

    public static double scaleDouble(ApexCore plugin, String basePath, double base) {
        if (base <= 0) return base;
        return base * multiplier(plugin, basePath);
    }

    public static void setEnabled(ApexCore plugin, String basePath, boolean enabled) {
        plugin.getConfig().set(basePath + ".enabled", enabled);
        plugin.saveConfig();
    }

    public static String formatStatus(ApexCore plugin, String basePath, String label) {
        boolean enabled = isEnabled(plugin, basePath);
        boolean live = isActive(plugin, basePath);
        ZoneId zone = zone(plugin, basePath);
        String day = LocalDate.now(zone).getDayOfWeek()
                .getDisplayName(TextStyle.FULL, Locale.ENGLISH);

        String enabledText = enabled ? "&aENABLED" : "&cDISABLED";
        String liveText = live
                ? "&a&llive &8(&7" + day + "&8)"
                : "&7not live &8(&7" + day + (enabled ? "&8, &7needs weekend" : "&8, &7toggle on + weekend") + "&8)";
        return ChatUtil.color("&e" + label + " &8» " + enabledText + " &8— " + liveText);
    }

    public static void notifyEventBoostIfActive(Player player, ApexCore plugin) {
        if (player == null || !isEventActive(plugin)) return;
        player.sendMessage(ChatUtil.color("  &e\u2726 &7Double event rewards &8(&7Weekend&8)"));
    }

    public static ZoneId zone(ApexCore plugin, String basePath) {
        return ContestDailyScheduler.parseZone(
                plugin.getConfig().getString(basePath + ".timezone", "Europe/Berlin"));
    }
}
