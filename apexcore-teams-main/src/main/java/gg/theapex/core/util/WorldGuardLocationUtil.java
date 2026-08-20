package gg.theapex.core.util;

import com.sk89q.worldedit.BlockVector;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Picks random floor locations inside a WorldGuard region (same heuristics as envoy chests).
 * Main thread only.
 */
public final class WorldGuardLocationUtil {

    private WorldGuardLocationUtil() {
    }

    /**
     * @param worldGuard WorldGuard Bukkit plugin instance, or null
     * @return list of block centers (air block with solid non-fluid ground below), or empty
     */
    public static List<Location> collectAirAboveSolid(WorldGuardPlugin worldGuard, World world, String regionName) {
        if (worldGuard == null || world == null || regionName == null || regionName.isEmpty()) {
            return Collections.emptyList();
        }
        RegionManager rm = worldGuard.getRegionManager(world);
        if (rm == null) return Collections.emptyList();
        ProtectedRegion region = rm.getRegion(regionName);
        if (region == null) return Collections.emptyList();

        BlockVector min = region.getMinimumPoint();
        BlockVector max = region.getMaximumPoint();
        List<Location> candidates = new ArrayList<>();
        for (int x = min.getBlockX(); x <= max.getBlockX(); x += 2) {
            for (int z = min.getBlockZ(); z <= max.getBlockZ(); z += 2) {
                for (int y = Math.min(255, max.getBlockY()); y >= Math.max(1, min.getBlockY()); y--) {
                    Block candidate = world.getBlockAt(x, y, z);
                    Block below = world.getBlockAt(x, y - 1, z);
                    if (candidate.getType() == Material.AIR
                            && below.getType() != Material.AIR
                            && below.getType() != Material.WATER
                            && below.getType() != Material.STATIONARY_WATER
                            && below.getType() != Material.LEAVES
                            && below.getType() != Material.LEAVES_2) {
                        candidates.add(candidate.getLocation());
                        break;
                    }
                }
            }
        }
        return candidates;
    }

    /**
     * Picks one random location from candidates, or null if empty.
     */
    public static Location pickOne(List<Location> candidates, Random random) {
        if (candidates == null || candidates.isEmpty()) return null;
        return candidates.get(random.nextInt(candidates.size())).clone();
    }

    public static Location pickOne(List<Location> candidates) {
        return pickOne(candidates, ThreadLocalRandom.current());
    }
}
