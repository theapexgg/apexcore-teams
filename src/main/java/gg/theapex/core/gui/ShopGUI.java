package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ShopManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * Player-facing dollar shop GUI.
 * Page 1 = items; page 2 = mid-tier vanilla books plus last-resort custom enchants.
 */
public final class ShopGUI implements Listener {

    /** Top-row chrome — keeps item grid slots 10-16 free for listings. */
    private static final int SLOT_BALANCE = 2;
    private static final int SLOT_DISCOUNT = 6;
    private static final int SLOT_PAGE_ITEMS = 45;
    private static final int SLOT_PAGE_ENCHANTS = 53;

    private final ApexCore plugin;

    public ShopGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static class ShopHolder implements InventoryHolder {
        private final int page;

        public ShopHolder(int page) {
            this.page = page;
        }

        public int getPage() {
            return page;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static void open(ApexCore plugin, Player player, int page) {
        ShopManager shop = plugin.getShopManager();
        if (shop == null) return;
        if (page != 2) page = 1;

        player.openInventory(buildInventory(plugin, player, page));
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    private static Inventory buildInventory(ApexCore plugin, Player player, int page) {
        ShopManager shop = plugin.getShopManager();
        String title = page == 2 ? ShopManager.TITLE_PAGE_2 : ShopManager.TITLE_PAGE_1;
        Inventory inv = Bukkit.createInventory(new ShopHolder(page), 54, title);

        fillFrame(inv);

        int discountPercent = shop.getDiscountPercent(player);

        inv.setItem(SLOT_BALANCE, balanceItem(plugin, player));

        if (discountPercent > 0) {
            inv.setItem(SLOT_DISCOUNT, discountItem(discountPercent));
        }

        Map<Integer, ShopManager.ShopItem> items = shop.getPageItems(page);
        for (Map.Entry<Integer, ShopManager.ShopItem> entry : items.entrySet()) {
            int slot = entry.getKey();
            if (!shop.isShopItemSlot(slot) || isChromeSlot(slot, discountPercent)) continue;
            int currentStock = shop.getStock(page, slot);
            inv.setItem(slot, entry.getValue().getDisplayStack(discountPercent, currentStock));
        }

        inv.setItem(SLOT_PAGE_ITEMS, navItem(Material.CHEST, page == 1,
                "&e&lItem Shop",
                "&7P3 gear, pots, pearls,",
                "&7and fight restock.",
                "",
                page == 1 ? "&aYou are here" : "&eClick to open"));
        inv.setItem(SLOT_PAGE_ENCHANTS, navItem(Material.ENCHANTED_BOOK, page == 2,
                "&e&lEnchant Shop",
                "&7Mid-tier vanilla books",
                "&7and last-resort custom enchants.",
                "",
                page == 2 ? "&aYou are here" : "&eClick to open"));

        return inv;
    }

    @EventHandler
    public void onShopClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof ShopHolder)) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        ShopHolder holder = (ShopHolder) event.getInventory().getHolder();
        int page = holder.getPage() == 2 ? 2 : 1;

        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
            return;
        }

        int slot = event.getSlot();
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR
                || clicked.getType() == Material.STAINED_GLASS_PANE) {
            return;
        }

        if (slot == SLOT_PAGE_ITEMS) {
            if (page != 1) {
                player.playSound(player.getLocation(), Sound.CLICK, 1f, 1f);
                open(plugin, player, 1);
            }
            return;
        }
        if (slot == SLOT_PAGE_ENCHANTS) {
            if (page != 2) {
                player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.2f);
                open(plugin, player, 2);
            }
            return;
        }

        ShopManager shop = plugin.getShopManager();
        ShopManager.ShopItem shopItem = shop.getItem(page, slot);
        if (shopItem == null) return;

        int currentStock = shop.getStock(page, slot);
        if (currentStock == 0) {
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cThis item is sold out!"));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        double finalPrice = shop.getDiscountedPrice(player, shopItem.getPrice());
        double balance = plugin.getEconomyManager().getBalance(player);

        if (balance < finalPrice) {
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cInsufficient funds. You need &f$"
                    + (int) finalPrice + "&c."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (!shopItem.isConsoleDelivery() && player.getInventory().firstEmpty() == -1) {
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cInventory full."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (!shop.tryConsumeStock(page, slot)) {
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cThis item just sold out!"));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (!plugin.getEconomyManager().withdraw(player, finalPrice)) {
            shop.restoreStock(page, slot);
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cPurchase failed — insufficient funds."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            open(plugin, player, page);
            return;
        }

        if (shopItem.isConsoleDelivery()) {
            List<String> cmds = shopItem.getConsoleCommands();
            for (String cmd : cmds) {
                if (cmd == null || cmd.trim().isEmpty()) continue;
                String formatted = cmd.replace("%player%", player.getName()).trim();
                try {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), formatted);
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.SEVERE, "[Shop] Console reward command failed: " + formatted, t);
                }
            }
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&aPurchase complete &8(&f$"
                    + (int) finalPrice + "&8)&a."));
        } else if (shopItem.getMysteryTier() != null) {
            ItemStack revealed = shop.resolveMysteryBook(shopItem.getMysteryTier());
            StackableItemUtil.giveToPlayer(player, revealed);
            String revealedName = revealed.hasItemMeta() && revealed.getItemMeta().hasDisplayName()
                    ? revealed.getItemMeta().getDisplayName()
                    : shopItem.getMysteryTier() + " CE";
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&7Last-resort roll: ")
                    + revealedName + ChatUtil.color("&7."));
        } else {
            StackableItemUtil.giveToPlayer(player, shopItem.getRealItem());
            player.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&aPurchased for &f$"
                    + (int) finalPrice + "&a."));
        }

        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.5f);
        open(plugin, player, page);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onShopDrag(InventoryDragEvent event) {
        if (event.getView() == null) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof ShopHolder)) return;

        int top = event.getView().getTopInventory().getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < top) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private static void fillFrame(Inventory inv) {
        ItemStack dark = pane((short) 15, " ");
        ItemStack border = pane((short) 7, " ");
        ItemStack accent = pane((short) 4, " ");
        ItemStack mid = pane((short) 8, " ");

        for (int i = 0; i < 9; i++) {
            inv.setItem(i, (i == 0 || i == 8) ? accent : border);
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, (i == 45 || i == 53) ? accent : border);
        }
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

    private static ItemStack pane(short colorData, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, colorData);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack balanceItem(ApexCore plugin, Player player) {
        ItemStack item = new ItemStack(Material.GOLD_NUGGET);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lYour Balance"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        lore.add(ChatUtil.color("  &a$" + (int) plugin.getEconomyManager().getBalance(player)));
        lore.add(ChatUtil.color("&8&m─────────────────"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack discountItem(int percent) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&e&lRank Discount"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        lore.add(ChatUtil.color("  &e" + percent + "% &7off all items"));
        lore.add(ChatUtil.color("  &8(Rank perk)"));
        lore.add(ChatUtil.color("&8&m─────────────────"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack navItem(Material mat, boolean current, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        for (String line : loreLines) {
            lore.add(ChatUtil.color(line));
        }
        lore.add(ChatUtil.color("&8&m─────────────────"));
        meta.setLore(lore);
        if (meta instanceof EnchantmentStorageMeta) {
            EnchantmentStorageMeta storage = (EnchantmentStorageMeta) meta;
            if (!storage.hasStoredEnchants()) {
                storage.addStoredEnchant(Enchantment.DURABILITY, 1, true);
            }
            storage.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_POTION_EFFECTS);
        }
        if (current) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        item.setItemMeta(meta);
        return item;
    }

    private static boolean isChromeSlot(int slot, int discountPercent) {
        if (slot == SLOT_BALANCE) return true;
        if (slot == SLOT_PAGE_ITEMS || slot == SLOT_PAGE_ENCHANTS) return true;
        return slot == SLOT_DISCOUNT && discountPercent > 0;
    }
}
