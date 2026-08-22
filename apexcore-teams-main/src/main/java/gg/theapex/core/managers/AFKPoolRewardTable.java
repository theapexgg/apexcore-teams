package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Editable item reward table for AFK pool interval rewards.
 */
public final class AFKPoolRewardTable {

    private static final String BASE = "afk-pool.reward-table";
    private static final double DEFAULT_CHANCE_PERCENT = 100.0D;

    public static final class Entry {
        private int weight;
        private final ItemStack item;

        public Entry(int weight, ItemStack item) {
            this.weight = Math.max(1, weight);
            this.item = item;
        }

        public int getWeight() {
            return weight;
        }

        public ItemStack getItem() {
            return item;
        }

        private void adjustWeight(int delta) {
            weight = Math.max(1, weight + delta);
        }
    }

    private final ApexCore plugin;
    private final List<Entry> entries = new ArrayList<Entry>();

    public AFKPoolRewardTable(ApexCore plugin) {
        this.plugin = plugin;
        load();
    }

    public void load() {
        entries.clear();
        CrateManager crates = plugin.getCrateManager();
        if (crates == null) return;

        for (Map<?, ?> map : plugin.getConfig().getMapList(BASE + ".entries")) {
            Object weightObject = map.get("weight");
            int weight = weightObject instanceof Number ? ((Number) weightObject).intValue() : 1;
            String serialized = map.get("item") == null ? "" : String.valueOf(map.get("item"));
            if (serialized.isEmpty()) continue;

            ItemStack item = crates.parseItem(serialized);
            if (item != null && item.getType() != Material.AIR) {
                entries.add(new Entry(weight, item));
            }
        }
    }

    public void save() {
        CrateManager crates = plugin.getCrateManager();
        if (crates == null) return;

        List<Map<String, Object>> serialized = new ArrayList<Map<String, Object>>();
        for (Entry entry : entries) {
            Map<String, Object> value = new LinkedHashMap<String, Object>();
            value.put("weight", entry.getWeight());
            value.put("item", crates.itemToString(entry.getItem()));
            serialized.add(value);
        }

        plugin.getConfig().set(BASE + ".entries", serialized);
        if (!plugin.getConfig().isSet(BASE + ".chance-percent")) {
            plugin.getConfig().set(BASE + ".chance-percent", DEFAULT_CHANCE_PERCENT);
        }
        plugin.saveConfig();
    }

    public double getChancePercent() {
        return plugin.getConfig().getDouble(
                BASE + ".chance-percent", DEFAULT_CHANCE_PERCENT);
    }

    public void setChancePercent(double percent) {
        plugin.getConfig().set(
                BASE + ".chance-percent", Math.max(0.0D, Math.min(100.0D, percent)));
        plugin.saveConfig();
    }

    public ItemStack maybeRoll() {
        if (entries.isEmpty()) return null;
        if (ThreadLocalRandom.current().nextDouble(100.0D) >= getChancePercent()) {
            return null;
        }

        int totalWeight = 0;
        for (Entry entry : entries) totalWeight += entry.getWeight();

        int roll = ThreadLocalRandom.current().nextInt(Math.max(1, totalWeight));
        int cumulative = 0;
        for (Entry entry : entries) {
            cumulative += entry.getWeight();
            if (roll < cumulative) return entry.getItem().clone();
        }
        return entries.get(0).getItem().clone();
    }

    public List<Entry> getEntries() {
        return entries;
    }

    public void addEntry(ItemStack item, int weight) {
        if (item == null || item.getType() == Material.AIR) return;
        entries.add(new Entry(weight, item.clone()));
        save();
    }

    public void removeEntry(int index) {
        if (index < 0 || index >= entries.size()) return;
        entries.remove(index);
        save();
    }

    public void adjustWeight(int index, int delta) {
        if (index < 0 || index >= entries.size()) return;
        entries.get(index).adjustWeight(delta);
        save();
    }
}