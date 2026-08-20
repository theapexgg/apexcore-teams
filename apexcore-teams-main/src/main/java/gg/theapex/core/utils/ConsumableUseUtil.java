package gg.theapex.core.utils;

import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.Item;
import net.minecraft.server.v1_8_R3.ItemFood;
import net.minecraft.server.v1_8_R3.ItemPotion;
import net.minecraft.server.v1_8_R3.Items;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityMetadata;
import org.bukkit.Material;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * NMS helpers to start eat/drink when vanilla entity-interact would block item use
 * (crosshair on a player within ~3 blocks).
 */
public final class ConsumableUseUtil {

    private ConsumableUseUtil() {}

    public static boolean isMainHandConsumable(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        Material type = item.getType();
        if (type == Material.POTION || type == Material.MILK_BUCKET) return true;
        return type.isEdible();
    }

    /** True when the player is mid-vanilla eat/drink (raised hand / item in use). */
    public static boolean isMidItemUse(Player player) {
        if (player == null || !player.isOnline()) return false;
        try {
            return ((CraftPlayer) player).getHandle().bS();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Keeps server-side eat/drink progress when the client sends use-entity packets.
     *
     * @param allowEnchantedGoldenApple when false, god apples are not started via vanilla eat
     * @return true if the packet should be swallowed (use started or resynced)
     */
    public static boolean tryStartUsing(Player player, boolean allowEnchantedGoldenApple) {
        if (player == null || !player.isOnline()) return false;

        ItemStack hand = player.getItemInHand();
        if (!isMainHandConsumable(hand)) return false;
        if (!allowEnchantedGoldenApple && StackableItemUtil.isEnchantedGoldenApple(hand)) return false;

        try {
            EntityPlayer handle = ((CraftPlayer) player).getHandle();
            if (handle.bS()) {
                resyncItemUseAnimation(handle);
                return true;
            }

            net.minecraft.server.v1_8_R3.ItemStack nms = CraftItemStack.asNMSCopy(hand);
            if (nms == null) return false;

            Item nmsItem = nms.getItem();
            if (!(nmsItem instanceof ItemFood)
                    && !(nmsItem instanceof ItemPotion)
                    && nmsItem != Items.MILK_BUCKET) {
                return false;
            }

            if (nmsItem.d(nms) <= 0) return false;

            // Full vanilla item-use path (same as right-click air).
            nmsItem.a(nms, handle.world, handle);
            return handle.bS();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean tryStartUsing(Player player) {
        return tryStartUsing(player, true);
    }

    /** Resync raised-hand metadata after client-side use-entity flicker. */
    public static void resyncItemUseAnimation(EntityPlayer handle) {
        if (handle == null) return;
        handle.f(true);
        handle.playerConnection.sendPacket(
                new PacketPlayOutEntityMetadata(handle.getId(), handle.getDataWatcher(), true));
    }
}
