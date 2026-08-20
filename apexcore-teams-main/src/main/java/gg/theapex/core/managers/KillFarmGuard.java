package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Prevents kill-stat farming: same-IP, same-clan, repeat-victim cooldown, and rolling per-victim caps.
 */
public class KillFarmGuard {

    private static final String BYPASS_PERMISSION = "apex.killfarm.bypass";

    private final ApexCore plugin;
    private final Map<UUID, Map<UUID, Deque<Long>>> recentKills = new ConcurrentHashMap<>();
    private BukkitTask cleanupTask;

    private boolean enabled;
    private long sameVictimCooldownMs;
    private int maxKillsPerVictim;
    private long victimWindowMs;
    private boolean blockSameIp;
    private boolean blockSameClan;
    private boolean notifyKiller;

    public KillFarmGuard(ApexCore plugin) {
        this.plugin = plugin;
        reload();
        cleanupTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::cleanup, 6000L, 6000L);
    }

    public void shutdown() {
        if (cleanupTask != null) {
            cleanupTask.cancel();
            cleanupTask = null;
        }
        recentKills.clear();
    }

    public void reload() {
        enabled = plugin.getConfig().getBoolean("kill-anti-farm.enabled", true);
        sameVictimCooldownMs = plugin.getConfig().getInt("kill-anti-farm.same-victim-cooldown-seconds", 300) * 1000L;
        maxKillsPerVictim = Math.max(1, plugin.getConfig().getInt("kill-anti-farm.max-kills-per-victim", 3));
        victimWindowMs = plugin.getConfig().getInt("kill-anti-farm.victim-window-minutes", 60) * 60_000L;
        blockSameIp = plugin.getConfig().getBoolean("kill-anti-farm.block-same-ip", true);
        blockSameClan = plugin.getConfig().getBoolean("kill-anti-farm.block-same-clan", true);
        notifyKiller = plugin.getConfig().getBoolean("kill-anti-farm.notify-killer", false);
    }

    /**
     * Returns true if this kill should increment stats, streaks, XP, and rewards.
     */
    public boolean shouldCountKill(Player killer, Player victim) {
        if (killer == null || victim == null || killer.equals(victim)) return false;
        if (!enabled) return true;
        if (killer.hasPermission(BYPASS_PERMISSION)) return true;

        if (blockSameClan && plugin.getClanManager() != null) {
            Clan kClan = plugin.getClanManager().getClanByPlayer(killer);
            Clan vClan = plugin.getClanManager().getClanByPlayer(victim);
            if (kClan != null && vClan != null && kClan.getId().equals(vClan.getId())) {
                notifyBlocked(killer, victim, "same clan");
                return false;
            }
        }

        if (blockSameIp && sharesLiveIp(killer, victim)) {
            notifyBlocked(killer, victim, "same IP");
            return false;
        }

        if (sameVictimCooldownMs > 0 || (maxKillsPerVictim > 0 && victimWindowMs > 0)) {
            Deque<Long> history = getHistory(killer.getUniqueId(), victim.getUniqueId());
            long now = System.currentTimeMillis();
            pruneHistory(history, now);

            if (sameVictimCooldownMs > 0 && !history.isEmpty()) {
                long lastKill = history.peekLast();
                if (now - lastKill < sameVictimCooldownMs) {
                    notifyBlocked(killer, victim, "recent kill on this player");
                    return false;
                }
            }

            if (maxKillsPerVictim > 0 && victimWindowMs > 0 && history.size() >= maxKillsPerVictim) {
                notifyBlocked(killer, victim, "kill cap on this player");
                return false;
            }
        }

        return true;
    }

    /** Call after a kill has been fully credited (stats + rewards). */
    public void recordCountedKill(UUID killerId, UUID victimId) {
        if (killerId == null || victimId == null) return;
        long now = System.currentTimeMillis();
        Deque<Long> history = getHistory(killerId, victimId);
        history.addLast(now);
        pruneHistory(history, now);
    }

    public void onPlayerQuit(UUID uuid) {
        if (uuid != null) recentKills.remove(uuid);
    }

    private Deque<Long> getHistory(UUID killerId, UUID victimId) {
        return recentKills
                .computeIfAbsent(killerId, k -> new ConcurrentHashMap<>())
                .computeIfAbsent(victimId, k -> new ArrayDeque<>());
    }

    private void pruneHistory(Deque<Long> history, long now) {
        if (history.isEmpty() || victimWindowMs <= 0) return;
        long cutoff = now - victimWindowMs;
        Iterator<Long> it = history.iterator();
        while (it.hasNext()) {
            if (it.next() < cutoff) it.remove();
            else break;
        }
    }

    private void cleanup() {
        long now = System.currentTimeMillis();
        recentKills.entrySet().removeIf(killerEntry -> {
            killerEntry.getValue().entrySet().removeIf(victimEntry -> {
                pruneHistory(victimEntry.getValue(), now);
                return victimEntry.getValue().isEmpty();
            });
            return killerEntry.getValue().isEmpty();
        });
    }

    private boolean sharesLiveIp(Player killer, Player victim) {
        if (killer.getAddress() == null || victim.getAddress() == null) return false;
        if (killer.getAddress().getAddress() == null || victim.getAddress().getAddress() == null) return false;
        return killer.getAddress().getAddress().equals(victim.getAddress().getAddress());
    }

    private void notifyBlocked(Player killer, Player victim, String reason) {
        if (!notifyKiller || killer == null) return;
        killer.sendMessage(ChatColor.GRAY + "Kill on " + ChatColor.WHITE + victim.getName()
                + ChatColor.GRAY + " not counted (" + reason + ").");
    }
}
