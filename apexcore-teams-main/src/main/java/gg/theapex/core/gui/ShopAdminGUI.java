package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ShopManager;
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
import java.util.Map;

/**
 * Interactive main shop ($) admin console (handler-routed, same pattern as {@link MobShopAdminGUI}).
 */
public final class ShopAdminGUI implements Listener {

    public static final String MAIN_TITLE = color("&8\u00BB &a&lSHOP ADMIN &8\u00AB");
    public static final String PAGE_PREFIX = color("&8\u00BB &a&lSHOP EDITOR &8\u00AB &f");
    public static final String BM_TITLE = color("&8\u00BB &4&lBLACK MARKET SETTINGS &8\u00AB");

    private static final int[] VALID_SLOTS = ShopManager.getValidItemSlots();

    private static final String[] BM_PRICE_KEYS = {
            "custom-common", "custom-rare", "custom-legendary",
            "mystery-common", "mystery-rare", "mystery-legendary",
            "koth-starter", "stattrak-module", "vault-unlocker",
            "rename-token", "mobcoin-booster"
    };

    private static final String[] BM_PRICE_LABELS = {
            "Custom CE (Common)", "Custom CE (Rare)", "Custom CE (Legendary)",
            "Mystery Book (Common)", "Mystery Book (Rare)", "Mystery Book (Legendary)",
            "KoTH Flare", "StatTrak Module", "Vault Unlocker",
            "Rename Token", "MobCoin Booster"
    };

    private static final int[] BM_PRICE_SLOTS = {
            10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22
    };

    private final ApexCore plugin;

    public ShopAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static class MainHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class PageEditorHolder implements InventoryHolder {
        private final int page;
        private final int selectedSlot;

        public PageEditorHolder(int page, int selectedSlot) {
            this.page = page;
            this.selectedSlot = selectedSlot;
        }

        public int getPage() { return page; }
        public int getSelectedSlot() { return selectedSlot; }

        @Override public Inventory getInventory() { return null; }
    }

    public static class BlackMarketHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static void openMain(Player player) {
        ShopManager shop = ApexCore.getInstance().getShopManager();
        if (shop == null) {
            player.sendMessage(ApexTheme.prefix("&cShop is not loaded."));
            return;
        }

        Inventory inv = Bukkit.createInventory(new MainHolder(), 54, MAIN_TITLE);
        fillFrame(inv);

        inv.setItem(4, simpleItem(Material.EMERALD, "&a&lShop Control",
                "&7Page 1 listings: &f" + shop.getPageItems(1).size(),
                "&7Black market: &f" + (shop.isPageTwoBuiltinBlackMarket()
                        ? "Built-in (rotating)" : "YAML page2-items"),
                "&7Next BM rotation: &e" + formatDuration(
                        Math.max(0L, shop.getNextRotationTime() - System.currentTimeMillis())),
                "",
                "&7Pick an editor below."));

        inv.setItem(20, simpleItem(Material.CHEST, "&a&lPage 1 Editor",
                "&7Edit main shop listings.",
                "&7Listings: &f" + shop.getPageItems(1).size(),
                "",
                "&eClick to edit!"));

        inv.setItem(22, simpleItem(Material.NETHER_STAR, "&4&lBlack Market Settings",
                "&7Rotation hours, BM prices,",
                "&7force rotate, builtin toggle.",
                "",
                "&eClick to open!"));

        if (!shop.isPageTwoBuiltinBlackMarket()) {
            inv.setItem(24, simpleItem(Material.ENDER_CHEST, "&c&lPage 2 Editor",
                    "&7Edit YAML black market listings.",
                    "&7Listings: &f" + shop.getPageItems(2).size(),
                    "",
                    "&eClick to edit!"));
        }

        inv.setItem(31, simpleItem(Material.ENDER_CHEST, "&a&lPreview Player Shop",
                "&7Opens the live shop GUI",
                "&7exactly as players see it.",
                "",
                "&eClick to preview!"));

        inv.setItem(45, simpleItem(Material.REDSTONE, "&c&lReload shop.yml",
                "&7Re-read config from disk.",
                "&7Overwrites in-memory edits if",
                "&7the file changed externally."));
        inv.setItem(49, simpleItem(Material.BOOK, "&6&lEditor Help",
                "&7Page editor:",
                "&f• &7Left-click empty slot: select for add",
                "&f• &7Cursor item on slot: place/replace",
                "&f• &7Click inv item: place at selected slot",
                "&f• &7Left/Right: ±$10  &7Shift ±: ±$100",
                "&f• &7Middle: cycle stock  &7Drop: remove",
                "",
                "&7Black Market: edit global prices",
                "&7and rotation (not rotating slots)."));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    public static void openPageEditor(Player player, int page) {
        openPageEditor(player, page, -1);
    }

    public static void openPageEditor(Player player, int page, int selectedSlot) {
        ShopManager shop = ApexCore.getInstance().getShopManager();
        if (shop == null) return;

        Map<Integer, ShopManager.ShopItem> items = shop.getPageItems(page);
        String pageLabel = page == 1 ? "Page 1" : "Page 2";
        Inventory inv = Bukkit.createInventory(new PageEditorHolder(page, selectedSlot), 54,
                PAGE_PREFIX + pageLabel);

        fillFrame(inv);

        for (int slot : VALID_SLOTS) {
            ShopManager.ShopItem item = items.get(slot);
            if (item != null) {
                inv.setItem(slot, asAdminDisplayItem(page, slot, item, shop, slot == selectedSlot));
            } else {
                inv.setItem(slot, emptySlotItem(slot, slot == selectedSlot));
            }
        }

        inv.setItem(4, simpleItem(Material.BOOK, "&a&l" + pageLabel + " Editor",
                "&7Listings: &f" + items.size(),
                selectedSlot >= 0
                        ? "&7Selected slot: &e" + selectedSlot
                        : "&7Shift+Right a slot, then click inv item.",
                "",
                "&7Changes auto-save to shop.yml."));

        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to shop admin home"));
        inv.setItem(49, simpleItem(Material.EMERALD, "&a&lSaved",
                "&7Edits persist to shop.yml immediately."));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.1f);
    }

    public static void openBlackMarketSettings(Player player) {
        ShopManager shop = ApexCore.getInstance().getShopManager();
        if (shop == null) return;

        Inventory inv = Bukkit.createInventory(new BlackMarketHolder(), 54, BM_TITLE);
        fillFrame(inv);

        inv.setItem(4, simpleItem(Material.BOOK, "&4&lBlack Market Settings",
                "&7Builtin BM: &f" + (shop.isPageTwoBuiltinBlackMarket() ? "ON" : "OFF"),
                "&7Rotation: &f" + shop.getRotationHours() + "h",
                "&7Next rotation: &e" + formatDuration(
                        Math.max(0L, shop.getNextRotationTime() - System.currentTimeMillis())),
                "",
                "&7Click prices below to adjust."));

        inv.setItem(13, simpleItem(Material.WATCH, "&6&lRotation Timer",
                "&7Hours between BM rotations: &f" + shop.getRotationHours(),
                "",
                "&eLeft-click: &a+1 hour",
                "&eRight-click: &c-1 hour",
                "&eShift-left: &a+6 hours",
                "&eShift-right: &c-6 hours"));

        inv.setItem(31, simpleItem(Material.LEVER, "&e&lBuiltin Black Market",
                "&7Currently: &f" + (shop.isPageTwoBuiltinBlackMarket() ? "&aON" : "&cOFF"),
                "",
                "&7When ON, page 2 is code-generated",
                "&7and rotates on a timer.",
                "",
                "&eClick to toggle!"));

        inv.setItem(40, simpleItem(Material.NETHER_STAR, "&d&lForce BM Rotation",
                "&7Immediately regenerates the",
                "&7built-in black market stock.",
                "",
                "&eClick to rotate now!"));

        for (int i = 0; i < BM_PRICE_KEYS.length && i < BM_PRICE_SLOTS.length; i++) {
            String key = BM_PRICE_KEYS[i];
            String label = BM_PRICE_LABELS[i];
            double price = shop.getBlackMarketPrice(key);
            inv.setItem(BM_PRICE_SLOTS[i], simpleItem(Material.GOLD_INGOT, "&6" + label,
                    "&7Price: &a$" + (int) price,
                    "",
                    "&eLeft/Right: &7±$100",
                    "&eShift ±: &7±$1000"));
        }

        if (!shop.isPageTwoBuiltinBlackMarket()) {
            inv.setItem(24, simpleItem(Material.ENDER_CHEST, "&c&lPage 2 Editor",
                    "&7Edit YAML page2-items listings.",
                    "",
                    "&eClick to open!"));
        }

        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to shop admin home"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.0f);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top == null) return;
        InventoryHolder holder = top.getHolder();
        if (!isShopAdminHolder(holder)) return;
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
        if (top == null) return;
        InventoryHolder holder = top.getHolder();
        if (!isShopAdminHolder(holder)) return;

        Player player = (Player) event.getWhoClicked();
        ShopManager shop = plugin.getShopManager();
        if (shop == null) return;

        boolean inTop = event.getClickedInventory() != null && event.getClickedInventory().equals(top);

        if (!inTop) {
            if (holder instanceof PageEditorHolder) {
                event.setCancelled(true);
                PageEditorHolder pageHolder = (PageEditorHolder) holder;
                int selected = pageHolder.getSelectedSlot();
                if (selected < 0 || !shop.isShopItemSlot(selected)) {
                    player.sendMessage(ApexTheme.prefix("&cShift+Right-click a shop slot first."));
                    return;
                }
                ItemStack clicked = event.getCurrentItem();
                if (clicked == null || clicked.getType() == Material.AIR) return;
                String opReason = opLootReason(clicked);
                if (opReason != null) {
                    player.sendMessage(ApexTheme.prefix("&cShop editor caps at medium loot &8(&7" + opReason + "&8)&c."));
                    return;
                }
                shop.replacePageItemFromHeld(pageHolder.getPage(), selected, clicked);
                player.sendMessage(ApexTheme.prefix("&aUpdated slot &f" + selected + "&7 on page "
                        + pageHolder.getPage() + "."));
                player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.6f);
                openPageEditor(player, pageHolder.getPage(), selected);
            } else {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);
        int slot = event.getSlot();

        if (holder instanceof MainHolder) {
            handleMainClick(player, shop, slot);
        } else if (holder instanceof PageEditorHolder) {
            handlePageEditorClick(player, event, shop, (PageEditorHolder) holder, slot);
        } else if (holder instanceof BlackMarketHolder) {
            handleBlackMarketClick(player, event, shop, slot);
        }
    }

    private void handleMainClick(Player player, ShopManager shop, int slot) {
        switch (slot) {
            case 20:
                openPageEditor(player, 1);
                return;
            case 22:
                openBlackMarketSettings(player);
                return;
            case 24:
                if (!shop.isPageTwoBuiltinBlackMarket()) {
                    openPageEditor(player, 2);
                }
                return;
            case 31:
                player.closeInventory();
                shop.openShop(player, 1);
                return;
            case 45:
                shop.reloadShopFromFile();
                player.sendMessage(ApexTheme.prefix("&aReloaded shop.yml."));
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.6f, 1.2f);
                openMain(player);
                return;
            default:
                break;
        }
    }

    private void handlePageEditorClick(Player player, InventoryClickEvent event, ShopManager shop,
                                       PageEditorHolder holder, int slot) {
        int page = holder.getPage();
        int selected = holder.getSelectedSlot();

        if (slot == 45) {
            openMain(player);
            return;
        }

        if (!shop.isShopItemSlot(slot)) return;

        ClickType type = event.getClick();
        ShopManager.ShopItem item = shop.getItem(page, slot);
        ItemStack cursor = event.getCursor();

        if (cursor != null && cursor.getType() != Material.AIR) {
            String opReason = opLootReason(cursor);
            if (opReason != null) {
                player.sendMessage(ApexTheme.prefix("&cShop editor caps at medium loot &8(&7" + opReason + "&8)&c."));
                return;
            }
            shop.replacePageItemFromHeld(page, slot, cursor);
            event.setCursor(null);
            player.sendMessage(ApexTheme.prefix("&aUpdated slot &f" + slot + "&7 on page " + page + "."));
            player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.6f);
            openPageEditor(player, page, slot);
            return;
        }

        if (type == ClickType.LEFT && item == null) {
            openPageEditor(player, page, slot);
            player.sendMessage(ApexTheme.prefix("&7Selected slot &f" + slot
                    + "&7 — click an item in your inventory or use cursor."));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.5f);
            return;
        }

        if (type == ClickType.SHIFT_RIGHT && item == null) {
            openPageEditor(player, page, slot);
            player.sendMessage(ApexTheme.prefix("&7Selected slot &f" + slot
                    + "&7 — click an item in your inventory."));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.5f);
            return;
        }

        if (item == null) return;

        if (type == ClickType.DROP || type == ClickType.CONTROL_DROP) {
            shop.removePageItem(page, slot);
            player.sendMessage(ApexTheme.prefix("&cRemoved slot &f" + slot + "&7."));
            openPageEditor(player, page, selected == slot ? -1 : selected);
            return;
        }
        if (type == ClickType.MIDDLE) {
            shop.cyclePageItemStock(page, slot);
            ShopManager.ShopItem updated = shop.getItem(page, slot);
            String stockLabel = updated != null && updated.getMaxStock() > 0
                    ? String.valueOf(updated.getMaxStock()) : "Unlimited";
            player.sendMessage(ApexTheme.prefix("&7Stock for slot &f" + slot + "&7: &e" + stockLabel));
            openPageEditor(player, page, selected);
            return;
        }
        if (type == ClickType.SHIFT_LEFT) {
            shop.adjustPageItemPrice(page, slot, 100);
        } else if (type == ClickType.SHIFT_RIGHT) {
            shop.adjustPageItemPrice(page, slot, -100);
        } else if (type == ClickType.LEFT) {
            shop.adjustPageItemPrice(page, slot, 10);
        } else if (type == ClickType.RIGHT) {
            shop.adjustPageItemPrice(page, slot, -10);
        } else {
            return;
        }

        ShopManager.ShopItem updated = shop.getItem(page, slot);
        if (updated != null) {
            player.sendMessage(ApexTheme.prefix("&7Slot &f" + slot + "&7 price: &a$"
                    + (int) updated.getPrice()));
        }
        player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.3f);
        openPageEditor(player, page, selected);
    }

    private void handleBlackMarketClick(Player player, InventoryClickEvent event, ShopManager shop, int slot) {
        if (slot == 45) {
            openMain(player);
            return;
        }
        if (slot == 24 && !shop.isPageTwoBuiltinBlackMarket()) {
            openPageEditor(player, 2);
            return;
        }
        if (slot == 13) {
            adjustRotationHours(shop, event.getClick());
            openBlackMarketSettings(player);
            player.sendMessage(ApexTheme.prefix("&7Black market rotation interval updated."));
            return;
        }
        if (slot == 31) {
            shop.setPageTwoBuiltinBlackMarket(!shop.isPageTwoBuiltinBlackMarket());
            player.sendMessage(ApexTheme.prefix("&7Builtin black market: "
                    + (shop.isPageTwoBuiltinBlackMarket() ? "&aON" : "&cOFF")));
            openBlackMarketSettings(player);
            return;
        }
        if (slot == 40) {
            shop.forceRotateBlackMarket();
            player.sendMessage(ApexTheme.prefix("&aBlack market rotated."));
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.7f, 1.4f);
            openBlackMarketSettings(player);
            return;
        }

        String priceKey = slotToPriceKey(slot);
        if (priceKey == null) return;

        ClickType type = event.getClick();
        if (type == ClickType.SHIFT_LEFT) {
            shop.adjustBlackMarketPrice(priceKey, 1000);
        } else if (type == ClickType.SHIFT_RIGHT) {
            shop.adjustBlackMarketPrice(priceKey, -1000);
        } else if (type == ClickType.LEFT) {
            shop.adjustBlackMarketPrice(priceKey, 100);
        } else if (type == ClickType.RIGHT) {
            shop.adjustBlackMarketPrice(priceKey, -100);
        } else {
            return;
        }

        player.sendMessage(ApexTheme.prefix("&7" + labelForPriceKey(priceKey) + ": &a$"
                + (int) shop.getBlackMarketPrice(priceKey)));
        player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.3f);
        openBlackMarketSettings(player);
    }

    private static void adjustRotationHours(ShopManager shop, ClickType click) {
        long hours = shop.getRotationHours();
        if (click == ClickType.LEFT) hours++;
        else if (click == ClickType.RIGHT) hours = Math.max(1L, hours - 1);
        else if (click == ClickType.SHIFT_LEFT) hours += 6;
        else if (click == ClickType.SHIFT_RIGHT) hours = Math.max(1L, hours - 6);
        else return;
        shop.setRotationHours(hours);
    }

    private static String slotToPriceKey(int slot) {
        for (int i = 0; i < BM_PRICE_SLOTS.length && i < BM_PRICE_KEYS.length; i++) {
            if (BM_PRICE_SLOTS[i] == slot) return BM_PRICE_KEYS[i];
        }
        return null;
    }

    private static String labelForPriceKey(String key) {
        for (int i = 0; i < BM_PRICE_KEYS.length; i++) {
            if (BM_PRICE_KEYS[i].equals(key)) return BM_PRICE_LABELS[i];
        }
        return key;
    }

    private static ItemStack asAdminDisplayItem(int page, int slot, ShopManager.ShopItem item,
                                                ShopManager shop, boolean selected) {
        ItemStack display = item.getRealItem().clone();
        display.setAmount(Math.max(1, Math.min(64, display.getAmount())));
        ItemMeta meta = display.getItemMeta();
        if (meta == null) return display;

        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add("");
        lore.add(color("&8Slot: &f" + slot));
        lore.add(color("&7Price: &a$" + (int) item.getPrice()));

        int stock = shop.getStock(page, slot);
        if (item.getMaxStock() > 0) {
            if (stock < 0) stock = item.getMaxStock();
            lore.add(color("&7Stock: &e" + stock + " max"));
        } else {
            lore.add(color("&7Stock: &aUnlimited"));
        }
        if (item.getMysteryTier() != null) {
            lore.add(color("&dMystery: &f" + item.getMysteryTier()));
        }
        if (item.isConsoleDelivery()) {
            lore.add(color("&eConsole delivery"));
        }
        if (selected) {
            lore.add(color("&a&lSELECTED"));
        }
        lore.add("");
        lore.add(color("&eLeft/Right: &7±$10"));
        lore.add(color("&eShift ±: &7±$100"));
        lore.add(color("&eMiddle: &7cycle stock"));
        lore.add(color("&eLeft-click empty: &7select slot"));
        lore.add(color("&eCursor on slot: &7place/replace"));
        lore.add(color("&eDrop (Q): &7remove"));
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    private static ItemStack emptySlotItem(int slot, boolean selected) {
        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 8);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color("&7Empty Slot &f" + slot));
            List<String> lore = new ArrayList<>();
            lore.add(color("&7Left-click or Shift+Right to select"));
            lore.add(color("&7Then click inv item to add"));
            if (selected) lore.add(color("&a&lSELECTED"));
            meta.setLore(lore);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    /**
     * "Medium loot max" gate for the shop editor — returns a reason string when
     * the item is too strong to be sold in the shop, or null when it's allowed.
     * Blocked: any vanilla enchant above level 3, and Legendary custom enchants.
     */
    private static String opLootReason(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return null;
        for (Map.Entry<org.bukkit.enchantments.Enchantment, Integer> entry : item.getEnchantments().entrySet()) {
            if (entry.getValue() != null && entry.getValue() > 3) {
                return entry.getKey().getName().toLowerCase() + " " + entry.getValue() + " is above medium tier";
            }
        }
        if (item.hasItemMeta() && item.getItemMeta().hasLore()) {
            for (String line : item.getItemMeta().getLore()) {
                String clean = ChatColor.stripColor(line).trim();
                for (gg.theapex.core.enums.ApexEnchant ce : gg.theapex.core.enums.ApexEnchant.values()) {
                    if (ce.getRarity() == gg.theapex.core.enums.ApexEnchant.EnchantRarity.LEGENDARY
                            && clean.startsWith(ce.getDisplayName())) {
                        return "legendary enchant " + ce.getDisplayName();
                    }
                }
            }
        }
        return null;
    }

    private static boolean isShopAdminHolder(InventoryHolder holder) {
        return holder instanceof MainHolder
                || holder instanceof PageEditorHolder
                || holder instanceof BlackMarketHolder;
    }

    private static ItemStack simpleItem(Material mat, String displayName, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        meta.setDisplayName(color(displayName));
        if (lore != null && lore.length > 0) {
            List<String> lines = new ArrayList<>();
            for (String l : lore) lines.add(color(l));
            meta.setLore(lines);
        }
        it.setItemMeta(meta);
        return it;
    }

    private static void fillFrame(Inventory inv) {
        ItemStack gold = glassPane((short) 1);
        ItemStack black = glassPane((short) 15);
        ItemStack gray = glassPane((short) 7);
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            boolean top = i < 9;
            boolean bot = i >= size - 9;
            boolean side = i % 9 == 0 || i % 9 == 8;
            boolean corner = i == 0 || i == 8 || i == size - 9 || i == size - 1;
            if (corner) inv.setItem(i, gold);
            else if (top || bot) inv.setItem(i, black);
            else if (side) inv.setItem(i, gray);
        }
    }

    private static ItemStack glassPane(short data) {
        ItemStack it = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = it.getItemMeta();
        if (m != null) {
            m.setDisplayName(" ");
            it.setItemMeta(m);
        }
        return it;
    }

    private static String formatDuration(long ms) {
        long totalSec = Math.max(0, ms / 1000L);
        long hours = totalSec / 3600L;
        long minutes = (totalSec % 3600L) / 60L;
        if (hours > 0) return hours + "h " + String.format("%02dm", minutes);
        if (minutes > 0) return minutes + "m";
        return totalSec + "s";
    }

    private static String color(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }
}
