package gg.theapex.core.utils;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class XPBottleUtil {

    private static final String VALID_DISPLAY = ChatColor.AQUA + "" + ChatColor.BOLD + "XP Bottle (%d Levels)";
    private static final String WITHDRAW_LORE = ChatColor.GRAY + "Crafted via /withdrawxp";

    public static ItemStack createXPNote(int xpAmount, String playerName) {
        if (xpAmount <= 0 || xpAmount > 10000) return null; // Sanity bounds

        ItemStack bottle = new ItemStack(Material.EXP_BOTTLE, 1);
        ItemMeta meta = bottle.getItemMeta();

        // Consistent with ItemManager + exact XP display
        meta.setDisplayName(String.format(VALID_DISPLAY, xpAmount));

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to redeem levels.");
        lore.add(ChatColor.YELLOW + "Contains " + xpAmount + " Experience Levels.");
        lore.add("");
        lore.add(WITHDRAW_LORE); // Immutable marker line
        meta.setLore(lore);

        bottle.setItemMeta(meta);
        return bottle;
    }

    /** Alias used by {@link gg.theapex.core.commands.WithdrawXpCommand}. */
    public static ItemStack createXPBottle(int xpAmount) {
        return createXPNote(xpAmount, null);
    }

    public static boolean isValidXPNote(ItemStack item) {
        if (item == null || item.getType() != Material.EXP_BOTTLE || !item.hasItemMeta()) return false;

        ItemMeta meta = item.getItemMeta();
        if (!meta.hasDisplayName() || !meta.hasLore() || meta.getLore().size() < 4) return false;

        // Exact display name + XP parsing prevents anvil forgery
        String display = meta.getDisplayName();
        if (!display.startsWith(ChatColor.AQUA.toString() + ChatColor.BOLD.toString()) ||
                !ChatColor.stripColor(display).startsWith("XP Bottle (")) {
            return false;
        }

        // Immutable withdrawxp marker prevents duplication
        List<String> lore = meta.getLore();
        return lore.get(lore.size() - 1).equals(WITHDRAW_LORE);
    }

    /**
     * Plain {@link Material#EXP_BOTTLE} from shop, crates, quests, etc.
     * Excludes /withdrawxp notes and giveitem custom XP bottles.
     */
    public static boolean isPlainVanillaBottle(ItemStack item) {
        if (item == null || item.getType() != Material.EXP_BOTTLE) return false;
        if (isValidXPNote(item)) return false;

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return true;
        if (meta.hasEnchants()) return false;
        if (meta.hasLore() && meta.getLore() != null && !meta.getLore().isEmpty()) return false;
        if (meta.hasDisplayName()) {
            String stripped = ChatColor.stripColor(meta.getDisplayName());
            if (stripped.startsWith("XP Bottle (")) return false;
        }
        return true;
    }

    /** Vanilla 1.8 exp bottles: 3–11 XP points each when thrown or redeemed. */
    public static int rollSingleVanillaXp(int minPerBottle, int maxPerBottle) {
        int min = Math.max(0, minPerBottle);
        int max = Math.max(min, maxPerBottle);
        int spread = max - min + 1;
        return min + ThreadLocalRandom.current().nextInt(spread);
    }

    /** Vanilla 1.8 exp bottles: 3–11 XP points each when thrown. */
    public static int rollVanillaXp(int bottleCount, int minPerBottle, int maxPerBottle) {
        if (bottleCount <= 0) return 0;
        int min = Math.max(0, minPerBottle);
        int max = Math.max(min, maxPerBottle);

        long total = 0L;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int spread = max - min + 1;
        for (int i = 0; i < bottleCount; i++) {
            total += min + rng.nextInt(spread);
            if (total > Integer.MAX_VALUE) {
                return Integer.MAX_VALUE;
            }
        }
        return (int) total;
    }

    public static int getXPAmount(ItemStack item) {
        if (!isValidXPNote(item)) return 0;

        try {
            String display = ChatColor.stripColor(item.getItemMeta().getDisplayName());
            int start = display.indexOf("(") + 1;
            int end = display.indexOf(" Levels)");
            if (end <= start) {
                // Backward compatibility for previously minted bottles ("... XP)")
                end = display.indexOf(" XP)");
            }

            if (start > 0 && end > start) {
                int amount = Integer.parseInt(display.substring(start, end).trim());
                return Math.max(0, Math.min(amount, 10000)); // Hard bounds
            }
        } catch (Exception ignored) {}

        return 0;
    }
}
