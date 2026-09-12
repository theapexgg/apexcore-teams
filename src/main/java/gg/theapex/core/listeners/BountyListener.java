package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

public class BountyListener implements Listener {

    private final ApexCore plugin;

    public BountyListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        if (plugin.getEventManager() != null && plugin.getEventManager().isMinigameDeath(victim)) return;
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isActiveFightDeath(victim, killer)) return;
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(victim)) return;
        if (plugin.getWagerManager() != null && plugin.getWagerManager().isInWager(victim)) return;
        if (plugin.getSeriesManager() != null && plugin.getSeriesManager().isInSeries(victim)) return;
        if (plugin.getClanWarManager() != null && plugin.getClanWarManager().getFights() != null
                && plugin.getClanWarManager().getFights().isInFight(victim)) return;

        // 1. Validation: Killer must exist and not be the victim (suicide)
        if (killer == null || killer.equals(victim)) return;

        // 2. Check for Bounty
        double bountyAmount = plugin.getBountyManager().getBounty(victim.getUniqueId());

        if (bountyAmount > 0) {
            // Process Claim
            plugin.getBountyManager().claimBounty(killer, victim);

            // 3. Drop a grind Nether Star (Star Merchant) — skip if the kill roll already dropped one
            if (plugin.getGrindingMobManager() != null) {
                boolean alreadyStar = false;
                for (org.bukkit.inventory.ItemStack drop : event.getDrops()) {
                    if (plugin.getGrindingMobManager().isGrindNetherStar(drop)) {
                        alreadyStar = true;
                        break;
                    }
                }
                if (!alreadyStar) {
                    event.getDrops().add(plugin.getGrindingMobManager().createGrindNetherStarReward(1));
                }
            }
        }
    }
}
