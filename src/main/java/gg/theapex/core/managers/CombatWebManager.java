package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.text.DecimalFormat;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class CombatWebManager {

    public static final long NORMAL_COOLDOWN_MS = 2000L;
    public static final long RARE_COOLDOWN_MS = 9000L;

    private static final long DENY_MSG_THROTTLE_MS = 400L;
    private static final DecimalFormat TIME_FORMAT = new DecimalFormat("0.0");

    private final ApexCore plugin;
    private final Set<Location> activeWebs = new HashSet<Location>();
    private WorldGuardPlugin worldGuard;

    private final Map<UUID, Long> placeCooldowns = new HashMap<UUID, Long>();
    private final Map<UUID, Long> lastDenyMsgAt = new HashMap<UUID, Long>();

    private static final Set<String> ALLOWED_REGIONS = new HashSet<String>(Arrays.asList(
            "arena", "koth", "koth1", "end_area", "theforge", "thearsenal", "outpost_mint", "shrineoutpost"
    ));
    private static final String SPAWN_REGION = "spawn";

    public CombatWebManager(ApexCore plugin) {
        this.plugin = plugin;
        setupWorldGuard();
    }

    private void setupWorldGuard() {
        Plugin wg = Bukkit.getServer().getPluginManager().getPlugin("WorldGuard");
        if (wg instanceof WorldGuardPlugin) {
            this.worldGuard = (WorldGuardPlugin) wg;
        }
    }

    /**
     * Places Combat Web(s) with cooldown logic and region checks.
     */
    public boolean spawnWeb(Player player, Location centerLocation, boolean isRare) {
        if (!canPlaceInRegion(centerLocation)) {
            deny(player, ChatUtil.color("&7You cannot place webs here."));
            return false;
        }

        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long expireTime = placeCooldowns.get(uuid);
        if (expireTime != null && now < expireTime) {
            double timeLeft = (expireTime - now) / 1000.0D;
            deny(player, ChatUtil.color("&7Wait &c" + TIME_FORMAT.format(timeLeft) + "s&7."));
            return false;
        }

        Block centerBlock = centerLocation.getBlock();
        if (centerBlock.getType() != Material.AIR && centerBlock.getType() != Material.LONG_GRASS) {
            return false;
        }

        Set<Location> placedLocations = new HashSet<Location>();
        boolean placedSuccessfully = false;

        if (isRare) {
            Set<Location> field = placeWebFloor(centerLocation, 3, true);
            if (!field.isEmpty()) {
                placedLocations.addAll(field);
                placedSuccessfully = true;
            }
        } else {
            centerBlock.setType(Material.WEB);
            activeWebs.add(centerLocation);
            placedLocations.add(centerLocation);
            placedSuccessfully = true;
        }

        if (placedSuccessfully) {
            placeCooldowns.put(uuid, now + (isRare ? RARE_COOLDOWN_MS : NORMAL_COOLDOWN_MS));
        }

        if (!placedLocations.isEmpty()) {
            new BukkitRunnable() {
                @Override
                public void run() {
                    for (Location loc : placedLocations) {
                        removeWeb(loc);
                    }
                }
            }.runTaskLater(plugin, 60L);
        }

        return placedSuccessfully;
    }

    /**
     * One-block-high cobweb floor ({@code size} x {@code size}). Never stacks upward.
     * Only replaces air / tall grass. {@code checkRegion} is for player-placed rare webs.
     */
    public Set<Location> placeWebFloor(Location centerLocation, int size, boolean checkRegion) {
        Set<Location> placed = new HashSet<Location>();
        if (centerLocation == null || size < 1) return placed;
        int min = -(size / 2);
        int max = min + size - 1;
        for (int x = min; x <= max; x++) {
            for (int z = min; z <= max; z++) {
                Location loc = centerLocation.clone().add(x, 0, z);
                Block block = loc.getBlock();
                if (block.getType() != Material.AIR && block.getType() != Material.LONG_GRASS) continue;
                if (checkRegion && !canPlaceInRegion(loc)) continue;
                block.setType(Material.WEB);
                activeWebs.add(loc);
                placed.add(loc);
            }
        }
        return placed;
    }

    public void scheduleWebRemoval(final Set<Location> placed, long ticks) {
        if (placed == null || placed.isEmpty()) return;
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Location loc : placed) {
                    removeWeb(loc);
                }
            }
        }.runTaskLater(plugin, ticks);
    }

    private boolean canPlaceInRegion(Location loc) {
        if (worldGuard == null) return true;

        RegionManager rm = worldGuard.getRegionManager(loc.getWorld());
        if (rm == null) return true;

        ApplicableRegionSet set = rm.getApplicableRegions(loc);
        if (set.size() == 0) return false;

        boolean allowed = false;
        for (ProtectedRegion r : set) {
            String id = r.getId().toLowerCase();
            if (id.equals(SPAWN_REGION)) return false;
            if (ALLOWED_REGIONS.contains(id)) allowed = true;
        }
        return allowed;
    }

    public void removeWeb(Location location) {
        if (!activeWebs.contains(location)) return;
        Block block = location.getBlock();
        if (block.getType() == Material.WEB) {
            block.setType(Material.AIR);
        }
        activeWebs.remove(location);
    }

    public boolean isCombatWeb(Block block) {
        return activeWebs.contains(block.getLocation());
    }

    public void clearPlayer(UUID uuid) {
        if (uuid == null) return;
        placeCooldowns.remove(uuid);
        lastDenyMsgAt.remove(uuid);
    }

    public void cleanup() {
        for (Location loc : activeWebs) {
            Block block = loc.getBlock();
            if (block.getType() == Material.WEB) {
                block.setType(Material.AIR);
            }
        }
        activeWebs.clear();
        placeCooldowns.clear();
        lastDenyMsgAt.clear();
    }

    private void deny(Player player, String coloredBody) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = lastDenyMsgAt.get(uuid);
        if (last != null && now - last < DENY_MSG_THROTTLE_MS) return;
        lastDenyMsgAt.put(uuid, now);
        player.sendMessage(ChatUtil.channel("WEB") + coloredBody);
    }
}
