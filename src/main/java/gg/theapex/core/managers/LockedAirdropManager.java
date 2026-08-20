package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldedit.BlockVector;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.util.SupplyDropLoot;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * LOCKED AIRDROP — announced with exact coords 90 seconds ahead, crashes into
 * the warzone, then stays sealed for 5 minutes while everyone brawls over the
 * crash site. First punch after the lock opens wins the lot (+ team points).
 *
 * <p>Reuses the envoy toolbox: same WorldGuard region scan for a landing spot,
 * same falling-chest drop, DecentHolograms with a live countdown line, and the
 * envoy loot table at forced LEGENDARY rarity with extra rolls.
 */
public class LockedAirdropManager implements Listener {

    private static final String HOLO_ID = "locked_airdrop";
    private static final int HOLO_STATUS_LINE = 2;

    private final ApexCore plugin;
    private final Random random = new Random();
    private final List<BukkitTask> scheduledTasks = new ArrayList<BukkitTask>();
    private final List<BukkitTask> liveTasks = new ArrayList<BukkitTask>();

    // Live drop state (one airdrop at a time)
    private Location chestLocation;
    private FallingBlock fallingChest;
    private boolean locked = false;
    private int lockSecondsLeft = 0;
    private boolean dropInProgress = false;

    public LockedAirdropManager(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        if (isEnabled()) scheduleDrops();
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("locked-airdrop.enabled", true);
    }

    public boolean isActive() {
        return dropInProgress;
    }

    public void shutdown() {
        cancelTasks(scheduledTasks);
        despawn(false);
    }

    // ─── Scheduling (same world-clock times as envoy) ────────────────────────

    private void scheduleDrops() {
        for (final String timeStr : plugin.getConfig().getStringList("locked-airdrop.times")) {
            try {
                long targetTicks = plugin.timeStringToTicks(timeStr);
                long delay = plugin.getTicksUntilTime(targetTicks);
                scheduledTasks.add(new BukkitRunnable() {
                    @Override
                    public void run() {
                        beginDropSequence();
                    }
                }.runTaskTimer(plugin, delay, 24000L));
            } catch (Exception ex) {
                plugin.getLogger().warning("[AIRDROP] Bad time '" + timeStr + "': " + ex.getMessage());
            }
        }
    }

    /** Admin force — skips straight to the warning phase. */
    public void forceStart() {
        beginDropSequence();
    }

    public void beginDropSequence() {
        if (dropInProgress || !isEnabled()) return;

        final Location target = pickLandingSpot();
        if (target == null) {
            plugin.getLogger().warning("[AIRDROP] No landing spot found — drop skipped.");
            return;
        }
        dropInProgress = true;

        int warnSeconds = Math.max(5, plugin.getConfig().getInt("locked-airdrop.warn-seconds", 90));
        int lockMinutes = Math.max(1, lockSeconds() / 60);

        ApexTheme.announce("&5&lLOCKED AIRDROP",
                "&7Crashing at &f" + target.getBlockX() + ", " + target.getBlockZ()
                        + " &7in &c" + formatSeconds(warnSeconds) + "&7.",
                "&7Sealed for &f" + lockMinutes + " minutes &7after landing.",
                "&8Hold the crash site — first punch after the lock wins it all.");
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.7f, 0.6f);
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
        fallingChest = target.getWorld().spawnFallingBlock(spawnAt, Material.CHEST, (byte) 0);
        fallingChest.setDropItem(false);
        fallingChest.setHurtEntities(false);

        Bukkit.broadcastMessage(ChatUtil.color("&5&lAIRDROP &8» &7Inbound at &f"
                + target.getBlockX() + ", " + target.getBlockZ() + "&7!"));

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
                fallingChest.getWorld().spigot().playEffect(fallingChest.getLocation(),
                        Effect.WITCH_MAGIC, 0, 0, 0.3f, 0.3f, 0.3f, 0.05f, 15, 48);
                fallingChest.getWorld().spigot().playEffect(fallingChest.getLocation(),
                        Effect.FLAME, 0, 0, 0.15f, 0.15f, 0.15f, 0.02f, 8, 48);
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
        block.setType(Material.CHEST);
        chestLocation = loc.clone();
        locked = true;
        lockSecondsLeft = lockSeconds();

        Chest chest = (Chest) block.getState();
        chest.getInventory().clear();
        // Envoy loot at forced LEGENDARY, well above normal cache roll counts.
        SupplyDropLoot.fillEnvoyChest(plugin, chest.getInventory(), random, 8, SupplyDropLoot.Rarity.LEGENDARY);
        chest.update(true);

        loc.getWorld().strikeLightningEffect(loc);
        loc.getWorld().playSound(loc, Sound.EXPLODE, 1.0f, 0.6f);
        Bukkit.broadcastMessage(ChatUtil.color("&5&lAIRDROP &8» &7Down at &f"
                + loc.getBlockX() + ", " + loc.getBlockZ() + " &8— &csealed for "
                + (lockSeconds() / 60) + " minutes&7."));

        spawnHologram(loc);
        startLockTicker();
        startSiteParticles();
    }

    private void spawnHologram(Location loc) {
        try {
            DHAPI.removeHologram(HOLO_ID);
        } catch (Exception ignored) {
        }
        try {
            DHAPI.createHologram(HOLO_ID, loc.clone().add(0.5, 2.2, 0.5));
            Hologram holo = Hologram.getCachedHologram(HOLO_ID);
            if (holo == null) return;
            DHAPI.addHologramLine(holo, new ItemStack(Material.ENDER_CHEST));
            DHAPI.addHologramLine(holo, ChatUtil.color("&5&lLocked Airdrop"));
            DHAPI.addHologramLine(holo, ChatUtil.color("&cUnlocks in " + formatSeconds(lockSecondsLeft)));
            DHAPI.addHologramLine(holo, ChatUtil.color("&7Hold the site — legendary loot"));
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
                if (lockSecondsLeft == 60) {
                    Bukkit.broadcastMessage(ChatUtil.color(
                            "&5&lAIRDROP &8» &7Seal breaks in &c1 minute&7!"));
                }
            }
        }.runTaskTimer(plugin, 20L, 20L));
    }

    private void unlock() {
        if (chestLocation == null) return;
        locked = false;
        updateStatusLine("&a&lUNLOCKED — punch to claim!");

        Location loc = chestLocation;
        loc.getWorld().playSound(loc, Sound.ZOMBIE_UNFECT, 1.0f, 0.8f);
        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.8, 0.5),
                Effect.EXPLOSION_LARGE, 0, 0, 0.4f, 0.4f, 0.4f, 0.05f, 6, 48);
        Bukkit.broadcastMessage(ChatUtil.color("&5&lAIRDROP &8» &a&lUNSEALED &7at &f"
                + loc.getBlockX() + ", " + loc.getBlockZ() + " &8— &7first punch takes it."));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ANVIL_LAND, 0.7f, 1.6f);
        }

        int despawnSeconds = Math.max(60, plugin.getConfig().getInt("locked-airdrop.despawn-seconds", 600));
        liveTasks.add(new BukkitRunnable() {
            @Override
            public void run() {
                if (chestLocation != null && !locked) {
                    Bukkit.broadcastMessage(ChatUtil.color(
                            "&5&lAIRDROP &8» &7Nobody claimed it — the drop is gone."));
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

            @Override
            public void run() {
                if (chestLocation == null || chestLocation.getBlock().getType() != Material.CHEST) {
                    cancel();
                    return;
                }
                Location center = chestLocation.clone().add(0.5, 0.6, 0.5);
                // Rotating twin flame ring while sealed; calm green sparkle once open.
                if (locked) {
                    for (int i = 0; i < 2; i++) {
                        double a = angle + i * Math.PI;
                        Location ring = center.clone().add(Math.cos(a) * 1.1, 0.2, Math.sin(a) * 1.1);
                        center.getWorld().spigot().playEffect(ring, Effect.FLAME, 0, 0, 0f, 0f, 0f, 0.01f, 2, 32);
                    }
                    center.getWorld().spigot().playEffect(center.clone().add(0, 0.8, 0),
                            Effect.WITCH_MAGIC, 0, 0, 0.2f, 0.3f, 0.2f, 0.02f, 3, 32);
                    angle += Math.PI / 10;
                } else {
                    center.getWorld().spigot().playEffect(center.clone().add(0, 0.6, 0),
                            Effect.HAPPY_VILLAGER, 0, 0, 0.3f, 0.4f, 0.3f, 0.01f, 4, 32);
                }
            }
        }.runTaskTimer(plugin, 0L, 3L));
    }

    // ─── Claim / protection ──────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        if (chestLocation == null || e.getClickedBlock() == null) return;
        if (e.getAction() != Action.LEFT_CLICK_BLOCK && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!e.getClickedBlock().getLocation().equals(chestLocation)) return;

        e.setCancelled(true);
        Player p = e.getPlayer();
        if (locked) {
            p.sendMessage(ChatUtil.color("&5&lAIRDROP &8» &cStill sealed — &f"
                    + formatSeconds(lockSecondsLeft) + " &cleft. Hold the site."));
            p.playSound(p.getLocation(), Sound.ANVIL_LAND, 0.6f, 0.5f);
            p.updateInventory();
            return;
        }
        claim(p);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (chestLocation == null) return;
        if (!e.getBlock().getLocation().equals(chestLocation)) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(ChatUtil.color("&5&lAIRDROP &8» &cPunch it once unsealed."));
    }

    private void claim(Player player) {
        Location loc = chestLocation;
        if (loc == null || loc.getBlock().getType() != Material.CHEST) return;

        Chest chest = (Chest) loc.getBlock().getState();
        List<ItemStack> loot = new ArrayList<ItemStack>();
        for (ItemStack item : chest.getInventory().getContents()) {
            if (item != null && item.getType() != Material.AIR) loot.add(item);
        }
        chest.getInventory().clear();
        chest.update(true);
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
        loc.getWorld().playSound(loc, Sound.EXPLODE, 1.0f, 1.0f);
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.4f);

        int points = Math.max(0, plugin.getConfig().getInt("locked-airdrop.unlock-clan-points", 25));
        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(player) : null;
        if (clan != null && points > 0) {
            plugin.getClanManager().modifyCompetitivePoints(clan, points, true,
                    "locked-airdrop", player.getName(), "claimed the locked airdrop");
        }

        Bukkit.broadcastMessage(ChatUtil.color("&5&lAIRDROP &8» &e" + player.getName()
                + " &7cracked the airdrop" + (clan != null && points > 0
                        ? " &8(&6+" + points + " TP &7for &f" + clan.getName() + "&8)" : "") + "&7!"));
    }

    private void despawn(boolean clearBlock) {
        if (clearBlock && chestLocation != null
                && chestLocation.getBlock().getType() == Material.CHEST) {
            chestLocation.getBlock().setType(Material.AIR);
        }
        if (fallingChest != null && !fallingChest.isDead()) {
            fallingChest.remove();
        }
        fallingChest = null;
        chestLocation = null;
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
        return Math.max(30, plugin.getConfig().getInt("locked-airdrop.lock-seconds", 300));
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
