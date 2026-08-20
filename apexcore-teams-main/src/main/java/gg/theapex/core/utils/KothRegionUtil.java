package gg.theapex.core.utils;

import com.sk89q.worldedit.Vector;
import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.Location;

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
}
