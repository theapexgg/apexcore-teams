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
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * In-game editor for locked airdrop loot and daily times ({@code /airdrop edit}).
 */
public final class LockedAirdropLootAdminGUI implements Listener {

    private static final String LOOT_TITLE = color("&8» &5&lAIRDROP LOOT &8«");
    private static final String SCHED_TITLE = color("&8» &5&lAIRDROP TIMES &8«");
    private static final int MAX_ENTRIES = 45;
    private static final int INFO_SLOT = 49;
    private static final int SCHEDULE_SLOT = 45;

    private static final int[] TIME_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final int SCHED_BACK = 45;
    private static final int SCHED_WARN = 47;
    private static final int SCHED_ADD = 49;
    private static final int SCHED_LOCK = 51;

    private static final Map<UUID, Boolean> AWAITING_TIME = new HashMap<UUID, Boolean>();

    private final ApexCore plugin;

    public LockedAirdropLootAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static final class Holder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class ScheduleHolder implements InventoryHolder {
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

        Inventory inventory = Bukkit.createInventory(new Holder(), 54, LOOT_TITLE);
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
        inventory.setItem(SCHEDULE_SLOT, scheduleShortcut());
        inventory.setItem(INFO_SLOT, infoItem(table, entries.size()));

        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6F, 1.2F);
    }

    public static void openSchedule(Player player) {
        LockedAirdropManager manager = manager();
        if (manager == null) {
            player.sendMessage(ApexTheme.prefix("&cAirdrop is not loaded."));
            return;
        }

        Inventory inventory = Bukkit.createInventory(new ScheduleHolder(), 54, SCHED_TITLE);
        for (int slot = 0; slot < 54; slot++) {
            inventory.setItem(slot, glassPane());
        }

        List<String> times = manager.getTimes();
        for (int i = 0; i < TIME_SLOTS.length && i < times.size(); i++) {
            String time = times.get(i);
            inventory.setItem(TIME_SLOTS[i], icon(Material.WATCH, "&e&l" + time,
                    "&7Daily drop (" + manager.getTimezone() + ")",
                    "",
                    "&cClick to remove"));
        }

        inventory.setItem(SCHED_BACK, icon(Material.ARROW, "&7&lBack",
                "&7Return to loot editor"));
        inventory.setItem(SCHED_WARN, icon(Material.REDSTONE_TORCH_ON, "&c&lWarn",
                "&7Announce before drop: &f" + manager.getWarnSeconds() + "s",
                "",
                "&aLeft &7+15s &8| &cRight &7-15s",
                "&aShift-L &7+60s &8| &cShift-R &7-60s"));
        inventory.setItem(SCHED_ADD, icon(Material.EMERALD, "&a&lAdd time",
                "&7Type &fHH:mm &7in chat (24-hour).",
                "&7Example: &f20:15",
                "",
                "&7Next drop: &f" + manager.formatNextDrop(),
                "",
                "&aClick"));
        inventory.setItem(SCHED_LOCK, icon(Material.ENDER_CHEST, "&5&lSeal",
                "&7Locked after landing: &f" + manager.getLockSeconds() + "s",
                "",
                "&aLeft &7+5s &8| &cRight &7-5s",
                "&aShift-L &7+15s &8| &cShift-R &7-15s"));

        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.CLICK, 0.4F, 1.2F);
    }

    private static LockedAirdropLootTable lootTable() {
        LockedAirdropManager manager = manager();
        return manager == null ? null : manager.getLootTable();
    }

    private static LockedAirdropManager manager() {
        return ApexCore.getInstance().getLockedAirdropManager();
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top == null) return;
        if (!(top.getHolder() instanceof Holder) && !(top.getHolder() instanceof ScheduleHolder)) {
            return;
        }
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
        if (top == null) return;

        Player player = (Player) event.getWhoClicked();
        if (top.getHolder() instanceof ScheduleHolder) {
            handleScheduleClick(event, player, top);
            return;
        }
        if (!(top.getHolder() instanceof Holder)) return;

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

        if (slot == SCHEDULE_SLOT) {
            openSchedule(player);
            return;
        }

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

    private void handleScheduleClick(InventoryClickEvent event, Player player, Inventory top) {
        boolean clickedTop = event.getClickedInventory() != null
                && event.getClickedInventory().equals(top);
        event.setCancelled(true);
        if (!clickedTop) return;

        LockedAirdropManager manager = manager();
        if (manager == null) return;

        int slot = event.getSlot();
        ClickType click = event.getClick();

        if (slot == SCHED_BACK) {
            open(player);
            return;
        }
        if (slot == SCHED_ADD) {
            AWAITING_TIME.put(player.getUniqueId(), Boolean.TRUE);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&7Type a time as &fHH:mm &7(e.g. &f20:15&7). &cType cancel to abort."));
            return;
        }
        if (slot == SCHED_WARN) {
            int delta = adjustAmount(click, 15, 60);
            if (delta == 0) return;
            manager.setWarnSeconds(manager.getWarnSeconds() + delta);
            player.sendMessage(ApexTheme.prefix("&7Warn: &f" + manager.getWarnSeconds() + "s"));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5F, 1.3F);
            openSchedule(player);
            return;
        }
        if (slot == SCHED_LOCK) {
            int delta = adjustAmount(click, 5, 15);
            if (delta == 0) return;
            manager.setLockSeconds(manager.getLockSeconds() + delta);
            player.sendMessage(ApexTheme.prefix("&7Seal: &f" + manager.getLockSeconds() + "s"));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5F, 1.3F);
            openSchedule(player);
            return;
        }

        List<String> times = manager.getTimes();
        for (int i = 0; i < TIME_SLOTS.length && i < times.size(); i++) {
            if (TIME_SLOTS[i] != slot) continue;
            String time = times.get(i);
            manager.removeTime(time);
            player.sendMessage(ApexTheme.prefix("&cRemoved &f" + time + "&c."));
            player.playSound(player.getLocation(), Sound.ITEM_BREAK, 0.5F, 1.1F);
            openSchedule(player);
            return;
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        final Player player = event.getPlayer();
        if (!Boolean.TRUE.equals(AWAITING_TIME.get(player.getUniqueId()))) return;

        event.setCancelled(true);
        final String msg = event.getMessage() != null ? event.getMessage().trim() : "";
        AWAITING_TIME.remove(player.getUniqueId());

        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (msg.equalsIgnoreCase("cancel")) {
                    player.sendMessage(ApexTheme.prefix("&cCancelled."));
                    openSchedule(player);
                    return;
                }
                LockedAirdropManager manager = manager();
                if (manager != null && manager.addTime(msg)) {
                    player.sendMessage(ApexTheme.prefix("&aAdded &f"
                            + LockedAirdropManager.normalizeTime(msg) + "&a."));
                    player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.4F, 1.4F);
                } else {
                    player.sendMessage(ApexTheme.prefix("&cCould not add that time. Use HH:mm (e.g. 20:15)."));
                    player.playSound(player.getLocation(), Sound.NOTE_BASS, 1.0F, 0.5F);
                }
                openSchedule(player);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        AWAITING_TIME.remove(event.getPlayer().getUniqueId());
    }

    private static int adjustAmount(ClickType click, int primary, int secondary) {
        if (click == ClickType.LEFT) return primary;
        if (click == ClickType.RIGHT) return -primary;
        if (click == ClickType.SHIFT_LEFT) return secondary;
        if (click == ClickType.SHIFT_RIGHT) return -secondary;
        return 0;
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
        lore.add(color("&7This table fills the drop."));
        lore.add(color("&7Rolls per drop: &d" + table.getRolls()));
        lore.add(color("&7Configured items: &f" + entryCount));
        lore.add("");
        if (entryCount == 0) {
            lore.add(color("&7Empty table &8» &fenvoy jackpot"));
            lore.add(color("&7fallback until you add items."));
        } else {
            lore.add(color("&7Weighted pulls fill the crate."));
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

    private static ItemStack scheduleShortcut() {
        LockedAirdropManager manager = manager();
        String next = manager == null ? "—" : manager.formatNextDrop();
        int slots = manager == null ? 0 : manager.getTimes().size();
        return icon(Material.WATCH, "&e&lSchedule",
                "&7Daily drop times.",
                "&7Slots: &f" + slots,
                "&7Next: &f" + next,
                "",
                "&eClick to edit");
    }

    private static ItemStack icon(Material mat, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat, 1);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(color(name));
        List<String> lore = new ArrayList<String>();
        for (int i = 0; i < loreLines.length; i++) {
            lore.add(color(loreLines[i]));
        }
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
