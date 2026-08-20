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
 * One-click confirmation GUI opened when a player interacts with the Emerald Merchant NPC.
 */
public class EmeraldMerchantGUI implements Listener {

    private static final String TITLE = ChatUtil.color("&a&lEmerald Merchant");
    private final ApexCore plugin;

    public EmeraldMerchantGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);

        ItemStack glass = glass((short) 5);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);

        ItemStack sellBtn = new ItemStack(Material.EMERALD);
        ItemMeta meta = sellBtn.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&a&lSell All Grind Emeralds"));
        meta.setLore(Arrays.asList(
                ChatUtil.color(""),
                ChatUtil.color("&7Click to trade all &aGrind Emeralds&7"),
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

        if (item.getType() == Material.EMERALD) {
            p.closeInventory();
            plugin.getGrindingMobManager().sellGrindingEmeralds(p);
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
