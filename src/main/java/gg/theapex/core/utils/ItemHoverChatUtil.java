package gg.theapex.core.utils;

import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Hoverable item tooltips for chat (same style as {@code [item]} in chat).
 */
public final class ItemHoverChatUtil {

    private static final Map<String, String> ENCHANT_NAMES = new HashMap<>();
    private static final TreeMap<Integer, String> ROMAN = new TreeMap<>();

    static {
        ENCHANT_NAMES.put("DAMAGE_ALL", "Sharpness");
        ENCHANT_NAMES.put("DAMAGE_ARTHROPODS", "Bane of Arthropods");
        ENCHANT_NAMES.put("DAMAGE_UNDEAD", "Smite");
        ENCHANT_NAMES.put("DIG_SPEED", "Efficiency");
        ENCHANT_NAMES.put("DURABILITY", "Unbreaking");
        ENCHANT_NAMES.put("THORNS", "Thorns");
        ENCHANT_NAMES.put("FIRE_ASPECT", "Fire Aspect");
        ENCHANT_NAMES.put("KNOCKBACK", "Knockback");
        ENCHANT_NAMES.put("LOOT_BONUS_BLOCKS", "Fortune");
        ENCHANT_NAMES.put("LOOT_BONUS_MOBS", "Looting");
        ENCHANT_NAMES.put("OXYGEN", "Respiration");
        ENCHANT_NAMES.put("PROTECTION_ENVIRONMENTAL", "Protection");
        ENCHANT_NAMES.put("PROTECTION_EXPLOSIONS", "Blast Protection");
        ENCHANT_NAMES.put("PROTECTION_FALL", "Feather Falling");
        ENCHANT_NAMES.put("PROTECTION_FIRE", "Fire Protection");
        ENCHANT_NAMES.put("PROTECTION_PROJECTILE", "Projectile Protection");
        ENCHANT_NAMES.put("SILK_TOUCH", "Silk Touch");
        ENCHANT_NAMES.put("WATER_WORKER", "Aqua Affinity");
        ENCHANT_NAMES.put("ARROW_FIRE", "Flame");
        ENCHANT_NAMES.put("ARROW_DAMAGE", "Power");
        ENCHANT_NAMES.put("ARROW_KNOCKBACK", "Punch");
        ENCHANT_NAMES.put("ARROW_INFINITE", "Infinity");
        ENCHANT_NAMES.put("LUCK", "Luck of the Sea");
        ENCHANT_NAMES.put("LURE", "Lure");
        ENCHANT_NAMES.put("DEPTH_STRIDER", "Depth Strider");

        ROMAN.put(10, "X");
        ROMAN.put(9, "IX");
        ROMAN.put(5, "V");
        ROMAN.put(4, "IV");
        ROMAN.put(1, "I");
    }

    private ItemHoverChatUtil() {}

    public static String getDisplayName(ItemStack item) {
        if (item != null && item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            return ChatColor.translateAlternateColorCodes('&', item.getItemMeta().getDisplayName());
        }
        if (item == null || item.getType() == null || item.getType() == Material.AIR) {
            return "fists";
        }
        String type = item.getType().name().replace('_', ' ').toLowerCase(Locale.ROOT);
        char[] chars = type.toCharArray();
        boolean found = false;
        for (int i = 0; i < chars.length; i++) {
            if (!found && Character.isLetter(chars[i])) {
                chars[i] = Character.toUpperCase(chars[i]);
                found = true;
            } else if (Character.isWhitespace(chars[i])) {
                found = false;
            }
        }
        return String.valueOf(chars);
    }

    public static TextComponent hoverableWeaponName(ItemStack weapon, String displayName) {
        String plainName = ChatColor.stripColor(displayName);
        TextComponent name = new TextComponent(plainName == null || plainName.isEmpty() ? "Unknown" : plainName);
        name.setColor(net.md_5.bungee.api.ChatColor.GOLD);
        if (weapon != null && weapon.getType() != Material.AIR) {
            name.setHoverEvent(new HoverEvent(
                    HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(buildItemHoverText(weapon, displayName)).create()));
        }
        return name;
    }

    public static void appendLegacy(TextComponent root, String legacy) {
        if (legacy == null || legacy.isEmpty()) return;
        for (BaseComponent part : TextComponent.fromLegacyText(ChatUtil.color(legacy))) {
            root.addExtra(part);
        }
    }

    public static void broadcast(BaseComponent message) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.spigot().sendMessage(message);
        }
        Bukkit.getConsoleSender().sendMessage(message.toLegacyText());
    }

    /**
     * Gray {@code Protection IV} / {@code Infinity} lines from NBT (gear + stored book enchants).
     * Cosmetic glow-only Unbreaking I is skipped by the caller, not here.
     */
    public static List<String> enchantLoreLines(ItemStack item) {
        List<String> lines = new ArrayList<>();
        if (item == null) return lines;

        Map<Enchantment, Integer> enchants = new HashMap<>();
        if (item.getEnchantments() != null) {
            enchants.putAll(item.getEnchantments());
        }
        ItemMeta meta = item.hasItemMeta() ? item.getItemMeta() : null;
        if (meta instanceof EnchantmentStorageMeta) {
            Map<Enchantment, Integer> stored = ((EnchantmentStorageMeta) meta).getStoredEnchants();
            if (stored != null) enchants.putAll(stored);
        }

        Map<String, Integer> ordered = new TreeMap<>();
        for (Map.Entry<Enchantment, Integer> entry : enchants.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) continue;
            ordered.put(enchantName(entry.getKey()), entry.getValue());
        }
        for (Map.Entry<String, Integer> entry : ordered.entrySet()) {
            lines.add(formatEnchantLoreLine(entry.getKey(), entry.getValue()));
        }
        return lines;
    }

    private static String formatEnchantLoreLine(String name, int level) {
        if (level <= 1 && ("Infinity".equals(name) || "Silk Touch".equals(name)
                || "Aqua Affinity".equals(name) || "Flame".equals(name))) {
            return ChatColor.GRAY + name;
        }
        return ChatColor.GRAY + name + " " + toRoman(level);
    }

    private static String buildItemHoverText(ItemStack item, String displayName) {
        StringBuilder hover = new StringBuilder();
        hover.append(ChatColor.GOLD).append(displayName).append("\n");

        Map<Enchantment, Integer> enchants = item.getEnchantments();
        if (enchants != null && !enchants.isEmpty()) {
            for (Map.Entry<Enchantment, Integer> entry : enchants.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) continue;
                hover.append(ChatColor.GRAY)
                        .append(enchantName(entry.getKey()))
                        .append(' ')
                        .append(toRoman(entry.getValue()))
                        .append('\n');
            }
        }

        if (item.hasItemMeta() && item.getItemMeta().hasLore()) {
            for (String line : item.getItemMeta().getLore()) {
                hover.append(ChatColor.translateAlternateColorCodes('&', line)).append('\n');
            }
        }
        return hover.toString();
    }

    private static String enchantName(Enchantment ench) {
        String mapped = ENCHANT_NAMES.get(ench.getName());
        if (mapped != null) return mapped;
        String name = ench.getName();
        if (name == null || name.isEmpty()) return "Unknown";
        String[] parts = name.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
        }
        return sb.toString().trim();
    }

    private static String toRoman(int number) {
        if (number <= 0) return "0";
        if (number > 10) return String.valueOf(number);
        Integer floor = ROMAN.floorKey(number);
        if (floor == null) return String.valueOf(number);
        if (number == floor) return ROMAN.get(number);
        return ROMAN.get(floor) + toRoman(number - floor);
    }
}
