package gg.theapex.core.utils;

import de.tr7zw.changeme.nbtapi.NBTItem;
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
     * Gear tooltip block:
     * <pre>
     * Poison III
     *
     * * Has a chance to poison enemies on hit.
     * </pre>
     */
    public static List<String> gearLoreBlock(ApexEnchant enchant, int level) {
        List<String> block = new ArrayList<>();
        block.add(enchant.getRarity().getColor() + enchant.getDisplayName(level));
        block.add("");
        block.addAll(descriptionBulletLines(enchant));
        return block;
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

    /** Writes NBT level and the name + bullet description block. */
    public static ItemStack setLevel(ItemStack item, ApexEnchant enchant, int level) {
        if (item == null || enchant == null) return item;
        level = Math.max(1, Math.min(level, enchant.getMaxLevel()));

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<String>();

        int insertAt = removeEnchantBlock(lore, enchant);
        if (insertAt < 0) insertAt = findAppendIndex(lore);

        if (insertAt > 0 && insertAt <= lore.size() && !isBlank(lore.get(insertAt - 1))) {
            lore.add(insertAt, "");
            insertAt++;
        }

        List<String> block = gearLoreBlock(enchant, level);
        lore.addAll(insertAt, block);

        int after = insertAt + block.size();
        if (after < lore.size() && !isBlank(lore.get(after))) {
            lore.add(after, "");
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

    /** Removes NBT + the name/description block for an enchant. */
    public static ItemStack clearLevel(ItemStack item, ApexEnchant enchant) {
        if (item == null || enchant == null) return item;
        if (item.hasItemMeta() && item.getItemMeta().hasLore()) {
            ItemMeta meta = item.getItemMeta();
            List<String> lore = new ArrayList<>(meta.getLore());
            removeEnchantBlock(lore, enchant);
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

    /**
     * Rewrites gear CE lore to the bullet format from NBT/lore levels.
     * Books are left alone. Unchanged items keep the same instance.
     */
    public static ItemStack refreshGearLore(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return item;
        if (item.getType() == Material.ENCHANTED_BOOK) return item;

        List<ApexEnchant> ordered = new ArrayList<>();
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (getLevel(item, ae) <= 0) continue;
            ordered.add(ae);
        }
        if (ordered.isEmpty()) return item;

        ordered.sort((a, b) -> Integer.compare(b.getRarityTier(), a.getRarityTier()));
        List<Integer> sortedLevels = new ArrayList<>(ordered.size());
        for (ApexEnchant ae : ordered) {
            sortedLevels.add(getLevel(item, ae));
        }

        List<String> extra = extractNonEnchantLore(item);
        List<String> newLore = new ArrayList<>();
        boolean extraFirst = hasNonEnchantPrefix(item);
        if (extraFirst && !extra.isEmpty()) {
            newLore.addAll(extra);
        }
        for (int i = 0; i < ordered.size(); i++) {
            if (!newLore.isEmpty()) newLore.add("");
            newLore.addAll(gearLoreBlock(ordered.get(i), sortedLevels.get(i)));
        }
        if (!extraFirst && !extra.isEmpty()) {
            if (!newLore.isEmpty() && !isBlank(extra.get(0))) newLore.add("");
            newLore.addAll(extra);
        }

        ItemMeta meta = item.getItemMeta();
        List<String> current = (meta != null && meta.hasLore()) ? meta.getLore() : Collections.<String>emptyList();
        if (current.equals(newLore)) return item;
        if (meta == null) return item;
        meta.setLore(newLore);
        item.setItemMeta(meta);
        return item;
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

    /**
     * Removes this enchant's name + following description lines.
     * @return index where the block started, or -1 if it was not present
     */
    private static int removeEnchantBlock(List<String> lore, ApexEnchant enchant) {
        int start = -1;
        for (int i = 0; i < lore.size(); i++) {
            if (parseNameLine(lore.get(i)) == enchant) {
                start = i;
                break;
            }
        }
        if (start < 0) return -1;
        int end = start + 1;
        while (end < lore.size()
                && parseNameLine(lore.get(end)) == null
                && isFlavorOrBlank(lore.get(end))) {
            end++;
        }
        lore.subList(start, end).clear();
        return start;
    }

    /** After the last CE block, or at the end if none. */
    private static int findAppendIndex(List<String> lore) {
        int lastEnd = -1;
        int i = 0;
        while (i < lore.size()) {
            if (parseNameLine(lore.get(i)) != null) {
                i++;
                while (i < lore.size()
                        && parseNameLine(lore.get(i)) == null
                        && isFlavorOrBlank(lore.get(i))) {
                    i++;
                }
                lastEnd = i;
            } else {
                i++;
            }
        }
        return lastEnd >= 0 ? lastEnd : lore.size();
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
