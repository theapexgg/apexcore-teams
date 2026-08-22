package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class RetentionManager {

    /** Millis without a claim before the daily streak resets (48h). */
    public static final long DAILY_STREAK_BREAK_MS = 172800000L;
    public static final long DAILY_CLAIM_COOLDOWN_MS = 86400000L;

    public static final int DAILY_DAYS = 7;
    public static final int MAX_PLAYTIME_TIERS = 21;
    public static final int MAX_TIER_ITEMS = 14;
    public static final int MAX_TIER_KEYS = 7;
    public static final double MAX_MONEY = 250000D;
    public static final int MAX_PLAYTIME_SECONDS = 2592000;

    private static final String FILE_NAME = "retention.yml";
    private static final Pattern TIME_TOKEN = Pattern.compile("(\\d+)\\s*([dhm])", Pattern.CASE_INSENSITIVE);

    /**
     * Pre-filler 11-tier claim ids were {@code pt_0}..{@code pt_10}. Map those onto
     * the original milestone times so inserting in-between rewards does not steal claims.
     */
    private static final int[] LEGACY_PLAYTIME_MILESTONES = {
            3600, 10800, 21600, 43200, 86400, 172800, 259200, 432000, 604800, 864000, 1209600
    };

    public static final class KeyGrant {
        public String crateId;
        public int amount;

        public KeyGrant(String crateId, int amount) {
            this.crateId = crateId == null ? "" : crateId.toLowerCase(Locale.ROOT);
            this.amount = Math.max(1, amount);
        }
    }

    public static final class ItemGrant {
        public ItemStack item;
        public int giveCount;
        public String loreLabel;

        public ItemGrant(ItemStack item, int giveCount, String loreLabel) {
            this.item = item == null ? null : item.clone();
            this.giveCount = Math.max(1, giveCount);
            this.loreLabel = loreLabel == null ? "" : loreLabel;
        }

        public ItemStack itemClone() {
            return item == null ? null : item.clone();
        }
    }

    public static final class DailyTier {
        public double money;
        public final List<KeyGrant> keys = new ArrayList<KeyGrant>();
        public final List<ItemGrant> items = new ArrayList<ItemGrant>();

        public DailyTier(double money) {
            this.money = clampMoney(money);
        }
    }

    public static final class PlaytimeTier {
        public int seconds;
        public double money;
        public double extraMoney;
        public final List<KeyGrant> keys = new ArrayList<KeyGrant>();
        public final List<ItemGrant> items = new ArrayList<ItemGrant>();

        public PlaytimeTier(int seconds, double money, double extraMoney) {
            this.seconds = Math.max(60, seconds);
            this.money = clampMoney(money);
            this.extraMoney = clampMoney(extraMoney);
        }
    }

    private final ApexCore plugin;
    private final File file;
    private final java.util.Map<java.util.UUID, java.util.Set<Integer>> playtimeAnnounced = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<java.util.UUID, Boolean> dailyAnnounced = new java.util.concurrent.ConcurrentHashMap<>();

    private final List<DailyTier> dailyTiers = new ArrayList<DailyTier>();
    private final List<PlaytimeTier> playtimeTiers = new ArrayList<PlaytimeTier>();

    public RetentionManager(ApexCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
        applyBuiltinDefaults();
        loadOrSeed();
        startPlaytimeTask();
    }

    public List<DailyTier> getDailyTiers() {
        return dailyTiers;
    }

    public List<PlaytimeTier> getPlaytimeTiers() {
        return playtimeTiers;
    }

    public int getDailyTierCount() {
        return dailyTiers.size();
    }

    public DailyTier getDailyTier(int index) {
        if (index < 0 || index >= dailyTiers.size()) return null;
        return dailyTiers.get(index);
    }

    public PlaytimeTier getPlaytimeTier(int index) {
        if (index < 0 || index >= playtimeTiers.size()) return null;
        return playtimeTiers.get(index);
    }

    public void saveRetention() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().header("Daily and playtime rewards. Edit in-game with /retention editor.");
        yaml.set("daily", serializeDaily());
        yaml.set("playtime", serializePlaytime());
        try {
            yaml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("[Retention] Could not save " + FILE_NAME + ": " + ex.getMessage());
        }
    }

    public void reloadRetention() {
        if (!file.exists()) {
            applyBuiltinDefaults();
            saveRetention();
            return;
        }
        if (!loadFromDisk()) {
            plugin.getLogger().warning("[Retention] Reload failed — keeping current rewards.");
        }
    }

    public void resetRetentionDefaults() {
        applyBuiltinDefaults();
        saveRetention();
    }

    public boolean addPlaytimeMilestone(int seconds) {
        int safe = clampSeconds(seconds);
        if (playtimeTiers.size() >= MAX_PLAYTIME_TIERS) return false;
        if (findPlaytimeIndex(safe) >= 0) return false;
        playtimeTiers.add(new PlaytimeTier(safe, 250D, 0D));
        sortPlaytimeTiers();
        saveRetention();
        return true;
    }

    public boolean removePlaytimeMilestone(int index) {
        if (index < 0 || index >= playtimeTiers.size() || playtimeTiers.size() <= 1) return false;
        playtimeTiers.remove(index);
        saveRetention();
        return true;
    }

    public boolean setPlaytimeSeconds(int index, int seconds) {
        PlaytimeTier tier = getPlaytimeTier(index);
        if (tier == null) return false;
        int safe = clampSeconds(seconds);
        int existing = findPlaytimeIndex(safe);
        if (existing >= 0 && existing != index) return false;
        tier.seconds = safe;
        sortPlaytimeTiers();
        saveRetention();
        return true;
    }

    public void setDailyMoney(int index, double money) {
        DailyTier tier = getDailyTier(index);
        if (tier == null) return;
        tier.money = clampMoney(money);
        saveRetention();
    }

    public void adjustDailyMoney(int index, double delta) {
        DailyTier tier = getDailyTier(index);
        if (tier == null) return;
        setDailyMoney(index, tier.money + delta);
    }

    public void setPlaytimeMoney(int index, double money) {
        PlaytimeTier tier = getPlaytimeTier(index);
        if (tier == null) return;
        tier.money = clampMoney(money);
        saveRetention();
    }

    public void adjustPlaytimeMoney(int index, double delta) {
        PlaytimeTier tier = getPlaytimeTier(index);
        if (tier == null) return;
        setPlaytimeMoney(index, tier.money + delta);
    }

    public boolean addDailyItem(int index, ItemStack item) {
        DailyTier tier = getDailyTier(index);
        if (tier == null || item == null || item.getType() == Material.AIR) return false;
        if (tier.items.size() >= MAX_TIER_ITEMS) return false;
        ItemStack stored = prepareStoredItem(item, "daily");
        tier.items.add(new ItemGrant(stored, 1, defaultItemLabel(stored, 1)));
        saveRetention();
        return true;
    }

    public boolean addPlaytimeItem(int index, ItemStack item) {
        PlaytimeTier tier = getPlaytimeTier(index);
        if (tier == null || item == null || item.getType() == Material.AIR) return false;
        if (tier.items.size() >= MAX_TIER_ITEMS) return false;
        ItemStack stored = prepareStoredItem(item, "playtime");
        tier.items.add(new ItemGrant(stored, 1, defaultItemLabel(stored, 1)));
        saveRetention();
        return true;
    }

    public boolean removeDailyItem(int index, int itemIndex) {
        DailyTier tier = getDailyTier(index);
        if (tier == null || itemIndex < 0 || itemIndex >= tier.items.size()) return false;
        tier.items.remove(itemIndex);
        saveRetention();
        return true;
    }

    public boolean removePlaytimeItem(int index, int itemIndex) {
        PlaytimeTier tier = getPlaytimeTier(index);
        if (tier == null || itemIndex < 0 || itemIndex >= tier.items.size()) return false;
        tier.items.remove(itemIndex);
        saveRetention();
        return true;
    }

    public boolean addDailyKey(int index, String crateId, int amount) {
        DailyTier tier = getDailyTier(index);
        if (tier == null || crateId == null || crateId.isEmpty()) return false;
        if (tier.keys.size() >= MAX_TIER_KEYS) return false;
        if (plugin.getCrateManager() == null || plugin.getCrateManager().getCrate(crateId) == null) return false;
        tier.keys.add(new KeyGrant(crateId, amount));
        saveRetention();
        return true;
    }

    public boolean addPlaytimeKey(int index, String crateId, int amount) {
        PlaytimeTier tier = getPlaytimeTier(index);
        if (tier == null || crateId == null || crateId.isEmpty()) return false;
        if (tier.keys.size() >= MAX_TIER_KEYS) return false;
        if (plugin.getCrateManager() == null || plugin.getCrateManager().getCrate(crateId) == null) return false;
        tier.keys.add(new KeyGrant(crateId, amount));
        saveRetention();
        return true;
    }

    public boolean removeDailyKey(int index, int keyIndex) {
        DailyTier tier = getDailyTier(index);
        if (tier == null || keyIndex < 0 || keyIndex >= tier.keys.size()) return false;
        tier.keys.remove(keyIndex);
        saveRetention();
        return true;
    }

    public boolean removePlaytimeKey(int index, int keyIndex) {
        PlaytimeTier tier = getPlaytimeTier(index);
        if (tier == null || keyIndex < 0 || keyIndex >= tier.keys.size()) return false;
        tier.keys.remove(keyIndex);
        saveRetention();
        return true;
    }

    public boolean adjustDailyKeyAmount(int index, int keyIndex, int delta) {
        DailyTier tier = getDailyTier(index);
        if (tier == null || keyIndex < 0 || keyIndex >= tier.keys.size()) return false;
        KeyGrant grant = tier.keys.get(keyIndex);
        grant.amount = Math.max(1, grant.amount + delta);
        saveRetention();
        return true;
    }

    public boolean adjustPlaytimeKeyAmount(int index, int keyIndex, int delta) {
        PlaytimeTier tier = getPlaytimeTier(index);
        if (tier == null || keyIndex < 0 || keyIndex >= tier.keys.size()) return false;
        KeyGrant grant = tier.keys.get(keyIndex);
        grant.amount = Math.max(1, grant.amount + delta);
        saveRetention();
        return true;
    }

    /** Parses {@code 2d}, {@code 8h}, {@code 90m}, {@code 1d 12h}, or raw seconds. */
    public int parsePlaytimeInput(String raw) {
        if (raw == null) return -1;
        String trimmed = raw.trim().toLowerCase(Locale.ROOT).replace(",", "");
        if (trimmed.isEmpty()) return -1;
        if (trimmed.matches("\\d+")) {
            try {
                return clampSeconds(Integer.parseInt(trimmed));
            } catch (NumberFormatException ex) {
                return -1;
            }
        }
        Matcher matcher = TIME_TOKEN.matcher(trimmed);
        int total = 0;
        boolean found = false;
        while (matcher.find()) {
            found = true;
            int value = Integer.parseInt(matcher.group(1));
            char unit = matcher.group(2).charAt(0);
            if (unit == 'd') total += value * 86400;
            else if (unit == 'h') total += value * 3600;
            else total += value * 60;
        }
        if (!found || total <= 0) return -1;
        return clampSeconds(total);
    }

    public double parseMoneyInput(String raw) {
        if (raw == null) return -1D;
        String trimmed = raw.trim().replace(",", "").replace("$", "");
        if (trimmed.isEmpty()) return -1D;
        try {
            return clampMoney(Double.parseDouble(trimmed));
        } catch (NumberFormatException ex) {
            return -1D;
        }
    }

    private void loadOrSeed() {
        if (!file.exists()) {
            saveRetention();
            return;
        }
        if (!loadFromDisk()) {
            applyBuiltinDefaults();
            saveRetention();
        }
    }

    private boolean loadFromDisk() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        List<DailyTier> loadedDaily = readDaily(yaml);
        List<PlaytimeTier> loadedPlaytime = readPlaytime(yaml);
        if (loadedDaily.size() != DAILY_DAYS || loadedPlaytime.isEmpty()) {
            plugin.getLogger().warning("[Retention] " + FILE_NAME + " is incomplete — keeping built-in rewards.");
            return false;
        }
        dailyTiers.clear();
        dailyTiers.addAll(loadedDaily);
        playtimeTiers.clear();
        playtimeTiers.addAll(loadedPlaytime);
        sortPlaytimeTiers();
        return true;
    }

    private List<Map<String, Object>> serializeDaily() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (DailyTier tier : dailyTiers) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("money", tier.money);
            row.put("keys", serializeKeys(tier.keys));
            row.put("items", serializeItems(tier.items));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> serializePlaytime() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (PlaytimeTier tier : playtimeTiers) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("seconds", tier.seconds);
            row.put("money", tier.money);
            if (tier.extraMoney > 0) {
                row.put("extra-money", tier.extraMoney);
            }
            row.put("keys", serializeKeys(tier.keys));
            row.put("items", serializeItems(tier.items));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> serializeKeys(List<KeyGrant> keys) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (KeyGrant grant : keys) {
            if (grant == null || grant.crateId == null || grant.crateId.isEmpty()) continue;
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("crate", grant.crateId);
            row.put("amount", grant.amount);
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> serializeItems(List<ItemGrant> items) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (ItemGrant grant : items) {
            if (grant == null || grant.item == null || grant.item.getType() == Material.AIR) continue;
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("data", encodeItem(grant.item));
            if (grant.giveCount > 1) {
                row.put("give-count", grant.giveCount);
            }
            if (grant.loreLabel != null && !grant.loreLabel.isEmpty()) {
                row.put("label", grant.loreLabel);
            }
            rows.add(row);
        }
        return rows;
    }

    @SuppressWarnings("unchecked")
    private List<DailyTier> readDaily(YamlConfiguration yaml) {
        List<DailyTier> loaded = new ArrayList<DailyTier>();
        List<Map<?, ?>> rows = yaml.getMapList("daily");
        for (Map<?, ?> row : rows) {
            if (loaded.size() >= DAILY_DAYS) break;
            DailyTier tier = new DailyTier(number(row.get("money"), 0D));
            readKeys(row.get("keys"), tier.keys);
            readItems(row.get("items"), tier.items);
            loaded.add(tier);
        }
        return loaded;
    }

    @SuppressWarnings("unchecked")
    private List<PlaytimeTier> readPlaytime(YamlConfiguration yaml) {
        List<PlaytimeTier> loaded = new ArrayList<PlaytimeTier>();
        List<Map<?, ?>> rows = yaml.getMapList("playtime");
        for (Map<?, ?> row : rows) {
            if (loaded.size() >= MAX_PLAYTIME_TIERS) break;
            int seconds = (int) Math.round(number(row.get("seconds"), 0D));
            if (seconds < 60) continue;
            PlaytimeTier tier = new PlaytimeTier(
                    seconds,
                    number(row.get("money"), 0D),
                    number(row.get("extra-money"), 0D));
            readKeys(row.get("keys"), tier.keys);
            readItems(row.get("items"), tier.items);
            loaded.add(tier);
        }
        return loaded;
    }

    @SuppressWarnings("unchecked")
    private void readKeys(Object raw, List<KeyGrant> into) {
        into.clear();
        if (!(raw instanceof List)) return;
        for (Object entry : (List<?>) raw) {
            if (!(entry instanceof Map)) continue;
            Map<?, ?> map = (Map<?, ?>) entry;
            Object crateObj = map.get("crate");
            if (crateObj == null) crateObj = map.get("crate-key");
            if (crateObj == null) continue;
            String crateId = String.valueOf(crateObj).trim().toLowerCase(Locale.ROOT);
            if (crateId.isEmpty()) continue;
            int amount = (int) Math.round(number(map.get("amount"), 1D));
            into.add(new KeyGrant(crateId, amount));
            if (into.size() >= MAX_TIER_KEYS) break;
        }
    }

    @SuppressWarnings("unchecked")
    private void readItems(Object raw, List<ItemGrant> into) {
        into.clear();
        if (!(raw instanceof List)) return;
        for (Object entry : (List<?>) raw) {
            if (!(entry instanceof Map)) continue;
            Map<?, ?> map = (Map<?, ?>) entry;
            ItemStack item = decodeItem(map.get("data"));
            if (item == null && plugin.getCrateManager() != null) {
                Object legacy = map.get("item");
                if (legacy != null) {
                    item = plugin.getCrateManager().parseItem(String.valueOf(legacy));
                }
            }
            if (item == null || item.getType() == Material.AIR) continue;
            int giveCount = (int) Math.round(number(map.get("give-count"), 1D));
            String label = map.get("label") == null ? defaultItemLabel(item, giveCount) : String.valueOf(map.get("label"));
            into.add(new ItemGrant(item, giveCount, label));
            if (into.size() >= MAX_TIER_ITEMS) break;
        }
    }

    private static String encodeItem(ItemStack item) {
        String encoded = BukkitSerialization.toBase64(new ItemStack[] { item.clone() });
        return encoded == null ? "" : encoded.replace("\r", "").replace("\n", "");
    }

    private static ItemStack decodeItem(Object raw) {
        if (raw == null) return null;
        String data = String.valueOf(raw).trim();
        if (data.isEmpty()) return null;
        ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(data);
        if (items == null || items.length == 0) return null;
        return items[0];
    }

    private static double number(Object raw, double fallback) {
        if (raw instanceof Number) return ((Number) raw).doubleValue();
        if (raw == null) return fallback;
        try {
            return Double.parseDouble(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private void sortPlaytimeTiers() {
        Collections.sort(playtimeTiers, new Comparator<PlaytimeTier>() {
            @Override
            public int compare(PlaytimeTier a, PlaytimeTier b) {
                return Integer.compare(a.seconds, b.seconds);
            }
        });
    }

    private int findPlaytimeIndex(int seconds) {
        for (int i = 0; i < playtimeTiers.size(); i++) {
            if (playtimeTiers.get(i).seconds == seconds) return i;
        }
        return -1;
    }

    private static double clampMoney(double money) {
        if (money < 0D) return 0D;
        if (money > MAX_MONEY) return MAX_MONEY;
        return Math.round(money);
    }

    private static int clampSeconds(int seconds) {
        if (seconds < 60) return 60;
        if (seconds > MAX_PLAYTIME_SECONDS) return MAX_PLAYTIME_SECONDS;
        return seconds;
    }

    private ItemStack prepareStoredItem(ItemStack item, String gappleSource) {
        ItemStack clone = item.clone();
        if (StackableItemUtil.isEnchantedGoldenApple(clone)) {
            return StackableItemUtil.createApprovedGoldenApple(clone.getAmount(), (short) 1, gappleSource);
        }
        return clone;
    }

    public static String defaultItemLabel(ItemStack item, int giveCount) {
        if (item == null) return "Item";
        String name;
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            name = ChatColor.stripColor(meta.getDisplayName());
        } else {
            name = prettyMaterial(item.getType());
        }
        int total = Math.max(1, item.getAmount()) * Math.max(1, giveCount);
        return name + " x" + total;
    }

    private static String prettyMaterial(Material material) {
        String raw = material == null ? "Item" : material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        StringBuilder out = new StringBuilder();
        for (String part : raw.split(" ")) {
            if (part.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) out.append(part.substring(1));
        }
        return out.length() == 0 ? "Item" : out.toString();
    }

    private void applyBuiltinDefaults() {
        dailyTiers.clear();
        playtimeTiers.clear();

        ItemManager items = plugin.getItemManager();

        dailyTiers.add(daily(200, keys(key("vote", 1)),
                grants(new ItemGrant(items.createInstantHealthSplash(1), 8, "Instant Health II x8"))));
        dailyTiers.add(daily(250, keys(),
                grants(new ItemGrant(StackableItemUtil.createGoldenApple(8), 1, "Golden Apple x8"))));
        dailyTiers.add(daily(350, keys(key("vote", 1)),
                grants(new ItemGrant(items.createInstantHealthSplash(1), 8, "Instant Health II x8"))));
        dailyTiers.add(daily(500, keys(),
                grants(new ItemGrant(new ItemStack(Material.EXP_BOTTLE, 32), 1, "XP Bottle x32"))));
        dailyTiers.add(daily(700, keys(key("vote", 1)),
                grants(new ItemGrant(items.createTitanStimulant(), 1, "Titan Stimulant x1"))));
        dailyTiers.add(daily(950, keys(),
                grants(new ItemGrant(new ItemStack(Material.ENDER_PEARL, 4), 1, "Ender Pearl x4"))));
        dailyTiers.add(daily(1500, keys(key("kill", 1)),
                grants(new ItemGrant(items.getMysteryBook("Rare"), 1, "Mystery Book (Rare)"))));

        playtimeTiers.add(playtime(3600, 250, keys(),
                grants(new ItemGrant(new ItemStack(Material.ENDER_PEARL, 4), 1, "Ender Pearl x4"))));
        playtimeTiers.add(playtime(7200, 200, keys(),
                grants(new ItemGrant(speedIIPotion(2), 1, "Speed II x2"))));
        playtimeTiers.add(playtime(10800, 500, keys(),
                grants(new ItemGrant(items.createInstantHealthSplash(1), 8, "Instant Health II x8"))));
        playtimeTiers.add(playtime(14400, 250, keys(),
                grants(new ItemGrant(StackableItemUtil.createGoldenApple(4), 1, "Golden Apple x4"))));
        playtimeTiers.add(playtime(21600, 800, keys(),
                grants(new ItemGrant(StackableItemUtil.createGoldenApple(8), 1, "Golden Apple x8"))));
        playtimeTiers.add(playtime(28800, 350, keys(),
                grants(new ItemGrant(new ItemStack(Material.ENDER_PEARL, 8), 1, "Ender Pearl x8"))));
        playtimeTiers.add(playtime(43200, 1100, keys(key("vote", 1)),
                grants(new ItemGrant(new ItemStack(Material.EXP_BOTTLE, 32), 1, "XP Bottle x32"))));
        playtimeTiers.add(playtime(64800, 450, keys(),
                grants(new ItemGrant(items.createInstantHealthSplash(1), 8, "Instant Health II x8"))));
        playtimeTiers.add(playtime(86400, 1500, keys(),
                grants(new ItemGrant(items.createTitanStimulant(), 1, "Titan Stimulant x1"))));
        playtimeTiers.add(playtime(172800, 2000, keys(key("vote", 1)),
                grants(
                        new ItemGrant(new ItemStack(Material.ENDER_PEARL, 4), 1, "Ender Pearl x4"),
                        new ItemGrant(StackableItemUtil.createGoldenApple(8), 1, "Golden Apple x8"))));
        playtimeTiers.add(playtime(259200, 2400, keys(key("vote", 1)),
                grants(new ItemGrant(items.createInstantHealthSplash(1), 16, "Instant Health II x16"))));
        playtimeTiers.add(playtime(345600, 600, keys(),
                grants(new ItemGrant(items.getCombatWeb(2), 1, "Combat Web x2"))));
        playtimeTiers.add(playtime(432000, 2800, keys(key("kill", 1)),
                grants(new ItemGrant(items.getMysteryBook("Rare"), 1, "Mystery Book (Rare)"))));
        playtimeTiers.add(playtime(518400, 700, keys(),
                grants(new ItemGrant(items.createStrengthIPotion3Min(), 2, "Strength I (3:00) x2"))));
        playtimeTiers.add(playtime(604800, 3300, keys(key("spring", 1)),
                grants(new ItemGrant(items.getRareCombatWeb(1), 2, "Rare Combat Web x2"))));
        playtimeTiers.add(playtime(864000, 4200, keys(key("kill", 1)),
                grants(new ItemGrant(items.createApexStim(), 1, "Apex Stim x1"))));
        playtimeTiers.add(playtime(1036800, 900, keys(),
                grants(
                        new ItemGrant(new ItemStack(Material.ENDER_PEARL, 8), 1, "Ender Pearl x8"),
                        new ItemGrant(items.createInstantHealthSplash(1), 16, "Instant Health II x16"))));
        playtimeTiers.add(playtime(1209600, 5500, keys(key("event", 1)),
                grants(new ItemGrant(StackableItemUtil.createApprovedGoldenApple(2, (short) 1, "playtime"), 1, "Ench. Gapple x2"))));
    }

    private static DailyTier daily(double money, List<KeyGrant> keys, List<ItemGrant> items) {
        DailyTier tier = new DailyTier(money);
        if (keys != null) tier.keys.addAll(keys);
        if (items != null) tier.items.addAll(items);
        return tier;
    }

    private static PlaytimeTier playtime(int seconds, double money, List<KeyGrant> keys, List<ItemGrant> items) {
        PlaytimeTier tier = new PlaytimeTier(seconds, money, 0D);
        if (keys != null) tier.keys.addAll(keys);
        if (items != null) tier.items.addAll(items);
        return tier;
    }

    private static KeyGrant key(String crateId, int amount) {
        return new KeyGrant(crateId, amount);
    }

    private static List<KeyGrant> keys(KeyGrant... grants) {
        List<KeyGrant> list = new ArrayList<KeyGrant>();
        if (grants != null) {
            for (KeyGrant grant : grants) {
                if (grant != null) list.add(grant);
            }
        }
        return list;
    }

    private static List<ItemGrant> grants(ItemGrant... entries) {
        List<ItemGrant> list = new ArrayList<ItemGrant>();
        if (entries != null) {
            for (ItemGrant grant : entries) {
                if (grant != null) list.add(grant);
            }
        }
        return list;
    }

    @SuppressWarnings("deprecation")
    private static ItemStack speedIIPotion(int amount) {
        org.bukkit.potion.Potion potion = new org.bukkit.potion.Potion(
                org.bukkit.potion.PotionType.SPEED, 2, false, false);
        ItemStack stack = potion.toItemStack(Math.max(1, amount));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&b&lSpeed II Potion"));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public String playtimeClaimId(int tierIndex) {
        PlaytimeTier tier = getPlaytimeTier(tierIndex);
        if (tier == null) return "pt_invalid";
        return "pt_" + tier.seconds;
    }

    /** Remap old {@code pt_0}..{@code pt_10} claims onto milestone-second ids. */
    public void migrateLegacyPlaytimeClaims(PlayerData data) {
        if (data == null) return;
        for (int i = 0; i < LEGACY_PLAYTIME_MILESTONES.length; i++) {
            if (data.hasClaimedPlaytime("pt_" + i)) {
                data.addClaimedPlaytime("pt_" + LEGACY_PLAYTIME_MILESTONES[i]);
            }
        }
    }

    public boolean hasClaimedPlaytimeTier(PlayerData data, int tierIndex) {
        if (data == null) return false;
        migrateLegacyPlaytimeClaims(data);
        return data.hasClaimedPlaytime(playtimeClaimId(tierIndex));
    }

    // --- PLAYTIME LOGIC ---
    private void startPlaytimeTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    PlayerData data = plugin.getPlayerDataManager().getData(p);
                    if (data != null) {
                        data.addPlaytime(60);
                        if (data.getPlaytimeSeconds() > 0 && data.getPlaytimeSeconds() % 3600 == 0) {
                            int hourlyXp = plugin.getConfig().getInt("progression-xp.playtime-hour", 15);
                            plugin.getPlayerDataManager().addPassiveProgressionXp(p, hourlyXp);
                            int vanillaHourly = plugin.getConfig().getInt("vanilla-xp.playtime-hour", 8);
                            VanillaXpUtil.awardFlat(plugin, p, vanillaHourly);
                            p.sendMessage(ChatUtil.channel("PLAYTIME")
                                    + ChatUtil.color("&7Hourly bonus: &a+" + hourlyXp + " &7progression XP"));
                            if (plugin.getMobCoinManager() != null) {
                                int hourlyMc = plugin.getConfig().getInt("mobcoins.playtime-hourly-reward", 1);
                                if (hourlyMc > 0) {
                                    plugin.getMobCoinManager().addMobCoins(p, hourlyMc);
                                    p.sendMessage(ChatUtil.channel("PLAYTIME")
                                            + ChatUtil.color("&7+&6" + hourlyMc + " &eMobCoin"
                                                    + (hourlyMc == 1 ? "" : "s") + " &7for this hour"));
                                }
                            }
                        }
                        checkPlaytimeNotification(p, data.getPlaytimeSeconds());
                        boolean dailySent = checkDailyBroadcastReady(p, data);
                        if (dailySent && hasPlaytimeReadyToAnnounce(p, data)) {
                            p.sendMessage("");
                        }
                        checkPlaytimeBroadcastReady(p, data);
                    }
                }
            }
        }.runTaskTimer(plugin, 1200L, 1200L);
    }

    private void checkPlaytimeNotification(Player p, long seconds) {
        for (int i = 0; i < playtimeTiers.size(); i++) {
            if (seconds == playtimeTiers.get(i).seconds) {
                p.sendMessage(ChatUtil.channel("PLAYTIME")
                        + ChatUtil.color("&7You hit the &f" + formatTime(seconds) + " &7milestone."));
                p.sendMessage(ChatUtil.color("&7Claim it in &e/playtime&7."));
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            }
        }
    }

    /** True if {@link #checkPlaytimeBroadcastReady} would send this tick. */
    private boolean hasPlaytimeReadyToAnnounce(Player player, PlayerData data) {
        java.util.UUID uuid = player.getUniqueId();
        java.util.Set<Integer> announced = playtimeAnnounced.get(uuid);
        migrateLegacyPlaytimeClaims(data);
        for (int i = 0; i < playtimeTiers.size(); i++) {
            if (data.getPlaytimeSeconds() >= playtimeTiers.get(i).seconds
                    && !data.hasClaimedPlaytime(playtimeClaimId(i))
                    && (announced == null || !announced.contains(i))) {
                return true;
            }
        }
        return false;
    }

    private void checkPlaytimeBroadcastReady(Player player, PlayerData data) {
        java.util.UUID uuid = player.getUniqueId();
        java.util.Set<Integer> announced = playtimeAnnounced.computeIfAbsent(
                uuid,
                k -> java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<Integer, Boolean>())
        );

        migrateLegacyPlaytimeClaims(data);
        for (int i = 0; i < playtimeTiers.size(); i++) {
            if (data.getPlaytimeSeconds() >= playtimeTiers.get(i).seconds
                    && !data.hasClaimedPlaytime(playtimeClaimId(i))
                    && !announced.contains(i)) {
                announced.add(i);
                player.sendMessage(ChatUtil.channel("REWARDS")
                        + ChatUtil.color("&7You can claim a playtime reward (&f"
                        + formatTime(playtimeTiers.get(i).seconds) + "&7)."));
                player.sendMessage(ChatUtil.color("&7Open &e/playtime &7to claim it."));
                player.playSound(player.getLocation(), Sound.NOTE_PLING, 0.85f, 1.35f);
                break;
            }
        }
    }

    /** @return true if the daily ready notice was sent this call */
    private boolean checkDailyBroadcastReady(Player player, PlayerData data) {
        long last = data.getLastDailyClaim();
        long now = System.currentTimeMillis();
        boolean canClaim = (last <= 0) || (now - last >= DAILY_CLAIM_COOLDOWN_MS);
        if (!canClaim) {
            dailyAnnounced.put(player.getUniqueId(), false);
            return false;
        }

        if (!dailyAnnounced.getOrDefault(player.getUniqueId(), false)) {
            dailyAnnounced.put(player.getUniqueId(), true);
            player.sendMessage(ChatUtil.channel("DAILY")
                    + ChatUtil.color("&7Your daily reward is ready."));
            player.sendMessage(ChatUtil.color("&7Use &e/daily &7to claim it."));
            player.playSound(player.getLocation(), Sound.NOTE_PLING, 0.85f, 1.25f);
            return true;
        }
        return false;
    }

    public void claimPlaytimeReward(Player p, int tierIndex) {
        PlaytimeTier tier = getPlaytimeTier(tierIndex);
        if (tier == null) return;

        PlayerData data = plugin.getPlayerDataManager().getData(p);
        migrateLegacyPlaytimeClaims(data);
        String id = playtimeClaimId(tierIndex);

        if (data.getPlaytimeSeconds() < tier.seconds) {
            p.sendMessage(ChatColor.RED + "You haven't played long enough for this reward!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (data.hasClaimedPlaytime(id)) {
            p.sendMessage(ChatColor.RED + "Already claimed!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        plugin.getEconomyManager().deposit(p, tier.money + tier.extraMoney, false);

        String keyExtras = grantKeyGrants(p, tier.keys);
        String moneyExtras = formatExtraMoneyExtras(tier.extraMoney);
        String itemExtras = grantItemGrants(p, tier.items, "playtime");
        data.addClaimedPlaytime(id);

        plugin.getPlayerDataManager().saveData(p.getUniqueId());

        String extras = moneyExtras + keyExtras + itemExtras;
        p.sendMessage(ChatUtil.channel("REWARDS")
                + ChatUtil.color("&7Claimed &f" + formatTime(tier.seconds)
                + " &8» &a$" + (int) tier.money + extras));
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 2f);

        Bukkit.broadcastMessage(ChatUtil.channel("REWARDS")
                + ChatUtil.color("&f" + p.getName() + " &7claimed &e" + formatTime(tier.seconds)
                + " &7playtime &8» &a$" + (int) tier.money + extras));

        plugin.getRetentionGUI().openPlaytimeGUI(p);
    }

    // --- DAILY LOGIC ---

    public boolean isDailyStreakBroken(PlayerData data) {
        if (data == null) return false;
        long last = data.getLastDailyClaim();
        if (last <= 0) return false;
        return System.currentTimeMillis() - last > DAILY_STREAK_BREAK_MS;
    }

    public void ensureDailyStreakMatchesCalendar(Player p, PlayerData data) {
        if (data == null || p == null) return;
        boolean changed = false;
        if (isDailyStreakBroken(data) && data.getDailyStreak() != 0) {
            data.setDailyStreak(0);
            changed = true;
        }
        if (data.getDailyStreak() >= getDailyTierCount()) {
            data.setDailyStreak(0);
            changed = true;
        }
        if (changed) {
            plugin.getPlayerDataManager().saveData(p.getUniqueId());
        }
    }

    public void tryClaimDaily(Player p) {
        PlayerData data = plugin.getPlayerDataManager().getData(p);
        long last = data.getLastDailyClaim();
        long now = System.currentTimeMillis();

        if (last > 0 && now - last < DAILY_CLAIM_COOLDOWN_MS) {
            long timeLeft = DAILY_CLAIM_COOLDOWN_MS - (now - last);
            p.sendMessage(ChatColor.RED + "Next reward available in: " + formatDuration(timeLeft));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        int streakBeforeReset = data.getDailyStreak();
        boolean calendarBreak = last > 0 && now - last > DAILY_STREAK_BREAK_MS;
        ensureDailyStreakMatchesCalendar(p, data);
        if (calendarBreak && streakBeforeReset > 0) {
            p.sendMessage(ChatUtil.channel("DAILY")
                    + ChatUtil.color("&7Missed a day &8· &fstreak reset to Day 1"));
        }

        int currentDay = data.getDailyStreak();
        if (currentDay >= getDailyTierCount()) {
            currentDay = 0;
            data.setDailyStreak(0);
        }

        DailyTier tier = getDailyTier(currentDay);
        if (tier == null) return;

        plugin.getEconomyManager().deposit(p, tier.money, false);
        String keyExtras = grantKeyGrants(p, tier.keys);
        String itemExtras = grantItemGrants(p, tier.items, "daily");

        data.setDailyStreak(currentDay + 1);
        data.setLastDailyClaim(now);
        dailyAnnounced.put(p.getUniqueId(), false);

        plugin.getPlayerDataManager().saveData(p.getUniqueId());

        int claimedDay = currentDay + 1;
        String extras = keyExtras + itemExtras;
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);

        Bukkit.broadcastMessage(ChatUtil.channel("DAILY")
                + ChatUtil.color("&f" + p.getName() + " &7claimed &eDay " + claimedDay
                + " &8» &a$" + (int) tier.money + extras));

        plugin.getRetentionGUI().openDailyGUI(p);
    }

    // Helpers
    public String formatTime(long seconds) {
        long d = seconds / 86400;
        long h = (seconds % 86400) / 3600;
        long m = (seconds % 3600) / 60;
        if (d > 0) {
            return h > 0 ? d + "d " + h + "h" : d + "d";
        }
        if (h > 0) {
            return m > 0 ? h + "h " + m + "m" : h + "h";
        }
        return m + "m";
    }

    public String formatDuration(long millis) {
        long hours = TimeUnit.MILLISECONDS.toHours(millis);
        long minutes = TimeUnit.MILLISECONDS.toMinutes(millis) % 60;
        long secs = TimeUnit.MILLISECONDS.toSeconds(millis) % 60;
        return String.format("%02dh %02dm %02ds", hours, minutes, secs);
    }

    private String grantKeyGrants(Player p, List<KeyGrant> grants) {
        if (grants == null || grants.isEmpty()) return "";
        StringBuilder extras = new StringBuilder();
        for (KeyGrant grant : grants) {
            if (grant != null) {
                extras.append(issueKeyGrant(p, grant));
            }
        }
        return extras.toString();
    }

    private String issueKeyGrant(Player p, KeyGrant grant) {
        if (grant == null || grant.crateId == null || grant.amount <= 0) return "";
        if (plugin.getCrateManager() == null || plugin.getCrateManager().getCrate(grant.crateId) == null) {
            plugin.getLogger().warning("[Retention] Unknown crate id: " + grant.crateId);
            return "";
        }
        plugin.getCrateManager().giveKey(p, grant.crateId, grant.amount);
        String label = capitalizeCrate(grant.crateId);
        return " &8» &e+" + grant.amount + "x " + label + " Key" + (grant.amount > 1 ? "s" : "");
    }

    private String grantItemGrants(Player p, List<ItemGrant> grants, String gappleSource) {
        if (grants == null || grants.isEmpty()) return "";
        StringBuilder extras = new StringBuilder();
        for (ItemGrant grant : grants) {
            if (grant == null) continue;
            giveItemGrant(p, grant, gappleSource);
            extras.append(" &8» &b+").append(grant.loreLabel);
        }
        return extras.toString();
    }

    private void giveItemGrant(Player p, ItemGrant grant, String gappleSource) {
        if (grant == null || grant.item == null) return;
        if (grant.giveCount <= 1) {
            ItemStack stack = prepareStoredItem(grant.item, gappleSource);
            java.util.HashMap<Integer, ItemStack> overflow = p.getInventory().addItem(stack);
            for (ItemStack left : overflow.values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
            return;
        }

        ItemStack single = prepareStoredItem(grant.item, gappleSource);
        single.setAmount(1);
        for (int i = 0; i < grant.giveCount; i++) {
            int slot = p.getInventory().firstEmpty();
            if (slot == -1) {
                p.getWorld().dropItemNaturally(p.getLocation(), single.clone());
            } else {
                p.getInventory().setItem(slot, single.clone());
            }
        }
        p.updateInventory();
    }

    private static String capitalizeCrate(String id) {
        if (id == null || id.isEmpty()) return "";
        return id.substring(0, 1).toUpperCase() + id.substring(1).toLowerCase();
    }

    private String formatExtraMoneyExtras(double extraMoney) {
        if (extraMoney <= 0) return "";
        return " &8» &a+$" + (int) extraMoney + " Cash Deposit";
    }

    /** Colored lore lines for playtime milestone items in {@link gg.theapex.core.gui.RetentionGUI}. */
    public java.util.List<String> getPlaytimeRewardLoreLines(int tierIndex) {
        java.util.List<String> lines = new java.util.ArrayList<String>();
        PlaytimeTier tier = getPlaytimeTier(tierIndex);
        if (tier == null) return lines;
        lines.add(ChatColor.GRAY + "Rewards:");
        lines.add(ChatColor.GREEN + "  • $" + (int) tier.money);
        if (tier.extraMoney > 0) {
            lines.add(ChatColor.GREEN + "  • $" + (int) tier.extraMoney + " Cash Deposit");
        }
        for (KeyGrant grant : tier.keys) {
            appendKeyLoreLines(lines, grant);
        }
        appendItemLoreLines(lines, tier.items);
        return lines;
    }

    /** Colored lore lines for daily reward items in {@link gg.theapex.core.gui.RetentionGUI}. */
    public java.util.List<String> getDailyRewardLoreLines(int dayIndex) {
        java.util.List<String> lines = new java.util.ArrayList<String>();
        DailyTier tier = getDailyTier(dayIndex);
        if (tier == null) return lines;
        lines.add(ChatColor.GREEN + "  • $" + (int) tier.money);
        for (KeyGrant grant : tier.keys) {
            appendKeyLoreLines(lines, grant);
        }
        appendItemLoreLines(lines, tier.items);
        return lines;
    }

    private void appendKeyLoreLines(java.util.List<String> lines, KeyGrant grant) {
        if (grant == null) return;
        String color = keyDisplayColor(grant.crateId);
        String label = capitalizeCrate(grant.crateId);
        lines.add(ChatColor.translateAlternateColorCodes('&',
                "  " + color + "• &f" + grant.amount + "x " + color + label + " &7Key"
                        + (grant.amount > 1 ? "s" : "")));
    }

    private void appendItemLoreLines(java.util.List<String> lines, List<ItemGrant> grants) {
        if (grants == null) return;
        for (ItemGrant grant : grants) {
            if (grant != null) {
                lines.add(ChatColor.AQUA + "  • " + grant.loreLabel);
            }
        }
    }

    private static String keyDisplayColor(String crateId) {
        if (crateId == null) return "&f";
        switch (crateId.toLowerCase(Locale.ROOT)) {
            case "vote":   return "&d";
            case "spring": return "&e";
            case "kill":   return "&c";
            case "event":  return "&6";
            case "apex":   return "&5";
            case "koth":   return "&a";
            default:       return "&f";
        }
    }

    public int[] getPlaytimeMilestones() {
        int[] out = new int[playtimeTiers.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = playtimeTiers.get(i).seconds;
        }
        return out;
    }

    public double[] getPlaytimeMoney() {
        double[] out = new double[playtimeTiers.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = playtimeTiers.get(i).money;
        }
        return out;
    }
}
