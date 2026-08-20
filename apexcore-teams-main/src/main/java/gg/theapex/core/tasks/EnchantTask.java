package gg.theapex.core.tasks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.listeners.CombatEnchantListener;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * Runs every 4 ticks (0.2s) to update passive enchant effects.
 *
 * Registration in your plugin main class:
 *   new EnchantTask(this, combatEnchantListener).runTaskTimer(this, 0L, 4L);
 *
 * Running every tick would hammer potion effect checks for all online players.
 * 4 ticks is imperceptible to players and reduces CPU load by 75%.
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
