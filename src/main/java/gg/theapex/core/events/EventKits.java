package gg.theapex.core.events;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;

/**
 * Shared kit applied to FFA and TDM mini-game participants.
 * Centralised here so both modes are guaranteed to stay identical.
 */
public final class EventKits {

    private EventKits() {}

    /**
     * Diamond PvP kit tuned for longer fights: Prot II armor, extra gapples,
     * splash heals. No Sharpness — extra sword damage would shorten TTK again.
     */
    public static void applyStandardPvpKit(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[]{
                armor(Material.DIAMOND_BOOTS, true),
                armor(Material.DIAMOND_LEGGINGS, false),
                armor(Material.DIAMOND_CHESTPLATE, false),
                armor(Material.DIAMOND_HELMET, false)
        });

        Potion speed = new Potion(PotionType.SPEED, 2);
        speed.setSplash(false);

        Potion heal = new Potion(PotionType.INSTANT_HEAL, 2);
        heal.setSplash(true);

        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addEnchantment(Enchantment.DURABILITY, 2);

        ItemStack bow = new ItemStack(Material.BOW);
        bow.addEnchantment(Enchantment.DURABILITY, 2);

        p.getInventory().setItem(0, sword);
        p.getInventory().setItem(1, bow);
        p.getInventory().setItem(2, new ItemStack(Material.FISHING_ROD));
        p.getInventory().setItem(3, new ItemStack(Material.GOLDEN_APPLE, 16));
        p.getInventory().setItem(4, heal.toItemStack(6));
        p.getInventory().setItem(5, speed.toItemStack(3));
        p.getInventory().setItem(6, new ItemStack(Material.COOKED_BEEF, 64));
        p.getInventory().setItem(8, new ItemStack(Material.ARROW, 48));
        p.updateInventory();
    }

    /** Light Relic kit: iron sword, bow, four arrows, compass to the Relic. No armor, no gapples. */
    public static void applyRelicKit(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.getInventory().setItem(0, new ItemStack(Material.IRON_SWORD));
        p.getInventory().setItem(1, new ItemStack(Material.BOW));
        p.getInventory().setItem(7, new ItemStack(Material.COMPASS));
        p.getInventory().setItem(8, new ItemStack(Material.ARROW, 4));
        p.updateInventory();
    }

    private static ItemStack armor(Material material, boolean featherFalling) {
        ItemStack item = new ItemStack(material);
        item.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 2);
        item.addEnchantment(Enchantment.DURABILITY, 2);
        if (featherFalling) {
            item.addEnchantment(Enchantment.PROTECTION_FALL, 2);
        }
        return item;
    }
}
