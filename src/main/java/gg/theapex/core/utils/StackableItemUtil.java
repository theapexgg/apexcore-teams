package gg.theapex.core.utils;

import de.tr7zw.changeme.nbtapi.NBTItem;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Normalizes vanilla stackable consumables so items from shop, crates, kits, etc. merge in one stack.
 * In 1.8, custom display names or lore on otherwise-identical items prevent stacking.
 */
public final class StackableItemUtil {

    private StackableItemUtil() {}
    private static final String TAG_GAPPLE_SOURCE = "apex_gapple_source";

    /** Materials that should share one stack across all plugin sources when unenchanted and without lore. */
    public static boolean isStackableVanillaMaterial(Material material) {
        if (material == null) return false;
        switch (material) {
            case GOLDEN_APPLE:
            case ENDER_PEARL:
            case ARROW:
            case EXP_BOTTLE:
                return true;
            default:
                return false;
        }
    }

    public static boolean isEnchantedGoldenApple(ItemStack item) {
        return item != null
                && item.getType() == Material.GOLDEN_APPLE
                && item.getDurability() == 1;
    }

    public static boolean isRegularGoldenApple(ItemStack item) {
        return item != null
                && item.getType() == Material.GOLDEN_APPLE
                && item.getDurability() == 0;
    }

    public static ItemStack createGoldenApple(int amount) {
        return new ItemStack(Material.GOLDEN_APPLE, Math.max(1, amount), (short) 0);
    }

    public static ItemStack createEnchantedGoldenApple(int amount) {
        return new ItemStack(Material.GOLDEN_APPLE, Math.max(1, amount), (short) 1);
    }

    /**
     * World grants (kits, crates, supply, quests) never include notch apples.
     * {@code /shop} is the only player source.
     */
    public static ItemStack withoutEnchantedGoldenApple(ItemStack item) {
        if (item == null || !isEnchantedGoldenApple(item)) return item;
        return createGoldenApple(Math.max(1, item.getAmount()));
    }

    public static ItemStack createApprovedGoldenApple(int amount, short data, String source) {
        ItemStack base = data == 1 ? createEnchantedGoldenApple(amount) : createGoldenApple(amount);
        try {
            NBTItem nbt = new NBTItem(base);
            nbt.setString(TAG_GAPPLE_SOURCE, source == null ? "" : source.toLowerCase());
            return nbt.getItem();
        } catch (Throwable ignored) {
            return base;
        }
    }

    /** Regular gapples are unrestricted; enchanted (notch) apples must come from {@code /shop}. */
    public static boolean isApprovedGoldenApple(ItemStack item) {
        if (item == null || item.getType() != Material.GOLDEN_APPLE) return true;
        if (isRegularGoldenApple(item)) return true;
        try {
            NBTItem nbt = new NBTItem(item);
            if (!nbt.hasKey(TAG_GAPPLE_SOURCE)) return false;
            String source = nbt.getString(TAG_GAPPLE_SOURCE);
            return "shop".equalsIgnoreCase(source);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Plain stack with no item meta — matches mob drops, kits, crates, and shop. */
    public static ItemStack createVanillaStack(Material material, int amount) {
        return createVanillaStack(material, amount, (short) 0);
    }

    public static ItemStack createVanillaStack(Material material, int amount, short data) {
        if (material == null) return new ItemStack(Material.AIR);
        if (material == Material.GOLDEN_APPLE) {
            if (data == 1) {
                return createApprovedGoldenApple(amount, (short) 1, "shop");
            }
            return createGoldenApple(amount);
        }
        return new ItemStack(material, Math.max(1, amount), data);
    }

    /**
     * Strips display name / lore from stackable vanilla consumables so every source merges in one stack.
     * Custom enchants are preserved (not used on gapples/pearls today).
     */
    public static ItemStack normalize(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return item;
        if (!isStackableVanillaMaterial(item.getType())) return item.clone();
        if (item.getType() == Material.GOLDEN_APPLE && isApprovedGoldenApple(item)) return item.clone();

        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasEnchants()) return item.clone();

        return new ItemStack(item.getType(), item.getAmount(), item.getDurability());
    }

    public static boolean needsNormalization(ItemStack item) {
        if (item == null || !isStackableVanillaMaterial(item.getType())) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        if (meta.hasEnchants()) return false;
        return meta.hasDisplayName() || meta.hasLore();
    }

    /**
     * Gives stackable consumables into the player's inventory, merging with existing stacks
     * and cleaning stray display names from older shop purchases.
     */
    public static void giveToPlayer(Player player, ItemStack item) {
        if (player == null || item == null || item.getType() == Material.AIR) return;

        ItemStack stack = normalize(item.clone());
        if (stack.getAmount() <= 0) return;

        if (!isStackableVanillaMaterial(stack.getType())) {
            addWithOverflow(player, stack);
            return;
        }

        int remaining = stack.getAmount();
        int maxStack = stack.getMaxStackSize();

        for (int slot = 0; slot < player.getInventory().getSize() && remaining > 0; slot++) {
            ItemStack existing = player.getInventory().getItem(slot);
            if (!canMergeInto(stack, existing)) continue;

            ItemStack clean = normalize(existing.clone());
            int space = maxStack - clean.getAmount();
            if (space <= 0) continue;

            int add = Math.min(space, remaining);
            clean.setAmount(clean.getAmount() + add);
            player.getInventory().setItem(slot, clean);
            remaining -= add;
        }

        while (remaining > 0) {
            int empty = player.getInventory().firstEmpty();
            if (empty == -1) break;
            int give = Math.min(remaining, maxStack);
            ItemStack next = stack.clone();
            next.setAmount(give);
            player.getInventory().setItem(empty, next);
            remaining -= give;
        }

        if (remaining > 0) {
            ItemStack toAdd = stack.clone();
            toAdd.setAmount(remaining);
            addWithOverflow(player, toAdd);
        }

        player.updateInventory();
    }

    /** Merges split pearl/gapple/arrow/xp stacks after manual inventory moves. */
    public static void consolidateInventory(Player player) {
        if (player == null) return;
        consolidateMaterial(player, Material.ENDER_PEARL, (short) 0);
        consolidateMaterial(player, Material.ARROW, (short) 0);
        consolidateMaterial(player, Material.EXP_BOTTLE, (short) 0);
        consolidateMaterial(player, Material.GOLDEN_APPLE, (short) 0);
        consolidateMaterial(player, Material.GOLDEN_APPLE, (short) 1);
        player.updateInventory();
    }

    private static void consolidateMaterial(Player player, Material material, short data) {
        if (!isStackableVanillaMaterial(material)) return;

        int total = 0;
        boolean needsWork = false;
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!canMergeInto(new ItemStack(material, 1, data), stack)) continue;
            total += stack.getAmount();
            if (needsNormalization(stack)) needsWork = true;
        }

        if (total <= 0) return;

        int stacks = 0;
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (canMergeInto(new ItemStack(material, 1, data), stack)) stacks++;
        }
        if (stacks <= 1 && !needsWork) return;

        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (canMergeInto(new ItemStack(material, 1, data), stack)) {
                player.getInventory().setItem(slot, null);
            }
        }

        giveToPlayer(player, new ItemStack(material, total, data));
    }

    private static boolean canMergeInto(ItemStack template, ItemStack existing) {
        if (existing == null || existing.getType() == Material.AIR) return false;
        if (existing.getType() != template.getType()) return false;
        if (existing.getDurability() != template.getDurability()) return false;
        if (!isStackableVanillaMaterial(template.getType())) return false;

        ItemMeta meta = existing.getItemMeta();
        if (meta != null) {
            if (meta.hasEnchants()) return false;
            if (meta.hasLore() && meta.getLore() != null && !meta.getLore().isEmpty()) return false;
        }
        if (template.getType() == Material.GOLDEN_APPLE) {
            return isApprovedGoldenApple(template) == isApprovedGoldenApple(existing);
        }
        return true;
    }

    private static void addWithOverflow(Player player, ItemStack item) {
        for (ItemStack leftover : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }

    /**
     * True when shop YAML should keep display-name for GUI only, not on the purchased stack.
     */
    public static boolean shouldStripShopDisplayMeta(Material material, java.util.List<String> lore, boolean hideAttributes) {
        return isStackableVanillaMaterial(material) && (lore == null || lore.isEmpty()) && !hideAttributes;
    }
}
