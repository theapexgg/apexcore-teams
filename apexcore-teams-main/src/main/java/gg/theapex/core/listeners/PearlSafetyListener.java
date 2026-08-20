package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Adjusts ender-pearl landing spots to avoid clipping into solids or {@link Material#BARRIER}.
 * Preserves vanilla wall/ledge pearls when the body is clear; only nudges or cancels on real clips.
 */
public class PearlSafetyListener implements Listener {

    private static final int SAFE_SEARCH_RANGE = 5;
    private static final int[][] COLUMN_OFFSETS = {
            {0, 0},
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    private static final Set<UUID> PEARL_DEBUG = ConcurrentHashMap.newKeySet();

    private final ApexCore plugin;
    private final CooldownListener cooldownListener;

    public PearlSafetyListener(ApexCore plugin, CooldownListener cooldownListener) {
        this.plugin = plugin;
        this.cooldownListener = cooldownListener;
    }

    public static boolean toggleDebug(UUID uuid) {
        if (PEARL_DEBUG.contains(uuid)) {
            PEARL_DEBUG.remove(uuid);
            return false;
        }
        PEARL_DEBUG.add(uuid);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearlTeleport(PlayerTeleportEvent event) {
        if (event.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;

        Location dest = event.getTo();
        if (dest == null || dest.getWorld() == null) return;

        Player player = event.getPlayer();

        if (hasBarrierAtBody(dest)) {
            event.setCancelled(true);
            cooldownListener.handleBlockedPearlTeleport(player);
            debug(player, "cancelled pearl TP — barrier at body " + formatLoc(dest));
            return;
        }

        if (isClearBody(dest) && !hasBarrierNearby(dest)) {
            return;
        }

        Location safe = findSafeLanding(dest);
        if (safe != null) {
            if (!samePosition(safe, dest)) {
                event.setTo(safe);
                debug(player, "adjusted pearl TP to " + formatLoc(safe));
            }
            return;
        }

        event.setCancelled(true);
        cooldownListener.handleBlockedPearlTeleport(player);
        debug(player, "cancelled pearl TP — no safe landing at " + formatLoc(dest));
    }

    private Location findSafeLanding(Location origin) {
        World world = origin.getWorld();
        int originBlockX = origin.getBlockX();
        int originBlockY = origin.getBlockY();
        int originBlockZ = origin.getBlockZ();
        float yaw = origin.getYaw();
        float pitch = origin.getPitch();

        for (int[] offset : COLUMN_OFFSETS) {
            int colX = originBlockX + offset[0];
            int colZ = originBlockZ + offset[1];

            Location atOriginY = columnLocation(world, colX, origin.getY(), colZ, yaw, pitch);
            if (isValidLanding(atOriginY)) {
                return centerXZ(atOriginY);
            }

            for (int dy = 1; dy <= SAFE_SEARCH_RANGE; dy++) {
                Location up = columnLocation(world, colX, originBlockY + dy, colZ, yaw, pitch);
                if (isValidLanding(up)) {
                    return centerXZ(up);
                }

                Location down = columnLocation(world, colX, originBlockY - dy, colZ, yaw, pitch);
                if (isValidLanding(down)) {
                    return centerXZ(down);
                }
            }
        }
        return null;
    }

    private boolean isValidLanding(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (hasBarrierAtBody(loc) || hasBarrierNearby(loc)) return false;
        return isClearBody(loc) || isSafeStanding(loc);
    }

    private boolean isClearBody(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;

        World world = loc.getWorld();
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();

        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);

        if (feet.getType() == Material.BARRIER || head.getType() == Material.BARRIER) {
            return false;
        }
        return !blocksBody(feet) && !blocksBody(head);
    }

    private boolean isSafeStanding(Location loc) {
        if (!isClearBody(loc)) return false;

        World world = loc.getWorld();
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();

        Block feet = world.getBlockAt(x, y, z);
        Block floor = world.getBlockAt(x, y - 1, z);
        return hasStandableFloor(feet, floor);
    }

    private boolean hasStandableFloor(Block feet, Block below) {
        Material belowType = below.getType();
        if (belowType != Material.BARRIER && belowType.isSolid()) {
            return true;
        }
        return isTopSlabOrStair(feet);
    }

    private boolean isTopSlabOrStair(Block block) {
        Material type = block.getType();
        if (type == Material.STEP || type == Material.WOOD_STEP) {
            return (block.getData() & 8) != 0;
        }
        return isStair(type);
    }

    private boolean isStair(Material type) {
        switch (type) {
            case WOOD_STAIRS:
            case COBBLESTONE_STAIRS:
            case BRICK_STAIRS:
            case SMOOTH_STAIRS:
            case NETHER_BRICK_STAIRS:
            case SANDSTONE_STAIRS:
            case SPRUCE_WOOD_STAIRS:
            case BIRCH_WOOD_STAIRS:
            case JUNGLE_WOOD_STAIRS:
            case QUARTZ_STAIRS:
            case ACACIA_STAIRS:
            case DARK_OAK_STAIRS:
                return true;
            default:
                return false;
        }
    }

    private boolean blocksBody(Block block) {
        Material type = block.getType();
        if (type == Material.AIR) return false;
        if (isPartialBodyBlock(type)) return false;
        return type.isSolid();
    }

    private boolean isPartialBodyBlock(Material type) {
        switch (type) {
            case SNOW:
            case CARPET:
            case LONG_GRASS:
            case DOUBLE_PLANT:
            case YELLOW_FLOWER:
            case RED_ROSE:
            case DEAD_BUSH:
                return true;
            default:
                return false;
        }
    }

    private boolean hasBarrierAtBody(Location loc) {
        World world = loc.getWorld();
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();

        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);
        return feet.getType() == Material.BARRIER || head.getType() == Material.BARRIER;
    }

    private boolean hasBarrierNearby(Location loc) {
        World world = loc.getWorld();
        int baseX = loc.getBlockX();
        int baseY = loc.getBlockY();
        int baseZ = loc.getBlockZ();

        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (world.getBlockAt(baseX + dx, baseY + dy, baseZ + dz).getType() == Material.BARRIER) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private Location columnLocation(World world, int blockX, double y, int blockZ, float yaw, float pitch) {
        return new Location(world, blockX + 0.5D, y, blockZ + 0.5D, yaw, pitch);
    }

    private Location centerXZ(Location loc) {
        Location centered = loc.clone();
        centered.setX(Math.floor(centered.getX()) + 0.5D);
        centered.setZ(Math.floor(centered.getZ()) + 0.5D);
        return centered;
    }

    private boolean samePosition(Location a, Location b) {
        return a.getBlockX() == b.getBlockX()
                && a.getBlockY() == b.getBlockY()
                && a.getBlockZ() == b.getBlockZ();
    }

    private String formatLoc(Location loc) {
        return loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();
    }

    private void debug(Player player, String message) {
        if (player == null || !PEARL_DEBUG.contains(player.getUniqueId())) return;
        player.sendMessage("§d[pearl-debug] §7" + message);
        plugin.getLogger().info("[pearl-debug] " + player.getName() + ": " + message);
    }
}
