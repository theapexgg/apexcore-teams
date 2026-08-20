package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class EventListener implements Listener {

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        EventManager em = ApexCore.getInstance().getEventManager();
        Player player = event.getPlayer();

        if (em.isPlayerInEvent(player)) {
            em.leaveEvent(player);
        }
        if (em.isSpectating(player)) {
            em.stopSpectating(player);
        }
    }

    /**
     * Global death hook — delegates to the active event's onPlayerDeath().
     *
     * Routing logic per event:
     *  - TDMEvent:       onPlayerDeath is a no-op (respawn is handled by its own @EventHandler onDeath)
     *  - FFAEvent:       onPlayerDeath is a no-op; FFAEvent.onDeath handles elimination + win.
     *  - SpleefEvent:    onPlayerDeath calls eliminate() which calls leaveEvent internally
     *  - BlockPartyEvent: no PlayerDeathEvent expected (damage is cancelled); no-op
     *  - SumoEvent:      no PlayerDeathEvent expected (damage is cancelled); no-op
     *
     * Priority MONITOR ensures we run after all event-specific handlers have processed the death.
     * We do NOT call leaveEvent here for TDM — TDM players respawn and stay in the match.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        EventManager em = ApexCore.getInstance().getEventManager();
        if (em.getCurrentEvent() == null) return;

        Player victim = event.getEntity();
        if (!em.isPlayerInEvent(victim)) return;

        // Only delegate to events that opt-in via onPlayerDeath.
        // TDMEvent leaves this as a no-op on purpose (respawn path).
        em.getCurrentEvent().onPlayerDeath(victim);
    }
}
