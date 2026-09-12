package gg.theapex.core.util;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.flags.DefaultFlag;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Blocks combat pet activation (right-click use) in configured WorldGuard regions
 * and/or wherever WG {@code pvp} is DENY. Upgrade / repair work everywhere (including spawn).
 */
public final class PetUseRegionUtil {

    private static final List<String> DEFAULT_BLOCKED_IDS = Arrays.asList(
            "spawn", "safezone", "lobby", "shop", "box", "warp"
    );

    private PetUseRegionUtil() {}

    public static boolean isActivationBlocked(Plugin plugin, Location loc) {
        if (loc == null || loc.getWorld() == null) return false;

        // Series pads run Apex specials — the live arena never counts as a safe zone,
        // even if the pad region inherits pvp-deny.
        if (plugin instanceof gg.theapex.core.ApexCore) {
            gg.theapex.core.ApexCore core = (gg.theapex.core.ApexCore) plugin;
            if (core.getSeriesManager() != null && core.getSeriesManager().isLiveArenaLocation(loc)) {
                return false;
            }
        }

        ApplicableRegionSet set = getApplicableRegions(loc);
        if (set == null) return false;

        Set<String> blockedIds = blockedRegionIds(plugin);
        for (ProtectedRegion region : set) {
            if (region == null) continue;
            String id = region.getId().toLowerCase(Locale.ROOT);
            if (blockedIds.contains(id)) return true;
        }

        if (plugin.getConfig().getBoolean("pets.respect-worldguard-pvp-deny", true)) {
            try {
                StateFlag.State pvp = set.queryState(null, DefaultFlag.PVP);
                if (pvp == StateFlag.State.DENY) return true;
            } catch (Exception ignored) {
                // Older WG builds — fall back to region-id list only
            }
        }

        return false;
    }

    public static boolean isActivationBlocked(Plugin plugin, Player player) {
        return player != null && isActivationBlocked(plugin, player.getLocation());
    }

    /** @return {@code true} if activation is blocked and the player was notified */
    public static boolean checkAndNotifyBlocked(Plugin plugin, Player player) {
        if (player == null || !isActivationBlocked(plugin, player.getLocation())) return false;
        notifyBlocked(player);
        return true;
    }

    public static void notifyBlocked(Player player) {
        player.sendMessage(ChatUtil.color(
                "&c&lPET &8» &7You cannot use combat pets in &fspawn &7or other safe zones."));
        TitleUtils.sendActionBar(player, ChatUtil.color("&cPets disabled here — enter the Warzone"));
        player.playSound(player.getLocation(), Sound.VILLAGER_NO, 0.8f, 1f);
    }

    private static ApplicableRegionSet getApplicableRegions(Location loc) {
        try {
            RegionManager rm = WGBukkit.getRegionManager(loc.getWorld());
            if (rm != null) return rm.getApplicableRegions(loc);
        } catch (Exception ignored) {
        }

        try {
            Plugin wgPl = Bukkit.getPluginManager().getPlugin("WorldGuard");
            if (wgPl instanceof WorldGuardPlugin) {
                RegionManager rm = ((WorldGuardPlugin) wgPl).getRegionManager(loc.getWorld());
                if (rm != null) return rm.getApplicableRegions(loc);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static Set<String> blockedRegionIds(Plugin plugin) {
        Set<String> out = new HashSet<>();
        List<String> fromConfig = plugin.getConfig().getStringList("pets.block-use-in-regions");
        if (fromConfig != null) {
            for (String s : fromConfig) {
                if (s == null || s.isEmpty()) continue;
                out.add(s.toLowerCase(Locale.ROOT).trim());
            }
        }
        if (out.isEmpty()) {
            for (String s : DEFAULT_BLOCKED_IDS) out.add(s);
        }
        return out;
    }
}
