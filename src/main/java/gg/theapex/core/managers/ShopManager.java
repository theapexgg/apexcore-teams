package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.ShopAdminGUI;
import gg.theapex.core.gui.ShopGUI;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.CustomEnchantUtil;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public class ShopManager {

    private final ApexCore plugin;

    // Stores raw items. Display items are generated per-player on open.
    private final Map<Integer, ShopItem> pageOneItems = new HashMap<>();
    private final Map<Integer, ShopItem> pageTwoItems = new HashMap<>();

    /** Persisted remaining stock keyed as "page:slot". Unlimited if absent. */
    private final Map<String, Integer> stockMap = new HashMap<>();
    private File stockFile;

    private long nextRotationTime;
    /** Black market rotation interval from shop.yml (default 3h). */
    private long rotationMillis = TimeUnit.HOURS.toMillis(3);
    /** When false, page 2 comes only from YAML and must not be cleared by timed rotation. */
    private boolean pageTwoBuiltinBlackMarket = false;

    /** Assigned on load from shop.yml. */
    public static String TITLE_PAGE_1 = ChatUtil.color("&8Item Shop");
    public static String TITLE_PAGE_2 = ChatUtil.color("&8Enchant Shop");

    /** Bump when default page1/page2 listings change so live shop.yml rewrites on load. */
    static final int SHOP_SEED_VERSION = 4;

    /** Inner rows only — avoids overwriting the glass frame (see shop.yml comments). */
    private static final int[] VALID_ITEM_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private double priceCustomCommon = 850;
    private double priceCustomRare = 2200;
    private double priceCustomLegendary = 5500;
    private double priceMysteryCommon = 750;
    private double priceMysteryRare = 2000;
    private double priceMysteryLegendary = 5000;
    private double priceKothStarter = 25000;
    private double priceHardpointStarter = 25000;
    private double priceStatTrakModule = 7500;
    private double priceVaultUnlocker = 100000;
    private double priceRenameToken = 2000;
    private double priceMobcoinBooster = 42500;

    public ShopManager(ApexCore plugin) {
        this.plugin = plugin;
        this.stockFile = new File(plugin.getDataFolder(), "shop-stock.yml");

        loadStockFromFile();
        reloadShopFromFile();
        plugin.getServer().getPluginManager().registerEvents(new ShopAdminGUI(plugin), plugin);
    }

    /**
     * Reloads shop.yml from the plugin data folder (creates default from jar if missing).
     * Thread-safe for reload command; players with open shop keep old inventory title until reopen.
     */
    public synchronized void reloadShopFromFile() {
        File f = new File(plugin.getDataFolder(), "shop.yml");
        if (!f.exists()) {
            try {
                plugin.saveResource("shop.yml", false);
            } catch (IllegalArgumentException ignored) {
                // resource missing in dev jar
            }
        }
        if (!f.exists()) {
            pageTwoBuiltinBlackMarket = false;
            applyDefaultTitlesAndRotation();
            loadPageOne();
            pageTwoItems.clear();
            fillDefaultEnchantShopSlots();
            return;
        }
        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(f);
            if (migrateShopSeedIfNeeded(f, yaml)) {
                yaml = YamlConfiguration.loadConfiguration(f);
            }
            ConfigurationSection shop = yaml.getConfigurationSection("shop");
            if (shop == null || !shop.getBoolean("enabled", true)) {
                pageTwoBuiltinBlackMarket = false;
                applyDefaultTitlesAndRotation();
                loadPageOne();
                pageTwoItems.clear();
                fillDefaultEnchantShopSlots();
                return;
            }
            TITLE_PAGE_1 = color(shop.getString("page1-title", "&8Item Shop"));
            TITLE_PAGE_2 = color(shop.getString("page2-title", "&8Enchant Shop"));
            long hours = shop.getLong("black-market-rotate-hours", 3L);
            if (hours < 1L) hours = 1L;
            rotationMillis = TimeUnit.HOURS.toMillis(hours);
            loadBlackMarketPrices(shop);

            pageOneItems.clear();
            List<Map<?, ?>> p1 = shop.getMapList("page1-items");
            if (p1 == null || p1.isEmpty()) {
                plugin.getLogger().info("[Shop] page1-items empty; using built-in main shop.");
                loadPageOne();
            } else {
                for (Map<?, ?> row : p1) {
                    ShopItem parsed = parseShopRow(row);
                    if (parsed == null) continue;
                    int slot = intFrom(row.get("slot"), -1);
                    slot = remapInvalidShopSlot(slot, "page1-items");
                    if (!isValidShopItemSlot(slot)) {
                        plugin.getLogger().warning("[Shop] page1-items slot " + slot
                                + " overlaps the glass border — use rows 10-16, 19-25, 28-34, 37-43.");
                        continue;
                    }
                    pageOneItems.put(slot, parsed);
                    if (parsed.getMaxStock() > 0) initStock(1, slot, parsed.getMaxStock());
                }
                if (pageOneItems.isEmpty()) {
                    plugin.getLogger().warning("[Shop] No valid page1-items; using built-in main shop.");
                    loadPageOne();
                }
            }

            pageTwoItems.clear();
            pageTwoBuiltinBlackMarket = shop.getBoolean("page2-builtin-black-market", false);
            if (pageTwoBuiltinBlackMarket) {
                rotateBlackMarket();
            } else {
                // YAML page2-items (enchant shop). Builtin rotating black market stays off unless enabled.
                List<Map<?, ?>> p2 = shop.getMapList("page2-items");
                if (p2 != null) {
                    for (Map<?, ?> row : p2) {
                        ShopItem parsed = parseShopRow(row);
                        if (parsed == null) continue;
                        int slot = intFrom(row.get("slot"), -1);
                        slot = remapInvalidShopSlot(slot, "page2-items");
                        if (!isValidShopItemSlot(slot)) {
                            plugin.getLogger().warning("[Shop] page2-items slot " + slot
                                    + " overlaps the glass border — use rows 10-16, 19-25, 28-34, 37-43.");
                            continue;
                        }
                        pageTwoItems.put(slot, parsed);
                        if (parsed.getMaxStock() > 0) initStock(2, slot, parsed.getMaxStock());
                    }
                }
                fillDefaultEnchantShopSlots();
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "[Shop] Failed to load shop.yml; using built-in shop.", t);
            pageTwoBuiltinBlackMarket = false;
            applyDefaultTitlesAndRotation();
            loadPageOne();
            pageTwoItems.clear();
            fillDefaultEnchantShopSlots();
        }
    }

    private void applyDefaultTitlesAndRotation() {
        TITLE_PAGE_1 = ChatUtil.color("&8Item Shop");
        TITLE_PAGE_2 = ChatUtil.color("&8Enchant Shop");
        rotationMillis = TimeUnit.HOURS.toMillis(3);
    }

    /**
     * Live shop.yml lives in the data folder. When seed-version lags the JAR,
     * rewrite page1-items from the jar catalog. Empty page2 gets the jar enchant
     * shop; a customized page2 is left alone (runtime fill covers missing slots).
     *
     * @return true if the file was rewritten and should be reloaded
     */
    private boolean migrateShopSeedIfNeeded(File liveFile, YamlConfiguration live) {
        ConfigurationSection shop = live.getConfigurationSection("shop");
        if (shop == null) return false;
        int current = shop.getInt("seed-version", 0);
        if (current >= SHOP_SEED_VERSION) return false;

        YamlConfiguration jar = loadJarShopYaml();
        if (jar == null) {
            plugin.getLogger().warning("[Shop] seed-version " + current
                    + " lags " + SHOP_SEED_VERSION + " but jar shop.yml is missing.");
            return false;
        }
        ConfigurationSection jarShop = jar.getConfigurationSection("shop");
        if (jarShop == null) return false;
        List<?> page1 = jarShop.getMapList("page1-items");
        if (page1 == null || page1.isEmpty()) return false;

        shop.set("page1-items", page1);
        List<?> livePage2 = shop.getMapList("page2-items");
        if (livePage2 == null || livePage2.isEmpty()) {
            List<?> page2 = jarShop.getMapList("page2-items");
            if (page2 != null && !page2.isEmpty()) {
                shop.set("page2-items", page2);
            }
        }
        shop.set("seed-version", SHOP_SEED_VERSION);
        try {
            live.save(liveFile);
            plugin.getLogger().info("[Shop] Migrated shop.yml seed-version " + current
                    + " -> " + SHOP_SEED_VERSION);
            return true;
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "[Shop] Failed to write shop.yml seed migrate.", e);
            return false;
        }
    }

    private YamlConfiguration loadJarShopYaml() {
        InputStream in = plugin.getResource("shop.yml");
        if (in == null) return null;
        try {
            return YamlConfiguration.loadConfiguration(in);
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * Live shop.yml often has an empty or CE-only page 2. Fill leftover slots
     * so vanilla books and last-resort CE appear without wiping custom listings.
     */
    private void fillDefaultEnchantShopSlots() {
        int added = 0;
        added += putPageTwoIfEmpty(10, vanillaBook(Enchantment.PROTECTION_ENVIRONMENTAL, 1, "&bProtection I Book", 80));
        added += putPageTwoIfEmpty(11, vanillaBook(Enchantment.PROTECTION_ENVIRONMENTAL, 2, "&bProtection II Book", 160));
        added += putPageTwoIfEmpty(12, vanillaBook(Enchantment.PROTECTION_ENVIRONMENTAL, 3, "&bProtection III Book", 280));
        added += putPageTwoIfEmpty(13, vanillaBook(Enchantment.PROTECTION_ENVIRONMENTAL, 4, "&bProtection IV Book", 400));
        added += putPageTwoIfEmpty(14, vanillaBook(Enchantment.DAMAGE_ALL, 1, "&cSharpness I Book", 80));
        added += putPageTwoIfEmpty(15, vanillaBook(Enchantment.DAMAGE_ALL, 2, "&cSharpness II Book", 160));
        added += putPageTwoIfEmpty(16, vanillaBook(Enchantment.DAMAGE_ALL, 3, "&cSharpness III Book", 280));
        added += putPageTwoIfEmpty(19, vanillaBook(Enchantment.DURABILITY, 1, "&eUnbreaking I Book", 60));
        added += putPageTwoIfEmpty(20, vanillaBook(Enchantment.DURABILITY, 2, "&eUnbreaking II Book", 140));
        added += putPageTwoIfEmpty(21, vanillaBook(Enchantment.DURABILITY, 3, "&eUnbreaking III Book", 280));
        added += putPageTwoIfEmpty(22, vanillaBook(Enchantment.FIRE_ASPECT, 1, "&6Fire Aspect I Book", 150));
        added += putPageTwoIfEmpty(23, vanillaBook(Enchantment.FIRE_ASPECT, 2, "&6Fire Aspect II Book", 350));
        added += putPageTwoIfEmpty(24, vanillaBook(Enchantment.KNOCKBACK, 1, "&7Knockback I Book", 120));
        added += putPageTwoIfEmpty(25, vanillaBook(Enchantment.KNOCKBACK, 2, "&7Knockback II Book", 280));
        added += putPageTwoIfEmpty(28, vanillaBook(Enchantment.ARROW_DAMAGE, 1, "&aPower I Book", 80));
        added += putPageTwoIfEmpty(29, vanillaBook(Enchantment.ARROW_DAMAGE, 2, "&aPower II Book", 160));
        added += putPageTwoIfEmpty(30, vanillaBook(Enchantment.ARROW_DAMAGE, 3, "&aPower III Book", 280));
        added += putPageTwoIfEmpty(31, vanillaBook(Enchantment.ARROW_INFINITE, 1, "&dInfinity Book", 1000));
        added += putPageTwoIfEmpty(32, new ShopItem(createMysteryBook("Common"), 1500.0, "Common", null, -1));
        added += putPageTwoIfEmpty(33, new ShopItem(createMysteryBook("Rare"), 4000.0, "Rare", null, -1));
        added += putPageTwoIfEmpty(34, new ShopItem(createMysteryBook("Legendary"), 12000.0, "Legendary", null, -1));
        added += putPageTwoIfEmpty(37, namedCe(ApexEnchant.POISON, 1, 2500.0));
        added += putPageTwoIfEmpty(38, namedCe(ApexEnchant.CRIPPLE, 1, 2500.0));
        added += putPageTwoIfEmpty(39, namedCe(ApexEnchant.AUTOSPEED, 1, 2500.0));
        added += putPageTwoIfEmpty(40, namedCe(ApexEnchant.JUMPBOOST, 1, 2500.0));
        added += putPageTwoIfEmpty(41, namedCe(ApexEnchant.WITHER, 1, 6500.0));
        added += putPageTwoIfEmpty(42, namedCe(ApexEnchant.WEB, 1, 6500.0));
        added += putPageTwoIfEmpty(43, namedCe(ApexEnchant.BLAZE, 1, 6500.0));
        if (added > 0) {
            plugin.getLogger().info("[Shop] Filled " + added + " empty enchant-shop slot(s).");
        }
    }

    private int putPageTwoIfEmpty(int slot, ShopItem item) {
        if (item == null || pageTwoItems.containsKey(slot)) return 0;
        pageTwoItems.put(slot, item);
        return 1;
    }

    private ShopItem vanillaBook(Enchantment ench, int level, String name, double price) {
        return new ShopItem(createEnchantedBook(ench, level, name), price);
    }

    private ShopItem namedCe(ApexEnchant enchant, int level, double price) {
        return new ShopItem(createCustomEnchantBook(enchant, level), price);
    }

    private static String color(String raw) {
        if (raw == null) return "";
        return ChatColor.translateAlternateColorCodes('&', raw);
    }

    private static int intFrom(Object o, int def) {
        if (o instanceof Number) return ((Number) o).intValue();
        if (o instanceof String) {
            try {
                return Integer.parseInt(((String) o).trim());
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }

    private static double doubleFrom(Object o, double def) {
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o instanceof String) {
            try {
                return Double.parseDouble(((String) o).trim());
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }

    private static List<String> stringList(Object o) {
        if (!(o instanceof List)) return null;
        List<?> L = (List<?>) o;
        List<String> out = new ArrayList<>();
        for (Object x : L) {
            if (x == null) continue;
            String s = String.valueOf(x).trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out.isEmpty() ? null : out;
    }

    private static String str(Map<?, ?> m, String key) {
        Object v = m.get(key);
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    /**
     * Parses one YAML map from page1-items / page2-items.
     */
    private ShopItem parseShopRow(Map<?, ?> m) {
        double price = doubleFrom(m.get("price"), -1);
        if (price < 0) return null;
        int maxStock = intFrom(m.get("stock"), -1);

        List<String> console = stringList(m.get("console-commands"));
        if (console != null) {
            ItemStack display = buildDisplayStackFromRow(m);
            if (display == null) {
                display = createCleanItem(Material.PAPER, 1, 0, "&eShop Reward");
            }
            return new ShopItem(display, price, null, console, maxStock);
        }

        String mystery = str(m, "mystery-tier");
        if (mystery != null) {
            String norm = normalizeMysteryTier(mystery);
            if (norm == null) return null;
            return new ShopItem(createMysteryBook(norm), price, norm, null, maxStock);
        }

        String type = str(m, "type");
        if (type != null && type.equalsIgnoreCase("splash_potion")) {
            ItemStack pot = parsePotionRow(m, true);
            return pot == null ? null : new ShopItem(pot, price, null, null, maxStock);
        }
        if (type != null && type.equalsIgnoreCase("potion")) {
            ItemStack pot = parsePotionRow(m, false);
            return pot == null ? null : new ShopItem(pot, price, null, null, maxStock);
        }
        if (type != null && type.equalsIgnoreCase("custom_enchant")) {
            ItemStack book = parseCustomEnchantRow(m);
            return book == null ? null : new ShopItem(book, price, null, null, maxStock);
        }
        if (type != null && type.equalsIgnoreCase("enchanted_book")) {
            ItemStack book = parseEnchantedBookRow(m);
            return book == null ? null : new ShopItem(book, price, null, null, maxStock);
        }
        if (type != null && type.equalsIgnoreCase("apex_item")) {
            ItemStack stack = parseApexItemRow(m);
            return stack == null ? null : new ShopItem(stack, price, null, null, maxStock);
        }

        ItemStack stack = parseMaterialStackRow(m);
        return stack == null ? null : new ShopItem(stack, price, null, null, maxStock);
    }

    private static String normalizeMysteryTier(String tier) {
        if (tier.equalsIgnoreCase("Legendary")) return "Legendary";
        if (tier.equalsIgnoreCase("Rare")) return "Rare";
        if (tier.equalsIgnoreCase("Common")) return "Common";
        return null;
    }

    private ItemStack parsePotionRow(Map<?, ?> m, boolean splash) {
        String ptName = str(m, "potion-type");
        if (ptName == null) return null;
        PotionType pt;
        try {
            pt = PotionType.valueOf(ptName.trim().toUpperCase(Locale.ROOT).replace(' ', '_'));
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("[Shop] Unknown potion-type: " + ptName);
            return null;
        }
        int level = intFrom(m.get("potion-level"), 1);
        if (level < 1) level = 1;
        if (pt == PotionType.STRENGTH && level > 1) level = 1;
        boolean extended = Boolean.TRUE.equals(m.get("extended"));
        String display = str(m, "display-name");
        if (display == null) display = "&fPotion";
        int amount = intFrom(m.get("amount"), 1);
        if (amount < 1) amount = 1;
        ItemStack pot;
        if (splash) {
            pot = createSplashPotion(pt, level, display);
        } else {
            pot = createPotion(pt, level, extended, display);
        }
        if (pot == null) return null;
        pot.setAmount(amount);
        return pot;
    }

    private ItemStack parseCustomEnchantRow(Map<?, ?> m) {
        ApexEnchant enchant = resolveApexEnchant(str(m, "enchant"));
        if (enchant == null) {
            plugin.getLogger().warning("[Shop] Unknown custom enchant: " + str(m, "enchant"));
            return null;
        }
        if (enchant.getWeight() <= 0) {
            plugin.getLogger().warning("[Shop] Retired custom enchant cannot be sold: " + enchant.getName());
            return null;
        }
        if (enchant.getRarity() == ApexEnchant.EnchantRarity.LEGENDARY) {
            plugin.getLogger().warning("[Shop] Legendary CE books stay off the named list ("
                    + enchant.getDisplayName() + "). Use mystery-tier: Legendary.");
            return null;
        }
        int level = intFrom(m.get("level"), 1);
        if (level < 1) level = 1;
        if (level > enchant.getMaxLevel()) level = enchant.getMaxLevel();
        return createCustomEnchantBook(enchant, level);
    }

    private static ApexEnchant resolveApexEnchant(String raw) {
        if (raw == null) return null;
        String key = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.name().equals(key)) return ae;
            String id = ae.getName().toUpperCase(Locale.ROOT).replace('-', '_');
            if (id.equals(key)) return ae;
            String display = ae.getDisplayName().toUpperCase(Locale.ROOT).replace(' ', '_');
            if (display.equals(key)) return ae;
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private ItemStack parseEnchantedBookRow(Map<?, ?> m) {
        Object enchObj = m.get("enchantments");
        if (!(enchObj instanceof Map)) return null;
        Map<?, ?> enchMap = (Map<?, ?>) enchObj;
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
        for (Map.Entry<?, ?> e : enchMap.entrySet()) {
            if (e.getKey() == null) continue;
            Enchantment ench = resolveEnchantment(String.valueOf(e.getKey()));
            if (ench == null) {
                plugin.getLogger().warning("[Shop] Unknown enchantment key: " + e.getKey());
                continue;
            }
            int lvl = intFrom(e.getValue(), 1);
            if (lvl < 1) lvl = 1;
            meta.addStoredEnchant(ench, lvl, true);
        }
        if (!meta.hasStoredEnchants()) return null;
        String display = str(m, "display-name");
        if (display != null) {
            meta.setDisplayName(color(display));
        }
        if (Boolean.TRUE.equals(m.get("hide-enchants"))) {
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        book.setItemMeta(meta);
        return book;
    }

    private ItemStack parseApexItemRow(Map<?, ?> m) {
        String id = str(m, "item");
        if (id == null) {
            plugin.getLogger().warning("[Shop] apex_item row missing item id.");
            return null;
        }
        int amount = intFrom(m.get("amount"), 1);
        if (amount < 1) amount = 1;
        String key = id.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        ItemManager items = plugin.getItemManager();
        if (items == null) return null;
        if ("rarecombatweb".equals(key) || "web_field".equals(key) || "webfield".equals(key)) {
            return items.getRareCombatWeb(amount);
        }
        if ("titan".equals(key) || "titan_stimulant".equals(key)
                || "pot_strength2_burst".equals(key)) {
            ItemStack stim = items.createTitanStimulant();
            stim.setAmount(1);
            return stim;
        }
        plugin.getLogger().warning("[Shop] Unknown apex_item: " + id);
        return null;
    }

    /**
     * Resolves Bukkit 1.8 enchant keys plus friendly aliases (PROTECTION, SHARPNESS, …).
     */
    @SuppressWarnings("deprecation")
    private static Enchantment resolveEnchantment(String raw) {
        if (raw == null) return null;
        String key = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        if (key.equals("PROTECTION") || key.equals("PROT")) key = "PROTECTION_ENVIRONMENTAL";
        else if (key.equals("SHARPNESS") || key.equals("SHARP")) key = "DAMAGE_ALL";
        else if (key.equals("UNBREAKING") || key.equals("UNB")) key = "DURABILITY";
        else if (key.equals("POWER")) key = "ARROW_DAMAGE";
        else if (key.equals("INFINITY") || key.equals("INFINITE")) key = "ARROW_INFINITE";
        else if (key.equals("FIREASPECT")) key = "FIRE_ASPECT";
        else if (key.equals("PUNCH")) key = "ARROW_KNOCKBACK";
        return Enchantment.getByName(key);
    }

    @SuppressWarnings("deprecation")
    private ItemStack parseMaterialStackRow(Map<?, ?> m) {
        String matName = str(m, "material");
        if (matName == null) return null;
        Material mat;
        try {
            mat = Material.valueOf(matName.trim().toUpperCase(Locale.ROOT).replace(' ', '_'));
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("[Shop] Unknown material: " + matName);
            return null;
        }
        int amount = intFrom(m.get("amount"), 1);
        if (amount < 1) amount = 1;
        int data = intFrom(m.get("data"), 0);
        if (mat == Material.GOLDEN_APPLE && data == 1) {
            return StackableItemUtil.createApprovedGoldenApple(amount, (short) 1, "shop");
        }
        List<String> loreLines = stringList(m.get("lore"));
        boolean hideAttr = Boolean.TRUE.equals(m.get("hide-attributes"));
        boolean hasEnchants = m.get("enchantments") instanceof Map;
        if (!hasEnchants && StackableItemUtil.shouldStripShopDisplayMeta(mat, loreLines, hideAttr)) {
            return StackableItemUtil.createVanillaStack(mat, amount, (short) data);
        }
        ItemStack item = new ItemStack(mat, amount, (short) data);
        String display = str(m, "display-name");
        if (display != null || loreLines != null || hideAttr) {
            ItemMeta meta = item.getItemMeta();
            if (display != null) meta.setDisplayName(color(display));
            if (loreLines != null) {
                List<String> colored = new ArrayList<>();
                for (String line : loreLines) colored.add(color(line));
                meta.setLore(colored);
            }
            if (hideAttr) meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        applyStoredEnchantments(item, m);
        return item;
    }

    @SuppressWarnings("deprecation")
    private void applyStoredEnchantments(ItemStack item, Map<?, ?> m) {
        if (item == null) return;
        Object enchObj = m.get("enchantments");
        if (!(enchObj instanceof Map)) return;
        Map<?, ?> enchMap = (Map<?, ?>) enchObj;
        for (Map.Entry<?, ?> e : enchMap.entrySet()) {
            if (e.getKey() == null) continue;
            Enchantment ench = resolveEnchantment(String.valueOf(e.getKey()));
            if (ench == null) {
                plugin.getLogger().warning("[Shop] Unknown enchantment key: " + e.getKey());
                continue;
            }
            int lvl = intFrom(e.getValue(), 1);
            if (lvl < 1) lvl = 1;
            item.addUnsafeEnchantment(ench, lvl);
        }
    }

    /** Display stack for console-only rows (optional material block). */
    private ItemStack buildDisplayStackFromRow(Map<?, ?> m) {
        if (str(m, "material") != null) {
            return parseMaterialStackRow(m);
        }
        return null;
    }

    public void openShop(Player p, int page) {
        ShopGUI.open(plugin, p, page);
    }

    /** Rotates built-in black market stock when the timer has elapsed. */
    public void maybeRotateBlackMarket(Player p, int page) {
        if (!pageTwoBuiltinBlackMarket || System.currentTimeMillis() <= nextRotationTime) return;
        rotateBlackMarket();
        if (page == 2) {
            p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1.5f);
            p.sendMessage(ChatUtil.color("&c&l(!) &7The Black Market has new stock!"));
        }
    }

    // --- DISCOUNT LOGIC ---

    public int getDiscountPercent(Player p) {
        if (p.hasPermission("apex.rank.apex")) return 10;
        if (p.hasPermission("apex.rank.serpent")) return 6;
        if (p.hasPermission("apex.rank.vanguard")) return 3;
        if (p.hasPermission("apex.rank.warrior")) return 2;
        return 0;
    }

    public double getDiscountedPrice(Player p, double originalPrice) {
        int percent = getDiscountPercent(p);
        return originalPrice * (1.0 - (percent / 100.0));
    }

    public void rotateBlackMarket() {
        pageTwoItems.clear();

        // --- ROW 1: STAPLES ---
        addItem(pageTwoItems, 11, createCombinedBook(
                Enchantment.PROTECTION_ENVIRONMENTAL, 4,
                Enchantment.DURABILITY, 3,
                "&eProt IV + Unb III Book"
        ), 15000);
        addItem(pageTwoItems, 12, createEnchantedBook(Enchantment.ARROW_INFINITE, 1, "&cInfinity I Book"), 1200);
        addItem(pageTwoItems, 13, createEnchantedBook(Enchantment.DAMAGE_ALL, 5, "&cSharpness V Book"), 4000);
        addItem(pageTwoItems, 14, createEnchantedBook(Enchantment.ARROW_KNOCKBACK, 2, "&cPunch II Book"), 11000);
        addItem(pageTwoItems, 15, createEnchantedBook(Enchantment.DEPTH_STRIDER, 3, "&bDepth Strider III"), 9000);

        // --- ROW 2: RANDOM ROTATION (Custom Enchants + utility items) ---
        List<ApexEnchant> pool = new ArrayList<>();
        EnchantSettings settings = plugin.getEnchantSettings();
        for (ApexEnchant ench : ApexEnchant.values()) {
            int w = settings != null ? settings.getRollWeight(ench) : ench.getWeight();
            if (w > 0) pool.add(ench);
        }
        Collections.shuffle(pool);

        int[] slots = {20, 21, 22};
        for (int i = 0; i < slots.length && i < pool.size(); i++) {
            ApexEnchant ench = pool.get(i);
            int level = ench.getMaxLevel();
            addItem(pageTwoItems, slots[i], createCustomEnchantBook(ench, level), calculatePrice(ench, level));
        }

        List<ShopItem> rotatingItems = new ArrayList<>();
        rotatingItems.add(new ShopItem(plugin.getItemManager().getKothFlare(), priceKothStarter));
        rotatingItems.add(new ShopItem(plugin.getItemManager().getHardpointFlare(), priceHardpointStarter));
        rotatingItems.add(new ShopItem(plugin.getItemManager().getStatTrak(), priceStatTrakModule));
        rotatingItems.add(new ShopItem(plugin.getItemManager().createPrivateVaultUnlocker(), priceVaultUnlocker));
        rotatingItems.add(new ShopItem(plugin.getItemManager().getRenameToken(), priceRenameToken));
        Collections.shuffle(rotatingItems);
        int[] utilitySlots = {23, 24};
        for (int i = 0; i < utilitySlots.length && i < rotatingItems.size(); i++) {
            pageTwoItems.put(utilitySlots[i], rotatingItems.get(i));
        }

        // --- ROW 4: GAMBLING ---
        addItem(pageTwoItems, 39, createMysteryBook("Common"), priceMysteryCommon);
        addItem(pageTwoItems, 40, createMysteryBook("Rare"), priceMysteryRare);
        addItem(pageTwoItems, 41, createMysteryBook("Legendary"), priceMysteryLegendary);

        this.nextRotationTime = System.currentTimeMillis() + rotationMillis;
    }

    private void loadBlackMarketPrices(ConfigurationSection shop) {
        ConfigurationSection prices = shop.getConfigurationSection("black-market-prices");
        if (prices == null) return;
        priceCustomCommon = Math.max(0, prices.getDouble("custom-common", priceCustomCommon));
        priceCustomRare = Math.max(0, prices.getDouble("custom-rare", priceCustomRare));
        priceCustomLegendary = Math.max(0, prices.getDouble("custom-legendary", priceCustomLegendary));
        priceMysteryCommon = Math.max(0, prices.getDouble("mystery-common", priceMysteryCommon));
        priceMysteryRare = Math.max(0, prices.getDouble("mystery-rare", priceMysteryRare));
        priceMysteryLegendary = Math.max(0, prices.getDouble("mystery-legendary", priceMysteryLegendary));
        if (prices.contains("koth-starter")) {
            priceKothStarter = Math.max(0, prices.getDouble("koth-starter", priceKothStarter));
        } else {
            priceKothStarter = Math.max(0, prices.getDouble("koth-key", priceKothStarter));
        }
        priceHardpointStarter = Math.max(0, prices.getDouble("hardpoint-starter", priceHardpointStarter));
        priceStatTrakModule = Math.max(0, prices.getDouble("stattrak-module", priceStatTrakModule));
        priceVaultUnlocker = Math.max(0, prices.getDouble("vault-unlocker", priceVaultUnlocker));
        priceRenameToken = Math.max(0, prices.getDouble("rename-token", priceRenameToken));
        priceMobcoinBooster = Math.max(0, prices.getDouble("mobcoin-booster", priceMobcoinBooster));
    }

    private static boolean isValidShopItemSlot(int slot) {
        for (int valid : VALID_ITEM_SLOTS) {
            if (valid == slot) return true;
        }
        return false;
    }

    /**
     * Common shop.yml mistake: Jump Boost / feather placed on slot 17 (right border) instead of 25.
     */
    private int remapInvalidShopSlot(int slot, String section) {
        if (slot == 17) {
            plugin.getLogger().info("[Shop] " + section + " slot 17 is border glass — remapped to slot 25.");
            return 25;
        }
        return slot;
    }

    private double calculatePrice(ApexEnchant enchant, int level) {
        switch (enchant.getTier()) {
            case 3:
                return priceCustomLegendary;
            case 2:
                return priceCustomRare;
            default:
                return priceCustomCommon;
        }
    }

    private void loadPageOne() {
        pageOneItems.clear();
        ItemManager items = plugin.getItemManager();

        addItem(pageOneItems, 10, items != null ? items.createSharpIIISword()
                : enchantedGear(Material.DIAMOND_SWORD, "&bDiamond Sword", Enchantment.DAMAGE_ALL, 3), 180);
        addItem(pageOneItems, 11, items != null ? items.createPowerIIIBow()
                : enchantedGear(Material.BOW, "&bBow", Enchantment.ARROW_DAMAGE, 3), 140);
        addItem(pageOneItems, 12, createStackableItem(Material.ARROW, 32, 0), 14);
        addItem(pageOneItems, 13, createItem(Material.FISHING_ROD, 1, 0, "&6Fishing Rod"), 70);
        addItem(pageOneItems, 14, createStackableItem(Material.ENDER_PEARL, 2, 0), 70);
        addItem(pageOneItems, 15, createStackableItem(Material.ENDER_PEARL, 8, 0), 240);
        addItem(pageOneItems, 16, createStackableItem(Material.ENDER_PEARL, 16, 0), 450);

        addItem(pageOneItems, 19, items != null ? items.createP4U3Armor(Material.DIAMOND_HELMET)
                : enchantedGear(Material.DIAMOND_HELMET, "&bProt IV Helmet",
                Enchantment.PROTECTION_ENVIRONMENTAL, 4, Enchantment.DURABILITY, 3), 450);
        addItem(pageOneItems, 20, items != null ? items.createP4U3Armor(Material.DIAMOND_CHESTPLATE)
                : enchantedGear(Material.DIAMOND_CHESTPLATE, "&bProt IV Chestplate",
                Enchantment.PROTECTION_ENVIRONMENTAL, 4, Enchantment.DURABILITY, 3), 650);
        addItem(pageOneItems, 21, items != null ? items.createP4U3Armor(Material.DIAMOND_LEGGINGS)
                : enchantedGear(Material.DIAMOND_LEGGINGS, "&bProt IV Leggings",
                Enchantment.PROTECTION_ENVIRONMENTAL, 4, Enchantment.DURABILITY, 3), 520);
        addItem(pageOneItems, 22, items != null ? items.createP4U3Armor(Material.DIAMOND_BOOTS)
                : enchantedGear(Material.DIAMOND_BOOTS, "&bProt IV Boots",
                Enchantment.PROTECTION_ENVIRONMENTAL, 4, Enchantment.DURABILITY, 3), 450);
        addItem(pageOneItems, 23, createEnchantedBook(Enchantment.PROTECTION_ENVIRONMENTAL, 4, "&bProtection IV Book"), 400);
        addItem(pageOneItems, 24, createStackableItem(Material.GOLDEN_APPLE, 8, 0), 70);
        addItem(pageOneItems, 25, StackableItemUtil.createApprovedGoldenApple(1, (short) 1, "shop"), 1350);

        addItem(pageOneItems, 28, createStackableItem(Material.EXP_BOTTLE, 16, 0), 80);
        addItem(pageOneItems, 29, createStackableItem(Material.EXP_BOTTLE, 64, 0), 300);
        if (items != null) {
            addItem(pageOneItems, 30, items.getRareCombatWeb(1), 80);
            addItem(pageOneItems, 31, items.createTitanStimulant(), 180);
        }
        ItemStack heals = createSplashPotion(PotionType.INSTANT_HEAL, 2, "&cInstant Health II");
        heals.setAmount(8);
        addItem(pageOneItems, 32, heals, 70);
        ItemStack speeds = createPotion(PotionType.SPEED, 2, false, "&bSpeed II Potion");
        speeds.setAmount(4);
        addItem(pageOneItems, 33, speeds, 35);
        addItem(pageOneItems, 34, createPotion(PotionType.FIRE_RESISTANCE, 1, true, "&6Fire Resistance (8:00)"), 100);

        addItem(pageOneItems, 37, createSplashPotion(PotionType.INSTANT_HEAL, 2, "&cInstant Health II"), 10);
        addItem(pageOneItems, 38, createPotion(PotionType.SPEED, 2, false, "&bSpeed II Potion"), 10);
        addItem(pageOneItems, 39, createStackableItem(Material.GOLDEN_APPLE, 1, 0), 10);
        addItem(pageOneItems, 40, createPotion(PotionType.STRENGTH, 1, true, "&cStrength I (8:00)"), 800);
    }

    private ItemStack enchantedGear(Material mat, String name, Object... enchAndLevel) {
        ItemStack item = new ItemStack(mat);
        if (enchAndLevel != null) {
            for (int i = 0; i + 1 < enchAndLevel.length; i += 2) {
                if (!(enchAndLevel[i] instanceof Enchantment) || !(enchAndLevel[i + 1] instanceof Integer)) continue;
                item.addUnsafeEnchantment((Enchantment) enchAndLevel[i], (Integer) enchAndLevel[i + 1]);
            }
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            item.setItemMeta(meta);
        }
        return item;
    }

    // --- Helpers ---

    private ItemStack createStackableItem(Material mat, int amount, int data) {
        return StackableItemUtil.createVanillaStack(mat, amount, (short) data);
    }

    private void addItem(Map<Integer, ShopItem> map, int slot, ItemStack item, double price) {
        map.put(slot, new ShopItem(item, price));
    }

    private ItemStack createCleanItem(Material mat, int amount, int data, String name) {
        ItemStack item = new ItemStack(mat, amount, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createItem(Material mat, int amount, int data, String name) {
        ItemStack item = new ItemStack(mat, amount, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createVoucher(Material mat, String name) {
        ItemStack item = new ItemStack(mat, 1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        meta.setLore(Collections.singletonList(ChatColor.GRAY + "Redeem this in the crate/key systems"));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createSplashPotion(PotionType type, int level, String name) {
        if (type == PotionType.STRENGTH && level > 1) level = 1;
        Potion pot = new Potion(type, level);
        pot.setSplash(true);
        ItemStack item = pot.toItemStack(1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createPotion(PotionType type, int level, boolean extended, String name) {
        if (type == PotionType.STRENGTH && level > 1) level = 1;
        Potion pot = new Potion(type, level);
        pot.setSplash(false);
        if (extended) pot.setHasExtendedDuration(true);
        ItemStack item = pot.toItemStack(1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createEnchantedBook(Enchantment ench, int level, String name) {
        ItemStack item = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) item.getItemMeta();
        meta.addStoredEnchant(ench, level, true);
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createCombinedBook(Enchantment ench1, int level1, Enchantment ench2, int level2, String name) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
        meta.addStoredEnchant(ench1, level1, true);
        meta.addStoredEnchant(ench2, level2, true);
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        book.setItemMeta(meta);
        return book;
    }

    private String toRoman(int level) {
        if (level == 1) return "I";
        if (level == 2) return "II";
        if (level == 3) return "III";
        if (level == 4) return "IV";
        if (level == 5) return "V";
        return String.valueOf(level);
    }

    private ItemStack createCustomEnchantBook(ApexEnchant enchant, int level) {
        if (plugin.getEnchantManager() != null) {
            return plugin.getEnchantManager().createSecureBook(enchant, level);
        }
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        meta.setDisplayName(enchant.getRarity().getColor() + enchant.getDisplayName(level));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        lore.addAll(CustomEnchantUtil.descriptionBulletLines(enchant));
        lore.add("");
        lore.add(ChatColor.YELLOW + "Drag & Drop to Apply!");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        meta.setLore(lore);
        book.setItemMeta(meta);
        return book;
    }

    private ItemStack createMysteryBook(String tier) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&lMystery Book &7(" + tier + ")"));
        meta.setLore(Arrays.asList(
                ChatColor.GRAY + "Gives a random " + tier + " custom enchant.",
                ChatColor.DARK_GRAY + "You don't pick which one.",
                ChatColor.YELLOW + "Last-resort buy - skip the table."
        ));
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack resolveMysteryBook(String tier) {
        if (plugin.getEnchantManager() != null) {
            int targetTier = "Legendary".equalsIgnoreCase(tier) ? 3 : ("Rare".equalsIgnoreCase(tier) ? 2 : 1);
            return plugin.getEnchantManager().getCustomBook(targetTier);
        }
        ThreadLocalRandom r = ThreadLocalRandom.current();
        List<ApexEnchant> possible = new ArrayList<>();
        int targetTier = "Legendary".equalsIgnoreCase(tier) ? 3 : ("Rare".equalsIgnoreCase(tier) ? 2 : 1);
        EnchantSettings settings = plugin.getEnchantSettings();
        for (ApexEnchant ae : ApexEnchant.values()) {
            int w = settings != null ? settings.getRollWeight(ae) : ae.getWeight();
            if (ae.getTier() == targetTier && w > 0) possible.add(ae);
        }
        if (possible.isEmpty()) possible.add(ApexEnchant.POISON);
        ApexEnchant picked = possible.get(r.nextInt(possible.size()));
        return createCustomEnchantBook(picked, r.nextInt(picked.getMaxLevel()) + 1);
    }

    public ShopItem getItem(int page, int slot) {
        return (page == 1) ? pageOneItems.get(slot) : pageTwoItems.get(slot);
    }

    public ShopItem getItem(int slot) { return getItem(1, slot); }


    // --- Admin API (ShopAdminGUI) ---

    public static int[] getValidItemSlots() {
        return VALID_ITEM_SLOTS.clone();
    }

    public boolean isShopItemSlot(int slot) {
        return isValidShopItemSlot(slot);
    }

    public Map<Integer, ShopItem> getPageItems(int page) {
        Map<Integer, ShopItem> src = page == 1 ? pageOneItems : pageTwoItems;
        return Collections.unmodifiableMap(new HashMap<>(src));
    }

    public boolean isPageTwoBuiltinBlackMarket() {
        return pageTwoBuiltinBlackMarket;
    }

    public long getRotationHours() {
        return Math.max(1L, rotationMillis / (60L * 60L * 1000L));
    }

    public long getNextRotationTime() {
        return nextRotationTime;
    }

    public double getBlackMarketPrice(String key) {
        if (key == null) return 0;
        switch (key) {
            case "custom-common": return priceCustomCommon;
            case "custom-rare": return priceCustomRare;
            case "custom-legendary": return priceCustomLegendary;
            case "mystery-common": return priceMysteryCommon;
            case "mystery-rare": return priceMysteryRare;
            case "mystery-legendary": return priceMysteryLegendary;
            case "koth-starter": return priceKothStarter;
            case "stattrak-module": return priceStatTrakModule;
            case "vault-unlocker": return priceVaultUnlocker;
            case "rename-token": return priceRenameToken;
            case "mobcoin-booster": return priceMobcoinBooster;
            default: return 0;
        }
    }

    public synchronized void setPageItem(int page, int slot, ShopItem item) {
        if (item == null || !isValidShopItemSlot(slot)) return;
        Map<Integer, ShopItem> map = page == 1 ? pageOneItems : pageTwoItems;
        map.put(slot, item);
        if (item.getMaxStock() > 0) {
            stockMap.put(stockKey(page, slot), item.getMaxStock());
            saveStockToFile();
        }
        saveShopToFile();
    }

    public synchronized void removePageItem(int page, int slot) {
        if (!isValidShopItemSlot(slot)) return;
        Map<Integer, ShopItem> map = page == 1 ? pageOneItems : pageTwoItems;
        map.remove(slot);
        stockMap.remove(stockKey(page, slot));
        saveStockToFile();
        saveShopToFile();
    }

    public synchronized void adjustPageItemPrice(int page, int slot, double delta) {
        ShopItem item = getItem(page, slot);
        if (item == null) return;
        double newPrice = Math.max(0, item.getPrice() + delta);
        setPageItem(page, slot, new ShopItem(
                item.getRealItem(), newPrice, item.getMysteryTier(),
                item.getConsoleCommands(), item.getMaxStock()));
    }

    public synchronized void cyclePageItemStock(int page, int slot) {
        ShopItem item = getItem(page, slot);
        if (item == null) return;
        int currentMax = item.getMaxStock();
        int nextMax;
        if (currentMax < 0) nextMax = 10;
        else if (currentMax == 10) nextMax = 50;
        else if (currentMax == 50) nextMax = 100;
        else nextMax = -1;

        if (nextMax < 0) {
            stockMap.remove(stockKey(page, slot));
        } else {
            stockMap.put(stockKey(page, slot), nextMax);
        }
        saveStockToFile();
        setPageItem(page, slot, new ShopItem(
                item.getRealItem(), item.getPrice(), item.getMysteryTier(),
                item.getConsoleCommands(), nextMax));
    }

    public synchronized void setRotationHours(long hours) {
        rotationMillis = Math.max(1L, hours) * 60L * 60L * 1000L;
        saveShopToFile();
    }

    public synchronized void adjustBlackMarketPrice(String key, double delta) {
        if (key == null) return;
        switch (key) {
            case "custom-common":
                priceCustomCommon = Math.max(0, priceCustomCommon + delta);
                break;
            case "custom-rare":
                priceCustomRare = Math.max(0, priceCustomRare + delta);
                break;
            case "custom-legendary":
                priceCustomLegendary = Math.max(0, priceCustomLegendary + delta);
                break;
            case "mystery-common":
                priceMysteryCommon = Math.max(0, priceMysteryCommon + delta);
                break;
            case "mystery-rare":
                priceMysteryRare = Math.max(0, priceMysteryRare + delta);
                break;
            case "mystery-legendary":
                priceMysteryLegendary = Math.max(0, priceMysteryLegendary + delta);
                break;
            case "koth-starter":
                priceKothStarter = Math.max(0, priceKothStarter + delta);
                break;
            case "stattrak-module":
                priceStatTrakModule = Math.max(0, priceStatTrakModule + delta);
                break;
            case "vault-unlocker":
                priceVaultUnlocker = Math.max(0, priceVaultUnlocker + delta);
                break;
            case "rename-token":
                priceRenameToken = Math.max(0, priceRenameToken + delta);
                break;
            case "mobcoin-booster":
                priceMobcoinBooster = Math.max(0, priceMobcoinBooster + delta);
                break;
            default:
                return;
        }
        saveShopToFile();
        if (pageTwoBuiltinBlackMarket) {
            rotateBlackMarket();
        }
    }

    public synchronized void setPageTwoBuiltinBlackMarket(boolean enabled) {
        pageTwoBuiltinBlackMarket = enabled;
        if (enabled) {
            rotateBlackMarket();
        }
        saveShopToFile();
    }

    public synchronized void forceRotateBlackMarket() {
        if (!pageTwoBuiltinBlackMarket) return;
        rotateBlackMarket();
    }

    public ShopItem createShopItemFromHeld(ItemStack item, double defaultPrice) {
        if (item == null || item.getType() == Material.AIR) return null;
        ItemStack clone = item.clone();
        clone.setAmount(Math.max(1, clone.getAmount()));
        return new ShopItem(clone, Math.max(0, defaultPrice));
    }

    public synchronized void replacePageItemFromHeld(int page, int slot, ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !isValidShopItemSlot(slot)) return;
        ShopItem existing = getItem(page, slot);
        double price = existing != null ? existing.getPrice() : 100;
        int maxStock = existing != null ? existing.getMaxStock() : -1;
        ItemStack clone = item.clone();
        clone.setAmount(Math.max(1, clone.getAmount()));
        ShopItem replacement = new ShopItem(clone, price, null, null, maxStock);
        Map<Integer, ShopItem> map = page == 1 ? pageOneItems : pageTwoItems;
        map.put(slot, replacement);
        if (maxStock > 0 && !stockMap.containsKey(stockKey(page, slot))) {
            stockMap.put(stockKey(page, slot), maxStock);
            saveStockToFile();
        }
        saveShopToFile();
    }

    public synchronized void saveShopToFile() {
        File shopFile = new File(plugin.getDataFolder(), "shop.yml");
        YamlConfiguration yaml = shopFile.exists()
                ? YamlConfiguration.loadConfiguration(shopFile)
                : new YamlConfiguration();

        ConfigurationSection shop = yaml.getConfigurationSection("shop");
        if (shop == null) {
            shop = yaml.createSection("shop");
        }

        shop.set("enabled", true);
        int seed = shop.getInt("seed-version", 0);
        shop.set("seed-version", Math.max(seed, SHOP_SEED_VERSION));
        shop.set("black-market-rotate-hours", getRotationHours());
        shop.set("page2-builtin-black-market", pageTwoBuiltinBlackMarket);

        ConfigurationSection prices = shop.getConfigurationSection("black-market-prices");
        if (prices == null) {
            prices = shop.createSection("black-market-prices");
        }
        prices.set("custom-common", priceCustomCommon);
        prices.set("custom-rare", priceCustomRare);
        prices.set("custom-legendary", priceCustomLegendary);
        prices.set("mystery-common", priceMysteryCommon);
        prices.set("mystery-rare", priceMysteryRare);
        prices.set("mystery-legendary", priceMysteryLegendary);
        prices.set("koth-starter", priceKothStarter);
        prices.set("hardpoint-starter", priceHardpointStarter);
        prices.set("stattrak-module", priceStatTrakModule);
        prices.set("vault-unlocker", priceVaultUnlocker);
        prices.set("rename-token", priceRenameToken);
        prices.set("mobcoin-booster", priceMobcoinBooster);

        shop.set("page1-items", buildPageItemList(pageOneItems));

        if (!pageTwoBuiltinBlackMarket) {
            shop.set("page2-items", buildPageItemList(pageTwoItems));
        }

        try {
            yaml.save(shopFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "[Shop] Failed to save shop.yml", e);
        }
    }

    private List<Map<String, Object>> buildPageItemList(Map<Integer, ShopItem> items) {
        List<Integer> slots = new ArrayList<>(items.keySet());
        Collections.sort(slots);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int slot : slots) {
            ShopItem item = items.get(slot);
            if (item != null) {
                rows.add(shopItemToMap(slot, item));
            }
        }
        return rows;
    }

    private Map<String, Object> shopItemToMap(int slot, ShopItem item) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("slot", slot);
        row.put("price", item.getPrice());

        if (item.getMaxStock() > 0) {
            row.put("stock", item.getMaxStock());
        }

        if (item.getMysteryTier() != null) {
            row.put("mystery-tier", item.getMysteryTier());
            return row;
        }

        if (item.isConsoleDelivery()) {
            row.put("console-commands", new ArrayList<>(item.getConsoleCommands()));
            appendMaterialFields(row, item.getRealItem());
            return row;
        }

        ItemStack stack = item.getRealItem();
        if (appendApexItemFields(row, stack)) {
            return row;
        }
        if (stack.getType() == Material.ENCHANTED_BOOK) {
            if (appendCustomEnchantFields(row, stack)) return row;
            return appendEnchantedBookFields(row, stack);
        }
        if (stack.getType() == Material.POTION) {
            return appendPotionFields(row, stack);
        }

        appendMaterialFields(row, stack);
        return row;
    }

    private boolean appendApexItemFields(Map<String, Object> row, ItemStack stack) {
        if (stack == null) return false;
        if (stack.getType() == Material.WEB && stack.hasItemMeta() && stack.getItemMeta().hasDisplayName()) {
            String name = ChatColor.stripColor(stack.getItemMeta().getDisplayName());
            if ("Web Field".equalsIgnoreCase(name)) {
                row.put("type", "apex_item");
                row.put("item", "rarecombatweb");
                row.put("amount", stack.getAmount());
                return true;
            }
        }
        if (stack.getType() == Material.POTION && stack.hasItemMeta() && stack.getItemMeta().hasDisplayName()) {
            String name = ChatColor.stripColor(stack.getItemMeta().getDisplayName());
            if (name != null && name.toLowerCase(Locale.ROOT).contains("titan stimulant")) {
                row.put("type", "apex_item");
                row.put("item", "titan_stimulant");
                row.put("amount", 1);
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private void appendMaterialFields(Map<String, Object> row, ItemStack stack) {
        row.put("material", stack.getType().name());
        row.put("amount", stack.getAmount());
        row.put("data", (int) stack.getDurability());

        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return;

        if (meta.hasDisplayName()) {
            row.put("display-name", chatToAmpersand(meta.getDisplayName()));
        }
        if (meta.hasLore()) {
            List<String> lore = new ArrayList<>();
            for (String line : meta.getLore()) {
                lore.add(chatToAmpersand(line));
            }
            row.put("lore", lore);
        }
        if (meta.hasItemFlag(ItemFlag.HIDE_ATTRIBUTES)) {
            row.put("hide-attributes", true);
        }
        if (!stack.getEnchantments().isEmpty()) {
            Map<String, Integer> enchants = new LinkedHashMap<>();
            for (Map.Entry<Enchantment, Integer> e : stack.getEnchantments().entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                enchants.put(e.getKey().getName(), e.getValue());
            }
            if (!enchants.isEmpty()) {
                row.put("enchantments", enchants);
            }
        }
    }

    private boolean appendCustomEnchantFields(Map<String, Object> row, ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        if (meta == null || !meta.hasDisplayName()) return false;
        String raw = ChatColor.stripColor(meta.getDisplayName()).trim();
        if (raw.endsWith(" Book")) {
            raw = raw.substring(0, raw.length() - 5).trim();
        }
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (!raw.startsWith(ae.getDisplayName())) continue;
            int level = CustomEnchantUtil.parseRoman(raw.substring(ae.getDisplayName().length()).trim());
            if (level <= 0) level = 1;
            row.put("type", "custom_enchant");
            row.put("enchant", ae.getName());
            row.put("level", level);
            return true;
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private Map<String, Object> appendEnchantedBookFields(Map<String, Object> row, ItemStack stack) {
        row.put("type", "enchanted_book");
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) stack.getItemMeta();
        if (meta != null) {
            Map<String, Integer> enchants = new LinkedHashMap<>();
            for (Map.Entry<Enchantment, Integer> e : meta.getStoredEnchants().entrySet()) {
                enchants.put(e.getKey().getName(), e.getValue());
            }
            row.put("enchantments", enchants);
            if (meta.hasDisplayName()) {
                row.put("display-name", chatToAmpersand(meta.getDisplayName()));
            }
            if (meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS)) {
                row.put("hide-enchants", true);
            }
        }
        return row;
    }

    @SuppressWarnings("deprecation")
    private Map<String, Object> appendPotionFields(Map<String, Object> row, ItemStack stack) {
        Potion pot = Potion.fromItemStack(stack);
        if (pot == null || pot.getType() == null) {
            appendMaterialFields(row, stack);
            return row;
        }
        boolean splash = pot.isSplash();
        row.put("type", splash ? "splash_potion" : "potion");
        row.put("potion-type", pot.getType().name());
        row.put("potion-level", pot.getLevel());
        if (stack.getAmount() > 1) {
            row.put("amount", stack.getAmount());
        }
        if (!splash && pot.hasExtendedDuration()) {
            row.put("extended", true);
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            row.put("display-name", chatToAmpersand(meta.getDisplayName()));
        }
        return row;
    }

    private static String chatToAmpersand(String colored) {
        if (colored == null) return null;
        return colored.replace(ChatColor.COLOR_CHAR, '&');
    }
    // --- Stock persistence ---

    private void loadStockFromFile() {
        if (!stockFile.exists()) return;
        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(stockFile);
            for (String key : yaml.getKeys(false)) {
                stockMap.put(key, yaml.getInt(key, -1));
            }
        } catch (Exception e) {
            plugin.getLogger().warning("[Shop] Failed to load shop-stock.yml: " + e.getMessage());
        }
    }

    public synchronized void saveStockToFile() {
        try {
            YamlConfiguration yaml = new YamlConfiguration();
            for (Map.Entry<String, Integer> e : stockMap.entrySet()) {
                yaml.set(e.getKey(), e.getValue());
            }
            yaml.save(stockFile);
        } catch (Exception e) {
            plugin.getLogger().warning("[Shop] Failed to save shop-stock.yml: " + e.getMessage());
        }
    }

    /** Clears persisted limited-stock counts (shop.yml maxStock will re-init on next open). */
    public synchronized void clearAllStockForSeasonReset() {
        stockMap.clear();
        saveStockToFile();
    }

    private String stockKey(int page, int slot) {
        return page + ":" + slot;
    }

    /** Returns remaining stock for this slot, or -1 if unlimited. */
    public int getStock(int page, int slot) {
        return stockMap.getOrDefault(stockKey(page, slot), -1);
    }

    /**
     * Sets initial stock for a slot. Only writes if there is no existing entry
     * (reload from shop.yml should not wipe persisted counts).
     */
    public synchronized void initStock(int page, int slot, int maxStock) {
        String key = stockKey(page, slot);
        if (!stockMap.containsKey(key)) {
            stockMap.put(key, maxStock);
        }
    }

    /** Decrements stock by 1 and persists. Returns false if the item is out of stock. */
    public synchronized boolean tryConsumeStock(int page, int slot) {
        String key = stockKey(page, slot);
        if (!stockMap.containsKey(key)) return true; // unlimited
        int current = stockMap.get(key);
        if (current <= 0) return false;
        stockMap.put(key, current - 1);
        saveStockToFile();
        return true;
    }

    /** Restores one unit of stock after a failed purchase (no-op for unlimited slots). */
    public synchronized void restoreStock(int page, int slot) {
        String key = stockKey(page, slot);
        if (!stockMap.containsKey(key)) return;
        stockMap.put(key, stockMap.get(key) + 1);
        saveStockToFile();
    }

    // --- Inner Class ---
    public class ShopItem {
        private final ItemStack realItem;
        private final double basePrice;
        /** Non-null for mystery CE book offers (Common / Rare / Legendary). */
        private final String mysteryTier;
        /** Non-null: run as console on purchase instead of giving {@link #realItem}. */
        private final List<String> consoleCommands;
        /** -1 = unlimited; >0 = initial max stock (persisted externally per page:slot key). */
        private final int maxStock;

        public ShopItem(ItemStack item, double price) {
            this(item, price, null, null, -1);
        }

        public ShopItem(ItemStack item, double price, String mysteryTier, List<String> consoleCommands) {
            this(item, price, mysteryTier, consoleCommands, -1);
        }

        public ShopItem(ItemStack item, double price, String mysteryTier, List<String> consoleCommands, int maxStock) {
            this.realItem = item;
            this.basePrice = price;
            this.mysteryTier = mysteryTier;
            this.maxStock = maxStock;
            if (consoleCommands != null && !consoleCommands.isEmpty()) {
                this.consoleCommands = Collections.unmodifiableList(new ArrayList<>(consoleCommands));
            } else {
                this.consoleCommands = null;
            }
        }

        public String getMysteryTier() {
            return mysteryTier;
        }

        public boolean isConsoleDelivery() {
            return consoleCommands != null;
        }

        public List<String> getConsoleCommands() {
            return consoleCommands;
        }

        public int getMaxStock() {
            return maxStock;
        }

        public ItemStack getDisplayStack(int discountPercent) {
            return getDisplayStack(discountPercent, -1);
        }

        public ItemStack getDisplayStack(int discountPercent, int currentStock) {
            ItemStack display = visibleShopIcon(realItem);
            ItemMeta meta = display.getItemMeta();
            if (meta == null) return display;
            List<String> lore = (meta.hasLore()) ? new ArrayList<>(meta.getLore()) : new ArrayList<>();

            lore.add(ChatUtil.color("&8&m─────────────────"));

            if (currentStock == 0) {
                lore.add(ChatUtil.color("&c&lSOLD OUT"));
            } else {
                if (discountPercent > 0) {
                    double finalPrice = basePrice * (1.0 - (discountPercent / 100.0));
                    lore.add(ChatUtil.color("&7Price: &m$" + (int) basePrice + "&r &a$" + (int) finalPrice));
                    lore.add(ChatUtil.color("&7Discount: &e" + discountPercent + "% OFF"));
                    lore.add(ChatUtil.color("&8(Rank perk)"));
                } else {
                    lore.add(ChatUtil.color("&7Cost: &a$" + (int) basePrice));
                }
                if (currentStock > 0) {
                    lore.add(ChatUtil.color("&7Stock: &e" + currentStock + " left"));
                }
                lore.add(ChatUtil.color("&8&m─────────────────"));
                lore.add(ChatUtil.color("&eClick to purchase"));
            }

            meta.setLore(lore);
            display.setItemMeta(meta);
            return display;
        }

        public ItemStack getRealItem() {
            return realItem.clone();
        }

        /**
         * 1.8 survival (and some filters) skip {@code ENCHANTED_BOOK} with no
         * StoredEnchantments NBT. Staff in creative still see those icons.
         * Rebuild a clean display copy so players see the same shelf.
         */
        private ItemStack visibleShopIcon(ItemStack source) {
            if (source == null) return new ItemStack(Material.BOOK);
            if (source.getType() != Material.ENCHANTED_BOOK) {
                return source.clone();
            }
            ItemMeta srcMeta = source.getItemMeta();
            ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
            EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
            if (meta == null) return source.clone();
            boolean stored = false;
            if (srcMeta instanceof EnchantmentStorageMeta) {
                for (Map.Entry<Enchantment, Integer> e
                        : ((EnchantmentStorageMeta) srcMeta).getStoredEnchants().entrySet()) {
                    if (e.getKey() == null || e.getValue() == null || e.getValue() <= 0) continue;
                    meta.addStoredEnchant(e.getKey(), e.getValue(), true);
                    stored = true;
                }
            }
            if (!stored) {
                meta.addStoredEnchant(Enchantment.DURABILITY, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_POTION_EFFECTS);
            }
            if (srcMeta != null) {
                if (srcMeta.hasDisplayName()) meta.setDisplayName(srcMeta.getDisplayName());
                if (srcMeta.hasLore()) meta.setLore(new ArrayList<String>(srcMeta.getLore()));
                if (srcMeta.hasItemFlag(ItemFlag.HIDE_ENCHANTS)) {
                    meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                }
            }
            book.setItemMeta(meta);
            return book;
        }

        public double getPrice() {
            return basePrice;
        }
    }
}