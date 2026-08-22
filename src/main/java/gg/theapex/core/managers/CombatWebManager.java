package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public class CombatWebManager {

    private final ApexCore plugin;
    private final Set<Location> activeWebs = new HashSet<>();
    private WorldGuardPlugin worldGuard;

    // Cooldown Data Structures
    private final Map<UUID, Long> rareCooldowns = new HashMap<>();

    // Normal Web "Burst" Logic
    private final Map<UUID, Long> normalPenaltyCooldowns = new HashMap<>();
    private final Map<UUID, LinkedList<Long>> normalWebHistory = new HashMap<>();

    // ✅ Allowed Regions (Lowercase)
    private static final Set<String> ALLOWED_REGIONS = new HashSet<>(Arrays.asList(
            "arena", "koth", "koth1", "end_area", "theforge", "thearsenal", "outpost_mint", "shrineoutpost"
    ));
    // ✅ Denied Regions (Explicit Spawn)
    private static final String SPAWN_REGION = "spawn";

    public CombatWebManager(ApexCore plugin) {
        this.plugin = plugin;
        setupWorldGuard();
    }

    private void setupWorldGuard() {
        Plugin wg = Bukkit.getServer().getPluginManager().getPlugin("WorldGuard");
        if (wg instanceof WorldGuardPlugin) {
            this.worldGuard = (WorldGuardPlugin) wg;
        }
    }

    /**
     * Places Combat Web(s) with cooldown logic and region checks.
     */
    public boolean spawnWeb(Player player, Location centerLocation, boolean isRare) {
        // ✅ 1. Region Check First (Fastest fail)
        if (!canPlaceInRegion(centerLocation)) {
            player.sendMessage(ChatColor.RED + "You cannot place Combat Webs here!");
            return false;
        }

        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        // --- Cooldown Logic ---
        if (isRare) {
            if (rareCooldowns.containsKey(uuid)) {
                long expireTime = rareCooldowns.get(uuid);
                if (now < expireTime) {
                    double timeLeft = (expireTime - now) / 1000.0;
                    player.sendMessage(ChatColor.RED + String.format("Rare Web cooldown: %.1fs", timeLeft));
                    return false;
                }
            }
        } else {
            // Check Normal Penalty
            if (normalPenaltyCooldowns.containsKey(uuid)) {
                long expireTime = normalPenaltyCooldowns.get(uuid);
                if (now < expireTime) {
                    double timeLeft = (expireTime - now) / 1000.0;
                    player.sendMessage(ChatColor.RED + String.format("Web cooldown active: %.1fs", timeLeft));
                    return false;
                }
            }

            // Check Burst History (3 webs in < 10 seconds)
            LinkedList<Long> history = normalWebHistory.getOrDefault(uuid, new LinkedList<>());

            // Prune old history
            while (!history.isEmpty() && (now - history.peekFirst() > 10000)) {
                history.pollFirst();
            }

            // Check limit
            if (history.size() >= 3) {
                normalPenaltyCooldowns.put(uuid, now + 18000); // 18s penalty
                normalWebHistory.remove(uuid);
                player.sendMessage(ChatColor.RED + "You are placing webs too fast! Cooldown activated");
                return false;
            }

            normalWebHistory.put(uuid, history);
        }

        // --- Placement Logic ---
        Block centerBlock = centerLocation.getBlock();
        if (centerBlock.getType() != Material.AIR && centerBlock.getType() != Material.LONG_GRASS) {
            return false;
        }

        Set<Location> placedLocations = new HashSet<>();
        boolean placedSuccessfully = false;

        if (isRare) {
            Set<Location> field = placeWebFloor(centerLocation, 3, true);
            if (!field.isEmpty()) {
                placedLocations.addAll(field);
                placedSuccessfully = true;
                rareCooldowns.put(uuid, now + 9000); // 9s cooldown
            }
        } else {
            // Single Logic
            centerBlock.setType(Material.WEB);
            activeWebs.add(centerLocation);
            placedLocations.add(centerLocation);
            placedSuccessfully = true;

            // Add to history ONLY on success
            normalWebHistory.get(uuid).add(now);
        }

        // Schedule removal
        if (!placedLocations.isEmpty()) {
            new BukkitRunnable() {
                @Override
                public void run() {
                    for (Location loc : placedLocations) {
                        removeWeb(loc);
                    }
                }
            }.runTaskLater(plugin, 60L); // 3 seconds
        }

        return placedSuccessfully;
    }

    /**
     * One-block-high cobweb floor ({@code size} x {@code size}). Never stacks upward.
     * Only replaces air / tall grass. {@code checkRegion} is for player-placed rare webs.
     */
    public Set<Location> placeWebFloor(Location centerLocation, int size, boolean checkRegion) {
        Set<Location> placed = new HashSet<Location>();
        if (centerLocation == null || size < 1) return placed;
        int min = -(size / 2);
        int max = min + size - 1;
        for (int x = min; x <= max; x++) {
            for (int z = min; z <= max; z++) {
                Location loc = centerLocation.clone().add(x, 0, z);
                Block block = loc.getBlock();
                if (block.getType() != Material.AIR && block.getType() != Material.LONG_GRASS) continue;
                if (checkRegion && !canPlaceInRegion(loc)) continue;
                block.setType(Material.WEB);
                activeWebs.add(loc);
                placed.add(loc);
            }
        }
        return placed;
    }

    public void scheduleWebRemoval(final Set<Location> placed, long ticks) {
        if (placed == null || placed.isEmpty()) return;
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Location loc : placed) {
                    removeWeb(loc);
                }
            }
        }.runTaskLater(plugin, ticks);
    }

    private boolean canPlaceInRegion(Location loc) {
        if (worldGuard == null) return true; // Fallback if WG missing

        RegionManager rm = worldGuard.getRegionManager(loc.getWorld());
        if (rm == null) return true;

        ApplicableRegionSet set = rm.getApplicableRegions(loc);
        if (set.size() == 0) return false; // Wilderness = No placement usually? Or allow? Assuming DENY wilderness for safety.

        boolean allowed = false;
        for (ProtectedRegion r : set) {
            String id = r.getId().toLowerCase();
            if (id.equals(SPAWN_REGION)) return false; // Hard deny spawn
            if (ALLOWED_REGIONS.contains(id)) allowed = true; // Soft allow
        }
        return allowed;
    }

    public void removeWeb(Location location) {
        if (!activeWebs.contains(location)) return;
        Block block = location.getBlock();
        if (block.getType() == Material.WEB) {
            block.setType(Material.AIR);
        }
        activeWebs.remove(location);
    }

    public boolean isCombatWeb(Block block) {
        return activeWebs.contains(block.getLocation());
    }

    public void cleanup() {
        for (Location loc : activeWebs) {
            Block block = loc.getBlock();
            if (block.getType() == Material.WEB) {
                block.setType(Material.AIR);
            }
        }
        activeWebs.clear();
        rareCooldowns.clear();
        normalPenaltyCooldowns.clear();
        normalWebHistory.clear();
    }
}
