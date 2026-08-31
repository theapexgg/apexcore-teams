package gg.theapex.core.events;

import com.sk89q.worldedit.BlockVector;
import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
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
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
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
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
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

/**
 * Loot last-standing minigame. Fake circular border (no vanilla WorldBorder).
 */
public class HungerGamesEvent extends GameEvent implements Listener {

    private static final int DEFAULT_GRACE_SECONDS = 18;
    private static final int DEFAULT_DURATION_SECONDS = 420;
    private static final double DEFAULT_START_RADIUS = 80.0D;
    private static final double DEFAULT_FINAL_RADIUS = 12.0D;
    private static final int DEFAULT_SHRINK_DELAY = 108;
    private static final int DEFAULT_SHRINK_INTERVAL = 20;
    private static final int DEFAULT_RADIUS_STEP = 10;
    private static final double DEFAULT_BORDER_DAMAGE = 2.0D;

    private final List<UUID> alivePlayers = new ArrayList<UUID>();
    private final Set<UUID> eliminatedSpectators = new HashSet<UUID>();
    private final List<Location> spawns = new ArrayList<Location>();
    private final Map<UUID, Integer> kills = new HashMap<UUID, Integer>();
    private final Map<Location, ItemStack[]> chestSnapshots = new HashMap<Location, ItemStack[]>();

    private Location center;
    private Location specSpawn;
    private String regionName;
    private World world;

    private BukkitTask timerTask;
    private BukkitTask borderTask;
    private BukkitTask visualTask;

    private boolean ended = false;
    private boolean gracePeriod = true;
    private int graceLeft;
    private int timeLeft;
    private int shrinkDelay;
    private int shrinkInterval;
    private int radiusStep;
    private double currentRadius;
    private double finalRadius;
    private double borderDamage;

    public HungerGamesEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName = mapName;
        for (int i = 1; i <= 8; i++) {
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

        Bukkit.getPluginManager().registerEvents(this, plugin);
        ended = false;
        gracePeriod = true;
        alivePlayers.addAll(players);
        fillChests();

        List<Location> shuffled = new ArrayList<Location>(spawns);
        java.util.Collections.shuffle(shuffled);
        int i = 0;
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
            p.teleport(shuffled.get(i % shuffled.size()).clone().add(0.0D, 0.5D, 0.0D));
            i++;
        }

        manager.broadcast("&6&lHUNGER GAMES &8» &7Loot up. Last alive wins.");
        if (graceLeft > 0) {
            manager.broadcast("&6&lHUNGER GAMES &8» &eGrace &f" + graceLeft + "s&e.");
        }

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
        restoreChests();
        alivePlayers.clear();
        eliminatedSpectators.clear();
        kills.clear();
    }

    @Override
    public void onPlayerQuit(Player p) {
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
        if (!alivePlayers.contains(victim.getUniqueId())) {
            if (manager.isPlayerInEvent(victim)) e.setCancelled(true);
            return;
        }
        if (gracePeriod) {
            e.setCancelled(true);
        }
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

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (gracePeriod) return;
        if (!alivePlayers.contains(e.getPlayer().getUniqueId())) return;
        if (center == null || !sameWorld(e.getPlayer().getLocation(), center)) return;
        if (distanceFlat(e.getPlayer().getLocation(), center) > currentRadius + 2.0D) {
            pushInside(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!manager.isPlayerInEvent(p)) return;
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
                    currentRadius = Math.max(finalRadius, currentRadius - radiusStep);
                    nextShrink += shrinkInterval;
                    manager.broadcast("&6&lHUNGER GAMES &8» &cCircle shrinking. &7Radius &f" + (int) currentRadius);
                    playSound(Sound.NOTE_PLING, 1.4F);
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
                drawBorderRing();
                for (UUID uuid : new ArrayList<UUID>(alivePlayers)) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p == null || !p.isOnline()) continue;
                    double dist = sameWorld(p.getLocation(), center)
                            ? distanceFlat(p.getLocation(), center) : currentRadius + 1.0D;
                    String status = gracePeriod ? "&eGRACE" : (dist > currentRadius ? "&cOUTSIDE" : "&aSAFE");
                    ActionBar.send(p, ChatUtil.color(
                            "&6&lHUNGER GAMES &8» &7Alive &f" + alivePlayers.size()
                                    + " &8· &7Circle &f" + (int) currentRadius
                                    + " &8· " + status));
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void applyBorder(Player p) {
        if (center == null || !sameWorld(p.getLocation(), center)) {
            p.damage(borderDamage);
            return;
        }
        if (distanceFlat(p.getLocation(), center) <= currentRadius) return;
        p.damage(borderDamage);
        p.sendMessage(ChatUtil.color("&6&lHUNGER GAMES &8» &cGet inside the circle."));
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
        World w = center.getWorld();
        if (w == null || currentRadius > 220) return;
        double step = Math.max(8.0D, currentRadius / 12.0D);
        for (double angle = 0.0D; angle < Math.PI * 2.0D; angle += Math.PI / step) {
            double x = center.getX() + Math.cos(angle) * currentRadius;
            double z = center.getZ() + Math.sin(angle) * currentRadius;
            Location point = new Location(w, x, center.getY() + 1.0D, z);
            w.playEffect(point, Effect.COLOURED_DUST, 0);
        }
    }

    private void fillChests() {
        chestSnapshots.clear();
        ProtectedRegion region = getRegion();
        if (region == null || world == null) return;
        BlockVector min = region.getMinimumPoint();
        BlockVector max = region.getMaximumPoint();
        List<LootEntry> table = loadLootTable();
        int slotsMin = plugin.getConfig().getInt("events.hungergames.loot.slots-min", 3);
        int slotsMax = plugin.getConfig().getInt("events.hungergames.loot.slots-max", 6);
        if (slotsMin < 1) slotsMin = 1;
        if (slotsMax < slotsMin) slotsMax = slotsMin;

        for (int x = min.getBlockX(); x <= max.getBlockX(); x++) {
            for (int y = min.getBlockY(); y <= max.getBlockY(); y++) {
                for (int z = min.getBlockZ(); z <= max.getBlockZ(); z++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (block.getType() != Material.CHEST && block.getType() != Material.TRAPPED_CHEST) continue;
                    if (!(block.getState() instanceof Chest)) continue;
                    Chest chest = (Chest) block.getState();
                    Inventory inv = chest.getInventory();
                    Location key = block.getLocation();
                    chestSnapshots.put(key, cloneContents(inv.getContents()));
                    inv.clear();
                    fillChest(inv, table, slotsMin, slotsMax);
                    chest.update();
                }
            }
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

    private void fillChest(Inventory inv, List<LootEntry> table, int slotsMin, int slotsMax) {
        if (table.isEmpty()) return;
        int slots = slotsMin + ThreadLocalRandom.current().nextInt(Math.max(1, slotsMax - slotsMin + 1));
        boolean usedDiamond = false;
        for (int n = 0; n < slots; n++) {
            LootEntry pick = roll(table);
            if (pick == null) continue;
            if (pick.diamond && usedDiamond) continue;
            if (pick.diamond) usedDiamond = true;
            ItemStack stack = pick.toItem();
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
            list.add(new LootEntry(Material.WOOD_SWORD, 1, (short) 0, 20, false));
            list.add(new LootEntry(Material.STONE_SWORD, 1, (short) 0, 12, false));
            list.add(new LootEntry(Material.IRON_SWORD, 1, (short) 0, 6, false));
            list.add(new LootEntry(Material.BREAD, 8, (short) 0, 16, false));
            list.add(new LootEntry(Material.IRON_CHESTPLATE, 1, (short) 0, 4, false));
            list.add(new LootEntry(Material.DIAMOND_SWORD, 1, (short) 0, 1, true));
            list.add(new LootEntry(Material.GOLDEN_APPLE, 1, (short) 0, 4, false));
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
        if (graceLeft < 0) graceLeft = DEFAULT_GRACE_SECONDS;
        if (timeLeft < 60) timeLeft = DEFAULT_DURATION_SECONDS;
        if (currentRadius < 10.0D) currentRadius = DEFAULT_START_RADIUS;
        if (finalRadius < 3.0D) finalRadius = DEFAULT_FINAL_RADIUS;
        if (finalRadius > currentRadius) finalRadius = Math.max(3.0D, currentRadius / 4.0D);
        if (shrinkDelay < 10) shrinkDelay = DEFAULT_SHRINK_DELAY;
        if (shrinkInterval < 5) shrinkInterval = DEFAULT_SHRINK_INTERVAL;
        if (radiusStep < 1) radiusStep = DEFAULT_RADIUS_STEP;
        if (borderDamage < 0.0D) borderDamage = DEFAULT_BORDER_DAMAGE;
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

    public boolean isAlive(UUID uuid) {
        return uuid != null && alivePlayers.contains(uuid);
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

    private static final class LootEntry {
        final Material material;
        final int amount;
        final short data;
        final int weight;
        final boolean diamond;

        LootEntry(Material material, int amount, short data, int weight, boolean diamond) {
            this.material = material;
            this.amount = amount;
            this.data = data;
            this.weight = weight;
            this.diamond = diamond;
        }

        ItemStack toItem() {
            return new ItemStack(material, Math.max(1, amount), data);
        }

        static LootEntry fromMap(Map<?, ?> row) {
            if (row == null) return null;
            Object matObj = row.get("material");
            if (matObj == null) return null;
            Material mat;
            try {
                mat = Material.valueOf(String.valueOf(matObj).toUpperCase(Locale.US));
            } catch (IllegalArgumentException ex) {
                return null;
            }
            int amount = parseInt(row.get("amount"), 1);
            short data = (short) parseInt(row.get("data"), 0);
            int weight = Math.max(1, parseInt(row.get("weight"), 1));
            boolean diamond = mat.name().startsWith("DIAMOND_");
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
