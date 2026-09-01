package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Editable rare fishing loot table (config.yml {@code fishing.rare-loot}).
 * A low per-catch chance replaces the normal catch with one weighted pull
 * from this table. Edited in-game via {@link gg.theapex.core.gui.FishingLootAdminGUI}
 * ({@code /fishing loot}).
 */
public class FishingRareLootTable {

    private static final String BASE = "fishing.rare-loot";
    private static final double DEFAULT_CHANCE_PERCENT = 0.8;
    /** Bump to reseed live configs. P3 worn armor matches the mix floor. */
    private static final int SEED_VERSION = 4;

    public static final class Entry {
        private int weight;
        private final ItemStack item;

        public Entry(int weight, ItemStack item) {
            this.weight = Math.max(1, weight);
            this.item = item;
        }

        public int getWeight()      { return weight; }
        public ItemStack getItem()  { return item; }
        void adjustWeight(int delta) { weight = Math.max(1, weight + delta); }
    }

    private final ApexCore plugin;
    private final List<Entry> entries = new ArrayList<>();

    public FishingRareLootTable(ApexCore plugin) {
        this.plugin = plugin;
        load();
    }

    // ── Persistence ──────────────────────────────────────────────────────────

    public void load() {
        entries.clear();
        int version = plugin.getConfig().getInt(BASE + ".seed-version", 0);
        List<Map<?, ?>> raw = plugin.getConfig().getMapList(BASE + ".entries");
        if (raw.isEmpty() || version < SEED_VERSION) {
            seedDefaults();
            save();
            return;
        }
        CrateManager crates = plugin.getCrateManager();
        for (Map<?, ?> map : raw) {
            int weight = map.containsKey("weight") ? ((Number) map.get("weight")).intValue() : 1;
            String itemStr = map.containsKey("item") ? String.valueOf(map.get("item")) : "";
            if (itemStr.isEmpty() || crates == null) continue;
            ItemStack item = crates.parseItem(itemStr);
            if (item != null && item.getType() != Material.AIR) {
                entries.add(new Entry(weight, item));
            }
        }
        if (entries.isEmpty()) {
            seedDefaults();
            save();
        }
    }

    public void save() {
        CrateManager crates = plugin.getCrateManager();
        if (crates == null) return;
        List<Map<String, Object>> raw = new ArrayList<>();
        for (Entry entry : entries) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("weight", entry.getWeight());
            map.put("item", crates.itemToString(entry.getItem()));
            raw.add(map);
        }
        plugin.getConfig().set(BASE + ".entries", raw);
        plugin.getConfig().set(BASE + ".seed-version", SEED_VERSION);
        if (!plugin.getConfig().isSet(BASE + ".chance-percent")) {
            plugin.getConfig().set(BASE + ".chance-percent", DEFAULT_CHANCE_PERCENT);
        }
        plugin.saveConfig();
    }

    /**
     * Rare pulls sit on the mix floor (Prot III worn), not P4 printers.
     */
    private void seedDefaults() {
        entries.clear();
        plugin.getConfig().set(BASE + ".chance-percent", DEFAULT_CHANCE_PERCENT);
        entries.add(new Entry(22, new ItemStack(Material.DIAMOND, 3)));
        entries.add(new Entry(16, new ItemStack(Material.GOLDEN_APPLE, 4)));
        entries.add(new Entry(16, damaged(enchantedArmor(Material.DIAMOND_CHESTPLATE, 3, 3), 0.55)));
        entries.add(new Entry(12, damaged(enchantedArmor(Material.DIAMOND_LEGGINGS, 3, 3), 0.55)));
        entries.add(new Entry(10, damaged(enchanted(Material.DIAMOND_SWORD,
                Enchantment.DAMAGE_ALL, 2), 0.55)));
        entries.add(new Entry(8, damaged(enchanted(Material.DIAMOND_AXE,
                Enchantment.DAMAGE_ALL, 2), 0.5)));
        entries.add(new Entry(8, damaged(enchanted(Material.BOW,
                Enchantment.ARROW_KNOCKBACK, 1), 0.5)));
        entries.add(new Entry(8, damaged(enchanted(Material.DIAMOND_BOOTS,
                Enchantment.DEPTH_STRIDER, 2), 0.5)));
    }

    private static ItemStack enchantedArmor(Material mat, int prot, int unb) {
        ItemStack item = new ItemStack(mat);
        item.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, prot);
        item.addUnsafeEnchantment(Enchantment.DURABILITY, unb);
        return item;
    }

    private static ItemStack enchanted(Material mat, Enchantment ench, int level) {
        ItemStack item = new ItemStack(mat);
        item.addUnsafeEnchantment(ench, level);
        return item;
    }

    /** @param usedFraction fraction of max durability already consumed (0..1). */
    private static ItemStack damaged(ItemStack item, double usedFraction) {
        short max = item.getType().getMaxDurability();
        if (max > 0) {
            item.setDurability((short) Math.min(max - 1, Math.round(max * usedFraction)));
        }
        return item;
    }

    // ── Rolling ──────────────────────────────────────────────────────────────

    public double getChancePercent() {
        return plugin.getConfig().getDouble(BASE + ".chance-percent", DEFAULT_CHANCE_PERCENT);
    }

    public void setChancePercent(double percent) {
        plugin.getConfig().set(BASE + ".chance-percent", Math.max(0.0, Math.min(100.0, percent)));
        plugin.saveConfig();
    }

    /** Rolls the chance gate; returns a cloned rare pull or null (normal loot). */
    public ItemStack maybeRoll() {
        if (entries.isEmpty()) return null;
        if (ThreadLocalRandom.current().nextDouble(100.0) >= getChancePercent()) return null;
        return rollWeighted();
    }

    private ItemStack rollWeighted() {
        int total = 0;
        for (Entry entry : entries) total += entry.getWeight();
        int pick = ThreadLocalRandom.current().nextInt(Math.max(1, total));
        int cumulative = 0;
        for (Entry entry : entries) {
            cumulative += entry.getWeight();
            if (pick < cumulative) return entry.getItem().clone();
        }
        return entries.get(0).getItem().clone();
    }

    // ── Editor API ───────────────────────────────────────────────────────────

    public List<Entry> getEntries() {
        return entries;
    }

    public void addEntry(ItemStack item, int weight) {
        if (item == null || item.getType() == Material.AIR) return;
        entries.add(new Entry(weight, item.clone()));
        save();
    }

    public void removeEntry(int index) {
        if (index >= 0 && index < entries.size()) {
            entries.remove(index);
            save();
        }
    }

    public void adjustWeight(int index, int delta) {
        if (index >= 0 && index < entries.size()) {
            entries.get(index).adjustWeight(delta);
            save();
        }
    }
}
