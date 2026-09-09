package gg.theapex.core.boss;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ApexTypography;
import org.bukkit.entity.Player;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Personal Boss Cache — instant weighted roll (never ground loot).
 */
public final class BossCacheLootTable {

    private BossCacheLootTable() {}

    public static void roll(ApexCore plugin, Player player, BossRarity rarity) {
        if (plugin == null || player == null || rarity == null) return;

        double money;
        int xp;
        double eventKeyChance;
        double bossKeyChance;

        switch (rarity) {
            case APEX:
                money = 1200 + ThreadLocalRandom.current().nextInt(601);
                xp = 100 + ThreadLocalRandom.current().nextInt(50);
                eventKeyChance = 0.30;
                bossKeyChance = 0.18;
                break;
            case ELITE:
                money = 450 + ThreadLocalRandom.current().nextInt(250);
                xp = 45 + ThreadLocalRandom.current().nextInt(25);
                eventKeyChance = 0.18;
                bossKeyChance = 0.10;
                break;
            default:
                money = 200 + ThreadLocalRandom.current().nextInt(150);
                xp = 20 + ThreadLocalRandom.current().nextInt(15);
                eventKeyChance = 0.12;
                bossKeyChance = 0.04;
                break;
        }

        if (plugin.getEconomyManager() != null) {
            plugin.getEconomyManager().deposit(player, money, false);
        }
        if (plugin.getPlayerDataManager() != null) {
            plugin.getPlayerDataManager().grantProfileXp(player, xp);
        }

        StringBuilder extras = new StringBuilder();
        if (plugin.getCrateManager() != null) {
            if (ThreadLocalRandom.current().nextDouble() < eventKeyChance) {
                plugin.getCrateManager().giveKey(player, "event", 1);
                extras.append(" &8+ &eEvent Key");
            }
            if (bossKeyChance > 0 && ThreadLocalRandom.current().nextDouble() < bossKeyChance) {
                plugin.getCrateManager().giveKey(player, "boss", 1);
                extras.append(" &8+ &6Boss Key");
            }
        }

        player.sendMessage(ApexTypography.channelLine("BOSS",
                "&7Boss Cache" + ApexTypography.SEP_META + "&a$" + String.format("%.0f", money)
                        + " &8+ &b" + xp + " XP" + extras.toString()));
    }
}
