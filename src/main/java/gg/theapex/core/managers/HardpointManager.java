package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.hardpoint.HardpointEvent;
import gg.theapex.core.util.ContestDailyScheduler;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ApexTypography;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * HardpointManager — owns scheduling, zone pool management, and the lifecycle of a single active Hardpoint event.
 *
 * Config path: hardpoint.*
 *
 * Scheduled spawn times are defined in config as:
 *   hardpoint.schedule:
 *     - "10:00"
 *     - "13:00"
 *     - "16:00"
 *     - "19:00"
 *     - "22:00"
 * Times are HH:mm in {@code hardpoint.timezone} (default Europe/Berlin).
 *
 * Zone pool defined as:
 *   hardpoint.zones:
 *     - "hp_market_1"
 *     - "hp_roof_2"
 *     - "hp_alley_3"
 *     etc.
 */
public class HardpointManager {

    private static final String CFG = "hardpoint.";
    /** Bump when default hill / event length changes so live config.yml rewrites. */
    private static final int TIMING_SEED = 1;
    private static final int DEFAULT_EVENT_DURATION = 600;
    private static final int DEFAULT_ZONE_DURATION = 120;
    private static final int DEFAULT_MAX_POINTS_PER_ZONE = 120;
    /** Inline broadcasts — ASCII separators only (1.8.9 chat safe). */
    public static final String PREFIX = "&6&lHARDPOINT " + ApexTypography.SEP_CHANNEL;

    private final ApexCore plugin;
    private HardpointEvent activeEvent = null;
    private ContestDailyScheduler dailyScheduler;
    private long scheduledStartAtMs;

    // Config-driven settings (cached on load)
    private List<String> zonePool = new ArrayList<String>();
    private List<String> scheduledTimes = new ArrayList<String>();
    private ZoneId scheduleZone = ZoneId.of("Europe/Berlin");
    private int eventDuration;
    private int zoneDuration;
    private int pointsPerSecond;
    private int maxPointsPerZone;
    private int warningSeconds;
    private long securedBroadcastCooldownMs;

    public HardpointManager(ApexCore plugin) {
        this.plugin = plugin;
        reload();
        startScheduler();
    }

    // ── Config reload ─────────────────────────────────────────────────────────

    public void reload() {
        plugin.reloadConfig();
        migrateTimingSeedIfNeeded();
        zonePool        = plugin.getConfig().getStringList(CFG + "zones");
        scheduledTimes  = plugin.getConfig().getStringList(CFG + "schedule");
        scheduleZone    = ContestDailyScheduler.parseZone(
                plugin.getConfig().getString(CFG + "timezone", "Europe/Berlin"));
        eventDuration   = plugin.getConfig().getInt(CFG + "event-duration-seconds", DEFAULT_EVENT_DURATION);
        zoneDuration    = plugin.getConfig().getInt(CFG + "zone-duration-seconds", DEFAULT_ZONE_DURATION);
        pointsPerSecond = plugin.getConfig().getInt(CFG + "points-per-second", 1);
        maxPointsPerZone= plugin.getConfig().getInt(CFG + "max-points-per-zone", DEFAULT_MAX_POINTS_PER_ZONE);
        warningSeconds  = plugin.getConfig().getInt(CFG + "warning-seconds", 180);
        securedBroadcastCooldownMs = Math.max(0L,
                plugin.getConfig().getLong(CFG + "secured-broadcast-cooldown-ms", 15_000L));
    }

    /**
     * Live servers still on the 5.5m / 60s snack timings get the new hill clock.
     * Staff times already longer than that are left alone.
     */
    private void migrateTimingSeedIfNeeded() {
        int seed = plugin.getConfig().getInt(CFG + "seed-version", 0);
        if (seed >= TIMING_SEED) return;

        int event = plugin.getConfig().getInt(CFG + "event-duration-seconds", 330);
        int zone = plugin.getConfig().getInt(CFG + "zone-duration-seconds", 60);
        int cap = plugin.getConfig().getInt(CFG + "max-points-per-zone", 60);
        if (event <= 330 && zone <= 60) {
            plugin.getConfig().set(CFG + "event-duration-seconds", DEFAULT_EVENT_DURATION);
            plugin.getConfig().set(CFG + "zone-duration-seconds", DEFAULT_ZONE_DURATION);
            if (cap <= 60) {
                plugin.getConfig().set(CFG + "max-points-per-zone", DEFAULT_MAX_POINTS_PER_ZONE);
            }
            plugin.getLogger().info("[Hardpoint] Hills 2m, event 10m (was 60s / 5.5m).");
        }
        plugin.getConfig().set(CFG + "seed-version", TIMING_SEED);
        plugin.saveConfig();
    }

    // ── Scheduler ─────────────────────────────────────────────────────────────

    private void startScheduler() {
        if (dailyScheduler != null) {
            dailyScheduler.stop();
            dailyScheduler = null;
        }
        scheduledStartAtMs = 0L;
        if (scheduledTimes.isEmpty()) return;

        dailyScheduler = new ContestDailyScheduler(
                plugin,
                scheduleZone,
                ContestDailyScheduler.parseTimes(scheduledTimes),
                new ContestDailyScheduler.SlotAction() {
                    @Override
                    public boolean run() {
                        return onScheduleSlot();
                    }
                });
        dailyScheduler.start();
    }

    /**
     * Warn first, then arm. A live hill or empty pop keeps the slot pending
     * for the catch-up window instead of burning it.
     */
    private boolean onScheduleSlot() {
        if (isActive()) return true;
        if (zonePool.isEmpty()) return true;
        if (!OnlinePopulation.allow(plugin, "HARDPOINT")) return false;
        if (plugin.getKothManager() != null && plugin.getKothManager().isRunning()) return false;

        long now = System.currentTimeMillis();
        if (warningSeconds > 0) {
            if (scheduledStartAtMs <= 0L) {
                scheduledStartAtMs = now + warningSeconds * 1000L;
                announceUpcoming(Math.max(1, warningSeconds / 60));
                return false;
            }
            if (now < scheduledStartAtMs) return false;
        }
        startEvent(Bukkit.getConsoleSender());
        scheduledStartAtMs = 0L;
        return isActive();
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Immediately start a Hardpoint event.
     */
    public void startEvent(CommandSender caller) {
        if (activeEvent != null && activeEvent.isActive()) {
            caller.sendMessage(color(PREFIX + "&cA Hardpoint is already live."));
            return;
        }
        if (zonePool.isEmpty()) {
            caller.sendMessage(color(PREFIX + "&cNo zones in &fconfig.yml"
                    + ApexTypography.SEP_META + "&7hardpoint.zones"));
            return;
        }
        scheduledStartAtMs = 0L;
        activeEvent = new HardpointEvent(plugin, this);
        activeEvent.start();
        caller.sendMessage(color(PREFIX + "&aArmed" + ApexTypography.SEP_META + "&e" + caller.getName()));
    }

    /**
     * Force-stop the active Hardpoint event.
     */
    public void stopEvent(CommandSender caller, String reason) {
        if (activeEvent == null || !activeEvent.isActive()) {
            caller.sendMessage(color(PREFIX + "&cNo active Hardpoint."));
            return;
        }
        activeEvent.forceEnd(reason);
        caller.sendMessage(color(PREFIX + "&7Stopped" + ApexTypography.SEP_META + "&f" + reason));
    }

    /**
     * Called by HardpointEvent when it naturally ends (timeout) to clear the reference.
     */
    public void onEventEnd() {
        activeEvent = null;
    }

    /**
     * Clean shutdown — cancel the scheduler task and kill the active event so
     * nothing leaks past a server stop/reload. Called from onDisable.
     */
    public void shutdown() {
        if (dailyScheduler != null) {
            dailyScheduler.stop();
            dailyScheduler = null;
        }
        scheduledStartAtMs = 0L;
        if (activeEvent != null && activeEvent.isActive()) {
            try { activeEvent.forceEnd("Server shutdown"); } catch (Exception ignored) {}
        }
        activeEvent = null;
    }

    // ── Status ────────────────────────────────────────────────────────────────

    public boolean isActive()           { return activeEvent != null && activeEvent.isActive(); }
    public HardpointEvent getActiveEvent(){ return activeEvent; }

    /**
     * Scoreboard-safe multi-line data: current zone, timers, top 3 clans.
     * Returns null if not active.
     */
    public String[] getScoreboardLines() {
        if (activeEvent == null || !activeEvent.isActive()) return null;
        return activeEvent.getScoreboardLines();
    }

    // ── Config getters (used by HardpointEvent) ───────────────────────────────

    public List<String> getZonePool()       { return zonePool; }
    public List<String> getScheduledTimes() { return scheduledTimes; }
    public int getEventDuration()           { return eventDuration; }
    public int getZoneDuration()            { return zoneDuration; }
    public int getPointsPerSecond()         { return pointsPerSecond; }
    public int getMaxPointsPerZone()        { return maxPointsPerZone; }
    public int getWarningSeconds()          { return warningSeconds; }
    public long getSecuredBroadcastCooldownMs() { return securedBroadcastCooldownMs; }
    public ApexCore getPlugin()             { return plugin; }

    // ── In-game editor writes ─────────────────────────────────────────────────

    public void setEventDuration(int seconds) {
        eventDuration = Math.max(60, seconds);
        plugin.getConfig().set(CFG + "event-duration-seconds", eventDuration);
        plugin.saveConfig();
    }

    public void setZoneDuration(int seconds) {
        zoneDuration = Math.max(15, seconds);
        plugin.getConfig().set(CFG + "zone-duration-seconds", zoneDuration);
        plugin.saveConfig();
    }

    public void setWarningSeconds(int seconds) {
        warningSeconds = Math.max(0, seconds);
        plugin.getConfig().set(CFG + "warning-seconds", warningSeconds);
        plugin.saveConfig();
    }

    public void setPointsPerSecond(int points) {
        pointsPerSecond = Math.max(1, points);
        plugin.getConfig().set(CFG + "points-per-second", pointsPerSecond);
        plugin.saveConfig();
    }

    public void setMaxPointsPerZone(int points) {
        maxPointsPerZone = Math.max(1, points);
        plugin.getConfig().set(CFG + "max-points-per-zone", maxPointsPerZone);
        plugin.saveConfig();
    }

    /**
     * @return true if the WG region was added to the pool
     */
    public boolean addZone(String regionId) {
        if (regionId == null || regionId.trim().isEmpty()) return false;
        String id = regionId.trim();
        for (String existing : zonePool) {
            if (existing.equalsIgnoreCase(id)) return false;
        }
        zonePool.add(id);
        plugin.getConfig().set(CFG + "zones", zonePool);
        if (!plugin.getConfig().isSet(CFG + "zone-display-names." + id)) {
            plugin.getConfig().set(CFG + "zone-display-names." + id, prettyZoneName(id));
        }
        plugin.saveConfig();
        return true;
    }

    /**
     * @return true if a zone was removed
     */
    public boolean removeZone(String regionId) {
        if (regionId == null || regionId.trim().isEmpty()) return false;
        String id = regionId.trim();
        String match = null;
        for (String existing : zonePool) {
            if (existing.equalsIgnoreCase(id)) {
                match = existing;
                break;
            }
        }
        if (match == null) return false;
        zonePool.remove(match);
        plugin.getConfig().set(CFG + "zones", zonePool);
        plugin.getConfig().set(CFG + "zone-display-names." + match, null);
        plugin.saveConfig();
        return true;
    }

    public boolean addScheduleTime(String hhmm) {
        String time = normalizeTime(hhmm);
        if (time == null) return false;
        if (scheduledTimes.contains(time)) return false;
        scheduledTimes.add(time);
        persistSchedule();
        return true;
    }

    public boolean removeScheduleTime(String hhmm) {
        String time = normalizeTime(hhmm);
        if (time == null) return false;
        if (!scheduledTimes.remove(time)) return false;
        persistSchedule();
        return true;
    }

    public boolean replaceScheduleTime(String oldHhmm, String newHhmm) {
        String next = normalizeTime(newHhmm);
        if (next == null) return false;
        String old = normalizeTime(oldHhmm);
        if (old != null) scheduledTimes.remove(old);
        if (!scheduledTimes.contains(next)) scheduledTimes.add(next);
        persistSchedule();
        return true;
    }

    public void saveReward(String tier, double money, int clanPoints, String key, int keyCount, int tokens) {
        if (tier == null || tier.trim().isEmpty()) return;
        String path = CFG + "rewards." + tier.trim().toLowerCase(Locale.ROOT);
        plugin.getConfig().set(path + ".money", Math.max(0.0D, money));
        plugin.getConfig().set(path + ".clan-points", Math.max(0, clanPoints));
        plugin.getConfig().set(path + ".key", key == null || key.trim().isEmpty() ? "event" : key.trim());
        plugin.getConfig().set(path + ".key-count", Math.max(0, keyCount));
        plugin.getConfig().set(path + ".tokens", Math.max(0, tokens));
        plugin.saveConfig();
    }

    private void persistSchedule() {
        Collections.sort(scheduledTimes);
        plugin.getConfig().set(CFG + "schedule", scheduledTimes);
        plugin.saveConfig();
        startScheduler();
    }

    public static String normalizeTime(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        if (!t.matches("\\d{1,2}:\\d{2}")) return null;
        String[] parts = t.split(":");
        int hour;
        int min;
        try {
            hour = Integer.parseInt(parts[0]);
            min = Integer.parseInt(parts[1]);
        } catch (NumberFormatException ex) {
            return null;
        }
        if (hour < 0 || hour > 23 || min < 0 || min > 59) return null;
        return String.format(Locale.US, "%02d:%02d", hour, min);
    }

    /**
     * Returns the config values for rewards per placement.
     */
    public double getRewardMoney(String tier) {
        return scaleEventReward(plugin.getConfig().getDouble(CFG + "rewards." + tier + ".money", 0));
    }

    public String getRewardKey(String tier) {
        return plugin.getConfig().getString(CFG + "rewards." + tier + ".key", null);
    }

    public int getRewardKeyCount(String tier) {
        return scaleEventReward(plugin.getConfig().getInt(CFG + "rewards." + tier + ".key-count", 0));
    }

    public int getRewardTokens(String tier) {
        return scaleEventReward(plugin.getConfig().getInt(CFG + "rewards." + tier + ".tokens", 0));
    }

    public int getRewardClanPoints(String tier) {
        return scaleEventReward(plugin.getConfig().getInt(CFG + "rewards." + tier + ".clan-points", 0));
    }

    private int scaleEventReward(int base) {
        return WeekendRewardBoost.scaleInt(plugin, WeekendRewardBoost.EVENT_CFG, base);
    }

    private double scaleEventReward(double base) {
        return WeekendRewardBoost.scaleDouble(plugin, WeekendRewardBoost.EVENT_CFG, base);
    }

    /**
     * Colored one-line summary of configured rewards for a placement tier (reads config).
     */
    public String formatTierRewardSummary(String tier) {
        List<String> bullets = formatTierRewardBullets(tier);
        if (bullets.size() == 1 && bullets.get(0).contains("No configured rewards")) {
            return "&7No configured rewards";
        }
        List<String> inline = new ArrayList<>();
        for (String bullet : bullets) {
            inline.add(bullet.replaceFirst("^&8- ", ""));
        }
        return String.join(" " + ApexTypography.SEP_META.trim() + " ", inline);
    }

    /** Indented bullet lines for chat announcements (ASCII-safe). */
    public List<String> formatTierRewardBullets(String tier) {
        List<String> lines = new ArrayList<>();
        int clanPts = getRewardClanPoints(tier);
        if (clanPts > 0) {
            lines.add("&8- &6" + clanPts + " &7Team Points");
        }
        double money = getRewardMoney(tier);
        if (money > 0) {
            lines.add("&8- &a$" + formatMoney(money));
        }
        String key = getRewardKey(tier);
        int keyCount = getRewardKeyCount(tier);
        if (key != null && !key.isEmpty() && keyCount > 0) {
            lines.add("&8- &e" + formatKeyLabel(key, keyCount));
        }
        int tokens = getRewardTokens(tier);
        if (tokens > 0) {
            lines.add("&8- &6" + tokens + " &7MobCoins");
        }
        if (lines.isEmpty()) {
            lines.add("&8- &7No configured rewards");
        }
        return lines;
    }

    /** Pre-start broadcast with section headers, spacing, and reward bullets. */
    public void announceUpcoming(int warnMinutes) {
        ApexTheme.announce(
                ApexTheme.eventTitle("HARDPOINT", ApexTheme.statusStartingIn(warnMinutes + " minutes")),
                ApexTheme.metaLine("Rotation", "&e" + zoneDuration + " seconds per zone"),
                ApexTheme.metaLine("First place", formatTierRewardSummary("first"))
        );
    }

    /** Live-start broadcast. */
    public void announceLive() {
        ApexTheme.announce(
                ApexTheme.eventTitle("HARDPOINT", ApexTheme.statusNowLive()),
                ApexTheme.metaLine("Objective", "Control rotating zones to earn team points"),
                ApexTheme.metaLine("Rotation", "&e" + zoneDuration + " seconds per zone"),
                ApexTheme.metaLine("Scoring", "&e" + pointsPerSecond + " points per second on cap"),
                null,
                ApexTheme.metaLine("First place", formatTierRewardSummary("first")),
                ApexTheme.metaLine("Most valuable player", formatTierRewardSummary("mvp"))
        );
    }

    public String formatPlacementTag(int rank) {
        if (rank == 1) return "&6&l#1";
        if (rank == 2) return "&e&l#2";
        if (rank == 3) return "&f&l#3";
        return "&7#" + rank;
    }

    public String tierKeyForRank(int rank) {
        if (rank == 1) return "first";
        if (rank == 2) return "second";
        if (rank == 3) return "third";
        return null;
    }

    public String getZoneDisplayName(String zoneId) {
        if (zoneId == null) return "Zone";
        String named = plugin.getConfig().getString(CFG + "zone-display-names." + zoneId);
        if (named != null && !named.trim().isEmpty()) return named.trim();
        return prettyZoneName(zoneId);
    }

    private static String prettyZoneName(String zoneId) {
        if (zoneId == null) return "Zone";
        String s = zoneId.toLowerCase(Locale.ROOT)
                .replaceAll("^hp_?", "")
                .replace('_', ' ')
                .trim();
        if (s.isEmpty()) return "Zone";
        StringBuilder sb = new StringBuilder();
        for (String word : s.split("\\s+")) {
            if (word.isEmpty()) continue;
            sb.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) sb.append(word.substring(1).toLowerCase(Locale.ROOT));
            sb.append(' ');
        }
        return sb.toString().trim();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void broadcast(String msg) { Bukkit.broadcastMessage(color(msg)); }
    private String color(String s) { return org.bukkit.ChatColor.translateAlternateColorCodes('&', s); }

    private static String formatMoney(double amount) {
        if (amount == Math.rint(amount)) {
            return String.format(Locale.US, "%,.0f", amount);
        }
        return String.format(Locale.US, "%,.2f", amount);
    }

    private static String formatKeyLabel(String keyId, int count) {
        String label = keyId.substring(0, 1).toUpperCase(Locale.ROOT) + keyId.substring(1).toLowerCase(Locale.ROOT);
        return count + "x " + label + (count == 1 ? " Key" : " Keys");
    }
}
