package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.MobCoinManager;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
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
 * In-game MobShop catalog editor. Same tabs as the player shop.
 * Drop an item onto an empty slot to add. Click price, Q to remove.
 */
public final class MobShopAdminGUI implements Listener {

    private static final int SLOT_TAB_ARMOR = 12;
    private static final int SLOT_TAB_WEAPONS = 13;
    private static final int SLOT_TAB_UTIL = 14;
    private static final int SLOT_TAB_KEYS = 15;
    private static final int SLOT_RELOAD = 45;
    private static final int SLOT_HELP = 49;
    private static final int SLOT_ROTATE = 51;
    private static final int SLOT_PREVIEW = 53;

    public MobShopAdminGUI() {
    }

    public static final class Holder implements InventoryHolder {
        private final String tab;

        public Holder(String tab) {
            this.tab = tab;
        }

        public String getTab() {
            return tab;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static void open(Player player) {
        open(player, MobCoinManager.TAB_WEAPONS);
    }

    public static void open(Player player, String tab) {
        MobCoinManager manager = manager();
        if (manager == null) {
            player.sendMessage(ApexTheme.prefix("&cMobShop is not loaded."));
            return;
        }

        String resolved = MobCoinManager.normalizeTab(tab);
        Inventory inv = Bukkit.createInventory(new Holder(resolved), 54,
                GuiTitles.action("MOBSHOP", tabLabel(resolved)));

        fillChrome(inv);

        boolean armor = MobCoinManager.TAB_ARMOR.equals(resolved);
        boolean weapons = MobCoinManager.TAB_WEAPONS.equals(resolved);
        boolean util = MobCoinManager.TAB_UTIL.equals(resolved);
        boolean keys = MobCoinManager.TAB_KEYS.equals(resolved);

        inv.setItem(SLOT_TAB_ARMOR, tabItem(Material.DIAMOND_CHESTPLATE, "Armor", armor,
                "&7Always listed"));
        inv.setItem(SLOT_TAB_WEAPONS, tabItem(Material.DIAMOND_SWORD, "Weapons", weapons,
                "&7Books, blades, CE tokens"));
        inv.setItem(SLOT_TAB_UTIL, tabItem(Material.BLAZE_POWDER, "Util pool", util,
                "&7Rotating stock. Edits save,",
                "&7then this pool re-rolls."));
        inv.setItem(SLOT_TAB_KEYS, tabItem(Material.TRIPWIRE_HOOK, "Keys", keys,
                "&7Virtual crate keys"));

        List<MobCoinManager.ShopEntry> entries = manager.getCatalog(resolved);
        int[] slots = MobCoinManager.ITEM_SLOTS;
        for (int i = 0; i < slots.length; i++) {
            if (i < entries.size()) {
                inv.setItem(slots[i], entries.get(i).asAdminDisplayItem());
            } else {
                inv.setItem(slots[i], emptySlotItem());
            }
        }

        inv.setItem(SLOT_RELOAD, simpleItem(Material.REDSTONE, "&cReload mobshop.yml",
                "&7Re-read from disk.",
                "&7Unsaved file edits apply.",
                "",
                "&eClick to reload"));
        inv.setItem(SLOT_HELP, simpleItem(Material.BOOK, "&6Editor",
                "&7Drop an item on an empty slot to add.",
                "&7Cursor on a listing replaces it (keeps price).",
                "&7Left/Right price ±10. Shift ±50.",
                "&7Drop (Q) removes.",
                "",
                "&7Saves to &fmobshop.yml"));
        inv.setItem(SLOT_ROTATE, simpleItem(Material.WATCH, "&eRotate util now",
                "&7Re-picks the live Util tab",
                "&7from the pool.",
                "",
                "&eClick to rotate"));
        inv.setItem(SLOT_PREVIEW, simpleItem(Material.ENDER_CHEST, "&aPreview player shop",
                "&7Opens MobShop as players see it.",
                "",
                "&eClick to preview"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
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
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Inventory top = event.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof Holder)) return;

        Player player = (Player) event.getWhoClicked();
        Holder holder = (Holder) top.getHolder();
        MobCoinManager manager = manager();
        if (manager == null) {
            event.setCancelled(true);
            return;
        }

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
        String tab = holder.getTab();

        if (slot == SLOT_TAB_ARMOR) {
            open(player, MobCoinManager.TAB_ARMOR);
            return;
        }
        if (slot == SLOT_TAB_WEAPONS) {
            open(player, MobCoinManager.TAB_WEAPONS);
            return;
        }
        if (slot == SLOT_TAB_UTIL) {
            open(player, MobCoinManager.TAB_UTIL);
            return;
        }
        if (slot == SLOT_TAB_KEYS) {
            open(player, MobCoinManager.TAB_KEYS);
            return;
        }
        if (slot == SLOT_RELOAD) {
            if (manager.reloadCatalog()) {
                player.sendMessage(ApexTheme.prefix("&amobshop.yml reloaded."));
            } else {
                player.sendMessage(ApexTheme.prefix("&cCould not load mobshop.yml. Seed kept."));
            }
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            open(player, tab);
            return;
        }
        if (slot == SLOT_ROTATE) {
            manager.forceRotateUtil();
            player.sendMessage(ApexTheme.prefix("&eUtil stock rotated."));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.4f);
            open(player, tab);
            return;
        }
        if (slot == SLOT_PREVIEW || slot == SLOT_HELP) {
            if (slot == SLOT_PREVIEW) {
                player.closeInventory();
                manager.openShop(player, tab);
            }
            return;
        }

        int index = MobCoinManager.slotToEntry(slot);
        if (index < 0) return;

        ItemStack cursor = event.getCursor();
        boolean cursorItem = cursor != null && cursor.getType() != Material.AIR;
        int size = manager.catalogSize(tab);

        if (cursorItem && index >= size) {
            if (!manager.addListing(tab, cursor)) {
                player.sendMessage(ApexTheme.prefix("&cThat tab is full (21 listings)."));
                return;
            }
            event.setCursor(null);
            player.sendMessage(ApexTheme.prefix("&aAdded listing &7at 50 MobCoins. Click to change price."));
            player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1.0f, 1.6f);
            open(player, tab);
            return;
        }

        if (index >= size) return;

        if (cursorItem) {
            if (!manager.replaceListing(tab, index, cursor)) return;
            event.setCursor(null);
            player.sendMessage(ApexTheme.prefix("&aReplaced listing (price kept)."));
            player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1.0f, 1.4f);
            open(player, tab);
            return;
        }

        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            MobCoinManager.ShopEntry removed = manager.getListing(tab, index);
            manager.removeListing(tab, index);
            player.sendMessage(ApexTheme.prefix("&cRemoved &f"
                    + (removed != null ? removed.getName() : "listing") + "&c."));
            player.playSound(player.getLocation(), Sound.ITEM_BREAK, 0.6f, 1.2f);
            open(player, tab);
            return;
        }

        int delta;
        if (click == ClickType.SHIFT_LEFT) delta = 50;
        else if (click == ClickType.SHIFT_RIGHT) delta = -50;
        else if (click == ClickType.LEFT) delta = 10;
        else if (click == ClickType.RIGHT) delta = -10;
        else return;

        int cost = manager.adjustCost(tab, index, delta);
        if (cost < 0) return;
        player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.3f);
        open(player, tab);
    }

    private static MobCoinManager manager() {
        ApexCore plugin = ApexCore.getInstance();
        return plugin == null ? null : plugin.getMobCoinManager();
    }

    private static String tabLabel(String tab) {
        if (MobCoinManager.TAB_WEAPONS.equals(tab)) return "Weapons";
        if (MobCoinManager.TAB_UTIL.equals(tab)) return "Util";
        if (MobCoinManager.TAB_KEYS.equals(tab)) return "Keys";
        return "Armor";
    }

    private static void fillChrome(Inventory inv) {
        ItemStack dark = pane((short) 15);
        ItemStack border = pane((short) 7);
        ItemStack accent = pane((short) 4);
        ItemStack mid = pane((short) 8);
        for (int i = 0; i < 9; i++) inv.setItem(i, (i == 0 || i == 8) ? accent : border);
        for (int i = 45; i < 54; i++) inv.setItem(i, (i == 45 || i == 53) ? accent : border);
        for (int row = 1; row <= 4; row++) {
            inv.setItem(row * 9, mid);
            inv.setItem(row * 9 + 8, mid);
        }
        for (int row = 1; row <= 4; row++) {
            for (int col = 1; col <= 7; col++) {
                inv.setItem(row * 9 + col, dark);
            }
        }
    }

    private static ItemStack pane(short color) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, color);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack tabItem(Material mat, String label, boolean active, String... loreLine) {
        ItemStack item = new ItemStack(active ? Material.EMERALD : mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(active ? "&a&l▶ " + label : "&7" + label));
        List<String> lore = new ArrayList<>();
        for (String line : loreLine) lore.add(ChatUtil.color(line));
        if (!active) lore.add(ChatUtil.color("&7Click to switch."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack emptySlotItem() {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 8);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&7Empty listing"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7Drop an item here to add."));
        lore.add(ChatUtil.color("&8Starts at 50 MobCoins."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack simpleItem(Material mat, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lore = new ArrayList<>();
        for (String line : loreLines) lore.add(ChatUtil.color(line));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }
}
