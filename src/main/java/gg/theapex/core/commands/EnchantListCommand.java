package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.managers.ShopManager;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.CustomEnchantUtil;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class EnchantListCommand implements CommandExecutor, Listener, TabCompleter {

    private final ApexCore plugin;

    /** Prefix for all /ce browse pages — used by GUIListener.startsWith. */
    public static final String TITLE = GuiTitles.action("ENCHANTS");

    private static final int SLOT_RECYCLE = 45;
    /** Bottom-right how-to book — 49 is the Rare shop slot. */
    private static final int SLOT_INFO = 53;

    /** Bottom-row shop slots: Common / Rare / Legendary mystery books. */
    public static final int SLOT_BUY_COMMON = 47;
    public static final int SLOT_BUY_RARE = 49;
    public static final int SLOT_BUY_LEGENDARY = 51;

    // Cached inventories (O(1) open, no GC per player)
    private final Inventory[] cachedTierMenus = new Inventory[3];
    private final Map<UUID, Long> buyClickCooldown = new ConcurrentHashMap<>();

    public EnchantListCommand(ApexCore plugin) {
        this.plugin = plugin;
        buildCachedMenus();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // Admin console: /ce editor | /ce admin | /ce gui
        if (args.length >= 1 && (args[0].equalsIgnoreCase("editor")
                || args[0].equalsIgnoreCase("admin")
                || args[0].equalsIgnoreCase("gui"))) {
            if (!sender.hasPermission("apex.admin")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            if (plugin.getEnchantEditorGUI() != null) {
                plugin.getEnchantEditorGUI().openHub((Player) sender);
            } else {
                sender.sendMessage(ChatColor.RED + "CE editor is not loaded.");
            }
            return true;
        }

        // Recycle is CE-menu only — do not open from /ce recycle
        if (args.length >= 1 && (args[0].equalsIgnoreCase("recycle") || args[0].equalsIgnoreCase("salvage"))) {
            if (sender instanceof Player) {
                Player p = (Player) sender;
                p.sendMessage(ChatUtil.channel("ENCHANT")
                        + ChatUtil.color("&7Open &e/ce &7and click Recycle."));
            } else {
                sender.sendMessage("Recycle is the hopper on the /ce menu.");
            }
            return true;
        }

        // Admin utility: /ce table add|remove|list  (look at an enchantment table)
        if (args.length >= 1 && args[0].equalsIgnoreCase("table")) {
            if (!sender.hasPermission("apex.admin")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            Player player = (Player) sender;
            String sub = args.length >= 2 ? args[1].toLowerCase() : "list";
            if ("list".equals(sub)) {
                List<org.bukkit.Location> tables = plugin.getEnchantManager().getTables();
                player.sendMessage(ChatUtil.channel("ENCHANT")
                        + ChatUtil.color("&7Enchanter tables &8» &f" + tables.size()));
                for (org.bukkit.Location loc : tables) {
                    player.sendMessage(ChatUtil.color("  &8» &7" + loc.getWorld().getName()
                            + " " + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ()));
                }
                return true;
            }
            @SuppressWarnings("deprecation")
            org.bukkit.block.Block target = player.getTargetBlock((java.util.HashSet<Byte>) null, 6);
            if (target == null || target.getType() != org.bukkit.Material.ENCHANTMENT_TABLE) {
                player.sendMessage(ChatUtil.channel("ENCHANT")
                        + ChatUtil.color("&cLook at an Enchantment Table within 6 blocks."));
                return true;
            }
            if ("add".equals(sub)) {
                if (plugin.getEnchantManager().addTable(target.getLocation())) {
                    player.sendMessage(ChatUtil.channel("ENCHANT")
                            + ChatUtil.color("&aRegistered Enchanter table."));
                } else {
                    player.sendMessage(ChatUtil.channel("ENCHANT")
                            + ChatUtil.color("&eThat table is already registered."));
                }
                return true;
            }
            if ("remove".equals(sub)) {
                if (plugin.getEnchantManager().removeTable(target.getLocation())) {
                    player.sendMessage(ChatUtil.channel("ENCHANT")
                            + ChatUtil.color("&aUnregistered Enchanter table."));
                } else {
                    player.sendMessage(ChatUtil.channel("ENCHANT")
                            + ChatUtil.color("&eThat table was not registered."));
                }
                return true;
            }
            player.sendMessage(ChatUtil.channel("ENCHANT")
                    + ChatUtil.color("&cUsage: /" + label + " table <add|remove|list>"));
            return true;
        }

        // Admin utility: /ce give <player> <enchant> <level>
        if (args.length >= 1 && args[0].equalsIgnoreCase("give")) {
            if (!sender.hasPermission("apex.admin")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 4) {
                sender.sendMessage(ChatColor.RED + "Usage: /" + label + " give <player> <enchant> <level>");
                return true;
            }

            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "Player not found.");
                return true;
            }

            ApexEnchant selected = resolveEnchant(args[2]);
            if (selected == null) {
                sender.sendMessage(ChatColor.RED + "Invalid enchant. Use enum name or display name.");
                return true;
            }

            int level;
            try {
                level = Integer.parseInt(args[3]);
            } catch (NumberFormatException ex) {
                sender.sendMessage(ChatColor.RED + "Level must be a number.");
                return true;
            }
            level = Math.max(1, Math.min(level, selected.getMaxLevel()));

            plugin.getEnchantManager().giveBook(target, selected, level);

            String name = selected.getDisplayName(level);
            sender.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&aGave ")
                    + selected.getRarity().getColor() + name
                    + ChatUtil.color(" &ato " + target.getName()));
            if (!(sender instanceof ConsoleCommandSender) && !sender.equals(target)) {
                target.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&aReceived ")
                        + selected.getRarity().getColor() + name);
            }
            return true;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Usage: /" + label + " give <player> <enchant> <level>");
            return true;
        }
        openEnchantMenu((Player) sender, 1);
        return true;
    }

    /** Open a specific tier page (1=Common, 2=Rare, 3=Legendary). */
    public void openEnchantMenu(Player p, int page) {
        if (page < 1 || page > 3) page = 1;
        Inventory src = cachedTierMenus[page - 1];
        Inventory inv = Bukkit.createInventory(null, src.getSize(), src.getTitle());
        inv.setContents(src.getContents());
        overlayBuyButtons(inv, p);
        p.openInventory(inv);
    }

    /**
     * Buy a mystery book of the given tier (1=Common, 2=Rare, 3=Legendary)
     * using shop mystery-book prices and rank discount.
     */
    public void buyBook(Player p, int tier) {
        if (p == null || tier < 1 || tier > 3) return;

        long now = System.currentTimeMillis();
        Long last = buyClickCooldown.get(p.getUniqueId());
        if (last != null && now - last < 250L) return;
        buyClickCooldown.put(p.getUniqueId(), now);

        double price = getMysteryBookPrice(p, tier);
        String tierName = getTierName(tier);
        ChatColor tierColor = rarityColor(tier);

        if (plugin.getEconomyManager() == null || !plugin.getEconomyManager().has(p, price)) {
            p.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&cYou need "
                    + ApexTypography.money(price) + "&c for this book."));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }
        if (p.getInventory().firstEmpty() == -1) {
            p.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&cYour inventory is full."));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (!plugin.getEconomyManager().withdraw(p, price)) {
            p.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&cPurchase failed."));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        ItemStack book = plugin.getItemManager().getMysteryBook(tierName);
        p.getInventory().addItem(book);
        p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1.5f);
        p.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&aPurchased a "
                + tierColor + tierName + " Book &8(" + ApexTypography.money(price) + "&8)&a."));
        p.updateInventory();
    }

    public static int getRecycleSlot() {
        return SLOT_RECYCLE;
    }

    // =========================================================
    // GUI CLICK — Tab switching (kept for completeness; GUIListener is live handler)
    // =========================================================
    @EventHandler
    public void onTabClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        String title = e.getInventory().getTitle();
        if (title == null || !title.startsWith(TITLE)) return;

        e.setCancelled(true);
        if (e.getRawSlot() >= e.getInventory().getSize()) return;

        Player p = (Player) e.getWhoClicked();
        int slot = e.getRawSlot();

        if ((e.getClick() == ClickType.SHIFT_LEFT || e.getClick() == ClickType.SHIFT_RIGHT)
                && p.hasPermission("apex.admin")) {
            ItemStack clicked = e.getCurrentItem();
            if (clicked != null && clicked.getType() == Material.ENCHANTED_BOOK
                    && clicked.hasItemMeta() && clicked.getItemMeta().hasDisplayName()) {
                ApexEnchant selected = resolveEnchantFromIcon(clicked);
                if (selected != null) {
                    int level = selected.getMaxLevel();
                    ItemStack book = plugin.getEnchantManager().createSecureBook(selected, level);
                    if (p.getInventory().firstEmpty() == -1) {
                        p.getWorld().dropItemNaturally(p.getLocation(), book);
                    } else {
                        p.getInventory().addItem(book);
                    }
                    p.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&aReceived ")
                            + selected.getRarity().getColor() + selected.getDisplayName(level));
                    p.updateInventory();
                    return;
                }
            }
        }

        handleMenuClick(p, slot);
    }

    /** Tab switch, mystery-book purchase, or recycle. Called from {@link gg.theapex.core.listeners.GUIListener}. */
    public void handleMenuClick(Player p, int slot) {
        if (slot == 11) openEnchantMenu(p, 1);
        else if (slot == 13) openEnchantMenu(p, 2);
        else if (slot == 15) openEnchantMenu(p, 3);
        else if (slot == SLOT_BUY_COMMON) buyBook(p, 1);
        else if (slot == SLOT_BUY_RARE) buyBook(p, 2);
        else if (slot == SLOT_BUY_LEGENDARY) buyBook(p, 3);
        else if (slot == SLOT_RECYCLE && plugin.getEnchantRecycleGUI() != null) {
            plugin.getEnchantRecycleGUI().open(p);
        }
    }

    // =========================================================
    // CACHING LOGIC
    // =========================================================

    private void buildCachedMenus() {
        for (int tier = 1; tier <= 3; tier++) {
            Inventory inv = Bukkit.createInventory(null, 54, GuiTitles.action("ENCHANTS", getTierName(tier)));

            ItemStack soft = createGlass(8, " ");
            ItemStack hard = createGlass(15, " ");
            for (int i = 0; i < 54; i++) inv.setItem(i, soft);
            int[] edges = {
                    0, 1, 2, 3, 4, 5, 6, 7, 8,
                    9, 17,
                    18, 26,
                    27, 35,
                    36, 37, 38, 39, 40, 41, 42, 43, 44,
                    46, 47, 48, 50, 51, 52, 53
            };
            for (int s : edges) inv.setItem(s, hard);

            inv.setItem(11, createTabItem("&a&lCOMMON", Material.STAINED_GLASS_PANE, 5, tier == 1));
            inv.setItem(13, createTabItem("&e&lRARE", Material.STAINED_GLASS_PANE, 4, tier == 2));
            inv.setItem(15, createTabItem("&6&lLEGENDARY", Material.STAINED_GLASS_PANE, 1, tier == 3));

            int[] slots = {20, 21, 22, 23, 24, 29, 30, 31, 32, 33, 38, 39, 40, 41, 42};
            int slotIndex = 0;

            for (ApexEnchant e : ApexEnchant.values()) {
                if (e.getRarityTier() == tier && slotIndex < slots.length) {
                    inv.setItem(slots[slotIndex++], createEnchantIcon(e));
                }
            }

            inv.setItem(SLOT_RECYCLE, createRecycleButton());
            inv.setItem(SLOT_INFO, createInfoItem());

            cachedTierMenus[tier - 1] = inv;
        }
    }

    // =========================================================
    // ITEM HELPERS
    // =========================================================

    private static ItemStack createRecycleButton() {
        ItemStack item = new ItemStack(Material.HOPPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lRecycle"));
        meta.setLore(Arrays.asList(
                ChatUtil.color("&8Dump leftover CEs"),
                "",
                ChatUtil.color("&7Scrap unused books or CE gear for a bit of &eXP&7."),
                "",
                ChatUtil.color("&eClick to open.")
        ));
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack createInfoItem() {
        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta im = info.getItemMeta();
        im.setDisplayName(ChatUtil.color("&e&lHow to Get Books"));
        im.setLore(Arrays.asList(
                ChatUtil.color("&8Enchanting"),
                "",
                ChatUtil.color("&7Enchant gear at a table."),
                ChatUtil.color("&7CEs can roll onto the item."),
                "",
                ChatUtil.color("&7Need a book now? &e/shop"),
                ChatUtil.color("&7Drag a book onto gear to apply."),
                "",
                ChatUtil.color("&7Leftovers? Recycle on this menu.")
        ));
        info.setItemMeta(im);
        return info;
    }

    private static ItemStack createTabItem(String name, Material mat, int data, boolean active) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));

        List<String> lore = new ArrayList<>(2);
        lore.add("");
        if (active) {
            lore.add(ChatUtil.color("&a» Currently viewing"));
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        } else {
            lore.add(ChatUtil.color("&7Click to browse this tier"));
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack createEnchantIcon(ApexEnchant e) {
        ItemStack item = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(getTierColor(e.getRarityTier()) + ChatColor.BOLD + e.getDisplayName(e.getMaxLevel()));

        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.addAll(CustomEnchantUtil.descriptionBulletLines(e));
        lore.add("");
        lore.add(ChatUtil.color("&fStats"));
        lore.add(statLine("Max Level", String.valueOf(e.getMaxLevel())));
        lore.add(statLine("Applies to", getAppliesTo(e)));
        lore.add(statLine("Rarity", rarityColor(e.getRarityTier()) + getRarityDisplay(e.getRarityTier())));
        lore.add(statLine(getScalingLabel(e), getEffectSummary(e)));
        lore.add("");

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String statLine(String label, String value) {
        return ChatUtil.color("&7" + label + " &8» &f" + value);
    }

    private static String getAppliesTo(ApexEnchant e) {
        return e.getTypeDisplayName();
    }

    private static String getTierColor(int tier) {
        return tier == 1 ? ChatColor.GREEN.toString() : (tier == 2 ? ChatColor.YELLOW.toString() : ChatColor.GOLD.toString());
    }

    private static String getTierName(int tier) {
        return tier == 1 ? "Common" : (tier == 2 ? "Rare" : "Legendary");
    }

    private static String getRarityDisplay(int tier) {
        return tier == 1 ? "Common" : (tier == 2 ? "Rare" : "Legendary");
    }

    private static ChatColor rarityColor(int tier) {
        return tier == 1 ? ChatColor.GREEN : (tier == 2 ? ChatColor.YELLOW : ChatColor.GOLD);
    }

    private void overlayBuyButtons(Inventory inv, Player p) {
        inv.setItem(SLOT_BUY_COMMON, createBuyButton(p, 1));
        inv.setItem(SLOT_BUY_RARE, createBuyButton(p, 2));
        inv.setItem(SLOT_BUY_LEGENDARY, createBuyButton(p, 3));
    }

    private ItemStack createBuyButton(Player p, int tier) {
        String tierName = getTierName(tier);
        ChatColor color = rarityColor(tier);
        double listPrice = getMysteryListPrice(tier);
        double price = getMysteryBookPrice(p, tier);
        int discount = 0;
        if (plugin.getShopManager() != null) {
            discount = plugin.getShopManager().getDiscountPercent(p);
        }

        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color + "" + ChatColor.BOLD + "Buy " + tierName + " Book");

        List<String> lore = new ArrayList<String>();
        lore.add("");
        lore.add(ChatColor.GRAY + "Random " + color + tierName + ChatColor.GRAY + " custom enchant");
        lore.add(ChatColor.GRAY + "Right-click the book to reveal it.");
        lore.add("");
        if (discount > 0 && price < listPrice) {
            lore.add(ChatColor.GRAY + "Cost: " + ChatColor.STRIKETHROUGH + "$" + (int) listPrice
                    + ChatColor.RESET + " " + ChatColor.GREEN + "$" + (int) price);
            lore.add(ChatColor.YELLOW + "" + discount + "% rank discount");
        } else {
            lore.add(ChatColor.GRAY + "Cost: " + ChatColor.GREEN + "$" + (int) price);
        }
        lore.add("");
        lore.add(ChatColor.YELLOW + "Click to purchase");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private double getMysteryListPrice(int tier) {
        ShopManager shop = plugin.getShopManager();
        if (shop != null) {
            String key = tier == 2 ? "mystery-rare" : (tier == 3 ? "mystery-legendary" : "mystery-common");
            double listed = shop.getBlackMarketPrice(key);
            if (listed > 0) return listed;
        }
        return tier == 2 ? 2000 : (tier == 3 ? 5000 : 750);
    }

    private double getMysteryBookPrice(Player p, int tier) {
        double listed = getMysteryListPrice(tier);
        ShopManager shop = plugin.getShopManager();
        if (shop == null || p == null) return listed;
        return shop.getDiscountedPrice(p, listed);
    }

    private static String getScalingLabel(ApexEnchant e) {
        switch (e) {
            case POISON:
            case WITHER:
            case CRIPPLE:
            case THUNDERSTRIKE:
                return "Duration";
            case COMBO:
            case LIFE_LEECH:
            case PLASMA:
            case WEB:
            case REPULSE:
            case INSULATION:
                return "Scaling";
            case EXECUTE:
            case BERSERKER:
                return "Retired";
            case AUTOSPEED:
            case JUMPBOOST:
            case BLAZE:
                return "Passive";
            case WISDOM:
                return "Bonus XP";
            default:
                return "Scaling";
        }
    }

    private static String getEffectSummary(ApexEnchant e) {
        switch (e) {
            case LIFE_LEECH:
                return valueByLevel(e, lvl -> hearts(e.getValue(lvl))) + " hearts drained";
            case PLASMA:
                return valueByLevel(e, lvl -> hearts(e.getValue(lvl))) + " bonus hearts (armor applies)";
            case EXECUTE:
            case BERSERKER:
                return "Retired — no combat effect";
            case COMBO:
                return valueByLevel(e, lvl -> "+" + hearts(e.getValue(lvl))) + " hearts max bonus";
            case POISON:
            case WITHER:
            case CRIPPLE:
            case THUNDERSTRIKE:
                return valueByLevel(e, lvl -> shortSeconds(e.getValue(lvl)));
            case AUTOSPEED:
                return e.getMaxLevel() == 1 ? "Speed I" : "Speed I / Speed II";
            case JUMPBOOST:
                return "Jump I / II / III";
            case WEB:
                return "3x3 / 4x4 / 5x5 floor ("
                        + valueByLevel(e, lvl -> String.format("%.0fs", e.getValue(lvl))) + ")";
            case REPULSE:
                return valueByLevel(e, lvl -> String.format("%.1fx", e.getValue(lvl))) + " knockback";
            case INSULATION:
                return valueByLevel(e, lvl -> String.format("%.2f%%", e.getValue(lvl)))
                        + " per piece (custom DR capped in combat-balance)";
            case MULTI_CATCH:
                return valueByLevel(e, lvl -> "+" + String.format("%.0f", e.getValue(lvl))) + " bonus fish";
            case QUICK_BITE:
                return valueByLevel(e, lvl -> String.format("%.0f%%", e.getValue(lvl) * 100)) + " faster bites";
            case BLAZE:
                return "Fire Resistance I";
            case LOOTER:
                return "Better odds each level";
            case EXPLOSIVE:
                return "Small blast on impact";
            case WISDOM:
                return valueByLevel(e, lvl -> "+" + String.format("%.0f", e.getValue(lvl)))
                        + " XP per silvermite";
            default:
                return e.getDescription();
        }
    }

    private static String valueByLevel(ApexEnchant e, java.util.function.IntFunction<String> formatter) {
        StringBuilder out = new StringBuilder();
        for (int lvl = 1; lvl <= e.getMaxLevel(); lvl++) {
            if (lvl > 1) out.append(" / ");
            out.append(formatter.apply(lvl));
        }
        return out.toString();
    }

    private static String shortSeconds(double ticks) {
        double secs = ticks / 20.0;
        if (secs == Math.rint(secs)) return String.format("%.0fs", secs);
        return String.format("%.1fs", secs);
    }

    private static String hearts(double halfHearts) {
        double h = halfHearts / 2.0;
        if (h == Math.rint(h)) return String.format("%.0f", h);
        return String.format("%.2f", h);
    }

    private static ItemStack createGlass(int data, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);
        return item;
    }

    private static ApexEnchant resolveEnchantFromIcon(ItemStack icon) {
        if (icon == null || !icon.hasItemMeta() || !icon.getItemMeta().hasDisplayName()) return null;
        String raw = ChatColor.stripColor(icon.getItemMeta().getDisplayName()).trim();
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (raw.startsWith(ae.getDisplayName())) return ae;
        }
        return null;
    }

    private static ApexEnchant resolveEnchant(String input) {
        if (input == null) return null;
        String normalized = input.replaceAll("\\s+", "").toLowerCase();
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.name().equalsIgnoreCase(input)
                    || ae.getName().equalsIgnoreCase(input)
                    || ae.getDisplayName().replaceAll("\\s+", "").equalsIgnoreCase(normalized)) {
                return ae;
            }
        }
        return null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<String>();
            if (sender.hasPermission("apex.admin")) {
                subs.addAll(Arrays.asList("give", "table", "editor", "admin", "gui"));
            }
            return filter(args[0], subs);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            return matchPlayers(args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("table")) {
            return filter(args[1], Arrays.asList("add", "remove", "list"));
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            List<String> out = new ArrayList<String>();
            String p = args[2].toLowerCase();
            for (ApexEnchant ae : ApexEnchant.values()) {
                if (ae.name().toLowerCase().startsWith(p) || ae.getName().toLowerCase().startsWith(p)) {
                    out.add(ae.getName());
                }
            }
            return out;
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("give")) {
            ApexEnchant ae = resolveEnchant(args[2]);
            int maxLevel = ae != null ? ae.getMaxLevel() : 1;
            List<String> out = new ArrayList<String>();
            for (int i = 1; i <= maxLevel; i++) {
                out.add(String.valueOf(i));
            }
            return filter(args[3], out);
        }
        return Collections.emptyList();
    }

    private List<String> filter(String prefix, List<String> options) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (String o : options) {
            if (o.toLowerCase().startsWith(p)) out.add(o);
        }
        return out;
    }

    private List<String> matchPlayers(String prefix) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
        }
        return out;
    }
}
