package gg.theapex.core.events;

import org.bukkit.Material;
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

    /** Full diamond PvP kit: sword, bow, rod, gapples, food, speed II potion, arrows. */
    public static void applyStandardPvpKit(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[]{
                new ItemStack(Material.DIAMOND_BOOTS),
                new ItemStack(Material.DIAMOND_LEGGINGS),
                new ItemStack(Material.DIAMOND_CHESTPLATE),
                new ItemStack(Material.DIAMOND_HELMET)
        });
        Potion speed = new Potion(PotionType.SPEED, 2);
        speed.setSplash(false);
        p.getInventory().addItem(
                new ItemStack(Material.DIAMOND_SWORD),
                new ItemStack(Material.BOW),
                new ItemStack(Material.FISHING_ROD),
                new ItemStack(Material.GOLDEN_APPLE, 8),
                new ItemStack(Material.COOKED_BEEF, 64),
                speed.toItemStack(2),
                new ItemStack(Material.ARROW, 32)
        );
        p.updateInventory();
    }
}
