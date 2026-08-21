package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.LockedAirdropLootTable;
import gg.theapex.core.managers.LockedAirdropManager;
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
 * In-game editor for locked airdrop loot ({@code /airdrop edit}).
 */
public final class LockedAirdropLootAdminGUI implements Listener {

    private static final String TITLE = color("&8» &5&lAIRDROP LOOT &8«");
    private static final int MAX_ENTRIES = 45;
    private static final int INFO_SLOT = 49;

    public LockedAirdropLootAdminGUI(ApexCore plugin) {
    }

    public static final class Holder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static void open(Player player) {
        LockedAirdropLootTable table = lootTable();
        if (table == null) {
            player.sendMessage(ApexTheme.prefix("&cAirdrop loot is not loaded."));
            return;
        }

        Inventory inventory = Bukkit.createInventory(new Holder(), 54, TITLE);
        List<LockedAirdropLootTable.Entry> entries = table.getEntries();

        int totalWeight = 0;
        for (LockedAirdropLootTable.Entry entry : entries) {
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

    private static LockedAirdropLootTable lootTable() {
        LockedAirdropManager manager = ApexCore.getInstance().getLockedAirdropManager();
        return manager == null ? null : manager.getLootTable();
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
        LockedAirdropLootTable table = lootTable();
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
            int rolls = table.getRolls();
            if (click == ClickType.LEFT) rolls += 1;
            else if (click == ClickType.RIGHT) rolls -= 1;
            else if (click == ClickType.SHIFT_LEFT) rolls += 3;
            else if (click == ClickType.SHIFT_RIGHT) rolls -= 3;
            else return;

            table.setRolls(rolls);
            player.sendMessage(ApexTheme.prefix("&7Airdrop rolls: &d" + table.getRolls()));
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
            player.sendMessage(ApexTheme.prefix("&aAdded airdrop loot &7(weight 10)."));
            player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1.0F, 1.6F);
            open(player);
            return;
        }
        if (!existingEntry) return;

        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            table.removeEntry(slot);
            player.sendMessage(ApexTheme.prefix("&cRemoved airdrop loot."));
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
            LockedAirdropLootTable.Entry entry, int totalWeight) {
        ItemStack display = entry.getItem().clone();
        ItemMeta meta = display.getItemMeta();
        if (meta == null) return display;

        double share = totalWeight <= 0
                ? 0.0D : entry.getWeight() * 100.0D / totalWeight;
        List<String> lore = meta.hasLore()
                ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
        lore.add("");
        lore.add(color("&7Weight: &d" + entry.getWeight()
                + " &8(&7" + String.format("%.1f", share) + "% of rolls&8)"));
        lore.add("");
        lore.add(color("&eLeft/Right: &7weight ±1"));
        lore.add(color("&eShift ±: &7weight ±5"));
        lore.add(color("&eDrop (Q): &7remove"));
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    private static ItemStack infoItem(LockedAirdropLootTable table, int entryCount) {
        ItemStack item = new ItemStack(Material.ENDER_CHEST);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.setDisplayName(color("&5&lLoot Rolls"));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&7Rolls per drop: &d" + table.getRolls()));
        lore.add(color("&7Configured items: &f" + entryCount));
        lore.add("");
        if (entryCount == 0) {
            lore.add(color("&7Empty table &8» &fenvoy legendary"));
            lore.add(color("&7fallback until you add items."));
        } else {
            lore.add(color("&7Weighted pulls fill the drop."));
            lore.add(color("&7Click the chest to explode loot."));
        }
        lore.add("");
        lore.add(color("&eLeft/Right: &7rolls ±1"));
        lore.add(color("&eShift ±: &7rolls ±3"));
        lore.add("");
        lore.add(color("&7Place an item from your cursor"));
        lore.add(color("&7on an empty slot to add it."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack glassPane() {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 10);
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
