package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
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
 * One-click confirmation GUI opened when a player interacts with the Star Merchant NPC.
 * Centre slot shows a Sell All button; clicking it calls sellGrindingNetherStars.
 */
public class StarMerchantGUI implements Listener {

    private static final String TITLE = ChatUtil.color("&6&lStar Merchant");
    private final ApexCore plugin;

    public StarMerchantGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);

        ItemStack glass = glass((short) 7);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);

        // Sell All button — slot 13 (centre of 3-row GUI)
        ItemStack sellBtn = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = sellBtn.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lSell All"));
        meta.setLore(Arrays.asList(
                ChatUtil.color(""),
                ChatUtil.color("&7Click to trade all &6Grind Stars&7"),
                ChatUtil.color("&7in your inventory for &acash&7."),
                ChatUtil.color("&8Leftover heads and emeralds too."),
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

        if (item.getType() == Material.NETHER_STAR) {
            p.closeInventory();
            plugin.getGrindingMobManager().sellGrindingNetherStars(p);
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
