package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Sorts;
import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.gui.MobShopAdminGUI;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class MobCoinManager implements Listener {

    // ─── Constants ────────────────────────────────────────────────────────────
    private static final String TITLE = ApexTypography.channelLine("MOBSHOP", "&eMobShop");
    public static final String TAB_ARMOR   = "armor";
    public static final String TAB_WEAPONS = "weapons";
    public static final String TAB_UTIL    = "util";
    public static final String TAB_KEYS    = "keys";
    private static final int SHOP_FORMAT = 1;

    private static final long ROTATION_MS   = 24L * 60L * 60L * 1000L; // 24 hours
    private static final int  ROTATING_SHOW = 10; // util items shown per rotation
    private static final int  ROTATING_SPECIAL_SHOW = 2; // seasonal set pieces (util tab)

    // Slots for items in the 3-row content area (cols 1-7 of rows 2-4)
    public static final int[] ITEM_SLOTS = {
        19, 20, 21, 22, 23, 24, 25,
        28, 29, 30, 31, 32, 33, 34,
        37, 38, 39, 40, 41, 42, 43
    };

    // ─── State ────────────────────────────────────────────────────────────────
    private final ApexCore plugin;

    private final List<ShopEntry> essentialEntries = new ArrayList<>();
    private final List<ShopEntry> enchantEntries   = new ArrayList<>();
    private final List<ShopEntry> pinnedUtilEntries      = new ArrayList<>();
    private final List<ShopEntry> rotatingPool           = new ArrayList<>();
    private final List<ShopEntry> activeRotating         = new ArrayList<>();
    private final List<ShopEntry> specialSetRotatingPool = new ArrayList<>();
    private final List<ShopEntry> activeSpecialSetRotating = new ArrayList<>();
    private final List<ShopEntry> keyEntries           = new ArrayList<>();

    private final Map<UUID, String> openTab              = new ConcurrentHashMap<>();
    private final Map<UUID, Long>   personalBoosterExpiry = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> dailyEarned          = new ConcurrentHashMap<>();
    private volatile String dailyEarnKey = new java.text.SimpleDateFormat("yyyy-MM-dd").format(new java.util.Date());
    private volatile long globalBoosterExpiry = 0L;

    private volatile long nextRotateAt = 0L;
    private BukkitTask rotateTask;

    private final List<MobCoinEntry> topMobCoins = new ArrayList<>();
    private long mobCoinsTopLastUpdate = 0L;
    private static final long MOB_COINS_TOP_INTERVAL_MS = 120_000L;

    // ─── Constructor ──────────────────────────────────────────────────────────
    public MobCoinManager(ApexCore plugin) {
        this.plugin = plugin;
        loadOrSeedCatalog();
        rotateStock();
        startRotateTask();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getPluginManager().registerEvents(new MobShopAdminGUI(), plugin);
    }

    // ─── Economy helpers ──────────────────────────────────────────────────────
    public int getBalance(UUID uuid) {
        return plugin.getPlayerDataManager().getMobCoins(uuid);
    }

    /** @return coins actually granted after scaling, probabilistic rounding, and the daily cap */
    public int addMobCoins(Player player, int baseAmount) {
        if (baseAmount <= 0 || player == null) return 0;
        // Global economy nerf knob — scales every MobCoin source (default 0.75x).
        double globalScale = plugin.getConfig().getDouble("mobcoins.global-earn-multiplier", 0.75);
        if (globalScale <= 0) globalScale = 1.0;
        double payout = baseAmount * globalScale * getCurrentMultiplier(player);
        // S3 earn nerf: fractional payouts are a chance, not a guaranteed round-up.
        // A 0.5x-scaled 1-coin kill pays 1 coin half the time instead of always.
        int finalAmount = (int) Math.floor(payout);
        double fraction = payout - finalAmount;
        if (fraction > 0 && ThreadLocalRandom.current().nextDouble() < fraction) {
            finalAmount++;
        }
        if (finalAmount <= 0) return 0;
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd").format(new java.util.Date());
        if (!today.equals(dailyEarnKey)) {
            dailyEarnKey = today;
            dailyEarned.clear();
        }
        int cap = plugin.getConfig().getInt("mobcoins.daily-earn-cap", 0);
        if (cap > 0) {
            int earned = dailyEarned.getOrDefault(player.getUniqueId(), 0);
            if (earned >= cap) return 0;
            finalAmount = Math.min(finalAmount, cap - earned);
            if (finalAmount <= 0) return 0;
            dailyEarned.put(player.getUniqueId(), earned + finalAmount);
        }
        plugin.getPlayerDataManager().addMobCoins(player.getUniqueId(), finalAmount);
        return finalAmount;
    }

    /** Awards MobCoins for a counted KitPvP kill (config: mobcoins.pvp-kill-reward). */
    public void awardPvpKillMobCoins(Player killer) {
        if (killer == null) return;
        int base = plugin.getConfig().getInt("mobcoins.pvp-kill-reward", 1);
        if (base <= 0) return;
        int granted = addMobCoins(killer, base);
        if (granted <= 0) return;
        killer.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &7+&6" + granted + " &eMobCoin" + (granted == 1 ? "" : "s") + " &7(PvP kill)"));
    }

    /** Deducts MobCoins on KitPvP death (config: mobcoins.death-penalty). Balance floors at 0. */
    public void applyDeathPenalty(Player victim) {
        if (victim == null) return;
        int penalty = plugin.getConfig().getInt("mobcoins.death-penalty", 1);
        if (penalty <= 0) return;
        int before = getBalance(victim.getUniqueId());
        if (before <= 0) return;
        plugin.getPlayerDataManager().removeMobCoins(victim.getUniqueId(), penalty);
        int removed = Math.min(penalty, before);
        victim.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &c-" + removed + " &eMobCoin" + (removed == 1 ? "" : "s") + " &7(death)"));
    }

    /** Awards MobCoins for finishing a minigame event (config: mobcoins.event-participation-reward). */
    public void awardEventParticipationMobCoins(Player player) {
        if (player == null) return;
        int base = plugin.getConfig().getInt("mobcoins.event-participation-reward", 5);
        if (base <= 0) return;
        addMobCoins(player, base);
        player.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &7+&6" + base + " &eMobCoin" + (base == 1 ? "" : "s") + " &7(event participation)"));
    }

    public boolean spend(UUID uuid, int amount) {
        if (amount <= 0) return false;
        return plugin.getPlayerDataManager().removeMobCoins(uuid, amount);
    }

    /** Refreshes cached MobCoins leaderboard (async Mongo + live online balances). */
    public void updateMobCoinsTop() {
        if (!plugin.isEnabled()) return;
        if (System.currentTimeMillis() - mobCoinsTopLastUpdate < MOB_COINS_TOP_INTERVAL_MS) return;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (!plugin.isEnabled()) return;
            try {
                Map<UUID, MobCoinEntry> merged = new HashMap<>();

                if (plugin.getMongoManager() != null && plugin.getMongoManager().getPlayerCollection() != null) {
                    MongoCollection<Document> collection = plugin.getMongoManager().getPlayerCollection();
                    try (MongoCursor<Document> cursor = collection.find(new Document("mobCoins", new Document("$gt", 0)))
                            .sort(Sorts.descending("mobCoins"))
                            .limit(150)
                            .iterator()) {
                        while (cursor.hasNext()) {
                            Document doc = cursor.next();
                            try {
                                UUID uuid = UUID.fromString(doc.getString("_id"));
                                int coins = doc.getInteger("mobCoins", 0);
                                if (coins <= 0) continue;
                                String name = doc.getString("name");
                                if (name == null || name.isEmpty()) {
                                    OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
                                    name = offline.getName() != null ? offline.getName() : "Unknown";
                                }
                                merged.put(uuid, new MobCoinEntry(uuid, name, coins));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }

                for (Player online : Bukkit.getOnlinePlayers()) {
                    UUID uuid = online.getUniqueId();
                    int live = getBalance(uuid);
                    if (live <= 0) continue;
                    merged.put(uuid, new MobCoinEntry(uuid, online.getName(), live));
                }

                List<MobCoinEntry> sorted = new ArrayList<>(merged.values());
                sorted.sort(Comparator.comparingInt((MobCoinEntry e) -> e.balance).reversed());

                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!plugin.isEnabled()) return;
                    synchronized (topMobCoins) {
                        topMobCoins.clear();
                        int limit = Math.min(100, sorted.size());
                        for (int i = 0; i < limit; i++) {
                            topMobCoins.add(sorted.get(i));
                        }
                    }
                    mobCoinsTopLastUpdate = System.currentTimeMillis();
                });
            } catch (Exception e) {
                plugin.getLogger().warning("[MobCoins] Baltop update failed: " + e.getMessage());
            }
        });
    }

    public int getMobCoinsTopListedCount() {
        synchronized (topMobCoins) {
            return topMobCoins.size();
        }
    }

    public String getMobCoinTopLine(int position) {
        synchronized (topMobCoins) {
            if (position < 1 || position - 1 >= topMobCoins.size()) {
                return " §7#" + position + " §8| §7§o-";
            }
            MobCoinEntry entry = topMobCoins.get(position - 1);
            String color = getMobCoinTopRankColor(position);
            String name = entry.name != null ? entry.name : "?";
            return String.format(" %s§l#%d §8| §e%s §8| %s",
                    color, position, name, formatMobCoins(entry.balance));
        }
    }

    public String getMobCoinTopRank(UUID uuid) {
        synchronized (topMobCoins) {
            for (int i = 0; i < topMobCoins.size(); i++) {
                if (topMobCoins.get(i).uuid.equals(uuid)) {
                    return "#" + (i + 1);
                }
            }
        }
        return "-";
    }

    public int getMobCoinTopBalance(UUID uuid) {
        return getBalance(uuid);
    }

    public String formatMobCoins(int balance) {
        if (balance >= 1_000_000) return String.format("§6%.1fM §eMC", balance / 1_000_000.0);
        if (balance >= 1_000) return String.format("§e%,dk §6MC", balance / 1_000);
        return "§6" + String.format("%,d", balance) + " §eMC";
    }

    private String getMobCoinTopRankColor(int position) {
        if (position == 1) return "§6";
        if (position == 2) return "§f";
        if (position == 3) return "§e";
        return "§7";
    }

    public void activatePersonalBooster(Player player, int seconds) {
        if (seconds <= 0) return;
        personalBoosterExpiry.put(player.getUniqueId(),
                System.currentTimeMillis() + (seconds * 1000L));
        player.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &aPersonal MobCoin booster activated! &7(&ex2.0 &7for &e" + seconds + "s&7)"));
    }

    /** Extends an active personal booster or starts a new one (used by consumable booster items). */
    public void extendPersonalBooster(Player player, int addSeconds) {
        if (addSeconds <= 0) return;
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        long current = personalBoosterExpiry.getOrDefault(uuid, 0L);
        long base = current > now ? current : now;
        personalBoosterExpiry.put(uuid, base + (addSeconds * 1000L));
        player.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &aPersonal MobCoin booster activated! &7(&ex2.0 &7for &e" + addSeconds + "s&7)"));
    }

    public void activateGlobalBooster(int seconds) {
        if (seconds <= 0) return;
        globalBoosterExpiry = System.currentTimeMillis() + (seconds * 1000L);
        Bukkit.broadcastMessage(ChatUtil.color(
                "&6&lAPEX &8» &e⚡ &aGlobal MobCoin booster activated! &7(&ex1.5 &7for &e" + seconds + "s&7)"));
    }

    // ─── Open ─────────────────────────────────────────────────────────────────
    public void openShop(Player player) {
        openShop(player, TAB_ARMOR);
    }

    public void openShop(Player player, String tab) {
        if (player == null) return;
        String resolved = normalizeTab(tab);
        openTab.put(player.getUniqueId(), resolved);
        player.openInventory(buildInventory(player, resolved));
    }

    // ─── Events ───────────────────────────────────────────────────────────────
    @EventHandler
    public void onShopClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getInventory() == null || !TITLE.equals(event.getInventory().getTitle())) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getInventory().getSize()) return;

        // Tab: Armor (slot 12)
        if (slot == 12) {
            openTab.put(player.getUniqueId(), TAB_ARMOR);
            player.openInventory(buildInventory(player, TAB_ARMOR));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        // Tab: Weapons (slot 13)
        if (slot == 13) {
            openTab.put(player.getUniqueId(), TAB_WEAPONS);
            player.openInventory(buildInventory(player, TAB_WEAPONS));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        // Tab: Utility (slot 14)
        if (slot == 14) {
            openTab.put(player.getUniqueId(), TAB_UTIL);
            player.openInventory(buildInventory(player, TAB_UTIL));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }
        // Tab: Keys (slot 15)
        if (slot == 15) {
            openTab.put(player.getUniqueId(), TAB_KEYS);
            player.openInventory(buildInventory(player, TAB_KEYS));
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            return;
        }

        // Item purchase
        String tab = openTab.getOrDefault(player.getUniqueId(), TAB_ARMOR);
        List<ShopEntry> source;
        if (TAB_WEAPONS.equals(tab)) {
            source = enchantEntries;
        } else if (TAB_UTIL.equals(tab)) {
            source = getUtilTabEntries();
        } else if (TAB_KEYS.equals(tab)) {
            source = keyEntries;
        } else {
            source = essentialEntries;
        }

        int entryIndex = slotToEntry(slot);
        if (entryIndex < 0 || entryIndex >= source.size()) return;

        ShopEntry entry = source.get(entryIndex);
        if (!spend(player.getUniqueId(), entry.cost)) {
            player.sendMessage(ChatUtil.color(
                    "&6&lAPEX &8» &cInsufficient MobCoins! &7Cost: &6" + entry.cost));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        giveShopReward(player, entry);
        player.sendMessage(ChatUtil.color(
                "&6&lAPEX &8» &7Purchased &e" + entry.name + " &7for &6" + entry.cost + " &7MobCoins!"));
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.3f);
        player.openInventory(buildInventory(player, tab));
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        // Keep last selected tab between close/open so purchases always resolve from the visible category.
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onShopDrag(InventoryDragEvent event) {
        if (event.getView() == null || !TITLE.equals(event.getView().getTitle())) return;
        int top = event.getView().getTopInventory().getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < top) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // ─── GUI builder  (StatsGUI-matching palette) ────────────────────────────
    private Inventory buildInventory(Player player, String tab) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        // Palette mirrors StatsGUI: black inner, gray border rows, gold corner accents
        ItemStack dark   = pane((short) 15, " ");  // black — inner background
        ItemStack border = pane((short) 7,  " ");  // gray  — top/bottom rows
        ItemStack accent = pane((short) 4,  " ");  // yellow — corner accents
        ItemStack mid    = pane((short) 8,  " ");  // light gray — side columns

        // Top row (0-8)
        for (int i = 0; i < 9; i++) inv.setItem(i, (i == 0 || i == 8) ? accent : border);
        // Bottom row (45-53)
        for (int i = 45; i < 54; i++) inv.setItem(i, (i == 45 || i == 53) ? accent : border);
        // Left/right column (rows 1-4)
        for (int row = 1; row <= 4; row++) {
            inv.setItem(row * 9,     mid);
            inv.setItem(row * 9 + 8, mid);
        }
        // Inner background (rows 1-4, columns 1-7)
        for (int row = 1; row <= 4; row++) {
            for (int col = 1; col <= 7; col++) {
                inv.setItem(row * 9 + col, dark);
            }
        }

        // ── Row 1 info bar ──────────────────────────────────────────────────
        inv.setItem(10, balanceItem(player));

        boolean isArmor   = TAB_ARMOR.equals(tab);
        boolean isWeapons = TAB_WEAPONS.equals(tab);
        boolean isUtil    = TAB_UTIL.equals(tab);
        boolean isKeys    = TAB_KEYS.equals(tab);

        inv.setItem(12, tabItem(Material.DIAMOND_CHESTPLATE, "&6Armor",
                isArmor, "&7Protection gear and upgrades"));
        inv.setItem(13, tabItem(Material.DIAMOND_SWORD, "&cWeapons",
                isWeapons, "&7Swords, bows and combat enchants"));
        inv.setItem(14, tabItem(Material.BLAZE_POWDER, "&eUtil",
                isUtil, "&7Fight restock always in stock",
                "&7Chase items rotate in: &e"
                        + formatDuration(Math.max(0L, nextRotateAt - System.currentTimeMillis()))));
        inv.setItem(15, tabItem(Material.TRIPWIRE_HOOK, "&bKeys",
                isKeys, "&7Direct crate key purchases"));

        inv.setItem(16, boosterItem(player));
        inv.setItem(49, pane((short) 7, " "));

        // ── Content items ────────────────────────────────────────────────────
        List<ShopEntry> entries;
        if (TAB_WEAPONS.equals(tab)) {
            entries = enchantEntries;
        } else if (TAB_UTIL.equals(tab)) {
            entries = getUtilTabEntries();
        } else if (TAB_KEYS.equals(tab)) {
            entries = keyEntries;
        } else {
            entries = essentialEntries;
        }

        for (int i = 0; i < entries.size() && i < ITEM_SLOTS.length; i++) {
            inv.setItem(ITEM_SLOTS[i], entries.get(i).asDisplayItem());
        }

        return inv;
    }

    // ─── Item builders ────────────────────────────────────────────────────────
    private ItemStack pane(short colorData, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, colorData);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack balanceItem(Player player) {
        ItemStack item = new ItemStack(Material.GOLD_NUGGET);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lYour Balance"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        lore.add(ChatUtil.color("  &6" + getBalance(player.getUniqueId()) + " &eMobCoins"));
        double mult = getCurrentMultiplier(player);
        if (mult > 1.0) {
            lore.add(ChatUtil.color(""));
            lore.add(ChatUtil.color("  &a⚡ &fMultiplier: &e" + String.format("%.1fx", mult)));
        }
        lore.add(ChatUtil.color("&8&m─────────────────"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack tabItem(Material mat, String label, boolean active, String... loreLine) {
        ItemStack item = new ItemStack(active ? Material.EMERALD : mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(active
                ? ChatUtil.color("&a&l▶ " + ChatColor.stripColor(ChatUtil.color(label)))
                : ChatUtil.color("&7" + ChatColor.stripColor(ChatUtil.color(label))));
        List<String> lore = new ArrayList<>();
        for (String l : loreLine) lore.add(ChatUtil.color(l));
        if (!active) lore.add(ChatUtil.color("&7Click to switch."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack boosterItem(Player player) {
        long now = System.currentTimeMillis();
        boolean hasPersonal = personalBoosterExpiry.getOrDefault(player.getUniqueId(), 0L) > now;
        boolean hasGlobal   = globalBoosterExpiry > now;
        ItemStack item = new ItemStack(Material.BLAZE_POWDER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lActive Boosters"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        if (hasPersonal) {
            long sLeft = (personalBoosterExpiry.get(player.getUniqueId()) - now) / 1000L;
            lore.add(ChatUtil.color("  &a⚡ &fPersonal &ex2.0"));
            lore.add(ChatUtil.color("  &7Expires: &e" + formatDuration(sLeft * 1000L)));
        } else {
            lore.add(ChatUtil.color("  &8⚡ &7Personal: &cInactive"));
        }
        if (hasGlobal) {
            long sLeft = (globalBoosterExpiry - now) / 1000L;
            lore.add(ChatUtil.color("  &e⚡ &fGlobal &ex1.5"));
            lore.add(ChatUtil.color("  &7Expires: &e" + formatDuration(sLeft * 1000L)));
        } else {
            lore.add(ChatUtil.color("  &8⚡ &7Global: &cInactive"));
        }
        lore.add(ChatUtil.color("&8&m─────────────────"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ─── Slot mapping ─────────────────────────────────────────────────────────
    public static int slotToEntry(int slot) {
        for (int i = 0; i < ITEM_SLOTS.length; i++) {
            if (ITEM_SLOTS[i] == slot) return i;
        }
        return -1;
    }

    // ─── Multiplier ───────────────────────────────────────────────────────────
    private static final String[] RANK_IDS     = {"apex", "serpent", "vanguard", "warrior"};
    private static final String[] RANK_LABELS  = {"APEX", "Serpent", "Vanguard", "Warrior"};
    private static final double[] RANK_MULTS   = {2.0, 2.0, 1.5, 1.25};

    /** Checks both {@code apex.rank.<rank>} (LuckPerms groups) and {@code apex_rank_<rank>}. */
    private boolean hasRankPermission(Player player, String rank) {
        return player.hasPermission("apex.rank." + rank) || player.hasPermission("apex_rank_" + rank);
    }

    /** Highest paid rank wins — Warrior 1.25x, Vanguard 1.5x, Serpent/APEX 2x. */
    public double getRankMultiplier(Player player) {
        for (int i = 0; i < RANK_IDS.length; i++) {
            if (hasRankPermission(player, RANK_IDS[i])) return RANK_MULTS[i];
        }
        return 1.0;
    }

    /** Display label for the active rank boost, or {@code null} if none. */
    public String getRankMultiplierLabel(Player player) {
        for (int i = 0; i < RANK_IDS.length; i++) {
            if (hasRankPermission(player, RANK_IDS[i])) return RANK_LABELS[i];
        }
        return null;
    }

    public boolean hasPersonalBooster(Player player) {
        return personalBoosterExpiry.getOrDefault(player.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    public boolean hasGlobalBooster() {
        return globalBoosterExpiry > System.currentTimeMillis();
    }

    public double getCurrentMultiplier(Player player) {
        double mult = 1.0;
        if (hasPersonalBooster(player)) mult *= 2.0;
        if (hasGlobalBooster()) mult *= 1.5;
        mult *= getRankMultiplier(player);
        return mult;
    }

    public void sendBalanceMessage(Player player) {
        int balance = getBalance(player.getUniqueId());
        player.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Balance: &6" + balance + " &eMobCoins"));

        String rankLabel = getRankMultiplierLabel(player);
        double rankMult = getRankMultiplier(player);
        boolean personal = hasPersonalBooster(player);
        boolean global = hasGlobalBooster();
        double total = getCurrentMultiplier(player);

        if (rankLabel != null) {
            player.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Rank (&f" + rankLabel + "&7): &e"
                    + String.format("%.2fx", rankMult)));
        }
        if (personal) {
            player.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Personal booster: &e2.0x"));
        }
        if (global) {
            player.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Global booster: &e1.5x"));
        }
        if (total > 1.0) {
            player.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Total earn multiplier: &a&l"
                    + String.format("%.2fx", total)));
        } else if (rankLabel == null) {
            player.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Rank boosts: &bWarrior &71.25x &8· "
                    + "&dVanguard &71.5x &8· &aSerpent/&6APEX &72x"));
        }

        int killReward = plugin.getConfig().getInt("mobcoins.pvp-kill-reward", 1);
        int deathPenalty = plugin.getConfig().getInt("mobcoins.death-penalty", 1);
        int hourlyReward = plugin.getConfig().getInt("mobcoins.playtime-hourly-reward", 1);
        int eventReward = plugin.getConfig().getInt("mobcoins.event-participation-reward", 5);
        player.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Earn: &6+" + killReward + " &7per PvP kill"
                + (deathPenalty > 0 ? " &8| &c-" + deathPenalty + " &7per death" : "")
                + " &8| &6+" + hourlyReward + " &7per hour"
                + " &8| &6+" + eventReward + " &7per event"));
    }

    // ─── Rotation ─────────────────────────────────────────────────────────────
    private void startRotateTask() {
        if (rotateTask != null) rotateTask.cancel();
        rotateTask = new BukkitRunnable() {
            @Override public void run() {
                if (System.currentTimeMillis() >= nextRotateAt) rotateStock();
            }
        }.runTaskTimer(plugin, 20L, 20L * 60L); // check every 1 min
    }

    private void refreshSpecialSetRotatingPool() {
        // Seasonal special sets stay crate-only — no MobShop listings.
        specialSetRotatingPool.clear();
    }

    private void rotateStock() {
        refreshSpecialSetRotatingPool();

        activeRotating.clear();
        List<ShopEntry> pool = new ArrayList<>(rotatingPool);
        Collections.shuffle(pool, ThreadLocalRandom.current() instanceof Random
                ? (Random) ThreadLocalRandom.current() : new Random());
        for (int i = 0; i < Math.min(ROTATING_SHOW, pool.size()); i++) {
            activeRotating.add(pool.get(i));
        }

        activeSpecialSetRotating.clear();
        List<ShopEntry> specialPool = new ArrayList<>(specialSetRotatingPool);
        Collections.shuffle(specialPool, ThreadLocalRandom.current() instanceof Random
                ? (Random) ThreadLocalRandom.current() : new Random());
        for (int i = 0; i < Math.min(ROTATING_SPECIAL_SHOW, specialPool.size()); i++) {
            activeSpecialSetRotating.add(specialPool.get(i));
        }

        nextRotateAt = System.currentTimeMillis() + ROTATION_MS;
    }

    private List<ShopEntry> getUtilTabEntries() {
        List<ShopEntry> merged = new ArrayList<ShopEntry>(
                pinnedUtilEntries.size() + activeSpecialSetRotating.size() + activeRotating.size());
        merged.addAll(pinnedUtilEntries);
        merged.addAll(activeSpecialSetRotating);
        merged.addAll(activeRotating);
        return merged;
    }

    public static String normalizeTab(String tab) {
        if (tab == null) return TAB_ARMOR;
        String lower = tab.toLowerCase(Locale.ROOT);
        if (TAB_WEAPONS.equals(lower) || "enchants".equals(lower)) return TAB_WEAPONS;
        if (TAB_UTIL.equals(lower) || "rotating".equals(lower)) return TAB_UTIL;
        if (TAB_KEYS.equals(lower)) return TAB_KEYS;
        return TAB_ARMOR;
    }

    public List<ShopEntry> getCatalog(String tab) {
        return catalogList(normalizeTab(tab));
    }

    public int catalogSize(String tab) {
        return catalogList(normalizeTab(tab)).size();
    }

    public ShopEntry getListing(String tab, int index) {
        List<ShopEntry> list = catalogList(normalizeTab(tab));
        if (index < 0 || index >= list.size()) return null;
        return list.get(index);
    }

    public boolean addListing(String tab, ItemStack cursor) {
        ShopEntry entry = listingFromCursor(cursor);
        if (entry == null) return false;
        List<ShopEntry> list = catalogList(normalizeTab(tab));
        if (list.size() >= ITEM_SLOTS.length) return false;
        list.add(entry);
        afterCatalogChange(normalizeTab(tab));
        return true;
    }

    public boolean replaceListing(String tab, int index, ItemStack cursor) {
        ShopEntry next = listingFromCursor(cursor);
        if (next == null) return false;
        List<ShopEntry> list = catalogList(normalizeTab(tab));
        if (index < 0 || index >= list.size()) return false;
        ShopEntry prev = list.get(index);
        next.cost = prev.cost;
        list.set(index, next);
        afterCatalogChange(normalizeTab(tab));
        return true;
    }

    public boolean removeListing(String tab, int index) {
        List<ShopEntry> list = catalogList(normalizeTab(tab));
        if (index < 0 || index >= list.size()) return false;
        list.remove(index);
        afterCatalogChange(normalizeTab(tab));
        return true;
    }

    public int adjustCost(String tab, int index, int delta) {
        List<ShopEntry> list = catalogList(normalizeTab(tab));
        if (index < 0 || index >= list.size()) return -1;
        ShopEntry entry = list.get(index);
        entry.cost = Math.max(1, entry.cost + delta);
        afterCatalogChange(normalizeTab(tab));
        return entry.cost;
    }

    public void forceRotateUtil() {
        rotateStock();
    }

    public boolean reloadCatalog() {
        File file = catalogFile();
        if (!file.exists()) {
            seedShopEntries();
            saveCatalog();
            rotateStock();
            return true;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        if (yaml.getInt("shop-version", 0) < SHOP_FORMAT || !loadTabs(yaml)) {
            return false;
        }
        rotateStock();
        return true;
    }

    public void saveCatalog() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("shop-version", SHOP_FORMAT);
        yaml.set("rotation-hours", 24);
        writeTab(yaml, "armor", essentialEntries);
        writeTab(yaml, "weapons", enchantEntries);
        writeTab(yaml, "util", rotatingPool);
        writeTab(yaml, "keys", keyEntries);
        try {
            yaml.save(catalogFile());
        } catch (IOException e) {
            plugin.getLogger().warning("[MobShop] Could not save mobshop.yml: " + e.getMessage());
        }
    }

    private void afterCatalogChange(String tab) {
        saveCatalog();
        if (TAB_UTIL.equals(tab)) {
            rotateStock();
        }
    }

    private List<ShopEntry> catalogList(String tab) {
        if (TAB_WEAPONS.equals(tab)) return enchantEntries;
        if (TAB_UTIL.equals(tab)) return rotatingPool;
        if (TAB_KEYS.equals(tab)) return keyEntries;
        return essentialEntries;
    }

    private File catalogFile() {
        return new File(plugin.getDataFolder(), "mobshop.yml");
    }

    private void loadOrSeedCatalog() {
        File file = catalogFile();
        if (file.exists()) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            if (yaml.getInt("shop-version", 0) >= SHOP_FORMAT && loadTabs(yaml)) {
                return;
            }
        }
        seedShopEntries();
        saveCatalog();
    }

    private boolean loadTabs(YamlConfiguration yaml) {
        List<ShopEntry> armor = readTab(yaml, "armor");
        List<ShopEntry> weapons = readTab(yaml, "weapons");
        List<ShopEntry> util = readTab(yaml, "util");
        List<ShopEntry> keys = readTab(yaml, "keys");
        if (armor.isEmpty() && weapons.isEmpty() && util.isEmpty() && keys.isEmpty()) {
            return false;
        }
        essentialEntries.clear();
        enchantEntries.clear();
        rotatingPool.clear();
        keyEntries.clear();
        essentialEntries.addAll(armor);
        enchantEntries.addAll(weapons);
        rotatingPool.addAll(util);
        keyEntries.addAll(keys);
        return true;
    }

    private List<ShopEntry> readTab(YamlConfiguration yaml, String path) {
        List<ShopEntry> out = new ArrayList<>();
        ConfigurationSection root = yaml.getConfigurationSection(path);
        if (root == null) return out;
        ConfigurationSection items = root.getConfigurationSection("items");
        if (items == null) return out;
        List<String> keys = new ArrayList<String>(items.getKeys(false));
        Collections.sort(keys, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                try {
                    return Integer.compare(Integer.parseInt(a), Integer.parseInt(b));
                } catch (NumberFormatException e) {
                    return a.compareTo(b);
                }
            }
        });
        for (String key : keys) {
            ShopEntry entry = readEntry(items.getConfigurationSection(key));
            if (entry != null) out.add(entry);
        }
        return out;
    }

    private ShopEntry readEntry(ConfigurationSection section) {
        if (section == null) return null;
        String name = section.getString("name", "Shop Item");
        int cost = Math.max(1, section.getInt("cost", 1));
        String description = section.getString("description", "");
        int giveCount = Math.max(1, section.getInt("give-count", 1));
        String crateKey = section.getString("crate-key");
        if (crateKey != null && !crateKey.trim().isEmpty()) {
            ItemStack display = crateKeyItem(crateKey.trim(), name);
            return new ShopEntry(name, cost, description, display, giveCount, crateKey.trim());
        }
        ItemStack reward = null;
        String base64 = section.getString("item-base64");
        if (base64 != null && !base64.trim().isEmpty()) {
            ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(base64);
            if (items.length > 0 && items[0] != null && items[0].getType() != Material.AIR) {
                reward = items[0];
            }
        }
        if (reward == null) return null;
        if (plugin.getItemManager() != null) {
            reward = plugin.getItemManager().restyleLegendaryGear(reward);
        }
        return new ShopEntry(name, cost, description, reward, giveCount, null);
    }

    private void writeTab(YamlConfiguration yaml, String path, List<ShopEntry> list) {
        ConfigurationSection root = yaml.createSection(path);
        ConfigurationSection items = root.createSection("items");
        for (int i = 0; i < list.size(); i++) {
            ShopEntry entry = list.get(i);
            ConfigurationSection sec = items.createSection(String.valueOf(i));
            sec.set("name", entry.name);
            sec.set("cost", entry.cost);
            if (entry.description != null && !entry.description.isEmpty()) {
                sec.set("description", entry.description);
            }
            if (entry.giveCount > 1) {
                sec.set("give-count", entry.giveCount);
            }
            if (entry.crateKeyId != null && !entry.crateKeyId.isEmpty()) {
                sec.set("crate-key", entry.crateKeyId);
            } else {
                sec.set("item-base64", BukkitSerialization.toBase64(new ItemStack[]{entry.reward}));
            }
        }
    }

    private ShopEntry listingFromCursor(ItemStack cursor) {
        if (cursor == null || cursor.getType() == Material.AIR) return null;
        ItemStack clone = cursor.clone();
        Crate crate = plugin.getCrateManager() != null ? plugin.getCrateManager().getCrateByKey(clone) : null;
        if (crate != null) {
            int amount = Math.max(1, clone.getAmount());
            String name = crate.getId() + " Key";
            if (clone.hasItemMeta() && clone.getItemMeta().hasDisplayName()) {
                name = ChatColor.stripColor(clone.getItemMeta().getDisplayName());
            }
            return new ShopEntry(name, 50, "Crate key", crate.getKeyItem().clone(), amount, crate.getId());
        }
        String name;
        if (clone.hasItemMeta() && clone.getItemMeta().hasDisplayName()) {
            name = ChatColor.stripColor(clone.getItemMeta().getDisplayName());
        } else {
            name = prettyMaterial(clone.getType());
        }
        if (clone.getAmount() > 1) {
            name = name + " x" + clone.getAmount();
        }
        return new ShopEntry(name, 50, "", clone, 1, null);
    }

    private static String prettyMaterial(Material material) {
        String raw = material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        StringBuilder out = new StringBuilder();
        for (String word : raw.split(" ")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }

    // ─── Stock seeding ────────────────────────────────────────────────────────
    private void seedShopEntries() {
        essentialEntries.clear();
        enchantEntries.clear();
        pinnedUtilEntries.clear();
        rotatingPool.clear();
        specialSetRotatingPool.clear();
        keyEntries.clear();

        ItemManager items = plugin.getItemManager();

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 1: ARMOR — mergeable P3U3 catch-up. P4U3 stays loot/crates.
        //  Prot IV book is the slow anvil bump. Named sets stay crates/events.
        // ═══════════════════════════════════════════════════════════════════
        essentialEntries.add(new ShopEntry("P3U3 Helmet",
                35, "Finished Prot III Unb III", items.createP3U3Armor(Material.DIAMOND_HELMET)));
        essentialEntries.add(new ShopEntry("P3U3 Chestplate",
                55, "Finished Prot III Unb III", items.createP3U3Armor(Material.DIAMOND_CHESTPLATE)));
        essentialEntries.add(new ShopEntry("P3U3 Leggings",
                45, "Finished Prot III Unb III", items.createP3U3Armor(Material.DIAMOND_LEGGINGS)));
        essentialEntries.add(new ShopEntry("P3U3 Boots",
                35, "Finished Prot III Unb III", items.createP3U3Armor(Material.DIAMOND_BOOTS)));

        essentialEntries.add(new ShopEntry("Protection III Book",
                90, "Anvil onto any armor piece", vanillaBook(org.bukkit.enchantments.Enchantment.PROTECTION_ENVIRONMENTAL, 3, "&bProtection III Book")));
        essentialEntries.add(new ShopEntry("Protection IV Book",
                100, "Anvil onto armor — bump a P3 piece", vanillaBook(org.bukkit.enchantments.Enchantment.PROTECTION_ENVIRONMENTAL, 4, "&dProtection IV Book")));
        essentialEntries.add(new ShopEntry("Unbreaking III Book",
                60, "Anvil onto armor or weapons", vanillaBook(org.bukkit.enchantments.Enchantment.DURABILITY, 3, "&fUnbreaking III Book")));
        essentialEntries.add(new ShopEntry("XP Bottle x16",
                12, "Anvil and enchanting fuel", new ItemStack(Material.EXP_BOTTLE, 16)));
        essentialEntries.add(new ShopEntry("XP Bottle x48",
                30, "Bulk enchant grind", new ItemStack(Material.EXP_BOTTLE, 48)));
        essentialEntries.add(new ShopEntry("XP Bottle x128",
                72, "Heavy enchant grind", new ItemStack(Material.EXP_BOTTLE, 128)));

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 2: WEAPONS — Sharp III catch-up blade. Books for the rest.
        //  No finished Sharp V swords, synergy weapons, or maxed bows.
        // ═══════════════════════════════════════════════════════════════════
        enchantEntries.add(new ShopEntry("Sharp III Sword",
                40, "Finished Sharp III — mergeable", items.createSharpIIISword()));
        enchantEntries.add(new ShopEntry("Sharpness V Book",
                95, "Apply at anvil", vanillaBook(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, 5, "&cSharpness V Book")));
        enchantEntries.add(new ShopEntry("Power IV Book",
                85, "Apply at anvil", vanillaBook(org.bukkit.enchantments.Enchantment.ARROW_DAMAGE, 4, "&bPower IV Book")));
        enchantEntries.add(new ShopEntry("Common Enchant Book",
                120, "Random Common enchantment", plugin.getEnchantManager().getCustomBook(1)));
        enchantEntries.add(new ShopEntry("Rare Enchant Book",
                220, "Random Rare enchantment", plugin.getEnchantManager().getCustomBook(2)));
        enchantEntries.add(new ShopEntry("Legendary Enchant Book",
                400, "Random Legendary enchantment", plugin.getEnchantManager().getCustomBook(3)));
        enchantEntries.add(new ShopEntry("Enchant Removal Token",
                180, "Strip one enchant, get it back as a book", items.createEnchantRemovalToken()));

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 3: UTIL — pinned fight restock + 24h chase rotation
        // ═══════════════════════════════════════════════════════════════════
        pinnedUtilEntries.add(new ShopEntry("Instant Health II x8",
                12, "Splash heal potions", items.createInstantHealthSplash(1), 8));
        pinnedUtilEntries.add(new ShopEntry("Ender Pearl x4",
                18, "Death restock pearls", new ItemStack(Material.ENDER_PEARL, 4)));
        pinnedUtilEntries.add(new ShopEntry("Web Field",
                20, "Places a 3x3", items.getRareCombatWeb(1)));

        rotatingPool.add(new ShopEntry("Instant Health II x16",
                18, "Bulk splash heals", items.createInstantHealthSplash(1), 16));
        rotatingPool.add(new ShopEntry("Web Field x3",
                35, "Places a 3x3", items.getRareCombatWeb(3)));
        rotatingPool.add(new ShopEntry("Apex Stim",
                60, "Strength I chug (10:00)", items.createApexStim()));
        rotatingPool.add(new ShopEntry("Titan Stimulant x2",
                40, "Strength I chug (5:00)", stack(items.createTitanStimulant(), 2)));
        rotatingPool.add(new ShopEntry("Nether Star x5",
                100, "Bulk trade currency", new ItemStack(Material.NETHER_STAR, 5)));
        rotatingPool.add(new ShopEntry("XP Bottle x48",
                24, "Massive XP boost", new ItemStack(Material.EXP_BOTTLE, 48)));
        rotatingPool.add(new ShopEntry("Supply Signal x2",
                125, "Dual supply drop", stack(items.getSupplySignal(), 2)));
        rotatingPool.add(new ShopEntry("Rename Token",
                90, "Rename with color codes", items.getRenameToken()));
        rotatingPool.add(new ShopEntry("2x Kill Money (10m)",
                120, "Doubles kill payouts while active", items.createKillMoneyBooster()));
        rotatingPool.add(new ShopEntry("Team Point Booster",
                300, "+25% team points for 15m (whole team)", items.createTeamPointBooster()));
        rotatingPool.add(new ShopEntry("Team Token Booster",
                350, "2x team tokens for 15m (whole team)", items.createTeamTokenBooster()));

        refreshSpecialSetRotatingPool();

        // ═══════════════════════════════════════════════════════════════════
        //  TAB 4: KEYS
        // ═══════════════════════════════════════════════════════════════════
        keyEntries.add(new ShopEntry("Kill Key",
                350, "1x Kill crate key", crateKeyItem("kill", "Kill Key")));
        keyEntries.add(new ShopEntry("3x Kill Keys",
                250, "3x Kill crate keys", crateKeyItem("kill", "Kill Key"), 3));
        keyEntries.add(new ShopEntry("Event Key",
                4500, "1x Event crate key", crateKeyItem("event", "Event Key")));
        keyEntries.add(new ShopEntry("KoTH Key",
                7000, "1x KoTH crate key", crateKeyItem("koth", "KoTH Key")));
    }

    /** Vanilla stored-enchant book (anvil-appliable on 1.8). */
    private ItemStack vanillaBook(org.bukkit.enchantments.Enchantment ench, int level, String name) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        org.bukkit.inventory.meta.EnchantmentStorageMeta meta =
                (org.bukkit.inventory.meta.EnchantmentStorageMeta) book.getItemMeta();
        meta.addStoredEnchant(ench, level, true);
        meta.setDisplayName(ChatUtil.color(name));
        book.setItemMeta(meta);
        return book;
    }

    // ─── Private helpers ──────────────────────────────────────────────────────
    private ItemStack crateKeyVoucher(String displayName) {
        ItemStack voucher = new ItemStack(Material.TRIPWIRE_HOOK);
        ItemMeta meta = voucher.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6" + displayName));
        voucher.setItemMeta(meta);
        return voucher;
    }

    private ItemStack crateKeyItem(String crateId, String fallbackName) {
        if (plugin.getCrateManager() != null) {
            Crate crate = plugin.getCrateManager().getCrate(crateId.toLowerCase(Locale.ROOT));
            if (crate != null && crate.getKeyItem() != null) {
                return crate.getKeyItem().clone();
            }
        }
        // Fallback keeps shop functional even if crate id is temporarily missing/misconfigured.
        return crateKeyVoucher(fallbackName);
    }

    private ItemStack stack(ItemStack base, int amount) {
        ItemStack clone = base.clone();
        clone.setAmount(amount);
        return clone;
    }


    private String virtualCrateIdForShopEntry(ShopEntry entry) {
        if (entry == null) return null;
        if (entry.crateKeyId != null && !entry.crateKeyId.isEmpty()) return entry.crateKeyId;
        String name = entry.name;
        if (name == null) return null;
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("kill") && lower.contains("key")) return "kill";
        if (lower.contains("event") && lower.contains("key")) return "event";
        if (lower.contains("koth") && lower.contains("key")) return "koth";
        return null;
    }

    private String formatDuration(long ms) {
        long totalSec = Math.max(0, ms / 1000L);
        long hours   = totalSec / 3600L;
        long minutes = (totalSec % 3600L) / 60L;
        long seconds = totalSec % 60L;
        if (hours > 0) return String.format("%dh %02dm", hours, minutes);
        if (minutes > 0) return String.format("%dm %02ds", minutes, seconds);
        return seconds + "s";
    }

    private static final class MobCoinEntry {
        final UUID uuid;
        final String name;
        final int balance;

        MobCoinEntry(UUID uuid, String name, int balance) {
            this.uuid = uuid;
            this.name = name;
            this.balance = balance;
        }
    }

    /** Gives shop loot; multi-count entries use one item per slot (no stacked bundles). */
    private void giveShopReward(Player player, ShopEntry entry) {
        String virtualCrate = virtualCrateIdForShopEntry(entry);
        if (virtualCrate != null && plugin.getCrateManager() != null && plugin.getCrateManager().useVirtualKeys()) {
            plugin.getCrateManager().giveKey(player, virtualCrate, entry.giveCount);
            return;
        }
        if (entry.giveCount <= 1) {
            for (ItemStack leftover : player.getInventory().addItem(entry.reward.clone()).values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
            return;
        }

        ItemStack single = entry.reward.clone();
        single.setAmount(1);
        for (int i = 0; i < entry.giveCount; i++) {
            int slot = player.getInventory().firstEmpty();
            if (slot == -1) {
                player.getWorld().dropItemNaturally(player.getLocation(), single.clone());
            } else {
                player.getInventory().setItem(slot, single.clone());
            }
        }
        player.updateInventory();
    }

    // ─── ShopEntry ────────────────────────────────────────────────────────────
    public static class ShopEntry {
        private String    name;
        private int       cost;
        private String    description;
        private ItemStack reward;
        private int       giveCount;
        private String    crateKeyId;

        private ShopEntry(String name, int cost, String description, ItemStack reward) {
            this(name, cost, description, reward, 1, null);
        }

        private ShopEntry(String name, int cost, String description, ItemStack reward, int giveCount) {
            this(name, cost, description, reward, giveCount, null);
        }

        private ShopEntry(String name, int cost, String description, ItemStack reward,
                          int giveCount, String crateKeyId) {
            this.name        = name;
            this.cost        = cost;
            this.description = description;
            this.reward      = reward;
            this.giveCount   = Math.max(1, giveCount);
            this.crateKeyId  = crateKeyId;
        }

        public String getName() { return name; }
        public int getCost() { return cost; }
        public String getDescription() { return description; }

        public ItemStack asDisplayItem() {
            ItemStack display = reward.clone();
            ItemMeta meta = display.getItemMeta();
            if (meta == null) return display;

            String baseName = meta.hasDisplayName()
                    ? meta.getDisplayName()
                    : ChatColor.GOLD + "" + ChatColor.BOLD + name;
            meta.setDisplayName(baseName);

            List<String> lore = new ArrayList<>();
            lore.add(ChatUtil.color("&8&m─────────────────"));
            if (description != null && !description.isEmpty()) {
                lore.add(ChatUtil.color("  &7" + description));
                lore.add(ChatUtil.color(""));
            }
            lore.add(ChatUtil.color("  &7Price: &6" + cost + " &eMobCoins"));
            if (cost >= 250) {
                lore.add(ChatUtil.color("  &8» &6Limited rotating stock"));
            }
            lore.add(ChatUtil.color("&8&m─────────────────"));
            lore.add(ChatUtil.color("  &a&l» &fClick to purchase"));

            meta.setLore(lore);
            display.setItemMeta(meta);
            return display;
        }

        public ItemStack asAdminDisplayItem() {
            ItemStack display = reward.clone();
            ItemMeta meta = display.getItemMeta();
            if (meta == null) return display;

            String baseName = meta.hasDisplayName()
                    ? meta.getDisplayName()
                    : ChatColor.GOLD + "" + ChatColor.BOLD + name;
            meta.setDisplayName(baseName);

            List<String> lore = new ArrayList<>();
            lore.add(ChatUtil.color("&8&m─────────────────"));
            lore.add(ChatUtil.color("  &7" + name));
            if (description != null && !description.isEmpty()) {
                lore.add(ChatUtil.color("  &8" + description));
            }
            lore.add(ChatUtil.color("  &7Price: &6" + cost + " &eMobCoins"));
            if (crateKeyId != null) {
                lore.add(ChatUtil.color("  &bKey &8» &f" + crateKeyId + " &7x" + giveCount));
            } else if (giveCount > 1) {
                lore.add(ChatUtil.color("  &7Gives: &fx" + giveCount));
            }
            lore.add(ChatUtil.color(""));
            lore.add(ChatUtil.color("  &eLeft/Right &7price ±10"));
            lore.add(ChatUtil.color("  &eShift ± &7price ±50"));
            lore.add(ChatUtil.color("  &eCursor item &7replace"));
            lore.add(ChatUtil.color("  &eDrop (Q) &7remove"));
            lore.add(ChatUtil.color("&8&m─────────────────"));

            meta.setLore(lore);
            display.setItemMeta(meta);
            return display;
        }
    }
}
