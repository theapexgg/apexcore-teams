package gg.theapex.core.boss;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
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
                money = 900 + ThreadLocalRandom.current().nextInt(400);
                xp = 80 + ThreadLocalRandom.current().nextInt(40);
                eventKeyChance = 0.28;
                bossKeyChance = 0.12;
                break;
            case ELITE:
                money = 450 + ThreadLocalRandom.current().nextInt(250);
                xp = 45 + ThreadLocalRandom.current().nextInt(25);
                eventKeyChance = 0.18;
                bossKeyChance = 0.06;
                break;
            default:
                money = 200 + ThreadLocalRandom.current().nextInt(150);
                xp = 20 + ThreadLocalRandom.current().nextInt(15);
                eventKeyChance = 0.08;
                bossKeyChance = 0.0;
                break;
        }

        if (plugin.getEconomyManager() != null) {
            plugin.getEconomyManager().deposit(player, money, false);
        }
        if (plugin.getPlayerDataManager() != null) {
            plugin.getPlayerDataManager().grantProfileXp(player, xp);
        }

        StringBuilder msg = new StringBuilder();
        msg.append("&8| &7Boss Cache &8» &a$").append(String.format("%.0f", money))
                .append(" &8+ &b").append(xp).append(" XP");

        if (plugin.getCrateManager() != null) {
            if (ThreadLocalRandom.current().nextDouble() < eventKeyChance) {
                plugin.getCrateManager().giveKey(player, "event", 1);
                msg.append(" &8+ &eEvent Key");
            }
            if (bossKeyChance > 0 && ThreadLocalRandom.current().nextDouble() < bossKeyChance) {
                plugin.getCrateManager().giveKey(player, "boss", 1);
                msg.append(" &8+ &6Boss Key");
            }
        }

        player.sendMessage(ChatUtil.color(msg.toString()));
    }
}
