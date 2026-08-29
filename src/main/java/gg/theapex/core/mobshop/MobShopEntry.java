package gg.theapex.core.mobshop;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MobShopEntry {

    private String name;
    private int cost;
    private String description;
    private ItemStack reward;
    private String crateKeyId;
    private int crateKeyAmount;

    public MobShopEntry(String name, int cost, String description, ItemStack reward) {
        this(name, cost, description, reward, null, 0);
    }

    public MobShopEntry(String name, int cost, String description, ItemStack reward,
                        String crateKeyId, int crateKeyAmount) {
        this.name = name;
        this.cost = Math.max(0, cost);
        this.description = description == null ? "" : description;
        this.reward = reward == null ? new ItemStack(Material.STONE) : reward.clone();
        this.crateKeyId = crateKeyId;
        this.crateKeyAmount = Math.max(0, crateKeyAmount);
    }

    public String getName() { return name; }
    public int getCost() { return cost; }
    public String getDescription() { return description; }
    public ItemStack getReward() { return reward.clone(); }
    public String getCrateKeyId() { return crateKeyId; }
    public int getCrateKeyAmount() { return crateKeyAmount; }
    public boolean isCrateKey() { return crateKeyId != null && !crateKeyId.isEmpty(); }

    public void setName(String name) {
        if (name != null && !name.trim().isEmpty()) this.name = name.trim();
    }

    public void setCost(int cost) {
        this.cost = Math.max(0, cost);
    }

    public void setDescription(String description) {
        this.description = description == null ? "" : description;
    }

    public void setReward(ItemStack reward) {
        if (reward != null) this.reward = reward.clone();
    }

    public ItemStack asDisplayItem() {
        ItemStack display = reward.clone();
        ItemMeta meta = display.getItemMeta();
        if (meta == null) return display;

        String baseName = meta.hasDisplayName()
                ? meta.getDisplayName()
                : ChatColor.GOLD + "" + ChatColor.BOLD + name;
        meta.setDisplayName(baseName);

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------");
        if (description != null && !description.isEmpty()) {
            lore.add(ChatColor.GRAY + description);
            lore.add("");
        }
        lore.add(ChatColor.GRAY + "Price " + ChatColor.GOLD + cost + ChatColor.YELLOW + " MobCoins");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------");
        lore.add(ChatColor.GREEN + "" + ChatColor.BOLD + "» " + ChatColor.WHITE + "Click to buy");

        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    public ItemStack asAdminDisplayItem(int index, String tabLabel) {
        ItemStack display = asDisplayItem();
        ItemMeta meta = display.getItemMeta();
        if (meta == null) return display;

        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add("");
        lore.add(ChatColor.DARK_GRAY + "Tab: " + ChatColor.WHITE + tabLabel);
        lore.add(ChatColor.DARK_GRAY + "Slot: " + ChatColor.WHITE + "#" + (index + 1));
        lore.add("");
        lore.add(ChatColor.YELLOW + "Click " + ChatColor.WHITE + "edit price");
        lore.add(ChatColor.RED + "Shift-click " + ChatColor.WHITE + "remove");
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    public static MobShopEntry fromSection(ConfigurationSection section, ApexCore plugin) {
        if (section == null) return null;

        String name = section.getString("name", "Shop Item");
        int cost = section.getInt("cost", 0);
        String description = section.getString("description", "");

        String crateKey = section.getString("crate-key");
        if (crateKey != null && !crateKey.trim().isEmpty()) {
            int keyAmount = Math.max(1, section.getInt("key-amount", 1));
            ItemStack display = resolveCrateKeyDisplay(plugin, crateKey.trim(), keyAmount);
            return new MobShopEntry(name, cost, description, display, crateKey.trim(), keyAmount);
        }

        ItemStack reward = resolveItem(section, plugin);
        if (reward == null) return null;
        return new MobShopEntry(name, cost, description, reward);
    }

    public void writeToSection(ConfigurationSection section) {
        section.set("name", name);
        section.set("cost", cost);
        if (description != null && !description.isEmpty()) {
            section.set("description", description);
        } else {
            section.set("description", null);
        }

        if (isCrateKey()) {
            section.set("crate-key", crateKeyId);
            section.set("key-amount", crateKeyAmount);
            section.set("item-base64", null);
        } else {
            section.set("crate-key", null);
            section.set("key-amount", null);
            section.set("item-base64", BukkitSerialization.toBase64(new ItemStack[]{reward}));
        }
    }

    private static ItemStack resolveCrateKeyDisplay(ApexCore plugin, String crateId, int amount) {
        if (plugin.getCrateManager() != null) {
            Crate crate = plugin.getCrateManager().getCrate(crateId);
            if (crate != null) {
                ItemStack key = crate.getKeyItem().clone();
                key.setAmount(Math.max(1, amount));
                return key;
            }
        }
        ItemStack fallback = new ItemStack(Material.TRIPWIRE_HOOK, Math.max(1, amount));
        ItemMeta meta = fallback.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6" + crateId + " Key"));
        fallback.setItemMeta(meta);
        return fallback;
    }

    private static ItemStack resolveItem(ConfigurationSection section, ApexCore plugin) {
        ItemStack resolved = null;
        String base64 = section.getString("item-base64");
        if (base64 != null && !base64.trim().isEmpty()) {
            ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(base64);
            if (items.length > 0 && items[0] != null && items[0].getType() != Material.AIR) {
                resolved = items[0];
            }
        }

        if (resolved == null) {
            ConfigurationSection itemSec = section.getConfigurationSection("item");
            if (itemSec != null) {
                String matName = itemSec.getString("material");
                if (matName != null) {
                    Material mat = Material.matchMaterial(matName.trim().toUpperCase());
                    if (mat != null) {
                        int amount = Math.max(1, itemSec.getInt("amount", 1));
                        short data = (short) itemSec.getInt("data", 0);
                        resolved = new ItemStack(mat, amount, data);
                    }
                }
            }
        }

        if (resolved != null && plugin != null) {
            if (plugin.getPetManager() != null) {
                ItemStack refreshedPet = plugin.getPetManager().refreshPetStack(resolved);
                if (refreshedPet != null) resolved = refreshedPet;
            }
            if (plugin.getItemManager() != null) {
                return plugin.getItemManager().restyleLegendaryGear(resolved);
            }
        }
        return resolved;
    }

    /** Legacy map support when migrating from map-list saves. */
    @SuppressWarnings("unchecked")
    public static MobShopEntry fromMap(Map<?, ?> map, ApexCore plugin) {
        if (map == null) return null;
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (e.getKey() != null) copy.put(String.valueOf(e.getKey()), e.getValue());
        }
        org.bukkit.configuration.file.YamlConfiguration tmp = new org.bukkit.configuration.file.YamlConfiguration();
        for (Map.Entry<String, Object> e : copy.entrySet()) {
            tmp.set("entry." + e.getKey(), e.getValue());
        }
        return fromSection(tmp.getConfigurationSection("entry"), plugin);
    }
}
