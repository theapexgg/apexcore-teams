package gg.theapex.core.events;

import com.sk89q.worldedit.BlockVector;
import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.DecentHologramsAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.managers.ItemManager;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GroundItemCleanupUtil;
import gg.theapex.core.utils.PlayerWorldBorderUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Loot last-standing minigame. Per-player world-border packets (never the warzone WorldBorder).
 */
public class HungerGamesEvent extends GameEvent implements Listener {

    private static final int DEFAULT_GRACE_SECONDS = 12;
    private static final int DEFAULT_START_COUNTDOWN = 3;
    private static final int DEFAULT_DURATION_SECONDS = 600;
    private static final double DEFAULT_START_RADIUS = 80.0D;
    private static final double DEFAULT_FINAL_RADIUS = 12.0D;
    private static final int DEFAULT_SHRINK_DELAY = 108;
    private static final int DEFAULT_SHRINK_INTERVAL = 20;
    private static final int DEFAULT_RADIUS_STEP = 10;
    private static final double DEFAULT_BORDER_DAMAGE = 2.0D;
    private static final int DEFAULT_REFILL_MIN = 240;
    private static final int DEFAULT_REFILL_MAX = 360;
    private static final int DEFAULT_FEAST_CHESTS = 4;
    private static final int DEFAULT_DEATHMATCH_ALIVE = 3;
    private static final int MAX_CACHED_CHESTS = 64;
    private static final int HOLOS_PER_TICK = 8;
    private static final int BORDER_WARNING_BLOCKS = 5;
    private static final long BORDER_LERP_MS = 1500L;
    private static final long OUTSIDE_CHAT_MS = 5000L;
    private static final String HOLO_PREFIX = "apex-hg-";
    private static final String TRACKER_NAME = "&6Tracker";

    private final List<UUID> alivePlayers = new ArrayList<UUID>();
    private final Set<UUID> eliminatedSpectators = new HashSet<UUID>();
    private final List<Location> spawns = new ArrayList<Location>();
    private final Map<UUID, Integer> kills = new HashMap<UUID, Integer>();
    private final Map<UUID, Location> padLocations = new HashMap<UUID, Location>();
    private final Map<Location, ItemStack[]> chestSnapshots = new HashMap<Location, ItemStack[]>();
    private final List<Location> chestLocations = new ArrayList<Location>();
    private final List<PlacedBlock> feastPlaced = new ArrayList<PlacedBlock>();
    private final List<HoloJob> pendingHolos = new ArrayList<HoloJob>();
    private final Set<String> holoIds = new HashSet<String>();
    private final Set<UUID> borderViewers = new HashSet<UUID>();
    private final Map<UUID, Long> lastOutsideChat = new HashMap<UUID, Long>();
    private final List<String> aliveNameSnapshot = new ArrayList<String>();

    private Location center;
    private Location specSpawn;
    private String regionName;
    private World world;

    private BukkitTask timerTask;
    private BukkitTask borderTask;
    private BukkitTask visualTask;
    private BukkitTask startCountdownTask;
    private BukkitTask holoTask;
    private boolean listenersRegistered = false;

    private boolean ended = false;
    private boolean gracePeriod = true;
    private boolean padLocked = false;
    private boolean feastDone = false;
    private boolean deathmatchDone = false;
    private int padLockLeft;
    private int startCountdownSeconds;
    private int graceLeft;
    private int timeLeft;
    private int shrinkDelay;
    private int shrinkInterval;
    private int radiusStep;
    private int refillMin;
    private int refillMax;
    private int feastChestCount;
    private int deathmatchAlive;
    private int matchElapsed;
    private int nextRefillAt;
    private double currentRadius;
    private double startRadius;
    private double finalRadius;
    private double borderDamage;

    public HungerGamesEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName = mapName;
        for (int i = 1; i <= padSlots(); i++) {
            Location loc = manager.getLocation("hungergames", mapName, "L" + i);
            if (loc != null) spawns.add(loc);
        }
        this.center = manager.getLocation("hungergames", mapName, "center");
        this.specSpawn = manager.getLocation("hungergames", mapName, "spectator");
        this.regionName = plugin.getConfig().getString("events.hungergames.regions." + mapName.toLowerCase());
        this.world = !spawns.isEmpty() ? spawns.get(0).getWorld() : (center != null ? center.getWorld() : null);
        loadSettings();
    }

    @Override
    public String getName() {
        return "Hunger Games";
    }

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
        if (center == null) center = midpoint(spawns);
        if (center == null || center.getWorld() == null) {
            manager.endEvent("Hunger Games center is not configured.");
            return;
        }
        if (world == null) world = center.getWorld();

        ensureListeners();
        ended = false;
        gracePeriod = true;
        padLocked = true;
        feastDone = false;
        deathmatchDone = false;
        matchElapsed = 0;
        padLockLeft = startCountdownSeconds;
        alivePlayers.addAll(players);
        stripOrphanHolos();
        fillChests();
        startHoloTask();

        for (UUID uuid : players) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(20.0);
            p.setFoodLevel(20);
            p.setFireTicks(0);
            p.getInventory().clear();
            p.getInventory().setArmorContents(null);
            p.updateInventory();
            Location pad = padLocations.get(uuid);
            if (pad == null) {
                pad = nextFreePad();
                if (pad != null) padLocations.put(uuid, pad);
            }
            if (pad != null) p.teleport(pad);
        }

        manager.broadcast("&6&lHUNGER GAMES &8» &7Nametags are anonymous this match.");
        manager.refreshAnonymousIdentity();
        startVisualTask();
        if (startCountdownSeconds > 0) {
            manager.broadcast("&6&lHUNGER GAMES &8» &7Hold your pad.");
            startPadCountdown();
        } else {
            releasePads();
        }
    }

    @Override
    public void onStop() {
        ended = true;
        padLocked = false;
        HandlerList.unregisterAll(this);
        listenersRegistered = false;
        if (timerTask != null) timerTask.cancel();
        if (borderTask != null) borderTask.cancel();
        if (visualTask != null) visualTask.cancel();
        if (startCountdownTask != null) startCountdownTask.cancel();
        if (holoTask != null) holoTask.cancel();
        restoreChests();
        restoreFeastBlocks();
        removeAllHolos();
        vacuumBowl();
        restoreAllWorldBorders();
        alivePlayers.clear();
        eliminatedSpectators.clear();
        kills.clear();
        padLocations.clear();
        chestLocations.clear();
        feastPlaced.clear();
        pendingHolos.clear();
        holoIds.clear();
        lastOutsideChat.clear();
        aliveNameSnapshot.clear();
    }

    @Override
    public void onPlayerQuit(Player p) {
        restoreWorldBorder(p);
        removePlayer(p);
        eliminatedSpectators.remove(p.getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        removePlayer(e.getPlayer());
    }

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
                return;
            }
        } else if (manager.isPlayerInEvent(victim)) {
            e.setCancelled(true);
            return;
        }
        if (victimAlive && (gracePeriod || padLocked)) {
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
        e.setDroppedExp(0);

        Player killer = victim.getKiller();
        if (killer != null && alivePlayers.contains(killer.getUniqueId())) {
            kills.merge(killer.getUniqueId(), 1, Integer::sum);
            plugin.getStatsManager().addStat(killer.getUniqueId(), "hungergames_kills", 1);
            killer.sendMessage(ChatUtil.color("&6&lHUNGER GAMES &8» &aKill! &7(" + kills.get(killer.getUniqueId()) + ")"));
        }
        plugin.getStatsManager().addStat(victim.getUniqueId(), "hungergames_deaths", 1);

        alivePlayers.remove(victim.getUniqueId());
        manager.broadcast("&6&lHUNGER GAMES &8» &c" + victim.getName() + " &7out. &f" + alivePlayers.size() + " &7left.");
        checkWin();
        if (ended || !manager.isEventRunning()) return;
        eliminatedSpectators.add(victim.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        if (!eliminatedSpectators.contains(p.getUniqueId())) return;
        if (ended || !manager.isEventRunning()) return;
        Location spec = specSpawn != null ? specSpawn : (spawns.isEmpty() ? p.getWorld().getSpawnLocation() : spawns.get(0));
        final Location dest = spec.clone();
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (ended) return;
                manager.applyEliminatedSpectator(p, dest);
            }
        }, 1L);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!alivePlayers.contains(p.getUniqueId()) && !padLocations.containsKey(p.getUniqueId())) return;
        if (padLocked) {
            Location to = e.getTo();
            if (to == null) return;
            Location from = e.getFrom();
            if (from.getBlockX() == to.getBlockX()
                    && from.getBlockY() == to.getBlockY()
                    && from.getBlockZ() == to.getBlockZ()) {
                return;
            }
            Location pad = padLocations.get(p.getUniqueId());
            Location snap = (pad != null ? pad : from).clone();
            snap.setYaw(to.getYaw());
            snap.setPitch(to.getPitch());
            e.setTo(snap);
            return;
        }
        if (gracePeriod) return;
        if (center == null || !sameWorld(p.getLocation(), center)) return;
        if (outsideSquare(p.getLocation())) {
            pushInside(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!manager.isPlayerInEvent(p)) return;
        if (padLocked) {
            e.setCancelled(true);
            return;
        }
        ItemStack hand = p.getItemInHand();
        if (hand != null && hand.getType() == Material.ENDER_PEARL) {
            e.setCancelled(true);
            p.updateInventory();
            p.sendMessage(ChatUtil.color("&6&lHUNGER GAMES &8» &7No pearls."));
            return;
        }
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            Material type = e.getClickedBlock().getType();
            if (type == Material.CHEST || type == Material.TRAPPED_CHEST) {
                if (!alivePlayers.contains(p.getUniqueId())) {
                    e.setCancelled(true);
                }
            }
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

    private void startTimerTask() {
        timerTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (ended || !manager.isEventRunning()) {
                    cancel();
                    return;
                }
                matchElapsed++;
                refreshAliveNames();
                if (gracePeriod) {
                    if (graceLeft <= 0) {
                        gracePeriod = false;
                        manager.broadcast("&6&lHUNGER GAMES &8» &cPvP is on.");
                        playSound(Sound.ENDERDRAGON_GROWL, 1.0F);
                    } else {
                        if (graceLeft <= 5 || graceLeft == 10) {
                            manager.broadcast("&6&lHUNGER GAMES &8» &eGrace &f" + graceLeft + "s");
                        }
                        graceLeft--;
                    }
                } else {
                    maybeRefill();
                    maybeDeathmatch();
                }
                if (timeLeft <= 0) {
                    endByMostKills();
                    cancel();
                    return;
                }
                if (timeLeft == 180 || timeLeft == 60 || timeLeft == 30 || timeLeft == 10) {
                    manager.broadcast("&6&lHUNGER GAMES &8» &7" + formatTime(timeLeft) + " left. &f" + alivePlayers.size() + " &7alive.");
                }
                timeLeft--;
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void startBorderTask() {
        borderTask = new BukkitRunnable() {
            private int elapsed = 0;
            private int nextShrink;

            @Override
            public void run() {
                if (ended || !manager.isEventRunning()) {
                    cancel();
                    return;
                }
                if (nextShrink == 0) nextShrink = shrinkDelay;
                elapsed++;
                if (gracePeriod) return;

                for (UUID uuid : new ArrayList<UUID>(alivePlayers)) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p == null || !p.isOnline()) continue;
                    applyBorder(p);
                }

                if (elapsed >= nextShrink && currentRadius > finalRadius) {
                    double oldRadius = currentRadius;
                    currentRadius = Math.max(finalRadius, currentRadius - radiusStep);
                    nextShrink += shrinkInterval;
                    lerpWorldBorder(oldRadius, currentRadius);
                    manager.broadcast("&6&lHUNGER GAMES &8» &cBorder shrinking. &7Radius &f" + (int) currentRadius);
                    playSound(Sound.NOTE_PLING, 1.4F);
                    if (!feastDone) {
                        spawnFeast();
                    }
                    maybeDeathmatch();
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void startVisualTask() {
        visualTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (ended || !manager.isEventRunning() || center == null || center.getWorld() == null) {
                    cancel();
                    return;
                }
                refreshAliveNames();
                for (UUID uuid : new ArrayList<UUID>(alivePlayers)) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p == null || !p.isOnline()) continue;
                    if (padLocked) {
                        ActionBar.send(p, ChatUtil.color(
                                "&6&lHUNGER GAMES &8» &eHold pad &f" + padLockLeft));
                        continue;
                    }
                    boolean out = outsideSquare(p.getLocation());
                    String status = gracePeriod ? "&eGRACE"
                            : (deathmatchDone ? "&cDEATHMATCH"
                            : (feastDone ? "&6FEAST"
                            : (out ? "&cOUTSIDE" : "&aSAFE")));
                    ActionBar.send(p, ChatUtil.color(
                            "&6&lHUNGER GAMES &8» &7Alive &f" + alivePlayers.size()
                                    + " &8· &7Border &f" + (int) currentRadius
                                    + " &8· " + status));
                    if (hasCompass(p)) {
                        p.setCompassTarget(nearestAliveTarget(p));
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void applyBorder(Player p) {
        if (center == null || !sameWorld(p.getLocation(), center)) return;
        if (!outsideSquare(p.getLocation())) return;
        p.damage(borderDamage);
        warnOutside(p);
        pushInside(p);
    }

    private void warnOutside(Player p) {
        long now = System.currentTimeMillis();
        Long last = lastOutsideChat.get(p.getUniqueId());
        if (last != null && now - last.longValue() < OUTSIDE_CHAT_MS) return;
        lastOutsideChat.put(p.getUniqueId(), Long.valueOf(now));
        p.sendMessage(ChatUtil.color("&6&lHUNGER GAMES &8» &cGet inside the border."));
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

    private void fillChests() {
        chestSnapshots.clear();
        chestLocations.clear();
        ProtectedRegion region = getRegion();
        if (region == null || world == null) {
            plugin.getLogger().warning("[HungerGames] No loot region for map " + mapName + " — chests not filled.");
            manager.broadcast("&6&lHUNGER GAMES &8» &cNo loot region. Chests are empty.");
            return;
        }
        BlockVector min = region.getMinimumPoint();
        BlockVector max = region.getMaximumPoint();
        List<LootEntry> table = loadLootTable();
        int slotsMin = plugin.getConfig().getInt("events.hungergames.loot.slots-min", 3);
        int slotsMax = plugin.getConfig().getInt("events.hungergames.loot.slots-max", 6);
        if (slotsMin < 1) slotsMin = 1;
        if (slotsMax < slotsMin) slotsMax = slotsMin;

        int minX = min.getBlockX();
        int maxX = max.getBlockX();
        int minY = min.getBlockY();
        int maxY = max.getBlockY();
        int minZ = min.getBlockZ();
        int maxZ = max.getBlockZ();
        long volume = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (volume > 250000L) {
            plugin.getLogger().warning("[HungerGames] Loot region " + regionName
                    + " is huge (" + volume + " blocks); scanning loaded chunks only.");
        }
        Set<Location> seen = new HashSet<Location>();
        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;
        boolean capped = false;

        for (int cx = minCx; cx <= maxCx && !capped; cx++) {
            for (int cz = minCz; cz <= maxCz && !capped; cz++) {
                if (!world.isChunkLoaded(cx, cz)) continue;
                int x0 = Math.max(minX, cx << 4);
                int x1 = Math.min(maxX, (cx << 4) + 15);
                int z0 = Math.max(minZ, cz << 4);
                int z1 = Math.min(maxZ, (cz << 4) + 15);
                for (int x = x0; x <= x1 && !capped; x++) {
                    for (int y = minY; y <= maxY && !capped; y++) {
                        for (int z = z0; z <= z1 && !capped; z++) {
                            Block block = world.getBlockAt(x, y, z);
                            if (block.getType() != Material.CHEST && block.getType() != Material.TRAPPED_CHEST) {
                                continue;
                            }
                            if (!(block.getState() instanceof Chest)) continue;
                            Chest chest = (Chest) block.getState();
                            Location key = inventoryKey(chest);
                            if (key == null || seen.contains(key)) continue;
                            if (chestLocations.size() >= MAX_CACHED_CHESTS) {
                                capped = true;
                                break;
                            }
                            seen.add(key);
                            Inventory inv = chest.getInventory();
                            chestLocations.add(key);
                            chestSnapshots.put(key, cloneContents(inv.getContents()));
                            inv.clear();
                            fillChest(inv, table, slotsMin, slotsMax, true);
                            chest.update();
                            queueHolo(key, "&7Chest");
                        }
                    }
                }
            }
        }
        if (chestSnapshots.isEmpty()) {
            plugin.getLogger().warning("[HungerGames] No chests in loaded chunks of region "
                    + regionName + " for map " + mapName);
            manager.broadcast("&6&lHUNGER GAMES &8» &cNo chests in the loot region.");
        } else if (capped) {
            plugin.getLogger().warning("[HungerGames] Chest cap " + MAX_CACHED_CHESTS + " hit for map " + mapName);
        }
    }

    private void refillChests() {
        List<LootEntry> table = loadLootTable();
        int slotsMin = plugin.getConfig().getInt("events.hungergames.loot.slots-min", 3);
        int slotsMax = plugin.getConfig().getInt("events.hungergames.loot.slots-max", 6);
        if (slotsMin < 1) slotsMin = 1;
        if (slotsMax < slotsMin) slotsMax = slotsMin;
        for (Location loc : chestLocations) {
            if (loc == null || loc.getWorld() == null) continue;
            if (!(loc.getBlock().getState() instanceof Chest)) continue;
            Chest chest = (Chest) loc.getBlock().getState();
            Inventory inv = chest.getInventory();
            inv.clear();
            fillChest(inv, table, slotsMin, slotsMax);
            chest.update();
        }
    }

    private void restoreChests() {
        for (Map.Entry<Location, ItemStack[]> entry : chestSnapshots.entrySet()) {
            Location loc = entry.getKey();
            if (loc == null || loc.getWorld() == null) continue;
            Block block = loc.getBlock();
            if (!(block.getState() instanceof Chest)) continue;
            Chest chest = (Chest) block.getState();
            chest.getInventory().setContents(entry.getValue());
            chest.update();
        }
        chestSnapshots.clear();
    }

    private Location inventoryKey(Chest chest) {
        InventoryHolder holder = chest.getInventory().getHolder();
        if (holder instanceof DoubleChest) {
            DoubleChest dc = (DoubleChest) holder;
            InventoryHolder left = dc.getLeftSide();
            if (left instanceof Chest) {
                return ((Chest) left).getLocation();
            }
        }
        return chest.getLocation();
    }

    private boolean outsideSquare(Location loc) {
        if (center == null || loc == null || !sameWorld(loc, center)) return true;
        double dx = Math.abs(loc.getX() - center.getX());
        double dz = Math.abs(loc.getZ() - center.getZ());
        return Math.max(dx, dz) > currentRadius;
    }

    private void refreshAliveNames() {
        aliveNameSnapshot.clear();
        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            aliveNameSnapshot.add(p != null ? p.getName() : "?");
        }
    }

    private Location nearestAliveTarget(Player from) {
        Location best = center != null ? center : from.getLocation();
        double bestDist = Double.MAX_VALUE;
        for (UUID uuid : alivePlayers) {
            if (uuid.equals(from.getUniqueId())) continue;
            Player other = Bukkit.getPlayer(uuid);
            if (other == null || !other.isOnline() || !sameWorld(from.getLocation(), other.getLocation())) continue;
            double d = from.getLocation().distanceSquared(other.getLocation());
            if (d < bestDist) {
                bestDist = d;
                best = other.getLocation();
            }
        }
        return best;
    }

    private void maybeRefill() {
        if (nextRefillAt <= 0 || matchElapsed < nextRefillAt) return;
        refillChests();
        manager.broadcast("&6&lHUNGER GAMES &8» &aChests refilled.");
        nextRefillAt = matchElapsed + rollRefillInterval();
    }

    private int rollRefillInterval() {
        int min = Math.max(30, refillMin);
        int max = Math.max(min, refillMax);
        return min + ThreadLocalRandom.current().nextInt(Math.max(1, max - min + 1));
    }

    private void spawnFeast() {
        if (feastDone || center == null || world == null) return;
        List<LootEntry> table = loadLootTable();
        int slotsMin = plugin.getConfig().getInt("events.hungergames.loot.slots-min", 3);
        int slotsMax = plugin.getConfig().getInt("events.hungergames.loot.slots-max", 6);
        if (slotsMin < 1) slotsMin = 1;
        if (slotsMax < slotsMin) slotsMax = slotsMin;
        int placed = 0;
        for (int i = 0; i < feastChestCount && placed < feastChestCount; i++) {
            double angle = (Math.PI * 2.0D * i) / Math.max(1, feastChestCount);
            Location at = center.clone().add(Math.cos(angle) * 2.5D, 0.0D, Math.sin(angle) * 2.5D);
            Block block = world.getBlockAt(at);
            if (block.getType() != Material.AIR && block.getType() != Material.LONG_GRASS) continue;
            feastPlaced.add(new PlacedBlock(block.getLocation(), block.getType(), block.getData()));
            block.setType(Material.CHEST);
            if (!(block.getState() instanceof Chest)) continue;
            Chest chest = (Chest) block.getState();
            Inventory inv = chest.getInventory();
            inv.clear();
            fillChest(inv, table, slotsMin, slotsMax, false);
            chest.update();
            queueHolo(block.getLocation(), "&6Feast");
            placed++;
        }
        if (placed <= 0) return;
        feastDone = true;
        manager.broadcast("&6&lHUNGER GAMES &8» &6Feast at mid.");
        playSound(Sound.LEVEL_UP, 1.2F);
    }

    private void restoreFeastBlocks() {
        for (int i = feastPlaced.size() - 1; i >= 0; i--) {
            PlacedBlock placed = feastPlaced.get(i);
            if (placed.loc == null || placed.loc.getWorld() == null) continue;
            Block block = placed.loc.getBlock();
            block.setType(placed.type);
            block.setData(placed.data);
        }
        feastPlaced.clear();
    }

    private void maybeDeathmatch() {
        if (deathmatchDone || padLocked || gracePeriod) return;
        boolean byAlive = alivePlayers.size() <= deathmatchAlive;
        boolean byRadius = currentRadius <= finalRadius + 0.01D;
        if (!byAlive && !byRadius) return;
        deathmatchDone = true;
        sendTitleToAlive("&c&lDEATHMATCH", "&7Fight in the circle");
        manager.broadcast("&6&lHUNGER GAMES &8» &cDeathmatch.");
        playSound(Sound.WITHER_SPAWN, 1.4F);
        int i = 0;
        for (UUID uuid : new ArrayList<UUID>(alivePlayers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline() || center == null) continue;
            double angle = (Math.PI * 2.0D * i) / Math.max(1, alivePlayers.size());
            double r = Math.max(3.0D, Math.min(8.0D, currentRadius * 0.4D));
            Location dest = center.clone().add(Math.cos(angle) * r, 0.5D, Math.sin(angle) * r);
            dest.setYaw(p.getLocation().getYaw());
            dest.setPitch(p.getLocation().getPitch());
            p.teleport(dest);
            i++;
        }
        showWorldBorderToMatch();
    }

    private void showWorldBorder() {
        showWorldBorderToMatch();
    }

    private void showWorldBorderToMatch() {
        if (center == null) return;
        double diameter = Math.max(2.0D, currentRadius * 2.0D);
        for (UUID uuid : manager.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            PlayerWorldBorderUtil.show(p, center, diameter, BORDER_WARNING_BLOCKS);
            borderViewers.add(uuid);
        }
    }

    private void lerpWorldBorder(double fromRadius, double toRadius) {
        if (center == null) return;
        for (UUID uuid : new HashSet<UUID>(borderViewers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) {
                borderViewers.remove(uuid);
                continue;
            }
            PlayerWorldBorderUtil.lerp(p, center, Math.max(2.0D, fromRadius * 2.0D),
                    Math.max(2.0D, toRadius * 2.0D), BORDER_LERP_MS);
        }
    }

    private void restoreWorldBorder(Player p) {
        if (p == null) return;
        borderViewers.remove(p.getUniqueId());
        PlayerWorldBorderUtil.restore(p);
    }

    private void restoreAllWorldBorders() {
        for (UUID uuid : new HashSet<UUID>(borderViewers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) PlayerWorldBorderUtil.restore(p);
        }
        borderViewers.clear();
    }

    private void queueHolo(Location chest, String line) {
        if (chest == null || chest.getWorld() == null || line == null) return;
        String id = HOLO_PREFIX + chest.getWorld().getName() + "-"
                + chest.getBlockX() + "-" + chest.getBlockY() + "-" + chest.getBlockZ();
        pendingHolos.add(new HoloJob(id, chest.clone().add(0.5D, 1.35D, 0.5D), ChatUtil.color(line)));
        if (holoTask == null) {
            startHoloTask();
        }
    }

    private void startHoloTask() {
        if (holoTask != null) holoTask.cancel();
        holoTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (ended || pendingHolos.isEmpty()) {
                    cancel();
                    holoTask = null;
                    return;
                }
                int n = 0;
                while (!pendingHolos.isEmpty() && n < HOLOS_PER_TICK) {
                    HoloJob job = pendingHolos.remove(0);
                    spawnHolo(job);
                    n++;
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void spawnHolo(HoloJob job) {
        if (job == null || job.loc == null || job.loc.getWorld() == null) return;
        try {
            if (Bukkit.getPluginManager().getPlugin("DecentHolograms") == null) return;
            if (DHAPI.getHologram(job.id) != null) DHAPI.removeHologram(job.id);
            List<String> lines = new ArrayList<String>();
            lines.add(job.line);
            DHAPI.createHologram(job.id, job.loc, false, lines);
            try {
                Object holo = DHAPI.getHologram(job.id);
                if (holo != null) {
                    holo.getClass().getMethod("setDisplayRange", int.class).invoke(holo, Integer.valueOf(32));
                }
            } catch (Throwable ignored) {
            }
            holoIds.add(job.id);
        } catch (Throwable ignored) {
        }
    }

    private void stripOrphanHolos() {
        pendingHolos.clear();
        removeAllHolos();
        try {
            if (Bukkit.getPluginManager().getPlugin("DecentHolograms") == null) return;
            Object api = DecentHologramsAPI.class.getMethod("get").invoke(null);
            Object manager = api.getClass().getMethod("getHologramManager").invoke(api);
            @SuppressWarnings("unchecked")
            Collection<Hologram> holos = (Collection<Hologram>) manager.getClass()
                    .getMethod("getHolograms").invoke(manager);
            for (Hologram holo : new ArrayList<Hologram>(holos)) {
                if (holo == null || holo.getName() == null) continue;
                if (!holo.getName().startsWith(HOLO_PREFIX)) continue;
                DHAPI.removeHologram(holo.getName());
            }
        } catch (Throwable ignored) {
        }
    }

    private void removeAllHolos() {
        pendingHolos.clear();
        for (String id : new HashSet<String>(holoIds)) {
            try {
                DHAPI.removeHologram(id);
            } catch (Throwable ignored) {
            }
        }
        holoIds.clear();
    }

    private void vacuumBowl() {
        if (center != null) {
            GroundItemCleanupUtil.clearGroundItems(center, Math.max(24.0D, startRadius + 8.0D));
        }
        if (plugin.getCombatWebManager() != null && center != null) {
            plugin.getCombatWebManager().clearNearby(center, Math.max(24.0D, startRadius + 8.0D));
        }
    }

    private boolean hasCompass(Player p) {
        if (p == null) return false;
        ItemStack[] contents = p.getInventory().getContents();
        if (contents == null) return false;
        for (ItemStack stack : contents) {
            if (stack != null && stack.getType() == Material.COMPASS) return true;
        }
        return false;
    }

    private void giveTrackers() {
        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            if (hasCompass(p)) continue;
            ItemStack compass = new ItemStack(Material.COMPASS);
            ItemMeta meta = compass.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(ChatUtil.color(TRACKER_NAME));
                compass.setItemMeta(meta);
            }
            p.getInventory().addItem(compass);
            p.updateInventory();
        }
    }

    private void fillChest(Inventory inv, List<LootEntry> table, int slotsMin, int slotsMax) {
        fillChest(inv, table, slotsMin, slotsMax, true);
    }

    private void fillChest(Inventory inv, List<LootEntry> table, int slotsMin, int slotsMax, boolean oneDiamond) {
        if (table.isEmpty()) return;
        int slots = slotsMin + ThreadLocalRandom.current().nextInt(Math.max(1, slotsMax - slotsMin + 1));
        boolean usedDiamond = false;
        for (int n = 0; n < slots; n++) {
            LootEntry pick = roll(table);
            if (pick == null) continue;
            if (oneDiamond && pick.diamond && usedDiamond) continue;
            if (pick.diamond) usedDiamond = true;
            ItemStack stack = pick.toItem(plugin);
            int empty = inv.firstEmpty();
            if (empty < 0) break;
            inv.setItem(empty, stack);
        }
    }

    private LootEntry roll(List<LootEntry> table) {
        int total = 0;
        for (LootEntry e : table) total += e.weight;
        if (total <= 0) return null;
        int r = ThreadLocalRandom.current().nextInt(total);
        int cursor = 0;
        for (LootEntry e : table) {
            cursor += e.weight;
            if (r < cursor) return e;
        }
        return table.get(table.size() - 1);
    }

    private List<LootEntry> loadLootTable() {
        List<LootEntry> list = new ArrayList<LootEntry>();
        List<Map<?, ?>> raw = plugin.getConfig().getMapList("events.hungergames.loot.items");
        if (raw != null) {
            for (Map<?, ?> row : raw) {
                LootEntry entry = LootEntry.fromMap(row);
                if (entry != null) list.add(entry);
            }
        }
        if (list.isEmpty()) {
            list.add(new LootEntry(Material.IRON_SWORD, 1, (short) 0, 12, false));
            list.add(new LootEntry(Material.GOLDEN_APPLE, 2, (short) 0, 8, false));
            list.add(new LootEntry("combat_web", 2, 8, false));
            list.add(new LootEntry("p3_armor", 1, 4, true));
            list.add(new LootEntry("special_set", 1, 1, true));
        }
        boolean hasApex = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).apex != null) {
                hasApex = true;
                break;
            }
        }
        if (!hasApex) {
            list.add(new LootEntry("combat_web", 2, 8, false));
            list.add(new LootEntry("switch_snowball", 2, 3, false));
            list.add(new LootEntry("web_breaker", 1, 2, false));
            list.add(new LootEntry("splash_heal", 2, 7, false));
            list.add(new LootEntry("speed", 1, 5, false));
            list.add(new LootEntry("p3_armor", 1, 4, true));
            list.add(new LootEntry("sharp_sword", 1, 2, true));
            list.add(new LootEntry("power_bow", 1, 3, false));
            list.add(new LootEntry("special_set", 1, 1, true));
        }
        return list;
    }

    private ProtectedRegion getRegion() {
        if (world == null || regionName == null || regionName.isEmpty()) return null;
        RegionManager rm = WGBukkit.getRegionManager(world);
        if (rm == null) return null;
        return rm.getRegion(regionName);
    }

    private void checkWin() {
        if (ended || !manager.isEventRunning()) return;
        if (alivePlayers.size() > 1) return;
        if (alivePlayers.size() == 1) {
            Player winner = Bukkit.getPlayer(alivePlayers.get(0));
            endGame(winner, winner != null ? winner.getName() + " Wins!" : "Draw");
        } else {
            endGame(null, "Draw");
        }
    }

    private void endByMostKills() {
        Player best = null;
        int bestKills = -1;
        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            int amount = kills.containsKey(uuid) ? kills.get(uuid).intValue() : 0;
            if (amount > bestKills) {
                bestKills = amount;
                best = p;
            }
        }
        if (best == null && !alivePlayers.isEmpty()) {
            best = Bukkit.getPlayer(alivePlayers.get(0));
        }
        endGame(best, best != null ? best.getName() + " Wins by kills!" : "Time Limit");
    }

    private void endGame(Player winner, String reason) {
        if (ended) return;
        ended = true;

        UUID topKiller = null;
        int topKills = 0;
        for (Map.Entry<UUID, Integer> entry : kills.entrySet()) {
            if (entry.getValue().intValue() > topKills) {
                topKills = entry.getValue().intValue();
                topKiller = entry.getKey();
            }
        }

        if (winner != null) {
            plugin.getStatsManager().addStat(winner.getUniqueId(), "wins", 1);
            plugin.getStatsManager().addStat(winner.getUniqueId(), "hungergames_wins", 1);
            EventManager.MinigameWinReward reward = manager.giveToken(winner, 1);
            manager.announceMinigameWinner(
                    "&6&l★ HUNGER GAMES WINNER ★",
                    "&f" + winner.getName() + " &7is the last player standing!",
                    1, reward);
        }
        if (topKiller != null) {
            Player top = Bukkit.getPlayer(topKiller);
            if (top != null) {
                manager.broadcast("&7Most kills: &e" + top.getName() + " &8(" + topKills + ")");
            }
        }

        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                manager.endEvent(reason);
            }
        }, 3L);
    }

    private void loadSettings() {
        String base = "events.hungergames.";
        this.graceLeft = plugin.getConfig().getInt(base + "grace-seconds", DEFAULT_GRACE_SECONDS);
        this.timeLeft = plugin.getConfig().getInt(base + "duration-seconds", DEFAULT_DURATION_SECONDS);
        this.currentRadius = plugin.getConfig().getDouble(base + "start-radius", DEFAULT_START_RADIUS);
        this.finalRadius = plugin.getConfig().getDouble(base + "final-radius", DEFAULT_FINAL_RADIUS);
        this.shrinkDelay = plugin.getConfig().getInt(base + "shrink.delay-seconds", DEFAULT_SHRINK_DELAY);
        this.shrinkInterval = plugin.getConfig().getInt(base + "shrink.interval-seconds", DEFAULT_SHRINK_INTERVAL);
        this.radiusStep = plugin.getConfig().getInt(base + "shrink.radius-step", DEFAULT_RADIUS_STEP);
        this.borderDamage = plugin.getConfig().getDouble(base + "outside-border.damage", DEFAULT_BORDER_DAMAGE);
        this.startCountdownSeconds = plugin.getConfig().getInt(base + "start-countdown-seconds", DEFAULT_START_COUNTDOWN);
        this.refillMin = plugin.getConfig().getInt(base + "refill-interval-min", DEFAULT_REFILL_MIN);
        this.refillMax = plugin.getConfig().getInt(base + "refill-interval-max", DEFAULT_REFILL_MAX);
        this.feastChestCount = plugin.getConfig().getInt(base + "feast.chests", DEFAULT_FEAST_CHESTS);
        this.deathmatchAlive = plugin.getConfig().getInt(base + "deathmatch-alive", DEFAULT_DEATHMATCH_ALIVE);
        if (startCountdownSeconds < 0) startCountdownSeconds = 0;
        if (startCountdownSeconds > 10) startCountdownSeconds = 10;
        if (graceLeft < 10 || graceLeft > 15) graceLeft = DEFAULT_GRACE_SECONDS;
        if (timeLeft < 60) timeLeft = DEFAULT_DURATION_SECONDS;
        if (currentRadius < 10.0D) currentRadius = DEFAULT_START_RADIUS;
        this.startRadius = currentRadius;
        if (finalRadius < 3.0D) finalRadius = DEFAULT_FINAL_RADIUS;
        if (finalRadius > currentRadius) finalRadius = Math.max(3.0D, currentRadius / 4.0D);
        if (shrinkDelay < 10) shrinkDelay = DEFAULT_SHRINK_DELAY;
        if (shrinkInterval < 5) shrinkInterval = DEFAULT_SHRINK_INTERVAL;
        if (radiusStep < 1) radiusStep = DEFAULT_RADIUS_STEP;
        if (borderDamage < 0.0D) borderDamage = DEFAULT_BORDER_DAMAGE;
        if (refillMin < 60) refillMin = DEFAULT_REFILL_MIN;
        if (refillMax < refillMin) refillMax = refillMin;
        if (feastChestCount < 0) feastChestCount = 0;
        if (feastChestCount > 8) feastChestCount = 8;
        if (deathmatchAlive < 2) deathmatchAlive = DEFAULT_DEATHMATCH_ALIVE;
    }

    private int padSlots() {
        int max = plugin.getConfig().getInt("events.hungergames.max-spawn-points",
                plugin.getConfig().getInt("events.hungergames.max_players", 24));
        if (max < 8) max = 8;
        if (max > 24) max = 24;
        return max;
    }

    /**
     * Seat a lobby joiner on a pad and freeze them there until GO.
     * @return pad location, or null if no spawns are configured
     */
    public Location seatOnJoinPad(Player p) {
        if (p == null || spawns.isEmpty()) return null;
        ensureListeners();
        padLocked = true;
        Location existing = padLocations.get(p.getUniqueId());
        if (existing != null) return existing.clone();
        Location pad = nextFreePad();
        if (pad == null) return null;
        padLocations.put(p.getUniqueId(), pad);
        return pad.clone();
    }

    public void vacateJoinPad(Player p) {
        if (p == null) return;
        padLocations.remove(p.getUniqueId());
    }

    private Location nextFreePad() {
        if (spawns.isEmpty()) return null;
        for (int i = 0; i < spawns.size(); i++) {
            Location pad = spawns.get(i).clone().add(0.0D, 0.5D, 0.0D);
            if (!isPadTaken(pad)) return pad;
        }
        return spawns.get(padLocations.size() % spawns.size()).clone().add(0.0D, 0.5D, 0.0D);
    }

    private boolean isPadTaken(Location pad) {
        if (pad == null || pad.getWorld() == null) return false;
        for (Location existing : padLocations.values()) {
            if (existing == null || existing.getWorld() == null) continue;
            if (!existing.getWorld().equals(pad.getWorld())) continue;
            if (existing.getBlockX() == pad.getBlockX()
                    && existing.getBlockZ() == pad.getBlockZ()) {
                return true;
            }
        }
        return false;
    }

    private void ensureListeners() {
        if (listenersRegistered) return;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        listenersRegistered = true;
    }

    private void startPadCountdown() {
        if (startCountdownTask != null) startCountdownTask.cancel();
        padLockLeft = startCountdownSeconds;
        startCountdownTask = new BukkitRunnable() {
            int count = startCountdownSeconds;

            @Override
            public void run() {
                if (ended || !manager.isEventRunning()) {
                    cancel();
                    return;
                }
                if (count <= 0) {
                    cancel();
                    releasePads();
                    return;
                }
                padLockLeft = count;
                String col = count == 1 ? "&c" : count == 2 ? "&6" : "&e";
                sendTitleToAlive(col + "&l" + count, "&7Hold your pad");
                playSound(Sound.NOTE_PLING, count == 1 ? 1.6F : 1.2F);
                count--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void releasePads() {
        padLocked = false;
        padLockLeft = 0;
        padLocations.clear();
        if (startCountdownTask != null) {
            startCountdownTask.cancel();
            startCountdownTask = null;
        }
        sendTitleToAlive("&a&lGO!", "&7Loot up");
        playSound(Sound.ENDERDRAGON_GROWL, 1.0F);
        manager.broadcast("&6&lHUNGER GAMES &8» &aGO! &7Loot up. Last alive wins.");
        if (graceLeft > 0) {
            manager.broadcast("&6&lHUNGER GAMES &8» &eGrace &f" + graceLeft + "s&e.");
        }
        giveTrackers();
        showWorldBorder();
        nextRefillAt = rollRefillInterval();
        startTimerTask();
        startBorderTask();
    }

    private void sendTitleToAlive(String title, String subtitle) {
        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            TitleUtils.sendTitle(p, title, subtitle, 2, 18, 4);
        }
    }

    private void playSound(Sound sound, float pitch) {
        for (UUID uuid : manager.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.playSound(p.getLocation(), sound, 0.8F, pitch);
        }
    }

    public int getAliveCount() {
        return alivePlayers.size();
    }

    public int getBorderRadius() {
        return (int) currentRadius;
    }

    public int getTimeRemaining() {
        return Math.max(0, timeLeft);
    }

    public boolean isGrace() {
        return gracePeriod;
    }

    public boolean isPadLocked() {
        return padLocked;
    }

    public boolean isFeastLive() {
        return feastDone;
    }

    public boolean isDeathmatch() {
        return deathmatchDone;
    }

    public int getRefillSeconds() {
        if (padLocked || nextRefillAt <= 0) return 0;
        return Math.max(0, nextRefillAt - matchElapsed);
    }

    public List<String> getAliveNameSnapshot() {
        return new ArrayList<String>(aliveNameSnapshot);
    }

    public boolean isAlive(UUID uuid) {
        return uuid != null && alivePlayers.contains(uuid);
    }

    public boolean isLootAllowed(Player p) {
        if (p == null || padLocked || ended) return false;
        return isAlive(p.getUniqueId());
    }

    public void attachWorldBorder(Player p) {
        if (p == null || !p.isOnline() || center == null) return;
        PlayerWorldBorderUtil.show(p, center, Math.max(2.0D, currentRadius * 2.0D), BORDER_WARNING_BLOCKS);
        borderViewers.add(p.getUniqueId());
    }

    public void detachWorldBorder(Player p) {
        restoreWorldBorder(p);
    }

    public boolean isInArena(Location loc) {
        if (loc == null || world == null || loc.getWorld() == null || !world.equals(loc.getWorld())) {
            return false;
        }
        ProtectedRegion region = getRegion();
        if (region == null) return true;
        return region.contains(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    public Map<UUID, Integer> getKillSnapshot() {
        return new HashMap<UUID, Integer>(kills);
    }

    public static String formatTimeDisplay(int seconds) {
        return formatTime(seconds);
    }

    private static ItemStack[] cloneContents(ItemStack[] src) {
        if (src == null) return new ItemStack[0];
        ItemStack[] copy = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) {
            copy[i] = src[i] == null ? null : src[i].clone();
        }
        return copy;
    }

    private static Location midpoint(List<Location> spawns) {
        if (spawns == null || spawns.isEmpty()) return null;
        double x = 0, y = 0, z = 0;
        int n = 0;
        World w = null;
        for (Location loc : spawns) {
            if (loc == null || loc.getWorld() == null) continue;
            w = loc.getWorld();
            x += loc.getX();
            y += loc.getY();
            z += loc.getZ();
            n++;
        }
        if (n <= 0 || w == null) return null;
        return new Location(w, x / n, y / n, z / n);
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
        int minutes = Math.max(0, seconds) / 60;
        int remaining = Math.max(0, seconds) % 60;
        if (minutes <= 0) return remaining + "s";
        if (remaining == 0) return minutes + "m";
        return String.format(Locale.US, "%dm %02ds", minutes, remaining);
    }

    private static final class PlacedBlock {
        final Location loc;
        final Material type;
        final byte data;

        PlacedBlock(Location loc, Material type, byte data) {
            this.loc = loc != null ? loc.clone() : null;
            this.type = type;
            this.data = data;
        }
    }

    private static final class HoloJob {
        final String id;
        final Location loc;
        final String line;

        HoloJob(Location chest, String line) {
            Location at = chest != null ? chest.clone().add(0.5D, 1.35D, 0.5D) : null;
            String world = chest != null && chest.getWorld() != null ? chest.getWorld().getName() : "w";
            int x = chest != null ? chest.getBlockX() : 0;
            int y = chest != null ? chest.getBlockY() : 0;
            int z = chest != null ? chest.getBlockZ() : 0;
            this.id = HOLO_PREFIX + world + "-" + x + "-" + y + "-" + z;
            this.loc = at;
            this.line = ChatUtil.color(line);
        }

        HoloJob(String id, Location loc, String line) {
            this.id = id;
            this.loc = loc;
            this.line = line;
        }
    }

    private static final class LootEntry {
        private static final Material[] ARMOR = {
                Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE,
                Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS
        };

        final String apex;
        final Material material;
        final int amount;
        final short data;
        final int weight;
        final boolean diamond;

        LootEntry(Material material, int amount, short data, int weight, boolean diamond) {
            this(null, material, amount, data, weight, diamond);
        }

        LootEntry(String apex, int amount, int weight, boolean diamond) {
            this(apex, Material.STONE, amount, (short) 0, weight, diamond);
        }

        LootEntry(String apex, Material material, int amount, short data, int weight, boolean diamond) {
            this.apex = apex;
            this.material = material;
            this.amount = amount;
            this.data = data;
            this.weight = weight;
            this.diamond = diamond;
        }

        ItemStack toItem(ApexCore plugin) {
            ItemStack apexItem = apexItem(plugin);
            if (apexItem != null) return apexItem;
            if (material == null) return new ItemStack(Material.STONE);
            return new ItemStack(material, Math.max(1, amount), data);
        }

        private ItemStack apexItem(ApexCore plugin) {
            if (apex == null || apex.isEmpty() || plugin == null) return null;
            ItemManager items = plugin.getItemManager();
            int n = Math.max(1, amount);
            if ("combat_web".equals(apex)) {
                return items != null ? items.getCombatWeb(n) : new ItemStack(Material.WEB, n);
            }
            if ("switch_snowball".equals(apex)) {
                return items != null ? items.createSwitchSnowballs(n) : new ItemStack(Material.SNOW_BALL, n);
            }
            if ("web_breaker".equals(apex)) {
                return items != null ? items.createWebBreaker() : new ItemStack(Material.SHEARS);
            }
            if ("p3_armor".equals(apex) && items != null) {
                return items.createP3U3Armor(ARMOR[ThreadLocalRandom.current().nextInt(ARMOR.length)]);
            }
            if ("special_set".equals(apex) && items != null) {
                SetBonus set = plugin.getSetBonusManager() != null
                        ? plugin.getSetBonusManager().getCurrentSeasonalSet()
                        : SetBonus.SPRING;
                if (set == null) set = SetBonus.SPRING;
                return items.createSetPieceP4U3(set, ARMOR[ThreadLocalRandom.current().nextInt(ARMOR.length)]);
            }
            if ("sharp_sword".equals(apex) && items != null) {
                return items.createSharpIIISword();
            }
            if ("power_bow".equals(apex) && items != null) {
                return items.createPowerIIIBow();
            }
            if ("splash_heal".equals(apex)) {
                Potion heal = new Potion(PotionType.INSTANT_HEAL, 2);
                heal.setSplash(true);
                return heal.toItemStack(n);
            }
            if ("speed".equals(apex)) {
                Potion speed = new Potion(PotionType.SPEED, 1);
                return speed.toItemStack(n);
            }
            return null;
        }

        static LootEntry fromMap(Map<?, ?> row) {
            if (row == null) return null;
            Object apexObj = row.get("apex");
            String apex = apexObj != null ? String.valueOf(apexObj).trim().toLowerCase(Locale.US) : null;
            if (apex != null && apex.isEmpty()) apex = null;
            int amount = parseInt(row.get("amount"), 1);
            int weight = Math.max(1, parseInt(row.get("weight"), 1));
            boolean diamond = false;
            if (apex != null) {
                diamond = "special_set".equals(apex) || "p3_armor".equals(apex) || "sharp_sword".equals(apex);
                Object diamondFlag = row.get("diamond");
                if (diamondFlag instanceof Boolean) diamond = ((Boolean) diamondFlag).booleanValue();
                return new LootEntry(apex, amount, weight, diamond);
            }
            Object matObj = row.get("material");
            if (matObj == null) return null;
            Material mat;
            try {
                mat = Material.valueOf(String.valueOf(matObj).toUpperCase(Locale.US));
            } catch (IllegalArgumentException ex) {
                return null;
            }
            short data = (short) parseInt(row.get("data"), 0);
            diamond = mat.name().startsWith("DIAMOND_");
            Object diamondFlag = row.get("diamond");
            if (diamondFlag instanceof Boolean) diamond = ((Boolean) diamondFlag).booleanValue();
            return new LootEntry(mat, amount, data, weight, diamond);
        }

        static int parseInt(Object o, int fallback) {
            if (o instanceof Number) return ((Number) o).intValue();
            if (o == null) return fallback;
            try {
                return Integer.parseInt(String.valueOf(o));
            } catch (NumberFormatException ex) {
                return fallback;
            }
        }
    }
}
