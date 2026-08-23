package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Scheduled locked warzone airdrop: announce 90s + coords, drop chest, locked 5m, supply holograms.
 */
public class LockedAirdropManager {

    private final ApexCore plugin;
    private final Random random = new Random();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private String lastPresetId;

    public LockedAirdropManager(ApexCore plugin) {
        this.plugin = plugin;
        if (plugin.getConfig().getBoolean("locked-airdrop.enabled", true)) {
            startScheduler();
        }
    }

    private void startScheduler() {
        long intervalTicks = Math.max(20L * 60L,
                plugin.getConfig().getLong("locked-airdrop.interval-seconds", 3600L) * 20L);
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled()) {
                    cancel();
                    return;
                }
                if (!plugin.getConfig().getBoolean("locked-airdrop.enabled", true)) return;
                if (running.get()) return;
                scheduleDrop();
            }
        }.runTaskTimer(plugin, intervalTicks, intervalTicks);
    }

    public void scheduleDrop() {
        if (!running.compareAndSet(false, true)) return;

        Location target = pickWarzoneLocation();
        if (target == null) {
            running.set(false);
            return;
        }

        int announceSeconds = Math.max(30, plugin.getConfig().getInt("locked-airdrop.announce-seconds", 90));
        int lockSeconds = Math.max(60, plugin.getConfig().getInt("locked-airdrop.lock-seconds", 300));

        SupplyCacheManager cache = plugin.getSupplyCacheManager();
        final SupplyCacheManager.AirdropPreset preset = cache != null
                ? cache.pickAirdropPreset(random, lastPresetId) : null;
        if (preset != null) {
            lastPresetId = preset.getId();
        }
        final String lootName = preset != null ? preset.getDisplay() : "Airdrop";

        ApexTheme.announce(
                "&6&lLocked Airdrop",
                "&e" + lootName + " &7dropping at &f" + target.getBlockX() + ", " + target.getBlockZ(),
                "&7in &e" + announceSeconds + "s &7— locked &e" + (lockSeconds / 60) + "m &7after landing."
        );
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 0.5f, 1.4f);
        }

        new BukkitRunnable() {
            @Override
            public void run() {
                spawnLockedChest(target, lockSeconds, preset);
                running.set(false);
            }
        }.runTaskLater(plugin, announceSeconds * 20L);
    }

    private void spawnLockedChest(Location loc, int lockSeconds, SupplyCacheManager.AirdropPreset preset) {
        SupplySignalManager signals = plugin.getSupplySignalManager();
        SupplyCacheManager cache = plugin.getSupplyCacheManager();
        if (signals == null || cache == null) {
            return;
        }

        Block b = loc.getBlock();
        b.setType(Material.CHEST);
        if (!(b.getState() instanceof Chest)) return;
        Chest chest = (Chest) b.getState();
        cache.fillAirdropChest(chest.getInventory(), random, preset);
        chest.update();

        String lootName = preset != null ? preset.getDisplay() : "Airdrop";
        signals.spawnLockedAirdropChest(loc, lockSeconds, lootName);

        ApexTheme.announce(
                "&6&lLocked Airdrop",
                "&e" + lootName + " &7landed at &f" + loc.getBlockX() + ", " + loc.getBlockZ(),
                "&7Locked for &e" + lockSeconds + "s&7."
        );
    }

    private Location pickWarzoneLocation() {
        List<String> worlds = plugin.getConfig().getStringList("locked-airdrop.worlds");
        if (worlds.isEmpty()) worlds = java.util.Collections.singletonList("world");

        for (int attempt = 0; attempt < 40; attempt++) {
            World world = Bukkit.getWorld(worlds.get(random.nextInt(worlds.size())));
            if (world == null) continue;

            int radius = plugin.getConfig().getInt("locked-airdrop.radius", 1200);
            int x = random.nextInt(radius * 2) - radius;
            int z = random.nextInt(radius * 2) - radius;
            int y = world.getHighestBlockYAt(x, z);
            Location loc = new Location(world, x, y, z);
            if (y > 5 && loc.getBlock().getType() == Material.AIR) {
                return loc;
            }
        }
        plugin.getLogger().warning("[LockedAirdrop] Failed to find a drop location.");
        return null;
    }
}
