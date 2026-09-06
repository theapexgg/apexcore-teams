package gg.theapex.core.utils;

import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.Packet;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityDestroy;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityTeleport;
import net.minecraft.server.v1_8_R3.PacketPlayOutPlayerInfo;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks {@link Player#hidePlayer(Player)} relationships and force-sends destroy packets on quit.
 *
 * <p>In 1.8, viewers who had a player hidden via {@code hidePlayer} may not receive the normal
 * entity-destroy packet when that player disconnects, leaving a client-side ghost model.
 * Sending destroy/tab-remove on the quit tick is also unsafe: the tracker can re-spawn them
 * before world removal, which freezes a mid-air orphan on the client.
 */
public final class PlayerVisibilityUtil {

    /** Viewer UUID -> players hidden from that viewer. */
    private static final Map<UUID, Set<UUID>> hiddenByViewer = new ConcurrentHashMap<>();
    /** Hidden player UUID -> viewers who cannot see them. */
    private static final Map<UUID, Set<UUID>> hiddenFromViewers = new ConcurrentHashMap<>();
    /** After the player has left the world. Vanilla may already have sent both; duplicates are safe. */
    private static final long[] QUIT_DESTROY_DELAYS = {1L, 3L, 5L, 10L, 20L};
    /** 1.8 teleport packet uses floor(y * 32). Drop leftovers into the void if destroy is ignored. */
    private static final int VOID_Y32 = -64 * 32;

    private static Field teleportId;
    private static Field teleportX;
    private static Field teleportY;
    private static Field teleportZ;
    private static Field teleportYaw;
    private static Field teleportPitch;
    private static Field teleportOnGround;

    static {
        try {
            Class<?> type = PacketPlayOutEntityTeleport.class;
            teleportId = accessible(type, "a");
            teleportX = accessible(type, "b");
            teleportY = accessible(type, "c");
            teleportZ = accessible(type, "d");
            teleportYaw = accessible(type, "e");
            teleportPitch = accessible(type, "f");
            teleportOnGround = accessible(type, "g");
        } catch (Throwable ignored) {
            // NMS layout changed — void teleport is skipped; destroy/tab-remove still run.
        }
    }

    private PlayerVisibilityUtil() {}

    public static void hide(Player viewer, Player target) {
        if (viewer == null || target == null || viewer.equals(target)) return;
        viewer.hidePlayer(target);
        hiddenByViewer.computeIfAbsent(viewer.getUniqueId(), k -> ConcurrentHashMap.newKeySet())
                .add(target.getUniqueId());
        hiddenFromViewers.computeIfAbsent(target.getUniqueId(), k -> ConcurrentHashMap.newKeySet())
                .add(viewer.getUniqueId());
    }

    /**
     * Hides {@code target} from {@code viewer} and immediately sends a
     * destroy-entity packet to the viewer's client. Use this when the
     * viewer may have already received a spawn packet for the target
     * (e.g. on join) — {@code hidePlayer} alone may be too late if the
     * spawn packet was sent before the hide was registered.
     */
    public static void hideAndDestroy(Player viewer, Player target) {
        if (viewer == null || target == null || viewer.equals(target)) return;
        hide(viewer, target);
        forceDestroyEntity(target, java.util.Collections.singletonList(viewer));
    }

    public static void show(Player viewer, Player target) {
        if (viewer == null || target == null) return;
        viewer.showPlayer(target);
        untrack(viewer.getUniqueId(), target.getUniqueId());
    }

    public static void showToAll(Player target) {
        if (target == null) return;
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.equals(target)) {
                online.showPlayer(target);
            }
        }
        clearTrackingForHidden(target.getUniqueId());
    }

    /**
     * Called from a {@code PlayerQuitEvent} MONITOR handler after all other quit logic.
     * Clears hide tracking. Does not send packets on this tick.
     */
    public static void onPlayerQuit(Player quitting) {
        onPlayerQuit(quitting, null);
    }

    /**
     * Captures entity id and tab-remove on the quit tick, then wipes the old model
     * after the player has left the world. A fast rejoin gets a new entity id.
     */
    public static void onPlayerQuit(Player quitting, Plugin plugin) {
        if (quitting == null) return;

        clearTrackingForHidden(quitting.getUniqueId());
        hiddenByViewer.remove(quitting.getUniqueId());

        int entityId = quitting.getEntityId();
        int x32 = 0;
        int z32 = 0;
        Location loc = quitting.getLocation();
        if (loc != null) {
            x32 = (int) Math.floor(loc.getX() * 32.0D);
            z32 = (int) Math.floor(loc.getZ() * 32.0D);
        }
        PacketPlayOutPlayerInfo removeTab = snapshotRemoveFromTab(quitting);
        scheduleQuitCleanup(plugin, entityId, x32, z32, removeTab);
    }

    /**
     * Drop the player model and tab entry on every client immediately.
     * Do not call during {@code PlayerQuitEvent} — the tracker can re-spawn them.
     */
    public static void forceRemoveFromClients(Player player, Collection<? extends Player> viewers) {
        forceDestroyEntity(player, viewers);
        forceRemoveFromTab(player, viewers);
    }

    /**
     * Sends {@link PacketPlayOutEntityDestroy} so clients drop the player model immediately.
     */
    public static void forceDestroyEntity(Player player, Collection<? extends Player> viewers) {
        if (player == null) return;
        forceDestroyEntityId(player.getEntityId(), viewers, player);
    }

    /**
     * Destroys a captured entity id for every online viewer. Safe after the player has quit:
     * a rejoin uses a new id, so the old ghost still drops.
     */
    public static void forceDestroyEntityId(int entityId, Collection<? extends Player> viewers) {
        forceDestroyEntityId(entityId, viewers, null);
    }

    private static void scheduleQuitCleanup(Plugin plugin, final int entityId, final int x32, final int z32,
                                            final PacketPlayOutPlayerInfo removeTab) {
        if (plugin == null || !plugin.isEnabled()) return;
        for (long delay : QUIT_DESTROY_DELAYS) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                Collection<? extends Player> viewers = Bukkit.getOnlinePlayers();
                sendVoidTeleport(entityId, x32, z32, viewers);
                forceDestroyEntityId(entityId, viewers);
                sendToViewers(removeTab, viewers);
            }, delay);
        }
    }

    private static void forceDestroyEntityId(int entityId, Collection<? extends Player> viewers, Player except) {
        if (viewers == null || viewers.isEmpty()) return;
        try {
            PacketPlayOutEntityDestroy packet = new PacketPlayOutEntityDestroy(entityId);
            sendToViewers(packet, viewers, except);
        } catch (Throwable ignored) {
            // NMS unavailable — vanilla disconnect still applies.
        }
    }

    private static PacketPlayOutPlayerInfo snapshotRemoveFromTab(Player player) {
        try {
            EntityPlayer handle = ((CraftPlayer) player).getHandle();
            return new PacketPlayOutPlayerInfo(
                    PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER, handle);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Sends {@link PacketPlayOutPlayerInfo} REMOVE_PLAYER so tab/nametag ghosts clear.
     */
    public static void forceRemoveFromTab(Player player, Collection<? extends Player> viewers) {
        if (player == null || viewers == null || viewers.isEmpty()) return;
        sendToViewers(snapshotRemoveFromTab(player), viewers, player);
    }

    private static void sendVoidTeleport(int entityId, int x32, int z32, Collection<? extends Player> viewers) {
        if (viewers == null || viewers.isEmpty()) return;
        if (teleportId == null || teleportX == null || teleportY == null || teleportZ == null) return;
        try {
            PacketPlayOutEntityTeleport packet = new PacketPlayOutEntityTeleport();
            teleportId.setInt(packet, entityId);
            teleportX.setInt(packet, x32);
            teleportY.setInt(packet, VOID_Y32);
            teleportZ.setInt(packet, z32);
            if (teleportYaw != null) teleportYaw.setByte(packet, (byte) 0);
            if (teleportPitch != null) teleportPitch.setByte(packet, (byte) 0);
            if (teleportOnGround != null) teleportOnGround.setBoolean(packet, true);
            sendToViewers(packet, viewers);
        } catch (Throwable ignored) {
            // Reflection mismatch — destroy/tab-remove still run.
        }
    }

    private static void sendToViewers(Packet<?> packet, Collection<? extends Player> viewers) {
        sendToViewers(packet, viewers, null);
    }

    private static void sendToViewers(Packet<?> packet, Collection<? extends Player> viewers, Player except) {
        if (packet == null || viewers == null || viewers.isEmpty()) return;
        try {
            for (Player viewer : viewers) {
                if (viewer == null || !viewer.isOnline()) continue;
                if (except != null && viewer.equals(except)) continue;
                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);
            }
        } catch (Throwable ignored) {
            // NMS unavailable — vanilla disconnect still applies.
        }
    }

    private static Field accessible(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void untrack(UUID viewerUuid, UUID targetUuid) {
        Set<UUID> hidden = hiddenByViewer.get(viewerUuid);
        if (hidden != null) {
            hidden.remove(targetUuid);
            if (hidden.isEmpty()) hiddenByViewer.remove(viewerUuid);
        }
        Set<UUID> viewers = hiddenFromViewers.get(targetUuid);
        if (viewers != null) {
            viewers.remove(viewerUuid);
            if (viewers.isEmpty()) hiddenFromViewers.remove(targetUuid);
        }
    }

    private static void clearTrackingForHidden(UUID targetUuid) {
        Set<UUID> viewers = hiddenFromViewers.remove(targetUuid);
        if (viewers == null) return;
        for (UUID viewerUuid : viewers) {
            Set<UUID> hidden = hiddenByViewer.get(viewerUuid);
            if (hidden != null) {
                hidden.remove(targetUuid);
                if (hidden.isEmpty()) hiddenByViewer.remove(viewerUuid);
            }
        }
    }
}
