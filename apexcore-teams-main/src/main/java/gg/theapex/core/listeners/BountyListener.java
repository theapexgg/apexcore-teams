package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

public class BountyListener implements Listener {

    private final ApexCore plugin;

    public BountyListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(victim)) return;
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isActiveFightDeath(victim, killer)) return;
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(victim)) return;

        // 1. Validation: Killer must exist and not be the victim (suicide)
        if (killer == null || killer.equals(victim)) return;

        // 2. Check for Bounty
        double bountyAmount = plugin.getBountyManager().getBounty(victim.getUniqueId());

        if (bountyAmount > 0) {
            // Process Claim
            plugin.getBountyManager().claimBounty(killer, victim);

            // 3. Drop Head of Victim
            ItemStack head = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwner(victim.getName());
            meta.setDisplayName("§c§lHead of " + victim.getName());
            head.setItemMeta(meta);

            // Drop naturally at location
            event.getDrops().add(head);
        }
    }
}
