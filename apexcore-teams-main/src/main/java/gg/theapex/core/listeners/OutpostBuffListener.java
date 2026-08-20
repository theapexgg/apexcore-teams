package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.OutpostManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;

/**
 * Applies outpost buffs that are not potion-based: vanilla XP multiplier and no-hunger.
 */
public class OutpostBuffListener implements Listener {

    private final ApexCore plugin;

    public OutpostBuffListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onVanillaXp(PlayerExpChangeEvent e) {
        Player p = e.getPlayer();
        int amt = e.getAmount();
        if (amt <= 0) return;
        OutpostManager om = plugin.getOutpostManager();
        if (om == null) return;
        double mult = om.getVanillaXpMultiplier(p);
        if (mult <= 1.0001) return;
        e.setAmount((int) Math.max(1, Math.round(amt * mult)));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player p = (Player) e.getEntity();
        OutpostManager om = plugin.getOutpostManager();
        if (om == null || !om.hasNoHungerBuff(p)) return;
        int newFood = e.getFoodLevel();
        if (newFood < p.getFoodLevel()) {
            e.setCancelled(true);
        }
    }
}
