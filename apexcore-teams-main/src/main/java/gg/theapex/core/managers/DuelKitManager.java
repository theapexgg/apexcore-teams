package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.DuelKit;
import gg.theapex.core.duels.StoredDuelKit;
import gg.theapex.core.utils.BukkitSerialization;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public class DuelKitManager {

    public static final String OWN_ITEMS_ID = "own_items";
    public static final String DEFAULT_TOURNAMENT_KIT = "gapple";

    private static final Pattern KIT_ID_PATTERN = Pattern.compile("[a-z0-9_]+");

    private final ApexCore plugin;

    /** Custom kit metadata loaded from config (id -> displayName, icon, description). */
    private final Map<String, CustomMeta> customMeta = new LinkedHashMap<>();

    public DuelKitManager(ApexCore plugin) {
        this.plugin = plugin;
        load();
    }

    public void load() {
        customMeta.clear();
        ConfigurationSection custom = plugin.getConfig().getConfigurationSection("duel-kits.custom");
        if (custom == null) return;
        for (String id : custom.getKeys(false)) {
            String path = "duel-kits.custom." + id;
            String displayName = plugin.getConfig().getString(path + ".display-name", id);
            String iconName = plugin.getConfig().getString(path + ".icon", "CHEST");
            Material icon = Material.matchMaterial(iconName);
            if (icon == null) icon = Material.CHEST;
            String description = plugin.getConfig().getString(path + ".description", "");
            customMeta.put(normalizeId(id), new CustomMeta(displayName, icon, description));
        }
    }

    // ── Resolution ────────────────────────────────────────────────────────────

    public StoredDuelKit resolve(String kitId) {
        String id = normalizeId(kitId);
        if (isOwnItems(id)) {
            DuelKit k = DuelKit.OWN_ITEMS;
            return new StoredDuelKit(id, k.getDisplayName(), k.getIcon(), k.getDescription(),
                    null, null, false, false);
        }

        DuelKit builtin = enumFromId(id);
        if (builtin != null) {
            ItemStack[] armor = loadStoredArmor("duel-kits.overrides." + id + ".armor");
            ItemStack[] contents = loadStoredContents("duel-kits.overrides." + id + ".contents");
            boolean hasOverride = armor != null || contents != null;
            if (armor == null) armor = cloneItems(builtin.getArmor());
            if (contents == null) contents = cloneItems(builtin.getContents());
            return new StoredDuelKit(id, builtin.getDisplayName(), builtin.getIcon(),
                    builtin.getDescription(), armor, contents, false, hasOverride);
        }

        CustomMeta meta = customMeta.get(id);
        if (meta != null) {
            ItemStack[] armor = loadStoredArmor("duel-kits.custom." + id + ".armor");
            ItemStack[] contents = loadStoredContents("duel-kits.custom." + id + ".contents");
            if (armor == null) armor = new ItemStack[4];
            if (contents == null) contents = new ItemStack[36];
            return new StoredDuelKit(id, meta.displayName, meta.icon, meta.description,
                    armor, contents, true, true);
        }

        return resolve(DEFAULT_TOURNAMENT_KIT);
    }

    public void applyTo(Player player, String kitId) {
        if (player == null || isOwnItems(kitId)) return;
        StoredDuelKit kit = resolve(kitId);
        player.getInventory().clear();
        ItemStack[] armor = kit.getArmor();
        if (armor != null) {
            player.getInventory().setArmorContents(normalizeArmor(armor));
        }
        ItemStack[] contents = kit.getContents();
        if (contents != null) {
            player.getInventory().setContents(normalizeContents(contents));
        }
        player.updateInventory();
    }

    // ── Lists ─────────────────────────────────────────────────────────────────

    public List<String> getTournamentKitIds() {
        List<String> ids = new ArrayList<>();
        for (DuelKit k : DuelKit.values()) {
            if (k != DuelKit.OWN_ITEMS) ids.add(k.name().toLowerCase(Locale.ROOT));
        }
        ids.addAll(customMeta.keySet());
        return ids;
    }

    public List<String> getSelectableKitIds() {
        return new ArrayList<>(getTournamentKitIds());
    }

    public List<String> getEditableKitIds() {
        return getTournamentKitIds();
    }

    // ── Validation ────────────────────────────────────────────────────────────

    public boolean isOwnItems(String kitId) {
        return OWN_ITEMS_ID.equalsIgnoreCase(normalizeId(kitId));
    }

    public boolean isValidKit(String kitId) {
        String id = normalizeId(kitId);
        if (isOwnItems(id)) return true;
        return enumFromId(id) != null || customMeta.containsKey(id);
    }

    /** Valid kit for player duels (excludes own items). */
    public boolean isValidDuelKit(String kitId) {
        String id = normalizeId(kitId);
        if (isOwnItems(id)) return false;
        return enumFromId(id) != null || customMeta.containsKey(id);
    }

    /** Maps own_items, null, or invalid ids to the default tournament kit. */
    public String normalizeDuelKitId(String kitId) {
        if (isValidDuelKit(kitId)) return normalizeId(kitId);
        return DEFAULT_TOURNAMENT_KIT;
    }

    public boolean isValidTournamentKit(String kitId) {
        return resolveTournamentKitId(kitId, null) != null;
    }

    /**
     * @return resolved kit id, or null if not a tournament kit
     */
    public String resolveTournamentKitId(String kitName) {
        return resolveTournamentKitId(kitName, DEFAULT_TOURNAMENT_KIT);
    }

    private String resolveTournamentKitId(String kitName, String fallback) {
        if (kitName == null || kitName.trim().isEmpty()) {
            return fallback;
        }
        String id = normalizeId(kitName);
        if ("apex".equals(id) || "gkit".equals(id) || "apexgkit".equals(id) || "apex_g_kit".equals(id)) {
            id = "apex_gkit";
        }
        if (!isOwnItems(id) && (enumFromId(id) != null || customMeta.containsKey(id))) {
            return id;
        }
        for (String tid : getTournamentKitIds()) {
            if (resolve(tid).getDisplayName().equalsIgnoreCase(kitName.trim())) {
                return tid;
            }
        }
        return fallback;
    }

    public String getDisplayName(String kitId) {
        return resolve(kitId).getDisplayName();
    }

    public boolean isCustom(String kitId) {
        return customMeta.containsKey(normalizeId(kitId));
    }

    public boolean hasOverride(String kitId) {
        String id = normalizeId(kitId);
        if (isCustom(id)) return true;
        if (enumFromId(id) == null) return false;
        String base = "duel-kits.overrides." + id;
        return plugin.getConfig().contains(base + ".armor")
                || plugin.getConfig().contains(base + ".contents");
    }

    public boolean isValidNewKitId(String raw) {
        String id = normalizeId(raw);
        if (id.isEmpty() || !KIT_ID_PATTERN.matcher(id).matches()) return false;
        if (isOwnItems(id)) return false;
        if (enumFromId(id) != null) return false;
        return !customMeta.containsKey(id);
    }

    // ── Persistence ───────────────────────────────────────────────────────────

    public void saveLoadout(String kitId, ItemStack[] contents, ItemStack[] armor) {
        String id = normalizeId(kitId);
        if (isCustom(id)) {
            String base = "duel-kits.custom." + id;
            plugin.getConfig().set(base + ".contents", BukkitSerialization.toBase64(normalizeContents(contents)));
            plugin.getConfig().set(base + ".armor", BukkitSerialization.toBase64(normalizeArmor(armor)));
        } else if (enumFromId(id) != null) {
            String base = "duel-kits.overrides." + id;
            plugin.getConfig().set(base + ".contents", BukkitSerialization.toBase64(normalizeContents(contents)));
            plugin.getConfig().set(base + ".armor", BukkitSerialization.toBase64(normalizeArmor(armor)));
        } else {
            return;
        }
        plugin.saveConfig();
        load();
    }

    public void createCustomKit(String kitId, String displayName, ItemStack[] contents, ItemStack[] armor) {
        String id = normalizeId(kitId);
        String base = "duel-kits.custom." + id;
        plugin.getConfig().set(base + ".display-name", displayName);
        plugin.getConfig().set(base + ".icon", Material.DIAMOND_SWORD.name());
        plugin.getConfig().set(base + ".description", "Custom kit");
        plugin.getConfig().set(base + ".contents", BukkitSerialization.toBase64(normalizeContents(contents)));
        plugin.getConfig().set(base + ".armor", BukkitSerialization.toBase64(normalizeArmor(armor)));
        plugin.saveConfig();
        load();
    }

    public void deleteCustomKit(String kitId) {
        String id = normalizeId(kitId);
        if (!isCustom(id)) return;
        plugin.getConfig().set("duel-kits.custom." + id, null);
        plugin.saveConfig();
        load();
    }

    public void resetOverride(String kitId) {
        String id = normalizeId(kitId);
        if (isCustom(id)) return;
        plugin.getConfig().set("duel-kits.overrides." + id, null);
        plugin.saveConfig();
        load();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    public static DuelKit enumFromId(String id) {
        if (id == null) return null;
        String normalized = id.toUpperCase(Locale.ROOT).replace('-', '_');
        try {
            return DuelKit.valueOf(normalized);
        } catch (IllegalArgumentException e) {
            for (DuelKit k : DuelKit.values()) {
                if (k.getDisplayName().equalsIgnoreCase(id)) return k;
            }
            return null;
        }
    }

    public static String normalizeId(String raw) {
        if (raw == null) return "";
        return raw.trim().toLowerCase(Locale.ROOT).replace('-', '_');
    }

    private ItemStack[] loadStoredArmor(String path) {
        String data = plugin.getConfig().getString(path);
        if (data == null || data.isEmpty()) return null;
        ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(data);
        if (items == null || items.length == 0) return null;
        return normalizeArmor(items);
    }

    private ItemStack[] loadStoredContents(String path) {
        String data = plugin.getConfig().getString(path);
        if (data == null || data.isEmpty()) return null;
        ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(data);
        if (items == null || items.length == 0) return null;
        return normalizeContents(items);
    }

    public static ItemStack[] normalizeArmor(ItemStack[] src) {
        ItemStack[] armor = new ItemStack[4];
        if (src != null) {
            for (int i = 0; i < Math.min(4, src.length); i++) {
                armor[i] = src[i] == null ? null : src[i].clone();
            }
        }
        return armor;
    }

    public static ItemStack[] normalizeContents(ItemStack[] src) {
        ItemStack[] contents = new ItemStack[36];
        if (src != null) {
            for (int i = 0; i < Math.min(36, src.length); i++) {
                contents[i] = src[i] == null ? null : src[i].clone();
            }
        }
        return contents;
    }

    public static ItemStack[] extractLoadoutFromEditor(org.bukkit.inventory.Inventory inv) {
        ItemStack[] contents = new ItemStack[36];
        ItemStack[] armor = new ItemStack[4];
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            contents[i] = item == null ? null : item.clone();
        }
        for (int i = 0; i < 4; i++) {
            ItemStack item = inv.getItem(36 + i);
            armor[i] = item == null ? null : item.clone();
        }
        return contents;
    }

    public ItemStack[] extractArmorFromEditor(org.bukkit.inventory.Inventory inv) {
        ItemStack[] armor = new ItemStack[4];
        for (int i = 0; i < 4; i++) {
            ItemStack item = inv.getItem(36 + i);
            armor[i] = item == null ? null : item.clone();
        }
        return armor;
    }

    private static ItemStack[] cloneItems(ItemStack[] src) {
        if (src == null) return null;
        ItemStack[] copy = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) {
            copy[i] = src[i] == null ? null : src[i].clone();
        }
        return copy;
    }

    private static final class CustomMeta {
        final String displayName;
        final Material icon;
        final String description;

        CustomMeta(String displayName, Material icon, String description) {
            this.displayName = displayName;
            this.icon = icon;
            this.description = description;
        }
    }
}
