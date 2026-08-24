package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.hardpoint.HardpointEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kills the "yeet the defender off the point" meta: while a player stands on a
 * live capture zone (running KoTH / Conquest / Citadel, any outpost, active
 * Hardpoint), the Knockback enchant and Punch arrow extra knockback are
 * stripped before the server calculates velocity — only vanilla base-hit
 * knockback applies. Normal hits are completely untouched.
 */
public class CapKnockbackListener implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, Integer> pendingRestore = new ConcurrentHashMap<UUID, Integer>();

    public CapKnockbackListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        if (!isOnLiveCap(victim)) return;

        if (e.getDamager() instanceof Arrow) {
            Arrow arrow = (Arrow) e.getDamager();
            if (arrow.getKnockbackStrength() > 0) {
                arrow.setKnockbackStrength(0);
            }
            return;
        }

        if (e.getDamager() instanceof Player) {
            Player attacker = (Player) e.getDamager();
            ItemStack hand = attacker.getItemInHand();
            if (hand == null || hand.getType() == Material.AIR) return;
            int kbLevel = hand.getEnchantmentLevel(Enchantment.KNOCKBACK);
            if (kbLevel <= 0) return;

            hand.removeEnchantment(Enchantment.KNOCKBACK);
            pendingRestore.put(attacker.getUniqueId(), kbLevel);

            Bukkit.getScheduler().runTask(plugin, () -> {
                Integer level = pendingRestore.remove(attacker.getUniqueId());
                if (level == null || !attacker.isOnline()) return;
                ItemStack current = attacker.getItemInHand();
                if (current != null && current.getType() != Material.AIR
                        && current.getEnchantmentLevel(Enchantment.KNOCKBACK) == 0) {
                    current.addUnsafeEnchantment(Enchantment.KNOCKBACK, level);
                }
            });
        }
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
