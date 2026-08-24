package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 10-minute warzone damage leader event. Alternates with Target via {@link ApexCore} rotation.
 */
public class BloodbathEventManager implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, Double> damageDealt = new ConcurrentHashMap<UUID, Double>();
    private final Set<String> countedPairs = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    private boolean active;
    private int timeRemainingSeconds;
    private BukkitTask eventTimer;
    private long lastEventEndTime;

    private static final int EVENT_DURATION_SECONDS = 600;
    private static final int MIN_PLAYERS = 3;
    private static final long MIN_COOLDOWN_MS = 1_800_000L;
    private static final long RETRY_DELAY_TICKS = 200L;

    private static final Set<String> WARZONE_REGIONS = new HashSet<String>(Arrays.asList(
            "arena", "end_area", "silvermite_spawn",
            "portal_to_end", "end_portal", "silverfish_portal",
            "koth1", "koth1_cap"
    ));

    public BloodbathEventManager(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        startScheduler();
    }

    private void startScheduler() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled()) {
                    cancel();
                    return;
                }
                if (active) return;
                if (plugin.getTargetEventManager() != null && plugin.getTargetEventManager().isActive()) return;
                if (!plugin.isBloodbathTurn()) return;
                if (System.currentTimeMillis() - lastEventEndTime < MIN_COOLDOWN_MS) return;
                attemptStart(false);
            }
        }.runTaskTimer(plugin, 1500L, 1200L);
    }

    public boolean isActive() {
        return active;
    }

    public long getSecondsUntilCanStart() {
        if (active) return 0L;
        if (lastEventEndTime <= 0L) return 60L;
        long remaining = MIN_COOLDOWN_MS - (System.currentTimeMillis() - lastEventEndTime);
        return remaining <= 0L ? 0L : remaining / 1000L;
    }

    public void forceStart() {
        attemptStart(true);
    }

    public void stopEvent() {
        stopInternal(false);
    }

    private void attemptStart(boolean force) {
        if (active) return;
        if (!force && System.currentTimeMillis() - lastEventEndTime < MIN_COOLDOWN_MS) return;
        List<Player> eligible = getWarzonePlayers();
        if (eligible.size() >= MIN_PLAYERS) {
            startEvent();
        }
    }

    private void startEvent() {
        if (active) return;
        active = true;
        damageDealt.clear();
        countedPairs.clear();
        timeRemainingSeconds = EVENT_DURATION_SECONDS;

        ApexTheme.announceBloodbathStart();
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.6f, 1.2f);
        }

        if (eventTimer != null) eventTimer.cancel();
        eventTimer = new BukkitRunnable() {
            int tickCounter;

            @Override
            public void run() {
                if (!active) {
                    cancel();
                    return;
                }
                if (tickCounter % 20 == 0) {
                    timeRemainingSeconds--;
                    if (timeRemainingSeconds <= 0) {
                        finishEvent();
                        cancel();
                        return;
                    }
                    if (timeRemainingSeconds == 60) {
                        ApexTheme.announceBloodbathWarn();
                    }
                }
                tickCounter++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!active || !(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        Player attacker = resolveAttacker(e);
        if (attacker == null || attacker.equals(victim)) return;
        if (!isInWarzone(attacker) || !isInWarzone(victim)) return;

        if (plugin.getKillFarmGuard() != null
                && !plugin.getKillFarmGuard().shouldCountKill(attacker, victim)) {
            return;
        }

        String pairKey = attacker.getUniqueId() + ":" + victim.getUniqueId();
        if (!countedPairs.add(pairKey)) {
            return;
        }

        double dealt = Math.max(0.0, e.getFinalDamage());
        if (dealt <= 0.0) return;
        damageDealt.merge(attacker.getUniqueId(), dealt, new java.util.function.BiFunction<Double, Double, Double>() {
            @Override
            public Double apply(Double left, Double right) {
                return left + right;
            }
        });
    }

    private Player resolveAttacker(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player) {
            return (Player) e.getDamager();
        }
        if (e.getDamager() instanceof org.bukkit.entity.Projectile) {
            org.bukkit.entity.Projectile proj = (org.bukkit.entity.Projectile) e.getDamager();
            if (proj.getShooter() instanceof Player) {
                return (Player) proj.getShooter();
            }
        }
        return null;
    }

    private void finishEvent() {
        if (!active) return;

        List<Map.Entry<UUID, Double>> sorted = new ArrayList<Map.Entry<UUID, Double>>(damageDealt.entrySet());
        Collections.sort(sorted, new Comparator<Map.Entry<UUID, Double>>() {
            @Override
            public int compare(Map.Entry<UUID, Double> a, Map.Entry<UUID, Double> b) {
                return Double.compare(b.getValue(), a.getValue());
            }
        });

        List<String> body = new ArrayList<String>();
        for (int i = 0; i < Math.min(3, sorted.size()); i++) {
            UUID id = sorted.get(i).getKey();
            Player p = Bukkit.getPlayer(id);
            String name = p != null ? p.getName() : "Unknown";
            body.add("&6#" + (i + 1) + " &f" + name + ApexTypography.SEP_META + "&c"
                    + String.format("%,.0f", sorted.get(i).getValue()) + " damage");
            payPlacement(p, i);
        }
        if (sorted.isEmpty()) {
            body.add("&7Over — nobody spilled enough blood.");
        }
        ApexTheme.announceBloodbathEnd(body.toArray(new String[0]));
        stopInternal(true);
    }

    private void payPlacement(Player player, int rank) {
        if (player == null || !player.isOnline()) return;

        String moneyKey = "bloodbath.rewards." + placeKey(rank) + ".money";
        String tpKey = "bloodbath.rewards." + placeKey(rank) + ".clan-points";
        String tokenKey = "bloodbath.rewards." + placeKey(rank) + ".tokens";

        double money = WeekendRewardBoost.scaleDouble(plugin, WeekendRewardBoost.EVENT_CFG,
                plugin.getConfig().getDouble(moneyKey, defaultMoney(rank)));
        int tp = WeekendRewardBoost.scaleInt(plugin, WeekendRewardBoost.EVENT_CFG,
                plugin.getConfig().getInt(tpKey, defaultTp(rank)));

        plugin.getEconomyManager().deposit(player, money);

        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(player) : null;
        if (clan != null && tp > 0) {
            plugin.getClanManager().modifyCompetitivePoints(clan, tp, true,
                    "bloodbath-" + placeKey(rank), player.getName(), "Bloodbath #" + (rank + 1));
        }
        int tokens = plugin.getConfig().getInt(tokenKey, defaultTokens(rank));
        if (clan != null && tokens > 0 && plugin.getTeamTokenManager() != null) {
            plugin.getTeamTokenManager().award(clan, tokens, "bloodbath-" + placeKey(rank),
                    player.getName(), "Bloodbath #" + (rank + 1));
        }

        player.sendMessage(ApexTypography.channelLine("BLOODBATH",
                "&aYou placed &f#" + (rank + 1)
                + " &8(&a$" + String.format("%,.0f", money)
                + (tp > 0 ? " &8+ &6" + tp + " TP" : "")
                + (tokens > 0 ? " &8+ &b" + tokens + " Tokens" : "") + "&8)"));
        TitleUtils.sendTitle(player, ChatUtil.color("&4&lBLOODBATH"),
                ChatUtil.color("&a#" + (rank + 1) + " &7damage dealer"), 5, 50, 10);
    }

    private static String placeKey(int rank) {
        switch (rank) {
            case 0: return "first";
            case 1: return "second";
            default: return "third";
        }
    }

    private static double defaultMoney(int rank) {
        switch (rank) {
            case 0: return 1500;
            case 1: return 750;
            default: return 400;
        }
    }

    private static int defaultTp(int rank) {
        switch (rank) {
            case 0: return 150;
            case 1: return 75;
            default: return 40;
        }
    }

    private static int defaultTokens(int rank) {
        switch (rank) {
            case 0: return 25;
            case 1: return 15;
            default: return 10;
        }
    }

    private void stopInternal(boolean finishedNormally) {
        active = false;
        damageDealt.clear();
        countedPairs.clear();
        timeRemainingSeconds = 0;
        if (eventTimer != null) {
            eventTimer.cancel();
            eventTimer = null;
        }
        if (finishedNormally) {
            lastEventEndTime = System.currentTimeMillis();
            plugin.markBloodbathEventFinished();
        }
    }

    private List<Player> getWarzonePlayers() {
        List<Player> result = new ArrayList<Player>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isInWarzone(p)) result.add(p);
        }
        return result;
    }

    private boolean isInWarzone(Player player) {
        try {
            RegionManager rm = WGBukkit.getRegionManager(player.getWorld());
            if (rm == null) return false;
            for (ProtectedRegion region : rm.getApplicableRegions(player.getLocation())) {
                if (WARZONE_REGIONS.contains(region.getId().toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
