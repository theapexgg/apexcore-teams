package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.RetentionManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class RetentionGUI {

    private final ApexCore plugin;

    public static final String DAILY_TITLE = ChatColor.DARK_GRAY + "Daily Rewards";
    public static final String PLAYTIME_TITLE = ChatColor.DARK_GRAY + "Playtime Rewards";

    // Centered slot assignments
    public static final int[] DAILY_SLOTS = {10, 11, 12, 13, 14, 15, 16};
    public static final int DAILY_PLAYTIME_BUTTON_SLOT = 31;

    // Up to 21 milestones across three inner rows (matches /retention editor cap).
    public static final int[] PLAYTIME_REWARD_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    public static final int PLAYTIME_BACK_SLOT = 49;

    public RetentionGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openDailyGUI(Player p) {
        PlayerData data = plugin.getPlayerDataManager().getData(p);
        if (data == null) return;
        plugin.getRetentionManager().ensureDailyStreakMatchesCalendar(p, data);

        Inventory inv = Bukkit.createInventory(null, 45, DAILY_TITLE);

        int streak = data.getDailyStreak();
        long lastClaim = data.getLastDailyClaim();
        long now = System.currentTimeMillis();
        boolean canClaim = (lastClaim <= 0) || (now - lastClaim) >= RetentionManager.DAILY_CLAIM_COOLDOWN_MS;

        int dayCount = Math.min(plugin.getRetentionManager().getDailyTierCount(), DAILY_SLOTS.length);
        for (int i = 0; i < dayCount; i++) {
            int day = i + 1;
            int slot = DAILY_SLOTS[i];
            ItemStack item;
            String statusLine;

            if (i < streak) {
                item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 5); // Lime
                statusLine = "&a&l✓ CLAIMED";
            } else if (i == streak) {
                if (canClaim) {
                    item = new ItemStack(Material.STORAGE_MINECART);
                    statusLine = "&e&l▶ CLICK TO CLAIM";
                } else {
                    item = new ItemStack(Material.MINECART);
                    long timeLeft = RetentionManager.DAILY_CLAIM_COOLDOWN_MS - (now - lastClaim);
                    statusLine = "&cAvailable in: &f" + plugin.getRetentionManager().formatDuration(timeLeft);
                }
            } else {
                item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 14); // Red
                statusLine = "&c&lLOCKED";
            }

            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&lDay " + day));
            List<String> dayLore = new ArrayList<>();
            dayLore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------");
            dayLore.add(ChatColor.GRAY + "Rewards:");
            dayLore.addAll(plugin.getRetentionManager().getDailyRewardLoreLines(i));
            dayLore.add("");
            dayLore.add(ChatColor.translateAlternateColorCodes('&', statusLine));
            dayLore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------");
            meta.setLore(dayLore);
            item.setItemMeta(meta);
            inv.setItem(slot, item);
        }

        // Playtime button
        ItemStack ptItem = new ItemStack(Material.WATCH);
        ItemMeta ptMeta = ptItem.getItemMeta();
        ptMeta.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "Playtime Rewards");
        ptMeta.setLore(Arrays.asList(
                ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------",
                ChatColor.GRAY + "Your Total Playtime: " + ChatColor.WHITE + plugin.getRetentionManager().formatTime(data.getPlaytimeSeconds()),
                "",
                ChatColor.YELLOW + "Click to view milestones!",
                ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------"
        ));
        ptItem.setItemMeta(ptMeta);
        inv.setItem(DAILY_PLAYTIME_BUTTON_SLOT, ptItem);

        fillPremiumBorder(inv);
        p.openInventory(inv);
    }

    public void openPlaytimeGUI(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, PLAYTIME_TITLE);
        PlayerData data = plugin.getPlayerDataManager().getData(p);

        int[] milestones = plugin.getRetentionManager().getPlaytimeMilestones();

        // Player Info Block
        ItemStack info = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        ItemMeta iMeta = info.getItemMeta();
        ((org.bukkit.inventory.meta.SkullMeta) iMeta).setOwner(p.getName());
        iMeta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Your Playtime");
        iMeta.setLore(Arrays.asList(
                ChatColor.GRAY + "Total: " + ChatColor.WHITE + plugin.getRetentionManager().formatTime(data.getPlaytimeSeconds())
        ));
        info.setItemMeta(iMeta);
        inv.setItem(4, info);

        // Populate milestones
        for (int i = 0; i < milestones.length && i < PLAYTIME_REWARD_SLOTS.length; i++) {
            boolean achieved = data.getPlaytimeSeconds() >= milestones[i];
            boolean claimed = plugin.getRetentionManager().hasClaimedPlaytimeTier(data, i);

            ItemStack item;
            String status;

            if (claimed) {
                item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 5); // Green
                status = "&a&l✓ CLAIMED";
            } else if (achieved) {
                item = new ItemStack(Material.EMERALD_BLOCK);
                status = "&e&l▶ CLICK TO CLAIM";
            } else {
                item = new ItemStack(Material.COAL_BLOCK);
                status = "&c&lLOCKED &8(Need " + plugin.getRetentionManager().formatTime(milestones[i]) + ")";
            }

            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + plugin.getRetentionManager().formatTime(milestones[i]) + " Milestone");
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------");
            lore.addAll(plugin.getRetentionManager().getPlaytimeRewardLoreLines(i));
            lore.add("");
            lore.add(ChatColor.translateAlternateColorCodes('&', status));
            lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------");
            meta.setLore(lore);
            item.setItemMeta(meta);
            inv.setItem(PLAYTIME_REWARD_SLOTS[i], item);
        }

        // Back Button
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bMeta = back.getItemMeta();
        bMeta.setDisplayName(ChatColor.RED + "" + ChatColor.BOLD + "BACK");
        back.setItemMeta(bMeta);
        inv.setItem(PLAYTIME_BACK_SLOT, back);

        fillPremiumBorder(inv);
        p.openInventory(inv);
    }

    private void fillPremiumBorder(Inventory inv) {
        ItemStack blackGlass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta bMeta = blackGlass.getItemMeta();
        bMeta.setDisplayName(" ");
        blackGlass.setItemMeta(bMeta);

        ItemStack grayGlass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 7);
        ItemMeta gMeta = grayGlass.getItemMeta();
        gMeta.setDisplayName(" ");
        grayGlass.setItemMeta(gMeta);

        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            if (inv.getItem(i) == null) {
                if (i < 9 || i >= size - 9 || i % 9 == 0 || i % 9 == 8) {
                    inv.setItem(i, blackGlass);
                } else {
                    inv.setItem(i, grayGlass);
                }
            }
        }
    }

}
