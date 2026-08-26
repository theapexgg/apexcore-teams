package gg.theapex.core.util;

import gg.theapex.core.ApexCore;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Fires a callback once per configured HH:mm slot in a given timezone
 * (Europe/Berlin by default — EU peak plus overnight NA evening slots).
 */
public final class ContestDailyScheduler {

    private final ApexCore plugin;
    private final ZoneId zoneId;
    private final List<LocalTime> slots;
    private final Runnable onSlot;
    private BukkitTask task;
    private String lastFired = "";

    public ContestDailyScheduler(ApexCore plugin, ZoneId zoneId, List<LocalTime> slots, Runnable onSlot) {
        this.plugin = plugin;
        this.zoneId = zoneId;
        this.slots = slots == null ? Collections.emptyList() : slots;
        this.onSlot = onSlot;
    }

    public static ZoneId parseZone(String id) {
        if (id == null || id.trim().isEmpty()) return ZoneId.of("Europe/Berlin");
        try {
            return ZoneId.of(id.trim());
        } catch (Exception ignored) {
            return ZoneId.of("Europe/Berlin");
        }
    }

    public static List<LocalTime> parseTimes(List<String> raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        List<LocalTime> out = new ArrayList<>();
        for (String timeStr : raw) {
            if (timeStr == null) continue;
            String[] parts = timeStr.trim().split(":");
            if (parts.length != 2) continue;
            try {
                int hour = Integer.parseInt(parts[0].trim());
                int min = Integer.parseInt(parts[1].trim());
                if (hour >= 0 && hour <= 23 && min >= 0 && min <= 59) {
                    out.add(LocalTime.of(hour, min));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    public void start() {
        if (slots.isEmpty()) return;
        stop();
        task = new BukkitRunnable() {
            @Override
            public void run() {
                ZonedDateTime now = ZonedDateTime.now(zoneId);
                LocalTime current = now.toLocalTime().withSecond(0).withNano(0);
                for (LocalTime slot : slots) {
                    if (!current.equals(slot)) continue;
                    String key = now.toLocalDate() + "@" + slot;
                    if (key.equals(lastFired)) return;
                    lastFired = key;
                    onSlot.run();
                    return;
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    /**
     * Millis until the next configured HH:mm slot in this timezone,
     * or {@link Long#MAX_VALUE} if nothing is scheduled.
     */
    public long millisUntilNext() {
        if (slots.isEmpty()) return Long.MAX_VALUE;
        ZonedDateTime now = ZonedDateTime.now(zoneId);
        long best = Long.MAX_VALUE;
        for (LocalTime slot : slots) {
            ZonedDateTime next = now.toLocalDate().atTime(slot).atZone(zoneId);
            if (!next.isAfter(now)) {
                next = next.plusDays(1);
            }
            long ms = Duration.between(now, next).toMillis();
            if (ms >= 0L && ms < best) best = ms;
        }
        return best;
    }
}
