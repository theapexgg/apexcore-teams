package gg.theapex.core.gui;

import gg.theapex.core.managers.MobCoinManager;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/**
 * Compatibility wrapper for legacy references.
 * Active MobShop behavior is handled directly inside {@link MobCoinManager}.
 */
public final class MobShopGUI {

    public static final String TITLE =
            ChatColor.DARK_GRAY + "» " + ChatColor.GOLD + "" + ChatColor.BOLD + "MOB SHOP";

    public static final String TAB_ESSENTIALS = "essentials";
    public static final String TAB_ENCHANTS = "enchants";
    public static final String TAB_ROTATING = "rotating";

    public static final int SLOT_TAB_ESSENTIALS = 20;
    public static final int SLOT_TAB_ENCHANTS = 22;
    public static final int SLOT_TAB_ROTATING = 24;

    public static final int[] PRODUCT_SLOTS_PUBLIC = {
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private MobShopGUI() {}

    public static void open(MobCoinManager manager, Player player, String tab) {
        manager.openShop(player);
    }

    public static void handleClick(MobCoinManager manager, InventoryClickEvent event) {
        // Legacy no-op. MobCoinManager already owns click routing.
    }

    public static void handleDrag(InventoryDragEvent event) {
        // Legacy no-op. MobCoinManager already owns drag routing.
    }
}
