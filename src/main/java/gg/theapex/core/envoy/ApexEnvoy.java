package gg.theapex.core.envoy;

import com.sk89q.worldedit.BlockVector;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.SupplyCacheManager;
import gg.theapex.core.util.SupplyDropLoot;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class ApexEnvoy implements Listener, CommandExecutor {

    private final ApexCore plugin;
    private WorldGuardPlugin worldGuard;
    private final Random random = new Random();

    private final Set<String> activeChestKeys = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, Location> activeChestLocations = new ConcurrentHashMap<>();
    private final List<String> activeHolograms = new ArrayList<>();
    /** Rotating item line per envoy hologram id — cancelled when the crate/holo is removed. */
    private final Map<String, BukkitTask> envoyHoloSpinners = new ConcurrentHashMap<>();
    private final List<FallingBlock> activeFallingDrops = Collections.synchronizedList(new ArrayList<>());
    /** Intended ground tile for each falling crate — land events can drift off this. */
    private final Map<FallingBlock, Location> fallingTargets = new ConcurrentHashMap<>();
    private final List<BukkitTask> scheduledTasks = new ArrayList<>();
    private final List<BukkitTask> particleTasks = new ArrayList<>();

    // Punch cooldown per player
    private final Map<UUID, Long> punchCooldown = new ConcurrentHashMap<>();

    private final AtomicBoolean envoyRunning = new AtomicBoolean(false);
    private long lastEnvoyStartMs = 0L;
    private long envoyEndTimeMs = 0L;

    /** Next expected interval-based supply drop (wall clock), or 0 when using clock-time list mode. */
    private volatile long nextEnvoyIntervalEpochMs = 0L;

    private static final Material[] ENVOY_HOLO_ICONS = {
            Material.PAPER,
            Material.GOLDEN_APPLE,
            Material.DIAMOND,
            Material.DIAMOND_HELMET,
            Material.DIAMOND_CHESTPLATE,
            Material.DIAMOND_LEGGINGS,
            Material.DIAMOND_BOOTS,
            Material.EXP_BOTTLE
    };
    private static final int ENVOY_HOLO_ITEM_LINE = 0;
    /** DecentHolograms origin above the chest — item line + 3 text lines need clearance. */
    private static final double ENVOY_HOLO_Y = 2.8;

    private int totalChestsSpawned = 0;
    private int chestsLooted       = 0;

    public ApexEnvoy(ApexCore plugin) {
        this.plugin = plugin;
        setupWorldGuard();
        if (envoySettings().isEnabled()) {
            scheduleEnvoyEvents();
        }
        plugin.getLogger().info("[ApexEnvoy] Initialized.");
    }

    public void rescheduleFromSupplyConfig() {
        cancelAllScheduledTasks();
        if (envoySettings().isEnabled()) {
            scheduleEnvoyEvents();
        }
    }

    private gg.theapex.core.managers.SupplyCacheManager.EnvoySettings envoySettings() {
        if (plugin.getSupplyCacheManager() != null) {
            return plugin.getSupplyCacheManager().getEnvoySettings();
        }
        return new gg.theapex.core.managers.SupplyCacheManager.EnvoySettings(
                true, 37L, Collections.<String>emptyList(), 0, 7, 12, 7, 12,
                "arena_envoy", 300, 60, 0, false, 400L);
    }

    private long minGapMs() { return envoySettings().getMinGapSeconds() * 1000L; }
    private long durationMs() { return envoySettings().getDurationSeconds() * 1000L; }
    private String regionName() { return envoySettings().getRegion(); }
    private long punchCooldownMs() { return envoySettings().getPunchCooldownMs(); }

    /**
     * Extra Y ceiling from supply.yml. {@code 0} (or negative) means use the WorldGuard
     * region's own max Y — a hard-coded 20 skipped every warzone tile on this map.
     */
    private int spawnCeiling(ProtectedRegion region) {
        int configured = envoySettings().getMaxSpawnY();
        int regionMax = region.getMaximumPoint().getBlockY();
        if (configured <= 0) return regionMax;
        return Math.min(configured, regionMax);
    }

    private boolean aboveSpawnCap(int y) {
        int configured = envoySettings().getMaxSpawnY();
        return configured > 0 && y > configured;
    }

    public void shutdown() {
        cancelAllScheduledTasks();
        cancelAllParticleTasks();
        stopEnvoy();
    }

    // =========================================================================
    // LOCATION KEYS
    // =========================================================================

    private String locKey(Location loc) {
        return loc.getWorld().getName() + "_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
    }


    private boolean isActiveChest(Location loc) {
        return activeChestKeys.contains(locKey(loc));
    }

    /** Whether this block is an active timed warzone supply cache. */
    public boolean isEnvoyCacheChest(Location loc) {
        return isActiveChest(loc);
    }

    /**
     * Punch (or blocked right-click) claim — drops loot naturally, no GUI.
     * @return true if this was an envoy cache (handled or rejected)
     */
    public boolean tryClaimCache(Player player, Block block) {
        if (player == null || block == null || block.getType() != Material.CHEST) return false;
        if (!isActiveChest(block.getLocation())) return false;

        long now = System.currentTimeMillis();
        Long last = punchCooldown.get(player.getUniqueId());
        if (last != null && now - last < punchCooldownMs()) return true;
        punchCooldown.put(player.getUniqueId(), now);

        Location loc = block.getLocation();

        Chest chest = (Chest) block.getState();
        List<ItemStack> loot = new ArrayList<>();
        for (ItemStack item : chest.getInventory().getContents()) {
            if (item != null && item.getType() != Material.AIR) loot.add(item);
        }
        chest.getInventory().clear();
        chest.update(true);

        block.setType(Material.AIR);
        cleanupChest(loc);

        if (plugin.getCrateManager() != null) {
            loot = plugin.getCrateManager().separatePhysicalKeysFromLoot(player, loot);
        }

        if (plugin.getSupplyCacheManager() != null) {
            SupplyCacheManager.notifyLuckyFromLoot(player, loot);
        }
        for (ItemStack item : loot) {
            loc.getWorld().dropItemNaturally(loc.clone().add(0.5, 0.5, 0.5), item);
        }

        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.5, 0.5), Effect.EXPLOSION_HUGE, 0, 0, 0, 0, 0, 0.1f, 1, 30);
        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.5, 0.5), Effect.FIREWORKS_SPARK, 0, 0, 0.5f, 0.5f, 0.5f, 0.1f, 30, 30);
        loc.getWorld().playSound(loc, Sound.EXPLODE, 0.8f, 1.2f);
        loc.getWorld().playSound(loc, Sound.CHEST_OPEN, 1f, 0.5f);

        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        player.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Cache opened. Loot at your feet."));
        VanillaXpUtil.awardRangeFromConfig(plugin, player,
                "vanilla-xp.envoy-claim-min", "vanilla-xp.envoy-claim-max");
        VanillaXpUtil.giveBottles(plugin, player, "supply-cache-claim");

        chestsLooted++;
        int remaining = totalChestsSpawned - chestsLooted;

        BroadcastUtil.inline("&a" + player.getName() + " &7claimed a supply cache &8· &f"
                + remaining + " &7left");

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 0.5f, 1.4f);
        }

        if (remaining <= 0) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                ApexTheme.announce("&6&lSupply Caches", "&7All caches claimed");
                envoyRunning.set(false);
            }, 20L);
        }
        return true;
    }

    private void registerChest(Location loc) {
        String key = locKey(loc);
        activeChestKeys.add(key);
        activeChestLocations.put(key, loc);
    }

    private void unregisterChest(Location loc) {
        String key = locKey(loc);
        activeChestKeys.remove(key);
        activeChestLocations.remove(key);
    }

    // =========================================================================
    // SETUP & SCHEDULING
    // =========================================================================

    private void setupWorldGuard() {
        Plugin wgPlugin = plugin.getServer().getPluginManager().getPlugin("WorldGuard");
        if (wgPlugin instanceof WorldGuardPlugin) worldGuard = (WorldGuardPlugin) wgPlugin;
        else plugin.getLogger().warning("[ENVOY] WorldGuard not found!");
    }

    private static final class EnvoyRegion {
        final World world;
        final ProtectedRegion region;
        EnvoyRegion(World world, ProtectedRegion region) {
            this.world = world;
            this.region = region;
        }
    }

    /** First world that actually has {@code envoy.region} — not assumed to be worlds.get(0). */
    private EnvoyRegion findEnvoyRegion() {
        if (worldGuard == null) return null;
        String name = regionName();
        if (name == null || name.isEmpty()) return null;
        for (World world : Bukkit.getWorlds()) {
            RegionManager rm;
            try {
                rm = worldGuard.getRegionManager(world);
            } catch (Exception ex) {
                continue;
            }
            if (rm == null) continue;
            ProtectedRegion region = rm.getRegion(name);
            if (region == null) {
                for (ProtectedRegion candidate : rm.getRegions().values()) {
                    if (candidate.getId().equalsIgnoreCase(name)) {
                        region = candidate;
                        break;
                    }
                }
            }
            if (region != null) return new EnvoyRegion(world, region);
        }
        return null;
    }

    private void cancelAllScheduledTasks() {
        for (BukkitTask t : new ArrayList<>(scheduledTasks)) { try { t.cancel(); } catch (Exception ignored) {} }
        scheduledTasks.clear();
    }

    private void cancelAllParticleTasks() {
        for (BukkitTask t : new ArrayList<>(particleTasks)) { try { t.cancel(); } catch (Exception ignored) {} }
        particleTasks.clear();
    }

    private void scheduleEnvoyEvents() {
        cancelAllScheduledTasks();
        gg.theapex.core.managers.SupplyCacheManager.EnvoySettings es = envoySettings();
        List<String> times = es.getTimes();
        boolean startOnBoot = es.isStartOnBoot();

        if (times != null && !times.isEmpty()) {
            nextEnvoyIntervalEpochMs = 0L;
            for (final String timeStr : times) {
                long targetTicks = plugin.timeStringToTicks(timeStr);
                long delay = plugin.getTicksUntilTime(targetTicks);
                BukkitTask t = new BukkitRunnable() {
                    @Override public void run() { startEnvoyEventGuarded("time:" + timeStr); }
                }.runTaskTimer(plugin, delay, 24000L);
                scheduledTasks.add(t);
            }
            return;
        }

        long intervalTicks = es.getIntervalMinutes() * 60L * 20L;
        long initialDelay  = startOnBoot ? 0L : intervalTicks;
        nextEnvoyIntervalEpochMs = System.currentTimeMillis() + initialDelay * 50L;
        scheduledTasks.add(new BukkitRunnable() {
            @Override public void run() {
                nextEnvoyIntervalEpochMs = System.currentTimeMillis() + intervalTicks * 50L;
                startEnvoyEventGuarded("interval");
            }
        }.runTaskTimer(plugin, initialDelay, intervalTicks));
    }

    /**
     * Seconds until the next supply drop starts (not active), using the same rules as scheduling:
     * clock times from {@code envoy.times} or interval mode from {@code envoy.interval}.
     */
    public long getSecondsUntilNextSupplyDropStart() {
        if (!envoySettings().isEnabled()) return Long.MAX_VALUE;
        if (envoyRunning.get()) return 0L;

        List<String> times = envoySettings().getTimes();
        if (times != null && !times.isEmpty()) {
            long minTicks = Long.MAX_VALUE;
            for (String timeStr : times) {
                try {
                    long targetTicks = plugin.timeStringToTicks(timeStr);
                    long until = plugin.getTicksUntilTime(targetTicks);
                    minTicks = Math.min(minTicks, until);
                } catch (Exception ignored) { }
            }
            return minTicks == Long.MAX_VALUE ? Long.MAX_VALUE : minTicks / 20L;
        }

        if (nextEnvoyIntervalEpochMs <= 0L) return Long.MAX_VALUE;
        return Math.max(0L, (nextEnvoyIntervalEpochMs - System.currentTimeMillis()) / 1000L);
    }

    /** True while a supply cache event is active. */
    public boolean isEnvoyActive() {
        return envoyRunning.get();
    }

    // =========================================================================
    // EVENT FLOW
    // =========================================================================

    private String startEnvoyEventGuarded(String source) {
        long now = System.currentTimeMillis();
        if (!envoyRunning.compareAndSet(false, true)) return "Already running. Use /envoy cleanup first.";
        if (now - lastEnvoyStartMs < minGapMs()) {
            envoyRunning.set(false);
            return "Too soon after the last drop (min-gap " + envoySettings().getMinGapSeconds() + "s).";
        }
        lastEnvoyStartMs = now;
        envoyEndTimeMs   = now + durationMs();

        try {
            return startEnvoyEvent();
        } catch (Exception e) {
            envoyRunning.set(false);
            plugin.getLogger().severe("[ENVOY] Failed to start from " + source + ": " + e.getMessage());
            e.printStackTrace();
            return "Internal error: " + e.getMessage();
        }
    }

    /**
     * Admin force-start. Skips the min-gap so /envoy start always attempts a drop.
     * @return null on success, otherwise a player-facing reason
     */
    public String forceStart(String source) {
        if (envoyRunning.get()) return "Already running. Use /envoy cleanup first.";
        lastEnvoyStartMs = 0L;
        return startEnvoyEventGuarded(source);
    }

    public String startEnvoyEvent() {
        cleanupChests();
        totalChestsSpawned = 0;
        chestsLooted       = 0;

        if (worldGuard == null) {
            plugin.getLogger().warning("[ENVOY] WorldGuard null!");
            envoyRunning.set(false);
            return "WorldGuard is not loaded.";
        }

        EnvoyRegion found = findEnvoyRegion();
        if (found == null) {
            plugin.getLogger().warning("[ENVOY] Region '" + regionName() + "' not found in any world!");
            envoyRunning.set(false);
            return "Region '" + regionName() + "' not found. Use /envoy setregion.";
        }

        World world = found.world;
        ProtectedRegion region = found.region;
        BlockVector min = region.getMinimumPoint();
        BlockVector max = region.getMaximumPoint();
        int ceiling = spawnCeiling(region);

        gg.theapex.core.managers.SupplyCacheManager.EnvoySettings es = envoySettings();
        int chestCount = es.getChestCount();
        if (chestCount <= 0) {
            int cMin = es.getChestCountMin();
            int cMax = es.getChestCountMax();
            if (cMax < cMin) cMax = cMin;
            chestCount = cMin + random.nextInt(cMax - cMin + 1);
        }

        List<Location> candidates = collectSpawnCandidates(world, min, max, 2, ceiling);
        if (candidates.size() < chestCount) {
            candidates.addAll(collectSpawnCandidates(world, min, max, 1, ceiling));
        }

        Collections.shuffle(candidates, random);
        int spawned = 0;
        Set<String> used = new HashSet<>();
        for (Location loc : candidates) {
            if (spawned >= chestCount) break;
            if (aboveSpawnCap(loc.getBlockY())) continue;
            String key = locKey(loc);
            if (!used.add(key)) continue;
            triggerEnvoyDrop(loc);
            spawned++;
        }

        totalChestsSpawned = spawned;

        if (spawned > 0) {
            plugin.getLogger().info("[ENVOY] Dropping " + spawned + " caches in " + world.getName()
                    + " / " + region.getId() + " (Y " + Math.max(1, min.getBlockY()) + "-" + ceiling + ")");
            broadcastEnvoyStart(spawned);
            scheduleCountdownWarnings();
            return null;
        }

        plugin.getLogger().warning("[ENVOY] No valid spawn locations in " + world.getName()
                + " / " + region.getId() + " (Y " + Math.max(1, min.getBlockY()) + "-" + ceiling + ")");
        envoyRunning.set(false);
        return "No ground in '" + region.getId() + "' (world " + world.getName()
                + ", Y " + Math.max(1, min.getBlockY()) + "-" + ceiling
                + "). Raise the region or envoy.max-spawn-y.";
    }

    private List<Location> collectSpawnCandidates(World world, BlockVector min, BlockVector max, int step, int maxY) {
        List<Location> candidates = new ArrayList<>();
        int scanMaxY = Math.min(maxY, max.getBlockY());
        int minY = Math.max(1, min.getBlockY());
        if (scanMaxY < minY) return candidates;
        for (int x = min.getBlockX(); x <= max.getBlockX(); x += step) {
            for (int z = min.getBlockZ(); z <= max.getBlockZ(); z += step) {
                for (int y = scanMaxY; y >= minY; y--) {
                    Block candidate = world.getBlockAt(x, y, z);
                    Block below     = world.getBlockAt(x, y - 1, z);
                    if (candidate.getType() == Material.AIR
                            && below.getType() != Material.AIR
                            && below.getType() != Material.WATER
                            && below.getType() != Material.STATIONARY_WATER
                            && below.getType() != Material.LEAVES
                            && below.getType() != Material.LEAVES_2) {
                        candidates.add(candidate.getLocation());
                        break;
                    }
                }
            }
        }
        return candidates;
    }

    private void broadcastEnvoyStart(int count) {
        int minutes = Math.max(1, envoySettings().getDurationSeconds() / 60);
        BroadcastUtil.centeredStackHover(
                "&6&lSupply Caches",
                "&7Caches land across the warzone.\n&7Punch to claim — expire in &f" + minutes + " &7minutes.",
                "&f" + count + " &7landing in &cWarzone",
                "&7Expire in &f" + minutes + " minutes"
        );

        for (Player p : Bukkit.getOnlinePlayers())
            p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 0.7f, 0.8f);
    }

    private void scheduleCountdownWarnings() {
        // 3 min warning
        scheduledTasks.add(new BukkitRunnable() {
            @Override public void run() {
                if (envoyRunning.get())
                    ApexTheme.line("&6&lSupply &8» &f" + activeChestKeys.size()
                            + " &7caches left &8· &7expire in &f3 minutes");
            }
        }.runTaskLater(plugin, (durationMs() - 180_000L) / 50L));

        // 1 min warning
        scheduledTasks.add(new BukkitRunnable() {
            @Override public void run() {
                if (envoyRunning.get())
                    ApexTheme.line("&6&lSupply &8» &f" + activeChestKeys.size()
                            + " &7caches left &8· &7expire in &c1 minute");
            }
        }.runTaskLater(plugin, (durationMs() - 60_000L) / 50L));

        // Expiry — state change gets a proper block, not a garbled one-liner.
        scheduledTasks.add(new BukkitRunnable() {
            @Override public void run() {
                if (envoyRunning.get()) {
                    int left = activeChestKeys.size();
                    ApexTheme.announce(
                            "&6&lSupply Caches &8| &7Expired",
                            "&f" + left + " &7uncollected cache" + (left == 1 ? "" : "s") + " removed"
                    );
                    cleanupChests();
                    envoyRunning.set(false);
                }
            }
        }.runTaskLater(plugin, durationMs() / 50L));
    }

    // =========================================================================
    // FALLING BLOCK DROP
    // =========================================================================

    private void triggerEnvoyDrop(final Location targetLoc) {
        int worldMax = targetLoc.getWorld().getMaxHeight() - 1;
        int dropY = Math.min(worldMax, targetLoc.getBlockY() + 50);
        Location dropLoc = new Location(targetLoc.getWorld(),
                targetLoc.getBlockX() + 0.5, dropY, targetLoc.getBlockZ() + 0.5);

        FallingBlock fb;
        try {
            fb = targetLoc.getWorld().spawnFallingBlock(dropLoc, Material.CHEST, (byte) 0);
        } catch (Exception ex) {
            plugin.getLogger().warning("[ENVOY] Falling crate failed, placing at ground: " + ex.getMessage());
            spawnChestAt(targetLoc);
            playLandEffects(targetLoc);
            return;
        }
        fb.setDropItem(false);
        fb.setHurtEntities(false);
        activeFallingDrops.add(fb);
        fallingTargets.put(fb, targetLoc.clone());

        final FallingBlock fallingBlock = fb;
        BukkitTask trail = new BukkitRunnable() {
            @Override public void run() {
                if (fallingBlock.isDead() || !activeFallingDrops.contains(fallingBlock)) { cancel(); return; }
                fallingBlock.getWorld().spigot().playEffect(fallingBlock.getLocation(), Effect.FIREWORKS_SPARK, 0, 0, 0.2f, 0.2f, 0.2f, 0.05f, 10, 40);
                fallingBlock.getWorld().spigot().playEffect(fallingBlock.getLocation(), Effect.FLAME, 0, 0, 0.1f, 0.1f, 0.1f, 0.02f, 5, 40);
            }
        }.runTaskTimer(plugin, 0L, 2L);
        particleTasks.add(trail);

        BukkitTask poller = new BukkitRunnable() {
            @Override public void run() {
                if (!activeFallingDrops.contains(fallingBlock)) { cancel(); return; }
                if (fallingBlock.isDead()) {
                    activeFallingDrops.remove(fallingBlock);
                    fallingTargets.remove(fallingBlock);
                    spawnChestAt(targetLoc);
                    playLandEffects(targetLoc);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 5L, 1L);
        particleTasks.add(poller);
    }

    @EventHandler
    public void onEnvoyLand(EntityChangeBlockEvent e) {
        if (!(e.getEntity() instanceof FallingBlock)) return;
        FallingBlock fb = (FallingBlock) e.getEntity();
        if (!activeFallingDrops.contains(fb)) return;

        e.setCancelled(true);
        activeFallingDrops.remove(fb);
        Location target = fallingTargets.remove(fb);
        fb.remove();

        Location chestLoc = target != null ? target : e.getBlock().getLocation();
        spawnChestAt(chestLoc);
        playLandEffects(chestLoc);
    }

    private void playLandEffects(Location loc) {
        loc.getWorld().strikeLightningEffect(loc);
        loc.getWorld().playSound(loc, Sound.EXPLODE, 1.0f, 0.8f);
    }

    // =========================================================================
    // CHEST SPAWNING
    // =========================================================================

    private void spawnChestAt(Location loc) {
        if (isActiveChest(loc)) return;
        if (aboveSpawnCap(loc.getBlockY())) {
            plugin.getLogger().warning("[ENVOY] Rejected chest spawn above Y"
                    + envoySettings().getMaxSpawnY() + " at " + locKey(loc));
            return;
        }
        Block block = loc.getBlock();
        block.setType(Material.CHEST);
        registerChest(loc);

        Chest chest = (Chest) block.getState();
        chest.getInventory().clear();
        gg.theapex.core.managers.SupplyCacheManager.EnvoySettings es = envoySettings();
        int rMin = es.getLootRollsMin();
        int rMax = es.getLootRollsMax();
        if (rMax < rMin) rMax = rMin;
        int rolls = rMin + random.nextInt(rMax - rMin + 1);
        // Per-chest rarity: Legendary/Rare chests roll extra loot with boosted jackpot odds.
        SupplyDropLoot.Rarity rarity = SupplyDropLoot.rollRarity(plugin, random);
        SupplyDropLoot.fillEnvoyChest(plugin, chest.getInventory(), random, rolls, rarity);
        chest.update(true);

        spawnHologram(loc, rarity);
        startChestParticles(loc, rarity);
    }

    /**
     * Hologram sits above the chest so the spinning item and three text lines
     * don't clip the lid. DecentHolograms origin is this Y; lines stack from it.
     */
    private void spawnHologram(Location loc, SupplyDropLoot.Rarity rarity) {
        try {
            // ── FIX: replace ':' with '_' — DHAPI only allows alphanumeric, _ and - ──
            String id = "envoy_" + locKey(loc).replace(":", "_");
            Location holoLoc = loc.clone().add(0.5, ENVOY_HOLO_Y, 0.5);

            DHAPI.createHologram(id, holoLoc);
            Hologram holo = Hologram.getCachedHologram(id);
            if (holo == null) return;

            DHAPI.addHologramLine(holo, new ItemStack(ENVOY_HOLO_ICONS[0]));
            DHAPI.addHologramLine(holo, cc("&6&lSupply Cache"));
            DHAPI.addHologramLine(holo, rarity.getColor() + "" + org.bukkit.ChatColor.BOLD
                    + rarity.getDisplay().toUpperCase());
            DHAPI.addHologramLine(holo, cc("&7Punch to open"));

            activeHolograms.add(id);
            startEnvoyHoloSpinner(id);
        } catch (Exception e) {
            plugin.getLogger().warning("[ENVOY] Hologram spawn failed: " + e.getMessage());
        }
    }

    private void startEnvoyHoloSpinner(final String holoId) {
        stopEnvoyHoloSpinner(holoId);
        final int[] index = {0};
        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                Hologram h = Hologram.getCachedHologram(holoId);
                if (h == null) {
                    cancel();
                    envoyHoloSpinners.remove(holoId);
                    return;
                }
                try {
                    index[0] = (index[0] + 1) % ENVOY_HOLO_ICONS.length;
                    DHAPI.setHologramLine(h, ENVOY_HOLO_ITEM_LINE, new ItemStack(ENVOY_HOLO_ICONS[index[0]]));
                } catch (Throwable ex) {
                    cancel();
                    envoyHoloSpinners.remove(holoId);
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        envoyHoloSpinners.put(holoId, task);
    }

    private void stopEnvoyHoloSpinner(String holoId) {
        BukkitTask t = envoyHoloSpinners.remove(holoId);
        if (t != null) {
            try {
                t.cancel();
            } catch (Throwable ignored) {}
        }
    }

    private void stopAllEnvoyHoloSpinners() {
        for (BukkitTask t : new ArrayList<>(envoyHoloSpinners.values())) {
            try {
                t.cancel();
            } catch (Throwable ignored) {}
        }
        envoyHoloSpinners.clear();
    }

    /**
     * Unclaimed-cache beacon: a rarity-tinted ground ring plus a rising particle
     * column so caches read from across the warzone instead of only up close.
     */
    private void startChestParticles(final Location loc, final SupplyDropLoot.Rarity rarity) {
        BukkitTask t = new BukkitRunnable() {
            double angle = 0;
            int tick = 0;

            @Override public void run() {
                if (!isActiveChest(loc) || loc.getBlock().getType() != Material.CHEST) { cancel(); return; }
                Location center = loc.clone().add(0.5, 0.4, 0.5);
                World world = center.getWorld();

                // Rotating twin-point ring around the chest, tinted by rarity.
                for (int i = 0; i < 2; i++) {
                    double a = angle + i * Math.PI;
                    Location ring = center.clone().add(Math.cos(a) * 0.9, 0.1, Math.sin(a) * 0.9);
                    switch (rarity) {
                        case LEGENDARY:
                            world.spigot().playEffect(ring, Effect.FLAME, 0, 0, 0f, 0f, 0f, 0.01f, 2, 48);
                            break;
                        case RARE:
                            world.spigot().playEffect(ring, Effect.MAGIC_CRIT, 0, 0, 0f, 0f, 0f, 0.01f, 2, 48);
                            break;
                        default:
                            world.spigot().playEffect(ring, Effect.HAPPY_VILLAGER, 0, 0, 0f, 0f, 0f, 0.01f, 1, 48);
                            break;
                    }
                }
                angle += Math.PI / 8;

                // Rising beacon column once a second — the from-a-distance tell.
                if (tick % 4 == 0) {
                    Location column = center.clone().add(0, 1.2, 0);
                    if (rarity == SupplyDropLoot.Rarity.LEGENDARY) {
                        world.spigot().playEffect(column, Effect.FIREWORKS_SPARK, 0, 0, 0.15f, 1.2f, 0.15f, 0.04f, 12, 64);
                        world.spigot().playEffect(center, Effect.LAVA_POP, 0, 0, 0.2f, 0.3f, 0.2f, 0f, 2, 48);
                    } else if (rarity == SupplyDropLoot.Rarity.RARE) {
                        world.spigot().playEffect(column, Effect.FLYING_GLYPH, 0, 0, 0.2f, 1.0f, 0.2f, 0.5f, 15, 64);
                        world.spigot().playEffect(column, Effect.FIREWORKS_SPARK, 0, 0, 0.1f, 0.9f, 0.1f, 0.03f, 5, 64);
                    } else {
                        world.spigot().playEffect(column, Effect.FIREWORKS_SPARK, 0, 0, 0.1f, 0.7f, 0.1f, 0.02f, 3, 64);
                    }
                }
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 5L);
        particleTasks.add(t);
    }

    // =========================================================================
    // PUNCH TO EXPLODE — no inventory, loot drops naturally (handled via SupplyChestListener)
    // =========================================================================

    // =========================================================================
    // BLOCK BREAK PROTECTION
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent e) {
        if (!isActiveChest(e.getBlock().getLocation())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(ChatUtil.color("&6&lAPEX &8» &cPunch caches to claim loot."));
    }

    // =========================================================================
    // CLEANUP
    // =========================================================================

    public void stopEnvoy() {
        cleanupChests();
        synchronized (activeFallingDrops) {
            for (FallingBlock fb : new ArrayList<>(activeFallingDrops)) {
                if (fb != null && !fb.isDead()) fb.remove();
            }
            activeFallingDrops.clear();
        }
        fallingTargets.clear();
        envoyRunning.set(false);
    }

    private void cleanupChests() {
        for (Location loc : new ArrayList<>(activeChestLocations.values())) {
            Block b = loc.getBlock();
            if (b.getType() == Material.CHEST) b.setType(Material.AIR);
        }
        activeChestKeys.clear();
        activeChestLocations.clear();

        stopAllEnvoyHoloSpinners();
        for (String id : new ArrayList<>(activeHolograms)) {
            try { DHAPI.removeHologram(id); } catch (Exception ignored) {}
        }
        activeHolograms.clear();
        cancelAllParticleTasks();
    }

    private void cleanupChest(Location loc) {
        unregisterChest(loc);
        // ── FIX: same replacement as spawnHologram ──
        String id = "envoy_" + locKey(loc).replace(":", "_");
        stopEnvoyHoloSpinner(id);
        activeHolograms.remove(id);
        try { DHAPI.removeHologram(id); } catch (Exception ignored) {}
    }


    // =========================================================================
    // ADMIN COMMANDS
    // =========================================================================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("envoy")) return false;
        if (!sender.hasPermission("apex.envoy.admin")) { sender.sendMessage(cc("&cNo permission!")); return true; }

        if (args.length == 0) {
            sender.sendMessage(cc("&6&lENVOY ADMIN &8»"));
            sender.sendMessage(cc("  &e/envoy start &7- Force start"));
            sender.sendMessage(cc("  &e/envoy stop &7- Stop scheduler"));
            sender.sendMessage(cc("  &e/envoy cleanup &7- Remove all crates"));
            sender.sendMessage(cc("  &e/envoy status &7- Current state"));
            sender.sendMessage(cc("  &e/envoy setregion &7- Check region"));
            sender.sendMessage(cc("  &e/supply admin &7- Open supply cache editor"));
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "start":
                String startErr = forceStart("admin:" + sender.getName());
                if (startErr != null) {
                    sender.sendMessage(cc("&cSupply caches did not start: &7" + startErr));
                } else {
                    sender.sendMessage(cc("&aSupply caches started &8· &f" + totalChestsSpawned + " &7inbound."));
                }
                break;

            case "stop":
                cancelAllScheduledTasks();
                sender.sendMessage(cc("&aStopped envoy scheduler."));
                break;

            case "cleanup":
                stopEnvoy();
                sender.sendMessage(cc("&aSupply caches cleared."));
                break;

            case "status":
                sender.sendMessage(cc("&6&lENVOY STATUS"));
                sender.sendMessage(cc("  &7Running: " + (envoyRunning.get() ? "&aYES" : "&cNO")));
                sender.sendMessage(cc("  &7Region: &e" + regionName()));
                sender.sendMessage(cc("  &7Active Chests: &e" + activeChestKeys.size()));
                sender.sendMessage(cc("  &7Falling Blocks: &e" + activeFallingDrops.size()));
                sender.sendMessage(cc("  &7Looted: &e" + chestsLooted + "&7/&e" + totalChestsSpawned));
                int cap = envoySettings().getMaxSpawnY();
                sender.sendMessage(cc("  &7Spawn Y cap: &e" + (cap <= 0 ? "region height" : String.valueOf(cap))));
                if (envoyRunning.get()) {
                    long remaining = Math.max(0, envoyEndTimeMs - System.currentTimeMillis());
                    sender.sendMessage(cc("  &7Expires in: &c" + (remaining / 1000) + "s"));
                }
                break;

            case "setregion":
                if (worldGuard == null) { sender.sendMessage(cc("&cWorldGuard not loaded!")); break; }
                EnvoyRegion found = findEnvoyRegion();
                if (found == null) {
                    sender.sendMessage(cc("&cRegion '&e" + regionName() + "&c' NOT FOUND in any world!"));
                    sender.sendMessage(cc("&7Create it: &e//wand &7→ select warzone floor → &e/rg define " + regionName()));
                } else {
                    BlockVector mn = found.region.getMinimumPoint(), mx = found.region.getMaximumPoint();
                    int ceiling = spawnCeiling(found.region);
                    List<Location> spots = collectSpawnCandidates(found.world, mn, mx, 2, ceiling);
                    sender.sendMessage(cc("&aFound region '&e" + found.region.getId() + "&a' in &e" + found.world.getName()));
                    sender.sendMessage(cc("  &7Min: &e" + mn.getBlockX() + ", " + mn.getBlockY() + ", " + mn.getBlockZ()));
                    sender.sendMessage(cc("  &7Max: &e" + mx.getBlockX() + ", " + mx.getBlockY() + ", " + mx.getBlockZ()));
                    sender.sendMessage(cc("  &7Spawn Y ceiling: &e" + ceiling
                            + (envoySettings().getMaxSpawnY() <= 0 ? " &7(region)" : "")));
                    sender.sendMessage(cc("  &7Ground spots (step 2): &e" + spots.size()));
                    if (spots.isEmpty()) {
                        sender.sendMessage(cc("&cNo air-above-solid tiles in that volume. Expand the region Y so it covers the warzone floor."));
                    }
                }
                break;

            default:
                sender.sendMessage(cc("&cUnknown subcommand."));
        }
        return true;
    }

    private String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
