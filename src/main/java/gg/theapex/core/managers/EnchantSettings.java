package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/**
 * Live CE settings persisted in {@code enchants.yml}, editable via {@code /ce editor}.
 * Roll weights overlay enum defaults; enum weight 0 still means retired.
 */
public final class EnchantSettings {

    public static final class ProcSettings {
        public double chanceBase;
        public double chancePerLevel;
        public long cooldownMs;

        public ProcSettings(double chanceBase, double chancePerLevel, long cooldownMs) {
            this.chanceBase = chanceBase;
            this.chancePerLevel = chancePerLevel;
            this.cooldownMs = cooldownMs;
        }

        public double chanceAt(int level) {
            if (level <= 0) return 0.0D;
            return Math.max(0.0D, chanceBase + level * chancePerLevel);
        }
    }

    private final ApexCore plugin;
    private final File file;
    private FileConfiguration config;

    /** Full-rate table stamp chance. Spawn tables without 15 shelves cap around 8, not 30. */
    private double ceOnVanillaChance = 0.55D;
    private double emptyGearBonus = 0.20D;
    private int pityMisses = 2;
    private double slotScaleMid = 0.88D;
    private double slotScaleCheap = 0.70D;
    private int rarityBiasCommon = 48;
    private int rarityBiasRare = 36;
    private int rarityBiasLegendary = 22;
    private int combatTypeDivisor = 2;

    private static final int TABLE_SEED = 6;

    private double priceCommon = 450.0D;
    private double priceRare = 1350.0D;
    private double priceLegendary = 2700.0D;

    private int bookLevel1 = 35;
    private int bookLevel2 = 50;
    private int bookLevel3 = 15;

    /** Overlay only — missing keys fall back to enum weight. */
    private final Map<ApexEnchant, Integer> weightOverlay = new ConcurrentHashMap<ApexEnchant, Integer>();
    private final Map<ApexEnchant, ProcSettings> procs = new EnumMap<ApexEnchant, ProcSettings>(ApexEnchant.class);

    public EnchantSettings(ApexCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "enchants.yml");
        load();
    }

    public void load() {
        if (!file.exists()) {
            plugin.saveResource("enchants.yml", false);
        }
        config = YamlConfiguration.loadConfiguration(file);
        seedFromLegacyIfNeeded();
        readAll();
        pushProcsToCombatListener();
    }

    public void reload() {
        load();
    }

    private void seedFromLegacyIfNeeded() {
        boolean dirty = false;
        if (!config.isSet("enchanting.ce-on-vanilla-chance")) {
            double fromConfig = plugin.getConfig().getDouble("enchanting.ce-on-vanilla-chance", 0.55D);
            config.set("enchanting.ce-on-vanilla-chance", fromConfig);
            dirty = true;
        }
        if (!config.isSet("enchanting.empty-gear-bonus")) {
            config.set("enchanting.empty-gear-bonus", 0.20D);
            dirty = true;
        }
        if (!config.isSet("enchanting.pity-misses")) {
            config.set("enchanting.pity-misses", 2);
            dirty = true;
        }
        if (!config.isSet("enchanting.slot-scale.mid")) {
            config.set("enchanting.slot-scale.mid", 0.88D);
            config.set("enchanting.slot-scale.cheap", 0.70D);
            dirty = true;
        }
        if (!config.isSet("enchanting.rarity-bias.common")) {
            config.set("enchanting.rarity-bias.common", 48);
            config.set("enchanting.rarity-bias.rare", 36);
            config.set("enchanting.rarity-bias.legendary", 22);
            dirty = true;
        }
        dirty |= migrateTableSeed();
        if (!config.isSet("enchanting.combat-type-divisor")) {
            config.set("enchanting.combat-type-divisor", 2);
            dirty = true;
        }
        if (!config.isSet("enchanting.enchanter-prices.common")) {
            config.set("enchanting.enchanter-prices.common", 450);
            config.set("enchanting.enchanter-prices.rare", 1350);
            config.set("enchanting.enchanter-prices.legendary", 2700);
            dirty = true;
        }
        if (!config.isSet("enchanting.book-level-weights.level-1")) {
            config.set("enchanting.book-level-weights.level-1", 35);
            config.set("enchanting.book-level-weights.level-2", 50);
            config.set("enchanting.book-level-weights.level-3", 15);
            dirty = true;
        }
        if (!config.isSet("weights.wisdom")) {
            config.set("weights.wisdom", 32);
            dirty = true;
        }

        // Seed proc blocks from combat-balance where present
        dirty |= seedProc("life_leech", ApexEnchant.LIFE_LEECH, 0.025, 0.01, 4000L);
        dirty |= seedProc("plasma", ApexEnchant.PLASMA, 0.02, 0.01, 8000L);
        dirty |= seedProc("poison", ApexEnchant.POISON, 0.06, 0.015, 6000L);
        dirty |= seedProc("wither", ApexEnchant.WITHER, 0.04, 0.01, 6000L);
        dirty |= seedProc("snare", ApexEnchant.SNARE, 0.05, 0.015, 5000L);
        dirty |= seedProc("frost", ApexEnchant.FROST, 0.06, 0.015, 6000L);
        dirty |= seedProc("thunderstrike", ApexEnchant.THUNDERSTRIKE, 0.025, 0.01, 10000L);
        dirty |= seedProc("repulse", ApexEnchant.REPULSE, 0.06, 0.015, 10000L);
        dirty |= seedProc("cripple", ApexEnchant.CRIPPLE, 0.08, 0.03, 4000L);
        dirty |= seedProc("web", ApexEnchant.WEB, 0.05, 0.025, 10000L);
        dirty |= seedProc("explosive", ApexEnchant.EXPLOSIVE, 0.06, 0.02, 3000L);
        dirty |= seedProc("multicatch", ApexEnchant.MULTI_CATCH, 0.12, 0.05, 0L);

        // Pull combat-balance overrides into enchants.yml on first seed
        String root = "combat-balance.";
        dirty |= copyCombatBalanceProc("life_leech", "life-leech", root);
        dirty |= copyCombatBalanceProc("plasma", "plasma", root);
        dirty |= copyCombatBalanceProc("poison", "poison", root);
        dirty |= copyCombatBalanceProc("wither", "wither", root);
        dirty |= copyCombatBalanceProc("snare", "snare", root);
        dirty |= copyCombatBalanceProc("frost", "frost", root);
        dirty |= copyCombatBalanceProc("thunderstrike", "thunderstrike", root);
        dirty |= copyCombatBalanceProc("repulse", "repulse", root);

        if (dirty) {
            saveQuiet();
        }
    }

    /**
     * Stock migrations. Custom /ce editor values are left alone.
     * Seed 2: 12% + 70/24/6 dumped Poison.
     * Seed 3: 35% was still too slow.
     * Seed 4: spawn tables without 15 shelves never reached cost 30 (stuck at ~14%).
     * Seed 5: +50% blank + pity 1 made every click a CE. Pull back to a roll.
     * Seed 6: fishing CEs were eating legendary mystery books. Snare/Frost fill rare holes.
     */
    private boolean migrateTableSeed() {
        int seed = config.getInt("enchanting.table-seed", 1);
        if (seed >= TABLE_SEED) return false;

        if (seed < 2) {
            double chance = config.getDouble("enchanting.ce-on-vanilla-chance", 0.12D);
            if (Math.abs(chance - 0.12D) < 0.0001D) {
                config.set("enchanting.ce-on-vanilla-chance", 0.35D);
                plugin.getConfig().set("enchanting.ce-on-vanilla-chance", 0.35D);
                plugin.saveConfig();
            }
            int common = config.getInt("enchanting.rarity-bias.common", 70);
            int rare = config.getInt("enchanting.rarity-bias.rare", 24);
            int legendary = config.getInt("enchanting.rarity-bias.legendary", 6);
            if (common == 70 && rare == 24 && legendary == 6) {
                config.set("enchanting.rarity-bias.common", 48);
                config.set("enchanting.rarity-bias.rare", 36);
                config.set("enchanting.rarity-bias.legendary", 22);
            }
        }

        if (seed < 3) {
            double chance = config.getDouble("enchanting.ce-on-vanilla-chance", 0.35D);
            if (Math.abs(chance - 0.12D) < 0.0001D || Math.abs(chance - 0.35D) < 0.0001D) {
                config.set("enchanting.ce-on-vanilla-chance", 0.55D);
                plugin.getConfig().set("enchanting.ce-on-vanilla-chance", 0.55D);
                plugin.saveConfig();
            }
            int l1 = config.getInt("enchanting.book-level-weights.level-1", 60);
            int l2 = config.getInt("enchanting.book-level-weights.level-2", 30);
            int l3 = config.getInt("enchanting.book-level-weights.level-3", 10);
            if (l1 == 60 && l2 == 30 && l3 == 10) {
                config.set("enchanting.book-level-weights.level-1", 35);
                config.set("enchanting.book-level-weights.level-2", 50);
                config.set("enchanting.book-level-weights.level-3", 15);
            }
            double pc = config.getDouble("enchanting.enchanter-prices.common", 1200.0D);
            double pr = config.getDouble("enchanting.enchanter-prices.rare", 3500.0D);
            double pl = config.getDouble("enchanting.enchanter-prices.legendary", 10000.0D);
            if (Math.abs(pc - 1200.0D) < 0.01D
                    && Math.abs(pr - 3500.0D) < 0.01D
                    && Math.abs(pl - 10000.0D) < 0.01D) {
                config.set("enchanting.enchanter-prices.common", 450);
                config.set("enchanting.enchanter-prices.rare", 1350);
                config.set("enchanting.enchanter-prices.legendary", 2700);
            }
            if (!config.isSet("enchanting.empty-gear-bonus")) {
                config.set("enchanting.empty-gear-bonus", 0.25D);
            }
            if (!config.isSet("enchanting.pity-misses")) {
                config.set("enchanting.pity-misses", 2);
            }
            if (!config.isSet("enchanting.slot-scale.mid")) {
                config.set("enchanting.slot-scale.mid", 0.88D);
                config.set("enchanting.slot-scale.cheap", 0.70D);
            }
        }

        if (seed < 4) {
            double empty = config.getDouble("enchanting.empty-gear-bonus", 0.25D);
            if (Math.abs(empty - 0.25D) < 0.0001D) {
                config.set("enchanting.empty-gear-bonus", 0.50D);
            }
            int pity = config.getInt("enchanting.pity-misses", 2);
            if (pity == 2) {
                config.set("enchanting.pity-misses", 1);
            }
            double chance = config.getDouble("enchanting.ce-on-vanilla-chance", 0.55D);
            if (Math.abs(chance - 0.12D) < 0.0001D || Math.abs(chance - 0.35D) < 0.0001D) {
                config.set("enchanting.ce-on-vanilla-chance", 0.55D);
                plugin.getConfig().set("enchanting.ce-on-vanilla-chance", 0.55D);
                plugin.saveConfig();
            }
        }

        if (seed < 5) {
            double empty = config.getDouble("enchanting.empty-gear-bonus", 0.20D);
            if (Math.abs(empty - 0.50D) < 0.0001D) {
                config.set("enchanting.empty-gear-bonus", 0.20D);
            }
            int pity = config.getInt("enchanting.pity-misses", 1);
            if (pity == 1) {
                config.set("enchanting.pity-misses", 2);
            }
        }

        if (seed < 6) {
            config.set("weights.multicatch", 18);
            config.set("weights.quickbite", 16);
            config.set("weights.looter", 28);
        }

        config.set("enchanting.table-seed", TABLE_SEED);
        return true;
    }

    private boolean seedProc(String key, ApexEnchant ae, double base, double per, long cd) {
        String path = "procs." + key;
        if (config.isSet(path + ".proc-chance-base")) return false;
        config.set(path + ".proc-chance-base", base);
        config.set(path + ".proc-chance-per-level", per);
        config.set(path + ".cooldown-ms", cd);
        return true;
    }

    private boolean copyCombatBalanceProc(String enchantsKey, String combatKey, String root) {
        String path = "procs." + enchantsKey;
        boolean wrote = false;
        if (plugin.getConfig().isSet(root + combatKey + ".proc-chance-base")
                && !config.isSet(path + ".seeded-from-combat-balance")) {
            config.set(path + ".proc-chance-base",
                    plugin.getConfig().getDouble(root + combatKey + ".proc-chance-base"));
            config.set(path + ".proc-chance-per-level",
                    plugin.getConfig().getDouble(root + combatKey + ".proc-chance-per-level", 0.01));
            config.set(path + ".cooldown-ms",
                    plugin.getConfig().getLong(root + combatKey + ".cooldown-ms", 6000L));
            config.set(path + ".seeded-from-combat-balance", true);
            wrote = true;
        }
        return wrote;
    }

    private void readAll() {
        ceOnVanillaChance = clamp01(config.getDouble("enchanting.ce-on-vanilla-chance", 0.55D));
        emptyGearBonus = clamp01(config.getDouble("enchanting.empty-gear-bonus", 0.20D));
        pityMisses = Math.max(0, config.getInt("enchanting.pity-misses", 2));
        slotScaleMid = clamp01(config.getDouble("enchanting.slot-scale.mid", 0.88D));
        slotScaleCheap = clamp01(config.getDouble("enchanting.slot-scale.cheap", 0.70D));
        rarityBiasCommon = Math.max(0, config.getInt("enchanting.rarity-bias.common", 48));
        rarityBiasRare = Math.max(0, config.getInt("enchanting.rarity-bias.rare", 36));
        rarityBiasLegendary = Math.max(0, config.getInt("enchanting.rarity-bias.legendary", 22));
        combatTypeDivisor = Math.max(1, config.getInt("enchanting.combat-type-divisor", 2));

        priceCommon = Math.max(0.0D, config.getDouble("enchanting.enchanter-prices.common", 450.0D));
        priceRare = Math.max(0.0D, config.getDouble("enchanting.enchanter-prices.rare", 1350.0D));
        priceLegendary = Math.max(0.0D, config.getDouble("enchanting.enchanter-prices.legendary", 2700.0D));

        bookLevel1 = Math.max(0, config.getInt("enchanting.book-level-weights.level-1", 35));
        bookLevel2 = Math.max(0, config.getInt("enchanting.book-level-weights.level-2", 50));
        bookLevel3 = Math.max(0, config.getInt("enchanting.book-level-weights.level-3", 15));

        weightOverlay.clear();
        ConfigurationSection weights = config.getConfigurationSection("weights");
        if (weights != null) {
            for (String key : weights.getKeys(false)) {
                ApexEnchant ae = resolveEnchantKey(key);
                if (ae == null) continue;
                weightOverlay.put(ae, Math.max(0, weights.getInt(key)));
            }
        }

        procs.clear();
        putProc(ApexEnchant.LIFE_LEECH, "life_leech", 0.025, 0.01, 4000L);
        putProc(ApexEnchant.PLASMA, "plasma", 0.02, 0.01, 8000L);
        putProc(ApexEnchant.POISON, "poison", 0.06, 0.015, 6000L);
        putProc(ApexEnchant.WITHER, "wither", 0.04, 0.01, 6000L);
        putProc(ApexEnchant.SNARE, "snare", 0.05, 0.015, 5000L);
        putProc(ApexEnchant.FROST, "frost", 0.06, 0.015, 6000L);
        putProc(ApexEnchant.THUNDERSTRIKE, "thunderstrike", 0.025, 0.01, 10000L);
        putProc(ApexEnchant.REPULSE, "repulse", 0.06, 0.015, 10000L);
        putProc(ApexEnchant.CRIPPLE, "cripple", 0.08, 0.03, 4000L);
        putProc(ApexEnchant.WEB, "web", 0.05, 0.025, 10000L);
        putProc(ApexEnchant.EXPLOSIVE, "explosive", 0.06, 0.02, 3000L);
        putProc(ApexEnchant.MULTI_CATCH, "multicatch", 0.12, 0.05, 0L);
    }

    private void putProc(ApexEnchant ae, String key, double defBase, double defPer, long defCd) {
        String path = "procs." + key;
        procs.put(ae, new ProcSettings(
                config.getDouble(path + ".proc-chance-base", defBase),
                config.getDouble(path + ".proc-chance-per-level", defPer),
                config.getLong(path + ".cooldown-ms", defCd)
        ));
    }

    private static ApexEnchant resolveEnchantKey(String key) {
        if (key == null) return null;
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.name().equalsIgnoreCase(key)
                    || ae.getName().equalsIgnoreCase(key)
                    || ae.getName().replace("-", "_").equalsIgnoreCase(key.replace("-", "_"))) {
                return ae;
            }
        }
        return null;
    }

    public static String configKey(ApexEnchant ae) {
        return ae.getName().replace("-", "_");
    }

    public boolean hasProcSettings(ApexEnchant ae) {
        return procs.containsKey(ae);
    }

    public ProcSettings getProc(ApexEnchant ae) {
        return procs.get(ae);
    }

    /**
     * Roll weight for picking CEs into books / table stamps.
     * Enum weight 0 = retired (never rolls). Overlay 0 = disabled from new rolls.
     */
    public int getRollWeight(ApexEnchant ae) {
        if (ae == null) return 0;
        if (ae.getWeight() <= 0) return 0; // retired
        Integer overlay = weightOverlay.get(ae);
        if (overlay != null) return Math.max(0, overlay);
        return Math.max(0, ae.getWeight());
    }

    public void setRollWeight(ApexEnchant ae, int weight) {
        if (ae == null || ae.getWeight() <= 0) return; // cannot un-retire via editor
        int w = Math.max(0, weight);
        weightOverlay.put(ae, w);
        config.set("weights." + configKey(ae), w);
        saveQuiet();
    }

    public void adjustRollWeight(ApexEnchant ae, int delta) {
        setRollWeight(ae, getRollWeight(ae) + delta);
    }

    public double getCeOnVanillaChance() {
        return ceOnVanillaChance;
    }

    /**
     * Table stamp chance for this displayed enchant cost.
     * 1.8 spawn tables without 15 bookshelves cap around 8, so full rate starts there
     * (not 30). Mid is 4–7; only the weakest 1–3 offers scale to cheap.
     */
    public double getCeOnVanillaChanceForCost(int expCost) {
        if (expCost >= 8) return ceOnVanillaChance;
        if (expCost >= 4) return clamp01(ceOnVanillaChance * slotScaleMid);
        return clamp01(ceOnVanillaChance * slotScaleCheap);
    }

    /** Base slot chance plus empty-gear bonus when armor/weapon has no CE yet. Books do not use this. */
    public double getTableStampChance(int expCost, boolean emptyGear) {
        double chance = getCeOnVanillaChanceForCost(expCost);
        if (emptyGear) chance = clamp01(chance + emptyGearBonus);
        return chance;
    }

    public void setCeOnVanillaChance(double chance) {
        ceOnVanillaChance = clamp01(chance);
        config.set("enchanting.ce-on-vanilla-chance", ceOnVanillaChance);
        // Keep legacy config path in sync for tools that still read it
        plugin.getConfig().set("enchanting.ce-on-vanilla-chance", ceOnVanillaChance);
        plugin.saveConfig();
        saveQuiet();
    }

    public void adjustCeOnVanillaChance(double delta) {
        setCeOnVanillaChance(ceOnVanillaChance + delta);
    }

    public double getEmptyGearBonus() {
        return emptyGearBonus;
    }

    public void setEmptyGearBonus(double bonus) {
        emptyGearBonus = clamp01(bonus);
        config.set("enchanting.empty-gear-bonus", emptyGearBonus);
        saveQuiet();
    }

    public void adjustEmptyGearBonus(double delta) {
        setEmptyGearBonus(emptyGearBonus + delta);
    }

    /** Consecutive table misses before the next stamp is guaranteed. 0 = off. */
    public int getPityMisses() {
        return pityMisses;
    }

    public void setPityMisses(int misses) {
        pityMisses = Math.max(0, Math.min(8, misses));
        config.set("enchanting.pity-misses", pityMisses);
        saveQuiet();
    }

    public void adjustPityMisses(int delta) {
        setPityMisses(pityMisses + delta);
    }

    public int getRarityBias(int tier) {
        if (tier == 3) return rarityBiasLegendary;
        if (tier == 2) return rarityBiasRare;
        return rarityBiasCommon;
    }

    public void setRarityBias(int tier, int value) {
        value = Math.max(0, value);
        if (tier == 3) {
            rarityBiasLegendary = value;
            config.set("enchanting.rarity-bias.legendary", value);
        } else if (tier == 2) {
            rarityBiasRare = value;
            config.set("enchanting.rarity-bias.rare", value);
        } else {
            rarityBiasCommon = value;
            config.set("enchanting.rarity-bias.common", value);
        }
        saveQuiet();
    }

    public void adjustRarityBias(int tier, int delta) {
        setRarityBias(tier, getRarityBias(tier) + delta);
    }

    public int getCombatTypeDivisor() {
        return combatTypeDivisor;
    }

    public void setCombatTypeDivisor(int divisor) {
        combatTypeDivisor = Math.max(1, divisor);
        config.set("enchanting.combat-type-divisor", combatTypeDivisor);
        saveQuiet();
    }

    public void adjustCombatTypeDivisor(int delta) {
        setCombatTypeDivisor(combatTypeDivisor + delta);
    }

    public double getEnchanterPrice(int tier) {
        if (tier == 3) return priceLegendary;
        if (tier == 2) return priceRare;
        return priceCommon;
    }

    public void setEnchanterPrice(int tier, double price) {
        price = Math.max(0.0D, price);
        if (tier == 3) {
            priceLegendary = price;
            config.set("enchanting.enchanter-prices.legendary", price);
        } else if (tier == 2) {
            priceRare = price;
            config.set("enchanting.enchanter-prices.rare", price);
        } else {
            priceCommon = price;
            config.set("enchanting.enchanter-prices.common", price);
        }
        saveQuiet();
    }

    public void adjustEnchanterPrice(int tier, double delta) {
        setEnchanterPrice(tier, getEnchanterPrice(tier) + delta);
    }

    public int getBookLevelWeight(int level) {
        if (level == 3) return bookLevel3;
        if (level == 2) return bookLevel2;
        return bookLevel1;
    }

    public void setBookLevelWeight(int level, int weight) {
        weight = Math.max(0, weight);
        if (level == 3) {
            bookLevel3 = weight;
            config.set("enchanting.book-level-weights.level-3", weight);
        } else if (level == 2) {
            bookLevel2 = weight;
            config.set("enchanting.book-level-weights.level-2", weight);
        } else {
            bookLevel1 = weight;
            config.set("enchanting.book-level-weights.level-1", weight);
        }
        saveQuiet();
    }

    public void adjustBookLevelWeight(int level, int delta) {
        setBookLevelWeight(level, getBookLevelWeight(level) + delta);
    }

    /** Weighted book level 1..maxLevel using configured mix. */
    public int rollBookLevel(int maxLevel) {
        if (maxLevel <= 1) return 1;
        int w1 = bookLevel1;
        int w2 = maxLevel >= 2 ? bookLevel2 : 0;
        int w3 = maxLevel >= 3 ? bookLevel3 : 0;
        int total = w1 + w2 + w3;
        if (total <= 0) return 1;
        int roll = ThreadLocalRandom.current().nextInt(total);
        if (roll < w1) return 1;
        if (roll < w1 + w2) return Math.min(2, maxLevel);
        return Math.min(3, maxLevel);
    }

    public void setProcChanceBase(ApexEnchant ae, double value) {
        ProcSettings p = procs.get(ae);
        if (p == null) return;
        p.chanceBase = Math.max(0.0D, Math.min(1.0D, value));
        config.set("procs." + configKey(ae) + ".proc-chance-base", p.chanceBase);
        saveQuiet();
        pushProcsToCombatListener();
    }

    public void adjustProcChanceBase(ApexEnchant ae, double delta) {
        ProcSettings p = procs.get(ae);
        if (p == null) return;
        setProcChanceBase(ae, p.chanceBase + delta);
    }

    public void setProcChancePerLevel(ApexEnchant ae, double value) {
        ProcSettings p = procs.get(ae);
        if (p == null) return;
        p.chancePerLevel = Math.max(0.0D, Math.min(1.0D, value));
        config.set("procs." + configKey(ae) + ".proc-chance-per-level", p.chancePerLevel);
        saveQuiet();
        pushProcsToCombatListener();
    }

    public void adjustProcChancePerLevel(ApexEnchant ae, double delta) {
        ProcSettings p = procs.get(ae);
        if (p == null) return;
        setProcChancePerLevel(ae, p.chancePerLevel + delta);
    }

    public void setProcCooldownMs(ApexEnchant ae, long ms) {
        ProcSettings p = procs.get(ae);
        if (p == null) return;
        p.cooldownMs = Math.max(0L, ms);
        config.set("procs." + configKey(ae) + ".cooldown-ms", p.cooldownMs);
        saveQuiet();
        pushProcsToCombatListener();
    }

    public void adjustProcCooldownMs(ApexEnchant ae, long delta) {
        ProcSettings p = procs.get(ae);
        if (p == null) return;
        setProcCooldownMs(ae, p.cooldownMs + delta);
    }

    public void pushProcsToCombatListener() {
        if (plugin.getCombatEnchantListener() != null) {
            plugin.getCombatEnchantListener().applyEnchantSettings(this);
        }
    }

    private void saveQuiet() {
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to save enchants.yml", e);
        }
    }

    private static double clamp01(double v) {
        if (v < 0.0D) return 0.0D;
        if (v > 1.0D) return 1.0D;
        return v;
    }
}
