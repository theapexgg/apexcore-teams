package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class BountyGUI {

    private final ApexCore plugin;
    public static final String TITLE = ChatColor.DARK_GRAY + "Most Wanted & Bounties"; // Public constant

    public BountyGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        // 1. Premium Background (Alternating Gray/Black Glass)
        fillBackground(inv);

        // 2. Info Book (Slot 4 - Top Center)
        inv.setItem(4, createInfoBook());

        // 3. Stats Head (Slot 8 - Personal Stats)
        inv.setItem(8, createPersonalStats(player));

        // 4. Populate Bounties
        Map<UUID, Double> top = plugin.getBountyManager().getTopBounties();

        // Inner Slots (Premium Layout)
        int[] validSlots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34,
                37, 38, 39, 40, 41, 42, 43
        };

        int index = 0;
        for (Map.Entry<UUID, Double> entry : top.entrySet()) {
            if (index >= validSlots.length) break;

            OfflinePlayer target = Bukkit.getOfflinePlayer(entry.getKey());
            // Skip invalid players
            if (target == null || (target.getName() == null && !target.hasPlayedBefore())) continue;

            inv.setItem(validSlots[index++], createBountyHead(target, entry.getValue()));
        }

        player.openInventory(inv);
    }

    // --- ITEM CREATION ---

    private void fillBackground(Inventory inv) {
        ItemStack black = createGlass((short) 15); // Black
        ItemStack gray = createGlass((short) 7);   // Gray

        for (int i = 0; i < 54; i++) {
            // Border is Black, Inner is Gray (Checkerboard optional, but solid borders look cleaner)
            if (i < 9 || i > 44 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, black);
            } else {
                inv.setItem(i, gray); // Fill inner with gray to hold items
            }
        }
    }

    private ItemStack createBountyHead(OfflinePlayer target, double amount) {
        ItemStack head = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) head.getItemMeta();

        String name = (target.getName() != null) ? target.getName() : "Unknown";
        meta.setOwner(name);
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&l" + name));

        boolean isOnline = target.isOnline();
        String status = isOnline ? "&a&lONLINE" : "&c&lOFFLINE";

        List<String> lore = new ArrayList<>();
        lore.add("&8&m------------------");
        lore.add("&f Bounty: &6$" + String.format("%,.0f", amount));
        lore.add("&f Status: " + status);

        meta.setLore(colorLore(lore));
        head.setItemMeta(meta);
        return head;
    }

    private ItemStack createInfoBook() {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&e&lBOUNTY INFO"));
        meta.setLore(colorLore(Arrays.asList(
                "&7Set bounties to mark players",
                "&7as targets for the whole server.",
                "",
                "&f&lCOMMANDS:",
                "&f/bounty <player> <amount>",
                "",
                "&7Server Tax: &c5%"
        )));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createPersonalStats(Player p) {
        ItemStack item = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwner(p.getName());

        // Matching Auction House Title Style
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&lYOUR PROFILE"));

        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());
        int claimed = (data != null) ? data.getBountiesClaimedCount() : 0;
        double earned = (data != null) ? data.getTotalBountyEarned() : 0.0;
        double balance = plugin.getEconomyManager().getBalance(p);

        // Matching Auction House Layout
        meta.setLore(colorLore(Arrays.asList(
                "&8&m------------------",
                " &fPlayer &8» &6" + p.getName(),
                " &fBalance &8» &a$" + String.format("%,.0f", balance),
                "",
                " &fHeads Collected &8» &e" + claimed,
                " &fCareer Earnings &8» &6$" + String.format("%,.0f", earned),
                "&8&m------------------"
        )));

        item.setItemMeta(meta);
        return item;
    }



    private ItemStack createGlass(short data) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" "); // No name
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createItem(Material mat, String name, String loreLine) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        if (loreLine != null) {
            meta.setLore(colorLore(Arrays.asList(loreLine)));
        }
        item.setItemMeta(meta);
        return item;
    }

    private List<String> colorLore(List<String> input) {
        List<String> output = new ArrayList<>();
        for (String s : input) output.add(ChatColor.translateAlternateColorCodes('&', s));
        return output;
    }
}
