package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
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
        if (isLiveLmsWarzone()) return;
        e.setCancelled(true);
    }

    @EventHandler
    public void onPickup(PlayerPickupItemEvent e) {
        if (!manager.isPlayerInEvent(e.getPlayer())) return;
        if (isLiveLmsWarzone()) return;
        e.setCancelled(true);
    }

    @EventHandler
    public void onFoodChange(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player p = (Player) e.getEntity();
        if (!manager.isPlayerInEvent(p)) return;
        if (isLiveLmsWarzone()) return;
        e.setCancelled(true);
        p.setFoodLevel(20);
    }

    /** LMS finale uses real KitPvP rules — drops, loot, and hunger apply. */
    private boolean isLiveLmsWarzone() {
        return manager.isServerLmsEvent() && manager.isEventRunning();
    }
}