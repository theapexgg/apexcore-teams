package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.util.ContestDailyScheduler;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Season 3 weekly sprint windows for Team Top weekly points.
 *
 * <p>Week 1 runs from SOTW {@code start} until {@code first-reset}.
 * Later weeks are 7-day epochs starting at {@code first-reset}.
 */
public class TeamSprintManager {

    private static final long WEEK_MS = 7L * 24L * 60L * 60L * 1000L;
    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private final ApexCore plugin;

    public TeamSprintManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public ZoneId getZone() {
        return ContestDailyScheduler.parseZone(
                plugin.getConfig().getString("team-sprints.timezone", "Europe/Berlin"));
    }

    public long getStartMs() {
        return parseConfigDateTime("team-sprints.start", "2026-08-21T20:00");
    }

    public long getFirstResetMs() {
        return parseConfigDateTime("team-sprints.first-reset", "2026-08-31T00:00");
    }

    /**
     * Current sprint epoch id (ms), or {@code 0} before season start.
     */
    public long getCurrentEpochMs() {
        long now = System.currentTimeMillis();
        long start = getStartMs();
        long firstReset = getFirstResetMs();
        if (now < start) return 0L;
        if (now < firstReset) return start;
        long weeks = (now - firstReset) / WEEK_MS;
        return firstReset + weeks * WEEK_MS;
    }

    /** True once SOTW has started. */
    public boolean isSprintActive() {
        return getCurrentEpochMs() > 0L;
    }

    /** Instant of the next weekly reset (or season start if the map has not opened). */
    public long getNextResetMs() {
        long now = System.currentTimeMillis();
        long start = getStartMs();
        long firstReset = getFirstResetMs();
        if (now < start) return start;
        if (now < firstReset) return firstReset;
        long weeks = (now - firstReset) / WEEK_MS;
        return firstReset + (weeks + 1L) * WEEK_MS;
    }

    /** Short remaining time for holograms / TAB, e.g. {@code 2d 4h}. */
    public String formatResetRemaining() {
        long ms = getNextResetMs() - System.currentTimeMillis();
        if (ms <= 0L) return "soon";
        long days = ms / 86_400_000L;
        long hours = (ms % 86_400_000L) / 3_600_000L;
        long mins = (ms % 3_600_000L) / 60_000L;
        if (days > 0L) return days + "d " + hours + "h";
        if (hours > 0L) return hours + "h " + mins + "m";
        return Math.max(1L, mins) + "m";
    }

    /**
     * 0 before SOTW, 1 during the opening window, then 2, 3, … after each Monday reset.
     */
    public int getWeekNumber() {
        long now = System.currentTimeMillis();
        long start = getStartMs();
        long firstReset = getFirstResetMs();
        if (now < start) return 0;
        if (now < firstReset) return 1;
        return 2 + (int) ((now - firstReset) / WEEK_MS);
    }

    /** Weekly points that belong to the current sprint epoch (0 if the clan is still on last week). */
    public double currentWeeklyPoints(Clan clan) {
        if (clan == null) return 0D;
        long epoch = getCurrentEpochMs();
        if (epoch == 0L || clan.getWeeklyPointsEpochMs() != epoch) return 0D;
        return clan.getWeeklyPoints();
    }

    /**
     * Zero weekly points when the clan's stored epoch does not match the current sprint.
     * @return true if the clan was reset
     */
    public boolean ensureClanWeekCurrent(Clan clan) {
        if (clan == null) return false;
        long epoch = getCurrentEpochMs();
        if (clan.getWeeklyPointsEpochMs() == epoch) return false;
        clan.setWeeklyPoints(0D);
        clan.setWeeklyPointsEpochMs(epoch);
        return true;
    }

    private long parseConfigDateTime(String path, String fallback) {
        String raw = plugin.getConfig().getString(path, fallback);
        if (raw == null || raw.trim().isEmpty()) raw = fallback;
        try {
            LocalDateTime ldt = LocalDateTime.parse(raw.trim(), LOCAL);
            return ldt.atZone(getZone()).toInstant().toEpochMilli();
        } catch (DateTimeParseException ex) {
            plugin.getLogger().warning("[TeamSprint] Bad datetime at " + path + ": " + raw
                    + " (expected yyyy-MM-dd'T'HH:mm). Using fallback " + fallback);
            try {
                LocalDateTime ldt = LocalDateTime.parse(fallback, LOCAL);
                return ldt.atZone(getZone()).toInstant().toEpochMilli();
            } catch (DateTimeParseException ignored) {
                return 0L;
            }
        }
    }
}
