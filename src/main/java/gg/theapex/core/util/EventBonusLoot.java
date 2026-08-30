package gg.theapex.core.util;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ItemManager;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Rare bonus drops on minigame / KoTH wins (P4U3 pieces and the live seasonal set).
 */
public final class EventBonusLoot {

    private static final Material[] ARMOR_PIECES = {
            Material.DIAMOND_HELMET,
            Material.DIAMOND_CHESTPLATE,
            Material.DIAMOND_LEGGINGS,
            Material.DIAMOND_BOOTS
    };

    private EventBonusLoot() {}

    public static void rollMinigameWinBonus(ApexCore plugin, Player player) {
        roll(plugin, player);
    }

    private static void roll(ApexCore plugin, Player player) {
        if (player == null || !player.isOnline() || plugin.getItemManager() == null) return;

        ItemManager items = plugin.getItemManager();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        String configPath = "events.bonus-loot.minigame";

        double p5Chance = plugin.getConfig().getDouble(configPath + ".p5u5-piece-chance-percent", 2.5);
        double setChance = plugin.getConfig().getDouble(configPath + ".special-set-piece-chance-percent", 1.5);

        if (rng.nextDouble(100.0) < p5Chance) {
            ItemStack piece = items.createRandomP4U3Piece();
            giveOrDrop(player, piece);
            notify(player, piece);
        }

        if (rng.nextDouble(100.0) < setChance) {
            ItemStack piece = createCurrentSeasonalPiece(plugin, items);
            if (piece != null) {
                giveOrDrop(player, piece);
                notify(player, piece);
            }
        }
    }

    private static ItemStack createCurrentSeasonalPiece(ApexCore plugin, ItemManager items) {
        SetBonus current = plugin.getSetBonusManager() != null
                ? plugin.getSetBonusManager().getCurrentSeasonalSet()
                : SetBonus.SPRING;
        if (current == null) current = SetBonus.SPRING;
        Material slot = ARMOR_PIECES[ThreadLocalRandom.current().nextInt(ARMOR_PIECES.length)];
        return items.createSetPieceP4U3(current, slot);
    }

    private static void giveOrDrop(Player player, ItemStack item) {
        if (item == null) return;
        if (player.getInventory().firstEmpty() != -1) {
            player.getInventory().addItem(item);
        } else {
            player.getWorld().dropItemNaturally(player.getLocation(), item);
        }
    }

    private static void notify(Player player, ItemStack item) {
        String label = itemLabel(item);
        player.sendMessage(ChatUtil.color("&6&lAPEX &8» &aBonus reward: &f" + label));
        player.playSound(player.getLocation(), org.bukkit.Sound.LEVEL_UP, 0.8f, 1.8f);

        BroadcastUtil.inline("&f" + player.getName() + " &7earned &f" + label + " &7as an &eevent &7bonus drop");
    }

    private static String itemLabel(ItemStack item) {
        if (item == null) return "item";
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            return ChatColor.stripColor(item.getItemMeta().getDisplayName());
        }
        return item.getType().name().toLowerCase().replace('_', ' ');
    }
}
