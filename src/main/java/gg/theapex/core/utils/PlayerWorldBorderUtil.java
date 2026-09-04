package gg.theapex.core.utils;

import net.minecraft.server.v1_8_R3.PacketPlayOutWorldBorder;
import net.minecraft.server.v1_8_R3.WorldBorder;
import org.bukkit.Location;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;

/**
 * Per-player 1.8 world-border packets. Does not touch {@code World.getWorldBorder()}.
 */
public final class PlayerWorldBorderUtil {

    private PlayerWorldBorderUtil() {}

    public static void show(Player player, Location center, double diameter, int warningBlocks) {
        if (player == null || !player.isOnline() || center == null) return;
        try {
            WorldBorder fake = newBorder(center, Math.max(1.0D, diameter), warningBlocks);
            send(player, fake, PacketPlayOutWorldBorder.EnumWorldBorderAction.INITIALIZE);
        } catch (Throwable ignored) {
        }
    }

    public static void lerp(Player player, Location center, double fromDiameter, double toDiameter, long millis) {
        if (player == null || !player.isOnline() || center == null) return;
        try {
            WorldBorder fake = newBorder(center, Math.max(1.0D, toDiameter), 5);
            fake.transitionSizeBetween(Math.max(1.0D, fromDiameter), Math.max(1.0D, toDiameter), Math.max(1L, millis));
            send(player, fake, PacketPlayOutWorldBorder.EnumWorldBorderAction.LERP_SIZE);
        } catch (Throwable ignored) {
        }
    }

    public static void restore(Player player) {
        if (player == null || !player.isOnline() || player.getWorld() == null) return;
        try {
            WorldBorder real = ((CraftWorld) player.getWorld()).getHandle().getWorldBorder();
            send(player, real, PacketPlayOutWorldBorder.EnumWorldBorderAction.INITIALIZE);
        } catch (Throwable ignored) {
        }
    }

    private static WorldBorder newBorder(Location center, double diameter, int warningBlocks) {
        WorldBorder fake = new WorldBorder();
        fake.setCenter(center.getX(), center.getZ());
        fake.setSize(diameter);
        fake.setWarningDistance(Math.max(0, warningBlocks));
        fake.setWarningTime(15);
        fake.setDamageAmount(0.0D);
        fake.setDamageBuffer(0.0D);
        return fake;
    }

    private static void send(Player player, WorldBorder border, PacketPlayOutWorldBorder.EnumWorldBorderAction action) {
        PacketPlayOutWorldBorder packet = new PacketPlayOutWorldBorder(border, action);
        ((CraftPlayer) player).getHandle().playerConnection.sendPacket(packet);
    }
}
