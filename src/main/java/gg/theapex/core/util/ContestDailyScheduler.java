package gg.theapex.core.util;

import gg.theapex.core.ApexCore;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Level;

/**
 * Fires a callback once per configured HH:mm slot in a given timezone
 * (Europe/Berlin by default — EU peak plus overnight NA evening slots).
 *
 * Ticks every second and catches slots missed during lag (up to
 * {@link #CATCH_UP_MILLIS}). Returning {@code false} from {@link SlotAction}
 * keeps the slot pending for {@code contests.schedule-catchup-minutes}
 * (falls back to {@code koth.schedule-catchup-minutes}, default 90).
 */
public final class ContestDailyScheduler {

    /** Catch a slot if the tick loop skipped across it (lag / first pass after enable). */
    public static final long CATCH_UP_MILLIS = 60_000L;

    private final ApexCore plugin;
    private final ZoneId zoneId;
    private final DaySlotSource slotSource;
    private final SlotAction onSlot;
    private BukkitTask task;
    private String lastFired = "";
    private String pendingKey = "";
    private long pendingUntilMs;
    private ZonedDateTime lastCheck;

    public interface SlotAction {
        /**
         * @return {@code true} to consume this slot for today;
         *         {@code false} to retry during the catch-up window
         */
        boolean run();
    }

    /** Clock times that should fire on a given calendar day. */
    public interface DaySlotSource {
        List<LocalTime> slotsOn(LocalDate date);
    }

    public ContestDailyScheduler(ApexCore plugin, ZoneId zoneId, List<LocalTime> slots, Runnable onSlot) {
        this(plugin, zoneId, fixedSlots(slots), wrap(onSlot));
    }

    public ContestDailyScheduler(ApexCore plugin, ZoneId zoneId, List<LocalTime> slots, SlotAction onSlot) {
        this(plugin, zoneId, fixedSlots(slots), onSlot);
    }

    public ContestDailyScheduler(ApexCore plugin, ZoneId zoneId, DaySlotSource slotSource, SlotAction onSlot) {
        this.plugin = plugin;
        this.zoneId = zoneId;
        this.slotSource = slotSource == null ? fixedSlots(null) : slotSource;
        this.onSlot = onSlot == null ? wrap(null) : onSlot;
    }

    private static SlotAction wrap(final Runnable runnable) {
        return new SlotAction() {
            @Override
            public boolean run() {
                if (runnable != null) runnable.run();
                return true;
            }
        };
    }

    public static DaySlotSource fixedSlots(List<LocalTime> slots) {
        final List<LocalTime> copy = copyTimes(slots);
        return new DaySlotSource() {
            @Override
            public List<LocalTime> slotsOn(LocalDate date) {
                return copy;
            }
        };
    }

    public static DaySlotSource weekdayWeekend(List<LocalTime> weekday, List<LocalTime> weekend) {
        final List<LocalTime> weekdayCopy = copyTimes(weekday);
        final List<LocalTime> weekendCopy = copyTimes(weekend);
        return new DaySlotSource() {
            @Override
            public List<LocalTime> slotsOn(LocalDate date) {
                if (isWeekend(date)) return weekendCopy;
                return weekdayCopy;
            }
        };
    }

    public static boolean isWeekend(LocalDate date) {
        if (date == null) return false;
        DayOfWeek dow = date.getDayOfWeek();
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
    }

    private static List<LocalTime> copyTimes(List<LocalTime> slots) {
        if (slots == null || slots.isEmpty()) return Collections.emptyList();
        return Collections.unmodifiableList(new ArrayList<LocalTime>(slots));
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
        List<LocalTime> out = new ArrayList<LocalTime>();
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

    /**
     * True when {@code now} is inside the same clock minute as {@code slot}.
     */
    public static boolean inSlotMinute(LocalTime slot, ZonedDateTime now) {
        if (slot == null || now == null) return false;
        LocalTime current = now.toLocalTime().withSecond(0).withNano(0);
        return current.equals(slot.withSecond(0).withNano(0));
    }

    /**
     * Slot occurrence in {@code (from, now]} (or the last {@code catchUpMillis}
     * when {@code from} is null). Used by boss rotation so a lagged tick still fires.
     */
    public static ZonedDateTime dueOccurrence(LocalTime slot, ZoneId zone,
            ZonedDateTime from, ZonedDateTime now, long catchUpMillis) {
        if (slot == null || zone == null || now == null) return null;
        LocalTime clean = slot.withSecond(0).withNano(0);
        ZonedDateTime occ = now.toLocalDate().atTime(clean).atZone(zone);
        if (occ.isAfter(now)) occ = occ.minusDays(1);
        ZonedDateTime windowStart = from;
        if (windowStart == null) {
            long window = Math.max(0L, catchUpMillis);
            windowStart = now.minus(Duration.ofMillis(window));
        }
        if (occ.isAfter(windowStart) && !occ.isAfter(now)) return occ;
        return null;
    }

    public void start() {
        if (!hasSlots()) return;
        stop();
        lastCheck = null;
        lastFired = "";
        pendingKey = "";
        pendingUntilMs = 0L;
        task = new BukkitRunnable() {
            @Override
            public void run() {
                tick();
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        pendingKey = "";
        pendingUntilMs = 0L;
    }

    private boolean hasSlots() {
        LocalDate today = LocalDate.now(zoneId);
        for (int i = 0; i < 7; i++) {
            if (!slotSource.slotsOn(today.plusDays(i)).isEmpty()) return true;
        }
        return false;
    }

    private void tick() {
        ZonedDateTime now = ZonedDateTime.now(zoneId);
        long nowMs = System.currentTimeMillis();

        if (pendingKey != null && !pendingKey.isEmpty()) {
            if (nowMs > pendingUntilMs) {
                pendingKey = "";
                pendingUntilMs = 0L;
            } else if (tryConsume(pendingKey)) {
                return;
            } else {
                return;
            }
        }

        ZonedDateTime from = lastCheck;
        lastCheck = now;
        LocalDate today = now.toLocalDate();
        LocalTime currentMinute = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES);

        for (int dayOffset = 0; dayOffset <= 1; dayOffset++) {
            LocalDate date = today.minusDays(dayOffset);
            List<LocalTime> daySlots = slotSource.slotsOn(date);
            if (daySlots == null || daySlots.isEmpty()) continue;

            for (LocalTime slot : daySlots) {
                LocalTime slotMinute = slot.truncatedTo(ChronoUnit.MINUTES);
                ZonedDateTime occ = date.atTime(slotMinute).atZone(zoneId);
                boolean inWindow = inCatchUpWindow(occ, from, now);
                boolean inMinute = dayOffset == 0 && currentMinute.equals(slotMinute);
                if (!inWindow && !inMinute) continue;

                ZonedDateTime keyTime = inWindow ? occ : now;
                String key = keyTime.toLocalDate() + "@" + slotMinute;
                if (key.equals(lastFired)) continue;

                if (tryConsume(key)) return;
                pendingKey = key;
                pendingUntilMs = nowMs + catchupMillis();
                return;
            }
        }
    }

    private boolean tryConsume(String key) {
        boolean consumed = true;
        try {
            consumed = onSlot.run();
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "[Schedule] Slot " + key + " failed", ex);
            consumed = true;
        }
        if (consumed) {
            lastFired = key;
            pendingKey = "";
            pendingUntilMs = 0L;
        }
        return consumed;
    }

    private long catchupMillis() {
        int minutes = plugin.getConfig().getInt("contests.schedule-catchup-minutes",
                plugin.getConfig().getInt("koth.schedule-catchup-minutes", 90));
        if (minutes < 1) minutes = 1;
        return minutes * 60L * 1000L;
    }

    private static boolean inCatchUpWindow(ZonedDateTime occ, ZonedDateTime fromExclusive,
            ZonedDateTime toInclusive) {
        if (occ == null || toInclusive == null) return false;
        ZonedDateTime from = fromExclusive;
        if (from == null) {
            from = toInclusive.truncatedTo(ChronoUnit.MINUTES).minusNanos(1L);
        }
        if (from.isAfter(toInclusive)) return false;
        ZonedDateTime earliest = toInclusive.minus(CATCH_UP_MILLIS, ChronoUnit.MILLIS);
        if (from.isBefore(earliest)) from = earliest;
        return occ.isAfter(from) && !occ.isAfter(toInclusive);
    }

    /**
     * Millis until the next configured HH:mm slot in this timezone,
     * or {@link Long#MAX_VALUE} if nothing is scheduled.
     */
    public long millisUntilNext() {
        if (pendingKey != null && !pendingKey.isEmpty()
                && System.currentTimeMillis() <= pendingUntilMs) {
            return 0L;
        }
        ZonedDateTime now = ZonedDateTime.now(zoneId);
        LocalDate today = now.toLocalDate();
        LocalTime current = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        List<LocalTime> todaySlots = slotSource.slotsOn(today);
        if (todaySlots != null) {
            for (LocalTime slot : todaySlots) {
                LocalTime slotMinute = slot.truncatedTo(ChronoUnit.MINUTES);
                String key = today + "@" + slotMinute;
                if (current.equals(slotMinute) && !key.equals(lastFired)) {
                    return 0L;
                }
            }
        }
        long best = Long.MAX_VALUE;
        for (int dayOffset = 0; dayOffset <= 8; dayOffset++) {
            LocalDate date = today.plusDays(dayOffset);
            List<LocalTime> daySlots = slotSource.slotsOn(date);
            if (daySlots == null) continue;
            for (LocalTime slot : daySlots) {
                ZonedDateTime next = date.atTime(slot).atZone(zoneId);
                if (!next.isAfter(now)) continue;
                long ms = Duration.between(now, next).toMillis();
                if (ms >= 0L && ms < best) best = ms;
            }
        }
        return best;
    }
}
