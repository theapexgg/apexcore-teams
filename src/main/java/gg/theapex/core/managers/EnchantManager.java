package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

public class EnchantManager {

    private final ApexCore plugin;

    // --- TABLE LOCATIONS ---
    private final List<Location> mainTables = new CopyOnWriteArrayList<>();
    private File tableFile;

    // --- CACHED GUIS ---
    public static final String TITLE_HELP = GuiTitles.action("ENCHANTS");
    public static final String TITLE_ENCHANTER = GuiTitles.action("ENCHANTER");

    private Inventory cachedHelpMenu;
    private Inventory cachedEnchanterMenu;

    public EnchantManager(ApexCore plugin) {
        this.plugin = plugin;
        this.tableFile = new File(plugin.getDataFolder(), "enchant_tables.yml");
        loadTables();
        buildCachedHelpMenu();
        buildCachedEnchanterMenu();
    }

    // =========================================================================
    // 1. MAIN TABLE MANAGEMENT (ASYNC IO SAFE)
    // =========================================================================

    public boolean isTableLocation(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        for (Location stored : mainTables) {
            if (stored.getWorld() == null) continue;
            if (stored.getWorld().equals(loc.getWorld()) &&
                    stored.getBlockX() == loc.getBlockX() &&
                    stored.getBlockY() == loc.getBlockY() &&
                    stored.getBlockZ() == loc.getBlockZ()) {
                return true;
            }
        }
        return false;
    }

    public boolean addTable(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (isTableLocation(loc)) return false;
        mainTables.add(loc.getBlock().getLocation());
        saveTablesAsync();
        return true;
    }

    public boolean removeTable(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        boolean removed = mainTables.removeIf(stored ->
                stored.getWorld() != null
                        && stored.getWorld().equals(loc.getWorld())
                        && stored.getBlockX() == loc.getBlockX()
                        && stored.getBlockY() == loc.getBlockY()
                        && stored.getBlockZ() == loc.getBlockZ());
        if (removed) saveTablesAsync();
        return removed;
    }

    public List<Location> getTables() {
        return new ArrayList<>(mainTables);
    }

    private void loadTables() {
        mainTables.clear();
        if (!tableFile.exists()) return;
        try {
            FileConfiguration cfg = YamlConfiguration.loadConfiguration(tableFile);
            List<String> serialized = cfg.getStringList("main_tables");
            if (serialized == null) return;
            for (String entry : serialized) {
                if (entry == null || entry.isEmpty()) continue;
                String[] parts = entry.split(",");
                if (parts.length < 4) continue;
                org.bukkit.World world = Bukkit.getWorld(parts[0]);
                if (world == null) continue;
                try {
                    int x = Integer.parseInt(parts[1].trim());
                    int y = Integer.parseInt(parts[2].trim());
                    int z = Integer.parseInt(parts[3].trim());
                    mainTables.add(new Location(world, x, y, z));
                } catch (NumberFormatException ignored) { }
            }
            plugin.getLogger().info("Loaded " + mainTables.size() + " Enchanter table location(s).");
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to load enchant_tables.yml: " + e.getMessage());
        }
    }

    private void saveTablesAsync() {
        final List<Location> snapshot = new ArrayList<>(mainTables);
        final File file = tableFile;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                YamlConfiguration asyncConfig = new YamlConfiguration();
                List<String> serialized = new ArrayList<>(snapshot.size());
                for (Location loc : snapshot) {
                    if (loc.getWorld() == null) continue;
                    serialized.add(loc.getWorld().getName() + "," + loc.getBlockX() + ","
                            + loc.getBlockY() + "," + loc.getBlockZ());
                }
                asyncConfig.set("main_tables", serialized);
                asyncConfig.save(file);
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to async save table locations!");
                e.printStackTrace();
            }
        });
    }

    // =========================================================================
    // 2. BOOK GENERATION & LOGIC
    // =========================================================================

    public void buyBookDirectly(Player p, int tier, double cashCost) {
        if (plugin.getEconomyManager() == null || !plugin.getEconomyManager().has(p, cashCost)) {
            p.sendMessage(ChatUtil.channel("ENCHANT")
                    + ChatUtil.color("&cYou need &a$" + (int) cashCost + " &cfor this book."));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }
        if (p.getInventory().firstEmpty() == -1) {
            p.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&cYour inventory is full."));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        plugin.getEconomyManager().withdraw(p, cashCost);
        p.getInventory().addItem(getCustomBook(tier));
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 2f);
        p.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&aPurchased a custom enchant book."));
    }

    public ItemStack getCustomBook(int tier) {
        ApexEnchant enchant = getRandomEnchant(tier);
        if (enchant == null) return getVanillaBook(tier);

        int level = getWeightedLevel(enchant.getMaxLevel());
        return createSecureBook(enchant, level);
    }

    private ApexEnchant getRandomEnchant(int tier) {
        List<ApexEnchant> candidates = new ArrayList<>();
        int totalWeight = 0;
        EnchantSettings settings = plugin.getEnchantSettings();
        for (ApexEnchant e : ApexEnchant.values()) {
            if (e.getRarityTier() != tier) continue;
            int w = settings != null ? settings.getRollWeight(e) : e.getWeight();
            if (w <= 0) continue; // retired / disabled from rolls
            candidates.add(e);
            totalWeight += w;
        }
        if (candidates.isEmpty() || totalWeight <= 0) return null;

        int rnd = ThreadLocalRandom.current().nextInt(totalWeight);
        int current = 0;
        for (ApexEnchant e : candidates) {
            int w = settings != null ? settings.getRollWeight(e) : e.getWeight();
            current += w;
            if (rnd < current) return e;
        }
        return candidates.get(candidates.size() - 1);
    }

    public ItemStack createSecureBook(ApexEnchant enchant, int level) {
        level = Math.max(1, Math.min(level, enchant.getMaxLevel()));
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        String color = enchant.getRarity().getColor();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', color + enchant.getDisplayName(level)));

        List<String> lore = new ArrayList<>();
        lore.addAll(gg.theapex.core.utils.CustomEnchantUtil.descriptionBulletLines(enchant));
        lore.add("");
        lore.add(ChatColor.YELLOW + "Drag & Drop to Apply!");

        meta.setLore(lore);
        book.setItemMeta(meta);

        try {
            de.tr7zw.changeme.nbtapi.NBTItem nbt = new de.tr7zw.changeme.nbtapi.NBTItem(book);
            nbt.setInteger(gg.theapex.core.utils.CustomEnchantUtil.nbtKey(enchant), level);
            return nbt.getItem();
        } catch (Throwable ignored) {
            return book;
        }
    }

    /** Give a secure CE book to a player (drops at feet if inventory full). */
    public void giveBook(Player p, ApexEnchant enchant, int level) {
        if (p == null || enchant == null) return;
        ItemStack book = createSecureBook(enchant, level);
        if (p.getInventory().firstEmpty() == -1) {
            p.getWorld().dropItemNaturally(p.getLocation(), book);
        } else {
            p.getInventory().addItem(book);
        }
    }

    /**
     * Vanilla enchanted book with a single stored enchant at the given level.
     * Uses ignoreRestrictions so over-vanilla levels (Prot V, Unb V) survive.
     */
    public ItemStack createVanillaStoredBook(Enchantment enchant, int level) {
        if (enchant == null) return null;
        level = Math.max(1, level);
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
        if (meta == null) return book;
        meta.addStoredEnchant(enchant, level, true);
        book.setItemMeta(meta);
        return book;
    }

    private int getWeightedLevel(int max) {
        EnchantSettings settings = plugin.getEnchantSettings();
        if (settings != null) {
            return settings.rollBookLevel(max);
        }
        if (max <= 1) return 1;
        int roll = ThreadLocalRandom.current().nextInt(100);
        if (max == 2) return (roll < 70) ? 1 : 2;
        if (roll < 60) return 1;
        if (roll < 90) return 2;
        return 3;
    }

    private ItemStack getVanillaBook(int tier) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
        Enchantment[] pool = {Enchantment.DAMAGE_ALL, Enchantment.PROTECTION_ENVIRONMENTAL, Enchantment.DURABILITY};
        Enchantment sel = pool[ThreadLocalRandom.current().nextInt(pool.length)];

        int level = tier + ThreadLocalRandom.current().nextInt(2);
        if (level > sel.getMaxLevel()) level = sel.getMaxLevel();
        if (level < 1) level = 1;

        meta.addStoredEnchant(sel, level, true);
        book.setItemMeta(meta);
        return book;
    }

    // =========================================================================
    // 3. GUI BUILDERS & MANAGERS
    // =========================================================================

    private void buildCachedEnchanterMenu() {
        cachedEnchanterMenu = Bukkit.createInventory(null, 27, TITLE_ENCHANTER);
        ItemStack soft = createItem(Material.STAINED_GLASS_PANE, 7, " ");
        ItemStack hard = createItem(Material.STAINED_GLASS_PANE, 15, " ");
        for (int i = 0; i < 27; i++) {
            cachedEnchanterMenu.setItem(i, soft);
        }
        for (int i : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26}) {
            cachedEnchanterMenu.setItem(i, hard);
        }

        ItemStack common = createItem(Material.BOOK, 0, "&a&lCommon Book",
                "&7Cost &8» &a$1,200",
                "",
                "&7Random common custom enchant.",
                "",
                "&eClick to buy.");
        ItemStack rare = createItem(Material.BOOK, 0, "&e&lRare Book",
                "&7Cost &8» &e$3,500",
                "",
                "&7Random rare custom enchant.",
                "",
                "&eClick to buy.");
        ItemStack leg = createItem(Material.BOOK, 0, "&6&lLegendary Book",
                "&7Cost &8» &6$10,000",
                "",
                "&7Random legendary custom enchant.",
                "",
                "&eClick to buy.");

        cachedEnchanterMenu.setItem(11, common);
        cachedEnchanterMenu.setItem(13, rare);
        cachedEnchanterMenu.setItem(15, leg);
    }

    private void buildCachedHelpMenu() {
        cachedHelpMenu = Bukkit.createInventory(null, 54, TITLE_HELP);
        ItemStack soft = createItem(Material.STAINED_GLASS_PANE, 8, " ");
        ItemStack hard = createItem(Material.STAINED_GLASS_PANE, 15, " ");
        for (int i = 0; i < 54; i++) {
            cachedHelpMenu.setItem(i, soft);
        }
        int[] edges = {
                0, 1, 2, 3, 4, 5, 6, 7, 8,
                9, 17, 18, 26, 27, 35, 36, 44,
                45, 46, 47, 48, 49, 50, 51, 52, 53
        };
        for (int s : edges) {
            cachedHelpMenu.setItem(s, hard);
        }

        int[] centerSlots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
        int slotIndex = 0;

        for (ApexEnchant ae : ApexEnchant.values()) {
            if (slotIndex >= centerSlots.length) break;

            String color = ae.getRarity().getColor();
            List<String> lore = new ArrayList<>();
            lore.add("&7Rarity &8» " + color + ae.getRarity().getDisplayName());
            lore.add("");
            lore.addAll(gg.theapex.core.utils.CustomEnchantUtil.descriptionBulletLines(ae));
            lore.add("");
            lore.add("&7Max Level &8» &f" + ae.getMaxLevel());
            lore.add("&7Applies to &8» &f" + ae.getTypeDisplayName());

            ItemStack icon = createItem(Material.ENCHANTED_BOOK, 0, color + "&l" + ae.getDisplayName(),
                    lore.toArray(new String[0]));
            cachedHelpMenu.setItem(centerSlots[slotIndex++], icon);
        }

        ItemStack back = createItem(Material.ARROW, 0, "&c&lBACK", "&7Close this menu.");
        cachedHelpMenu.setItem(49, back);
    }

    public void openEnchanterGUI(Player p) {
        // Clone so concurrent viewers don't share click state / item ghosts
        Inventory clone = Bukkit.createInventory(null, cachedEnchanterMenu.getSize(), TITLE_ENCHANTER);
        clone.setContents(cachedEnchanterMenu.getContents());
        EnchantSettings settings = plugin.getEnchantSettings();
        if (settings != null) {
            clone.setItem(11, createItem(Material.BOOK, 0, "&a&lCommon Book",
                    "&7Cost: &a$" + (int) settings.getEnchanterPrice(1), "", "&eClick to purchase!"));
            clone.setItem(13, createItem(Material.BOOK, 0, "&e&lRare Book",
                    "&7Cost: &e$" + (int) settings.getEnchanterPrice(2), "", "&eClick to purchase!"));
            clone.setItem(15, createItem(Material.BOOK, 0, "&6&lLegendary Book",
                    "&7Cost: &6$" + (int) settings.getEnchanterPrice(3), "", "&eClick to purchase!"));
        }
        p.openInventory(clone);
    }

    public void openHelpGUI(Player p) {
        Inventory clone = Bukkit.createInventory(null, cachedHelpMenu.getSize(), TITLE_HELP);
        clone.setContents(cachedHelpMenu.getContents());
        p.openInventory(clone);
    }

    private ItemStack createItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (name != null) meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        if (lore != null && lore.length > 0) {
            List<String> l = new ArrayList<>(lore.length);
            for (String s : lore) l.add(ChatColor.translateAlternateColorCodes('&', s));
            meta.setLore(l);
        }
        item.setItemMeta(meta);
        return item;
    }
}
