package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Staff toggle via {@code /combatdebug death} — logs drop counts vs ground entities after death.
 */
public class DeathDropDebugListener implements Listener {

    private static final Set<UUID> DEBUG_STAFF = new HashSet<UUID>();

    private final ApexCore plugin;

    public DeathDropDebugListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static boolean toggleDebug(UUID uuid) {
        if (DEBUG_STAFF.contains(uuid)) {
            DEBUG_STAFF.remove(uuid);
            return false;
        }
        DEBUG_STAFF.add(uuid);
        return true;
    }

    public static boolean isDebugging(UUID uuid) {
        return DEBUG_STAFF.contains(uuid);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeathLowest(PlayerDeathEvent event) {
        if (!hasDebuggerNearby(event.getEntity())) return;
        Player victim = event.getEntity();
        int invSlots = countNonAir(victim.getInventory().getContents())
                + countNonAir(victim.getInventory().getArmorContents());
        victim.setMetadata("apex_death_debug_inv", new org.bukkit.metadata.FixedMetadataValue(plugin, invSlots));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeathMonitor(PlayerDeathEvent event) {
        if (!hasDebuggerNearby(event.getEntity())) return;

        Player victim = event.getEntity();
        int invSlots = 0;
        if (victim.hasMetadata("apex_death_debug_inv")) {
            invSlots = victim.getMetadata("apex_death_debug_inv").get(0).asInt();
            victim.removeMetadata("apex_death_debug_inv", plugin);
        }
        int dropCount = event.getDrops().size();
        final int capturedInvSlots = invSlots;
        final int capturedDropCount = dropCount;

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            int groundItems = countNearbyItems(victim.getLocation(), 4.0);
            String msg = ChatUtil.color("&6[DeathDebug] &7" + victim.getName()
                    + " invSlots=" + capturedInvSlots
                    + " drops=" + capturedDropCount
                    + " groundItems@5t=" + groundItems);
            for (Player p : victim.getWorld().getPlayers()) {
                if (p.hasPermission("apex.admin") && DEBUG_STAFF.contains(p.getUniqueId())) {
                    p.sendMessage(msg);
                }
            }
        }, 5L);
    }

    private boolean hasDebuggerNearby(Player victim) {
        if (DEBUG_STAFF.isEmpty()) return false;
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!DEBUG_STAFF.contains(online.getUniqueId())) continue;
            if (!online.hasPermission("apex.admin")) continue;
            if (online.getWorld().equals(victim.getWorld())
                    && online.getLocation().distanceSquared(victim.getLocation()) <= 64 * 64) {
                return true;
            }
        }
        return false;
    }

    private static int countNearbyItems(org.bukkit.Location loc, double radius) {
        if (loc == null || loc.getWorld() == null) return 0;
        int count = 0;
        for (Entity entity : loc.getWorld().getNearbyEntities(loc, radius, radius, radius)) {
            if (entity instanceof Item) count++;
        }
        return count;
    }

    private static int countNonAir(ItemStack[] stacks) {
        if (stacks == null) return 0;
        int n = 0;
        for (ItemStack stack : stacks) {
            if (stack != null && stack.getType() != Material.AIR) n++;
        }
        return n;
    }
}
