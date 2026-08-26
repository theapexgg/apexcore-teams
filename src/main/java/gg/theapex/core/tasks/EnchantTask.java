package gg.theapex.core.tasks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.listeners.CombatEnchantListener;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * Slow safety net for passive enchant effects (AutoSpeed / Jump / Blaze).
 *
 * Armor changes are handled immediately from {@link CombatEnchantListener}
 * (join, inventory, interact). This timer only catches kit/crate/death paths
 * that skip those events — every 2s, not every 4 ticks.
 *
 * Registration:
 *   new EnchantTask(this, combatEnchantListener).runTaskTimer(this, 40L, 40L);
 */
public class EnchantTask extends BukkitRunnable {

    private final ApexCore plugin;
    private final CombatEnchantListener combatListener;

    public EnchantTask(ApexCore plugin, CombatEnchantListener combatListener) {
        this.plugin         = plugin;
        this.combatListener = combatListener;
    }

    @Override
    public void run() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            combatListener.updatePassives(p);
        }
    }
}
