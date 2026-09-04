package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.gui.SupplyCacheAdminGUI;
import gg.theapex.core.util.SupplyDropLoot;
import gg.theapex.core.utils.HiddenItemLore;
import gg.theapex.core.utils.ItemSinkUtil;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.ChatColor;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads and persists supply cache settings in {@code supply.yml}.
 * Supports preset tokens ({@code item:mystery_book:Rare}, {@code potion:8226:&bSpeed_II})
 * and raw item strings via {@link CrateManager#itemToString}.
 */
public class SupplyCacheManager {

    public enum Profile {
        ENVOY("envoy"),
        SIGNAL("signal");

        private final String configKey;

        Profile(String configKey) {
            this.configKey = configKey;
        }

        public String getConfigKey() {
            return configKey;
        }

        public static Profile fromKey(String key) {
            if (key == null) return ENVOY;
            for (Profile p : values()) {
                if (p.configKey.equalsIgnoreCase(key)) return p;
            }
            return ENVOY;
        }
    }

    public static final String[] TIER_NAMES = {
            "strength8", "jackpot", "lucky", "uncommon", "usable", "junk"
    };

    public static final String[] TIER_DISPLAY = {
            "Strength 8:00", "Jackpot", "Lucky", "Uncommon", "Usable", "Junk"
    };

    private static final int LOOT_SEED_VERSION = 8;

    private final ApexCore plugin;
    private final File supplyFile;
    private FileConfiguration supplyConfig;

    private EnvoySettings envoySettings;
    private SignalSettings signalSettings;
    private final Map<Profile, SupplyProfileData> profiles = new EnumMap<>(Profile.class);
    private final List<AirdropPreset> airdropPresets = new ArrayList<AirdropPreset>();
    private boolean airdropAvoidRepeat = true;

    private final Set<String> adminTestChestKeys = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private final Map<UUID, Long> testPunchCooldown = new ConcurrentHashMap<>();

    public SupplyCacheManager(ApexCore plugin) {
        this.plugin = plugin;
        this.supplyFile = new File(plugin.getDataFolder(), "supply.yml");
        ensureSupplyFile();
        load();
        plugin.getServer().getPluginManager().registerEvents(new SupplyCacheAdminGUI(plugin), plugin);
    }

    private void ensureSupplyFile() {
        if (!supplyFile.exists()) {
            plugin.saveResource("supply.yml", false);
        }
    }

    public void load() {
        supplyConfig = YamlConfiguration.loadConfiguration(supplyFile);
        migrateEnvoyFromConfigYml();
        migrateLegacyMaxSpawnY();
        migrateLootSeed();
        mergeDefaultsFromJar();
        parseAll();
    }

    private void mergeDefaultsFromJar() {
        InputStream stream = plugin.getResource("supply.yml");
        if (stream == null) return;
        YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        supplyConfig.setDefaults(defaults);
        supplyConfig.options().copyDefaults(true);
        ensureAirdropSection(defaults);
    }

    /** Live supply.yml files predate airdrop presets — copy them from the jar and save. */
    private void ensureAirdropSection(YamlConfiguration defaults) {
        if (supplyConfig.getConfigurationSection("airdrop.presets") != null) return;
        if (defaults == null || defaults.get("airdrop") == null) return;
        supplyConfig.set("airdrop", defaults.get("airdrop"));
        saveConfig();
        plugin.getLogger().info("[SupplyCache] Added airdrop loot presets to supply.yml");
    }

    private void migrateEnvoyFromConfigYml() {
        if (supplyConfig.contains("envoy.enabled")) return;
        plugin.getLogger().info("[SupplyCache] Migrating envoy settings from config.yml into supply.yml");
        supplyConfig.set("envoy.enabled", plugin.getConfig().getBoolean("envoy.enabled", true));
        supplyConfig.set("envoy.interval-minutes", plugin.getConfig().getLong("envoy.interval", 37L));
        supplyConfig.set("envoy.times", plugin.getConfig().getStringList("envoy.times"));
        supplyConfig.set("envoy.chest-count", plugin.getConfig().getInt("envoy.chest-count", 0));
        supplyConfig.set("envoy.chest-count-min", plugin.getConfig().getInt("envoy.chest-count-min", 7));
        supplyConfig.set("envoy.chest-count-max", plugin.getConfig().getInt("envoy.chest-count-max", 12));
        supplyConfig.set("envoy.loot-rolls-min", plugin.getConfig().getInt("envoy.loot-rolls-min", 7));
        supplyConfig.set("envoy.loot-rolls-max", plugin.getConfig().getInt("envoy.loot-rolls-max", 12));
        supplyConfig.set("envoy.start-on-boot", plugin.getConfig().getBoolean("envoy.start-on-boot", false));
        saveConfig();
    }

    /**
     * Shipped default used to be Y20. On this map the warzone floor is far above that,
     * so the scan loop never found ground and /envoy start spawned nothing.
     * 0 = follow the WorldGuard region's max Y.
     */
    private void migrateLegacyMaxSpawnY() {
        if (supplyConfig.getBoolean("envoy.legacy-y20-migrated", false)) return;
        if (supplyConfig.getInt("envoy.max-spawn-y", 0) != 20) return;
        plugin.getLogger().info("[SupplyCache] Migrating envoy.max-spawn-y 20 -> 0 (use region height)");
        supplyConfig.set("envoy.max-spawn-y", 0);
        supplyConfig.set("envoy.legacy-y20-migrated", true);
        saveConfig();
    }

    /**
     * When loot-seed lags the JAR, rewrite envoy/signal profiles, rarity weights,
     * roll counts, signal starters / lock, and airdrop presets from the bundled supply.yml.
     * Region / schedule / Y-cap stay.
     */
    private void migrateLootSeed() {
        int current = supplyConfig.getInt("loot-seed", 0);
        if (current >= LOOT_SEED_VERSION) return;
        InputStream stream = plugin.getResource("supply.yml");
        if (stream == null) return;
        YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                new InputStreamReader(stream, StandardCharsets.UTF_8));
        try {
            stream.close();
        } catch (IOException ignored) { }
        supplyConfig.set("profiles.envoy", defaults.get("profiles.envoy"));
        supplyConfig.set("profiles.signal", defaults.get("profiles.signal"));
        supplyConfig.set("rarity-weights", defaults.get("rarity-weights"));
        supplyConfig.set("envoy.loot-rolls-min", defaults.getInt("envoy.loot-rolls-min"));
        supplyConfig.set("envoy.loot-rolls-max", defaults.getInt("envoy.loot-rolls-max"));
        supplyConfig.set("signal.rolls-min", defaults.getInt("signal.rolls-min"));
        supplyConfig.set("signal.rolls-max", defaults.getInt("signal.rolls-max"));
        supplyConfig.set("signal.starter-items", defaults.get("signal.starter-items"));
        supplyConfig.set("signal.owner-lock-seconds", defaults.getInt("signal.owner-lock-seconds"));
        if (defaults.get("signal.rarity-weights") != null) {
            supplyConfig.set("signal.rarity-weights", defaults.get("signal.rarity-weights"));
        }
        if (defaults.get("airdrop.presets") != null) {
            supplyConfig.set("airdrop.presets", defaults.get("airdrop.presets"));
        }
        if (defaults.contains("signal.one-netherstar-stack-per-cache")) {
            supplyConfig.set("signal.one-netherstar-stack-per-cache",
                    defaults.getBoolean("signal.one-netherstar-stack-per-cache"));
        }
        supplyConfig.set("loot-seed", LOOT_SEED_VERSION);
        saveConfig();
        plugin.getLogger().info("[SupplyCache] Migrating loot-seed " + current + " -> " + LOOT_SEED_VERSION);
    }

    private void parseAll() {
        envoySettings = parseEnvoySettings();
        signalSettings = parseSignalSettings();
        profiles.clear();
        for (Profile profile : Profile.values()) {
            profiles.put(profile, parseProfile(profile));
        }
        parseAirdropPresets();
    }

    private EnvoySettings parseEnvoySettings() {
        return new EnvoySettings(
                supplyConfig.getBoolean("envoy.enabled", true),
                supplyConfig.getLong("envoy.interval-minutes", 37L),
                supplyConfig.getStringList("envoy.times"),
                supplyConfig.getInt("envoy.chest-count", 0),
                supplyConfig.getInt("envoy.chest-count-min", 7),
                supplyConfig.getInt("envoy.chest-count-max", 12),
                supplyConfig.getInt("envoy.loot-rolls-min", 4),
                supplyConfig.getInt("envoy.loot-rolls-max", 6),
                supplyConfig.getString("envoy.region", "arena_envoy"),
                supplyConfig.getInt("envoy.duration-seconds", 300),
                supplyConfig.getInt("envoy.min-gap-seconds", 60),
                supplyConfig.getInt("envoy.max-spawn-y", 0),
                supplyConfig.getBoolean("envoy.start-on-boot", false),
                supplyConfig.getLong("envoy.punch-cooldown-ms", 400L)
        );
    }

    private SignalSettings parseSignalSettings() {
        return new SignalSettings(
                supplyConfig.getInt("signal.drop-delay-seconds", 25),
                supplyConfig.getInt("signal.owner-lock-seconds", 7),
                supplyConfig.getInt("signal.despawn-seconds", 120),
                supplyConfig.getLong("signal.punch-cooldown-ms", 400L),
                new ArrayList<>(supplyConfig.getStringList("signal.blocked-regions")),
                supplyConfig.getInt("signal.rolls-min", 5),
                supplyConfig.getInt("signal.rolls-max", 8),
                supplyConfig.getBoolean("signal.one-netherstar-stack-per-cache",
                        supplyConfig.getBoolean("signal.one-emerald-stack-per-cache", true)),
                new ArrayList<>(supplyConfig.getStringList("signal.starter-items"))
        );
    }

    private SupplyProfileData parseProfile(Profile profile) {
        String base = "profiles." + profile.getConfigKey() + ".";
        Map<String, Integer> tierWeights = new LinkedHashMap<>();
        for (String tier : TIER_NAMES) {
            tierWeights.put(tier, supplyConfig.getInt(base + "tier-weights." + tier, 0));
        }

        Map<String, List<SupplyLootEntry>> tiers = new LinkedHashMap<>();
        for (String tier : TIER_NAMES) {
            List<SupplyLootEntry> entries = new ArrayList<>();
            List<Map<?, ?>> raw = supplyConfig.getMapList(base + "tiers." + tier);
            for (Map<?, ?> map : raw) {
                int weight = map.containsKey("weight") ? ((Number) map.get("weight")).intValue() : 1;
                String entry = map.containsKey("entry") ? String.valueOf(map.get("entry")) : "";
                if (!entry.isEmpty()) {
                    entries.add(new SupplyLootEntry(weight, entry));
                }
            }
            tiers.put(tier, entries);
        }
        return new SupplyProfileData(profile, tierWeights, tiers);
    }

    private void parseAirdropPresets() {
        airdropPresets.clear();
        airdropAvoidRepeat = supplyConfig.getBoolean("airdrop.avoid-repeat", true);
        ConfigurationSection section = supplyConfig.getConfigurationSection("airdrop.presets");
        if (section == null) {
            plugin.getLogger().warning("[SupplyCache] No airdrop.presets in supply.yml — locked airdrop will use signal loot.");
            return;
        }
        for (String id : section.getKeys(false)) {
            ConfigurationSection presetSec = section.getConfigurationSection(id);
            if (presetSec == null) continue;
            String display = presetSec.getString("display", id);
            int weight = Math.max(1, presetSec.getInt("weight", 10));
            List<AirdropLootLine> items = parseAirdropLootLines("airdrop.presets." + id + ".items");
            if (items.isEmpty()) {
                plugin.getLogger().warning("[SupplyCache] Airdrop preset " + id + " has no items, skipping.");
                continue;
            }
            airdropPresets.add(new AirdropPreset(id, display, weight, items));
        }
        plugin.getLogger().info("[SupplyCache] Loaded " + airdropPresets.size() + " airdrop loot presets.");
    }

    private List<AirdropLootLine> parseAirdropLootLines(String path) {
        List<AirdropLootLine> lines = new ArrayList<AirdropLootLine>();
        List<?> raw = supplyConfig.getList(path);
        if (raw == null) return lines;
        for (Object obj : raw) {
            if (obj instanceof String) {
                String entry = ((String) obj).trim();
                if (!entry.isEmpty()) {
                    lines.add(new AirdropLootLine(100, entry));
                }
            } else if (obj instanceof Map) {
                Map<?, ?> map = (Map<?, ?>) obj;
                int chance = 100;
                if (map.containsKey("chance") && map.get("chance") instanceof Number) {
                    chance = ((Number) map.get("chance")).intValue();
                }
                String entry = map.containsKey("entry") ? String.valueOf(map.get("entry")) : "";
                if (!entry.isEmpty()) {
                    lines.add(new AirdropLootLine(Math.max(0, Math.min(100, chance)), entry));
                }
            }
        }
        return lines;
    }

    public synchronized void saveConfig() {
        try {
            supplyConfig.save(supplyFile);
        } catch (IOException e) {
            plugin.getLogger().severe("[SupplyCache] Failed to save supply.yml: " + e.getMessage());
        }
    }

    public synchronized void reload() {
        load();
        if (plugin.getEnvoyManager() != null) {
            plugin.getEnvoyManager().rescheduleFromSupplyConfig();
        }
    }

    public EnvoySettings getEnvoySettings() {
        return envoySettings;
    }

    public SignalSettings getSignalSettings() {
        return signalSettings;
    }

    public SupplyProfileData getProfileData(Profile profile) {
        return profiles.get(profile);
    }

    public FileConfiguration getSupplyConfig() {
        return supplyConfig;
    }

    // ── Loot rolling ─────────────────────────────────────────────────────────

    public SupplyDropLoot.RollOutcome roll(Random random, Profile profile) {
        return roll(random, profile, 1.0);
    }

    /**
     * @param luckMult scales the high-value tier weights (strength8/jackpot/lucky) —
     *                 used by Rare/Jackpot rarity supply chests.
     */
    public SupplyDropLoot.RollOutcome roll(Random random, Profile profile, double luckMult) {
        SupplyProfileData data = profiles.get(profile);
        if (data == null) {
            return new SupplyDropLoot.RollOutcome(new ItemStack(Material.EXP_BOTTLE), false, false);
        }

        Map<String, Integer> weights = data.getTierWeights();
        int roll = random.nextInt(1000);

        int strength8 = scaleWeight(weights.getOrDefault("strength8", 0), luckMult);
        if (roll < strength8) {
            ItemStack item = tagPullTier(rollTierEntry(profile, "strength8", random), true, false);
            return new SupplyDropLoot.RollOutcome(item, true, false);
        }

        int jackpot = scaleWeight(weights.getOrDefault("jackpot", 0), luckMult);
        int lucky = scaleWeight(weights.getOrDefault("lucky", 0), luckMult);
        int uncommon = weights.getOrDefault("uncommon", 0);
        int usable = weights.getOrDefault("usable", 0);

        int jackpotThreshold = 1000 - jackpot;
        if (roll >= jackpotThreshold) {
            ItemStack item = tagPullTier(rollTierEntry(profile, "jackpot", random), true, true);
            return new SupplyDropLoot.RollOutcome(item, true, true);
        }
        int luckyThreshold = jackpotThreshold - lucky;
        if (roll >= luckyThreshold) {
            ItemStack item = tagPullTier(rollTierEntry(profile, "lucky", random), true, false);
            return new SupplyDropLoot.RollOutcome(item, true, false);
        }
        int uncommonThreshold = luckyThreshold - uncommon;
        if (roll >= uncommonThreshold) {
            return new SupplyDropLoot.RollOutcome(rollTierEntry(profile, "uncommon", random), false, false);
        }
        int usableThreshold = uncommonThreshold - usable;
        if (roll >= usableThreshold) {
            return new SupplyDropLoot.RollOutcome(rollTierEntry(profile, "usable", random), false, false);
        }
        return new SupplyDropLoot.RollOutcome(rollTierEntry(profile, "junk", random), false, false);
    }

    private static int scaleWeight(int weight, double luckMult) {
        if (luckMult <= 1.0) return weight;
        return (int) Math.min(333, Math.round(weight * luckMult));
    }

    /** Weighted Common/Rare/Jackpot rarity roll (supply.yml {@code rarity-weights.legendary} is the top key). */
    public SupplyDropLoot.Rarity rollDropRarity(Random random) {
        return rollDropRarity(random, Profile.ENVOY);
    }

    public SupplyDropLoot.Rarity rollDropRarity(Random random, Profile profile) {
        String base = "rarity-weights";
        if (profile == Profile.SIGNAL && supplyConfig.isSet("signal.rarity-weights.common")) {
            base = "signal.rarity-weights";
        }
        int common = Math.max(0, supplyConfig.getInt(base + ".common", 60));
        int rare = Math.max(0, supplyConfig.getInt(base + ".rare", 30));
        int legendary = Math.max(0, supplyConfig.getInt(base + ".legendary", 10));
        int total = common + rare + legendary;
        if (total <= 0) return SupplyDropLoot.Rarity.COMMON;
        int pick = random.nextInt(total);
        if (pick < legendary) return SupplyDropLoot.Rarity.LEGENDARY;
        if (pick < legendary + rare) return SupplyDropLoot.Rarity.RARE;
        return SupplyDropLoot.Rarity.COMMON;
    }

    public static void notifyLuckyFromLoot(Player player, List<ItemStack> loot) {
        if (player == null || loot == null) return;
        for (int i = 0; i < loot.size(); i++) {
            ItemStack item = HiddenItemLore.sanitize(loot.get(i));
            loot.set(i, item);
            if (HiddenItemLore.isLucky(item)) {
                SupplyDropLoot.notifyLuckyPull(player, new SupplyDropLoot.RollOutcome(
                        item, true, HiddenItemLore.isJackpot(item)));
                return;
            }
        }
    }

    private ItemStack tagPullTier(ItemStack item, boolean lucky, boolean jackpot) {
        return HiddenItemLore.tagLucky(item, lucky, jackpot);
    }

    public ItemStack rollTierEntry(Profile profile, String tier, Random random) {
        SupplyProfileData data = profiles.get(profile);
        if (data == null) return new ItemStack(Material.EXP_BOTTLE, 1 + random.nextInt(3));

        List<SupplyLootEntry> entries = data.getTierEntries(tier);
        if (entries.isEmpty()) {
            plugin.getLogger().warning("[SupplyCache] Empty tier " + tier + " for " + profile.getConfigKey());
            return new ItemStack(Material.EXP_BOTTLE, 2);
        }

        int total = 0;
        for (SupplyLootEntry entry : entries) total += Math.max(1, entry.getWeight());
        int pick = random.nextInt(Math.max(1, total));
        int cumulative = 0;
        for (SupplyLootEntry entry : entries) {
            cumulative += Math.max(1, entry.getWeight());
            if (pick < cumulative) {
                return resolveEntry(entry.getEntry(), random);
            }
        }
        return resolveEntry(entries.get(0).getEntry(), random);
    }

    public SupplyDropLoot.Rarity fillSignalChest(Inventory inv, Random random) {
        SupplyDropLoot.Rarity rarity = rollDropRarity(random, Profile.SIGNAL);
        fillSignalChest(inv, random, rarity);
        return rarity;
    }

    public void fillSignalChest(Inventory inv, Random random, SupplyDropLoot.Rarity rarity) {
        if (rarity == null) rarity = SupplyDropLoot.Rarity.COMMON;
        inv.clear();
        SignalSettings settings = signalSettings;
        int slot = 0;
        for (String starter : settings.getStarterItems()) {
            if (slot >= inv.getSize()) break;
            ItemStack item = resolveEntry(starter, random);
            if (item != null && item.getType() != Material.AIR) {
                inv.setItem(slot++, item);
            }
        }

        int rollsMin = settings.getRollsMin();
        int rollsMax = settings.getRollsMax();
        int rolls = rollsMin + random.nextInt(Math.max(1, rollsMax - rollsMin + 1))
                + rarity.getExtraRolls();
        boolean starsPlaced = false;
        double luck = rarity.getLuckMultiplier();
        for (int i = 0; i < rolls; i++) {
            int empty = firstEmpty(inv);
            if (empty < 0) break;
            ItemStack item = rollUnique(inv, random, Profile.SIGNAL, starsPlaced, luck);
            inv.setItem(empty, item);
            if (containsGrindStars(item)) starsPlaced = true;
        }
    }

    /**
     * Weighted pick of an airdrop loot preset. Skips the last id when avoid-repeat is on
     * and at least two presets exist.
     */
    public AirdropPreset pickAirdropPreset(Random random, String lastId) {
        if (airdropPresets.isEmpty()) return null;
        List<AirdropPreset> pool = new ArrayList<AirdropPreset>();
        for (AirdropPreset preset : airdropPresets) {
            if (airdropAvoidRepeat && lastId != null && airdropPresets.size() > 1
                    && lastId.equalsIgnoreCase(preset.getId())) {
                continue;
            }
            pool.add(preset);
        }
        if (pool.isEmpty()) {
            pool.addAll(airdropPresets);
        }
        int total = 0;
        for (AirdropPreset preset : pool) {
            total += Math.max(1, preset.getWeight());
        }
        int pick = random.nextInt(Math.max(1, total));
        int running = 0;
        for (AirdropPreset preset : pool) {
            running += Math.max(1, preset.getWeight());
            if (pick < running) return preset;
        }
        return pool.get(0);
    }

    public void fillAirdropChest(Inventory inv, Random random, AirdropPreset preset) {
        if (preset == null) {
            fillSignalChest(inv, random);
            return;
        }
        inv.clear();
        List<ItemStack> items = new ArrayList<ItemStack>();
        for (AirdropLootLine line : preset.getItems()) {
            if (line.getChance() < 100 && random.nextInt(100) >= line.getChance()) {
                continue;
            }
            ItemStack item = resolveEntry(line.getEntry(), random);
            if (item != null && item.getType() != Material.AIR) {
                items.add(cacheTag(item, null, "Airdrop"));
            }
        }
        List<Integer> slots = new ArrayList<Integer>();
        for (int i = 0; i < inv.getSize(); i++) {
            slots.add(i);
        }
        Collections.shuffle(slots, random);
        int n = Math.min(items.size(), slots.size());
        for (int i = 0; i < n; i++) {
            inv.setItem(slots.get(i), items.get(i));
        }
    }

    public List<AirdropPreset> getAirdropPresets() {
        return Collections.unmodifiableList(airdropPresets);
    }

    public void fillEnvoyChest(Inventory inv, Random random, int rolls) {
        fillEnvoyChest(inv, random, rolls, 1.0);
    }

    public void fillEnvoyChest(Inventory inv, Random random, int rolls, double luckMult) {
        inv.clear();
        boolean starsPlaced = false;
        for (int i = 0; i < rolls; i++) {
            ItemStack item = rollUnique(inv, random, Profile.ENVOY, starsPlaced, luckMult);
            inv.addItem(item);
            if (containsGrindStars(item)) starsPlaced = true;
        }
    }

    private ItemStack rollUnique(Inventory inv, Random random, Profile profile, boolean starsPlaced) {
        return rollUnique(inv, random, profile, starsPlaced, 1.0);
    }

    private ItemStack rollUnique(Inventory inv, Random random, Profile profile, boolean starsPlaced, double luckMult) {
        SignalSettings settings = signalSettings;
        ItemStack item = roll(random, profile, luckMult).item;
        if (!settings.isOneEmeraldStackPerCache() || !starsPlaced || !containsGrindStars(item)) {
            return item;
        }
        for (int attempt = 0; attempt < 12; attempt++) {
            item = roll(random, profile, luckMult).item;
            if (!containsGrindStars(item)) return item;
        }
        return StackableItemUtil.createVanillaStack(Material.EXP_BOTTLE, 2 + random.nextInt(3));
    }

    public List<ItemStack> previewRolls(Profile profile, Random random, int count) {
        List<ItemStack> items = new ArrayList<>();
        boolean starsPlaced = false;
        for (int i = 0; i < count; i++) {
            SupplyDropLoot.RollOutcome outcome = roll(random, profile);
            ItemStack item = outcome.item;
            if (signalSettings.isOneEmeraldStackPerCache() && starsPlaced && containsGrindStars(item)) {
                outcome = roll(random, profile);
                item = outcome.item;
            }
            if (containsGrindStars(item)) starsPlaced = true;
            items.add(item);
        }
        return items;
    }

    public boolean spawnTestCache(Player player, Profile profile) {
        if (player == null) return false;
        Location loc = player.getLocation().getBlock().getRelative(org.bukkit.block.BlockFace.UP).getLocation();
        Block block = loc.getBlock();
        if (block.getType() != Material.AIR) {
            player.sendMessage(color("&cNeed an air block above your feet."));
            return false;
        }
        block.setType(Material.CHEST);
        if (!(block.getState() instanceof Chest)) {
            block.setType(Material.AIR);
            return false;
        }
        Chest chest = (Chest) block.getState();
        if (profile == Profile.ENVOY) {
            EnvoySettings es = envoySettings;
            int rolls = es.getLootRollsMin() + new Random().nextInt(
                    Math.max(1, es.getLootRollsMax() - es.getLootRollsMin() + 1));
            fillEnvoyChest(chest.getInventory(), new Random(), rolls);
        } else {
            fillSignalChest(chest.getInventory(), new Random());
        }
        chest.update();
        adminTestChestKeys.add(locKey(loc));
        player.sendMessage(color("&aTest cache spawned. Punch to claim."));
        return true;
    }

    public boolean isAdminTestChest(Location loc) {
        return adminTestChestKeys.contains(locKey(toBlock(loc)));
    }

    public boolean tryClaimAdminTestCache(Player player, Block block) {
        if (player == null || block == null || block.getType() != Material.CHEST) return false;
        Location loc = toBlock(block.getLocation());
        if (!isAdminTestChest(loc)) return false;

        long cooldown = envoySettings.getPunchCooldownMs();
        long now = System.currentTimeMillis();
        Long last = testPunchCooldown.get(player.getUniqueId());
        if (last != null && now - last < cooldown) return true;
        testPunchCooldown.put(player.getUniqueId(), now);

        Chest chest = (Chest) block.getState();
        List<ItemStack> loot = new ArrayList<>();
        for (ItemStack item : chest.getInventory().getContents()) {
            if (item != null && item.getType() != Material.AIR) loot.add(item);
        }
        chest.getInventory().clear();
        chest.update(true);
        block.setType(Material.AIR);
        adminTestChestKeys.remove(locKey(loc));

        if (plugin.getCrateManager() != null) {
            loot = plugin.getCrateManager().separatePhysicalKeysFromLoot(player, loot);
        }

        notifyLuckyFromLoot(player, loot);
        for (ItemStack item : loot) {
            loc.getWorld().dropItemNaturally(loc.clone().add(0.5, 0.5, 0.5), item);
        }
        loc.getWorld().playEffect(loc.clone().add(0.5, 0.5, 0.5), Effect.SMOKE, 0);
        loc.getWorld().playSound(loc, Sound.CHEST_OPEN, 1f, 0.5f);
        player.sendMessage(color("&aTest cache claimed."));
        VanillaXpUtil.awardRangeFromConfig(plugin, player,
                "vanilla-xp.envoy-claim-min", "vanilla-xp.envoy-claim-max");
        VanillaXpUtil.giveBottles(plugin, player, "supply-cache-claim");
        return true;
    }

    // ── Entry resolution ─────────────────────────────────────────────────────

    public ItemStack resolveEntry(String entry, Random random) {
        if (entry == null || entry.trim().isEmpty()) return new ItemStack(Material.AIR);
        String trimmed = entry.trim();

        if (trimmed.startsWith("item:")) {
            return resolvePreset(trimmed.substring(5), random);
        }
        if (trimmed.startsWith("potion:")) {
            return resolvePotionPreset(trimmed.substring(7), random);
        }

        if (plugin.getCrateManager() != null && trimmed.contains(" name:")) {
            ItemStack parsed = plugin.getCrateManager().parseItem(trimmed);
            if (parsed != null) return parsed;
        }

        String[] parts = trimmed.split(" ", 2);
        String matPart = parts[0];
        int amount = 1;
        if (parts.length > 1) {
            amount = parseAmountRange(parts[1], random);
        }

        if (matPart.equalsIgnoreCase("ENCHANTED_GOLDEN_APPLE")) {
            return StackableItemUtil.createGoldenApple(amount);
        }

        Material mat = Material.matchMaterial(matPart);
        if (mat == null && matPart.contains(":")) {
            String[] split = matPart.split(":");
            mat = Material.matchMaterial(split[0]);
        }
        if (mat == null) {
            plugin.getLogger().warning("[SupplyCache] Unknown entry: " + entry);
            return new ItemStack(Material.EXP_BOTTLE, amount);
        }
        return StackableItemUtil.createVanillaStack(mat, amount);
    }

    private ItemStack resolvePotionPreset(String body, Random random) {
        String[] parts = body.split(":", 2);
        if (parts.length < 1) return new ItemStack(Material.POTION);
        int data;
        try {
            data = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return new ItemStack(Material.POTION);
        }
        String name = parts.length > 1 ? parts[1].replace("_", " ") : null;
        ItemStack pot = new ItemStack(Material.POTION, 1, (short) data);
        ItemMeta meta = pot.getItemMeta();
        if (name != null) meta.setDisplayName(color(name));
        pot.setItemMeta(meta);
        if (plugin.getItemManager() != null) {
            pot = plugin.getItemManager().downgradeVanillaStrengthPotion(pot);
        }
        return pot;
    }

    private ItemStack resolvePreset(String body, Random random) {
        String[] parts = body.split(":");
        String type = parts[0].toLowerCase();

        switch (type) {
            case "mystery_book": {
                if (parts.length < 2) return plugin.getItemManager().getMysteryBook("Common");
                String tier = parts[1];
                if (tier.contains("_or_")) {
                    String[] opts = tier.split("_or_");
                    int chance = parts.length > 2 ? parseInt(parts[2], 10) : 10;
                    if (random.nextInt(100) < chance) {
                        return plugin.getItemManager().getMysteryBook(opts[1]);
                    }
                    return plugin.getItemManager().getMysteryBook(opts[0]);
                }
                return plugin.getItemManager().getMysteryBook(tier);
            }
            case "grind_netherstar":
            case "grind_emerald": {
                int amount = parts.length > 1 ? parseAmountRange(parts[1], random) : 3 + random.nextInt(4);
                if (plugin.getGrindingMobManager() != null) {
                    return plugin.getGrindingMobManager().createGrindNetherStarReward(amount);
                }
                return StackableItemUtil.createVanillaStack(Material.NETHER_STAR, amount);
            }
            case "crate_key": {
                String crateId = parts.length > 1 ? parts[1] : "vote";
                return crateKey(crateId, 1);
            }
            case "combat_web": {
                int amt = parts.length > 1 ? parseInt(parts[1], 1) : 1;
                return plugin.getItemManager().getCombatWeb(amt);
            }
            case "rare_combat_web": {
                int amt = parts.length > 1 ? parseInt(parts[1], 1) : 1;
                return plugin.getItemManager().getRareCombatWeb(amt);
            }
            case "instant_health_splash": {
                int amt = parts.length > 1 ? parseInt(parts[1], 1) : 1;
                return plugin.getItemManager().createInstantHealthSplash(amt);
            }
            case "jump_boost_splash": {
                int amt = parts.length > 1 ? parseInt(parts[1], 1) : 1;
                return plugin.getItemManager().createJumpBoostSplash(amt);
            }
            case "strength_potion_8min":
                return plugin.getItemManager().createStrengthIPotion8Min();
            case "supply_sword": {
                String tier = parts.length > 1 ? parts[1] : "lucky";
                return rollSupplySword(random, tier.equalsIgnoreCase("jackpot"));
            }
            case "diamond_piece": {
                boolean p4 = false;
                Material slot = null;
                for (int i = 1; i < parts.length; i++) {
                    if ("p4".equalsIgnoreCase(parts[i])) {
                        p4 = true;
                    } else {
                        Material parsed = parseArmorSlot(parts[i]);
                        if (parsed != null) slot = parsed;
                    }
                }
                return createDiamondPiece(random, p4, slot);
            }
            case "punch_bow": {
                int punch = parts.length > 1 ? parseInt(parts[1], 2) : 2;
                return createPunchBow(punch);
            }
            case "supply_signal":
                return plugin.getItemManager().getSupplySignal();
            default:
                plugin.getLogger().warning("[SupplyCache] Unknown preset: item:" + body);
                return new ItemStack(Material.EXP_BOTTLE);
        }
    }

    private ItemStack crateKey(String crateId, int amount) {
        if (plugin.getCrateManager() == null) return new ItemStack(Material.TRIPWIRE_HOOK, amount);
        Crate crate = plugin.getCrateManager().getCrate(crateId);
        if (crate == null) return new ItemStack(Material.TRIPWIRE_HOOK, amount);
        ItemStack key = crate.getKeyItem().clone();
        key.setAmount(amount);
        return key;
    }

    /**
     * Mix scraps: 40% Prot III / 60% Prot IV, Unbreaking III — above spawn P3 mix.
     * {@code p4Forced} mints P4U3. {@code slot} pins helm/chest/legs/boots; null is a random piece.
     */
    private ItemStack createDiamondPiece(Random random, boolean p4Forced, Material slot) {
        Material[] armor = {
                Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE,
                Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS
        };
        Material type = slot != null ? slot : armor[random.nextInt(armor.length)];
        int prot = p4Forced ? 4 : (random.nextInt(100) < 60 ? 4 : 3);
        ItemStack piece = new ItemStack(type);
        piece.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, prot);
        piece.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        ItemMeta meta = piece.getItemMeta();
        meta.setDisplayName(color("&bSupply " + armorPieceLabel(type)));
        piece.setItemMeta(meta);
        return piece;
    }

    private static Material parseArmorSlot(String raw) {
        if (raw == null) return null;
        String s = raw.toLowerCase().replace("-", "").replace("_", "");
        if (s.contains("helm")) return Material.DIAMOND_HELMET;
        if (s.contains("chest")) return Material.DIAMOND_CHESTPLATE;
        if (s.contains("leg")) return Material.DIAMOND_LEGGINGS;
        if (s.contains("boot")) return Material.DIAMOND_BOOTS;
        return null;
    }

    /** Jackpot Supply Blade (Sharp 5, Fire Aspect II, Unbreaking III, unrepairable). */
    public ItemStack createJackpotSupplyBlade() {
        return createCombatSword(2, 3);
    }

    private ItemStack rollSupplySword(Random random, boolean jackpot) {
        int roll = random.nextInt(100);
        if (jackpot) {
            if (roll < 25) return createCombatSword(0, 0);
            if (roll < 50) return createCombatSword(2, 0);
            if (roll < 75) return createCombatSword(0, 3);
            return createCombatSword(2, 3);
        }
        if (roll < 35) return createCombatSword(0, 0);
        if (roll < 60) return createCombatSword(2, 0);
        if (roll < 85) return createCombatSword(0, 3);
        return createCombatSword(2, 3);
    }

    private ItemStack createCombatSword(int fireAspect, int unbreaking) {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 5);
        if (fireAspect > 0) sword.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, fireAspect);
        if (unbreaking > 0) sword.addUnsafeEnchantment(Enchantment.DURABILITY, unbreaking);
        ItemMeta meta = sword.getItemMeta();
        meta.setDisplayName(color("&bSupply Blade"));
        sword.setItemMeta(meta);
        return ItemSinkUtil.applyUnrepairableTag(sword);
    }

    private ItemStack createPunchBow(int punch) {
        ItemStack bow = new ItemStack(Material.BOW);
        bow.addUnsafeEnchantment(Enchantment.ARROW_KNOCKBACK, punch);
        bow.addUnsafeEnchantment(Enchantment.DURABILITY, 2);
        ItemMeta meta = bow.getItemMeta();
        meta.setDisplayName(color("&aSupply Bow"));
        bow.setItemMeta(meta);
        return bow;
    }

    private ItemStack cacheTag(ItemStack item, String displayName) {
        return cacheTag(item, displayName, "Supply cache");
    }

    private ItemStack cacheTag(ItemStack item, String displayName, String sourceTag) {
        if (item == null) return new ItemStack(Material.AIR);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        if (displayName != null) meta.setDisplayName(color(displayName));
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<String>();
        final String tag = sourceTag != null ? sourceTag : "Supply cache";
        if (lore.stream().noneMatch(line -> ChatColor.stripColor(line).equalsIgnoreCase(tag))) {
            lore.add(color("&8" + tag));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String armorPieceLabel(Material type) {
        String name = type.name();
        if (name.endsWith("_HELMET")) return "Helmet";
        if (name.endsWith("_CHESTPLATE")) return "Chestplate";
        if (name.endsWith("_LEGGINGS")) return "Leggings";
        if (name.endsWith("_BOOTS")) return "Boots";
        return name.replace("DIAMOND_", "").replace("IRON_", "").replace('_', ' ');
    }

    private boolean containsGrindStars(ItemStack item) {
        if (item == null || item.getType() != Material.NETHER_STAR) return false;
        if (plugin.getGrindingMobManager() != null) {
            return plugin.getGrindingMobManager().isGrindNetherStar(item);
        }
        return item.hasItemMeta() && item.getItemMeta().hasDisplayName();
    }

    private int firstEmpty(Inventory inv) {
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType() == Material.AIR) return i;
        }
        return -1;
    }

    private int parseAmountRange(String spec, Random random) {
        if (spec.contains("-")) {
            String[] range = spec.split("-");
            int min = parseInt(range[0], 1);
            int max = parseInt(range[1], min);
            return min + random.nextInt(Math.max(1, max - min + 1));
        }
        return parseInt(spec, 1);
    }

    private int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private String locKey(Location loc) {
        return loc.getWorld().getName() + "_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
    }

    private Location toBlock(Location loc) {
        return new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    // ── Admin mutation API ───────────────────────────────────────────────────

    public void setEnvoyEnabled(boolean enabled) {
        supplyConfig.set("envoy.enabled", enabled);
        saveConfig();
        parseAll();
    }

    public void adjustEnvoyInterval(long deltaMinutes) {
        long val = Math.max(1L, envoySettings.getIntervalMinutes() + deltaMinutes);
        supplyConfig.set("envoy.interval-minutes", val);
        saveConfig();
        parseAll();
    }

    public void adjustEnvoyChestCountMin(int delta) {
        int val = Math.max(1, envoySettings.getChestCountMin() + delta);
        supplyConfig.set("envoy.chest-count-min", val);
        saveConfig();
        parseAll();
    }

    public void adjustEnvoyChestCountMax(int delta) {
        int val = Math.max(envoySettings.getChestCountMin(), envoySettings.getChestCountMax() + delta);
        supplyConfig.set("envoy.chest-count-max", val);
        saveConfig();
        parseAll();
    }

    public void adjustEnvoyLootRollsMin(int delta) {
        int val = Math.max(1, envoySettings.getLootRollsMin() + delta);
        supplyConfig.set("envoy.loot-rolls-min", val);
        saveConfig();
        parseAll();
    }

    public void adjustEnvoyLootRollsMax(int delta) {
        int val = Math.max(envoySettings.getLootRollsMin(), envoySettings.getLootRollsMax() + delta);
        supplyConfig.set("envoy.loot-rolls-max", val);
        saveConfig();
        parseAll();
    }

    public void adjustEnvoyDuration(int deltaSeconds) {
        int val = Math.max(60, envoySettings.getDurationSeconds() + deltaSeconds);
        supplyConfig.set("envoy.duration-seconds", val);
        saveConfig();
        parseAll();
    }

    public void setEnvoyRegion(String region) {
        supplyConfig.set("envoy.region", region);
        saveConfig();
        parseAll();
    }

    public void adjustSignalDropDelay(int delta) {
        int val = Math.max(1, signalSettings.getDropDelaySeconds() + delta);
        supplyConfig.set("signal.drop-delay-seconds", val);
        saveConfig();
        parseAll();
    }

    public void adjustSignalOwnerLock(int delta) {
        int val = Math.max(0, signalSettings.getOwnerLockSeconds() + delta);
        supplyConfig.set("signal.owner-lock-seconds", val);
        saveConfig();
        parseAll();
    }

    public void adjustSignalDespawn(int delta) {
        int val = Math.max(30, signalSettings.getDespawnSeconds() + delta);
        supplyConfig.set("signal.despawn-seconds", val);
        saveConfig();
        parseAll();
    }

    public void adjustSignalRollsMin(int delta) {
        int val = Math.max(1, signalSettings.getRollsMin() + delta);
        supplyConfig.set("signal.rolls-min", val);
        saveConfig();
        parseAll();
    }

    public void adjustSignalRollsMax(int delta) {
        int val = Math.max(signalSettings.getRollsMin(), signalSettings.getRollsMax() + delta);
        supplyConfig.set("signal.rolls-max", val);
        saveConfig();
        parseAll();
    }

    public void adjustTierWeight(Profile profile, String tier, int deltaPermille) {
        String path = "profiles." + profile.getConfigKey() + ".tier-weights." + tier;
        int current = supplyConfig.getInt(path, 0);
        supplyConfig.set(path, Math.max(0, current + deltaPermille));
        saveConfig();
        parseAll();
    }

    public void addTierEntry(Profile profile, String tier, ItemStack item) {
        String path = "profiles." + profile.getConfigKey() + ".tiers." + tier;
        List<Map<?, ?>> list = new ArrayList<>(supplyConfig.getMapList(path));
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("weight", 10);
        String serialized = plugin.getCrateManager() != null
                ? plugin.getCrateManager().itemToString(item)
                : item.getType().name() + " " + item.getAmount();
        entry.put("entry", serialized);
        list.add(entry);
        supplyConfig.set(path, list);
        saveConfig();
        parseAll();
    }

    public void removeTierEntry(Profile profile, String tier, int index) {
        String path = "profiles." + profile.getConfigKey() + ".tiers." + tier;
        List<Map<?, ?>> list = new ArrayList<>(supplyConfig.getMapList(path));
        if (index < 0 || index >= list.size()) return;
        list.remove(index);
        supplyConfig.set(path, list);
        saveConfig();
        parseAll();
    }

    public void adjustEntryWeight(Profile profile, String tier, int index, int delta) {
        String path = "profiles." + profile.getConfigKey() + ".tiers." + tier;
        List<Map<?, ?>> list = new ArrayList<>(supplyConfig.getMapList(path));
        if (index < 0 || index >= list.size()) return;
        Map<String, Object> entry = new LinkedHashMap<>((Map<String, Object>) list.get(index));
        int weight = entry.containsKey("weight") ? ((Number) entry.get("weight")).intValue() : 1;
        entry.put("weight", Math.max(1, weight + delta));
        list.set(index, entry);
        supplyConfig.set(path, list);
        saveConfig();
        parseAll();
    }

    public void normaliseTierEntryWeights(Profile profile, String tier) {
        String path = "profiles." + profile.getConfigKey() + ".tiers." + tier;
        List<Map<?, ?>> list = new ArrayList<>(supplyConfig.getMapList(path));
        if (list.isEmpty()) return;
        int total = 0;
        for (Map<?, ?> map : list) {
            total += map.containsKey("weight") ? ((Number) map.get("weight")).intValue() : 1;
        }
        if (total <= 0) return;
        List<Map<String, Object>> normalized = new ArrayList<>();
        int running = 0;
        for (int i = 0; i < list.size(); i++) {
            Map<String, Object> entry = new LinkedHashMap<>((Map<String, Object>) list.get(i));
            int weight = entry.containsKey("weight") ? ((Number) entry.get("weight")).intValue() : 1;
            int scaled = (int) Math.round((weight * 100.0) / total);
            if (i == list.size() - 1) scaled = 100 - running;
            entry.put("weight", Math.max(1, scaled));
            running += scaled;
            normalized.add(entry);
        }
        supplyConfig.set(path, normalized);
        saveConfig();
        parseAll();
    }

    public ItemStack buildEntryPreview(SupplyLootEntry entry) {
        ItemStack item = resolveEntry(entry.getEntry(), new Random());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) meta = plugin.getServer().getItemFactory().getItemMeta(item.getType());
        if (meta != null) {
            List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.add(color("&7Weight: &f" + entry.getWeight()));
            lore.add(color("&7Entry: &f" + entry.getEntry()));
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    // ── Models ───────────────────────────────────────────────────────────────

    public static final class EnvoySettings {
        private final boolean enabled;
        private final long intervalMinutes;
        private final List<String> times;
        private final int chestCount;
        private final int chestCountMin;
        private final int chestCountMax;
        private final int lootRollsMin;
        private final int lootRollsMax;
        private final String region;
        private final int durationSeconds;
        private final int minGapSeconds;
        private final int maxSpawnY;
        private final boolean startOnBoot;
        private final long punchCooldownMs;

        public EnvoySettings(boolean enabled, long intervalMinutes, List<String> times,
                             int chestCount, int chestCountMin, int chestCountMax,
                             int lootRollsMin, int lootRollsMax, String region,
                             int durationSeconds, int minGapSeconds, int maxSpawnY,
                             boolean startOnBoot, long punchCooldownMs) {
            this.enabled = enabled;
            this.intervalMinutes = intervalMinutes;
            this.times = times;
            this.chestCount = chestCount;
            this.chestCountMin = chestCountMin;
            this.chestCountMax = chestCountMax;
            this.lootRollsMin = lootRollsMin;
            this.lootRollsMax = lootRollsMax;
            this.region = region;
            this.durationSeconds = durationSeconds;
            this.minGapSeconds = minGapSeconds;
            this.maxSpawnY = maxSpawnY;
            this.startOnBoot = startOnBoot;
            this.punchCooldownMs = punchCooldownMs;
        }

        public boolean isEnabled() { return enabled; }
        public long getIntervalMinutes() { return intervalMinutes; }
        public List<String> getTimes() { return times; }
        public int getChestCount() { return chestCount; }
        public int getChestCountMin() { return chestCountMin; }
        public int getChestCountMax() { return chestCountMax; }
        public int getLootRollsMin() { return lootRollsMin; }
        public int getLootRollsMax() { return lootRollsMax; }
        public String getRegion() { return region; }
        public int getDurationSeconds() { return durationSeconds; }
        public int getMinGapSeconds() { return minGapSeconds; }
        public int getMaxSpawnY() { return maxSpawnY; }
        public boolean isStartOnBoot() { return startOnBoot; }
        public long getPunchCooldownMs() { return punchCooldownMs; }
    }

    public static final class SignalSettings {
        private final int dropDelaySeconds;
        private final int ownerLockSeconds;
        private final int despawnSeconds;
        private final long punchCooldownMs;
        private final List<String> blockedRegions;
        private final int rollsMin;
        private final int rollsMax;
        private final boolean oneEmeraldStackPerCache;
        private final List<String> starterItems;

        public SignalSettings(int dropDelaySeconds, int ownerLockSeconds, int despawnSeconds,
                              long punchCooldownMs, List<String> blockedRegions,
                              int rollsMin, int rollsMax, boolean oneEmeraldStackPerCache,
                              List<String> starterItems) {
            this.dropDelaySeconds = dropDelaySeconds;
            this.ownerLockSeconds = ownerLockSeconds;
            this.despawnSeconds = despawnSeconds;
            this.punchCooldownMs = punchCooldownMs;
            this.blockedRegions = blockedRegions;
            this.rollsMin = rollsMin;
            this.rollsMax = rollsMax;
            this.oneEmeraldStackPerCache = oneEmeraldStackPerCache;
            this.starterItems = starterItems;
        }

        public int getDropDelaySeconds() { return dropDelaySeconds; }
        public int getOwnerLockSeconds() { return ownerLockSeconds; }
        public int getDespawnSeconds() { return despawnSeconds; }
        public long getPunchCooldownMs() { return punchCooldownMs; }
        public List<String> getBlockedRegions() { return blockedRegions; }
        public int getRollsMin() { return rollsMin; }
        public int getRollsMax() { return rollsMax; }
        public boolean isOneEmeraldStackPerCache() { return oneEmeraldStackPerCache; }
        public List<String> getStarterItems() { return starterItems; }
    }

    public static final class SupplyProfileData {
        private final Profile profile;
        private final Map<String, Integer> tierWeights;
        private final Map<String, List<SupplyLootEntry>> tiers;

        public SupplyProfileData(Profile profile, Map<String, Integer> tierWeights,
                                 Map<String, List<SupplyLootEntry>> tiers) {
            this.profile = profile;
            this.tierWeights = tierWeights;
            this.tiers = tiers;
        }

        public Profile getProfile() { return profile; }
        public Map<String, Integer> getTierWeights() { return tierWeights; }
        public List<SupplyLootEntry> getTierEntries(String tier) {
            return tiers.getOrDefault(tier, Collections.emptyList());
        }
        public int getTierWeightPermille(String tier) {
            return tierWeights.getOrDefault(tier, 0);
        }
    }

    public static final class SupplyLootEntry {
        private final int weight;
        private final String entry;

        public SupplyLootEntry(int weight, String entry) {
            this.weight = weight;
            this.entry = entry;
        }

        public int getWeight() { return weight; }
        public String getEntry() { return entry; }
    }

    public static final class AirdropLootLine {
        private final int chance;
        private final String entry;

        public AirdropLootLine(int chance, String entry) {
            this.chance = chance;
            this.entry = entry;
        }

        public int getChance() { return chance; }
        public String getEntry() { return entry; }
    }

    public static final class AirdropPreset {
        private final String id;
        private final String display;
        private final int weight;
        private final List<AirdropLootLine> items;

        public AirdropPreset(String id, String display, int weight, List<AirdropLootLine> items) {
            this.id = id;
            this.display = display;
            this.weight = weight;
            this.items = items;
        }

        public String getId() { return id; }
        public String getDisplay() { return display; }
        public int getWeight() { return weight; }
        public List<AirdropLootLine> getItems() { return items; }
    }
}
