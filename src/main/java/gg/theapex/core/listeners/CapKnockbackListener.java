package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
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
 * live capture zone (running KoTH / Citadel / Clash, any outpost, active
 * Hardpoint, live DTC core), Punch/KB extra knockback is stripped before
 * velocity is applied. Normal hits are untouched.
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
        if (!gg.theapex.core.utils.LiveCaptureZones.isOnLiveCap(plugin, victim)) return;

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

}
