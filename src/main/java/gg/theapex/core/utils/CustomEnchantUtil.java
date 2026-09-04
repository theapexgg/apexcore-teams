package gg.theapex.core.utils;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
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
        for (String line : item.getItemMeta().getLore()) {
            if (parseNameLine(line) != enchant) continue;
            String clean = ChatColor.stripColor(line).trim();
            String suffix = clean.substring(enchant.getDisplayName().length()).trim().toUpperCase();
            if (suffix.endsWith(" BOOK")) {
                suffix = suffix.substring(0, suffix.length() - 5).trim();
            }
            int parsed = parseRoman(suffix);
            if (parsed <= 0) continue;
            return Math.min(parsed, enchant.getMaxLevel());
        }
        return 0;
    }

    /**
     * Gear tooltip: all CE names (vanilla-enchant style), blank line, then all {@code *} descriptions.
     * <pre>
     * Life Leech II
     * Poison III
     *
     * * Drains a small amount of health from
     *   enemies you hit.
     * * Has a chance to poison enemies on hit.
     * </pre>
     */
    public static String gearNameLine(ApexEnchant enchant, int level) {
        return enchant.getRarity().getColor() + enchant.getDisplayName(level);
    }

    /** {@code * description} lines used on gear and books. */
    public static List<String> descriptionBulletLines(ApexEnchant enchant) {
        List<String> lines = new ArrayList<>();
        String[] wrapped = enchant.getDescriptionLines();
        for (int i = 0; i < wrapped.length; i++) {
            if (i == 0) {
                lines.add(ChatColor.DARK_GRAY + "* " + ChatColor.GRAY + wrapped[i]);
            } else {
                lines.add(ChatColor.DARK_GRAY + "  " + ChatColor.GRAY + wrapped[i]);
            }
        }
        return lines;
    }

    /** Writes NBT level and rebuilds grouped gear CE lore. Books keep their own lore. */
    public static ItemStack setLevel(ItemStack item, ApexEnchant enchant, int level) {
        if (item == null || enchant == null) return item;
        level = Math.max(1, Math.min(level, enchant.getMaxLevel()));
        try {
            NBTItem nbt = new NBTItem(item);
            nbt.setInteger(nbtKey(enchant), level);
            item = nbt.getItem();
        } catch (Throwable ignored) { }
        if (item.getType() == Material.ENCHANTED_BOOK) return item;
        return refreshGearLore(item, enchant, level, null);
    }

    /** Removes NBT and rebuilds grouped gear CE lore without this enchant. */
    public static ItemStack clearLevel(ItemStack item, ApexEnchant enchant) {
        if (item == null || enchant == null) return item;
        try {
            NBTItem nbt = new NBTItem(item);
            nbt.removeKey(nbtKey(enchant));
            item = nbt.getItem();
        } catch (Throwable ignored) { }
        if (item.getType() == Material.ENCHANTED_BOOK) return item;
        return refreshGearLore(item, null, 0, enchant);
    }

    /**
     * Rewrites gear CE lore from NBT/lore levels. Books are left alone.
     * Unchanged items keep the same instance. Existing gear restyles on login.
     */
    public static ItemStack refreshGearLore(ItemStack item) {
        return refreshGearLore(item, null, 0, null);
    }

    private static ItemStack refreshGearLore(ItemStack item, ApexEnchant ensure, int ensureLevel, ApexEnchant skip) {
        if (item == null || item.getType() == Material.AIR) return item;
        if (item.getType() == Material.ENCHANTED_BOOK) return item;

        List<ApexEnchant> ordered = new ArrayList<>();
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.getWeight() <= 0) continue;
            if (skip != null && ae == skip) continue;
            int lvl = resolvedLevel(item, ae, ensure, ensureLevel);
            if (lvl <= 0) continue;
            ordered.add(ae);
        }
        ordered.sort((a, b) -> Integer.compare(b.getRarityTier(), a.getRarityTier()));

        List<String> extra = extractNonEnchantLore(item);
        List<String> newLore = new ArrayList<>();
        if (ordered.isEmpty()) {
            newLore.addAll(extra);
        } else {
            boolean extraFirst = hasNonEnchantPrefix(item);
            if (extraFirst && !extra.isEmpty()) {
                newLore.addAll(extra);
                if (!isBlank(newLore.get(newLore.size() - 1))) {
                    newLore.add("");
                }
            }
            for (ApexEnchant ae : ordered) {
                newLore.add(gearNameLine(ae, resolvedLevel(item, ae, ensure, ensureLevel)));
            }
            newLore.add("");
            for (ApexEnchant ae : ordered) {
                newLore.addAll(descriptionBulletLines(ae));
            }
            if (!extraFirst && !extra.isEmpty()) {
                if (!isBlank(extra.get(0))) newLore.add("");
                newLore.addAll(extra);
            }
        }

        ItemMeta meta = item.getItemMeta();
        List<String> current = (meta != null && meta.hasLore()) ? meta.getLore() : Collections.<String>emptyList();
        if (current.equals(newLore)) return item;
        if (meta == null) return item;
        meta.setLore(newLore.isEmpty() ? null : newLore);
        item.setItemMeta(meta);
        return item;
    }

    private static int resolvedLevel(ItemStack item, ApexEnchant ae, ApexEnchant ensure, int ensureLevel) {
        int lvl = getLevel(item, ae);
        if (ensure != null && ae == ensure) {
            return Math.max(lvl, ensureLevel);
        }
        return lvl;
    }

    /** Lore that is not a custom-enchant name or its description. */
    public static List<String> extractNonEnchantLore(ItemStack item) {
        List<String> extra = new ArrayList<>();
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return extra;
        List<String> lore = item.getItemMeta().getLore();
        int i = 0;
        while (i < lore.size()) {
            String line = lore.get(i);
            if (parseNameLine(line) != null) {
                i++;
                while (i < lore.size()
                        && parseNameLine(lore.get(i)) == null
                        && isFlavorOrBlank(lore.get(i))) {
                    i++;
                }
                continue;
            }
            if (isEnchantFlavorLine(line)) {
                i++;
                continue;
            }
            extra.add(line);
            i++;
        }
        return extra;
    }

    /** True when real (non-CE) lore sits above the first enchant name — e.g. fishing rarity. */
    private static boolean hasNonEnchantPrefix(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return false;
        for (String line : item.getItemMeta().getLore()) {
            if (parseNameLine(line) != null) return false;
            if (isEnchantFlavorLine(line) || isBlank(line)) continue;
            return true;
        }
        return false;
    }

    /** True for {@code Poison III} / {@code Poison III Book} name lines, not descriptions. */
    public static ApexEnchant parseNameLine(String line) {
        if (line == null) return null;
        String clean = ChatColor.stripColor(line).trim();
        if (clean.isEmpty() || clean.startsWith("*")) return null;
        String lower = clean.toLowerCase();
        for (ApexEnchant ae : ApexEnchant.values()) {
            String name = ae.getDisplayName();
            if (!lower.startsWith(name.toLowerCase())) continue;
            if (clean.length() > name.length()) {
                char next = clean.charAt(name.length());
                if (next != ' ' && next != '\t') continue;
            }
            String suffix = clean.substring(name.length()).trim();
            if (suffix.isEmpty()) return ae;
            if (suffix.toUpperCase().endsWith(" BOOK")) {
                suffix = suffix.substring(0, suffix.length() - 5).trim();
            }
            if (parseRoman(suffix) > 0) return ae;
        }
        return null;
    }

    /** Bullet / old italic description lines (not blank spacers). */
    public static boolean isEnchantFlavorLine(String line) {
        if (line == null) return false;
        String clean = ChatColor.stripColor(line).trim();
        if (clean.isEmpty()) return false;
        if (clean.startsWith("*")) return true;
        if (line.contains(ChatColor.ITALIC.toString())) return true;
        return looksLikeEnchantDescription(clean);
    }

    /**
     * Drops retired CEs (weight 0) from gear NBT/lore, caps over-max levels (Plasma II → I),
     * converts retired named books to same-tier mystery books, and rewrites over-max books.
     */
    public static ItemStack stripRetired(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return item;
        if (item.getType() == Material.ENCHANTED_BOOK) {
            return stripRetiredBook(item);
        }
        ItemStack result = item;
        for (ApexEnchant ae : ApexEnchant.values()) {
            int stored = getStoredLevel(result, ae);
            if (stored <= 0) continue;
            if (ae.getWeight() <= 0) {
                result = clearLevel(result, ae);
            } else if (stored > ae.getMaxLevel()) {
                result = setLevel(result, ae, ae.getMaxLevel());
            }
        }
        return result;
    }

    /** Uncapped level from NBT or lore — used to downrank leftover II after a max-level drop. */
    public static int getStoredLevel(ItemStack item, ApexEnchant enchant) {
        if (item == null || enchant == null) return 0;
        try {
            NBTItem nbt = new NBTItem(item);
            String key = nbtKey(enchant);
            if (nbt.hasKey(key)) {
                int level = nbt.getInteger(key);
                if (level > 0) return level;
            }
        } catch (Throwable ignored) { }

        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return 0;
        for (String line : item.getItemMeta().getLore()) {
            if (parseNameLine(line) != enchant) continue;
            String clean = ChatColor.stripColor(line).trim();
            String suffix = clean.substring(enchant.getDisplayName().length()).trim().toUpperCase();
            if (suffix.endsWith(" BOOK")) {
                suffix = suffix.substring(0, suffix.length() - 5).trim();
            }
            int parsed = parseRoman(suffix);
            if (parsed > 0) return parsed;
        }
        return 0;
    }

    private static ItemStack stripRetiredBook(ItemStack book) {
        ApexEnchant ae = null;
        int stored = 0;
        for (ApexEnchant candidate : ApexEnchant.values()) {
            int lvl = getStoredLevel(book, candidate);
            if (lvl <= 0) continue;
            ae = candidate;
            stored = lvl;
            break;
        }
        if (ae == null) {
            ItemMeta meta = book.getItemMeta();
            if (meta != null && meta.hasDisplayName()) {
                ae = parseNameLine(meta.getDisplayName());
                if (ae != null) {
                    String clean = ChatColor.stripColor(meta.getDisplayName()).trim();
                    String suffix = clean.substring(ae.getDisplayName().length()).trim().toUpperCase();
                    if (suffix.endsWith(" BOOK")) {
                        suffix = suffix.substring(0, suffix.length() - 5).trim();
                    }
                    stored = parseRoman(suffix);
                }
            }
        }
        if (ae == null) return book;
        if (ae.getWeight() <= 0) return toMysteryBook(book, ae);
        if (stored > ae.getMaxLevel()) return toCappedBook(book, ae);
        return book;
    }

    private static ItemStack toMysteryBook(ItemStack book, ApexEnchant ae) {
        ApexCore plugin = ApexCore.getInstance();
        if (plugin == null || plugin.getItemManager() == null) return book;
        ItemStack mystery = plugin.getItemManager().getMysteryBook(ae.getRarity().getDisplayName());
        if (mystery == null) return book;
        mystery.setAmount(book.getAmount());
        return mystery;
    }

    private static ItemStack toCappedBook(ItemStack book, ApexEnchant ae) {
        ApexCore plugin = ApexCore.getInstance();
        if (plugin != null && plugin.getEnchantManager() != null) {
            ItemStack next = plugin.getEnchantManager().createSecureBook(ae, ae.getMaxLevel());
            next.setAmount(book.getAmount());
            return next;
        }
        return setLevel(book, ae, ae.getMaxLevel());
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

    private static boolean isFlavorOrBlank(String line) {
        return isBlank(line) || isEnchantFlavorLine(line);
    }

    private static boolean isBlank(String line) {
        return line == null || ChatColor.stripColor(line).trim().isEmpty();
    }

    private static boolean looksLikeEnchantDescription(String clean) {
        if (clean.length() < 6) return false;
        String lower = clean.toLowerCase();
        if (lower.startsWith("* ")) lower = lower.substring(2).trim();
        if (lower.contains("no longer applies in combat")
                || lower.contains("3 or more hits")
                || lower.contains("in a row on the same")
                || lower.contains("knock back attackers")) {
            return true;
        }
        for (ApexEnchant ae : ApexEnchant.values()) {
            String desc = ae.getDescription().toLowerCase();
            if (desc.equals(lower) || desc.contains(lower) || lower.contains(desc)) return true;
            for (String wrap : ae.getDescriptionLines()) {
                if (wrap.equalsIgnoreCase(clean) || wrap.equalsIgnoreCase(lower)) return true;
            }
        }
        return false;
    }
}
