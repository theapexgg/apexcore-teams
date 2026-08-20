package gg.theapex.core.utils;



import net.minecraft.server.v1_8_R3.PacketPlayOutEntityDestroy;

import org.bukkit.Location;

import org.bukkit.World;

import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;

import org.bukkit.entity.Entity;

import org.bukkit.entity.Item;

import org.bukkit.entity.Player;



import java.util.ArrayList;

import java.util.List;



/**

 * Removes stray ground items from arenas and force-destroys them on every client in the world.

 *

 * <p>In 1.8 a plain {@code entity.remove()} relies on the entity tracker to deliver the destroy

 * packet on a later tick. When that removal races with the end-of-match teleport (or the arena

 * chunk unloading once everyone leaves), the destroy packet can be dropped and the client keeps

 * rendering a "ghost" item it can never pick up. Sending the destroy packet explicitly guarantees

 * the client clears the render regardless of tracker timing.

 */

public final class GroundItemCleanupUtil {



    private GroundItemCleanupUtil() {}



    /**

     * Removes every {@link Item} entity within {@code radius} of {@code center} and tells all

     * players in that world to destroy them, clearing any lingering client-side ghost renders.

     *

     * @return number of ground items removed

     */

    public static int clearGroundItems(Location center, double radius) {

        if (center == null || center.getWorld() == null) return 0;



        List<Item> items = new ArrayList<Item>();

        List<Integer> ids = new ArrayList<Integer>();

        for (Entity entity : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {

            if (entity instanceof Item) {

                items.add((Item) entity);

                ids.add(entity.getEntityId());

            }

        }

        if (items.isEmpty()) return 0;



        for (Item item : items) {

            item.remove();

        }



        broadcastEntityDestroy(center.getWorld(), toArray(ids));

        return items.size();

    }



    public static void broadcastEntityDestroy(World world, int... entityIds) {

        if (world == null || entityIds == null || entityIds.length == 0) return;

        try {

            PacketPlayOutEntityDestroy packet = new PacketPlayOutEntityDestroy(entityIds);

            for (Player viewer : world.getPlayers()) {

                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);

            }

        } catch (Throwable ignored) {

            // NMS unavailable — server-side state still applies.

        }

    }



    private static int[] toArray(List<Integer> ids) {

        int[] idArray = new int[ids.size()];

        for (int i = 0; i < ids.size(); i++) idArray[i] = ids.get(i);

        return idArray;

    }

}


