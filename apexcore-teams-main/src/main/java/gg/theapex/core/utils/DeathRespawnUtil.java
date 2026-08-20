package gg.theapex.core.utils;



import gg.theapex.core.ApexCore;

import net.minecraft.server.v1_8_R3.EntityPlayer;

import net.minecraft.server.v1_8_R3.PacketPlayOutEntityEquipment;

import net.minecraft.server.v1_8_R3.PacketPlayOutEntityStatus;

import org.bukkit.Bukkit;

import org.bukkit.Material;

import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;

import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;

import org.bukkit.entity.Player;

import org.bukkit.inventory.ItemStack;



/**

 * Death visuals and optional auto-respawn timing (OITC only).

 */

public final class DeathRespawnUtil {



    private static final String CONFIG_PATH = "death.forced-respawn-delay-ticks";

    /** OITC auto-respawn only — normal/duel deaths use vanilla respawn + death screen. */

    private static final int DEFAULT_OITC_AUTO_RESPAWN_TICKS = 40;

    /** Re-broadcast death pose while victim is still on the death screen (Carbon needs multiple sends). */

    private static final int[] DEATH_POSE_DELAYS = {1, 3, 5, 10};

    /** 1.8 player equipment slots: 0 = hand, 1-4 = boots/legs/chest/helmet. */

    private static final int[] EQUIPMENT_SLOTS = {0, 1, 2, 3, 4};



    private DeathRespawnUtil() {}



    /**

     * Re-broadcasts the vanilla death fall pose (status byte 3) on several ticks so Carbon

     * clients reliably see the body. Also clears equipment on the corpse model — without that,

     * clients keep rendering dropped armor/sword on the dead player (4 armor + 1 sword ghosts).

     * Safe to call from {@code PlayerDeathEvent} MONITOR.

     */

    public static void playDeathAnimation(ApexCore plugin, Player player) {

        if (plugin == null || player == null) return;

        for (int delay : DEATH_POSE_DELAYS) {

            Bukkit.getScheduler().runTaskLater(plugin, () -> broadcastDeathAnimation(player), delay);

        }

    }



    private static void broadcastDeathAnimation(Player player) {

        if (player == null || !player.isOnline() || !player.isDead()) return;

        try {

            EntityPlayer handle = ((CraftPlayer) player).getHandle();

            int entityId = handle.getId();

            broadcastClearedEquipment(player, entityId);



            PacketPlayOutEntityStatus packet = new PacketPlayOutEntityStatus(handle, (byte) 3);

            for (Player viewer : player.getWorld().getPlayers()) {

                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);

            }

        } catch (Throwable ignored) {

            // NMS unavailable — vanilla death still applies when respawn is not forced.

        }

    }



    /**

     * Tells every viewer to strip hand + armor from the dead player entity. Death drops are

     * separate Item entities; if the corpse still shows gear, pickup clears inventory but the

     * floor keeps phantom 3D armor/sword renders until relog.

     */

    private static void broadcastClearedEquipment(Player player, int entityId) {

        net.minecraft.server.v1_8_R3.ItemStack empty = CraftItemStack.asNMSCopy(new ItemStack(Material.AIR));

        for (int slot : EQUIPMENT_SLOTS) {

            PacketPlayOutEntityEquipment packet = new PacketPlayOutEntityEquipment(entityId, slot, empty);

            for (Player viewer : player.getWorld().getPlayers()) {

                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);

            }

        }

    }



    /** Delay before OITC {@code spigot().respawn()} (auto-respawn arenas only). */

    public static int getOitcAutoRespawnDelayTicks(ApexCore plugin) {

        int ticks = plugin.getConfig().getInt(CONFIG_PATH, DEFAULT_OITC_AUTO_RESPAWN_TICKS);

        if (ticks < 1) return 1;

        if (ticks > 200) return 200;

        return ticks;

    }

}


