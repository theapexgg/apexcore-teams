package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.hardpoint.HardpointEvent;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kills the "yeet the defender off the point" meta: while a player stands on a
 * live capture zone (running KoTH / Conquest / Citadel, any outpost, active
 * Hardpoint), Punch arrows and Knockback hits are clamped down to vanilla
 * base-hit knockback. Normal hits are untouched — only the enchant extra goes.
 */
public class CapKnockbackListener implements Listener {

    /** Velocity applied within this window of a flagged hit gets clamped. */
    private static final long DAMPEN_WINDOW_MS = 150L;
    /** Roughly vanilla base-hit knockback magnitudes. */
    private static final double MAX_HORIZONTAL = 0.4;
    private static final double MAX_VERTICAL = 0.4;

    private final ApexCore plugin;
    private final Map<UUID, Long> pendingDampen = new ConcurrentHashMap<UUID, Long>();

    public CapKnockbackListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();

        if (!hasEnchantKnockback(e)) return;
        if (!isOnLiveCap(victim)) return;

        pendingDampen.put(victim.getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onVelocity(PlayerVelocityEvent e) {
        Long flagged = pendingDampen.remove(e.getPlayer().getUniqueId());
        if (flagged == null || System.currentTimeMillis() - flagged > DAMPEN_WINDOW_MS) return;

        Vector v = e.getVelocity().clone();
        double horizontal = Math.sqrt(v.getX() * v.getX() + v.getZ() * v.getZ());
        if (horizontal > MAX_HORIZONTAL) {
            double scale = MAX_HORIZONTAL / horizontal;
            v.setX(v.getX() * scale);
            v.setZ(v.getZ() * scale);
        }
        if (v.getY() > MAX_VERTICAL) {
            v.setY(MAX_VERTICAL);
        }
        e.setVelocity(v);
    }

    /** Punch on the arrow, or Knockback on the attacker's held item. */
    private boolean hasEnchantKnockback(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Arrow) {
            return ((Arrow) e.getDamager()).getKnockbackStrength() > 0;
        }
        if (e.getDamager() instanceof Player) {
            ItemStack hand = ((Player) e.getDamager()).getItemInHand();
            return hand != null && hand.getEnchantmentLevel(Enchantment.KNOCKBACK) > 0;
        }
        return false;
    }

    private boolean isOnLiveCap(Player p) {
        try {
            if (plugin.getKothManager() != null) {
                KothEvent koth = plugin.getKothManager().getActiveKoth();
                if (koth != null && koth.isOnLiveCap(p)) return true;
            }
            if (plugin.getOutpostManager() != null
                    && plugin.getOutpostManager().isInsideOutpostRegion(p)) {
                return true;
            }
            if (plugin.getHardpointManager() != null && plugin.getHardpointManager().isActive()) {
                HardpointEvent hp = plugin.getHardpointManager().getActiveEvent();
                if (hp != null && hp.isPlayerInActiveZone(p)) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }
}
