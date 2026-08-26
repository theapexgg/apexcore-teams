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
 * Live locked-airdrop loot ({@code locked-airdrop.loot} in config.yml).
 * {@code /airdrop edit} writes this table; drops roll it first.
 * Empty table falls back to envoy jackpot fill.
 */
public final class LockedAirdropLootTable {

    private static final String BASE = "locked-airdrop.loot";
    private static final int DEFAULT_ROLLS = 8;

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

        void adjustWeight(int delta) {
            weight = Math.max(1, weight + delta);
        }
    }

    private final ApexCore plugin;
    private final List<Entry> entries = new ArrayList<Entry>();

    public LockedAirdropLootTable(ApexCore plugin) {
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
        if (!plugin.getConfig().isSet(BASE + ".rolls")) {
            plugin.getConfig().set(BASE + ".rolls", DEFAULT_ROLLS);
        }
        plugin.saveConfig();
    }

    public int getRolls() {
        return Math.max(1, plugin.getConfig().getInt(BASE + ".rolls", DEFAULT_ROLLS));
    }

    public void setRolls(int rolls) {
        plugin.getConfig().set(BASE + ".rolls", Math.max(1, Math.min(27, rolls)));
        plugin.saveConfig();
    }

    public boolean hasEntries() {
        return !entries.isEmpty();
    }

    /** Weighted pulls for one airdrop fill. */
    public List<ItemStack> rollLoot() {
        List<ItemStack> loot = new ArrayList<ItemStack>();
        if (entries.isEmpty()) return loot;

        int rolls = getRolls();
        for (int i = 0; i < rolls; i++) {
            ItemStack rolled = rollWeighted();
            if (rolled != null) loot.add(rolled);
        }
        return loot;
    }

    private ItemStack rollWeighted() {
        int total = 0;
        for (Entry entry : entries) total += entry.getWeight();
        if (total <= 0) return null;

        int pick = ThreadLocalRandom.current().nextInt(total);
        int cumulative = 0;
        for (Entry entry : entries) {
            cumulative += entry.getWeight();
            if (pick < cumulative) return entry.getItem().clone();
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
