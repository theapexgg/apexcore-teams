package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.AFKPoolManager;
import gg.theapex.core.managers.AFKPoolRewardTable;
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

/**
 * In-game editor for AFK Pool item rewards.
 */
public final class AFKPoolRewardAdminGUI implements Listener {

    private static final String TITLE = color("&8» &b&lAFK POOL REWARDS &8«");
    private static final int MAX_ENTRIES = 45;
    private static final int INFO_SLOT = 49;

    public AFKPoolRewardAdminGUI(ApexCore plugin) {
    }

    public static final class Holder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static void open(Player player) {
        AFKPoolRewardTable table = rewardTable();
        if (table == null) {
            player.sendMessage(ApexTheme.prefix("&cAFK Pool rewards are not loaded."));
            return;
        }

        Inventory inventory = Bukkit.createInventory(new Holder(), 54, TITLE);
        List<AFKPoolRewardTable.Entry> entries = table.getEntries();

        int totalWeight = 0;
        for (AFKPoolRewardTable.Entry entry : entries) {
            totalWeight += entry.getWeight();
        }

        for (int slot = 0; slot < entries.size() && slot < MAX_ENTRIES; slot++) {
            inventory.setItem(slot, displayItem(entries.get(slot), totalWeight));
        }
        for (int slot = 45; slot < 54; slot++) {
            inventory.setItem(slot, glassPane());
        }
        inventory.setItem(INFO_SLOT, infoItem(table, entries.size()));

        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6F, 1.2F);
    }

    private static AFKPoolRewardTable rewardTable() {
        AFKPoolManager manager = ApexCore.getInstance().getAfkPoolManager();
        return manager == null ? null : manager.getRewardTable();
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
        AFKPoolRewardTable table = rewardTable();
        if (table == null) return;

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
        int slot = event.getSlot();
        ClickType click = event.getClick();

        if (slot == INFO_SLOT) {
            double chance = table.getChancePercent();
            if (click == ClickType.LEFT) chance += 0.25D;
            else if (click == ClickType.RIGHT) chance -= 0.25D;
            else if (click == ClickType.SHIFT_LEFT) chance += 1.0D;
            else if (click == ClickType.SHIFT_RIGHT) chance -= 1.0D;
            else return;

            table.setChancePercent(chance);
            player.sendMessage(ApexTheme.prefix("&7Reward chance per interval: &b"
                    + String.format("%.2f", table.getChancePercent()) + "%"));
            open(player);
            return;
        }

        if (slot >= MAX_ENTRIES) return;

        ItemStack cursor = event.getCursor();
        boolean cursorItem = cursor != null && cursor.getType() != Material.AIR;
        boolean existingEntry = slot < table.getEntries().size();

        if (cursorItem && !existingEntry) {
            table.addEntry(cursor, 10);
            event.setCursor(null);
            player.sendMessage(ApexTheme.prefix("&aAdded AFK reward &7(weight 10)."));
            player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1.0F, 1.6F);
            open(player);
            return;
        }
        if (!existingEntry) return;

        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            table.removeEntry(slot);
            player.sendMessage(ApexTheme.prefix("&cRemoved AFK reward."));
            open(player);
            return;
        }

        if (click == ClickType.SHIFT_LEFT) table.adjustWeight(slot, 5);
        else if (click == ClickType.SHIFT_RIGHT) table.adjustWeight(slot, -5);
        else if (click == ClickType.LEFT) table.adjustWeight(slot, 1);
        else if (click == ClickType.RIGHT) table.adjustWeight(slot, -1);
        else return;

        player.playSound(player.getLocation(), Sound.CLICK, 0.5F, 1.3F);
        open(player);
    }

    private static ItemStack displayItem(
            AFKPoolRewardTable.Entry entry, int totalWeight) {
        ItemStack display = entry.getItem().clone();
        ItemMeta meta = display.getItemMeta();
        if (meta == null) return display;

        double share = totalWeight <= 0
                ? 0.0D : entry.getWeight() * 100.0D / totalWeight;
        List<String> lore = meta.hasLore()
                ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
        lore.add("");
        lore.add(color("&7Weight: &b" + entry.getWeight()
                + " &8(&7" + String.format("%.1f", share) + "% of rewards&8)"));
        lore.add("");
        lore.add(color("&eLeft/Right: &7weight ±1"));
        lore.add(color("&eShift ±: &7weight ±5"));
        lore.add(color("&eDrop (Q): &7remove"));
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    private static ItemStack infoItem(
            AFKPoolRewardTable table, int entryCount) {
        ItemStack item = new ItemStack(Material.WATCH);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.setDisplayName(color("&b&lReward Chance"));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&7Chance each reward interval: &b"
                + String.format("%.2f", table.getChancePercent()) + "%"));
        lore.add(color("&7Configured items: &f" + entryCount));
        lore.add("");
        lore.add(color("&eLeft/Right: &7±0.25%"));
        lore.add(color("&eShift ±: &7±1%"));
        lore.add("");
        lore.add(color("&7Place an item from your cursor"));
        lore.add(color("&7on an empty slot to add it."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack glassPane() {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            item.setItemMeta(meta);
        }
        return item;
    }

    private static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }
}