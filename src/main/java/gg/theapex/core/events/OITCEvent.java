package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.DeathRespawnUtil;
import org.bukkit.*;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class OITCEvent extends GameEvent implements Listener {

    private final List<UUID> alivePlayers = new ArrayList<>();
    private final List<Location> spawnPoints = new ArrayList<>();
    private final Location specSpawn;
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, UUID> lastDamager = new HashMap<>();

    private boolean gracePeriod = true;
    private BukkitTask actionbarTask;
    private final Map<UUID, List<BukkitTask>> pendingRespawnTasks = new HashMap<>();

    private final int targetKills;

    // ── Guard: prevents double endGame from actionbar task + quit + admin ──
    private boolean ended = false;

    public OITCEvent(ApexCore plugin, EventManager manager, String mapName, int targetKills) {
        super(plugin, manager);
        this.mapName = mapName;
        this.targetKills = targetKills;
        for (int i = 1; i <= 4; i++) {
            Location loc = manager.getLocation("oitc", mapName, "L" + i);
            if (loc != null) spawnPoints.add(loc);
        }
        this.specSpawn = manager.getLocation("oitc", mapName, "spectator");
    }

    @Override
    public String getName() { return "One In The Chamber"; }

    @Override
    public boolean useSpectatorRespawnOnDeath() {
        return false;
    }

    @Override
    public Location getInGameRespawnLocation(Player p) {
        if (spawnPoints.isEmpty()) return null;
        return spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size())).clone();
    }

    // ────────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ────────────────────────────────────────────────────────────────────────

    @Override
    public void onStart() {
        Set<UUID> lobbyPlayers = manager.getPlayers();
        if (lobbyPlayers.size() < 2 || spawnPoints.isEmpty()) {
            manager.endEvent("Setup error: Not enough players or spawn points.");
            return;
        }

        Bukkit.getPluginManager().registerEvents(this, plugin);
        ended = false;
        alivePlayers.addAll(lobbyPlayers);
        kills.clear();
        gracePeriod = true;

        List<Player> validPlayers = new ArrayList<>();
        for (UUID uuid : lobbyPlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) validPlayers.add(p);
        }

        Collections.shuffle(validPlayers);
        List<Location> shuffledSpawns = new ArrayList<>(spawnPoints);
        Collections.shuffle(shuffledSpawns);

        for (int i = 0; i < validPlayers.size(); i++) {
            Player p = validPlayers.get(i);
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(20.0);
            p.setFoodLevel(20);
            giveKit(p);
            p.teleport(shuffledSpawns.get(i % shuffledSpawns.size()));
            clearRespawnProtection(p);
        }

        // Grace countdown
        new BukkitRunnable() {
            int count = 5;
            @Override public void run() {
                if (!manager.isEventRunning() || ended) { cancel(); return; }
                if (count <= 0) {
                    gracePeriod = false;
                    manager.broadcast("&c&lOITC STARTED! &7First to " + targetKills + " kills wins!");
                    for (UUID u : alivePlayers) {
                        Player p = Bukkit.getPlayer(u);
                        if (p != null) p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 1f, 1f);
                    }
                    cancel();
                    return;
                }
                manager.broadcast("&eStarting in &c" + count + " &e...");
                for (UUID u : alivePlayers) {
                    Player p = Bukkit.getPlayer(u);
                    if (p != null) p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1f);
                }
                count--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        // Action bar — shows the player's own kill count AND the current leader
        this.actionbarTask = new BukkitRunnable() {
            @Override public void run() {
                if (!manager.isEventRunning() || ended) { cancel(); return; }
                if (gracePeriod) return;

                // Build top-1 leader string
                UUID leaderId = null;
                int leaderKills = 0;
                for (Map.Entry<UUID, Integer> en : kills.entrySet()) {
                    if (en.getValue() > leaderKills) { leaderKills = en.getValue(); leaderId = en.getKey(); }
                }
                String leaderStr = "";
                if (leaderId != null) {
                    Player lp = Bukkit.getPlayer(leaderId);
                    String lName = lp != null ? lp.getName() : "Unknown";
                    leaderStr = "&8| &e" + lName + " &7leading &c" + leaderKills + "&7/" + targetKills;
                }

                for (UUID u : new ArrayList<>(alivePlayers)) {
                    Player p = Bukkit.getPlayer(u);
                    if (p != null) {
                        ActionBar.send(p, ChatUtil.color(
                                "&c&lOITC &8» &7Your kills: &c" + kills.getOrDefault(u, 0)
                                + "&7/" + targetKills + " " + leaderStr));
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    @Override
    public void onStop() {
        ended = true;
        HandlerList.unregisterAll(this);
        if (actionbarTask != null) actionbarTask.cancel();
        cancelPendingRespawns();
        alivePlayers.clear();
        kills.clear();
    }

    private void cancelPendingRespawns() {
        for (UUID uuid : new ArrayList<UUID>(pendingRespawnTasks.keySet())) {
            cancelPendingRespawns(uuid);
        }
    }

    private void cancelPendingRespawns(UUID uuid) {
        List<BukkitTask> list = pendingRespawnTasks.remove(uuid);
        if (list == null) return;
        for (BukkitTask task : list) {
            if (task != null) task.cancel();
        }
    }

    private void trackRespawnTask(UUID uuid, BukkitTask task) {
        List<BukkitTask> list = pendingRespawnTasks.get(uuid);
        if (list == null) {
            list = new ArrayList<BukkitTask>();
            pendingRespawnTasks.put(uuid, list);
        }
        list.add(task);
    }

    // ────────────────────────────────────────────────────────────────────────
    // Called by EventManager.leaveEvent → onPlayerQuit
    // ────────────────────────────────────────────────────────────────────────

    @Override
    public void onPlayerQuit(Player p) {
        removePlayer(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        removePlayer(e.getPlayer());
    }

    /**
     * Central removal: update OITC state only.
     * Does NOT call manager.leaveEvent — handled exclusively by
     * the global EventListener / EventManager.endEvent.
     */
    private void removePlayer(Player p) {
        UUID uuid = p.getUniqueId();
        cancelPendingRespawns(uuid);
        if (!alivePlayers.contains(uuid)) return;
        alivePlayers.remove(uuid);
        kills.remove(uuid);
        checkWin();
    }

    // ────────────────────────────────────────────────────────────────────────
    // Combat events
    // ────────────────────────────────────────────────────────────────────────

    /** Arrow hits — OITC: one-shot kill. */
    @EventHandler
    public void onProjectileHit(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof Arrow)) return;
        Arrow arrow = (Arrow) e.getEntity();
        if (!(arrow.getShooter() instanceof Player)) return;
        Player shooter = (Player) arrow.getShooter();
        if (!alivePlayers.contains(shooter.getUniqueId()) || gracePeriod) return;
        // Actual kill is handled in onDamage/onDeath
    }

    /**
     * HIGHEST so outpost damage buffs/reduction ({@code CombatMechanicsListener}, HIGH)
     * cannot weaken a one-shot after we set lethal damage.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArrowDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (!(e.getDamager() instanceof Arrow)) return;

        Player victim = (Player) e.getEntity();
        Arrow arrow = (Arrow) e.getDamager();
        if (!(arrow.getShooter() instanceof Player)) return;
        Player shooter = (Player) arrow.getShooter();

        if (!alivePlayers.contains(victim.getUniqueId()) || !alivePlayers.contains(shooter.getUniqueId())) return;
        if (gracePeriod) { e.setCancelled(true); return; }

        // No self-hits (bow boost / mis-fired arrows must not grant kills or OITC one-shots).
        if (shooter.getUniqueId().equals(victim.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        lastDamager.put(victim.getUniqueId(), shooter.getUniqueId());
        victim.setNoDamageTicks(0);
        e.setDamage(1000.0);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        if (!alivePlayers.contains(victim.getUniqueId())) return;

        e.setDeathMessage(null);
        e.setKeepInventory(true);
        e.getDrops().clear();
        e.setDroppedExp(0);

        // ── Kill attribution ──────────────────────────────────────────────────
        Player killer = victim.getKiller();
        if ((killer == null || !alivePlayers.contains(killer.getUniqueId())) && lastDamager.containsKey(victim.getUniqueId())) {
            killer = Bukkit.getPlayer(lastDamager.get(victim.getUniqueId()));
        }
        lastDamager.remove(victim.getUniqueId());

        if (killer != null && !killer.equals(victim) && alivePlayers.contains(killer.getUniqueId())) {
            int newKills = kills.merge(killer.getUniqueId(), 1, Integer::sum);
            plugin.getStatsManager().addStat(killer.getUniqueId(), "oitc_kills", 1);
            killer.sendMessage(ChatUtil.color(
                    "&c&lOITC &8» &aKill! &7(" + newKills + "/" + targetKills + ")"));
            giveKillArrow(killer);

            // Win by kill threshold — only check here, not on elimination
            if (newKills >= targetKills) {
                endGame(killer.getName() + " Wins!");
                return;
            }
        }

        plugin.getStatsManager().addStat(victim.getUniqueId(), "oitc_deaths", 1);

        // NOTE: victim stays in alivePlayers — OITC has unlimited respawns.
        // Respawn victim at a random spawn after the death-pose delay.
        final UUID victimId = victim.getUniqueId();
        BukkitTask outer = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (ended || !manager.isEventRunning()) return;
                Player p = Bukkit.getPlayer(victimId);
                if (p == null || !p.isOnline()) return;
                p.spigot().respawn();
                BukkitTask inner = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                    @Override
                    public void run() {
                        if (ended || !manager.isEventRunning()) return;
                        Player p2 = Bukkit.getPlayer(victimId);
                        if (p2 == null || !alivePlayers.contains(victimId)) return;
                        if (!manager.isPlayerInEvent(p2)) return;
                        p2.setGameMode(GameMode.SURVIVAL);
                        p2.teleport(spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size())));
                        giveKit(p2);
                        clearRespawnProtection(p2);
                    }
                }, 2L);
                trackRespawnTask(victimId, inner);
            }
        }, (long) DeathRespawnUtil.getOitcAutoRespawnDelayTicks(plugin));
        trackRespawnTask(victimId, outer);
    }

    @EventHandler
    public void onBowShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player p = (Player) e.getEntity();
        if (alivePlayers.contains(p.getUniqueId()) && gracePeriod) {
            e.setCancelled(true);
            p.updateInventory();
            p.sendMessage(ChatUtil.color("&c&l! &7Grace period — cannot shoot yet!"));
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) e.setCancelled(true);
    }

    // ────────────────────────────────────────────────────────────────────────
    // Win condition
    // ────────────────────────────────────────────────────────────────────────

    /**
     * Called only when a player QUITS (not dies — deaths = respawn in OITC).
     * If only 1 or 0 players remain in the match, end immediately.
     */
    private void checkWin() {
        if (ended || !manager.isEventRunning()) return;

        if (alivePlayers.size() == 0) {
            endGame("Draw");
            return;
        }
        if (alivePlayers.size() == 1) {
            Player last = Bukkit.getPlayer(alivePlayers.get(0));
            endGame(last != null ? last.getName() + " Last Standing!" : "Last Standing");
        }
    }

    private void endGame(String reason) {
        if (ended) return;
        ended = true;

        // Determine the actual winner by kill count (in case endGame was called by kill threshold)
        UUID topKiller = null;
        int topKills = 0;
        for (Map.Entry<UUID, Integer> entry : kills.entrySet()) {
            if (entry.getValue() > topKills) {
                topKills = entry.getValue();
                topKiller = entry.getKey();
            }
        }

        if (topKiller != null) {
            Player winner = Bukkit.getPlayer(topKiller);
            if (winner != null) {
                plugin.getStatsManager().addStat(winner.getUniqueId(), "wins", 1);
                plugin.getStatsManager().addStat(winner.getUniqueId(), "oitc_wins", 1);
                EventManager.MinigameWinReward reward = manager.giveToken(winner, 1);
                manager.announceMinigameWinner(
                        "&c&l★ OITC WINNER ★",
                        "&f" + winner.getName() + " &7reached &c" + topKills + " kills &7first!",
                        1, reward);
            }
        }

        // Same 3-tick settle as FFA: death-screen respawns and the 1-tick spawn-kit
        // task must not race leaveEvent restoring the PvP stash.
        Bukkit.getScheduler().runTaskLater(plugin, () -> manager.endEvent(reason), 3L);
    }

    // ────────────────────────────────────────────────────────────────────────
    // Kit
    // ────────────────────────────────────────────────────────────────────────

    private void giveKit(Player p) {
        if (p == null || !p.isOnline()) return;
        if (ended || !manager.isPlayerInEvent(p)) return;
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.getInventory().setItem(0, new ItemStack(Material.IRON_SWORD));
        p.getInventory().setItem(1, new ItemStack(Material.BOW));
        p.getInventory().setItem(8, new ItemStack(Material.ARROW, 1));
        p.setHealth(20.0);
        p.updateInventory();
    }

    private void giveKillArrow(Player p) {
        p.getInventory().addItem(new ItemStack(Material.ARROW, 1));
        p.updateInventory();
    }

    // ── Accessors for BoardTask sidebar ──────────────────────────────────────

    public int getTargetKills() { return targetKills; }

    /** Returns a defensive copy of the kill map for sidebar rendering. */
    public Map<UUID, Integer> getKillSnapshot() { return new HashMap<>(kills); }

    private void clearRespawnProtection(Player p) {
        p.setNoDamageTicks(0);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && alivePlayers.contains(p.getUniqueId())) {
                p.setNoDamageTicks(0);
            }
        }, 1L);
    }
}
