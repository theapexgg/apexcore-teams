package gg.theapex.core.utils;



import org.bukkit.entity.Player;



/**

 * Vanilla enchantment XP (green bar) — uses level-by-level math that avoids 1.8 Spigot float bugs.

 */

public final class ExperienceManager {



    private ExperienceManager() {}



    /** Total XP points accumulated (all levels + progress). */

    public static int getTotalExperience(Player player) {

        int exp = Math.round(getExpAtLevel(player.getLevel()) * player.getExp());

        int currentLevel = player.getLevel();

        while (currentLevel > 0) {

            currentLevel--;

            exp += getExpAtLevel(currentLevel);

        }

        return Math.max(0, exp);

    }



    public static void setTotalExperience(Player player, int exp) {

        player.setExp(0);

        player.setLevel(0);

        player.setTotalExperience(0);

        int amount = Math.max(0, exp);

        while (amount > 0) {

            int expToLevel = getExpAtLevel(player.getLevel());

            amount -= expToLevel;

            if (amount >= 0) {

                player.giveExp(expToLevel);

            } else {

                amount += expToLevel;

                player.giveExp(amount);

                amount = 0;

            }

        }

    }



    public static void addExperience(Player player, int delta) {

        if (delta <= 0) return;

        setTotalExperience(player, getTotalExperience(player) + delta);

    }



    /** Returns {@code { level, xpIntoCurrentLevel }}. */

    public static int[] calculateLevelAndProgress(int totalExp) {

        int level = 0;

        int exp = Math.max(0, totalExp);

        while (exp >= getExpAtLevel(level)) {

            exp -= getExpAtLevel(level);

            level++;

        }

        return new int[]{level, exp};

    }



    public static int getAvailableLevels(Player player) {

        return Math.max(0, player.getLevel());

    }



    public static boolean takeLevels(Player player, int levels) {

        if (levels <= 0) return false;

        int current = getAvailableLevels(player);

        if (current < levels) return false;

        player.setLevel(current - levels);

        return true;

    }



    /** XP required to advance from {@code level} to {@code level + 1}. */

    public static int getExpAtLevel(int level) {

        if (level <= 15) return (2 * level) + 7;

        if (level <= 30) return (5 * level) - 38;

        return (9 * level) - 158;

    }

}


