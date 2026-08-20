package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

public class BackLocationListener implements Listener {

    private final ApexCore plugin;

    public BackLocationListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // Save location on death so /back returns to death spot
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        plugin.getBackManager().setLastLocation(p.getUniqueId(), p.getLocation());
    }

    // Save "from" location on plugin/command teleports (spawn, warp, etc.)
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        PlayerTeleportEvent.TeleportCause cause = e.getCause();
        if (cause != PlayerTeleportEvent.TeleportCause.COMMAND
                && cause != PlayerTeleportEvent.TeleportCause.PLUGIN) return;

        Location from = e.getFrom();
        Location to = e.getTo();
        if (to == null || from.getWorld() == null) return;

        // Only save if it's a meaningful distance (avoids noise from minor corrections)
        if (!from.getWorld().equals(to.getWorld()) || from.distanceSquared(to) > 25) {
            plugin.getBackManager().setLastLocation(e.getPlayer().getUniqueId(), from);
        }
    }
}
