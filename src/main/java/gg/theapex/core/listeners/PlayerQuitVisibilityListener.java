package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.PlayerVisibilityUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Runs last on quit to force-destroy the disconnecting player's entity on all clients,
 * fixing 1.8 ghost models after {@code hidePlayer} (duel spectators, vanished staff).
 */
public class PlayerQuitVisibilityListener implements Listener {

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        ApexCore plugin = ApexCore.getInstance();
        PlayerVisibilityUtil.onPlayerQuit(player, plugin);
        if (plugin != null && plugin.getMessageManager() != null) {
            plugin.getMessageManager().unload(player.getUniqueId());
        }
    }
}
