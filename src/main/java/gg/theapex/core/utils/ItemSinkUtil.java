package gg.theapex.core.utils;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Economy item sinks:
 * - "Unrepairable" tagged items cannot be repaired (/fix, anvil) so they
 *   eventually break and leave the economy. Only disposable loot (supply
 *   cache swords) should use this — not set armor or synergy weapons.
 * - "Starter Item" tagged gear (24/7 kits) cannot be merged/combined in anvils.
 */
public final class ItemSinkUtil {

    public static final String UNREPAIRABLE_TAG = "Unrepairable";
    public static final String STARTER_TAG = "Starter Item";

    private static final String UNREPAIRABLE_LINE = ChatColor.DARK_GRAY + "\u2716 " + UNREPAIRABLE_TAG;
    private static final String STARTER_LINE = ChatColor.DARK_GRAY + STARTER_TAG;

    private ItemSinkUtil() {}

    public static boolean isUnrepairable(ItemStack item) {
        return hasTag(item, UNREPAIRABLE_TAG);
    }

    public static boolean isStarterItem(ItemStack item) {
        return hasTag(item, STARTER_TAG);
    }

    public static ItemStack applyUnrepairableTag(ItemStack item) {
        return addTagLine(item, UNREPAIRABLE_TAG, UNREPAIRABLE_LINE);
    }

    public static ItemStack stripUnrepairableTag(ItemStack item) {
        return removeTagLine(item, UNREPAIRABLE_TAG);
    }

    public static ItemStack applyStarterTag(ItemStack item) {
        return addTagLine(item, STARTER_TAG, STARTER_LINE);
    }

    /** Tags every durable gear piece (weapons/armor/bow/rod) the player is carrying as starter gear. */
    public static void tagStarterGear(Player p) {
        if (p == null) return;
        ItemStack[] contents = p.getInventory().getContents();
        for (ItemStack item : contents) {
            if (isDurableGear(item)) applyStarterTag(item);
        }
        ItemStack[] armor = p.getInventory().getArmorContents();
        boolean armorChanged = false;
        for (ItemStack item : armor) {
            if (isDurableGear(item)) {
                applyStarterTag(item);
                armorChanged = true;
            }
        }
        if (armorChanged) p.getInventory().setArmorContents(armor);
        p.updateInventory();
    }

    public static boolean isDurableGear(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        return item.getType().getMaxDurability() > 0;
    }

    private static boolean hasTag(ItemStack item, String tag) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return false;
        for (String line : item.getItemMeta().getLore()) {
            String clean = ChatColor.stripColor(line).trim();
            if (clean.equals(tag) || clean.equals("\u2716 " + tag)) return true;
        }
        return false;
    }

    private static ItemStack addTagLine(ItemStack item, String tag, String line) {
        if (item == null || item.getType() == Material.AIR) return item;
        if (hasTag(item, tag)) return item;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<String>();
        lore.add(line);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack removeTagLine(ItemStack item, String tag) {
        if (item == null || item.getType() == Material.AIR) return item;
        if (!hasTag(item, tag)) return item;
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore()) return item;
        List<String> lore = new ArrayList<String>();
        for (String line : meta.getLore()) {
            String clean = ChatColor.stripColor(line).trim();
            if (clean.equals(tag) || clean.equals("\u2716 " + tag)) continue;
            lore.add(line);
        }
        meta.setLore(lore.isEmpty() ? null : lore);
        item.setItemMeta(meta);
        return item;
    }
}
