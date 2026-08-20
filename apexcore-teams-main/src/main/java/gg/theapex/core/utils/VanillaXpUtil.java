package gg.theapex.core.utils;

import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Central grants for vanilla enchantment XP (green bar).
 */
public final class VanillaXpUtil {

    private VanillaXpUtil() {}

    public static boolean isEnabled(ApexCore plugin) {
        return plugin != null && plugin.getConfig().getBoolean("vanilla-xp.enabled", true);
    }

    public static int awardFlat(ApexCore plugin, Player player, int amount) {
        if (!isEnabled(plugin) || player == null || amount <= 0) return 0;
        ExperienceManager.addExperience(player, amount);
        maybeActionBar(plugin, player, amount);
        return amount;
    }

    public static int award(ApexCore plugin, Player player, int min, int max) {
        if (!isEnabled(plugin) || player == null) return 0;
        if (max < min) {
            int swap = min;
            min = max;
            max = swap;
        }
        int amount = min >= max ? min : min + ThreadLocalRandom.current().nextInt(max - min + 1);
        return awardFlat(plugin, player, amount);
    }

    public static int awardFromConfig(ApexCore plugin, Player player, String configPath) {
        if (!isEnabled(plugin) || player == null || configPath == null) return 0;
        int amount = plugin.getConfig().getInt(configPath, 0);
        return awardFlat(plugin, player, amount);
    }

    public static int awardRangeFromConfig(ApexCore plugin, Player player, String minPath, String maxPath) {
        if (!isEnabled(plugin) || player == null) return 0;
        int min = plugin.getConfig().getInt(minPath, 0);
        int max = plugin.getConfig().getInt(maxPath, min);
        return award(plugin, player, min, max);
    }

    /**
     * Grants plain {@link Material#EXP_BOTTLE} stacks from {@code vanilla-xp.exp-bottle-rewards.<key>}.
     *
     * @return bottle count granted, or 0 if disabled / invalid
     */
    public static int giveBottles(ApexCore plugin, Player player, String rewardKey) {
        if (!isEnabled(plugin) || player == null || rewardKey == null || rewardKey.isEmpty()) return 0;
        String base = "vanilla-xp.exp-bottle-rewards." + rewardKey;
        int min = plugin.getConfig().getInt(base + ".min", 0);
        int max = plugin.getConfig().getInt(base + ".max", min);
        return giveBottles(plugin, player, min, max);
    }

    public static int giveBottles(ApexCore plugin, Player player, int min, int max) {
        if (!isEnabled(plugin) || player == null) return 0;
        if (max < min) {
            int swap = min;
            min = max;
            max = swap;
        }
        if (max <= 0) return 0;
        int count = min >= max ? min : min + ThreadLocalRandom.current().nextInt(max - min + 1);
        if (count <= 0) return 0;

        StackableItemUtil.giveToPlayer(player, StackableItemUtil.createVanillaStack(Material.EXP_BOTTLE, count));
        maybeBottleActionBar(plugin, player, count);
        return count;
    }

    private static void maybeActionBar(ApexCore plugin, Player player, int amount) {
        if (!plugin.getConfig().getBoolean("vanilla-xp.actionbar-feedback", true)) return;
        TitleUtils.sendActionBar(player, ChatUtil.color("&a+" + amount + " XP"));
    }

    private static void maybeBottleActionBar(ApexCore plugin, Player player, int count) {
        if (!plugin.getConfig().getBoolean("vanilla-xp.actionbar-feedback", true)) return;
        TitleUtils.sendActionBar(player, ChatUtil.color("&a+" + count + " XP Bottle" + (count == 1 ? "" : "s")));
    }
}
