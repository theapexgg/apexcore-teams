package gg.theapex.core.utils;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.hardpoint.HardpointEvent;
import org.bukkit.entity.Player;

/**
 * Shared definition of a live capture point: outpost plates, running KoTH /
 * Citadel / Clash, active Hardpoint, and a live DTC core.
 */
public final class LiveCaptureZones {

    private LiveCaptureZones() {}

    public static boolean isOnLiveCap(ApexCore plugin, Player player) {
        if (plugin == null || player == null || !player.isOnline()) return false;
        try {
            if (plugin.getKothManager() != null) {
                KothEvent koth = plugin.getKothManager().getActiveKoth();
                if (koth != null && koth.isOnLiveCap(player)) return true;
            }
            if (plugin.getOutpostManager() != null
                    && plugin.getOutpostManager().isInsideOutpostRegion(player)) {
                return true;
            }
            if (plugin.getHardpointManager() != null && plugin.getHardpointManager().isActive()) {
                HardpointEvent hp = plugin.getHardpointManager().getActiveEvent();
                if (hp != null && hp.isPlayerInActiveZone(player)) return true;
            }
            if (plugin.getDTCManager() != null && plugin.getDTCManager().isOnLiveCap(player)) {
                return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }
}
