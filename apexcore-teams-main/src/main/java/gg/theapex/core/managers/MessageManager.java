package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MessageManager {

    private final ApexCore plugin;

    // Last conversation partner per UUID (for /r)
    private final Map<UUID, UUID> lastContact = new ConcurrentHashMap<>();

    // Ignore list: who is ignoring whom
    private final Map<UUID, Set<UUID>> ignoreList = new ConcurrentHashMap<>();

    // Staff UUIDs with social spy toggled on
    private final Set<UUID> socialSpy = ConcurrentHashMap.newKeySet();

    private static final String PERMISSION = "apex.staff";

    // ── Spam limits ──────────────────────────────────────────────────────────
    /** Minimum gap between PMs. */
    private static final long MIN_INTERVAL_MS = 1500L;
    /** Max PMs inside the sliding window. */
    private static final int WINDOW_MAX = 6;
    private static final long WINDOW_MS = 15000L;

    private final Map<UUID, Long> lastSentAt = new ConcurrentHashMap<>();
    private final Map<UUID, Long> windowStart = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> windowCount = new ConcurrentHashMap<>();

    public enum SendResult { SUCCESS, TARGET_OFFLINE, IGNORED, BLOCKED_STATE, MUTED, RATE_LIMITED }

    public MessageManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ── Core send ────────────────────────────────────────────────────────────

    public SendResult send(Player from, Player to, String message) {
        if (to == null || !to.isOnline()) return SendResult.TARGET_OFFLINE;

        // Frozen players cannot message
        if (plugin.getStaffManager().isFrozen(from)) return SendResult.BLOCKED_STATE;

        // Muted players are fully blocked from /msg (staff can still PM).
        if (plugin.getPunishmentManager() != null
                && plugin.getPunishmentManager().isMuted(from)
                && !from.hasPermission(PERMISSION)) {
            return SendResult.MUTED;
        }

        // Spam rate limit (staff exempt).
        if (!from.hasPermission(PERMISSION) && isRateLimited(from.getUniqueId())) {
            return SendResult.RATE_LIMITED;
        }

        // Respect ignore list (target ignoring sender)
        Set<UUID> toIgnores = ignoreList.get(to.getUniqueId());
        if (toIgnores != null && toIgnores.contains(from.getUniqueId())) return SendResult.IGNORED;

        String fromName = coloredPmName(from);
        String toName   = coloredPmName(to);

        String outgoing = ChatUtil.channel("PM") + ChatUtil.color("&7To ") + toName + ChatUtil.color("&8: &7" + message);
        String incoming = ChatUtil.channel("PM") + ChatUtil.color("&7From ") + fromName + ChatUtil.color("&8: &f" + message);

        from.sendMessage(outgoing);
        to.sendMessage(incoming);
        to.playSound(to.getLocation(), Sound.NOTE_PLING, 0.8f, 1.6f);

        // Update reply chain for both participants
        lastContact.put(from.getUniqueId(), to.getUniqueId());
        lastContact.put(to.getUniqueId(), from.getUniqueId());

        // Broadcast to social spies
        String spyLine = ChatUtil.channel("SPY") + ChatUtil.color("&7") + fromName
                + ChatUtil.color(" &8→ &7") + toName + ChatUtil.color("&8: &7" + message);
        for (UUID spyId : socialSpy) {
            Player spy = Bukkit.getPlayer(spyId);
            if (spy != null && !spy.getUniqueId().equals(from.getUniqueId()) && !spy.getUniqueId().equals(to.getUniqueId())) {
                spy.sendMessage(spyLine);
            }
        }
        Bukkit.getConsoleSender().sendMessage(spyLine);

        return SendResult.SUCCESS;
    }

    /** Sliding-window PM rate limit — min gap plus a per-window cap. */
    private boolean isRateLimited(UUID uuid) {
        long now = System.currentTimeMillis();

        Long last = lastSentAt.get(uuid);
        if (last != null && (now - last) < MIN_INTERVAL_MS) return true;

        Long start = windowStart.get(uuid);
        if (start == null || (now - start) > WINDOW_MS) {
            windowStart.put(uuid, now);
            windowCount.put(uuid, 1);
        } else {
            int count = windowCount.getOrDefault(uuid, 0);
            if (count >= WINDOW_MAX) return true;
            windowCount.put(uuid, count + 1);
        }
        lastSentAt.put(uuid, now);
        return false;
    }

    // ── Reply ────────────────────────────────────────────────────────────────

    public Player getLastContact(UUID uuid) {
        UUID target = lastContact.get(uuid);
        return target != null ? Bukkit.getPlayer(target) : null;
    }

    // ── Ignore ───────────────────────────────────────────────────────────────

    /**
     * Toggles ignore for {@code sender} toward {@code target}.
     * @return true if now ignoring, false if un-ignored
     */
    public boolean toggleIgnore(UUID sender, UUID target) {
        Set<UUID> set = ignoreList.computeIfAbsent(sender, k -> ConcurrentHashMap.newKeySet());
        if (set.contains(target)) {
            set.remove(target);
            return false;
        }
        set.add(target);
        return true;
    }

    public boolean isIgnoring(UUID sender, UUID target) {
        Set<UUID> set = ignoreList.get(sender);
        return set != null && set.contains(target);
    }

    // ── Social spy ───────────────────────────────────────────────────────────

    /**
     * @return true if spy is now active, false if deactivated
     */
    public boolean toggleSpy(UUID uuid) {
        if (socialSpy.contains(uuid)) {
            socialSpy.remove(uuid);
            return false;
        }
        socialSpy.add(uuid);
        return true;
    }

    public boolean isSpying(UUID uuid) {
        return socialSpy.contains(uuid);
    }

    // ── Cleanup ──────────────────────────────────────────────────────────────

    private String coloredPmName(Player player) {
        if (plugin.getChatTagManager() != null) {
            return plugin.getChatTagManager().getRankColoredName(player);
        }
        return ChatUtil.color("&7" + player.getName());
    }

    public void unload(UUID uuid) {
        lastContact.remove(uuid);
        socialSpy.remove(uuid);
        lastSentAt.remove(uuid);
        windowStart.remove(uuid);
        windowCount.remove(uuid);
        // Drop the quitting player's ignore set — keeps the map bounded
        // over long uptimes. Also purge any dangling references TO them
        // so other players' sets don't leak stale UUIDs.
        ignoreList.remove(uuid);
        for (Set<UUID> set : ignoreList.values()) {
            set.remove(uuid);
        }
        // Reverse lastContact purge too — no point pointing back at a quitter.
        lastContact.values().removeIf(uuid::equals);
    }
}
