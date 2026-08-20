package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.FishingRareLootTable;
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
 * In-game editor for the rare fishing loot table ({@code /fishing loot}).
 * Slots 0-44 list entries; place a cursor item on an empty slot to add it.
 */
public final class FishingLootAdminGUI implements Listener {

    private static final String TITLE = color("&8\u00BB &b&lFISHING LOOT EDITOR &8\u00AB");
    private static final int MAX_ENTRIES = 45;
    private static final int INFO_SLOT = 49;

    private final ApexCore plugin;

    public FishingLootAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static class Holder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static void open(Player player) {
        FishingRareLootTable table = lootTable();
        if (table == null) {
            player.sendMessage(ApexTheme.prefix("&cFishing loot table is not loaded."));
            return;
        }

        Inventory inv = Bukkit.createInventory(new Holder(), 54, TITLE);

        List<FishingRareLootTable.Entry> entries = table.getEntries();
        int totalWeight = 0;
        for (FishingRareLootTable.Entry entry : entries) totalWeight += entry.getWeight();

        for (int i = 0; i < entries.size() && i < MAX_ENTRIES; i++) {
            inv.setItem(i, asDisplayItem(entries.get(i), totalWeight));
        }

        for (int i = 45; i < 54; i++) {
            inv.setItem(i, glassPane());
        }
        inv.setItem(INFO_SLOT, infoItem(table, entries.size()));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    private static FishingRareLootTable lootTable() {
        return ApexCore.getInstance().getFishingManager() != null
                ? ApexCore.getInstance().getFishingManager().getRareLootTable()
                : null;
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof Holder)) return;
        int topSize = top.getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Inventory top = event.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof Holder)) return;

        Player player = (Player) event.getWhoClicked();
        FishingRareLootTable table = lootTable();
        if (table == null) return;

        boolean inTop = event.getClickedInventory() != null && event.getClickedInventory().equals(top);
        if (!inTop) {
            // Shift-clicking from the player inventory would move items into the GUI.
            if (event.getClick() == ClickType.SHIFT_LEFT || event.getClick() == ClickType.SHIFT_RIGHT) {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);
        int slot = event.getSlot();
        ClickType type = event.getClick();

        if (slot == INFO_SLOT) {
            double chance = table.getChancePercent();
            if (type == ClickType.LEFT) chance += 0.25;
            else if (type == ClickType.RIGHT) chance -= 0.25;
            else if (type == ClickType.SHIFT_LEFT) chance += 1.0;
            else if (type == ClickType.SHIFT_RIGHT) chance -= 1.0;
            else return;
            table.setChancePercent(chance);
            player.sendMessage(ApexTheme.prefix("&7Rare pull chance: &b"
                    + String.format("%.2f", table.getChancePercent()) + "%"));
            open(player);
            return;
        }

        if (slot >= MAX_ENTRIES) return;

        ItemStack cursor = event.getCursor();
        boolean hasCursorItem = cursor != null && cursor.getType() != Material.AIR;
        boolean hasEntry = slot < table.getEntries().size();

        if (hasCursorItem && !hasEntry) {
            table.addEntry(cursor, 10);
            event.setCursor(null);
            player.sendMessage(ApexTheme.prefix("&aAdded rare pull &7(weight 10)."));
            player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.6f);
            open(player);
            return;
        }

        if (!hasEntry) return;

        if (type == ClickType.DROP || type == ClickType.CONTROL_DROP) {
            table.removeEntry(slot);
            player.sendMessage(ApexTheme.prefix("&cRemoved rare pull."));
            open(player);
            return;
        }
        if (type == ClickType.SHIFT_LEFT) table.adjustWeight(slot, 5);
        else if (type == ClickType.SHIFT_RIGHT) table.adjustWeight(slot, -5);
        else if (type == ClickType.LEFT) table.adjustWeight(slot, 1);
        else if (type == ClickType.RIGHT) table.adjustWeight(slot, -1);
        else return;

        player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.3f);
        open(player);
    }

    private static ItemStack asDisplayItem(FishingRareLootTable.Entry entry, int totalWeight) {
        ItemStack display = entry.getItem().clone();
        ItemMeta meta = display.getItemMeta();
        if (meta == null) return display;

        double sharePercent = totalWeight > 0 ? entry.getWeight() * 100.0 / totalWeight : 0;
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<String>();
        lore.add("");
        lore.add(color("&7Weight: &b" + entry.getWeight()
                + " &8(&7" + String.format("%.1f", sharePercent) + "% of pulls&8)"));
        lore.add("");
        lore.add(color("&eLeft/Right: &7weight ±1"));
        lore.add(color("&eShift ±: &7weight ±5"));
        lore.add(color("&eDrop (Q): &7remove"));
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    private static ItemStack infoItem(FishingRareLootTable table, int entryCount) {
        ItemStack item = new ItemStack(Material.WATCH);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color("&b&lRare Pull Chance"));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&7Chance per catch: &b" + String.format("%.2f", table.getChancePercent()) + "%"));
        lore.add(color("&7Entries: &f" + entryCount));
        lore.add("");
        lore.add(color("&eLeft/Right: &7±0.25%"));
        lore.add(color("&eShift ±: &7±1%"));
        lore.add("");
        lore.add(color("&7Place an item from your cursor"));
        lore.add(color("&7on an empty slot to add a pull."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack glassPane() {
        ItemStack it = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta m = it.getItemMeta();
        if (m != null) {
            m.setDisplayName(" ");
            it.setItemMeta(m);
        }
        return it;
    }

    private static String color(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }
}
