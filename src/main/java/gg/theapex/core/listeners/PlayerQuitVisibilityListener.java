package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.hooks.LunarNametagHook;
import gg.theapex.core.utils.PlayerVisibilityUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Runs last on quit to schedule destroy of the disconnecting player's entity on all clients
 * after they have left the world (1.8 tracker can re-spawn a mid-air ghost on the quit tick).
 */
public class PlayerQuitVisibilityListener implements Listener {

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        ApexCore plugin = ApexCore.getInstance();
        LunarNametagHook.reset(player.getUniqueId());
        PlayerVisibilityUtil.onPlayerQuit(player, plugin);
        if (plugin != null && plugin.getMessageManager() != null) {
            plugin.getMessageManager().unload(player.getUniqueId());
        }
    }
}
