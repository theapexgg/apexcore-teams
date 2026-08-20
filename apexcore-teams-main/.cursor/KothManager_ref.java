package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.KothRegionUtil;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

public class KothManager {

    private final ApexCore plugin;
    private final List<KothSchedule> schedules = new ArrayList<>();

    private KothEvent activeKoth = null;
    private BukkitTask kothTask = null;
    private BukkitTask schedulerTask;

    private String kothRegion = "koth1_cap";
    private String endRegion = "koth1_cap";
    private String conquestRegion = "conquest_cap";
    /** If null/empty after load, fall back to {@link KothEvent#buildDisplayName(String)}. */
    private String kothDisplayNameOverride = "Snow KoTH";
    private String endDisplayNameOverride;
    private String conquestDisplayNameOverride;
    private int captureTime = 300;

    private KothRewards.Set snowRewardSet = KothRewards.Set.defaultsSnow(6500);
    private KothRewards.Set endRewardSet = KothRewards.Set.defaultsEnd(6500);
    private KothRewards.Set conquestRewardSet = KothRewards.Set.defaultsConquest();

    private final List<Location> spawnPoints = new ArrayList<>();
    private final Map<UUID, BukkitTask> pendingTeleports = new HashMap<>();

    public KothManager(ApexCore plugin) {
        this.plugin = plugin;
        loadConfig();
        loadSpawnPoints();
        startScheduler();
    }

    // -----------------------------------------------------------------------
    // Spawn points ΓÇö load from config, fall back to hardcoded defaults
    // -----------------------------------------------------------------------

    private void loadSpawnPoints() {
        spawnPoints.clear();
        List<String> saved = plugin.getConfig().getStringList("koth.spawn-points");
        if (!saved.isEmpty()) {
            for (String entry : saved) {
                Location loc = parseLocationString(entry);
                if (loc != null) spawnPoints.add(loc);
            }
            return;
        }
        // Default hardcoded spawn points (used until admin configures via /koth setspawn)
        World w = Bukkit.getWorld("world");
        if (w != null) {
            spawnPoints.add(new Location(w, 792.5, 33, 2177.5, 90, 0));
            spawnPoints.add(new Location(w, 613.5, 33, 2357.5, -180, 0));
            spawnPoints.add(new Location(w, 434.5, 33, 2176.5, -94, 0));
            spawnPoints.add(new Location(w, 613.5, 33, 1997.5, -180, 0));
        }
    }

    public void addSpawnPoint(Location loc) {
        spawnPoints.add(loc.clone());
        saveSpawnPoints();
    }

    public void clearSpawnPoints() {
        spawnPoints.clear();
        plugin.getConfig().set("koth.spawn-points", new ArrayList<>());
        plugin.saveConfig();
    }

    /** 1-based index, same as {@code /koth setspawn list}. */
    public void removeSpawnPoint(int oneBasedIndex) {
        int i = oneBasedIndex - 1;
        if (i < 0 || i >= spawnPoints.size()) return;
        spawnPoints.remove(i);
        saveSpawnPoints();
    }

    /**
     * Sets {@code koth.region} from the highest-priority WG region at the player's block.
     * @return false if no usable region
     */
    public boolean setKothRegionFromFeet(Player p) {
        String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
        if (id == null) {
            p.sendMessage(ChatColor.RED + "No WorldGuard region here (excluding __global__). Stand inside the capture poly.");
            return false;
        }
        setKothRegion(id);
        p.sendMessage(ChatColor.GREEN + "Snow KoTH capture zone set to " + ChatColor.WHITE + id);
        return true;
    }

    /**
     * Sets {@code koth.end-region} from the highest-priority WG region at the player's block.
     * @return false if no usable region
     */
    public boolean setEndRegionFromFeet(Player p) {
        String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
        if (id == null) {
            p.sendMessage(ChatColor.RED + "No WorldGuard region here (excluding __global__). Stand inside the End capture poly.");
            return false;
        }
        setEndRegion(id);
        p.sendMessage(ChatColor.AQUA + "End KoTH capture zone set to " + ChatColor.WHITE + id);
        return true;
    }

    /**
     * Sets {@code koth.conquest-region} from WG at feet (single Conquest zone).
     */
    public boolean setConquestRegionFromFeet(Player p) {
        String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
        if (id == null) {
            p.sendMessage(ChatColor.RED + "No WorldGuard region here (excluding __global__).");
            return false;
        }
        setConquestRegion(id);
        p.sendMessage(ChatColor.DARK_PURPLE + "Conquest capture zone set to " + ChatColor.WHITE + id);
        return true;
    }

    public List<Location> getSpawnPoints() { return spawnPoints; }

    private void saveSpawnPoints() {
        List<String> serialized = new ArrayList<>();
        for (Location loc : spawnPoints) serialized.add(serializeLocation(loc));
        plugin.getConfig().set("koth.spawn-points", serialized);
        plugin.saveConfig();
    }

    private String serializeLocation(Location loc) {
        return loc.getWorld().getName() + ":"
                + loc.getX() + ":" + loc.getY() + ":" + loc.getZ() + ":"
                + loc.getYaw() + ":" + loc.getPitch();
    }

    private Location parseLocationString(String s) {
        try {
            String[] parts = s.split(":");
            World w = Bukkit.getWorld(parts[0]);
            if (w == null) return null;
            double x = Double.parseDouble(parts[1]);
            double y = Double.parseDouble(parts[2]);
            double z = Double.parseDouble(parts[3]);
            float yaw   = parts.length > 4 ? Float.parseFloat(parts[4]) : 0f;
            float pitch = parts.length > 5 ? Float.parseFloat(parts[5]) : 0f;
            return new Location(w, x, y, z, yaw, pitch);
        } catch (Exception ignored) { return null; }
    }

    public void cancelPendingTeleport(Player player) {
        if (player == null) return;
        BukkitTask task = pendingTeleports.remove(player.getUniqueId());
        if (task != null) task.cancel();
    }

    /** Conquest-only: warmup teleport to a configured conquest spawn point while the event is live. */
    public void teleportToConquest(Player player) {
        if (plugin.getCombatManager() != null && plugin.getCombatManager().blockCombatTeleport(player)) {
            return;
        }
        if (!isRunning() || activeKoth == null || activeKoth.getType() != KothEvent.KothType.CONQUEST) {
            player.sendMessage(ChatColor.RED + "Conquest is not active right now.");
            return;
        }
        if (spawnPoints.isEmpty()) {
            player.sendMessage(ChatColor.RED + "No Conquest spawn points configured. Ask staff to use /koth setspawn add.");
            return;
        }

        if (pendingTeleports.containsKey(player.getUniqueId())) {
            pendingTeleports.get(player.getUniqueId()).cancel();
            pendingTeleports.remove(player.getUniqueId());
        }

        player.sendMessage(ChatColor.YELLOW + "Teleporting to Conquest in " + ChatColor.RED + "5 seconds" + ChatColor.YELLOW + "... Do not move!");

        final Location startLoc = player.getLocation();
        final UUID uuid = player.getUniqueId();

        BukkitTask task = new BukkitRunnable() {
            int secondsLeft = 5;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    pendingTeleports.remove(uuid);
                    this.cancel();
                    return;
                }

                if (startLoc.distanceSquared(player.getLocation()) > 0.1) {
                    player.sendMessage(ChatColor.RED + "Teleport cancelled due to movement.");
                    player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                    pendingTeleports.remove(uuid);
                    this.cancel();
                    return;
                }

                if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) {
                    pendingTeleports.remove(uuid);
                    plugin.getCombatManager().sendCombatTeleportDenied(player);
                    this.cancel();
                    return;
                }

                if (secondsLeft <= 0) {
                    Location randomSpawn = spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size()));
                    player.teleport(randomSpawn);
                    player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
                    player.sendMessage(ChatColor.GREEN + "Teleported to Conquest!");
                    pendingTeleports.remove(uuid);
                    this.cancel();
                    return;
                }
                secondsLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        pendingTeleports.put(uuid, task);
    }

    public boolean isRunning() {
        return activeKoth != null && activeKoth.getState() == GameEvent.GameState.RUNNING;
    }

    public void startEvent(KothEvent.KothType type) {
        startEvent(type, KothHill.SNOW);
    }

    public void startEvent(KothEvent.KothType type, KothHill hill) {
        if (isRunning()) stopKoth();

        int time = (type == KothEvent.KothType.CONQUEST) ? 35 * 60 : captureTime;
        KothHill useHill = type == KothEvent.KothType.STANDARD
                ? (hill != null ? hill : KothHill.SNOW) : null;
        activeKoth = new KothEvent(plugin, time, type, useHill);
        activeKoth.forceActiveState();
        activeKoth.onStart();

        kothTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (activeKoth != null && activeKoth.getState() == GameEvent.GameState.RUNNING) {
                    activeKoth.tick();
                } else {
                    this.cancel();
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }


    public void startKoth() {
        startEvent(KothEvent.KothType.STANDARD);
    }

    public void startConquest() {
        startEvent(KothEvent.KothType.CONQUEST);
    }

    public void stopKoth() {
        if (activeKoth != null) {
            activeKoth.onStop();
            activeKoth = null;
        }
        if (kothTask != null) {
            kothTask.cancel();
            kothTask = null;
        }
    }




    public void shutdown() {
        if (schedulerTask != null) schedulerTask.cancel();
        if (kothTask != null) kothTask.cancel();
        for (BukkitTask task : pendingTeleports.values()) task.cancel();
        pendingTeleports.clear();
    }

    public KothEvent getActiveKoth() {
        if (!isRunning()) return null;
        return activeKoth;
    }

    /**
     * Returns a human-readable countdown to the next event of the given type.
     * Used by GUI and PAPI expansion.
     */
    public String getNextEventFormatted(KothEvent.KothType type) {
        return getNextEventFormatted(type, null);
    }

    public String getNextEventFormatted(KothEvent.KothType type, KothHill hill) {
        if (isRunning() && activeKoth != null && activeKoth.getType() == type) {
            if (hill == null || type != KothEvent.KothType.STANDARD || activeKoth.getHill() == hill) {
                return type == KothEvent.KothType.CONQUEST ? "&d&lACTIVE NOW!" : "&a&lACTIVE NOW!";
            }
        }

        long totalSeconds = secondsUntilNearestOccurrence(type, hill);
        if (totalSeconds == Long.MAX_VALUE) return "&cNone scheduled";
        long hours   = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;

        if (hours == 0 && minutes == 0) return "&e<1m";
        StringBuilder sb = new StringBuilder();
        if (hours > 0) sb.append(hours).append("h ");
        sb.append(minutes).append("m");
        return sb.toString();
    }

    // Keep the old one as a delegate for backwards compat
    public String getNextKothFormatted() {
        return getNextEventFormatted(KothEvent.KothType.STANDARD);
    }

    /**
     * Seconds until the next scheduled start of this KoTH type, {@code 0} if one is live,
     * or {@link Long#MAX_VALUE} if nothing is configured.
     */
    public long getSecondsUntilNext(KothEvent.KothType type) {
        return getSecondsUntilNext(type, null);
    }

    public long getSecondsUntilNext(KothEvent.KothType type, KothHill hill) {
        if (isRunning() && activeKoth != null && activeKoth.getType() == type) {
            if (hill == null || type != KothEvent.KothType.STANDARD || activeKoth.getHill() == hill) {
                return 0L;
            }
        }
        return secondsUntilNearestOccurrence(type, hill);
    }

    private long secondsUntilNearestOccurrence(KothEvent.KothType type) {
        return secondsUntilNearestOccurrence(type, null);
    }

    private long secondsUntilNearestOccurrence(KothEvent.KothType type, KothHill hillFilter) {
        if (schedules.isEmpty()) return Long.MAX_VALUE;

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime nearest = null;

        for (KothSchedule schedule : schedules) {
            if (schedule.getType() != type) continue;
            if (hillFilter != null && type == KothEvent.KothType.STANDARD && schedule.getHill() != hillFilter) {
                continue;
            }
            for (DayOfWeek day : schedule.getDays()) {
                LocalDateTime next = calculateNextOccurrence(now, day, schedule.getTime());
                if (nearest == null || next.isBefore(nearest)) nearest = next;
            }
        }

        if (nearest == null) return Long.MAX_VALUE;
        return Math.max(0L, Duration.between(now, nearest).getSeconds());
    }

    private LocalDateTime calculateNextOccurrence(LocalDateTime now, DayOfWeek day, LocalTime time) {
        LocalDateTime candidate = now.with(TemporalAdjusters.nextOrSame(day))
                .withHour(time.getHour()).withMinute(time.getMinute()).withSecond(0).withNano(0);
        if (candidate.isBefore(now)) candidate = candidate.plusWeeks(1);
        return candidate;
    }

    private void loadConfig() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("koth");
        if (section == null) {
            plugin.getConfig().set("koth.region", "koth1_cap");
            plugin.getConfig().set("koth.capture-time", 300);
            plugin.getConfig().set("koth.schedules", new ArrayList<>());
            plugin.saveConfig();
            return;
        }

        this.kothRegion     = section.getString("region", "koth1_cap");
        this.endRegion      = section.getString("end-region", kothRegion);
        this.conquestRegion = section.getString("conquest-region", kothRegion);
        this.captureTime    = section.getInt("capture-time", 300);
        String dn = section.getString("display-name", "Snow KoTH");
        if (dn != null) dn = dn.trim();
        this.kothDisplayNameOverride = (dn == null || dn.isEmpty()) ? null : dn;
        String endDn = section.getString("end-display-name", "End KoTH");
        if (endDn != null) endDn = endDn.trim();
        this.endDisplayNameOverride = (endDn == null || endDn.isEmpty()) ? null : endDn;
        String conqDn = section.getString("conquest-display-name", null);
        if (conqDn != null) conqDn = conqDn.trim();
        this.conquestDisplayNameOverride = (conqDn == null || conqDn.isEmpty()) ? null : conqDn;

        schedules.clear();
        List<Map<?, ?>> list = section.getMapList("schedules");
        if (list == null || list.isEmpty()) return;

        for (Map<?, ?> map : list) {
            if (map == null) continue;
            Object timeObj = map.get("time");
            Object typeObj = map.get("type");
            Object daysObj = map.get("days");
            if (timeObj == null || daysObj == null) continue;

            String timeStr = String.valueOf(timeObj).trim();
            KothEvent.KothType parsedType = KothEvent.KothType.STANDARD;

            if (typeObj != null && String.valueOf(typeObj).equalsIgnoreCase("CONQUEST")) {
                parsedType = KothEvent.KothType.CONQUEST;
            }

            List<String> dayStrs = new ArrayList<>();
            if (daysObj instanceof List) {
                for (Object o : (List<?>) daysObj) if (o != null) dayStrs.add(String.valueOf(o));
            }

            if (dayStrs.isEmpty()) continue;

            KothHill hill = KothHill.SNOW;
            if (parsedType == KothEvent.KothType.STANDARD && map.containsKey("hill")) {
                hill = KothHill.fromConfig(String.valueOf(map.get("hill")));
            }

            try {
                schedules.add(new KothSchedule(timeStr, dayStrs, parsedType, hill));
            } catch (Exception ignored) {}
        }

        loadRewards(section);
    }

    private void loadRewards(ConfigurationSection section) {
        double legacyFirst = plugin.getConfig().getDouble("economy.koth-win-payout", 6500.0);
        KothRewards.Set snowDefaults = KothRewards.Set.defaultsSnow(legacyFirst);
        KothRewards.Set endDefaults = KothRewards.Set.defaultsEnd(legacyFirst);
        KothRewards.Set conquestDefaults = KothRewards.Set.defaultsConquest();

        ConfigurationSection rewardsRoot = section != null ? section.getConfigurationSection("rewards") : null;
        if (rewardsRoot == null) {
            snowRewardSet = snowDefaults;
            endRewardSet = endDefaults;
            conquestRewardSet = conquestDefaults;
            return;
        }

        ConfigurationSection legacyKoth = rewardsRoot.getConfigurationSection("koth");
        ConfigurationSection snowSection = rewardsRoot.getConfigurationSection("snow");
        if (snowSection == null && legacyKoth != null) {
            snowSection = legacyKoth;
        }
        snowRewardSet = KothRewards.Set.load(snowSection, snowDefaults);

        ConfigurationSection endSection = rewardsRoot.getConfigurationSection("end");
        endRewardSet = KothRewards.Set.load(endSection, endDefaults);

        conquestRewardSet = KothRewards.Set.load(rewardsRoot.getConfigurationSection("conquest"), conquestDefaults);
    }

    public KothRewards.Set getSnowRewards() {
        return snowRewardSet;
    }

    public KothRewards.Set getEndRewards() {
        return endRewardSet;
    }

    /** @deprecated Use {@link #getSnowRewards()} */
    public KothRewards.Set getKothRewards() {
        return snowRewardSet;
    }

    public KothRewards.Set getConquestRewards() {
        return conquestRewardSet;
    }

    public KothRewards.Set getRewardsForHill(KothHill hill) {
        return hill == KothHill.END ? endRewardSet : snowRewardSet;
    }

    public KothRewards.Set getRewards(KothRewards.Mode mode) {
        if (mode == KothRewards.Mode.CONQUEST) return conquestRewardSet;
        if (mode == KothRewards.Mode.END) return endRewardSet;
        return snowRewardSet;
    }

    public void saveRewards(KothRewards.Mode mode, KothRewards.Set set) {
        if (set == null) return;
        KothRewards.Set copy = set.copy();
        switch (mode) {
            case CONQUEST:
                conquestRewardSet = copy;
                break;
            case END:
                endRewardSet = copy;
                break;
            default:
                snowRewardSet = copy;
                break;
        }
        ConfigurationSection kothSection = plugin.getConfig().getConfigurationSection("koth");
        if (kothSection == null) {
            plugin.getConfig().createSection("koth");
            kothSection = plugin.getConfig().getConfigurationSection("koth");
        }
        ConfigurationSection rewardsRoot = kothSection.getConfigurationSection("rewards");
        if (rewardsRoot == null) {
            rewardsRoot = kothSection.createSection("rewards");
        }
        String key;
        switch (mode) {
            case CONQUEST:
                key = "conquest";
                break;
            case END:
                key = "end";
                break;
            default:
                key = "snow";
                break;
        }
        ConfigurationSection target = rewardsRoot.getConfigurationSection(key);
        if (target == null) {
            target = rewardsRoot.createSection(key);
        }
        copy.saveTo(target);
        if (mode == KothRewards.Mode.SNOW) {
            plugin.getConfig().set("economy.koth-win-payout", copy.getFirst().getMoney());
        }
        plugin.saveConfig();
    }

    private void startScheduler() {
        schedulerTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (isRunning()) return;
                LocalTime now = LocalTime.now().truncatedTo(ChronoUnit.MINUTES);
                DayOfWeek today = LocalDate.now().getDayOfWeek();

                for (KothSchedule schedule : schedules) {
                    if (schedule.shouldStart(now, today)) {
                        startEvent(schedule.getType(), schedule.getHill());
                        break;
                    }
                }
            }
        }.runTaskTimer(plugin, 1200L, 1200L);
    }

    public void setKothRegion(String region) {
        this.kothRegion = region;
        plugin.getConfig().set("koth.region", region);
        plugin.saveConfig();
    }

    public void setConquestRegion(String region) {
        this.conquestRegion = region;
        plugin.getConfig().set("koth.conquest-region", region);
        plugin.saveConfig();
    }

    public void setEndRegion(String region) {
        this.endRegion = region;
        plugin.getConfig().set("koth.end-region", region);
        plugin.saveConfig();
    }

    /** Saves a new schedule or replaces {@code index} ({@code index < 0} appends). */
    public boolean saveScheduleDraft(int index, KothScheduleDraft draft) {
        if (draft == null || !draft.isValid()) return false;
        try {
            KothSchedule schedule = draft.toSchedule();
            if (index < 0) {
                schedules.add(schedule);
            } else if (index < schedules.size()) {
                schedules.set(index, schedule);
            } else {
                return false;
            }
            saveSchedulesToConfig();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public boolean removeSchedule(int index) {
        if (index < 0 || index >= schedules.size()) return false;
        schedules.remove(index);
        saveSchedulesToConfig();
        return true;
    }

    private void saveSchedulesToConfig() {
        List<Map<String, Object>> serialized = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
        for (KothSchedule schedule : schedules) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("time", schedule.getTime().format(fmt));
            List<String> dayNames = new ArrayList<>();
            for (DayOfWeek day : schedule.getDays()) {
                dayNames.add(day.name());
            }
            entry.put("days", dayNames);
            if (schedule.getType() == KothEvent.KothType.CONQUEST) {
                entry.put("type", "CONQUEST");
            } else if (schedule.getHill() == KothHill.END) {
                entry.put("hill", "end");
            }
            serialized.add(entry);
        }
        plugin.getConfig().set("koth.schedules", serialized);
        plugin.saveConfig();
    }

    public List<KothSchedule> getSchedules() { return schedules; }
    public int getCaptureTimeSeconds() { return captureTime; }
    public String getKothRegion() { return kothRegion; }
    public String getEndRegion() { return (endRegion != null && !endRegion.isEmpty()) ? endRegion : kothRegion; }
    public String getConquestRegion() { return (conquestRegion != null && !conquestRegion.isEmpty()) ? conquestRegion : kothRegion; }

    public String getRegionForHill(KothHill hill) {
        return hill == KothHill.END ? getEndRegion() : kothRegion;
    }

    /** Clean player-facing label for the configured KoTH region. Admin-safe (no WG IDs leaked). */
    public String getKothDisplayName() {
        return getDisplayNameForHill(KothHill.SNOW);
    }

    public String getDisplayNameForHill(KothHill hill) {
        if (hill == KothHill.END) {
            if (endDisplayNameOverride != null && !endDisplayNameOverride.isEmpty()) {
                return ChatUtil.color(endDisplayNameOverride);
            }
            return KothEvent.buildDisplayName(getEndRegion());
        }
        if (kothDisplayNameOverride != null && !kothDisplayNameOverride.isEmpty()) {
            return ChatUtil.color(kothDisplayNameOverride);
        }
        return KothEvent.buildDisplayName(kothRegion);
    }

    /** Clean player-facing label for the configured Conquest region. Admin-safe (no WG IDs leaked). */
    public String getConquestDisplayName() {
        if (conquestDisplayNameOverride != null && !conquestDisplayNameOverride.isEmpty()) {
            return ChatUtil.color(conquestDisplayNameOverride);
        }
        return KothEvent.buildDisplayName(getConquestRegion());
    }
    public static KothManager getInstance() { return ApexCore.getInstance().getKothManager(); }

    // -----------------------------------------------------------------------
    // KothSchedule
    // -----------------------------------------------------------------------
    public static class KothSchedule {
        private final LocalTime time;
        private final List<DayOfWeek> days;
        private final KothEvent.KothType type;
        private final KothHill hill;
        private LocalTime lastStartTime = null;

        public KothSchedule(String timeStr, List<String> dayStrs, KothEvent.KothType type, KothHill hill) {
            this.type = type;
            this.hill = type == KothEvent.KothType.STANDARD
                    ? (hill != null ? hill : KothHill.SNOW) : KothHill.SNOW;
            if (timeStr.split(":").length == 2 && timeStr.split(":")[0].length() == 1) timeStr = "0" + timeStr;
            this.time = LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));
            this.days = dayStrs.stream().map(d -> {
                try { return DayOfWeek.valueOf(d.toUpperCase()); } catch (Exception e) { return null; }
            }).filter(Objects::nonNull).collect(Collectors.toList());
        }

        public boolean shouldStart(LocalTime now, DayOfWeek today) {
            if (!days.contains(today)) return false;
            if (now.getHour() == time.getHour() && now.getMinute() == time.getMinute()) {
                LocalTime nowMinute = now.truncatedTo(ChronoUnit.MINUTES);
                if (lastStartTime != null && lastStartTime.equals(nowMinute)) return false;
                lastStartTime = nowMinute;
                return true;
            }
            return false;
        }

        public int getWeekdayOccurrences() {
            return (int) days.stream().filter(d -> d != DayOfWeek.SATURDAY && d != DayOfWeek.SUNDAY).count();
        }

        public int getWeekendOccurrences() {
            return (int) days.stream().filter(d -> d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY).count();
        }

        public LocalTime getTime() { return time; }
        public List<DayOfWeek> getDays() { return days; }
        public KothEvent.KothType getType() { return type; }
        public KothHill getHill() { return hill; }
    }

    /** Mutable schedule used by the admin GUI before persisting to config. */
    public static final class KothScheduleDraft {
        private int hour = 18;
        private int minute = 0;
        private final EnumSet<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        private KothEvent.KothType type = KothEvent.KothType.STANDARD;
        private KothHill hill = KothHill.SNOW;

        public static KothScheduleDraft defaults() {
            KothScheduleDraft draft = new KothScheduleDraft();
            draft.days.addAll(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
            return draft;
        }

        public static KothScheduleDraft fromSchedule(KothSchedule schedule) {
            KothScheduleDraft draft = new KothScheduleDraft();
            draft.hour = schedule.getTime().getHour();
            draft.minute = schedule.getTime().getMinute();
            draft.days.addAll(schedule.getDays());
            draft.type = schedule.getType();
            draft.hill = schedule.getHill();
            return draft;
        }

        public KothSchedule toSchedule() {
            if (days.isEmpty()) throw new IllegalStateException("no days selected");
            List<String> dayStrs = days.stream()
                    .sorted(Comparator.comparingInt(DayOfWeek::getValue))
                    .map(Enum::name)
                    .collect(Collectors.toList());
            return new KothSchedule(formatTime(), dayStrs, type, hill);
        }

        public boolean isValid() {
            return !days.isEmpty();
        }

        public String formatTime() {
            return String.format("%02d:%02d", hour, minute);
        }

        public void adjustHour(int delta) {
            hour = Math.floorMod(hour + delta, 24);
        }

        public void adjustMinute(int delta) {
            minute = Math.floorMod(minute + delta, 60);
        }

        public void toggleDay(DayOfWeek day) {
            if (days.contains(day)) days.remove(day);
            else days.add(day);
        }

        public boolean hasDay(DayOfWeek day) {
            return days.contains(day);
        }

        public void setEveryDay() {
            days.clear();
            days.addAll(EnumSet.allOf(DayOfWeek.class));
        }

        public void setWeekdays() {
            days.clear();
            days.addAll(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
        }

        public void setWeekends() {
            days.clear();
            days.add(DayOfWeek.SATURDAY);
            days.add(DayOfWeek.SUNDAY);
        }

        public void cycleEventType() {
            if (type == KothEvent.KothType.CONQUEST) {
                type = KothEvent.KothType.STANDARD;
                hill = KothHill.SNOW;
            } else if (hill == KothHill.SNOW) {
                hill = KothHill.END;
            } else {
                type = KothEvent.KothType.CONQUEST;
            }
        }

        public String eventLabel() {
            if (type == KothEvent.KothType.CONQUEST) return "Conquest";
            return hill == KothHill.END ? "End KoTH" : "Snow KoTH";
        }

        public String daysLabel() {
            if (days.size() == 7) return "Every day";
            int weekdays = (int) days.stream()
                    .filter(d -> d != DayOfWeek.SATURDAY && d != DayOfWeek.SUNDAY).count();
            int weekends = (int) days.stream()
                    .filter(d -> d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY).count();
            if (weekdays == 5 && weekends == 0) return "Weekdays";
            if (weekdays == 0 && weekends == 2) return "Weekends";
            return days.stream()
                    .sorted(Comparator.comparingInt(DayOfWeek::getValue))
                    .map(d -> d.name().substring(0, 3))
                    .collect(Collectors.joining(", "));
        }

        public KothEvent.KothType getType() { return type; }
        public KothHill getHill() { return hill; }
    }
}
