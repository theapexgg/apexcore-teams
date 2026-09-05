package gg.theapex.core.utils;

import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityDestroy;
import net.minecraft.server.v1_8_R3.PacketPlayOutPlayerInfo;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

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
 */
public final class PlayerVisibilityUtil {

    /** Viewer UUID -> players hidden from that viewer. */
    private static final Map<UUID, Set<UUID>> hiddenByViewer = new ConcurrentHashMap<>();
    /** Hidden player UUID -> viewers who cannot see them. */
    private static final Map<UUID, Set<UUID>> hiddenFromViewers = new ConcurrentHashMap<>();
    /** Tracker destroy on the quit tick is unreliable on 1.8; re-send after they leave the world. */
    private static final long[] QUIT_DESTROY_DELAYS = {1L, 5L};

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
     * Clears hide tracking and force-destroys the quitting player's entity on every client.
     */
    public static void onPlayerQuit(Player quitting) {
        onPlayerQuit(quitting, null);
    }

    /**
     * Same as {@link #onPlayerQuit(Player)}, then re-sends destroy for the old entity id
     * after the player is gone from the world. A fast rejoin gets a new entity id.
     */
    public static void onPlayerQuit(Player quitting, Plugin plugin) {
        if (quitting == null) return;

        clearTrackingForHidden(quitting.getUniqueId());
        hiddenByViewer.remove(quitting.getUniqueId());

        int entityId = quitting.getEntityId();
        forceRemoveFromClients(quitting, Bukkit.getOnlinePlayers());
        scheduleDestroyEntityId(plugin, entityId);
    }

    /**
     * Drop the player model and tab entry on every client immediately.
     * Call from quit / combat-log so they do not stay standing in the world.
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

    private static void scheduleDestroyEntityId(Plugin plugin, final int entityId) {
        if (plugin == null || !plugin.isEnabled()) return;
        for (long delay : QUIT_DESTROY_DELAYS) {
            plugin.getServer().getScheduler().runTaskLater(plugin,
                    () -> forceDestroyEntityId(entityId, Bukkit.getOnlinePlayers()), delay);
        }
    }

    private static void forceDestroyEntityId(int entityId, Collection<? extends Player> viewers, Player except) {
        if (viewers == null || viewers.isEmpty()) return;
        try {
            PacketPlayOutEntityDestroy packet = new PacketPlayOutEntityDestroy(entityId);
            for (Player viewer : viewers) {
                if (viewer == null || !viewer.isOnline()) continue;
                if (except != null && viewer.equals(except)) continue;
                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);
            }
        } catch (Throwable ignored) {
            // NMS unavailable — vanilla disconnect still applies.
        }
    }

    /**
     * Sends {@link PacketPlayOutPlayerInfo} REMOVE_PLAYER so tab/nametag ghosts clear.
     */
    public static void forceRemoveFromTab(Player player, Collection<? extends Player> viewers) {
        if (player == null || viewers == null || viewers.isEmpty()) return;
        try {
            EntityPlayer handle = ((CraftPlayer) player).getHandle();
            PacketPlayOutPlayerInfo packet = new PacketPlayOutPlayerInfo(
                    PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER, handle);
            for (Player viewer : viewers) {
                if (viewer == null || viewer.equals(player) || !viewer.isOnline()) continue;
                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);
            }
        } catch (Throwable ignored) {
            // NMS unavailable — vanilla disconnect still applies.
        }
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
