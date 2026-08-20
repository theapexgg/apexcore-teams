package gg.theapex.core.utils;

import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.ItemFood;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Instant enchanted golden apple consumption ({@code combat.cage-instant-god-apple}).
 * Skips the eat animation so cage melee cannot cancel the gap.
 */
public final class GodAppleUtil {

    private GodAppleUtil() {}

    public static void clearItemUseState(Player player) {
        if (player == null || !player.isOnline()) return;
        try {
            EntityPlayer handle = ((CraftPlayer) player).getHandle();
            handle.bV(); // clearActiveItem — also resets raised-hand via f(false)
        } catch (Throwable ignored) {
        }
    }

    /**
     * Applies enchanted golden apple effects immediately via NMS ({@link ItemFood#b}).
     *
     * @return true if an apple was consumed
     */
    public static boolean instantConsume(Player player) {
        if (player == null || !player.isOnline()) return false;

        ItemStack hand = player.getItemInHand();
        if (!StackableItemUtil.isEnchantedGoldenApple(hand)) return false;

        try {
            EntityPlayer handle = ((CraftPlayer) player).getHandle();
            clearItemUseState(player);

            net.minecraft.server.v1_8_R3.ItemStack nms = CraftItemStack.asNMSCopy(hand);
            if (nms == null || !(nms.getItem() instanceof ItemFood)) return false;

            ItemFood food = (ItemFood) nms.getItem();
            net.minecraft.server.v1_8_R3.ItemStack remaining = food.b(nms, handle.world, handle);

            ItemStack bukkitRemaining;
            if (remaining == null || remaining.count <= 0) {
                bukkitRemaining = new ItemStack(Material.AIR);
            } else {
                bukkitRemaining = CraftItemStack.asBukkitCopy(remaining);
            }

            player.setItemInHand(bukkitRemaining);
            clearItemUseState(player);
            player.playSound(player.getLocation(), Sound.BURP, 1.0F, 1.0F);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
