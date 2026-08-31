package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Editable weighted reward table for AFK pool payouts.
 * Always grants exactly one entry when the timer completes (no miss chance).
 * Supports physical items and virtual crate-key grants.
 */
public final class AFKPoolRewardTable {

    private static final String BASE = "afk-pool.reward-table";
    private static final String SEED_PATH = "afk-pool.seed-version";
    /** Bump to reseed live configs (timer + table). */
    private static final int SEED_VERSION = 1;
    public static final int DEFAULT_REWARD_SECONDS = 1800;

    public static final class Entry {
        private int weight;
        private final ItemStack item;
        private final String crateKeyId;
        private final int crateKeyAmount;

        public Entry(int weight, ItemStack item) {
            this.weight = Math.max(1, weight);
            this.item = item;
            this.crateKeyId = null;
            this.crateKeyAmount = 0;
        }

        public Entry(int weight, String crateKeyId, int crateKeyAmount) {
            this.weight = Math.max(1, weight);
            this.item = null;
            this.crateKeyId = crateKeyId == null
                    ? null : crateKeyId.toLowerCase(Locale.ROOT);
            this.crateKeyAmount = Math.max(1, crateKeyAmount);
        }

        public int getWeight() {
            return weight;
        }

        public boolean isCrateKey() {
            return crateKeyId != null && !crateKeyId.isEmpty();
        }

        public String getCrateKeyId() {
            return crateKeyId;
        }

        public int getCrateKeyAmount() {
            return crateKeyAmount;
        }

        /** Physical item clone, or null for crate-key entries. */
        public ItemStack getItem() {
            return item == null ? null : item.clone();
        }

        public ItemStack getDisplayItem(CrateManager crates) {
            if (isCrateKey()) {
                ItemStack key;
                if (crates != null) {
                    Crate crate = crates.getCrate(crateKeyId);
                    if (crate != null && crate.getKeyItem() != null) {
                        key = crate.getKeyItem().clone();
                    } else {
                        key = new ItemStack(Material.TRIPWIRE_HOOK, crateKeyAmount);
                    }
                } else {
                    key = new ItemStack(Material.TRIPWIRE_HOOK, crateKeyAmount);
                }
                key.setAmount(crateKeyAmount);
                return key;
            }
            return item == null ? new ItemStack(Material.AIR) : item.clone();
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

        int version = plugin.getConfig().getInt(SEED_PATH, 0);
        List<Map<?, ?>> raw = plugin.getConfig().getMapList(BASE + ".entries");
        if (raw.isEmpty() || version < SEED_VERSION) {
            plugin.getLogger().info("[AFK Pool] Migrating seed-version " + version
                    + " -> " + SEED_VERSION);
            seedDefaults();
            save();
            return;
        }

        boolean migrated = false;
        for (Map<?, ?> map : raw) {
            Object weightObject = map.get("weight");
            int weight = weightObject instanceof Number ? ((Number) weightObject).intValue() : 1;

            Object crateKeyObject = map.get("crate-key");
            if (crateKeyObject != null && !String.valueOf(crateKeyObject).trim().isEmpty()) {
                String crateId = String.valueOf(crateKeyObject).trim().toLowerCase(Locale.ROOT);
                Object amountObject = map.get("amount");
                int amount = amountObject instanceof Number
                        ? ((Number) amountObject).intValue() : 1;
                if (crates.getCrate(crateId) != null) {
                    entries.add(new Entry(weight, crateId, amount));
                }
                continue;
            }

            String serialized = map.get("item") == null ? "" : String.valueOf(map.get("item"));
            if (serialized.isEmpty()) continue;

            ItemStack item = crates.parseItem(serialized);
            if (item == null || item.getType() == Material.AIR) continue;

            Crate matched = crates.getCrateByKey(item);
            if (matched != null) {
                entries.add(new Entry(weight, matched.getId(), Math.max(1, item.getAmount())));
                migrated = true;
            } else {
                entries.add(new Entry(weight, item));
            }
        }

        if (plugin.getConfig().contains(BASE + ".chance-percent")) {
            plugin.getConfig().set(BASE + ".chance-percent", null);
            migrated = true;
        }
        if (entries.isEmpty()) {
            seedDefaults();
            save();
            return;
        }
        if (migrated) {
            save();
        }
    }

    /**
     * Fight supplies in real stacks as the common hits; pouches / keys / books as the prize
     * layer. Vote and Kill keys stay daily-capped in {@link AFKPoolManager}.
     */
    private void seedDefaults() {
        entries.clear();
        plugin.getConfig().set("afk-pool.reward-seconds", DEFAULT_REWARD_SECONDS);

        ItemManager items = plugin.getItemManager();
        MoneyPouchManager pouches = plugin.getMoneyPouchManager();
        CrateManager crates = plugin.getCrateManager();

        entries.add(new Entry(30, StackableItemUtil.createVanillaStack(Material.ENDER_PEARL, 8)));
        entries.add(new Entry(24, StackableItemUtil.createVanillaStack(Material.GOLDEN_APPLE, 8)));
        entries.add(new Entry(22, StackableItemUtil.createVanillaStack(Material.EXP_BOTTLE, 32)));
        if (items != null) {
            entries.add(new Entry(20, items.createInstantHealthSplash(8)));
        }
        addPouch(pouches, "small", 20);
        if (items != null) {
            entries.add(new Entry(14, items.getCombatWeb(8)));
            entries.add(new Entry(12, items.getMysteryBook("Common")));
        }
        addKey(crates, "vote", 12);
        if (items != null) {
            entries.add(new Entry(10, items.createTitanStimulant()));
            entries.add(new Entry(8, items.getRenameToken()));
        }
        addKey(crates, "kill", 8);
        if (items != null) {
            entries.add(new Entry(6, items.getMysteryBook("Rare")));
            entries.add(new Entry(6, items.getSupplySignal()));
        }
        addPouch(pouches, "medium", 6);
        if (items != null) {
            entries.add(new Entry(2, items.getMysteryBook("Legendary")));
        }
    }

    private void addPouch(MoneyPouchManager pouches, String tier, int weight) {
        if (pouches == null) return;
        ItemStack pouch = pouches.createPouch(tier);
        if (pouch != null && pouch.getType() != Material.AIR) {
            entries.add(new Entry(weight, pouch));
        }
    }

    private void addKey(CrateManager crates, String crateId, int weight) {
        if (crates == null || crates.getCrate(crateId) == null) return;
        entries.add(new Entry(weight, crateId, 1));
    }

    public void save() {
        CrateManager crates = plugin.getCrateManager();
        if (crates == null) return;

        List<Map<String, Object>> serialized = new ArrayList<Map<String, Object>>();
        for (Entry entry : entries) {
            Map<String, Object> value = new LinkedHashMap<String, Object>();
            value.put("weight", entry.getWeight());
            if (entry.isCrateKey()) {
                value.put("crate-key", entry.getCrateKeyId());
                value.put("amount", entry.getCrateKeyAmount());
            } else {
                value.put("item", crates.itemToString(entry.getItem()));
            }
            serialized.add(value);
        }

        plugin.getConfig().set(BASE + ".entries", serialized);
        plugin.getConfig().set(BASE + ".chance-percent", null);
        plugin.getConfig().set(SEED_PATH, SEED_VERSION);
        plugin.saveConfig();
    }

    /** Always picks one weighted entry, or null if the table is empty. */
    public Entry roll() {
        if (entries.isEmpty()) return null;

        int totalWeight = 0;
        for (Entry entry : entries) totalWeight += entry.getWeight();

        int roll = ThreadLocalRandom.current().nextInt(Math.max(1, totalWeight));
        int cumulative = 0;
        for (Entry entry : entries) {
            cumulative += entry.getWeight();
            if (roll < cumulative) return entry;
        }
        return entries.get(0);
    }

    /** Weighted pick among non-key filler items only. */
    public Entry rollFiller() {
        int totalWeight = 0;
        for (Entry entry : entries) {
            if (!entry.isCrateKey()) totalWeight += entry.getWeight();
        }
        if (totalWeight <= 0) return null;

        int roll = ThreadLocalRandom.current().nextInt(totalWeight);
        int cumulative = 0;
        for (Entry entry : entries) {
            if (entry.isCrateKey()) continue;
            cumulative += entry.getWeight();
            if (roll < cumulative) return entry;
        }
        return null;
    }

    /** @deprecated use {@link #roll()} — kept for any leftover callers. */
    public ItemStack maybeRoll() {
        Entry entry = roll();
        if (entry == null || entry.isCrateKey()) return null;
        return entry.getItem();
    }

    public List<Entry> getEntries() {
        return entries;
    }

    public void addEntry(ItemStack item, int weight) {
        if (item == null || item.getType() == Material.AIR) return;
        CrateManager crates = plugin.getCrateManager();
        if (crates != null) {
            Crate matched = crates.getCrateByKey(item);
            if (matched != null) {
                addCrateKey(matched.getId(), Math.max(1, item.getAmount()), weight);
                return;
            }
        }
        entries.add(new Entry(weight, item.clone()));
        save();
    }

    public void addCrateKey(String crateId, int amount, int weight) {
        if (crateId == null || crateId.trim().isEmpty()) return;
        CrateManager crates = plugin.getCrateManager();
        if (crates == null || crates.getCrate(crateId) == null) return;
        entries.add(new Entry(weight, crateId.trim().toLowerCase(Locale.ROOT), amount));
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
