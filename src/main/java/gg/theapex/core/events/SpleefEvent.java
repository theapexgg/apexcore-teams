package gg.theapex.core.events;

import com.sk89q.worldedit.BlockVector;
import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.listeners.SwitchSnowballListener;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BlockIterator;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class SpleefEvent extends GameEvent implements Listener {

    private final List<UUID> alivePlayers = new ArrayList<>();
    private final List<Location> spawnPoints = new ArrayList<>();
    private final Location specSpawn;
    private final String regionName;
    private final World world;

    private boolean gracePeriod = true;
    private boolean ended = false;
    private BukkitTask heartbeatTask;
    /** 1.8 ProjectileHitEvent can zero velocity — snapshot at throw. */
    private final Map<UUID, Vector> snowballVelocity = new HashMap<UUID, Vector>();

    public SpleefEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName = mapName;
        for (int i = 1; i <= 4; i++) {
            Location loc = manager.getLocation("spleef", mapName, "L" + i);
            if (loc != null) spawnPoints.add(loc);
        }
        this.specSpawn  = manager.getLocation("spleef", mapName, "spectator");
        this.regionName = plugin.getConfig().getString(
                "events.spleef.regions." + mapName.toLowerCase(), "spleef_" + mapName.toLowerCase());
        this.world = spawnPoints.isEmpty() ? Bukkit.getWorlds().get(0) : spawnPoints.get(0).getWorld();
    }

    @Override public String getName() { return "Spleef"; }

    @Override
    public void onStart() {
        Set<UUID> lobbyPlayers = manager.getPlayers();
        if (lobbyPlayers.size() < 2) {
            plugin.getLogger().warning("[Spleef] Setup error for map '" + mapName + "': not enough players.");
            manager.endEvent("Setup error.");
            return;
        }
        if (spawnPoints.isEmpty()) {
            plugin.getLogger().warning("[Spleef] Setup error for map '" + mapName + "': missing L1-L4 spawn locations.");
            manager.endEvent("Setup error.");
            return;
        }
        if (specSpawn == null) {
            plugin.getLogger().warning("[Spleef] Setup warning for map '" + mapName + "': missing spectator location.");
        }
        if (getRegion() == null) {
            plugin.getLogger().warning("[Spleef] Setup error for map '" + mapName + "': missing WorldGuard region '" + regionName + "'.");
            manager.endEvent("Setup error.");
            return;
        }
        if (!fillFloor(Material.SNOW_BLOCK)) {
            plugin.getLogger().warning("[Spleef] Setup error for map '" + mapName + "': could not reset arena floor.");
            manager.endEvent("Setup error.");
            return;
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        alivePlayers.clear();
        alivePlayers.addAll(lobbyPlayers);
        gracePeriod = true;
        ended = false;

        for (UUID uuid : lobbyPlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(20);
            giveSpleefKit(p);
            p.teleport(spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size())));
        }

        new BukkitRunnable() {
            int count = 10;
            @Override public void run() {
                if (!manager.isEventRunning() || ended) { cancel(); return; }
                if (count <= 0) {
                    gracePeriod = false;
                    manager.broadcast("&b&lSPLEEF STARTED!");
                    cancel();
                    return;
                }
                String color = (count <= 3) ? "&c" : "&e";
                // Use TitleUtils — consistent with rest of codebase
                for (UUID uuid : manager.getPlayers()) {
                    Player pl = Bukkit.getPlayer(uuid);
                    if (pl != null) TitleUtils.sendTitle(pl, color + "&l" + count, "&7Get Ready...", 2, 18, 4);
                }
                count--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        this.heartbeatTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkWin, 20L, 20L);
    }

    @Override
    public void onStop() {
        ended = true;
        HandlerList.unregisterAll(this);
        if (heartbeatTask != null) heartbeatTask.cancel();
        snowballVelocity.clear();
        fillFloor(Material.SNOW_BLOCK);
        alivePlayers.clear();
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        if (!alivePlayers.contains(e.getPlayer().getUniqueId()) || gracePeriod) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        breakSnowBlock(e.getPlayer(), e.getBlock());
    }

    @EventHandler
    public void onSnowballLaunch(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof Snowball)) return;
        if (SwitchSnowballListener.isSwitchProjectile(e.getEntity())) return;
        if (!(e.getEntity().getShooter() instanceof Player)) return;
        Player shooter = (Player) e.getEntity().getShooter();
        if (!alivePlayers.contains(shooter.getUniqueId())) return;
        if (gracePeriod || ended) {
            e.setCancelled(true);
            return;
        }
        snowballVelocity.put(e.getEntity().getUniqueId(), e.getEntity().getVelocity().clone());
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof Snowball)) return;
        Snowball snowball = (Snowball) e.getEntity();
        if (SwitchSnowballListener.isSwitchProjectile(snowball)) return;
        Vector velocity = snowballVelocity.remove(snowball.getUniqueId());
        if (velocity == null) velocity = snowball.getVelocity();
        if (!(snowball.getShooter() instanceof Player)) return;
        Player shooter = (Player) snowball.getShooter();
        if (!alivePlayers.contains(shooter.getUniqueId()) || gracePeriod || ended) return;
        Block hit = resolveSnowballBreakBlock(snowball, velocity);
        if (hit != null) breakSnowBlock(shooter, hit);
    }

    /**
     * Snowballs knock alive players (0 HP) and still register if WorldGuard pvp is off.
     * Other damage stays cancelled so shovels cannot kill.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onSnowballHitPlayer(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (!(e.getDamager() instanceof Snowball)) return;

        Player victim = (Player) e.getEntity();
        Snowball snowball = (Snowball) e.getDamager();
        if (SwitchSnowballListener.isSwitchProjectile(snowball)) return;
        if (!alivePlayers.contains(victim.getUniqueId()) || gracePeriod || ended) {
            e.setCancelled(true);
            return;
        }
        if (!(snowball.getShooter() instanceof Player)) {
            e.setCancelled(true);
            return;
        }
        Player shooter = (Player) snowball.getShooter();
        if (!alivePlayers.contains(shooter.getUniqueId())
                || shooter.getUniqueId().equals(victim.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        e.setCancelled(false);
        e.setDamage(0.0D);
        victim.setNoDamageTicks(0);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!alivePlayers.contains(e.getPlayer().getUniqueId())) return;
        ProtectedRegion reg = getRegion();
        if (reg != null && e.getPlayer().getLocation().getY() < getFloorY(reg) - 2) {
            eliminate(e.getPlayer(), "fell");
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (!alivePlayers.contains(e.getEntity().getUniqueId())) return;
        if (e instanceof EntityDamageByEntityEvent
                && ((EntityDamageByEntityEvent) e).getDamager() instanceof Snowball) {
            return;
        }
        e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (alivePlayers.contains(e.getPlayer().getUniqueId())) {
            eliminate(e.getPlayer(), "disconnected");
        }
    }

    /**
     * Eliminates a player from the match.
     * Calls manager.leaveEvent() which in turn calls onPlayerQuit() below.
     * The guard in onPlayerQuit() prevents a double-remove.
     */
    private void eliminate(Player p, String reason) {
        if (!alivePlayers.contains(p.getUniqueId())) return;
        alivePlayers.remove(p.getUniqueId());
        plugin.getStatsManager().addStat(p.getUniqueId(), "spleef_deaths", 1);
        manager.broadcast("&b" + p.getName() + " &7eliminated! (" + reason + ")");
        manager.leaveEvent(p); // this triggers onPlayerQuit() below — guard prevents re-entry
        checkWin();
    }

    private boolean checkWin() {
        if (ended || !manager.isEventRunning()) return false;
        if (alivePlayers.size() <= 1) {
            if (alivePlayers.isEmpty()) {
                endGame("Draw");
            } else {
                Player w = Bukkit.getPlayer(alivePlayers.get(0));
                if (w != null) {
                    plugin.getStatsManager().addStat(w.getUniqueId(), "wins", 1);
                    plugin.getStatsManager().addStat(w.getUniqueId(), "spleef_wins", 1);
                    EventManager.MinigameWinReward reward = manager.giveToken(w, 1);
                    manager.announceMinigameWinner(
                            "&b&l★ SPLEEF WINNER ★",
                            "&f" + w.getName() + " &7was last standing on the snow!",
                            1, reward);
                }
                endGame(w != null ? w.getName() + " Wins!" : "Ended");
            }
            return true;
        }
        return false;
    }

    private void endGame(String msg) {
        if (ended) return;
        ended = true;
        if (heartbeatTask != null) heartbeatTask.cancel();
        Bukkit.getScheduler().runTask(plugin, () -> manager.endEvent(msg));
    }

    /**
     * FIX: fills only the floor Y layer (min Y of region), NOT the entire 3D region volume.
     * Previously iterated all Y levels, overwriting walls, ceiling, and air with SNOW_BLOCK.
     */
    private boolean fillFloor(Material mat) {
        ProtectedRegion reg = getRegion();
        if (reg == null) return false;
        BlockVector min = reg.getMinimumPoint();
        BlockVector max = reg.getMaximumPoint();
        int floorY = getFloorY(reg);
        for (int x = min.getBlockX(); x <= max.getBlockX(); x++) {
            for (int z = min.getBlockZ(); z <= max.getBlockZ(); z++) {
                world.getBlockAt(x, floorY, z).setType(mat);
            }
        }
        return true;
    }

    private int getFloorY(ProtectedRegion reg) {
        return plugin.getConfig().getInt("events.spleef.floor-y." + mapName.toLowerCase(),
                reg.getMinimumPoint().getBlockY());
    }

    private ProtectedRegion getRegion() {
        if (world == null || WGBukkit.getRegionManager(world) == null) return null;
        return WGBukkit.getRegionManager(world).getRegion(regionName);
    }

    private boolean isInRegion(Location loc) {
        ProtectedRegion r = getRegion();
        return r != null && r.contains(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    private void breakSnowBlock(Player player, Block b) {
        if (isBreakableSnow(b)) {
            b.setType(Material.AIR);
            player.getInventory().addItem(new ItemStack(Material.SNOW_BALL));
        }
    }

    /**
     * 1.8 has no {@code getHitBlock()} / {@code getHitEntity()}. Ray along throw,
     * then snow under a nearby player (entity hits eat the projectile first).
     */
    private Block resolveSnowballBreakBlock(Snowball snowball, Vector velocity) {
        Location impact = snowball.getLocation();
        Block alongRay = findSnowAlongVelocity(impact, velocity);
        if (alongRay != null) return alongRay;

        Player near = nearestAlivePlayer(impact, 1.75D);
        if (near != null) {
            Block under = near.getLocation().getBlock().getRelative(BlockFace.DOWN);
            if (isBreakableSnow(under)) return under;
        }

        return findSnowNear(impact);
    }

    private Block findSnowAlongVelocity(Location impact, Vector velocity) {
        World world = impact.getWorld();
        if (world == null || velocity == null || velocity.lengthSquared() < 1.0E-6) return null;
        Vector dir = velocity.clone().normalize();
        Vector start = impact.toVector().subtract(dir.clone().multiply(0.75D));
        try {
            BlockIterator it = new BlockIterator(world, start, dir, 0.0D, 3);
            while (it.hasNext()) {
                Block b = it.next();
                if (isBreakableSnow(b)) return b;
                if (b.getType() != Material.AIR) break;
            }
        } catch (IllegalStateException ignored) {
        }
        return null;
    }

    private Block findSnowNear(Location impact) {
        Block origin = impact.getBlock();
        for (int dy = 0; dy <= 2; dy++) {
            Block found = firstSnowAround(origin.getRelative(0, -dy, 0));
            if (found != null) return found;
        }
        return null;
    }

    private Block firstSnowAround(Block origin) {
        if (isBreakableSnow(origin)) return origin;
        BlockFace[] faces = {
                BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH,
                BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
        };
        for (int i = 0; i < faces.length; i++) {
            Block b = origin.getRelative(faces[i]);
            if (isBreakableSnow(b)) return b;
        }
        return null;
    }

    private Player nearestAlivePlayer(Location loc, double maxDist) {
        if (loc.getWorld() == null) return null;
        Player closest = null;
        double best = maxDist * maxDist;
        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            if (!p.getWorld().equals(loc.getWorld())) continue;
            double d = p.getLocation().distanceSquared(loc);
            if (d <= best) {
                best = d;
                closest = p;
            }
        }
        return closest;
    }

    private boolean isBreakableSnow(Block b) {
        return b != null && b.getType() == Material.SNOW_BLOCK && isInRegion(b.getLocation());
    }

    private void giveSpleefKit(Player p) {
        p.getInventory().clear();
        p.getInventory().setItem(0, new ItemStack(Material.DIAMOND_SPADE));
        p.getInventory().setItem(1, new ItemStack(Material.SNOW_BALL, 16));
    }

    // ── GameEvent Overrides ───────────────────────────────────────────────────

    @Override
    public void onPlayerJoin(Player p) {
        p.setGameMode(GameMode.SPECTATOR);
        if (specSpawn != null) p.teleport(specSpawn);
        manager.offerSpectatorExit(p, false);
    }

    @Override
    public void onPlayerQuit(Player p) {
        // Called by EventManager.leaveEvent() after eliminate() has already removed
        // the player from alivePlayers — the contains() guard prevents re-entry.
        // We do NOT call eliminate() again here to avoid the loop.
        if (alivePlayers.contains(p.getUniqueId())) {
            alivePlayers.remove(p.getUniqueId());
            if (!gracePeriod) checkWin();
        }
    }

    @Override
    public void onPlayerDeath(Player p) {
        eliminate(p, "died");
    }

    // ── Accessors for BoardTask sidebar ──────────────────────────────────────

    public int getAliveCount() {
        return alivePlayers.size();
    }

    public boolean isGracePeriod() {
        return gracePeriod;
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
