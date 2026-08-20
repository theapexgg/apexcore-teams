package gg.theapex.core.utils;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.ChatColor;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared custom-enchant read/write: prefers NBT ({@code apex_ce_<id>}), falls back to lore.
 */
public final class CustomEnchantUtil {

    public static final String NBT_PREFIX = "apex_ce_";

    private CustomEnchantUtil() {}

    public static String nbtKey(ApexEnchant enchant) {
        return NBT_PREFIX + enchant.getName();
    }

    /** Level on the item, or 0 if missing. Prefers NBT over lore. */
    public static int getLevel(ItemStack item, ApexEnchant enchant) {
        if (item == null || enchant == null) return 0;
        try {
            NBTItem nbt = new NBTItem(item);
            String key = nbtKey(enchant);
            if (nbt.hasKey(key)) {
                int level = nbt.getInteger(key);
                if (level > 0) return Math.min(level, enchant.getMaxLevel());
            }
        } catch (Throwable ignored) { }

        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return 0;
        String target = enchant.getDisplayName().toLowerCase();
        for (String line : item.getItemMeta().getLore()) {
            String clean = ChatColor.stripColor(line).trim().toLowerCase();
            if (!clean.startsWith(target)) continue;
            String suffix = clean.substring(target.length()).trim().toUpperCase();
            if (suffix.endsWith(" BOOK")) {
                suffix = suffix.substring(0, suffix.length() - 5).trim();
            }
            int parsed = parseRoman(suffix);
            if (parsed <= 0) return 0;
            return Math.min(parsed, enchant.getMaxLevel());
        }
        return 0;
    }

    /** Writes NBT level and ensures the colored lore line exists / is updated. */
    public static ItemStack setLevel(ItemStack item, ApexEnchant enchant, int level) {
        if (item == null || enchant == null) return item;
        level = Math.max(1, Math.min(level, enchant.getMaxLevel()));

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<String>();
        String checkName = enchant.getDisplayName();
        String newLine = enchant.getRarity().getColor() + enchant.getDisplayName(level);
        int existingIndex = -1;
        for (int i = 0; i < lore.size(); i++) {
            String clean = ChatColor.stripColor(lore.get(i)).trim();
            if (clean.startsWith(checkName)) {
                existingIndex = i;
                break;
            }
        }
        if (existingIndex >= 0) {
            lore.set(existingIndex, newLine);
        } else {
            lore.add(newLine);
            for (String desc : enchant.getDescriptionLines()) {
                String colored = ChatColor.DARK_GRAY + "" + ChatColor.ITALIC + desc;
                if (!lore.contains(colored)) lore.add(colored);
            }
        }
        meta.setLore(lore);
        item.setItemMeta(meta);

        try {
            NBTItem nbt = new NBTItem(item);
            nbt.setInteger(nbtKey(enchant), level);
            return nbt.getItem();
        } catch (Throwable ignored) {
            return item;
        }
    }

    /** Removes NBT + matching lore line for an enchant. */
    public static ItemStack clearLevel(ItemStack item, ApexEnchant enchant) {
        if (item == null || enchant == null) return item;
        if (item.hasItemMeta() && item.getItemMeta().hasLore()) {
            ItemMeta meta = item.getItemMeta();
            List<String> lore = new ArrayList<>(meta.getLore());
            String check = enchant.getDisplayName();
            lore.removeIf(line -> {
                String clean = ChatColor.stripColor(line).trim();
                return clean.startsWith(check);
            });
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        try {
            NBTItem nbt = new NBTItem(item);
            nbt.removeKey(nbtKey(enchant));
            return nbt.getItem();
        } catch (Throwable ignored) {
            return item;
        }
    }

    public static int countCustomEnchants(ItemStack item) {
        if (item == null) return 0;
        int count = 0;
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.getWeight() <= 0) continue;
            if (getLevel(item, ae) > 0) count++;
        }
        return count;
    }

    /** Strict roman / digit parse — returns 0 on unknown junk (fail closed). */
    public static int parseRoman(String raw) {
        if (raw == null) return 0;
        String s = raw.trim().toUpperCase();
        if (s.endsWith(" BOOK")) s = s.substring(0, s.length() - 5).trim();
        if (s.isEmpty() || s.equals("I")) return 1;
        if (s.equals("II")) return 2;
        if (s.equals("III")) return 3;
        if (s.equals("IV")) return 4;
        if (s.equals("V")) return 5;
        try {
            int n = Integer.parseInt(s);
            return n > 0 ? n : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
