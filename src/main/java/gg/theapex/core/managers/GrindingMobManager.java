package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.events.SilverfishContest;
import gg.theapex.core.util.ContestDailyScheduler;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.CustomEnchantUtil;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.TitleUtils;
import gg.theapex.core.utils.VanillaXpUtil;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.Collections;
import java.time.ZoneId;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class GrindingMobManager implements Listener {

    private final ApexCore plugin;
    private BukkitTask spawnTask;
    private volatile boolean active = false;

    // --- CONFIGURATION ---
    private static final String METAKEY      = "ApexSilvermite";
    private static final String STACK_META   = "ApexSilvermiteStack";
    /** Player UUIDs (comma-separated) who hit this mite — it only fights them. */
    private static final String PROVOKED_META = "ApexSilvermiteProvoked";
    /** Fallback entity caps when config is missing (stacked mites — not 1:1 kill entities). */
    private static final int    DEFAULT_MIN_ENTITIES = 4;
    private static final int    DEFAULT_MAX_ENTITIES = 8;
    private static final int    DEFAULT_STACK_MIN = 5;
    private static final int    DEFAULT_STACK_MAX = 10;
    private static final long   SPAWN_RATE = 40L;
    private static final long   MAX_LIFETIME_MS = 60_000L;

    // --- BONUS LOOT TABLE (cumulative roll per kill; nether star rolled separately) ---
    private static final double CHANCE_KEY_KILL      = 0.22;  // 0.30% cumulative
    private static final double CHANCE_GAPPLE        = 2.00;  // 2.30% cumulative
    private static final double CHANCE_SUPPLY_SIGNAL = 0.25;  // 2.55% cumulative
    private static final double CHANCE_COMBAT_WEB    = 1.00;  // 3.55% cumulative
    private static final double CHANCE_STRENGTH_3MIN = 0.15;  // per-kill roll (standalone)
    // ~96.53% = no bonus drop. Team Points are NOT paid on baseline silvermite kills.

    // --- STATE ---
    private Location fallbackCorner1;
    private Location fallbackCorner2;
    // Collections.newSetFromMap is the Java 7 safe equivalent of ConcurrentHashMap.newKeySet()
    private final Set<UUID> activeMobs = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private final Map<UUID, Long> spawnedAtMs = new ConcurrentHashMap<>();
    /** Single-item template matching silverfish grind drops (for sell matching). */
    private final ItemStack grindNetherStarProbe;
    /** Single-item template matching grind emeralds (for sell matching). */
    private final ItemStack grindEmeraldProbe;
    private SilverfishContest silverfishContest;
    private ContestDailyScheduler silverfishScheduler;

    public GrindingMobManager(ApexCore plugin) {
        this.plugin = plugin;
        this.grindNetherStarProbe = createGrindNetherStarStack(1);
        this.grindEmeraldProbe = createGrindEmeraldStack(1);
        int defaultDuration = plugin.getConfig().getInt("events.silverfishcontest.duration", 600);
        this.silverfishContest = new SilverfishContest(plugin, defaultDuration);
        startSilverfishSchedule();
    }

    private void startSilverfishSchedule() {
        String base = "events.silverfishcontest";
        if (!plugin.getConfig().getBoolean(base + ".enabled", true)) return;

        int duration = plugin.getConfig().getInt(base + ".duration", 600);
        List<String> times = plugin.getConfig().getStringList(base + ".daily-times");
        if (times.isEmpty()) {
            times = Arrays.asList("10:00", "14:00", "18:00", "22:00");
        }
        ZoneId zone = ContestDailyScheduler.parseZone(
                plugin.getConfig().getString(base + ".timezone", "Europe/Berlin"));

        silverfishScheduler = new ContestDailyScheduler(plugin, zone,
                ContestDailyScheduler.parseTimes(times),
                new ContestDailyScheduler.SlotAction() {
                    @Override
                    public boolean run() {
                        if (silverfishContest != null && silverfishContest.isActive()) return true;
                        if (!OnlinePopulation.allow(plugin, "SILVERFISH")) return false;
                        return startSilverfishContest(duration);
                    }
                });
        silverfishScheduler.start();
    }

    public void shutdown() {
        if (silverfishScheduler != null) silverfishScheduler.stop();
        stopSilverfishContest();
    }

    // =========================================================
    // START / STOP
    // =========================================================

    public void startGrinding(Location c1, Location c2) {
        if (active) return;
        this.fallbackCorner1 = c1;
        this.fallbackCorner2 = c2;
        this.active = true;
        this.activeMobs.clear();
        this.spawnedAtMs.clear();
        killExistingMobs();
        startSpawningTask();
        plugin.getLogger().info("Silvermite Grinder started.");
    }

    public void stopGrinding() {
        if (!active) return;
        active = false;
        if (spawnTask != null) { spawnTask.cancel(); spawnTask = null; }
        killExistingMobs();
        activeMobs.clear();
        spawnedAtMs.clear();
        plugin.getLogger().info("Silvermite Grinder stopped.");
    }

    public boolean isActive() { return active; }

    /**
     * Boot-time helper: finds a WorldGuard region by id fragment (case-insensitive),
     * derives min/max corners, and starts the grinder once.
     * Runs on the main thread only.
     */
    public void autoStartFromRegion(String idContains) {
        if (active) return;
        if (idContains == null || idContains.trim().isEmpty()) return;

        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null) {
            plugin.getLogger().warning("Silvermite Grinder not started: WorldGuard not found.");
            return;
        }

        String token = idContains.toLowerCase(Locale.ROOT);
        for (World world : Bukkit.getWorlds()) {
            RegionManager rm = wg.getRegionManager(world);
            if (rm == null) continue;

            for (ProtectedRegion region : rm.getRegions().values()) {
                String id = region.getId() == null ? "" : region.getId().toLowerCase(Locale.ROOT);
                if (!id.contains(token)) continue;

                Location c1 = new Location(world,
                        region.getMinimumPoint().getBlockX(),
                        region.getMinimumPoint().getBlockY(),
                        region.getMinimumPoint().getBlockZ());
                Location c2 = new Location(world,
                        region.getMaximumPoint().getBlockX(),
                        region.getMaximumPoint().getBlockY(),
                        region.getMaximumPoint().getBlockZ());

                startGrinding(c1, c2);
                plugin.getLogger().info("Silvermite Grinder auto-started from region '" + region.getId()
                        + "' in world '" + world.getName() + "'.");
                return;
            }
        }

        plugin.getLogger().warning("Silvermite Grinder not started: no WorldGuard region matched '" + idContains + "'.");
    }

    // =========================================================
    // SPAWN TASK
    // =========================================================

    private void startSpawningTask() {
        spawnTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) { cancel(); return; }

                cleanupDeadMobs();
                List<Location> spawns = getSafeSpawnLocations();
                if (spawns.isEmpty()) return;

                int current = activeMobs.size();
                int toSpawn = 0;
                int minEntities = getMinEntities();
                int maxEntities = getMaxEntities();

                if (current < minEntities) {
                    toSpawn = Math.min(5, minEntities - current);
                } else if (current < maxEntities) {
                    if (ThreadLocalRandom.current().nextInt(100) < 30) toSpawn = 1;
                }

                for (int i = 0; i < toSpawn; i++) {
                    spawnSilvermite(spawns.get(ThreadLocalRandom.current().nextInt(spawns.size())));
                }
            }
        }.runTaskTimer(plugin, 20L, SPAWN_RATE);
    }

    // =========================================================
    // SPAWN LOCATIONS
    // =========================================================

    private List<Location> getSafeSpawnLocations() {
        List<Location> spawns = new ArrayList<Location>();

        World endWorld = Bukkit.getWorld("world_the_end");
        if (endWorld == null && fallbackCorner1 != null) endWorld = fallbackCorner1.getWorld();
        if (endWorld == null) return spawns;

        for (Player p : endWorld.getPlayers()) {
            if (isInSilvermiteRegion(p.getLocation())) {
                for (int i = 0; i < 4; i++) {
                    Location candidate = findSafeSpawnNear(p.getLocation(), 12);
                    if (candidate != null && isInSilvermiteRegion(candidate)) {
                        spawns.add(candidate);
                    }
                }
            }
        }

        // Do not spawn when nobody is actively inside the silvermite region.
        if (spawns.isEmpty()) return spawns;
        return spawns;
    }

    private boolean isInSilvermiteRegion(Location loc) {
        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null) return false;
        RegionManager rm = wg.getRegionManager(loc.getWorld());
        if (rm == null) return false;
        ApplicableRegionSet set = rm.getApplicableRegions(loc);
        for (ProtectedRegion region : set) {
            if (region.getId().toLowerCase().contains("silvermite_spawn")) return true;
        }
        return false;
    }

    private List<Location> fallbackSpawns(int count) {
        List<Location> spawns = new ArrayList<Location>();
        if (fallbackCorner1 == null) return spawns;
        for (int i = 0; i < count; i++) {
            Location loc = findSafeSpawnInBounds();
            if (loc != null) spawns.add(loc);
        }
        return spawns;
    }

    private Location findSafeSpawnNear(Location center, int radius) {
        World w = center.getWorld();
        for (int i = 0; i < 10; i++) {
            double dx = ThreadLocalRandom.current().nextDouble(-radius, radius);
            double dz = ThreadLocalRandom.current().nextDouble(-radius, radius);
            int x = (int) (center.getX() + dx);
            int z = (int) (center.getZ() + dz);
            int y = Math.max(w.getHighestBlockYAt(x, z) + 1, 0);
            Location loc = new Location(w, x + 0.5, y, z + 0.5);
            if (isSafeSpawnSpot(loc)) return loc;
        }
        return null;
    }

    private Location findSafeSpawnInBounds() {
        if (fallbackCorner1 == null) return null;
        World w = fallbackCorner1.getWorld();
        int minX = Math.min(fallbackCorner1.getBlockX(), fallbackCorner2.getBlockX());
        int maxX = Math.max(fallbackCorner1.getBlockX(), fallbackCorner2.getBlockX());
        int minZ = Math.min(fallbackCorner1.getBlockZ(), fallbackCorner2.getBlockZ());
        int maxZ = Math.max(fallbackCorner1.getBlockZ(), fallbackCorner2.getBlockZ());

        for (int i = 0; i < 20; i++) {
            int x = ThreadLocalRandom.current().nextInt(minX, maxX + 1);
            int z = ThreadLocalRandom.current().nextInt(minZ, maxZ + 1);
            int y = Math.max(w.getHighestBlockYAt(x, z) + 1, 0);
            Location loc = new Location(w, x + 0.5, y, z + 0.5);
            if (isSafeSpawnSpot(loc)) return loc;
        }
        return null;
    }

    private boolean isSafeSpawnSpot(Location loc) {
        if (!loc.getChunk().isLoaded()) return false;
        Block feet  = loc.getBlock();
        Block head  = feet.getRelative(BlockFace.UP);
        Block below = feet.getRelative(BlockFace.DOWN);
        return below.getType().isSolid()
                && feet.getType() == Material.AIR
                && head.getType() == Material.AIR
                && !below.getType().toString().contains("LEAVES");
    }

    // =========================================================
    // SPAWNING
    // =========================================================

    private void spawnSilvermite(Location loc) {
        if (!loc.getChunk().isLoaded()) loc.getChunk().load();
        Silverfish mite = (Silverfish) loc.getWorld().spawnEntity(loc, EntityType.SILVERFISH);
        mite.setMaxHealth(20.0);
        mite.setHealth(20.0);
        int stack = rollStackSize();
        setStackSize(mite, stack);
        applyStackName(mite, stack);
        mite.setCustomNameVisible(true);
        mite.setCanPickupItems(false);
        mite.setRemoveWhenFarAway(false);
        mite.setMetadata(METAKEY, new FixedMetadataValue(plugin, true));

        if (mite.getEquipment() != null) {
            mite.getEquipment().setItemInHandDropChance(0f);
            mite.getEquipment().setHelmetDropChance(0f);
            mite.getEquipment().setChestplateDropChance(0f);
            mite.getEquipment().setLeggingsDropChance(0f);
            mite.getEquipment().setBootsDropChance(0f);
        }

        mite.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 0, false, false));
        ((Creature) mite).setTarget(null);

        activeMobs.add(mite.getUniqueId());
        spawnedAtMs.put(mite.getUniqueId(), System.currentTimeMillis());

        // Safety: force-remove if idle past ~70s (lifetime refreshes on stack peel)
        final org.bukkit.entity.Silverfish spawnedMite = mite;
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                if (!spawnedMite.isValid() || spawnedMite.isDead()) return;
                UUID id = spawnedMite.getUniqueId();
                Long born = spawnedAtMs.get(id);
                long ageMs = born == null ? Long.MAX_VALUE : (System.currentTimeMillis() - born);
                if (ageMs < 70_000L) {
                    long delayTicks = Math.max(20L, (70_000L - ageMs) / 50L);
                    Bukkit.getScheduler().runTaskLater(plugin, this, delayTicks);
                    return;
                }
                spawnedMite.remove();
                activeMobs.remove(id);
                spawnedAtMs.remove(id);
            }
        }, 20L * 70);
    }

    private int getMinEntities() {
        return Math.max(1, plugin.getConfig().getInt("silvermite.min-entities", DEFAULT_MIN_ENTITIES));
    }

    private int getMaxEntities() {
        int max = Math.max(1, plugin.getConfig().getInt("silvermite.max-entities", DEFAULT_MAX_ENTITIES));
        return Math.max(getMinEntities(), max);
    }

    private int rollStackSize() {
        int min = Math.max(1, plugin.getConfig().getInt("silvermite.stack-size-min", DEFAULT_STACK_MIN));
        int max = Math.max(min, plugin.getConfig().getInt("silvermite.stack-size-max", DEFAULT_STACK_MAX));
        if (max <= min) return min;
        return min + ThreadLocalRandom.current().nextInt(max - min + 1);
    }

    private int getStackSize(Entity e) {
        if (e == null || !e.hasMetadata(STACK_META)) return 1;
        try {
            return Math.max(1, e.getMetadata(STACK_META).get(0).asInt());
        } catch (Exception ignored) {
            return 1;
        }
    }

    private void setStackSize(Entity e, int stack) {
        e.setMetadata(STACK_META, new FixedMetadataValue(plugin, Math.max(1, stack)));
    }

    private void applyStackName(LivingEntity mite, int stack) {
        if (stack <= 1) {
            mite.setCustomName(ChatColor.GRAY + "Silvermite");
        } else {
            mite.setCustomName(ChatColor.GRAY + "Silvermite " + ChatColor.DARK_GRAY + "x" + stack);
        }
    }

    private void provokeFrom(Entity mite, Player attacker) {
        if (mite == null || attacker == null) return;
        String id = attacker.getUniqueId().toString();
        String raw = "";
        if (mite.hasMetadata(PROVOKED_META)) {
            try {
                raw = mite.getMetadata(PROVOKED_META).get(0).asString();
            } catch (Exception ignored) {
                raw = "";
            }
        }
        if (raw == null) raw = "";
        boolean already = false;
        if (!raw.isEmpty()) {
            String[] parts = raw.split(",");
            for (int i = 0; i < parts.length; i++) {
                if (id.equals(parts[i])) {
                    already = true;
                    break;
                }
            }
        }
        if (!already) {
            String next = raw.isEmpty() ? id : raw + "," + id;
            mite.setMetadata(PROVOKED_META, new FixedMetadataValue(plugin, next));
        }
        if (mite instanceof Creature) {
            ((Creature) mite).setTarget(attacker);
        }
    }

    private boolean wasProvokedBy(Entity mite, Player player) {
        if (mite == null || player == null || !mite.hasMetadata(PROVOKED_META)) return false;
        try {
            String raw = mite.getMetadata(PROVOKED_META).get(0).asString();
            if (raw == null || raw.isEmpty()) return false;
            String id = player.getUniqueId().toString();
            String[] parts = raw.split(",");
            for (int i = 0; i < parts.length; i++) {
                if (id.equals(parts[i])) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private boolean isValidSilvermite(Entity e) {
        return isApexSilvermite(e);
    }

    /** Arena grinder silverfish (not boss adds or vanilla spawns). */
    public static boolean isApexSilvermite(Entity e) {
        return e instanceof Silverfish && e.hasMetadata(METAKEY);
    }

    // =========================================================
    // CLEANUP
    // =========================================================

    private void killExistingMobs() {
        if (fallbackCorner1 == null) return;
        World w = fallbackCorner1.getWorld();

        int minX = Math.min(fallbackCorner1.getBlockX(), fallbackCorner2.getBlockX());
        int maxX = Math.max(fallbackCorner1.getBlockX(), fallbackCorner2.getBlockX());
        int minZ = Math.min(fallbackCorner1.getBlockZ(), fallbackCorner2.getBlockZ());
        int maxZ = Math.max(fallbackCorner1.getBlockZ(), fallbackCorner2.getBlockZ());

        int count = 0;
        for (Chunk chunk : w.getLoadedChunks()) {
            int cx = chunk.getX() << 4;
            int cz = chunk.getZ() << 4;
            if (cx + 15 < minX || cx > maxX || cz + 15 < minZ || cz > maxZ) continue;
            for (Entity e : chunk.getEntities()) {
                if (isValidSilvermite(e)) { e.remove(); count++; }
            }
        }
        if (count > 0) plugin.getLogger().info("Cleaned " + count + " stale Silvermites.");
    }

    private void cleanupDeadMobs() {
        if (fallbackCorner1 == null) return;
        World w = fallbackCorner1.getWorld();

        // Build a set of live UUIDs in loaded chunks
        Set<UUID> live = new HashSet<UUID>();
        long now = System.currentTimeMillis();
        for (Chunk chunk : w.getLoadedChunks()) {
            for (Entity e : chunk.getEntities()) {
                if (isValidSilvermite(e) && !e.isDead()) {
                    UUID id = e.getUniqueId();
                    long bornAt = spawnedAtMs.getOrDefault(id, now);
                    if ((now - bornAt) >= MAX_LIFETIME_MS) {
                        e.remove();
                        activeMobs.remove(id);
                        spawnedAtMs.remove(id);
                        continue;
                    }
                    live.add(id);
                }
            }
        }
        // Retain only those still alive
        activeMobs.retainAll(live);
        spawnedAtMs.keySet().retainAll(activeMobs);
    }

    // =========================================================
    // EVENTS
    // =========================================================

    // Force damage through WorldGuard mob-damage deny regions — only vs players who hit first.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Silverfish)) return;
        if (!event.getDamager().hasMetadata(METAKEY)) return;
        if (event.getEntity() instanceof Player) {
            Player victim = (Player) event.getEntity();
            if (!wasProvokedBy(event.getDamager(), victim)) {
                event.setCancelled(true);
                return;
            }
            if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(victim)) {
                event.setCancelled(true);
                return;
            }
        }
        if (event.isCancelled()) {
            event.setCancelled(false);
            if (event.getDamage() == 0) event.setDamage(2.0);
        }
    }

    /** Neutral until a player hits them — then they only chase / bite that player. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSilvermiteProvoked(EntityDamageByEntityEvent event) {
        if (!isApexSilvermite(event.getEntity())) return;
        Player attacker = resolveDamagerPlayer(event.getDamager());
        if (attacker == null) return;
        provokeFrom(event.getEntity(), attacker);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSilvermiteTarget(EntityTargetEvent event) {
        if (!isApexSilvermite(event.getEntity())) return;
        Entity target = event.getTarget();
        if (target == null) return;
        if (!(target instanceof Player) || !wasProvokedBy(event.getEntity(), (Player) target)) {
            event.setCancelled(true);
            if (event.getEntity() instanceof Creature) {
                ((Creature) event.getEntity()).setTarget(null);
            }
        }
    }

    /**
     * Stack peel: lethal hit on a stacked mite heals + decrements instead of dying.
     * Awards exactly one logical kill. Last mite (stack 1) dies normally via {@link #onDeath}.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSilvermiteStackDamage(EntityDamageByEntityEvent event) {
        if (!active) return;
        Entity victim = event.getEntity();
        if (!isApexSilvermite(victim)) return;
        if (!(victim instanceof LivingEntity)) return;

        LivingEntity mite = (LivingEntity) victim;
        if (!activeMobs.contains(mite.getUniqueId())) return;

        int stack = getStackSize(mite);
        if (stack <= 1) return;

        double finalDamage;
        try {
            finalDamage = event.getFinalDamage();
        } catch (Throwable t) {
            finalDamage = event.getDamage();
        }
        if (mite.getHealth() - finalDamage > 0.0D) return;

        event.setCancelled(true);
        mite.setHealth(mite.getMaxHealth());

        int next = stack - 1;
        setStackSize(mite, next);
        applyStackName(mite, next);
        spawnedAtMs.put(mite.getUniqueId(), System.currentTimeMillis());

        Player killer = resolveDamagerPlayer(event.getDamager());
        if (killer != null) {
            awardSilvermiteKill(killer, true);
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!active) return;
        if (!activeMobs.remove(e.getEntity().getUniqueId())) return;
        spawnedAtMs.remove(e.getEntity().getUniqueId());

        boolean dropOrbs = plugin.getConfig().getBoolean("vanilla-xp.silvermite-kill.drop-orbs", false);
        if (dropOrbs) {
            e.setDroppedExp(1 + ThreadLocalRandom.current().nextInt(4));
        } else {
            e.setDroppedExp(0);
        }
        e.getDrops().clear();

        Player killer = e.getEntity().getKiller();
        if (killer == null) return;

        awardSilvermiteKill(killer, !dropOrbs);
    }

    /**
     * One logical silvermite kill — shared by stack peels and final entity death.
     *
     * @param awardVanillaXp when true, grant config vanilla XP (skip if death already dropped orbs)
     */
    private void awardSilvermiteKill(Player killer, boolean awardVanillaXp) {
        if (killer == null) return;

        if (awardVanillaXp) {
            int min = plugin.getConfig().getInt("vanilla-xp.silvermite-kill.min", 4);
            int max = plugin.getConfig().getInt("vanilla-xp.silvermite-kill.max", 8);
            if (max < min) {
                int swap = min;
                min = max;
                max = swap;
            }
            int amount = min >= max ? min : min + ThreadLocalRandom.current().nextInt(max - min + 1);
            int wisdom = CustomEnchantUtil.getLevel(killer.getItemInHand(), ApexEnchant.WISDOM);
            if (wisdom > 0) {
                amount += (int) Math.round(ApexEnchant.WISDOM.getValue(wisdom));
            }
            VanillaXpUtil.awardFlat(plugin, killer, amount);
        }

        // Profile / progression XP
        int profileXp = plugin.getConfig().getInt("progression-xp.silvermite-kill", 8);
        plugin.getPlayerDataManager().addProgressionXp(killer, profileXp);

        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.KILL_GRINDING_MOBS, 1);
            plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.KILL_SILVERMITES, 1);
        }

        if (plugin.getStatsManager() != null) {
            plugin.getStatsManager().addStat(killer.getUniqueId(), "silverfish_kills", 1);
        }

        // No Team Points on baseline kills — contest placements still award CP.
        // MobCoins: chance-gated (config mobcoins.per-mob.SILVERFISH).

        handleMobCoinReward(killer);
        grantGrindNetherStar(killer);
        handleSpecialDrops(killer);
        if (silverfishContest != null && silverfishContest.isActive() && isInSilvermiteRegion(killer.getLocation())) {
            silverfishContest.addKill(killer);
        }
    }

    private Player resolveDamagerPlayer(Entity damager) {
        if (damager instanceof Player) {
            return (Player) damager;
        }
        if (damager instanceof Projectile) {
            ProjectileSource shooter = ((Projectile) damager).getShooter();
            if (shooter instanceof Player) {
                return (Player) shooter;
            }
        }
        return null;
    }

    public boolean startSilverfishContest(int durationSeconds) {
        if (silverfishContest != null && silverfishContest.isActive()) return false;
        silverfishContest = new SilverfishContest(plugin, durationSeconds);
        silverfishContest.start();
        return true;
    }

    public void stopSilverfishContest() {
        if (silverfishContest != null) silverfishContest.stop();
    }

    public SilverfishContest getSilverfishContest() {
        return silverfishContest;
    }

    public boolean isSilverfishContestActive() {
        return silverfishContest != null && silverfishContest.isActive();
    }

    /** Seconds until the next scheduled contest, {@code 0} if live, or {@link Long#MAX_VALUE} if unscheduled. */
    public long getSecondsUntilNextSilverfishContest() {
        if (isSilverfishContestActive()) return 0L;
        if (silverfishScheduler == null) return Long.MAX_VALUE;
        long ms = silverfishScheduler.millisUntilNext();
        if (ms == Long.MAX_VALUE) return Long.MAX_VALUE;
        return Math.max(1L, (ms + 999L) / 1000L);
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent e) {
        // Keep entities alive across unloads; aggressive removal caused ghost-hit issues.
    }

    // =========================================================
    // REWARDS
    // =========================================================

    private void handleMobCoinReward(Player killer) {
        double chance = plugin.getConfig().getDouble("mobcoins.per-mob.SILVERFISH.chance-percent",
                plugin.getConfig().getDouble("silvermite.mobcoins.chance-percent", 15.0));
        if (chance <= 0.0) return;
        if (chance < 100.0 && ThreadLocalRandom.current().nextDouble(100.0) >= chance) {
            return;
        }

        int min = Math.max(0, plugin.getConfig().getInt("mobcoins.per-mob.SILVERFISH.min",
                plugin.getConfig().getInt("silvermite.mobcoins.amount-min", 1)));
        int max = Math.max(min, plugin.getConfig().getInt("mobcoins.per-mob.SILVERFISH.max",
                plugin.getConfig().getInt("silvermite.mobcoins.amount-max", 1)));
        if (min <= 0 && max <= 0) return;
        if (max <= 0) return;
        int base = min + ThreadLocalRandom.current().nextInt(max - min + 1);
        int before = plugin.getPlayerDataManager().getMobCoins(killer.getUniqueId());
        plugin.getMobCoinManager().addMobCoins(killer, base);
        int after = plugin.getPlayerDataManager().getMobCoins(killer.getUniqueId());
        int earned = Math.max(0, after - before);
        if (earned > 0) {
            TitleUtils.sendActionBar(killer, ChatColor.GOLD + "+" + earned + " MobCoins");
        }
    }

    /** Roll for a grind nether star drop (default 15% — kept under fishing $/hr). */
    private void grantGrindNetherStar(Player killer) {
        double dropChance = plugin.getConfig().getDouble("silvermite.nether-star-drop-chance-percent", 15.0);
        if (ThreadLocalRandom.current().nextDouble(100.0) >= dropChance) {
            return;
        }

        int dropAmount = 1;

        ItemStack weapon = killer.getItemInHand();
        boolean hasTitanBlade = plugin.getItemManager() != null
                && plugin.getItemManager().isTitanSynergyWeapon(weapon);

        double titanChance = hasTitanBlade ? 0.20D : 0.0D;
        if (hasTitanBlade
                && ThreadLocalRandom.current().nextDouble() < titanChance) {
            dropAmount = 2;
            killer.sendMessage(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "[TITAN] "
                    + ChatColor.GREEN + "Doubled nether star drop!");
        }

        killer.getInventory().addItem(createGrindNetherStarStack(dropAmount));
        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.COLLECT_NETHERSTARS, dropAmount);
        }
        if (dropAmount > 1) {
            notifyDrop(killer, ChatColor.GOLD + "Nether Star x2", Sound.ITEM_PICKUP);
        }
    }

    private void handleSpecialDrops(Player killer) {
        double roll = ThreadLocalRandom.current().nextDouble(100.0);

        if (roll < CHANCE_STRENGTH_3MIN) {
            killer.getInventory().addItem(plugin.getItemManager().createStrengthIPotion3Min());
            notifyDrop(killer, ChatColor.RED + "Strength I (3:00)", Sound.ITEM_PICKUP);
            return;
        }

        double c = 0.0;

        // Kill Key — 0.22%
        c += CHANCE_KEY_KILL;
        if (roll < c) {
            plugin.getCrateManager().giveKey(killer, "kill", 1);
            notifyDrop(killer, ChatColor.YELLOW + "Kill Key", Sound.CLICK);
            return;
        }

        // Golden apples — 2.00%
        c += CHANCE_GAPPLE;
        if (roll < c) {
            int amt = 2 + ThreadLocalRandom.current().nextInt(3);
            StackableItemUtil.giveToPlayer(killer, StackableItemUtil.createGoldenApple(amt));
            notifyDrop(killer, ChatColor.GOLD + "" + amt + "x Golden Apple", Sound.ITEM_PICKUP);
            return;
        }

        // Supply Signal — 0.25%
        c += CHANCE_SUPPLY_SIGNAL;
        if (roll < c) {
            killer.getInventory().addItem(plugin.getItemManager().getSupplySignal());
            notifyDrop(killer, ChatColor.YELLOW + "Supply Signal", Sound.ITEM_PICKUP);
            return;
        }

        // Web — 1.00%
        c += CHANCE_COMBAT_WEB;
        if (roll < c) {
            killer.getInventory().addItem(plugin.getItemManager().getCombatWeb(1));
            notifyDrop(killer, ChatColor.GRAY + "Web x1", Sound.ITEM_PICKUP);
            return;
        }

        // ~96.53% = no bonus drop
    }

    private void notifyDrop(Player p, String dropName, Sound sound) {
        TitleUtils.sendActionBar(p, ChatColor.GRAY + "You found " + ChatColor.YELLOW + dropName);
        p.playSound(p.getLocation(), sound, 1f, 1.2f);
    }

    // =========================================================
    // GRIND NETHER STAR (drop + sell — same meta so tokens are excluded)
    // =========================================================

    private ItemStack createGrindNetherStarStack(int amount) {
        ItemStack star = new ItemStack(Material.NETHER_STAR, amount);
        ItemMeta meta = star.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Nether Star");
        meta.setLore(Arrays.asList(
                ChatColor.GRAY + "You can sell this valuable star",
                ChatColor.GRAY + "at the " + ChatColor.YELLOW + "Star Merchant" + ChatColor.GRAY + "!"
        ));
        star.setItemMeta(meta);
        return star;
    }

    /**
     * Public factory for quest/mission rewards so all star sources share
     * the exact same meta as Silverfish grind stars.
     */
    public ItemStack createGrindNetherStarReward(int amount) {
        return createGrindNetherStarStack(Math.max(1, amount));
    }

    public boolean isGrindNetherStar(ItemStack item) {
        if (item == null || item.getType() != Material.NETHER_STAR || !item.hasItemMeta()) return false;
        ItemMeta a = item.getItemMeta();
        ItemMeta b = grindNetherStarProbe.getItemMeta();
        if (!a.hasDisplayName() || !a.hasLore()) return false;
        if (!a.getDisplayName().equals(b.getDisplayName())) return false;
        return loreStartsWith(a.getLore(), b.getLore());
    }

    /**
     * Sells grind Nether Stars plus leftover heads and grind emeralds.
     * Stars use {@code economy.nether-star-sell-price}; Titan +10% applies to stars only.
     */
    public void sellGrindingNetherStars(Player player) {
        if (plugin.getEconomyManager() == null) {
            player.sendMessage(ChatUtil.color("&6&lSTAR MERCHANT &8» &cEconomy is unavailable right now."));
            return;
        }

        double starPrice = plugin.getConfig().getDouble("economy.nether-star-sell-price", 50.0);
        double emeraldPrice = plugin.getConfig().getDouble("economy.emerald-sell-price", 50.0);

        int starsSold = 0;
        int emeraldsSold = 0;
        int headsSold = 0;
        double starTotal = 0;
        double leftoverTotal = 0;
        ItemStack[] contents = player.getInventory().getContents();

        for (int i = 0; i < contents.length; i++) {
            ItemStack slot = contents[i];
            if (slot == null) continue;

            if (starPrice > 0 && isGrindNetherStar(slot)) {
                int amt = slot.getAmount();
                starsSold += amt;
                starTotal += starPrice * amt;
                player.getInventory().setItem(i, null);
                continue;
            }
            if (emeraldPrice > 0 && isGrindEmerald(slot)) {
                int amt = slot.getAmount();
                emeraldsSold += amt;
                leftoverTotal += emeraldPrice * amt;
                player.getInventory().setItem(i, null);
                continue;
            }
            if (plugin.getItemManager() != null && plugin.getItemManager().isSellablePlayerHead(slot)) {
                double each = plugin.getItemManager().getHeadSellPrice(slot);
                if (each <= 0.0D) continue;
                int amt = Math.max(1, slot.getAmount());
                headsSold += amt;
                leftoverTotal += each * amt;
                player.getInventory().setItem(i, null);
            }
        }

        if (starsSold == 0 && emeraldsSold == 0 && headsSold == 0) {
            player.sendMessage(ChatUtil.color(
                    "&6&lSTAR MERCHANT &8» &cNothing to sell. &7Grind stars, leftover heads, and emeralds."));
            return;
        }

        SetBonus activeSet = plugin.getSetBonusManager() != null
                ? plugin.getSetBonusManager().getActiveSet(player) : null;
        boolean hasTitanSet = activeSet == SetBonus.ARMANDO && starsSold > 0;
        if (hasTitanSet) {
            starTotal *= 1.10D; // Titan full set: +10% nether star sell payout.
        }

        double total = starTotal + leftoverTotal;
        plugin.getEconomyManager().deposit(player, total);
        String money = String.format("%,.2f", total);
        player.sendMessage("");
        player.sendMessage(ChatUtil.color("  &6&lSTAR MERCHANT &8— &eSold"));
        player.sendMessage(ChatUtil.color("  &7You traded "
                + sellSummary(starsSold, emeraldsSold, headsSold)
                + " for &a$" + money + "&7."));
        if (hasTitanSet) {
            player.sendMessage(ChatUtil.color("  &8· &5Titan Set Bonus: &7+10% star payout applied."));
        }
        player.sendMessage(ChatUtil.color("  &8· &7Funds were added to your balance."));
        player.sendMessage("");
        player.updateInventory();

        if (plugin.getCommandLogManager() != null) {
            plugin.getCommandLogManager().appendSynthetic(player,
                    "starmerchant sell " + starsSold + "x stars "
                            + emeraldsSold + "x emeralds "
                            + headsSold + "x heads -> $" + money);
        }
    }

    private static String sellSummary(int stars, int emeralds, int heads) {
        StringBuilder sb = new StringBuilder();
        if (stars > 0) {
            sb.append("&6").append(stars).append(" &7star").append(stars == 1 ? "" : "s");
        }
        if (emeralds > 0) {
            if (sb.length() > 0) sb.append("&7, ");
            sb.append("&a").append(emeralds).append(" &7emerald").append(emeralds == 1 ? "" : "s");
        }
        if (heads > 0) {
            if (sb.length() > 0) sb.append("&7, ");
            sb.append("&e").append(heads).append(" &7head").append(heads == 1 ? "" : "s");
        }
        return sb.toString();
    }

    // =========================================================
    // GRIND EMERALD (supply cache filler + sell)
    // =========================================================

    public ItemStack createGrindEmeraldStack(int amount) {
        ItemStack emerald = new ItemStack(Material.EMERALD, Math.max(1, amount));
        ItemMeta meta = emerald.getItemMeta();
        meta.setDisplayName(ChatColor.GREEN + "" + ChatColor.BOLD + "Emerald");
        meta.setLore(Arrays.asList(
                ChatColor.GRAY + "Sell this at the",
                ChatColor.GREEN + "Emerald Merchant" + ChatColor.GRAY + " for cash!"
        ));
        emerald.setItemMeta(meta);
        return emerald;
    }

    public ItemStack createGrindEmeraldReward(int amount) {
        return createGrindEmeraldStack(Math.max(1, amount));
    }

    public boolean isGrindEmerald(ItemStack item) {
        if (item == null || item.getType() != Material.EMERALD || !item.hasItemMeta()) return false;
        ItemMeta a = item.getItemMeta();
        ItemMeta b = grindEmeraldProbe.getItemMeta();
        if (!a.hasDisplayName() || !a.hasLore()) return false;
        if (!a.getDisplayName().equals(b.getDisplayName())) return false;
        return loreStartsWith(a.getLore(), b.getLore());
    }

    /** Allows extra trailing lore (e.g. supply-cache tag) while keeping sell identity strict. */
    private static boolean loreStartsWith(List<String> actual, List<String> required) {
        if (actual == null || required == null || actual.size() < required.size()) return false;
        for (int i = 0; i < required.size(); i++) {
            if (!actual.get(i).equals(required.get(i))) return false;
        }
        return true;
    }

    /**
     * Sells grind emeralds for {@code economy.emerald-sell-price} each.
     */
    public void sellGrindingEmeralds(Player player) {
        double priceEach = plugin.getConfig().getDouble("economy.emerald-sell-price", 50.0);
        if (priceEach <= 0) {
            player.sendMessage(ChatUtil.color("&a&lEMERALD MERCHANT &8» &cEmerald sales are turned off right now."));
            return;
        }

        int sold = 0;
        double total = 0;
        ItemStack[] contents = player.getInventory().getContents();

        for (int i = 0; i < contents.length; i++) {
            ItemStack slot = contents[i];
            if (!isGrindEmerald(slot)) continue;
            int amt = slot.getAmount();
            sold += amt;
            total += priceEach * amt;
            player.getInventory().setItem(i, null);
        }

        if (sold == 0) {
            player.sendMessage(ChatUtil.color(
                    "&a&lEMERALD MERCHANT &8» &cYou have no emeralds"));
            return;
        }

        plugin.getEconomyManager().deposit(player, total);
        String money = String.format("%,.2f", total);
        player.sendMessage("");
        player.sendMessage(ChatUtil.color("  &a&lEMERALD MERCHANT &8— &eEmeralds sold"));
        player.sendMessage(ChatUtil.color("  &7You traded &a" + sold + " &7grind emerald(s) for &a$" + money + "&7."));
        player.sendMessage(ChatUtil.color("  &8· &7Funds were added to your balance."));
        player.sendMessage("");
        player.updateInventory();

        if (plugin.getCommandLogManager() != null) {
            plugin.getCommandLogManager().appendSynthetic(player,
                    "emeraldmerchant sell " + sold + "x emeralds -> $" + money);
        }
    }
}
