package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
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
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class LMSEvent extends GameEvent implements Listener {

    private static final int DEFAULT_TIME_LIMIT_SECONDS = 1800;
    private static final int DEFAULT_START_RADIUS = 150;
    private static final int DEFAULT_FINAL_RADIUS = 15;
    private static final int DEFAULT_SHRINK_DELAY_SECONDS = 60;
    private static final int DEFAULT_SHRINK_INTERVAL_SECONDS = 30;
    private static final int DEFAULT_RADIUS_STEP = 10;
    private static final double DEFAULT_BORDER_DAMAGE = 2.0D;

    private final List<Location> spawns = new ArrayList<>();
    private final Set<UUID> alivePlayers = new HashSet<>();
    private final Set<UUID> eliminatedSpectators = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();

    private BukkitTask timerTask;
    private BukkitTask borderTask;
    private BukkitTask visualTask;

    private boolean ended = false;
    private int timeLeft;
    private int shrinkDelay;
    private int shrinkInterval;
    private int radiusStep;
    private double currentRadius;
    private double finalRadius;
    private double borderDamage;
    private Location center;
    private Location spectatorOverride;
    private boolean hostCentered;

    public LMSEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName = mapName;
        this.hostCentered = false;
        for (int i = 1; i <= 4; i++) {
            Location loc = manager.getLocation("lms", mapName, "L" + i);
            if (loc != null) spawns.add(loc);
        }
        this.center = manager.getLocation("lms", mapName, "center");
        loadSettings();
    }

    /**
     * Season-finale LMS: arena center is the host's feet. Everyone teleports near the host.
     * No events.yml map required.
     */
    public LMSEvent(ApexCore plugin, EventManager manager, Location hostCenter) {
        super(plugin, manager);
        this.mapName = "host";
        this.hostCentered = true;
        this.center = hostCenter != null ? hostCenter.clone() : null;
        this.spectatorOverride = this.center != null ? this.center.clone().add(0.0D, 1.5D, 0.0D) : null;
        loadSettings();
        buildHostSpawns();
    }

    private void buildHostSpawns() {
        spawns.clear();
        if (center == null || center.getWorld() == null) return;

        double scatter = plugin.getConfig().getDouble("events.lms.host-scatter-radius", 8.0D);
        if (scatter < 2.0D) scatter = 2.0D;
        int points = plugin.getConfig().getInt("events.lms.host-spawn-points", 12);
        if (points < 4) points = 4;

        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2.0D * i) / points;
            Location spawn = center.clone().add(Math.cos(angle) * scatter, 0.0D, Math.sin(angle) * scatter);
            spawns.add(spawn);
        }
        // Always include the exact host position so "TP to me" is literal for some players
        spawns.add(center.clone());
    }

    public boolean isHostCentered() {
        return hostCentered;
    }

    @Override
    public String getName() {
        return "Last Man Standing";
    }

    @Override
    public void onStart() {
        if (manager.getPlayers().size() < 2 || spawns.isEmpty()) {
            manager.endEvent("Not enough setup.");
            return;
        }

        if (center == null) center = calculateCenter();
        if (center == null || center.getWorld() == null) {
            manager.endEvent("LMS center is not configured.");
            return;
        }

        Bukkit.getPluginManager().registerEvents(this, plugin);
        alivePlayers.addAll(manager.getPlayers());

        for (UUID uuid : manager.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(p.getMaxHealth());
            p.setFoodLevel(20);
            p.setFireTicks(0);
            p.teleport(randomSpawn());
            p.sendMessage(ChatUtil.color("&6&lLMS &8» &7Fight with your gear. &cDeath drops your items.&7 Last alive wins."));
        }

        Bukkit.broadcastMessage(ChatUtil.color("&6&lLMS &8» &eLast Man Standing has begun! &7Border: &f" + (int) currentRadius + " blocks &8| &7Alive: &f" + alivePlayers.size()));
        startTimerTask();
        startBorderTask();
        startVisualTask();
    }

    @Override
    public void onStop() {
        ended = true;
        HandlerList.unregisterAll(this);
        if (timerTask != null) timerTask.cancel();
        if (borderTask != null) borderTask.cancel();
        if (visualTask != null) visualTask.cancel();
        alivePlayers.clear();
        eliminatedSpectators.clear();
        kills.clear();
    }

    @Override
    public void onPlayerQuit(Player p) {
        eliminate(p, null, true);
        eliminatedSpectators.remove(p.getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) eliminate(e.getPlayer(), null, true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        if (!alivePlayers.contains(victim.getUniqueId())) return;

        e.setDeathMessage(null);
        e.setDroppedExp(0);

        Player killer = victim.getKiller();
        eliminate(victim, killer, false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        final Player p = e.getPlayer();
        if (!eliminatedSpectators.contains(p.getUniqueId())) return;
        if (ended || !manager.isEventRunning()) return;

        Location spec = spectatorOverride;
        if (spec == null) spec = manager.getLocation("lms", mapName, "spectator");
        if (spec == null) spec = center;
        final Location finalSpec = spec == null ? p.getWorld().getSpawnLocation() : spec.clone().add(0.0D, 1.0D, 0.0D);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (ended) return;
            manager.applyEliminatedSpectator(p, finalSpec);
        }, 1L);
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        Player damager = resolveAttacker(e);
        if (!manager.isPlayerInEvent(victim) && (damager == null || !manager.isPlayerInEvent(damager))) return;
        if (damager == null || !alivePlayers.contains(victim.getUniqueId())
                || !alivePlayers.contains(damager.getUniqueId())) {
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
    public void onMove(PlayerMoveEvent e) {
        if (!alivePlayers.contains(e.getPlayer().getUniqueId())) return;
        if (center == null || !sameWorld(e.getPlayer().getLocation(), center)) return;
        if (distanceFlat(e.getPlayer().getLocation(), center) > currentRadius + 2.0D) {
            pushInside(e.getPlayer());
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

    private void eliminate(Player victim, Player killer, boolean quit) {
        if (victim == null || ended || !alivePlayers.remove(victim.getUniqueId())) return;

        if (killer != null && alivePlayers.contains(killer.getUniqueId())) {
            kills.merge(killer.getUniqueId(), 1, Integer::sum);
            plugin.getStatsManager().addStat(killer.getUniqueId(), "lms_kills", 1);
            killer.playSound(killer.getLocation(), Sound.NOTE_PLING, 1.0F, 1.8F);
        }

        plugin.getStatsManager().addStat(victim.getUniqueId(), "lms_deaths", 1);
        eliminatedSpectators.add(victim.getUniqueId());

        String by = killer == null ? "" : " &8(&7by &f" + killer.getName() + "&8)";
        if (!quit) {
            Bukkit.broadcastMessage(ChatUtil.color("&6&lLMS &8» &c" + victim.getName() + " &7was eliminated" + by + "&7. &f" + alivePlayers.size() + " &7remaining."));
        } else {
            Bukkit.broadcastMessage(ChatUtil.color("&6&lLMS &8» &c" + victim.getName() + " &7left the event. &f" + alivePlayers.size() + " &7remaining."));
        }

        checkWin();
    }

    private void checkWin() {
        if (ended || !manager.isEventRunning()) return;
        if (alivePlayers.size() > 1) return;

        if (alivePlayers.size() == 1) {
            Player winner = Bukkit.getPlayer(alivePlayers.iterator().next());
            endGame(winner, winner != null ? winner.getName() + " Wins!" : "Draw");
        } else {
            endGame(null, "Draw");
        }
    }

    private void endGame(Player winner, String reason) {
        if (ended) return;
        ended = true;

        if (winner != null) {
            plugin.getStatsManager().addStat(winner.getUniqueId(), "wins", 1);
            plugin.getStatsManager().addStat(winner.getUniqueId(), "lms_wins", 1);
            EventManager.MinigameWinReward reward = manager.giveToken(winner, 1);
            manager.announceMinigameWinner(
                    "&6&l★ LMS WINNER ★",
                    "&f" + winner.getName() + " &7is the last player standing!",
                    1,
                    reward,
                    formatKillLine(winner));
            winner.playSound(winner.getLocation(), Sound.LEVEL_UP, 1.0F, 1.2F);
            if (plugin.getSeasonArchiveManager() != null) {
                plugin.getSeasonArchiveManager().recordLmsWinner(winner, kills.getOrDefault(winner.getUniqueId(), 0));
            }
        } else {
            Bukkit.broadcastMessage(ChatUtil.color("&6&lLMS &8» &7The event ended with no winner."));
            if (plugin.getSeasonArchiveManager() != null) {
                plugin.getSeasonArchiveManager().markLmsCompletedWithoutWinner();
            }
        }

        if (hostCentered) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                for (Player admin : Bukkit.getOnlinePlayers()) {
                    if (!admin.hasPermission("apex.admin")) continue;
                    admin.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
                    admin.sendMessage(ChatUtil.color("&6&lSEASON FINALE &8» &aLMS complete."));
                    admin.sendMessage(ChatUtil.color("&7Next: &f/apexcore seasonend"));
                    admin.sendMessage(ChatUtil.color("&7&oShift-click Archive + Reset in the GUI."));
                    admin.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
                }
            }, 5L);
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> manager.endEvent(reason), 3L);
    }

    private void startTimerTask() {
        timerTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (ended || !manager.isEventRunning()) { cancel(); return; }
                if (timeLeft <= 0) {
                    endByMostKills();
                    cancel();
                    return;
                }
                if (timeLeft == 1800 || timeLeft == 1200 || timeLeft == 900 || timeLeft == 600
                        || timeLeft == 300 || timeLeft == 120 || timeLeft == 60 || timeLeft == 30
                        || timeLeft == 10 || timeLeft <= 5) {
                    Bukkit.broadcastMessage(ChatUtil.color("&6&lLMS &8» &7Time left: &f" + formatTime(timeLeft) + " &8| &7Alive: &f" + alivePlayers.size()));
                }
                timeLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void startBorderTask() {
        borderTask = new BukkitRunnable() {
            private int elapsed = 0;
            private int nextShrink = shrinkDelay;

            @Override
            public void run() {
                if (ended || !manager.isEventRunning()) { cancel(); return; }
                elapsed++;

                for (UUID uuid : new HashSet<>(alivePlayers)) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p == null || !p.isOnline()) continue;
                    applyBorder(p);
                }

                if (elapsed >= nextShrink && currentRadius > finalRadius) {
                    currentRadius = Math.max(finalRadius, currentRadius - radiusStep);
                    nextShrink += shrinkInterval;
                    Bukkit.broadcastMessage(ChatUtil.color("&6&lLMS &8» &cBorder shrunk! &7New radius: &f" + (int) currentRadius + " blocks"));
                    playSoundToPlayers(Sound.NOTE_PLING, 1.4F);
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void startVisualTask() {
        visualTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (ended || !manager.isEventRunning() || center == null || center.getWorld() == null) { cancel(); return; }
                drawBorderRing();
                for (UUID uuid : alivePlayers) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p == null || !p.isOnline()) continue;
                    double dist = sameWorld(p.getLocation(), center) ? distanceFlat(p.getLocation(), center) : currentRadius + 1.0D;
                    String status = dist > currentRadius ? "&cOUTSIDE" : "&aSAFE";
                    ActionBar.send(p, "&6&lLMS &8| &7Alive &f" + alivePlayers.size() + " &8| &7Border &f" + (int) currentRadius + " &8| " + status);
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void applyBorder(Player p) {
        if (center == null || !sameWorld(p.getLocation(), center)) {
            p.damage(borderDamage);
            return;
        }

        double distance = distanceFlat(p.getLocation(), center);
        if (distance <= currentRadius) return;

        p.damage(borderDamage);
        p.sendMessage(ChatUtil.color("&6&lLMS &8» &cReturn to the warzone border!"));
        pushInside(p);
    }

    private void pushInside(Player p) {
        if (center == null || p.getLocation().getWorld() == null) return;
        Location loc = p.getLocation();
        Vector towardCenter = center.toVector().subtract(loc.toVector());
        towardCenter.setY(0.18D);
        if (towardCenter.lengthSquared() > 0.0D) {
            towardCenter.normalize().multiply(0.75D);
            towardCenter.setY(0.18D);
            p.setVelocity(towardCenter);
        }
    }

    private void drawBorderRing() {
        World world = center.getWorld();
        if (world == null || currentRadius > 220) return;
        double step = Math.max(8.0D, currentRadius / 12.0D);
        for (double angle = 0.0D; angle < Math.PI * 2.0D; angle += Math.PI / step) {
            double x = center.getX() + Math.cos(angle) * currentRadius;
            double z = center.getZ() + Math.sin(angle) * currentRadius;
            Location point = new Location(world, x, center.getY() + 1.0D, z);
            world.playEffect(point, Effect.COLOURED_DUST, 0);
        }
    }

    private void endByMostKills() {
        Player best = null;
        int bestKills = -1;
        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            int amount = kills.getOrDefault(uuid, 0);
            if (amount > bestKills) {
                bestKills = amount;
                best = p;
            }
        }
        endGame(best, best != null ? best.getName() + " Wins by kills!" : "Time Limit");
    }

    private Location randomSpawn() {
        return spawns.get(ThreadLocalRandom.current().nextInt(spawns.size())).clone().add(0.0D, 0.5D, 0.0D);
    }

    private Location calculateCenter() {
        if (spawns.isEmpty()) return null;
        World world = spawns.get(0).getWorld();
        double x = 0.0D, y = 0.0D, z = 0.0D;
        int count = 0;
        for (Location loc : spawns) {
            if (loc == null || loc.getWorld() == null) continue;
            if (world != null && !loc.getWorld().equals(world)) continue;
            x += loc.getX();
            y += loc.getY();
            z += loc.getZ();
            count++;
        }
        if (count <= 0) return null;
        return new Location(world, x / count, y / count, z / count);
    }

    private void loadSettings() {
        String base = "events.lms.";
        this.timeLeft = plugin.getConfig().getInt(base + "time-limit-seconds", DEFAULT_TIME_LIMIT_SECONDS);
        this.currentRadius = plugin.getConfig().getDouble(base + "start-radius", DEFAULT_START_RADIUS);
        this.finalRadius = plugin.getConfig().getDouble(base + "final-radius", DEFAULT_FINAL_RADIUS);
        this.shrinkDelay = plugin.getConfig().getInt(base + "shrink.delay-seconds", DEFAULT_SHRINK_DELAY_SECONDS);
        this.shrinkInterval = plugin.getConfig().getInt(base + "shrink.interval-seconds", DEFAULT_SHRINK_INTERVAL_SECONDS);
        this.radiusStep = plugin.getConfig().getInt(base + "shrink.radius-step", DEFAULT_RADIUS_STEP);
        this.borderDamage = plugin.getConfig().getDouble(base + "outside-border.damage", DEFAULT_BORDER_DAMAGE);

        if (currentRadius < 5.0D) currentRadius = DEFAULT_START_RADIUS;
        if (finalRadius < 3.0D) finalRadius = DEFAULT_FINAL_RADIUS;
        if (finalRadius > currentRadius) finalRadius = Math.max(3.0D, currentRadius / 2.0D);
        if (shrinkDelay < 5) shrinkDelay = DEFAULT_SHRINK_DELAY_SECONDS;
        if (shrinkInterval < 5) shrinkInterval = DEFAULT_SHRINK_INTERVAL_SECONDS;
        if (radiusStep < 1) radiusStep = DEFAULT_RADIUS_STEP;
        if (borderDamage < 0.0D) borderDamage = DEFAULT_BORDER_DAMAGE;
    }

    private String formatKillLine(Player winner) {
        int amount = winner == null ? 0 : kills.getOrDefault(winner.getUniqueId(), 0);
        return "&7Kills: &6" + amount;
    }

    private static boolean sameWorld(Location a, Location b) {
        return a != null && b != null && a.getWorld() != null && b.getWorld() != null && a.getWorld().equals(b.getWorld());
    }

    private static double distanceFlat(Location a, Location b) {
        double x = a.getX() - b.getX();
        double z = a.getZ() - b.getZ();
        return Math.sqrt(x * x + z * z);
    }

    private static String formatTime(int seconds) {
        int minutes = seconds / 60;
        int remaining = seconds % 60;
        if (minutes <= 0) return remaining + "s";
        if (remaining == 0) return minutes + "m";
        return String.format(Locale.US, "%dm %02ds", minutes, remaining);
    }

    private void playSoundToPlayers(Sound sound, float pitch) {
        for (UUID uuid : manager.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.playSound(p.getLocation(), sound, 0.8F, pitch);
        }
    }

    // ── Accessors for BoardTask sidebar ──────────────────────────────────────

    public int getAliveCount() {
        return alivePlayers.size();
    }

    public int getBorderRadius() {
        return (int) currentRadius;
    }

    public int getTimeLeftSeconds() {
        return timeLeft;
    }

    public Map<UUID, Integer> getKillSnapshot() {
        return new HashMap<>(kills);
    }

    public boolean isAlive(UUID uuid) {
        return alivePlayers.contains(uuid);
    }

    public List<String> getAliveNames() {
        List<String> names = new ArrayList<String>();
        for (UUID id : alivePlayers) {
            Player p = Bukkit.getPlayer(id);
            names.add(p != null ? p.getName() : "?");
        }
        return names;
    }

    public boolean isEliminated(UUID uuid) {
        return eliminatedSpectators.contains(uuid);
    }

    public static String formatTimeDisplay(int seconds) {
        return formatTime(seconds);
    }
}
