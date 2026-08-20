package gg.theapex.core.listeners;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class DonorFlightListener implements Listener {

    private final ApexCore plugin;
    // Track who we actively allowed to fly so we don't spam checks on everyone
    private final Set<UUID> flyingDonors = new HashSet<>();

    // Configurable permission node - give this to donors!
    private static final String PERM_DONOR_FLY = "apex.mechanic.fly";
    private static final String PERM_ADMIN = "apex.admin";

    public DonorFlightListener(ApexCore plugin) {
        this.plugin = plugin;
        startFlightMonitor();
    }

    private void startFlightMonitor() {
        // Run every 10 ticks (0.5s) instead of 1 tick.
        // 1 tick is overkill for flight checking and wastes CPU on region lookups.
        new BukkitRunnable() {
            @Override
            public void run() {
                // RemoveIf returns true to remove the element from the set
                flyingDonors.removeIf(uuid -> {
                    Player p = Bukkit.getPlayer(uuid);

                    // Cleanup: Player went offline
                    if (p == null || !p.isOnline()) return true;

                    // Bypass: Admins in creative/spectator are ignored by this monitor
                    if (p.hasPermission(PERM_ADMIN) && p.getGameMode() != GameMode.SURVIVAL) return false;

                    // CHECK 1: Combat Tag (CRITICAL FIX)
                    // If they are tagged, we must FORCE disable flight immediately.
                    if (plugin.getCombatManager().isTagged(p)) {
                        disableFlight(p, "§cFlight disabled during combat!");
                        return true;
                    }

                    // CHECK 2: Region Check
                    // If they left spawn, disable flight.
                    if (!isInSpawnRegion(p)) {
                        disableFlight(p, "§cFlight disabled outside spawn!");
                        return true;
                    }

                    // Player is safe, allow them to stay in the set
                    return false;
                });
            }
        }.runTaskTimer(plugin, 20L, 10L);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerToggleFlight(PlayerToggleFlightEvent e) {
        Player p = e.getPlayer();

        // 1. Always allow Admin/Creative/Spec
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;

        // 2. Deny if Combat Tagged (CRITICAL)
        if (plugin.getCombatManager().isTagged(p)) {
            e.setCancelled(true);
            p.setFlying(false);
            p.setAllowFlight(false);
            p.sendMessage(ChatColor.RED + "§cYou cannot fly in combat!");
            return;
        }

        // 3. Deny if no permission
        if (!p.hasPermission(PERM_DONOR_FLY) && !p.hasPermission(PERM_ADMIN)) {
            e.setCancelled(true);
            return;
        }

        // 4. Deny if outside spawn
        if (!isInSpawnRegion(p)) {
            e.setCancelled(true);
            p.setFlying(false);
            p.setAllowFlight(false);
            p.sendMessage(ChatColor.RED + "§cFlight is only allowed in spawn.");
            return;
        }

        // 5. Allow
        flyingDonors.add(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        flyingDonors.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!p.hasPermission(PERM_ADMIN)) {
            p.setAllowFlight(false);
            p.setFlying(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (p.hasPermission(PERM_ADMIN)) return;

        String cmd = e.getMessage().toLowerCase();
        // Check strict start to prevent "/flyblah" exploits if any exist
        if (cmd.startsWith("/fly ") || cmd.equals("/fly")) {
            if (!isInSpawnRegion(p) || plugin.getCombatManager().isTagged(p)) {
                e.setCancelled(true);
                p.sendMessage(ChatColor.RED + "§cYou cannot toggle flight here or in combat.");
            }
        }
    }

    // --- Helpers ---

    private void disableFlight(Player p, String reason) {
        // Run on main thread to be safe if called from async contexts (though runnable is sync)
        p.setFlying(false);
        p.setAllowFlight(false);
        p.sendMessage(reason);
    }

    private boolean isInSpawnRegion(Player p) {
        try {
            RegionManager manager = WGBukkit.getRegionManager(p.getWorld());
            if (manager == null) return false;

            ApplicableRegionSet set = manager.getApplicableRegions(p.getLocation());
            // Fast check: Loop regions
            for (ProtectedRegion region : set) {
                if (region.getId().equalsIgnoreCase("spawn")) {
                    return true;
                }
            }
        } catch (Exception ex) {
            // Failsafe
        }
        return false;
    }
}
