package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.CooldownManager;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.managers.RollbackManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public class DeathRollbackListener implements Listener {

    private final ApexCore plugin;

    public DeathRollbackListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        RollbackManager rm = plugin.getRollbackManager();

        Player killer = p.getKiller();
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isActiveFightDeath(p, killer)) return;
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(p)) return;
        if (plugin.getWagerManager() != null && plugin.getWagerManager().isInWager(p)) return;
        if (plugin.getSeriesManager() != null && plugin.getSeriesManager().isInSeries(p)) return;
        if (plugin.getClanWarManager() != null && plugin.getClanWarManager().getFights() != null
                && plugin.getClanWarManager().getFights().isInFight(p)) return;

        EventManager em = plugin.getEventManager();
        boolean lmsDeath = em != null && em.isEventRunning() && em.isServerLmsEvent() && em.isPlayerInEvent(p);

        if (!lmsDeath && rm.isGlobalPreventDrops()) {
            e.getDrops().clear();
        }

        String reason = "Environment";
        EntityDamageEvent lastDamage = p.getLastDamageCause();
        if (lastDamage != null) {
            reason = lastDamage.getCause().name();
        }

        boolean dropped = !e.getKeepInventory() && (!rm.isGlobalPreventDrops() || lmsDeath);

        Player opponent = null;
        if (plugin.getKillListener() != null) {
            opponent = plugin.getKillListener().resolveDeathKiller(p);
        }
        if (opponent != null && opponent.equals(p)) {
            opponent = null;
        }

        boolean gapOnCooldown = false;
        double gapRemaining = 0;
        CooldownManager cm = plugin.getCooldownManager();
        if (cm != null) {
            gapOnCooldown = cm.isGodAppleOnCooldown(p);
            if (gapOnCooldown) {
                gapRemaining = cm.getGodAppleCooldown(p);
            }
        }

        String killerName = opponent != null ? opponent.getName() : null;
        UUID killerUuid = opponent != null ? opponent.getUniqueId() : null;

        ItemStack[] contents = p.getInventory().getContents();
        ItemStack[] armor = p.getInventory().getArmorContents();
        boolean allowAutoRollback = true;
        // Non-LMS minigames stash PvP gear in RAM. Snapshot that, not the event kit,
        // and never auto-restore it mid-match (would dump diamond into OITC).
        if (!lmsDeath && em != null && em.isPlayerInEvent(p) && em.hasStashedInventory(p.getUniqueId())) {
            ItemStack[] stashedInv = em.cloneStashedInventory(p.getUniqueId());
            ItemStack[] stashedArmor = em.cloneStashedArmor(p.getUniqueId());
            if (stashedInv != null) contents = stashedInv;
            if (stashedArmor != null) armor = stashedArmor;
            allowAutoRollback = false;
        }

        rm.createDeathBackup(p, reason, dropped, killerName, killerUuid, gapOnCooldown, gapRemaining,
                contents, armor, allowAutoRollback);
    }
}
