package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.FilterManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Modern 54-slot item pickup filter GUI.
 *
 * Layout:
 *   Row 0  : border (gold corners)
 *   Row 1  : filter toggle + status + presets
 *   Rows 2-4: filterable item grid (21 slots)
 *   Row 5  : border + close button
 */
public class FilterGUI implements Listener {

    public static final String TITLE = ChatColor.DARK_GRAY + "Item Filter";

    // Slots for the 21 filterable items (rows 2-4, cols 1-7)
    private static final int[] ITEM_SLOTS = {
        19, 20, 21, 22, 23, 24, 25,
        28, 29, 30, 31, 32, 33, 34,
        37, 38, 39, 40, 41, 42, 43
    };

    // Each filterable item shown in the grid
    private static final Material[] FILTER_ITEMS = {
        // Weapons / tools
        Material.IRON_SWORD, Material.DIAMOND_SWORD, Material.BOW, Material.FISHING_ROD,
        // Combat consumables
        Material.ARROW, Material.WEB,
        // Food
        Material.COOKED_CHICKEN, Material.COOKED_FISH, Material.CARROT, Material.POTATO,
        Material.GOLDEN_APPLE, Material.BREAD,
        // Junk blocks
        Material.DIRT, Material.GRAVEL, Material.SAND, Material.COBBLESTONE,
        Material.STONE, Material.WOOD,
        // Misc drops
        Material.FEATHER, Material.BONE, Material.STRING
    };

    // Preset definitions: name, description, list of materials to add
    private static final Object[][] PRESETS = {
        {"&c&lNo Debuff Items",  "&7Block cobwebs, rods",
            new Material[]{Material.WEB, Material.FISHING_ROD}},
        {"&6&lNo Junk Blocks",  "&7Block dirt, sand, gravel, stone",
            new Material[]{Material.DIRT, Material.GRAVEL, Material.SAND, Material.COBBLESTONE, Material.STONE}},
        {"&b&lNo Food",         "&7Block all food drops",
            new Material[]{Material.COOKED_CHICKEN, Material.COOKED_FISH, Material.CARROT,
                           Material.POTATO, Material.BREAD}},
        {"&a&lClear All",       "&7Remove all filtered items", null},
    };

    private static final int TOGGLE_SLOT = 10;
    private static final int[] PRESET_SLOTS = {12, 13, 14, 15};

    private final ApexCore plugin;

    public FilterGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ── Open ─────────────────────────────────────────────────────────────────

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(new FilterHolder(), 54, TITLE);
        FilterManager fm = plugin.getFilterManager();
        boolean enabled  = plugin.getPlayerDataManager().getData(player) != null
                && plugin.getPlayerDataManager().getData(player).isFilterEnabled();
        List<String> filtered = fm.getFilterList(player);

        // Borders
        fillBorders(inv);

        // Row 1: dark inner
        for (int i = 9; i < 18; i++) inv.setItem(i, dark());

        // Toggle button (slot 10)
        inv.setItem(TOGGLE_SLOT, buildToggle(enabled));

        // Preset buttons (slots 12-15)
        for (int i = 0; i < PRESETS.length; i++) {
            inv.setItem(PRESET_SLOTS[i], buildPreset(PRESETS[i]));
        }

        // Filterable item grid
        for (int i = 0; i < FILTER_ITEMS.length && i < ITEM_SLOTS.length; i++) {
            Material mat = FILTER_ITEMS[i];
            boolean isFiltered = filtered.contains(mat.name());
            inv.setItem(ITEM_SLOTS[i], buildFilterItem(mat, isFiltered));
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.1f);
    }

    // ── Click handler ────────────────────────────────────────────────────────

    @EventHandler
    public void onFilterClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getInventory() == null || !TITLE.equals(event.getInventory().getTitle())) return;
        if (!(event.getInventory().getHolder() instanceof FilterHolder)) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 54) return;

        FilterManager fm = plugin.getFilterManager();

        // Toggle filter enabled/disabled
        if (slot == TOGGLE_SLOT) {
            fm.toggleFilter(player);
            player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.2f);
            open(player);
            return;
        }

        // Presets
        for (int i = 0; i < PRESET_SLOTS.length; i++) {
            if (slot == PRESET_SLOTS[i]) {
                applyPreset(player, fm, i);
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.5f, 1.4f);
                open(player);
                return;
            }
        }

        // Filterable grid items
        for (int i = 0; i < ITEM_SLOTS.length; i++) {
            if (slot == ITEM_SLOTS[i] && i < FILTER_ITEMS.length) {
                Material mat = FILTER_ITEMS[i];
                List<String> filtered = fm.getFilterList(player);
                if (filtered.contains(mat.name())) {
                    fm.removeItem(player, mat);
                } else {
                    fm.addItem(player, mat);
                }
                player.playSound(player.getLocation(), Sound.CLICK, 0.5f, filtered.contains(mat.name()) ? 0.8f : 1.2f);
                open(player);
                return;
            }
        }
    }

    // ── Preset application ───────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private void applyPreset(Player player, FilterManager fm, int presetIndex) {
        if (presetIndex < 0 || presetIndex >= PRESETS.length) return;
        Object[] preset = PRESETS[presetIndex];
        Material[] mats = (Material[]) preset[2];

        if (mats == null) {
            List<String> current = new ArrayList<>(fm.getFilterList(player));
            for (String name : current) {
                Material m = Material.matchMaterial(name);
                if (m != null) fm.removeItem(player, m);
            }
            player.sendMessage(ChatUtil.color("&6&lFilter &8» &7All filters cleared."));
        } else {
            for (Material m : mats) {
                if (!fm.getFilterList(player).contains(m.name())) {
                    fm.addItem(player, m);
                }
            }
            player.sendMessage(ChatUtil.color("&6&lFilter &8» &7Applied preset: " + ChatUtil.color((String) preset[0])));
        }
    }

    // ── Item builders ────────────────────────────────────────────────────────

    private ItemStack buildToggle(boolean enabled) {
        // 1.8.9: INK_SACK data 10 = lime dye, data 8 = gray dye
        ItemStack item = new ItemStack(Material.INK_SACK, 1, enabled ? (short) 10 : (short) 8);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(enabled ? "&a&lFILTER &7— &aEnabled" : "&c&lFILTER &7— &cDisabled"));
        meta.setLore(Arrays.asList(
            ChatUtil.color(""),
            ChatUtil.color(enabled ? "&7Pickup filter is &aactive&7." : "&7Pickup filter is &cinactive&7."),
            ChatUtil.color(""),
            ChatUtil.color("&eClick to toggle.")
        ));
        if (enabled) meta.addEnchant(Enchantment.DURABILITY, 1, true);
        item.setItemMeta(meta);
        return item;
    }

    @SuppressWarnings("unchecked")
    private ItemStack buildPreset(Object[] preset) {
        Material[] mats = (Material[]) preset[2];
        ItemStack item = new ItemStack(mats == null ? Material.BARRIER : Material.CHEST);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color((String) preset[0]));
        meta.setLore(Arrays.asList(
            ChatUtil.color(""),
            ChatUtil.color((String) preset[1]),
            ChatUtil.color(""),
            ChatUtil.color("&eClick to apply.")
        ));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildFilterItem(Material mat, boolean filtered) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        String name = mat.name().replace('_', ' ');
        name = Character.toUpperCase(name.charAt(0)) + name.substring(1).toLowerCase();
        meta.setDisplayName(ChatUtil.color(filtered ? "&c" + name : "&f" + name));

        List<String> lore = new ArrayList<>();
        lore.add("");
        if (filtered) {
            lore.add(ChatUtil.color("&c✗ &7Currently &cfiltered &7(won't pick up)."));
            lore.add(ChatUtil.color("&7Click to &aunfilter&7."));
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
        } else {
            lore.add(ChatUtil.color("&a✔ &7Currently &apickable&7."));
            lore.add(ChatUtil.color("&7Click to &cfilter&7."));
        }
        lore.add("");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ── Border helpers ───────────────────────────────────────────────────────

    private void fillBorders(Inventory inv) {
        ItemStack border = pane((short) 7,  " ");
        ItemStack accent = pane((short) 4,  " ");
        ItemStack dkPane = pane((short) 15, " ");

        // Top row
        for (int i = 0; i < 9; i++) inv.setItem(i, (i == 0 || i == 8) ? accent : border);
        // Bottom row
        for (int i = 45; i < 54; i++) inv.setItem(i, (i == 45 || i == 53) ? accent : border);
        // Side columns rows 1-4
        for (int row = 1; row <= 4; row++) {
            inv.setItem(row * 9,     border);
            inv.setItem(row * 9 + 8, border);
            for (int col = 1; col <= 7; col++) inv.setItem(row * 9 + col, dkPane);
        }
    }

    private ItemStack dark() { return pane((short) 15, " "); }

    private ItemStack pane(short data, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);
        return item;
    }

    // ── Holder ───────────────────────────────────────────────────────────────

    public static class FilterHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
}
