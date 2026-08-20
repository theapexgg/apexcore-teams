package gg.theapex.core.utils;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.entity.Player;

/**
 * Shared helper for checking whether a player is standing in the
 * WorldGuard "spawn" region. Mirrors the implementation in DonorFlightListener.
 */
public final class SpawnRegionUtil {

    private SpawnRegionUtil() {}

    public static boolean isInSpawn(Player player) {
        if (player == null) return false;

        /*
         * WorldGuard is a soft dependency for ApexCore. Some test servers do not
         * have it installed, so this helper must never hard-crash /event join.
         * When WorldGuard is missing or unavailable, allow the join instead of
         * blocking every event behind a region check that cannot be evaluated.
         */
        if (player.getServer().getPluginManager().getPlugin("WorldGuard") == null) {
            return true;
        }

        try {
            RegionManager rm = WGBukkit.getRegionManager(player.getWorld());
            if (rm == null) return true;
            ApplicableRegionSet set = rm.getApplicableRegions(player.getLocation());
            for (ProtectedRegion region : set) {
                if (region.getId().equalsIgnoreCase("spawn")) return true;
            }
        } catch (Throwable ignored) {
            return true;
        }
        return false;
    }
}
