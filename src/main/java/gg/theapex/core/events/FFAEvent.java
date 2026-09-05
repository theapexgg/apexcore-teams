package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class FFAEvent extends GameEvent implements Listener {

    private final List<UUID> alivePlayers = new ArrayList<>();
    private final Set<UUID> eliminatedSpectators = new HashSet<>();
    private final List<Location> spawns = new ArrayList<>();
    private BukkitTask timerTask;
    private int timeLimit = 600;

    // ── Guard: prevents double-end from timer + quit + admin terminate ──────
    private boolean ended = false;

    private final Map<UUID, Integer> kills = new HashMap<>();

    public FFAEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName = mapName;
        for (int i = 1; i <= 4; i++) {
            Location loc = manager.getLocation("ffa", mapName, "L" + i);
            if (loc != null) spawns.add(loc);
        }
    }

    @Override public String getName() { return "Free For All"; }

    @Override
    public boolean hideClanIdentity() {
        return true;
    }

    @Override
    public void onStart() {
        Set<UUID> players = manager.getPlayers();
        if (players.size() < 2 || spawns.isEmpty()) {
            manager.endEvent("Not enough setup.");
            return;
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        alivePlayers.addAll(players);

        for (UUID uuid : players) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(20);
            p.setFoodLevel(20);
            giveKit(p);
            p.teleport(spawns.get(ThreadLocalRandom.current().nextInt(spawns.size())));
        }

        manager.broadcast("&b&lFFA STARTED! &7Last man standing wins!");
        manager.broadcast("&6&lFFA &8» &7Nametags are anonymous this match.");
        manager.refreshAnonymousIdentity();

        this.timerTask = new BukkitRunnable() {
            @Override
            public void run() {
                // Stop silently if the match was already ended externally
                if (!manager.isEventRunning() || ended) { cancel(); return; }
                if (timeLimit <= 0) {
                    endGame("Time Limit");
                    cancel();
                    return;
                }
                timeLimit--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    @Override
    public void onStop() {
        ended = true;
        HandlerList.unregisterAll(this);
        if (timerTask != null) timerTask.cancel();
        alivePlayers.clear();
        kills.clear();
        // Identity restore happens in EventManager after isRunning is cleared.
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
     * Central removal: update FFA collections then check win condition.
     * Does NOT call manager.leaveEvent — that is handled exclusively by
     * the global EventListener or EventManager.endEvent.
     */
    private void removePlayer(Player p) {
        eliminatedSpectators.remove(p.getUniqueId());
        if (!alivePlayers.contains(p.getUniqueId())) return;
        alivePlayers.remove(p.getUniqueId());
        checkWin();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        Player attacker = resolveAttacker(e);
        boolean victimAlive = alivePlayers.contains(victim.getUniqueId());
        boolean attackerAlive = attacker != null && alivePlayers.contains(attacker.getUniqueId());
        if (victimAlive || attackerAlive) {
            if (!victimAlive || !attackerAlive) {
                e.setCancelled(true);
            }
        } else if (manager.isPlayerInEvent(victim)) {
            e.setCancelled(true);
        }
    }

    private Player resolveAttacker(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player) return (Player) e.getDamager();
        if (e.getDamager() instanceof Projectile) {
            ProjectileSource src = ((Projectile) e.getDamager()).getShooter();
            if (src instanceof Player) return (Player) src;
        }
        return null;
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        if (!alivePlayers.contains(victim.getUniqueId())) return;

        e.setDeathMessage(null);
        e.getDrops().clear();
        e.setDroppedExp(0);

        Player killer = victim.getKiller();
        if (killer != null && alivePlayers.contains(killer.getUniqueId())) {
            kills.merge(killer.getUniqueId(), 1, Integer::sum);
            plugin.getStatsManager().addStat(killer.getUniqueId(), "ffa_kills", 1);
            killer.sendMessage(ChatUtil.color("&6&lFFA &8» &aKill! &7(" + kills.get(killer.getUniqueId()) + " kills)"));
        }

        plugin.getStatsManager().addStat(victim.getUniqueId(), "ffa_deaths", 1);
        alivePlayers.remove(victim.getUniqueId());

        // Resolve winner first. If match already ended, skip spectator message/state.
        checkWin();
        if (ended || !manager.isEventRunning()) return;

        eliminatedSpectators.add(victim.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        if (!eliminatedSpectators.contains(p.getUniqueId())) return;
        if (ended || !manager.isEventRunning()) return;
        if (spawns.isEmpty()) return;

        Location spec = spawns.get(ThreadLocalRandom.current().nextInt(spawns.size()));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (ended) return;
            manager.applyEliminatedSpectator(p, spec);
        }, 1L);
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) e.setCancelled(true);
    }

    private void checkWin() {
        if (ended || !manager.isEventRunning()) return;
        if (alivePlayers.size() > 1) return;

        if (alivePlayers.size() == 1) {
            Player winner = Bukkit.getPlayer(alivePlayers.get(0));
            endGame(winner != null ? winner.getName() + " Wins!" : "Draw");
        } else {
            endGame("Draw");
        }
    }

    private void endGame(String reason) {
        if (ended) return;
        ended = true;

        // Find the player with the most kills for the broadcast
        UUID topKiller = null;
        int topKills = 0;
        for (Map.Entry<UUID, Integer> entry : kills.entrySet()) {
            if (entry.getValue() > topKills) {
                topKills = entry.getValue();
                topKiller = entry.getKey();
            }
        }

        if (!alivePlayers.isEmpty()) {
            Player winner = Bukkit.getPlayer(alivePlayers.get(0));
            if (winner != null) {
                plugin.getStatsManager().addStat(winner.getUniqueId(), "wins", 1);
                plugin.getStatsManager().addStat(winner.getUniqueId(), "ffa_wins", 1);
                EventManager.MinigameWinReward reward = manager.giveToken(winner, 1);
                manager.announceMinigameWinner(
                        "&6&l★ FFA WINNER ★",
                        "&f" + winner.getName() + " &7eliminated everyone and won!",
                        1, reward);
            }
        }

        if (topKiller != null) {
            Player top = Bukkit.getPlayer(topKiller);
            if (top != null) {
                manager.broadcast("&7Most kills: &e" + top.getName() + " &8(" + topKills + " kills)");
            }
        }

        // Defer past the 1-tick death handler so eliminated players respawn before leaveEvent,
        // and so we never race endEvent against PlayerRespawnEvent / spectator setup.
        Bukkit.getScheduler().runTaskLater(plugin, () -> manager.endEvent(reason), 3L);
    }

    private void giveKit(Player p) {
        EventKits.applyStandardPvpKit(p);
    }

    // ── Accessors for BoardTask sidebar ──────────────────────────────────────

    public int getAliveCount() {
        return alivePlayers.size();
    }

    public int getTimeRemaining() {
        return Math.max(0, timeLimit);
    }

    public Map<UUID, Integer> getKillSnapshot() {
        return new HashMap<>(kills);
    }

    public boolean isAlive(UUID uuid) {
        return uuid != null && alivePlayers.contains(uuid);
    }

    public List<String> getAliveNames() {
        List<String> names = new ArrayList<String>();
        for (UUID id : alivePlayers) {
            Player p = Bukkit.getPlayer(id);
            names.add(p != null ? p.getName() : "?");
        }
        return names;
    }
}
