package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.utils.ItemSinkUtil;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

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
    private static final String SEED_PATH = "locked-airdrop.loot-seed";
    /** Bump to rewrite live /airdrop edit tables from kit-era defaults. */
    private static final int SEED_VERSION = 2;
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
        int version = plugin.getConfig().getInt(SEED_PATH, 0);
        List<Map<?, ?>> raw = plugin.getConfig().getMapList(BASE + ".entries");
        if (raw.isEmpty() || version < SEED_VERSION) {
            seedDefaults();
            save();
            return;
        }

        CrateManager crates = plugin.getCrateManager();
        if (crates == null) return;

        for (Map<?, ?> map : raw) {
            Object weightObject = map.get("weight");
            int weight = weightObject instanceof Number ? ((Number) weightObject).intValue() : 1;
            String serialized = map.get("item") == null ? "" : String.valueOf(map.get("item"));
            if (serialized.isEmpty()) continue;

            ItemStack item = crates.parseItem(serialized);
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
        plugin.getConfig().set(SEED_PATH, SEED_VERSION);
        plugin.saveConfig();
    }

    private void seedDefaults() {
        entries.clear();
        plugin.getConfig().set(BASE + ".rolls", DEFAULT_ROLLS);
        ItemManager items = plugin.getItemManager();
        if (items == null) return;

        entries.add(new Entry(18, items.createP4U3Armor(Material.DIAMOND_CHESTPLATE)));
        entries.add(new Entry(18, items.createP4U3Armor(Material.DIAMOND_LEGGINGS)));
        entries.add(new Entry(12, items.createP4U3Armor(Material.DIAMOND_HELMET)));
        entries.add(new Entry(12, items.createP4U3Armor(Material.DIAMOND_BOOTS)));
        entries.add(new Entry(10, jackpotBlade()));
        entries.add(new Entry(4, new ItemStack(Material.GOLDEN_APPLE, 4)));
        entries.add(new Entry(4, new ItemStack(Material.ENDER_PEARL, 4)));
        entries.add(new Entry(3, items.createStrengthIPotion8Min()));
        entries.add(new Entry(3, items.createInstantHealthSplash(1)));
        entries.add(new Entry(3, items.getCombatWeb(2)));
        addKey("vote", 3);
        addKey("kill", 2);
        entries.add(new Entry(3, items.getMysteryBook("Legendary")));
        entries.add(new Entry(4, items.getSupplySignal()));
    }

    private ItemStack jackpotBlade() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 5);
        sword.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, 2);
        sword.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        ItemMeta meta = sword.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&bSupply Blade"));
            sword.setItemMeta(meta);
        }
        return ItemSinkUtil.applyUnrepairableTag(sword);
    }

    private void addKey(String crateId, int weight) {
        CrateManager crates = plugin.getCrateManager();
        if (crates == null) return;
        Crate crate = crates.getCrate(crateId);
        if (crate == null || crate.getKeyItem() == null) return;
        ItemStack key = crate.getKeyItem().clone();
        key.setAmount(1);
        entries.add(new Entry(weight, key));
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
