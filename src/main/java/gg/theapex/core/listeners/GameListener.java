package gg.theapex.core.listeners;

import gg.theapex.core.events.HungerGamesEvent;
import gg.theapex.core.events.RelicEvent;
import gg.theapex.core.managers.EventManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;

public class GameListener implements Listener {

    private final EventManager manager;

    // FIX: Constructor now accepts EventManager directly
    public GameListener(EventManager manager) {
        this.manager = manager;
    }

    // --- BLOCK PROTECTION ---

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();

        // If player is NOT in an event, let them break blocks!
        if (!manager.isPlayerInEvent(p)) return;

        // If in event, cancel breaking (Protect the arena)
        // Allow OPs in Creative to build
        if (p.isOp() && p.getGameMode().name().equals("CREATIVE")) return;

        e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();

        if (!manager.isPlayerInEvent(p)) return;

        if (p.isOp() && p.getGameMode().name().equals("CREATIVE")) return;

        e.setCancelled(true);
    }

    // --- OTHER PROTECTIONS ---

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (!manager.isPlayerInEvent(e.getPlayer())) return;
        if (isLiveLootMinigame(e.getPlayer())) return;
        e.setCancelled(true);
    }

    @EventHandler
    public void onPickup(PlayerPickupItemEvent e) {
        if (!manager.isPlayerInEvent(e.getPlayer())) return;
        if (isLiveLootMinigame(e.getPlayer())) return;
        if (manager.getCurrentEvent() instanceof RelicEvent
                && e.getItem() != null
                && RelicEvent.isRelicStack(e.getItem().getItemStack())) {
            return;
        }
        e.setCancelled(true);
    }

    @EventHandler
    public void onFoodChange(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player p = (Player) e.getEntity();
        if (!manager.isPlayerInEvent(p)) return;
        if (isLiveLootMinigame(p)) return;
        e.setCancelled(true);
        p.setFoodLevel(20);
    }

    /** LMS and alive Hunger Games after GO use real loot / hunger. Pad lock and specs stay locked. */
    private boolean isLiveLootMinigame(Player p) {
        if (manager.isServerLmsEvent() && manager.isEventRunning()) return true;
        if (!(manager.getCurrentEvent() instanceof HungerGamesEvent)) return false;
        return ((HungerGamesEvent) manager.getCurrentEvent()).isLootAllowed(p);
    }
}