package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;

/**
 * One-click confirmation GUI opened when a player interacts with the Fish Merchant NPC.
 */
public class FishMerchantGUI implements Listener {

    private static final String TITLE = ChatUtil.color("&e&lFish Merchant");
    private final ApexCore plugin;

    public FishMerchantGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);

        ItemStack glass = glass((short) 4);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);

        ItemStack sellBtn = new ItemStack(Material.RAW_FISH);
        ItemMeta meta = sellBtn.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&e&lSell All Fish"));
        meta.setLore(Arrays.asList(
                ChatUtil.color(""),
                ChatUtil.color("&7Click to sell all fish"),
                ChatUtil.color("&7in your inventory for &acash&7."),
                ChatUtil.color(""),
                ChatUtil.color("&e▶ Click to confirm")
        ));
        sellBtn.setItemMeta(meta);
        inv.setItem(13, sellBtn);

        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!TITLE.equals(e.getView().getTitle())) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();

        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;

        if (item.getType() == Material.RAW_FISH) {
            p.closeInventory();
            plugin.getFishingManager().sellFish(p);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
        }
    }

    private ItemStack glass(short data) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(" ");
        g.setItemMeta(m);
        return g;
    }
}
