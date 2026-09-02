package gg.theapex.core.utils;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

/**
 * 1.8 vanilla enchant-on-item checks shared by the combiner and anvil merge.
 */
public final class VanillaEnchantCompat {

    private VanillaEnchantCompat() {}

    public static boolean canApply(Enchantment enc, Material mat) {
        if (enc == null || mat == null) return false;
        if (mat == Material.ENCHANTED_BOOK) return true;
        if (enc.canEnchantItem(new ItemStack(mat))) return true;
        return isVanillaCompatible(enc, mat);
    }

    /** Fallback when {@link Enchantment#canEnchantItem} rejects a legal 1.8 pairing. */
    private static boolean isVanillaCompatible(Enchantment enc, Material mat) {
        if (enc.equals(Enchantment.DURABILITY)) {
            return mat.getMaxDurability() > 0 && mat != Material.ENCHANTED_BOOK;
        }
        if (mat == Material.BOW) {
            return enc.equals(Enchantment.ARROW_DAMAGE)
                    || enc.equals(Enchantment.ARROW_KNOCKBACK)
                    || enc.equals(Enchantment.ARROW_FIRE)
                    || enc.equals(Enchantment.ARROW_INFINITE);
        }
        if (mat == Material.FISHING_ROD) {
            return enc.equals(Enchantment.LUCK) || enc.equals(Enchantment.LURE);
        }
        String name = mat.name();
        boolean armor = name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
        if (armor) {
            return enc.equals(Enchantment.PROTECTION_ENVIRONMENTAL)
                    || enc.equals(Enchantment.PROTECTION_FIRE)
                    || enc.equals(Enchantment.PROTECTION_EXPLOSIONS)
                    || enc.equals(Enchantment.PROTECTION_PROJECTILE)
                    || enc.equals(Enchantment.PROTECTION_FALL)
                    || enc.equals(Enchantment.THORNS)
                    || enc.equals(Enchantment.OXYGEN)
                    || enc.equals(Enchantment.WATER_WORKER)
                    || enc.equals(Enchantment.DEPTH_STRIDER);
        }
        if (name.endsWith("_SWORD")) {
            return enc.equals(Enchantment.DAMAGE_ALL)
                    || enc.equals(Enchantment.DAMAGE_UNDEAD)
                    || enc.equals(Enchantment.DAMAGE_ARTHROPODS)
                    || enc.equals(Enchantment.KNOCKBACK)
                    || enc.equals(Enchantment.FIRE_ASPECT)
                    || enc.equals(Enchantment.LOOT_BONUS_MOBS);
        }
        boolean tool = name.endsWith("_PICKAXE") || name.endsWith("_AXE")
                || name.endsWith("_SPADE") || name.endsWith("_HOE") || mat == Material.SHEARS;
        if (tool) {
            return enc.equals(Enchantment.DIG_SPEED)
                    || enc.equals(Enchantment.SILK_TOUCH)
                    || enc.equals(Enchantment.LOOT_BONUS_BLOCKS);
        }
        return false;
    }
}
