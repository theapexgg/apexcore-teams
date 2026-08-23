package gg.theapex.core.utils;

import net.minecraft.server.v1_8_R3.DataWatcher;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.MobEffect;
import net.minecraft.server.v1_8_R3.MobEffectList;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityEffect;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityMetadata;
import net.minecraft.server.v1_8_R3.PacketPlayOutRemoveEntityEffect;
import net.minecraft.server.v1_8_R3.PacketPlayOutScoreboardTeam;
import net.minecraft.server.v1_8_R3.ScoreboardTeam;
import net.minecraft.server.v1_8_R3.ScoreboardTeamBase;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.NameTagVisibility;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * NMS helper that makes invisible players visible to specific staff viewers
 * on Minecraft 1.8.8. Sends a {@link PacketPlayOutEntityMetadata} packet
 * that clears the invisibility flag (0x20) in a <b>fake</b> DataWatcher,
 * so the staff viewer sees the player's body and nametag even through
 * invisibility potions.
 *
 * <p>Crucially, the real DataWatcher is never modified. Previous versions
 * modified the real DataWatcher and restored it, but that marked it dirty,
 * causing the server to broadcast corrective metadata that overwrote our
 * change within one tick. By using a standalone fake DataWatcher that only
 * contains index 0, the server's DataWatcher stays clean and no corrective
 * packets are sent.</p>
 *
 * <p>This is per-viewer — only the staff member receives the packet,
 * so non-staff players still see the target as invisible.</p>
 */
public final class StaffVisibilityUtil {

    private StaffVisibilityUtil() {}

    /** Invisibility flag bit in DataWatcher index 0 (entity flags). */
    private static final byte FLAG_INVISIBLE = 0x20;

    /** Client-only teams already created for each staff viewer. */
    private static final java.util.Map<java.util.UUID, java.util.Set<java.util.UUID>> FORCED_NAMETAG_TEAMS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** Targets whose TAB-owned scoreboard team is temporarily released. */
    private static final java.util.Set<java.util.UUID> TAB_PAUSED_TARGETS =
            java.util.concurrent.ConcurrentHashMap.<java.util.UUID>newKeySet();


    /**
     * Makes {@code target} visible to {@code viewer} by sending a metadata
     * packet that clears the invisibility flag (0x20) from the entity flags
     * byte at DataWatcher index 0. The packet is sent every refresh cycle
     * regardless of whether the target is currently invisible — this ensures
     * that if the target becomes invisible later, the next refresh will
     * immediately re-clear the flag on the viewer's client.
     *
     * <p>Uses a fake DataWatcher so the real one is never touched, preventing
     * the server from broadcasting corrective metadata.</p>
     *
     * @param viewer the staff member who should see the target
     * @param target the player to reveal
     */
    public static void revealTo(Player viewer, Player target) {
        if (viewer == null || target == null || !viewer.isOnline() || !target.isOnline()) return;
        if (viewer.equals(target)) return;

        boolean hasInvisibilityEffect = target.hasPotionEffect(PotionEffectType.INVISIBILITY);

        try {
            EntityPlayer targetNms = ((CraftPlayer) target).getHandle();
            DataWatcher realDw = targetNms.getDataWatcher();

            // Lunar keeps active potion effects separately from entity flags.
            // Remove invisibility only on this staff viewer's client so its
            // custom nametag renderer no longer suppresses the target's tag.
            MobEffect invisibility = targetNms.getEffect(MobEffectList.INVISIBILITY);
            if (invisibility != null) {
                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(
                        new PacketPlayOutRemoveEntityEffect(targetNms.getId(), invisibility));
            }

            byte originalFlags = realDw.getByte(0);
            byte clearedFlags = (byte) (originalFlags & ~FLAG_INVISIBLE);

            // Use a FAKE DataWatcher that only contains index 0 with the
            // cleared flags. The real DataWatcher is never touched, so it
            // stays clean and the server never broadcasts corrective metadata
            // that would overwrite our change. The packet only contains
            // index 0 — the client updates just that entry and leaves all
            // other metadata (health, name, etc.) untouched.
            DataWatcher fakeDw = new DataWatcher(targetNms);
            // Register index 0 on this fresh DataWatcher. Calling watch()
            // here tries to update a missing entry and throws before the packet is sent.
            fakeDw.a(0, clearedFlags);
            PacketPlayOutEntityMetadata packet =
                    new PacketPlayOutEntityMetadata(targetNms.getId(), fakeDw, true);
            ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);
        } catch (Throwable ignored) {
        }

        if (hasInvisibilityEffect) {
            // Match Pool/FFA's per-viewer scoreboard visibility. The full
            // multi-line label itself is supplied by Apollo's NametagModule
            // from LunarStaffHook; no fake entities are created here.
            forceTabNametag(viewer, target);
            pauseTabTeamHandling(target);
            forceClientScoreboardNametag(viewer, target);
        } else {
            removeClientScoreboardNametag(viewer, target);
            maybeResumeTabTeamHandling(target);
        }
    }

    private static void forceTabNametag(Player viewer, Player target) {
        try {
            me.neznamy.tab.api.TabAPI tabApi = me.neznamy.tab.api.TabAPI.getInstance();
            if (tabApi == null || tabApi.getNameTagManager() == null) return;

            me.neznamy.tab.api.TabPlayer tabTarget = tabApi.getPlayer(target.getUniqueId());
            me.neznamy.tab.api.TabPlayer tabViewer = tabApi.getPlayer(viewer.getUniqueId());
            if (tabTarget != null && tabViewer != null) {
                // Also undo TAB's per-viewer "hideview" state. showNameTag()
                // only removes a target/viewer hide request; it does not
                // enable the viewer's global nametag visibility view.
                tabApi.getNameTagManager().showNameTagVisibilityView(tabViewer, false);
                // First argument is the target, second is the viewer.
                tabApi.getNameTagManager().showNameTag(tabTarget, tabViewer);
            }
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    /**
     * TAB owns scoreboard teams and actively rejects teams created by other
     * plugins. Temporarily release an invisible target so our client-only
     * ALWAYS team can remain assigned for staff viewers. This is the same
     * scoreboard-team ownership model used by Pool/FFA, scoped only to the
     * targets that need an invisibility reveal.
     */
    private static void pauseTabTeamHandling(Player target) {
        try {
            me.neznamy.tab.api.TabAPI tabApi = me.neznamy.tab.api.TabAPI.getInstance();
            if (tabApi == null || tabApi.getNameTagManager() == null) {
                TAB_PAUSED_TARGETS.remove(target.getUniqueId());
                return;
            }

            me.neznamy.tab.api.TabPlayer tabTarget = tabApi.getPlayer(target.getUniqueId());
            if (tabTarget == null) {
                TAB_PAUSED_TARGETS.remove(target.getUniqueId());
                return;
            }

            // If handling is already paused by another plugin, leave it alone.
            // If our tracked state is stale after a reconnect, pause it again.
            if (!tabApi.getNameTagManager().hasTeamHandlingPaused(tabTarget)) {
                tabApi.getNameTagManager().pauseTeamHandling(tabTarget);
                TAB_PAUSED_TARGETS.add(target.getUniqueId());
            }
        } catch (NoClassDefFoundError | Exception ignored) {
            TAB_PAUSED_TARGETS.remove(target.getUniqueId());
        }
    }

    /** Restore TAB once no active staff viewer needs this invisible target. */
    private static void maybeResumeTabTeamHandling(Player target) {
        if (target.hasPotionEffect(PotionEffectType.INVISIBILITY) && hasActiveStaffViewer()) return;
        if (!TAB_PAUSED_TARGETS.remove(target.getUniqueId())) return;

        try {
            me.neznamy.tab.api.TabAPI tabApi = me.neznamy.tab.api.TabAPI.getInstance();
            if (tabApi == null || tabApi.getNameTagManager() == null) return;

            me.neznamy.tab.api.TabPlayer tabTarget = tabApi.getPlayer(target.getUniqueId());
            if (tabTarget != null && tabApi.getNameTagManager().hasTeamHandlingPaused(tabTarget)) {
                tabApi.getNameTagManager().resumeTeamHandling(tabTarget);
            }
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    private static boolean hasActiveStaffViewer() {
        try {
            gg.theapex.core.ApexCore plugin = gg.theapex.core.ApexCore.getInstance();
            if (plugin == null || plugin.getStaffManager() == null) return false;
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (plugin.getStaffManager().isInStaffMode(online)) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void forceClientScoreboardNametag(Player viewer, Player target) {
        try {
            java.util.Set<java.util.UUID> targets = FORCED_NAMETAG_TEAMS.computeIfAbsent(
                    viewer.getUniqueId(),
                    ignored -> java.util.concurrent.ConcurrentHashMap.<java.util.UUID>newKeySet());
            boolean create = targets.add(target.getUniqueId());

            ScoreboardTeam team = createForcedTeam(target);
            if (create) {
                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(
                        new PacketPlayOutScoreboardTeam(team, 0));
            } else {
                // TAB may have reassigned the target since the previous tick.
                // Refresh our visibility rule, then put the target back.
                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(
                        new PacketPlayOutScoreboardTeam(team, 2));
                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(
                        new PacketPlayOutScoreboardTeam(
                                team, java.util.Collections.singletonList(target.getName()), 3));
            }
        } catch (Throwable ignored) {
        }
    }

    private static ScoreboardTeam createForcedTeam(Player target) {
        String compactId = target.getUniqueId().toString().replace("-", "");
        String teamName = "acv" + compactId.substring(0, 12);
        ScoreboardTeam team = new ScoreboardTeam(new net.minecraft.server.v1_8_R3.Scoreboard(), teamName);
        team.setDisplayName(teamName);
        team.setNameTagVisibility(ScoreboardTeamBase.EnumNameTagVisibility.ALWAYS);
        team.setCanSeeFriendlyInvisibles(true);
        team.setAllowFriendlyFire(true);
        team.getPlayerNameSet().add(target.getName());
        return team;
    }

    private static void removeClientScoreboardNametag(Player viewer, Player target) {
        java.util.Set<java.util.UUID> targets = FORCED_NAMETAG_TEAMS.get(viewer.getUniqueId());
        if (targets == null || !targets.remove(target.getUniqueId())) return;

        try {
            ScoreboardTeam team = createForcedTeam(target);
            ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(
                    new PacketPlayOutScoreboardTeam(team, 1));
        } catch (Throwable ignored) {
        }

        if (targets.isEmpty()) {
            FORCED_NAMETAG_TEAMS.remove(viewer.getUniqueId(), targets);
        }
    }

    /** Restore every TAB team owned by this feature during plugin shutdown. */
    public static void resumeAllTabTeamHandling() {
        try {
            me.neznamy.tab.api.TabAPI tabApi = me.neznamy.tab.api.TabAPI.getInstance();
            if (tabApi != null && tabApi.getNameTagManager() != null) {
                for (java.util.UUID targetId : new java.util.HashSet<>(TAB_PAUSED_TARGETS)) {
                    me.neznamy.tab.api.TabPlayer tabTarget = tabApi.getPlayer(targetId);
                    if (tabTarget != null && tabApi.getNameTagManager().hasTeamHandlingPaused(tabTarget)) {
                        tabApi.getNameTagManager().resumeTeamHandling(tabTarget);
                    }
                }
            }
        } catch (NoClassDefFoundError | Exception ignored) {
        } finally {
            TAB_PAUSED_TARGETS.clear();
        }
    }

    /**
     * Reveals all invisible online players to {@code staffViewer}.
     *
     * @param staffViewer the staff member in staff mode
     */
    public static void revealAllTo(Player staffViewer) {
        if (staffViewer == null || !staffViewer.isOnline()) return;
        for (Player target : Bukkit.getOnlinePlayers()) {
            revealTo(staffViewer, target);
        }
    }

    /**
     * Restores the real metadata for {@code target} to {@code viewer}
     * so the target appears invisible again (used when staff leaves mode).
     *
     * @param viewer the staff member
     * @param target the player to re-hide
     */
    public static void restoreTo(Player viewer, Player target) {
        if (viewer == null || target == null || !viewer.isOnline() || !target.isOnline()) return;
        if (viewer.equals(target)) return;

        try {
            EntityPlayer targetNms = ((CraftPlayer) target).getHandle();
            DataWatcher realDw = targetNms.getDataWatcher();

            byte flags = realDw.getByte(0);

            // Send the REAL flags via a fake DataWatcher so the client
            // sees the true state (invisible if the target has an
            // invisibility potion). Same fake-DataWatcher technique as
            // revealTo — never touches the real DataWatcher.
            DataWatcher fakeDw = new DataWatcher(targetNms);
            // This is also a fresh DataWatcher, so index 0 must be registered.
            fakeDw.a(0, flags);
            PacketPlayOutEntityMetadata packet =
                    new PacketPlayOutEntityMetadata(targetNms.getId(), fakeDw, true);
            ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);

            // Restore the target's real invisibility effect to this viewer.
            MobEffect invisibility = targetNms.getEffect(MobEffectList.INVISIBILITY);
            if (invisibility != null) {
                ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(
                        new PacketPlayOutEntityEffect(targetNms.getId(), invisibility));
            }
        } catch (Throwable ignored) {
        }

        removeClientScoreboardNametag(viewer, target);
        maybeResumeTabTeamHandling(target);
    }

    /**
     * Restores real metadata for all online players to {@code staffViewer}.
     *
     * @param staffViewer the staff member leaving staff mode
     */
    public static void restoreAllTo(Player staffViewer) {
        if (staffViewer == null || !staffViewer.isOnline()) return;
        for (Player target : Bukkit.getOnlinePlayers()) {
            restoreTo(staffViewer, target);
        }
    }

    // ── Scoreboard team visibility ─────────────────────────────────────────
    // Mirrors Pool-Bukkit / FFA's NameTagAdapter approach: when a staff
    // member is in staff mode, all scoreboard teams on their scoreboard get
    // canSeeFriendlyInvisibles=true and NameTagVisibility.ALWAYS so invisible
    // players' nametags are visible through the vanilla scoreboard system.
    // This complements the NMS packet approach above (which reveals the body)
    // and works for non-Lunar Client viewers.

    /**
     * Enables scoreboard-based visibility for {@code staffViewer}: all teams
     * on their scoreboard get {@code canSeeFriendlyInvisibles=true} and
     * {@code NameTagVisibility.ALWAYS} so invisible players' nametags are
     * visible. Mirrors Pool/FFA's {@code NameTagTemplate} staff-mode behaviour.
     *
     * @param staffViewer the staff member entering staff mode
     */
    public static void enableStaffScoreboard(Player staffViewer) {
        if (staffViewer == null || !staffViewer.isOnline()) return;
        Scoreboard board = staffViewer.getScoreboard();
        for (Team team : board.getTeams()) {
            team.setCanSeeFriendlyInvisibles(true);
            team.setNameTagVisibility(NameTagVisibility.ALWAYS);
        }
    }

    /**
     * Disables scoreboard-based visibility for {@code staffViewer}: restores
     * {@code canSeeFriendlyInvisibles=false} on all teams. Called when the
     * staff member leaves staff mode.
     *
     * @param staffViewer the staff member leaving staff mode
     */
    public static void disableStaffScoreboard(Player staffViewer) {
        if (staffViewer == null || !staffViewer.isOnline()) return;
        Scoreboard board = staffViewer.getScoreboard();
        for (Team team : board.getTeams()) {
            team.setCanSeeFriendlyInvisibles(false);
        }
    }

    /**
     * Refreshes scoreboard visibility for {@code staffViewer}. Called
     * periodically because TAB may create new teams after the initial
     * enable call. New teams won't have {@code canSeeFriendlyInvisibles}
     * set, so they need to be updated.
     *
     * @param staffViewer the staff member in staff mode
     */
    public static void refreshStaffScoreboard(Player staffViewer) {
        if (staffViewer == null || !staffViewer.isOnline()) return;
        Scoreboard board = staffViewer.getScoreboard();
        for (Team team : board.getTeams()) {
            if (!team.canSeeFriendlyInvisibles()) {
                team.setCanSeeFriendlyInvisibles(true);
            }
            if (team.getNameTagVisibility() != NameTagVisibility.ALWAYS) {
                team.setNameTagVisibility(NameTagVisibility.ALWAYS);
            }
        }
    }
}
