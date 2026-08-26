package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.AFKPoolManager;
import gg.theapex.core.managers.AFKPoolRewardTable;
import gg.theapex.core.managers.CrateManager;
import gg.theapex.core.utils.ApexTheme;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Read-only AFK Pool reward preview for players. */
public final class AFKPoolRewardsGUI implements Listener {

    private static final String TITLE = color("&8AFK Pool &bRewards");
    private static final int MAX_REWARDS = 45;
    private static final int WARP_SLOT = 45;
    private static final int INFO_SLOT = 49;
    private static final int CLOSE_SLOT = 53;

    public AFKPoolRewardsGUI() {
    }

    public static final class Holder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static void open(Player player) {
        ApexCore plugin = ApexCore.getInstance();
        AFKPoolManager manager = plugin == null ? null : plugin.getAfkPoolManager();
        AFKPoolRewardTable table = manager == null ? null : manager.getRewardTable();
        if (table == null) {
            player.sendMessage(ApexTheme.prefix("&cAFK Pool rewards are not loaded."));
            return;
        }

        Inventory inventory = Bukkit.createInventory(new Holder(), 54, TITLE);
        List<AFKPoolRewardTable.Entry> entries = table.getEntries();
        CrateManager crates = plugin.getCrateManager();

        int totalWeight = 0;
        for (AFKPoolRewardTable.Entry entry : entries) {
            totalWeight += entry.getWeight();
        }

        for (int slot = 0; slot < entries.size() && slot < MAX_REWARDS; slot++) {
            inventory.setItem(slot,
                    rewardItem(entries.get(slot), totalWeight, crates));
        }
        if (entries.isEmpty()) {
            inventory.setItem(22, noRewardsItem());
        }

        for (int slot = 45; slot < 54; slot++) {
            inventory.setItem(slot, glassPane());
        }
        inventory.setItem(WARP_SLOT, warpItem());
        inventory.setItem(INFO_SLOT,
                infoItem(entries.size(), manager.getRewardSeconds()));
        inventory.setItem(CLOSE_SLOT, closeItem());

        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6F, 1.2F);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof Holder)) return;

        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < top.getSize()) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;

        Inventory top = event.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof Holder)) return;

        Player player = (Player) event.getWhoClicked();
        boolean clickedTop = event.getClickedInventory() != null
                && event.getClickedInventory().equals(top);
        if (!clickedTop) {
            if (event.getClick() == ClickType.SHIFT_LEFT
                    || event.getClick() == ClickType.SHIFT_RIGHT) {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);
        if (event.getSlot() == CLOSE_SLOT) {
            player.closeInventory();
            return;
        }
        if (event.getSlot() == WARP_SLOT) {
            player.closeInventory();
            player.performCommand("afk");
        }
    }

    private static ItemStack rewardItem(
            AFKPoolRewardTable.Entry entry, int totalWeight, CrateManager crates) {
        ItemStack display = entry.getDisplayItem(crates);
        ItemMeta meta = display.getItemMeta();
        if (meta == null) return display;

        double chance = totalWeight <= 0
                ? 0.0D : entry.getWeight() * 100.0D / totalWeight;
        List<String> lore = meta.hasLore()
                ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
        lore.add("");
        lore.add(color("&8AFK Pool Reward"));
        if (entry.isCrateKey()) {
            lore.add(color("&7Reward: &b" + entry.getCrateKeyId()
                    + " Crate Key &7x" + entry.getCrateKeyAmount()));
        }
        lore.add(color("&7Drop chance: &b"
                + String.format(Locale.ENGLISH, "%.1f", chance) + "%"));
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    private static ItemStack infoItem(int rewardCount, int seconds) {
        ItemStack item = new ItemStack(Material.WATCH);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.setDisplayName(color("&b&lAFK Pool Information"));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&8Reward System"));
        lore.add("");
        lore.add(color("&7Reward every: &f" + formatDuration(seconds)));
        lore.add(color("&7Possible rewards: &f" + rewardCount));
        lore.add(color("&7Payout: &f1 weighted reward"));
        lore.add("");
        lore.add(color("&7Stay inside a claimed AFK Pool"));
        lore.add(color("&7and remain in water to progress."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack warpItem() {
        ItemStack item = new ItemStack(Material.COMPASS);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(color("&b&lVisit AFK Pool"));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&8AFK Pool"));
        lore.add("");
        lore.add(color("&7Teleport to the AFK Pool and"));
        lore.add(color("&7start earning these rewards."));
        lore.add("");
        lore.add(color("&eClick to teleport."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack noRewardsItem() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(color("&c&lNo Rewards Configured"));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&7There are currently no rewards"));
        lore.add(color("&7available from the AFK Pool."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack closeItem() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(color("&c&lClose"));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&7Close the rewards menu."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack glassPane() {
        ItemStack item = new ItemStack(
                Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            item.setItemMeta(meta);
        }
        return item;
    }

    private static String formatDuration(int totalSeconds) {
        int remaining = Math.max(0, totalSeconds);
        int hours = remaining / 3600;
        remaining %= 3600;
        int minutes = remaining / 60;
        int seconds = remaining % 60;

        List<String> parts = new ArrayList<String>();
        if (hours > 0) parts.add(hours + "h");
        if (minutes > 0) parts.add(minutes + "m");
        if (seconds > 0 || parts.isEmpty()) parts.add(seconds + "s");
        return String.join(" ", parts);
    }

    private static String color(String text) {
        return ChatColor.translateAlternateColorCodes(
                '&', text == null ? "" : text);
    }
}