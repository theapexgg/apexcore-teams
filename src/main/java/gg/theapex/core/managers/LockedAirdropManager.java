package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldedit.BlockVector;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.gui.LockedAirdropLootAdminGUI;
import gg.theapex.core.util.ContestDailyScheduler;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.util.SupplyDropLoot;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * LOCKED DROP — rare sealed crate on a real-world clock (not Minecraft day ticks).
 * Announced with coords, crashes into the warzone as an ender chest, stays sealed
 * briefly, then the first click explodes loot at the site (no inventory open).
 */
public class LockedAirdropManager implements Listener {

    private static final String HOLO_ID = "locked_airdrop";
    private static final int HOLO_STATUS_LINE = 2;
    /** DecentHolograms anchor above the ender chest (a bit higher than envoy caches). */
    private static final double HOLO_Y_OFFSET = 2.85;
    private static final String DROP_PREFIX = "&5&lDROP &8» ";

    private final ApexCore plugin;
    private final Random random = new Random();
    private final List<BukkitTask> liveTasks = new ArrayList<BukkitTask>();
    private final LockedAirdropLootTable lootTable;
    private ContestDailyScheduler dailyScheduler;

    // Live drop state (one airdrop at a time)
    private Location chestLocation;
    private FallingBlock fallingChest;
    private List<ItemStack> storedLoot = new ArrayList<ItemStack>();
    private boolean locked = false;
    private int lockSecondsLeft = 0;
    private boolean dropInProgress = false;

    public LockedAirdropManager(ApexCore plugin) {
        this.plugin = plugin;
        this.lootTable = new LockedAirdropLootTable(plugin);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getPluginManager().registerEvents(
                new LockedAirdropLootAdminGUI(plugin), plugin);
        migrateScheduleKeys();
        if (isEnabled()) scheduleDrops();
    }

    public LockedAirdropLootTable getLootTable() {
        return lootTable;
    }

    public void reloadLoot() {
        plugin.reloadConfig();
        migrateScheduleKeys();
        lootTable.load();
        if (isEnabled()) {
            scheduleDrops();
        } else if (dailyScheduler != null) {
            dailyScheduler.stop();
        }
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("locked-airdrop.enabled", true);
    }

    public boolean isActive() {
        return dropInProgress;
    }

    /** Seconds until the next scheduled drop, {@code 0} if live, or {@link Long#MAX_VALUE} if unscheduled. */
    public long getSecondsUntilNextDrop() {
        if (dropInProgress) return 0L;
        if (!isEnabled() || dailyScheduler == null) return Long.MAX_VALUE;
        long ms = dailyScheduler.millisUntilNext();
        if (ms == Long.MAX_VALUE) return Long.MAX_VALUE;
        return Math.max(1L, (ms + 999L) / 1000L);
    }

    /** True when this block is the live locked airdrop ender chest. */
    public boolean isAirdropBlock(Block block) {
        if (block == null || chestLocation == null) return false;
        return sameBlock(block.getLocation(), chestLocation);
    }

    public void shutdown() {
        if (dailyScheduler != null) dailyScheduler.stop();
        despawn(false);
    }

    /** Admin force-clear of the live drop (block + hologram + tasks). */
    public void forceStop() {
        despawn(true);
    }

    // ─── Scheduling (real-world HH:mm, same timezone as contests) ────────────

    private void migrateScheduleKeys() {
        boolean changed = false;
        List<String> times = plugin.getConfig().getStringList("locked-airdrop.times");
        if (times.isEmpty()) {
            times = plugin.getConfig().getStringList("locked-airdrop.schedule");
            if (!times.isEmpty()) {
                plugin.getConfig().set("locked-airdrop.times", times);
                plugin.getConfig().set("locked-airdrop.schedule", null);
                changed = true;
            } else if (plugin.getConfig().isSet("locked-airdrop.interval-seconds")) {
                times = new ArrayList<String>();
                times.add("20:15");
                times.add("22:45");
                plugin.getConfig().set("locked-airdrop.times", times);
                changed = true;
            }
        }
        if (!plugin.getConfig().isSet("locked-airdrop.warn-seconds")
                && plugin.getConfig().isSet("locked-airdrop.announce-seconds")) {
            plugin.getConfig().set("locked-airdrop.warn-seconds",
                    plugin.getConfig().getInt("locked-airdrop.announce-seconds", 90));
            changed = true;
        }
        if (changed) plugin.saveConfig();
    }

    private void scheduleDrops() {
        if (dailyScheduler != null) dailyScheduler.stop();
        java.time.ZoneId zone = ContestDailyScheduler.parseZone(getTimezone());
        dailyScheduler = new ContestDailyScheduler(plugin, zone,
                ContestDailyScheduler.parseTimes(getTimes()),
                new ContestDailyScheduler.SlotAction() {
                    @Override
                    public boolean run() {
                        if (dropInProgress || !isEnabled()) return true;
                        if (!OnlinePopulation.allow(plugin, "AIRDROP")) return false;
                        beginDropSequence(true);
                        return true;
                    }
                });
        dailyScheduler.start();
    }

    public String getTimezone() {
        return plugin.getConfig().getString("locked-airdrop.timezone", "Europe/Berlin");
    }

    public List<String> getTimes() {
        List<String> times = new ArrayList<String>(plugin.getConfig().getStringList("locked-airdrop.times"));
        if (times.isEmpty()) {
            times.addAll(plugin.getConfig().getStringList("locked-airdrop.schedule"));
        }
        Collections.sort(times);
        return times;
    }

    public boolean addTime(String raw) {
        String time = normalizeTime(raw);
        if (time == null) return false;
        List<String> times = getTimes();
        if (times.contains(time)) return false;
        times.add(time);
        persistTimes(times);
        return true;
    }

    public boolean removeTime(String raw) {
        String time = normalizeTime(raw);
        if (time == null) return false;
        List<String> times = getTimes();
        if (!times.remove(time)) return false;
        persistTimes(times);
        return true;
    }

    private void persistTimes(List<String> times) {
        Collections.sort(times);
        plugin.getConfig().set("locked-airdrop.times", times);
        plugin.saveConfig();
        if (isEnabled()) scheduleDrops();
    }

    public static String normalizeTime(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        if (!t.matches("\\d{1,2}:\\d{2}")) return null;
        String[] parts = t.split(":");
        int hour;
        int min;
        try {
            hour = Integer.parseInt(parts[0]);
            min = Integer.parseInt(parts[1]);
        } catch (NumberFormatException ex) {
            return null;
        }
        if (hour < 0 || hour > 23 || min < 0 || min > 59) return null;
        return String.format(Locale.US, "%02d:%02d", hour, min);
    }

    public int getWarnSeconds() {
        int warn = plugin.getConfig().getInt("locked-airdrop.warn-seconds", -1);
        if (warn < 0) {
            warn = plugin.getConfig().getInt("locked-airdrop.announce-seconds", 90);
        }
        return Math.max(5, warn);
    }

    public void setWarnSeconds(int seconds) {
        plugin.getConfig().set("locked-airdrop.warn-seconds", Math.max(5, Math.min(600, seconds)));
        plugin.saveConfig();
    }

    public int getLockSeconds() {
        return lockSeconds();
    }

    public void setLockSeconds(int seconds) {
        plugin.getConfig().set("locked-airdrop.lock-seconds", Math.max(5, Math.min(600, seconds)));
        plugin.saveConfig();
    }

    public int getDespawnSeconds() {
        return Math.max(60, plugin.getConfig().getInt("locked-airdrop.despawn-seconds", 600));
    }

    public String formatNextDrop() {
        if (isActive()) return "live now";
        long sec = getSecondsUntilNextDrop();
        if (sec == Long.MAX_VALUE) return "not scheduled";
        if (sec > Integer.MAX_VALUE) return "not scheduled";
        return formatSeconds((int) sec);
    }

    /** Admin force — skips straight to the warning phase. */
    public void forceStart() {
        beginDropSequence(true);
    }

    public void beginDropSequence() {
        beginDropSequence(false);
    }

    private void beginDropSequence(boolean forced) {
        if (dropInProgress || !isEnabled()) return;
        if (!forced && !OnlinePopulation.allow(plugin, "AIRDROP")) return;

        final Location target = pickLandingSpot();
        if (target == null) {
            plugin.getLogger().warning("[AIRDROP] No landing spot found — drop skipped.");
            return;
        }
        dropInProgress = true;

        int warnSeconds = getWarnSeconds();
        String coords = target.getBlockX() + ", " + target.getBlockZ();

        ApexTheme.announceLockedDropInbound(
                coords,
                formatSeconds(warnSeconds),
                inboundHover());
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.55f, 0.45f);
        }

        liveTasks.add(new BukkitRunnable() {
            @Override
            public void run() {
                dropChest(target);
            }
        }.runTaskLater(plugin, warnSeconds * 20L));
    }

    // ─── Landing spot (envoy region scan, one random pick) ──────────────────

    private Location pickLandingSpot() {
        try {
            World world = Bukkit.getWorlds().get(0);
            String regionName = plugin.getSupplyCacheManager() != null
                    ? plugin.getSupplyCacheManager().getEnvoySettings().getRegion() : "arena_envoy";
            RegionManager rm = WGBukkit.getRegionManager(world);
            if (rm == null) return null;
            ProtectedRegion region = rm.getRegion(regionName);
            if (region == null) return null;

            BlockVector min = region.getMinimumPoint();
            BlockVector max = region.getMaximumPoint();
            List<Location> candidates = new ArrayList<Location>();
            for (int x = min.getBlockX(); x <= max.getBlockX(); x += 3) {
                for (int z = min.getBlockZ(); z <= max.getBlockZ(); z += 3) {
                    for (int y = max.getBlockY(); y >= Math.max(1, min.getBlockY()); y--) {
                        Block candidate = world.getBlockAt(x, y, z);
                        Block below = world.getBlockAt(x, y - 1, z);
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
            if (candidates.isEmpty()) return null;
            Collections.shuffle(candidates, random);
            return candidates.get(0);
        } catch (Exception ex) {
            plugin.getLogger().warning("[AIRDROP] Landing scan failed: " + ex.getMessage());
            return null;
        }
    }

    // ─── Drop + landing ──────────────────────────────────────────────────────

    private void dropChest(final Location target) {
        Location spawnAt = target.clone().add(0.5, 60.0, 0.5);
        fallingChest = target.getWorld().spawnFallingBlock(spawnAt, Material.ENDER_CHEST, (byte) 0);
        fallingChest.setDropItem(false);
        fallingChest.setHurtEntities(false);

        liveTasks.add(new BukkitRunnable() {
            @Override
            public void run() {
                if (fallingChest == null) {
                    cancel();
                    return;
                }
                if (fallingChest.isDead()) {
                    fallingChest = null;
                    landChest(target);
                    cancel();
                    return;
                }
                Location trail = fallingChest.getLocation();
                fallingChest.getWorld().spigot().playEffect(trail,
                        Effect.PORTAL, 0, 0, 0.35f, 0.35f, 0.35f, 0.08f, 18, 48);
                fallingChest.getWorld().spigot().playEffect(trail,
                        Effect.WITCH_MAGIC, 0, 0, 0.25f, 0.25f, 0.25f, 0.04f, 10, 48);
                fallingChest.getWorld().spigot().playEffect(trail,
                        Effect.FLAME, 0, 0, 0.12f, 0.12f, 0.12f, 0.02f, 6, 48);
            }
        }.runTaskTimer(plugin, 2L, 2L));
    }

    @EventHandler
    public void onAirdropLand(EntityChangeBlockEvent e) {
        if (fallingChest == null || !(e.getEntity() instanceof FallingBlock)) return;
        if (!e.getEntity().equals(fallingChest)) return;

        e.setCancelled(true);
        FallingBlock fb = fallingChest;
        fallingChest = null;
        fb.remove();
        landChest(e.getBlock().getLocation());
    }

    private void landChest(Location loc) {
        if (chestLocation != null) return; // already landed via poller/event race

        Block block = loc.getBlock();
        block.setType(Material.ENDER_CHEST);
        chestLocation = loc.getBlock().getLocation();
        locked = true;
        lockSecondsLeft = lockSeconds();
        storedLoot = buildLoot();

        loc.getWorld().strikeLightningEffect(loc);
        loc.getWorld().playSound(loc, Sound.EXPLODE, 1.0f, 0.6f);
        loc.getWorld().playSound(loc, Sound.ENDERMAN_TELEPORT, 1.0f, 0.5f);

        spawnHologram(loc);
        startLockTicker();
        startSiteParticles();
    }

    private String currentLootName() {
        return "Locked Drop";
    }

    private List<ItemStack> buildLoot() {
        if (lootTable.hasEntries()) {
            return lootTable.rollLoot();
        }
        // Empty editor table → envoy jackpot-rarity fallback (same as before).
        Inventory inv = Bukkit.createInventory(null, 27);
        SupplyDropLoot.fillEnvoyChest(plugin, inv, random, 8, SupplyDropLoot.Rarity.LEGENDARY);
        List<ItemStack> loot = new ArrayList<ItemStack>();
        for (ItemStack item : inv.getContents()) {
            if (item != null && item.getType() != Material.AIR) loot.add(item.clone());
        }
        return loot;
    }

    private void spawnHologram(Location loc) {
        try {
            DHAPI.removeHologram(HOLO_ID);
        } catch (Exception ignored) {
        }
        try {
            DHAPI.createHologram(HOLO_ID, loc.clone().add(0.5, HOLO_Y_OFFSET, 0.5));
            Hologram holo = Hologram.getCachedHologram(HOLO_ID);
            if (holo == null) return;
            DHAPI.addHologramLine(holo, new ItemStack(Material.ENDER_CHEST));
            DHAPI.addHologramLine(holo, ChatUtil.color("&5&l" + currentLootName()));
            DHAPI.addHologramLine(holo, ChatUtil.color("&cUnlocks in " + formatSeconds(lockSecondsLeft)));
            DHAPI.addHologramLine(holo, ChatUtil.color("&7One crate. First click."));
        } catch (Exception ex) {
            plugin.getLogger().warning("[AIRDROP] Hologram failed: " + ex.getMessage());
        }
    }

    private void startLockTicker() {
        liveTasks.add(new BukkitRunnable() {
            @Override
            public void run() {
                if (chestLocation == null) {
                    cancel();
                    return;
                }
                if (!locked) {
                    cancel();
                    return;
                }
                lockSecondsLeft--;

                if (lockSecondsLeft <= 0) {
                    unlock();
                    cancel();
                    return;
                }

                updateStatusLine("&cUnlocks in " + formatSeconds(lockSecondsLeft));
            }
        }.runTaskTimer(plugin, 20L, 20L));
    }

    private void unlock() {
        if (chestLocation == null) return;
        locked = false;
        updateStatusLine("&a&lUNSEALED — first click");

        Location loc = chestLocation;
        loc.getWorld().playSound(loc, Sound.ZOMBIE_UNFECT, 1.0f, 0.8f);
        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.8, 0.5),
                Effect.EXPLOSION_LARGE, 0, 0, 0.4f, 0.4f, 0.4f, 0.05f, 6, 48);
        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.5, 0.5),
                Effect.PORTAL, 0, 0, 0.5f, 0.6f, 0.5f, 0.2f, 40, 48);
        ApexTheme.announceLockedDropUnsealed(loc.getBlockX() + ", " + loc.getBlockZ());
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ANVIL_LAND, 0.7f, 1.6f);
        }

        int despawnSeconds = Math.max(60, plugin.getConfig().getInt("locked-airdrop.despawn-seconds", 600));
        liveTasks.add(new BukkitRunnable() {
            @Override
            public void run() {
                if (chestLocation != null && !locked) {
                    ApexTheme.announceLockedDropFaded();
                    despawn(true);
                }
            }
        }.runTaskLater(plugin, despawnSeconds * 20L));
    }

    private void updateStatusLine(String text) {
        try {
            Hologram holo = Hologram.getCachedHologram(HOLO_ID);
            if (holo != null) {
                DHAPI.setHologramLine(holo, HOLO_STATUS_LINE, ChatUtil.color(text));
            }
        } catch (Exception ignored) {
        }
    }

    private void startSiteParticles() {
        liveTasks.add(new BukkitRunnable() {
            double angle = 0;
            int tick = 0;

            @Override
            public void run() {
                if (chestLocation == null
                        || chestLocation.getBlock().getType() != Material.ENDER_CHEST) {
                    cancel();
                    return;
                }
                Location center = chestLocation.clone().add(0.5, 0.55, 0.5);
                World world = center.getWorld();

                // Outer portal aura ring + inner sparkle while sealed.
                for (int i = 0; i < 4; i++) {
                    double a = angle + i * (Math.PI / 2.0);
                    double radius = locked ? 1.35 : 1.05;
                    Location ring = center.clone().add(
                            Math.cos(a) * radius, 0.15 + 0.08 * Math.sin(angle * 2), Math.sin(a) * radius);
                    world.spigot().playEffect(ring, Effect.PORTAL, 0, 0, 0f, 0f, 0f, 0.02f, 3, 48);
                    world.spigot().playEffect(ring, Effect.WITCH_MAGIC, 0, 0, 0f, 0f, 0f, 0.01f, 1, 48);
                }
                // Rising ender column so it reads from across the warzone.
                if (tick % 3 == 0) {
                    Location column = center.clone().add(0, 0.9, 0);
                    world.spigot().playEffect(column, Effect.PORTAL, 0, 0, 0.2f, 1.1f, 0.2f, 0.15f, 18, 64);
                    world.spigot().playEffect(column, Effect.FLYING_GLYPH, 0, 0, 0.25f, 0.9f, 0.25f, 0.4f, 8, 64);
                }
                if (locked) {
                    world.playEffect(center.clone().add(0, 0.7, 0), Effect.ENDER_SIGNAL, 0);
                } else {
                    // Unlocked cue: brighter portal swirl — no green villager sparkles.
                    world.spigot().playEffect(center.clone().add(0, 0.55, 0),
                            Effect.PORTAL, 0, 0, 0.4f, 0.5f, 0.4f, 0.12f, 12, 48);
                    world.spigot().playEffect(center.clone().add(0, 0.4, 0),
                            Effect.WITCH_MAGIC, 0, 0, 0.25f, 0.35f, 0.25f, 0.03f, 4, 32);
                }
                angle += Math.PI / 9;
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 2L));
    }

    // ─── Claim / protection ──────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        if (chestLocation == null || e.getClickedBlock() == null) return;
        if (e.getAction() != Action.LEFT_CLICK_BLOCK && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!sameBlock(e.getClickedBlock().getLocation(), chestLocation)) return;

        e.setCancelled(true);
        Player p = e.getPlayer();
        if (locked) {
            p.sendMessage(ChatUtil.color(DROP_PREFIX + "&cStill sealed &8— &f"
                    + formatSeconds(lockSecondsLeft) + " &7left. Hold the site."));
            p.playSound(p.getLocation(), Sound.ANVIL_LAND, 0.6f, 0.5f);
            p.updateInventory();
            return;
        }
        claim(p);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (chestLocation == null) return;
        if (!sameBlock(e.getBlock().getLocation(), chestLocation)) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(ChatUtil.color(DROP_PREFIX + "&cClick it once unsealed."));
    }

    private void claim(Player player) {
        Location loc = chestLocation;
        if (loc == null || loc.getBlock().getType() != Material.ENDER_CHEST) return;

        List<ItemStack> loot = new ArrayList<ItemStack>(storedLoot);
        storedLoot.clear();
        loc.getBlock().setType(Material.AIR);
        despawn(false);

        if (plugin.getCrateManager() != null) {
            loot = plugin.getCrateManager().separatePhysicalKeysFromLoot(player, loot);
        }
        for (ItemStack item : loot) {
            loc.getWorld().dropItemNaturally(loc.clone().add(0.5, 0.5, 0.5), item);
        }

        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.5, 0.5),
                Effect.EXPLOSION_HUGE, 0, 0, 0, 0, 0, 0.1f, 1, 48);
        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.6, 0.5),
                Effect.PORTAL, 0, 0, 0.6f, 0.7f, 0.6f, 0.3f, 50, 64);
        loc.getWorld().playSound(loc, Sound.EXPLODE, 1.0f, 1.0f);
        loc.getWorld().playSound(loc, Sound.ENDERMAN_TELEPORT, 1.0f, 1.2f);
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.4f);

        int points = claimClanPoints();
        int tokens = 0;
        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(player) : null;
        if (clan != null) {
            if (points > 0) {
                plugin.getClanManager().modifyCompetitivePoints(clan, points, true,
                        "locked-airdrop", player.getName(), "claimed the locked drop");
            }
            if (plugin.getTeamTokenManager() != null) {
                tokens = plugin.getTeamTokenManager().awardFromConfig(
                        clan, "locked-airdrop", player.getName(), "claimed the locked drop");
            }
        }

        String teamLine = formatClaimTeamLine(clan, points, tokens);
        String hover = teamLine.isEmpty() ? null : teamLine;
        ApexTheme.announceLockedDropClaimed(player.getName(), hover);
    }

    private void despawn(boolean clearBlock) {
        if (clearBlock && chestLocation != null
                && chestLocation.getBlock().getType() == Material.ENDER_CHEST) {
            chestLocation.getBlock().setType(Material.AIR);
        }
        if (fallingChest != null && !fallingChest.isDead()) {
            fallingChest.remove();
        }
        fallingChest = null;
        chestLocation = null;
        storedLoot.clear();
        locked = false;
        lockSecondsLeft = 0;
        dropInProgress = false;
        cancelTasks(liveTasks);
        try {
            DHAPI.removeHologram(HOLO_ID);
        } catch (Exception ignored) {
        }
    }

    private void cancelTasks(List<BukkitTask> tasks) {
        for (BukkitTask t : new ArrayList<BukkitTask>(tasks)) {
            try {
                t.cancel();
            } catch (Exception ignored) {
            }
        }
        tasks.clear();
    }

    private int lockSeconds() {
        return Math.max(5, plugin.getConfig().getInt("locked-airdrop.lock-seconds", 45));
    }

    private int claimClanPoints() {
        return Math.max(0, plugin.getConfig().getInt("locked-airdrop.unlock-clan-points", 75));
    }

    private int claimTokenPreview() {
        if (plugin.getTeamTokenManager() == null) return 0;
        return plugin.getTeamTokenManager().getConfiguredTokens("locked-airdrop");
    }

    private String inboundHover() {
        StringBuilder hover = new StringBuilder();
        hover.append("&5&l").append(currentLootName()).append("\n\n");
        hover.append("&7One sealed crate. One claim.\n");
        hover.append("&7Hold the crash site &8— &7first click after the seal takes the loot.\n");
        hover.append("&7Sealed &f").append(formatSeconds(lockSeconds())).append(" &7after landing.\n");
        int points = claimClanPoints();
        int tokens = claimTokenPreview();
        if (points > 0 || tokens > 0) {
            hover.append("\n&7Claimer's team\n");
            if (points > 0) {
                hover.append("&8- &6+").append(points).append(" Team Points\n");
            }
            if (tokens > 0) {
                hover.append("&8- &b+").append(tokens).append(" Tokens\n");
            }
        }
        return hover.toString();
    }

    private static String formatClaimTeamLine(Clan clan, int points, int tokens) {
        if (clan == null || (points <= 0 && tokens <= 0)) return "";
        StringBuilder line = new StringBuilder("&7");
        if (points > 0) {
            line.append("&6+").append(points).append(" Team Points");
        }
        if (points > 0 && tokens > 0) {
            line.append(" &8· ");
        }
        if (tokens > 0) {
            line.append("&b+").append(tokens).append(" Tokens");
        }
        line.append(" &7for &f").append(clan.getName());
        return line.toString();
    }

    private static boolean sameBlock(Location a, Location b) {
        if (a == null || b == null) return false;
        if (a.getWorld() == null || b.getWorld() == null) return false;
        if (!a.getWorld().equals(b.getWorld())) return false;
        return a.getBlockX() == b.getBlockX()
                && a.getBlockY() == b.getBlockY()
                && a.getBlockZ() == b.getBlockZ();
    }

    private String formatSeconds(int seconds) {
        if (seconds >= 60) {
            int m = seconds / 60;
            int s = seconds % 60;
            return s == 0 ? m + "m" : m + "m " + s + "s";
        }
        return seconds + "s";
    }
}
