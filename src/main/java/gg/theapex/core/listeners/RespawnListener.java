package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.managers.EventManager;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitRunnable;

public class RespawnListener implements Listener {

    private final ApexCore plugin;
    private final EventManager eventManager;

    public RespawnListener(ApexCore plugin) {
        this.plugin = plugin;
        this.eventManager = plugin.getEventManager();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        Player player = e.getPlayer();

        if (plugin.getJailManager().isJailed(player)) {
            return;
        }

        // Duel/tournament death flow owns respawn location + spectator transition.
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(player)) {
            return;
        }
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(player)) {
            return;
        }
        if (plugin.getClanWarManager() != null && plugin.getClanWarManager().getFights() != null
                && plugin.getClanWarManager().getFights().isInFight(player)) {
            return;
        }
        if (plugin.getWagerManager() != null && plugin.getWagerManager().shouldKeepRankedKit(player)) {
            return;
        }
        if (plugin.getSeriesManager() != null && plugin.getSeriesManager().shouldKeepSeriesKit(player)) {
            return;
        }

        // [BUG FIX] Clear fire ticks and potion effects immediately upon respawn
        player.setFireTicks(0);
        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }

        // Capture at respawn time: the match can end before this task runs, and the
        // delayed spawn kit would wipe the restored PvP stash (OITC death-screen end).
        final boolean respawnedInMinigame = eventManager.isPlayerInEvent(player);

        // Double-check one tick later to fix visual fire bug in 1.8 clients, then auto-equip kit
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) return;
                player.setFireTicks(0);
                plugin.getPlayerDataManager().applyPrestigeAttributes(player);
                java.util.UUID uuid = player.getUniqueId();
                boolean skipAutoKit = eventManager.consumeSkipNextRespawnKit(uuid)
                        || respawnedInMinigame
                        || eventManager.hasStashedInventory(uuid)
                        || eventManager.shouldSuppressRespawnKit(uuid)
                        || (plugin.getWagerManager() != null && plugin.getWagerManager().shouldKeepRankedKit(player))
                        || (plugin.getSeriesManager() != null && plugin.getSeriesManager().shouldKeepSeriesKit(player))
                        || (plugin.getClanWarManager() != null && plugin.getClanWarManager().getFights() != null
                        && plugin.getClanWarManager().getFights().shouldKeepWarKit(player));
                // Auto-equip best available kit on respawn (not in events)
                if (!eventManager.isPlayerInEvent(player) && !skipAutoKit) {
                    plugin.getKitManager().autoEquipRespawnKit(player);
                }
            }
        }.runTaskLater(plugin, 1L);

        if (eventManager.isPlayerInEvent(player)) {
            GameEvent ev = eventManager.getCurrentEvent();
            if (ev != null && !ev.useSpectatorRespawnOnDeath()) {
                // OITC-style: stay in survival, respawn inside the arena (event provides location).
                Location inGame = ev.getInGameRespawnLocation(player);
                if (inGame != null) {
                    e.setRespawnLocation(inGame);
                } else {
                    Location spawn = plugin.getSpawnManager().getSpawnLocation();
                    if (spawn != null) {
                        e.setRespawnLocation(spawn);
                    } else {
                        e.setRespawnLocation(plugin.getServer().getWorlds().get(0).getSpawnLocation());
                    }
                }
                player.setGameMode(GameMode.SURVIVAL);
            } else {
                // Elimination-style events (FFA/TDM/…): spectator hub until match ends.
                e.setRespawnLocation(getSpectatorLocation());
                player.setGameMode(GameMode.SPECTATOR);
            }
        } else {
            // Normal Respawn logic
            Location spawn = plugin.getSpawnManager().getSpawnLocation();
            if (spawn != null) {
                e.setRespawnLocation(spawn);
            } else {
                e.setRespawnLocation(plugin.getServer().getWorlds().get(0).getSpawnLocation());
            }
        }
    }

    private Location getSpectatorLocation() {
        // Fallback to world spawn for now
        return plugin.getServer().getWorlds().get(0).getSpawnLocation();
    }
}
