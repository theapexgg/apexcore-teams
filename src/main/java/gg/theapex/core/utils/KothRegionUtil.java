package gg.theapex.core.utils;

import com.sk89q.worldedit.Vector;
import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * WorldGuard helpers for KoTH / Conquest admin setup (1.8 WG 6.x).
 */
public final class KothRegionUtil {

    private KothRegionUtil() {}

    /**
     * Highest-priority non-{@code __global__} region containing the block, or null.
     */
    public static String highestPriorityRegionIdAt(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        RegionManager rm = WGBukkit.getRegionManager(loc.getWorld());
        if (rm == null) return null;
        Vector pt = new Vector(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        ApplicableRegionSet set = rm.getApplicableRegions(pt);
        if (set == null) return null;
        ProtectedRegion best = null;
        for (ProtectedRegion r : set) {
            if (r == null || "__global__".equalsIgnoreCase(r.getId())) continue;
            if (best == null || r.getPriority() > best.getPriority()) best = r;
        }
        return best != null ? best.getId() : null;
    }

    /**
     * All non-global regions at the block, highest priority first (for admin disambiguation).
     */
    public static List<String> listRegionIdsAt(Location loc) {
        if (loc == null || loc.getWorld() == null) return Collections.emptyList();
        RegionManager rm = WGBukkit.getRegionManager(loc.getWorld());
        if (rm == null) return Collections.emptyList();
        Vector pt = new Vector(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        ApplicableRegionSet set = rm.getApplicableRegions(pt);
        if (set == null) return Collections.emptyList();
        List<ProtectedRegion> regs = new ArrayList<>();
        for (ProtectedRegion r : set) {
            if (r != null && !"__global__".equalsIgnoreCase(r.getId())) regs.add(r);
        }
        regs.sort(Comparator.comparingInt(ProtectedRegion::getPriority).reversed());
        List<String> out = new ArrayList<>(regs.size());
        for (ProtectedRegion r : regs) {
            out.add(r.getId());
        }
        return out;
    }

    /**
     * Center of a named WorldGuard region in the given world, or null if missing.
     */
    public static Location centerOf(World world, String regionId) {
        if (world == null || regionId == null || regionId.isEmpty()) return null;
        RegionManager rm = WGBukkit.getRegionManager(world);
        if (rm == null) return null;
        ProtectedRegion region = rm.getRegion(regionId);
        if (region == null) return null;
        Vector min = region.getMinimumPoint();
        Vector max = region.getMaximumPoint();
        return new Location(world,
                (min.getX() + max.getX()) / 2.0,
                (min.getY() + max.getY()) / 2.0,
                (min.getZ() + max.getZ()) / 2.0);
    }

    /**
     * First loaded world that has this region ID, then its center. Player-safe (no WG ID leak).
     */
    public static Location centerOf(String regionId) {
        if (regionId == null || regionId.isEmpty()) return null;
        for (World world : Bukkit.getWorlds()) {
            Location c = centerOf(world, regionId);
            if (c != null) return c;
        }
        return null;
    }
}
