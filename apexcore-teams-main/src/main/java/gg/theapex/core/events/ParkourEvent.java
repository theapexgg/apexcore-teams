package gg.theapex.core.events;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.*;

public class ParkourEvent extends GameEvent implements Listener {

    private final List<UUID> alivePlayers = new ArrayList<>();
    private final Location startLoc;
    private final Location endLoc;
    private final List<Location> checkpoints = new ArrayList<>();

    private final Map<UUID, Location> currentCp = new HashMap<>();
    private final Map<UUID, Integer> cpIndex = new HashMap<>();
    private final String regionName;

    // ── Guard: prevents double endGame from quit + finish races ─────────────
    private boolean ended = false;

    public ParkourEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName = mapName;
        this.startLoc = manager.getLocation("parkour", mapName, "start");
        this.endLoc   = manager.getLocation("parkour", mapName, "end");
        this.regionName = plugin.getConfig().getString("events.parkour.regions." + mapName.toLowerCase());

        for (int i = 1; i <= 100; i++) {
            Location cp = manager.getLocation("parkour", mapName, "cp" + i);
            if (cp != null) checkpoints.add(cp);
            else break;
        }
    }

    @Override public String getName() { return "Parkour"; }

    @Override
    public void onStart() {
        Set<UUID> lobbyPlayers = manager.getPlayers();
        if (lobbyPlayers.size() < 2 || startLoc == null || endLoc == null || getRegion() == null) {
            manager.endEvent("Setup error: Missing start, end, or region.");
            return;
        }

        Bukkit.getPluginManager().registerEvents(this, plugin);
        ended = false;
        alivePlayers.clear();
        alivePlayers.addAll(lobbyPlayers);
        currentCp.clear();
        cpIndex.clear();

        for (UUID uuid : lobbyPlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.setGameMode(GameMode.ADVENTURE);
            p.teleport(startLoc);
            currentCp.put(uuid, startLoc);
            cpIndex.put(uuid, -1);
        }

        manager.broadcast("&a&lPARKOUR STARTED! &7Race to the finish!");
        for (UUID u : alivePlayers) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 1f, 1f);
        }
    }

    @Override
    public void onStop() {
        ended = true;
        HandlerList.unregisterAll(this);
        alivePlayers.clear();
        currentCp.clear();
        cpIndex.clear();
    }

    // ── Called by EventManager.leaveEvent → onPlayerQuit ────────────────────
    @Override
    public void onPlayerQuit(Player p) {
        removePlayer(p);
    }

    // ── Bukkit listener: only update internal state, no leaveEvent call ──────
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        removePlayer(e.getPlayer());
    }

    /**
     * Central removal method.
     * Does NOT call manager.leaveEvent — that is handled exclusively by
     * the global EventListener or EventManager.endEvent.
     */
    private void removePlayer(Player p) {
        if (!alivePlayers.contains(p.getUniqueId())) return;
        alivePlayers.remove(p.getUniqueId());
        currentCp.remove(p.getUniqueId());
        cpIndex.remove(p.getUniqueId());
        checkWin();
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!alivePlayers.contains(p.getUniqueId())) return;

        // Skip if no block-level change (optimisation)
        if (e.getFrom().getBlockX() == e.getTo().getBlockX() &&
                e.getFrom().getBlockY() == e.getTo().getBlockY() &&
                e.getFrom().getBlockZ() == e.getTo().getBlockZ()) return;

        ProtectedRegion reg = getRegion();
        if (reg != null) {
            boolean outOfBounds = p.getLocation().getY() < reg.getMinimumPoint().getBlockY() - 2
                    || !reg.contains(p.getLocation().getBlockX(),
                    p.getLocation().getBlockY(),
                    p.getLocation().getBlockZ());
            if (outOfBounds) {
                Location checkpoint = currentCp.getOrDefault(p.getUniqueId(), startLoc);
                if (checkpoint != null) {
                    p.teleport(checkpoint);
                }
                p.playSound(p.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
                return;
            }
        }

        // Check finish line
        if (p.getLocation().distanceSquared(endLoc) < 4.0) {
            handleWin(p);
            return;
        }

        // Check next checkpoint
        UUID uuid = p.getUniqueId();
        int currentIdx = cpIndex.getOrDefault(uuid, -1);
        if (currentIdx + 1 < checkpoints.size()) {
            Location nextCp = checkpoints.get(currentIdx + 1);
            if (p.getLocation().distanceSquared(nextCp) < 4.0) {
                cpIndex.put(uuid, currentIdx + 1);
                currentCp.put(uuid, nextCp);
                p.sendMessage(ChatUtil.color("&a&lCHECKPOINT &8(" + (currentIdx + 2) + "/" + checkpoints.size() + ")"));
                p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1f);
            }
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (alivePlayers.contains(e.getEntity().getUniqueId())) {
            e.setCancelled(true);
            if (e.getCause() == EntityDamageEvent.DamageCause.VOID) {
                Location checkpoint = currentCp.getOrDefault(e.getEntity().getUniqueId(), startLoc);
                if (checkpoint != null) {
                    e.getEntity().teleport(checkpoint);
                }
            }
        }
    }

    // ── Called when a player crosses the finish line ─────────────────────────
    private void handleWin(Player winner) {
        if (ended || !manager.isEventRunning()) return;
        ended = true;

        plugin.getStatsManager().addStat(winner.getUniqueId(), "wins", 1);
        plugin.getStatsManager().addStat(winner.getUniqueId(), "parkour_wins", 1);
        EventManager.MinigameWinReward reward = manager.giveToken(winner, 1);
        manager.announceMinigameWinner(
                "&a&l★ PARKOUR WINNER ★",
                "&f" + winner.getName() + " &7reached the finish first!",
                1, reward);

        Bukkit.getScheduler().runTask(plugin, () -> manager.endEvent(winner.getName() + " Wins!"));
    }

    // ── Called when the last (or last two) players leave / quit ─────────────
    private void checkWin() {
        if (ended || !manager.isEventRunning()) return;
        if (alivePlayers.size() > 1) return;

        ended = true;
        if (alivePlayers.size() == 1) {
            Player last = Bukkit.getPlayer(alivePlayers.get(0));
            if (last != null) {
                plugin.getStatsManager().addStat(last.getUniqueId(), "wins", 1);
                plugin.getStatsManager().addStat(last.getUniqueId(), "parkour_wins", 1);
                EventManager.MinigameWinReward reward = manager.giveToken(last, 1);
                manager.announceMinigameWinner(
                        "&a&l★ PARKOUR WINNER ★",
                        "&f" + last.getName() + " &7is the last player standing!",
                        1, reward);
            }
        } else {
            manager.broadcast("&cMatch ended. Draw.");
        }
        Bukkit.getScheduler().runTask(plugin, () -> manager.endEvent(alivePlayers.size() == 1 ? "Last Standing" : "Draw"));
    }

    private ProtectedRegion getRegion() {
        if (regionName == null || startLoc == null) return null;
        return WGBukkit.getRegionManager(startLoc.getWorld()).getRegion(regionName);
    }
}
