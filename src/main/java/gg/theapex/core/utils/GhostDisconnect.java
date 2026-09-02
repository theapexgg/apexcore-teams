package gg.theapex.core.utils;

import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;

/**
 * Drop a connection without a kick packet so the client looks like a timeout.
 */
public final class GhostDisconnect {

    private GhostDisconnect() {
    }

    public static void disconnect(Player player) {
        if (player == null || !player.isOnline()) return;
        try {
            ((CraftPlayer) player).getHandle().playerConnection.networkManager.channel.close();
        } catch (Throwable ignored) {
            player.kickPlayer("");
        }
    }
}
