package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.event.player.PlayerJoinEvent;
import org.spigotmc.event.player.PlayerSpawnLocationEvent;

public class SpawnListener implements Listener {

    private final ApexCore plugin;

    public SpawnListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAsyncLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() == AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            try {
                // FIXED: Now passing both arguments to match PlayerDataManager
                plugin.getPlayerDataManager().loadProfile(e.getUniqueId(), e.getName());
            } catch (Exception ex) {
                plugin.getLogger().severe("Async Profile Load failed for " + e.getName());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawnLoc(PlayerSpawnLocationEvent e) {
        if (!plugin.getPlayerDataManager().hasPlayedBefore(e.getPlayer().getUniqueId())) {
            Location spawn = resolveFirstJoinSpawn();
            if (spawn != null) e.setSpawnLocation(spawn);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!plugin.getPlayerDataManager().hasPlayedBefore(p.getUniqueId())) {
            Location spawn = resolveFirstJoinSpawn();
            if (spawn == null) return;
            // Re-apply next tick so vanilla spawn spread / chunk edge cases cannot offset first joins.
            new BukkitRunnable() {
                @Override
                public void run() {
                    if (p.isOnline()) p.teleport(spawn);
                }
            }.runTaskLater(plugin, 1L);
        }
    }

    /** Same point as /spawn — not the separate events.yml lobby marker. */
    private Location resolveFirstJoinSpawn() {
        if (plugin.getSpawnManager() == null) return null;
        Location spawn = plugin.getSpawnManager().getSpawnLocation();
        if (spawn == null || spawn.getWorld() == null) return null;
        return spawn.clone();
    }
}