package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.util.ContestDailyScheduler;
import gg.theapex.core.util.OnlinePopulation;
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
import java.util.logging.Level;
import java.util.stream.Collectors;

public class KothManager {

    private final ApexCore plugin;
    private final List<KothSchedule> schedules = new ArrayList<>();
    private ZoneId scheduleZone = ZoneId.of("Europe/Berlin");

    private KothEvent activeKoth = null;
    private BukkitTask kothTask = null;
    private BukkitTask schedulerTask;

    private String kothRegion = "koth1_cap";
    private String endRegion = "koth1_cap";
    private String dinosaurRegion = "koth_dinosaur_cap";
    private String conquestRegion = "conquest_cap";
    private final List<String> conquestCaps = new ArrayList<>();
    private int conquestDurationMinutes = 30;
    /** If null/empty after load, fall back to {@link KothEvent#buildDisplayName(String)}. */
    private String kothDisplayNameOverride = "Snow KoTH";
    private String endDisplayNameOverride;
    private String dinosaurDisplayNameOverride;
    private String conquestDisplayNameOverride;
    private String citadelRegion = "conquest_zone";
    private String citadelDisplayNameOverride = "Citadel";
    private int citadelWinSeconds = 720;
    private final List<Integer> citadelMilestones = new ArrayList<>(Arrays.asList(180, 420));
    private int citadelBleedGraceSeconds = 90;
    private int citadelEventMaxMinutes = 90;
    private int captureTime = 300;

    private String startAnnounceTitle = "&6&lKOTH HAS BEGUN";
    private String startAnnounceSubtitle = "&f{name} &8| &7{x}, {y}, {z}";
    private boolean startAnnounceChatCoords = true;
    private String startAnnounceCoordsLine = "";

    private KothRewards.Set snowRewardSet = KothRewards.Set.defaultsSnow(6500);
    private KothRewards.Set endRewardSet = KothRewards.Set.defaultsEnd(6500);
    private KothRewards.Set dinosaurRewardSet = KothRewards.Set.defaultsDinosaur(6500);
    private KothRewards.Set conquestRewardSet = KothRewards.Set.defaultsConquest();
    private KothRewards.Set citadelRewardSet = KothRewards.Set.defaultsCitadel();

    private final List<Location> conquestSpawnPoints = new ArrayList<>();
    private final List<Location> citadelSpawnPoints = new ArrayList<>();
    private final List<Location> dinosaurSpawnPoints = new ArrayList<>();
    private final Map<UUID, BukkitTask> pendingTeleports = new HashMap<>();

    public KothManager(ApexCore plugin) {
        this.plugin = plugin;
        loadConfig();
        loadSpawnPoints();
        startScheduler();
    }

    // -----------------------------------------------------------------------
    // Conquest menu-TP spawn points — load from config, fall back to defaults
    // -----------------------------------------------------------------------

    private void loadSpawnPoints() {
        conquestSpawnPoints.clear();
        List<String> saved = plugin.getConfig().getStringList("koth.conquest-spawn-points");
        if (saved.isEmpty()) {
            saved = plugin.getConfig().getStringList("koth.spawn-points");
        }
        if (!saved.isEmpty()) {
            for (String entry : saved) {
                Location loc = parseLocationString(entry);
                if (loc != null) conquestSpawnPoints.add(loc);
            }
        } else {
            World w = Bukkit.getWorld("world");
            if (w != null) {
                conquestSpawnPoints.add(new Location(w, 792.5, 33, 2177.5, 90, 0));
                conquestSpawnPoints.add(new Location(w, 613.5, 33, 2357.5, -180, 0));
                conquestSpawnPoints.add(new Location(w, 434.5, 33, 2176.5, -94, 0));
                conquestSpawnPoints.add(new Location(w, 613.5, 33, 1997.5, -180, 0));
            }
        }

        dinosaurSpawnPoints.clear();
        for (String entry : plugin.getConfig().getStringList("koth.dinosaur-spawn-points")) {
            Location loc = parseLocationString(entry);
            if (loc != null) dinosaurSpawnPoints.add(loc);
        }

        citadelSpawnPoints.clear();
        for (String entry : plugin.getConfig().getStringList("koth.citadel-spawn-points")) {
            Location loc = parseLocationString(entry);
            if (loc != null) citadelSpawnPoints.add(loc);
        }
    }

    public void addConquestSpawnPoint(Location loc) {
        conquestSpawnPoints.add(loc.clone());
        saveConquestSpawnPoints();
    }

    public void clearConquestSpawnPoints() {
        conquestSpawnPoints.clear();
        plugin.getConfig().set("koth.conquest-spawn-points", new ArrayList<>());
        plugin.getConfig().set("koth.spawn-points", null);
        plugin.saveConfig();
    }

    /** 1-based index, same as {@code /koth setconquestspawn list}. */
    public void removeConquestSpawnPoint(int oneBasedIndex) {
        int i = oneBasedIndex - 1;
        if (i < 0 || i >= conquestSpawnPoints.size()) return;
        conquestSpawnPoints.remove(i);
        saveConquestSpawnPoints();
    }

    /** @deprecated use {@link #getConquestSpawnPoints()} */
    public List<Location> getSpawnPoints() {
        return getConquestSpawnPoints();
    }

    /** @deprecated use {@link #addConquestSpawnPoint(Location)} */
    public void addSpawnPoint(Location loc) {
        addConquestSpawnPoint(loc);
    }

    /** @deprecated use {@link #clearConquestSpawnPoints()} */
    public void clearSpawnPoints() {
        clearConquestSpawnPoints();
    }

    /** @deprecated use {@link #removeConquestSpawnPoint(int)} */
    public void removeSpawnPoint(int oneBasedIndex) {
        removeConquestSpawnPoint(oneBasedIndex);
    }

    public List<Location> getConquestSpawnPoints() {
        return conquestSpawnPoints;
    }

    private void saveConquestSpawnPoints() {
        List<String> serialized = new ArrayList<>();
        for (Location loc : conquestSpawnPoints) serialized.add(serializeLocation(loc));
        plugin.getConfig().set("koth.conquest-spawn-points", serialized);
        plugin.getConfig().set("koth.spawn-points", null);
        plugin.saveConfig();
    }

    public void addDinosaurSpawnPoint(Location loc) {
        dinosaurSpawnPoints.add(loc.clone());
        saveDinosaurSpawnPoints();
    }

    public void clearDinosaurSpawnPoints() {
        dinosaurSpawnPoints.clear();
        plugin.getConfig().set("koth.dinosaur-spawn-points", new ArrayList<>());
        plugin.saveConfig();
    }

    /** 1-based index, same as {@code /koth setdinosaurspawn list}. */
    public void removeDinosaurSpawnPoint(int oneBasedIndex) {
        int i = oneBasedIndex - 1;
        if (i < 0 || i >= dinosaurSpawnPoints.size()) return;
        dinosaurSpawnPoints.remove(i);
        saveDinosaurSpawnPoints();
    }

    public List<Location> getDinosaurSpawnPoints() {
        return dinosaurSpawnPoints;
    }

    private void saveDinosaurSpawnPoints() {
        List<String> serialized = new ArrayList<>();
        for (Location loc : dinosaurSpawnPoints) serialized.add(serializeLocation(loc));
        plugin.getConfig().set("koth.dinosaur-spawn-points", serialized);
        plugin.saveConfig();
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
     * Sets {@code koth.dinosaur-region} from the highest-priority WG region at the player's block.
     */
    public boolean setDinosaurRegionFromFeet(Player p) {
        String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
        if (id == null) {
            p.sendMessage(ChatColor.RED + "No WorldGuard region here (excluding __global__). Stand inside the Dinosaur capture poly.");
            return false;
        }
        setDinosaurRegion(id);
        p.sendMessage(ChatColor.GREEN + "Dinosaur KoTH capture zone set to " + ChatColor.WHITE + id);
        return true;
    }

    /**
     * Sets {@code koth.conquest-region} from WG at feet (main / big Conquest zone).
     */
    public boolean setConquestRegionFromFeet(Player p) {
        String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
        if (id == null) {
            p.sendMessage(ChatColor.RED + "No WorldGuard region here (excluding __global__).");
            return false;
        }
        setConquestRegion(id);
        p.sendMessage(ChatColor.DARK_PURPLE + "Conquest main zone set to " + ChatColor.WHITE + id);
        return true;
    }

    /** Appends a small Conquest cap WG region at the player's feet. */
    public boolean addConquestCapFromFeet(Player p) {
        String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
        if (id == null) {
            p.sendMessage(ChatColor.RED + "No WorldGuard region here (excluding __global__).");
            return false;
        }
        if (addConquestCap(id)) {
            p.sendMessage(ChatColor.DARK_PURPLE + "Added Conquest cap " + ChatColor.WHITE + "#"
                    + conquestCaps.size() + " " + ChatColor.DARK_PURPLE + "(" + id + ")");
            return true;
        }
        p.sendMessage(ChatColor.RED + "That region is already a Conquest cap.");
        return false;
    }

    public boolean addConquestCap(String regionId) {
        if (regionId == null || regionId.isEmpty()) return false;
        String lower = regionId.toLowerCase();
        String main = getConquestRegion();
        if (main != null && main.equalsIgnoreCase(regionId)) return false;
        for (String existing : conquestCaps) {
            if (existing != null && existing.equalsIgnoreCase(regionId)) return false;
        }
        conquestCaps.add(regionId);
        saveConquestCaps();
        return true;
    }

    /** Removes from {@code conquest-caps} only (1-based index). Main zone is not in this list. */
    public void removeConquestCap(int oneBasedIndex) {
        int i = oneBasedIndex - 1;
        if (i < 0 || i >= conquestCaps.size()) return;
        conquestCaps.remove(i);
        saveConquestCaps();
    }

    public void clearConquestCaps() {
        conquestCaps.clear();
        saveConquestCaps();
    }

    private void saveConquestCaps() {
        plugin.getConfig().set("koth.conquest-caps", new ArrayList<>(conquestCaps));
        plugin.saveConfig();
    }

    /** Main zone first, then {@code conquest-caps} (deduped). */
    public List<String> getConquestCapRegions() {
        List<String> regions = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String main = getConquestRegion();
        if (main != null && !main.isEmpty()) {
            if (seen.add(main.toLowerCase())) regions.add(main);
        }
        for (String cap : conquestCaps) {
            if (cap != null && !cap.isEmpty() && seen.add(cap.toLowerCase())) {
                regions.add(cap);
            }
        }
        return regions;
    }

    public List<String> getConquestCaps() {
        return conquestCaps;
    }

    public int getConquestDurationMinutes() {
        return conquestDurationMinutes;
    }

    public int getConquestDurationSeconds() {
        return Math.max(60, conquestDurationMinutes * 60);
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
        if (conquestSpawnPoints.isEmpty()) {
            player.sendMessage(ChatColor.RED + "No Conquest spawn points configured. Ask staff to use /koth setconquestspawn add.");
            return;
        }
        teleportWithWarmup(player, conquestSpawnPoints, "Conquest");
    }

    /** Citadel-only: warmup teleport; falls back to Conquest spawn points when Citadel list is empty. */
    public void teleportToCitadel(Player player) {
        if (plugin.getCombatManager() != null && plugin.getCombatManager().blockCombatTeleport(player)) {
            return;
        }
        if (!isRunning() || activeKoth == null || activeKoth.getType() != KothEvent.KothType.CITADEL) {
            player.sendMessage(ChatColor.RED + "Citadel is not active right now.");
            return;
        }
        List<Location> points = !citadelSpawnPoints.isEmpty() ? citadelSpawnPoints : conquestSpawnPoints;
        if (points.isEmpty()) {
            player.sendMessage(ChatColor.RED + "No Citadel spawn points configured. Ask staff to set citadel or conquest spawns.");
            return;
        }
        teleportWithWarmup(player, points, "Citadel");
    }

    /** Dinosaur KoTH-only: warmup teleport while that standard hill is live. */
    public void teleportToDinosaur(Player player) {
        if (plugin.getCombatManager() != null && plugin.getCombatManager().blockCombatTeleport(player)) {
            return;
        }
        if (!isRunning() || activeKoth == null
                || activeKoth.getType() != KothEvent.KothType.STANDARD
                || activeKoth.getHill() != KothHill.DINOSAUR) {
            player.sendMessage(ChatColor.RED + "Dinosaur KoTH is not active right now.");
            return;
        }
        if (dinosaurSpawnPoints.isEmpty()) {
            player.sendMessage(ChatColor.RED + "No Dinosaur KoTH spawn points configured. Ask staff to use /koth setdinosaurspawn add.");
            return;
        }
        teleportWithWarmup(player, dinosaurSpawnPoints, "Dinosaur KoTH");
    }

    private void teleportWithWarmup(Player player, List<Location> spawnPoints, String eventLabel) {
        if (pendingTeleports.containsKey(player.getUniqueId())) {
            pendingTeleports.get(player.getUniqueId()).cancel();
            pendingTeleports.remove(player.getUniqueId());
        }

        player.sendMessage(ChatColor.YELLOW + "Teleporting to " + eventLabel + " in "
                + ChatColor.RED + "5 seconds" + ChatColor.YELLOW + "... Do not move!");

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
                    Location randomSpawn = spawnPoints.get(
                            ThreadLocalRandom.current().nextInt(spawnPoints.size()));
                    player.teleport(randomSpawn);
                    player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
                    player.sendMessage(ChatColor.GREEN + "Teleported to " + eventLabel + "!");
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
        if (isRunning()) {
            stopKoth();
        } else {
            if (kothTask != null) {
                kothTask.cancel();
                kothTask = null;
            }
            activeKoth = null;
        }

        int time;
        if (type == KothEvent.KothType.CONQUEST) {
            time = getConquestDurationSeconds();
        } else if (type == KothEvent.KothType.CITADEL) {
            time = getCitadelWinSeconds();
        } else {
            time = captureTime;
        }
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

    public void startCitadel() {
        startEvent(KothEvent.KothType.CITADEL);
    }

    public void stopKoth() {
        if (activeKoth != null) {
            try {
                activeKoth.onStop();
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "[KoTH] onStop failed", e);
            }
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
                if (type == KothEvent.KothType.CONQUEST) return "&d&lACTIVE NOW!";
                if (type == KothEvent.KothType.CITADEL) return "&6&lACTIVE NOW!";
                return "&a&lACTIVE NOW!";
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

        LocalDateTime now = LocalDateTime.now(scheduleZone);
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
        this.dinosaurRegion = section.getString("dinosaur-region", "koth_dinosaur_cap");
        this.conquestRegion = section.getString("conquest-region", kothRegion);
        this.conquestDurationMinutes = section.getInt("conquest-duration-minutes", 30);
        this.citadelRegion = section.getString("citadel-region", "conquest_zone");
        this.citadelWinSeconds = section.getInt("citadel-win-seconds", 720);
        this.citadelBleedGraceSeconds = section.getInt("citadel-bleed-grace-seconds", 90);
        this.citadelEventMaxMinutes = section.getInt("citadel-event-max-minutes", 90);
        this.scheduleZone = ContestDailyScheduler.parseZone(section.getString("timezone", "Europe/Berlin"));
        citadelMilestones.clear();
        List<Integer> milestoneList = section.getIntegerList("citadel-milestones");
        if (milestoneList != null && !milestoneList.isEmpty()) {
            citadelMilestones.addAll(milestoneList);
        } else {
            citadelMilestones.add(180);
            citadelMilestones.add(420);
        }
        this.captureTime    = section.getInt("capture-time", 300);

        conquestCaps.clear();
        List<String> capList = section.getStringList("conquest-caps");
        if (capList != null) {
            for (String cap : capList) {
                if (cap != null && !cap.trim().isEmpty()) conquestCaps.add(cap.trim());
            }
        }
        String dn = section.getString("display-name", "Snow KoTH");
        if (dn != null) dn = dn.trim();
        this.kothDisplayNameOverride = (dn == null || dn.isEmpty()) ? null : dn;
        String endDn = section.getString("end-display-name", "End KoTH");
        if (endDn != null) endDn = endDn.trim();
        this.endDisplayNameOverride = (endDn == null || endDn.isEmpty()) ? null : endDn;
        String dinoDn = section.getString("dinosaur-display-name", "Dinosaur KoTH");
        if (dinoDn != null) dinoDn = dinoDn.trim();
        this.dinosaurDisplayNameOverride = (dinoDn == null || dinoDn.isEmpty()) ? null : dinoDn;
        String conqDn = section.getString("conquest-display-name", "Conquest");
        if (conqDn != null) conqDn = conqDn.trim();
        this.conquestDisplayNameOverride = (conqDn == null || conqDn.isEmpty()) ? null : conqDn;
        String citDn = section.getString("citadel-display-name", "Citadel");
        if (citDn != null) citDn = citDn.trim();
        this.citadelDisplayNameOverride = (citDn == null || citDn.isEmpty()) ? null : citDn;

        ConfigurationSection startAnnounce = section.getConfigurationSection("start-announce");
        if (startAnnounce != null) {
            this.startAnnounceTitle = startAnnounce.getString("title", "&6&lKOTH &8» &aNow Live");
            this.startAnnounceSubtitle = startAnnounce.getString("subtitle", "&f{name} &8· &7{x}, {y}, {z}");
            this.startAnnounceChatCoords = startAnnounce.getBoolean("chat-coords", true);
            String coordsLine = startAnnounce.getString("coords-line", "");
            this.startAnnounceCoordsLine = coordsLine != null ? coordsLine : "";
        } else {
            this.startAnnounceTitle = "&6&lKOTH &8» &aNow Live";
            this.startAnnounceSubtitle = "&f{name} &8· &7{x}, {y}, {z}";
            this.startAnnounceChatCoords = true;
            this.startAnnounceCoordsLine = "";
        }

        loadRewards(section);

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

            if (typeObj != null) {
                String typeStr = String.valueOf(typeObj);
                if (typeStr.equalsIgnoreCase("CONQUEST")) {
                    parsedType = KothEvent.KothType.CONQUEST;
                } else if (typeStr.equalsIgnoreCase("CITADEL")) {
                    parsedType = KothEvent.KothType.CITADEL;
                }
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
    }

    private void loadRewards(ConfigurationSection section) {
        double legacyFirst = plugin.getConfig().getDouble("economy.koth-win-payout", 6500.0);
        KothRewards.Set snowDefaults = KothRewards.Set.defaultsSnow(legacyFirst);
        KothRewards.Set endDefaults = KothRewards.Set.defaultsEnd(legacyFirst);
        KothRewards.Set conquestDefaults = KothRewards.Set.defaultsConquest();
        KothRewards.Set citadelDefaults = KothRewards.Set.defaultsCitadel();

        ConfigurationSection rewardsRoot = section != null ? section.getConfigurationSection("rewards") : null;
        KothRewards.Set dinosaurDefaults = KothRewards.Set.defaultsDinosaur(legacyFirst);

        if (rewardsRoot == null) {
            snowRewardSet = snowDefaults;
            endRewardSet = endDefaults;
            dinosaurRewardSet = dinosaurDefaults;
            conquestRewardSet = conquestDefaults;
            citadelRewardSet = citadelDefaults;
            return;
        }

        ConfigurationSection legacyKoth = rewardsRoot.getConfigurationSection("koth");
        ConfigurationSection snowSection = rewardsRoot.getConfigurationSection("snow");
        if (snowSection == null) {
            snowSection = rewardsRoot.getConfigurationSection("colosseum");
        }
        if (snowSection == null && legacyKoth != null) {
            snowSection = legacyKoth;
        }
        snowRewardSet = KothRewards.Set.load(snowSection, snowDefaults);

        ConfigurationSection endSection = rewardsRoot.getConfigurationSection("end");
        endRewardSet = KothRewards.Set.load(endSection, endDefaults);

        ConfigurationSection dinosaurSection = rewardsRoot.getConfigurationSection("dinosaur");
        dinosaurRewardSet = KothRewards.Set.load(dinosaurSection, dinosaurDefaults);

        conquestRewardSet = KothRewards.Set.load(rewardsRoot.getConfigurationSection("conquest"), conquestDefaults);
        citadelRewardSet = KothRewards.Set.load(rewardsRoot.getConfigurationSection("citadel"), citadelDefaults);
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

    public KothRewards.Set getCitadelRewards() {
        return citadelRewardSet;
    }

    public KothRewards.Set getDinosaurRewards() {
        return dinosaurRewardSet;
    }

    public KothRewards.Set getRewardsForHill(KothHill hill) {
        if (hill == KothHill.END) return endRewardSet;
        if (hill == KothHill.DINOSAUR) return dinosaurRewardSet;
        return snowRewardSet;
    }

    public KothRewards.Set getRewards(KothRewards.Mode mode) {
        if (mode == KothRewards.Mode.CONQUEST) return conquestRewardSet;
        if (mode == KothRewards.Mode.CITADEL) return citadelRewardSet;
        if (mode == KothRewards.Mode.END) return endRewardSet;
        if (mode == KothRewards.Mode.DINOSAUR) return dinosaurRewardSet;
        return snowRewardSet;
    }

    public void saveRewards(KothRewards.Mode mode, KothRewards.Set set) {
        if (set == null) return;
        KothRewards.Set copy = set.copy();
        switch (mode) {
            case CONQUEST:
                conquestRewardSet = copy;
                break;
            case CITADEL:
                citadelRewardSet = copy;
                break;
            case END:
                endRewardSet = copy;
                break;
            case DINOSAUR:
                dinosaurRewardSet = copy;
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
            case CITADEL:
                key = "citadel";
                break;
            case END:
                key = "end";
                break;
            case DINOSAUR:
                key = "dinosaur";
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
                ZonedDateTime zoned = ZonedDateTime.now(scheduleZone);
                LocalTime now = zoned.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
                DayOfWeek today = zoned.getDayOfWeek();

                for (KothSchedule schedule : schedules) {
                    if (schedule.shouldStart(now, today)) {
                        if (OnlinePopulation.allow(plugin, "KOTH")) {
                            startEvent(schedule.getType(), schedule.getHill());
                        }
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

    public void setCitadelRegion(String region) {
        this.citadelRegion = region;
        plugin.getConfig().set("koth.citadel-region", region);
        plugin.saveConfig();
    }

    public boolean setCitadelRegionFromFeet(Player p) {
        String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
        if (id == null) {
            p.sendMessage(ChatColor.RED + "No WorldGuard region here (excluding __global__).");
            return false;
        }
        setCitadelRegion(id);
        p.sendMessage(ChatColor.GOLD + "Citadel zone set to " + ChatColor.WHITE + id);
        return true;
    }

    public void setEndRegion(String region) {
        this.endRegion = region;
        plugin.getConfig().set("koth.end-region", region);
        plugin.saveConfig();
    }

    public void setDinosaurRegion(String region) {
        this.dinosaurRegion = region;
        plugin.getConfig().set("koth.dinosaur-region", region);
        plugin.saveConfig();
    }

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
            } else if (schedule.getType() == KothEvent.KothType.CITADEL) {
                entry.put("type", "CITADEL");
            } else if (schedule.getHill() == KothHill.END) {
                entry.put("hill", "end");
            } else if (schedule.getHill() == KothHill.DINOSAUR) {
                entry.put("hill", "dinosaur");
            }
            serialized.add(entry);
        }
        plugin.getConfig().set("koth.schedules", serialized);
        plugin.saveConfig();
    }
    public List<KothSchedule> getSchedules() { return schedules; }

    /** Wall-clock zone for schedule matching (default Europe/Berlin). */
    public ZoneId getScheduleZone() { return scheduleZone; }
    public int getCaptureTimeSeconds() { return captureTime; }

    /** Editor: persists {@code koth.capture-time} (consecutive-hold seconds to win). */
    public void setCaptureTimeSeconds(int seconds) {
        this.captureTime = Math.max(30, seconds);
        plugin.getConfig().set("koth.capture-time", this.captureTime);
        plugin.saveConfig();
    }

    /** Editor: persists {@code koth.conquest-duration-minutes} (timed match length). */
    public void setConquestDurationMinutes(int minutes) {
        this.conquestDurationMinutes = Math.max(1, minutes);
        plugin.getConfig().set("koth.conquest-duration-minutes", this.conquestDurationMinutes);
        plugin.saveConfig();
    }

    public int getAutoCancelMinutes() {
        return plugin.getConfig().getInt("koth.auto-cancel-minutes", 55);
    }

    /** Editor: persists {@code koth.auto-cancel-minutes} (0 = never auto-cancel). */
    public void setAutoCancelMinutes(int minutes) {
        plugin.getConfig().set("koth.auto-cancel-minutes", Math.max(0, minutes));
        plugin.saveConfig();
    }

    public String getStartAnnounceTitle() {
        return startAnnounceTitle != null ? startAnnounceTitle : "&6&lKOTH HAS BEGUN";
    }

    public String getStartAnnounceSubtitle() {
        return startAnnounceSubtitle != null ? startAnnounceSubtitle : "&f{name} &8| &7{x}, {y}, {z}";
    }

    public boolean isStartAnnounceChatCoords() {
        return startAnnounceChatCoords;
    }

    public String getStartAnnounceCoordsLineTemplate() {
        return startAnnounceCoordsLine != null ? startAnnounceCoordsLine : "";
    }

    public void setStartAnnounceTitle(String title) {
        this.startAnnounceTitle = (title == null || title.trim().isEmpty())
                ? "&6&lKOTH HAS BEGUN" : title.trim();
        plugin.getConfig().set("koth.start-announce.title", this.startAnnounceTitle);
        plugin.saveConfig();
    }

    public void setStartAnnounceSubtitle(String subtitle) {
        this.startAnnounceSubtitle = (subtitle == null || subtitle.trim().isEmpty())
                ? "&f{name} &8| &7{x}, {y}, {z}" : subtitle.trim();
        plugin.getConfig().set("koth.start-announce.subtitle", this.startAnnounceSubtitle);
        plugin.saveConfig();
    }

    public void setStartAnnounceChatCoords(boolean enabled) {
        this.startAnnounceChatCoords = enabled;
        plugin.getConfig().set("koth.start-announce.chat-coords", enabled);
        plugin.saveConfig();
    }

    public void setStartAnnounceCoordsLine(String line) {
        this.startAnnounceCoordsLine = line != null ? line : "";
        plugin.getConfig().set("koth.start-announce.coords-line", this.startAnnounceCoordsLine);
        plugin.saveConfig();
    }

    /** Fills {@code {name}}, {@code {x}}, {@code {y}}, {@code {z}} in a start-announce template. */
    public String fillStartAnnounceTemplate(String template, String name, int x, int y, int z) {
        if (template == null) return "";
        return template
                .replace("{name}", name != null ? name : "")
                .replace("{x}", String.valueOf(x))
                .replace("{y}", String.valueOf(y))
                .replace("{z}", String.valueOf(z));
    }

    public String getKothRegion() { return kothRegion; }
    public String getEndRegion() { return (endRegion != null && !endRegion.isEmpty()) ? endRegion : kothRegion; }
    public String getDinosaurRegion() { return (dinosaurRegion != null && !dinosaurRegion.isEmpty()) ? dinosaurRegion : kothRegion; }
    public String getConquestRegion() { return (conquestRegion != null && !conquestRegion.isEmpty()) ? conquestRegion : kothRegion; }
    public String getCitadelRegion() {
        return (citadelRegion != null && !citadelRegion.isEmpty()) ? citadelRegion : "conquest_zone";
    }

    public int getCitadelWinSeconds() { return Math.max(60, citadelWinSeconds); }
    public int getCitadelBleedGraceSeconds() { return Math.max(0, citadelBleedGraceSeconds); }
    public int getCitadelEventMaxSeconds() { return Math.max(60, citadelEventMaxMinutes * 60); }
    public List<Integer> getCitadelMilestones() { return citadelMilestones; }
    public List<Location> getCitadelSpawnPoints() { return citadelSpawnPoints; }

    public String getRegionForHill(KothHill hill) {
        if (hill == KothHill.END) return getEndRegion();
        if (hill == KothHill.DINOSAUR) return getDinosaurRegion();
        return kothRegion;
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
        if (hill == KothHill.DINOSAUR) {
            if (dinosaurDisplayNameOverride != null && !dinosaurDisplayNameOverride.isEmpty()) {
                return ChatUtil.color(dinosaurDisplayNameOverride);
            }
            return KothEvent.buildDisplayName(getDinosaurRegion());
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

    /** Clean player-facing label for the configured Citadel region. */
    public String getCitadelDisplayName() {
        if (citadelDisplayNameOverride != null && !citadelDisplayNameOverride.isEmpty()) {
            return ChatUtil.color(citadelDisplayNameOverride);
        }
        return KothEvent.buildDisplayName(getCitadelRegion());
    }

    /** Config value with {@code &} codes, or empty if the region fallback is in use. */
    public String getRawDisplayNameForHill(KothHill hill) {
        if (hill == KothHill.END) {
            return endDisplayNameOverride != null ? endDisplayNameOverride : "";
        }
        if (hill == KothHill.DINOSAUR) {
            return dinosaurDisplayNameOverride != null ? dinosaurDisplayNameOverride : "";
        }
        return kothDisplayNameOverride != null ? kothDisplayNameOverride : "";
    }

    public String getRawConquestDisplayName() {
        return conquestDisplayNameOverride != null ? conquestDisplayNameOverride : "";
    }

    public String getRawCitadelDisplayName() {
        return citadelDisplayNameOverride != null ? citadelDisplayNameOverride : "";
    }

    /**
     * Editor: persists the player-facing hill name. Blank / {@code reset} restores the stock label.
     * Live events keep the name they started with until the next start.
     */
    public void setDisplayNameForHill(KothHill hill, String name) {
        String stored = normalizeDisplayName(name);
        if (hill == KothHill.END) {
            if (stored == null) stored = "End KoTH";
            this.endDisplayNameOverride = stored;
            plugin.getConfig().set("koth.end-display-name", stored);
        } else if (hill == KothHill.DINOSAUR) {
            if (stored == null) stored = "Dinosaur KoTH";
            this.dinosaurDisplayNameOverride = stored;
            plugin.getConfig().set("koth.dinosaur-display-name", stored);
        } else {
            if (stored == null) stored = "Snow KoTH";
            this.kothDisplayNameOverride = stored;
            plugin.getConfig().set("koth.display-name", stored);
        }
        plugin.saveConfig();
    }

    public void setConquestDisplayName(String name) {
        String stored = normalizeDisplayName(name);
        if (stored == null) stored = "Conquest";
        this.conquestDisplayNameOverride = stored;
        plugin.getConfig().set("koth.conquest-display-name", stored);
        plugin.saveConfig();
    }

    public void setCitadelDisplayName(String name) {
        String stored = normalizeDisplayName(name);
        if (stored == null) stored = "Citadel";
        this.citadelDisplayNameOverride = stored;
        plugin.getConfig().set("koth.citadel-display-name", stored);
        plugin.saveConfig();
    }

    private static String normalizeDisplayName(String name) {
        if (name == null) return null;
        String trimmed = name.trim();
        return trimmed.isEmpty() ? null : trimmed;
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
            if (type == KothEvent.KothType.CITADEL) {
                type = KothEvent.KothType.STANDARD;
                hill = KothHill.SNOW;
            } else if (type == KothEvent.KothType.CONQUEST) {
                type = KothEvent.KothType.CITADEL;
            } else if (hill == KothHill.SNOW) {
                hill = KothHill.END;
            } else if (hill == KothHill.END) {
                hill = KothHill.DINOSAUR;
            } else {
                type = KothEvent.KothType.CONQUEST;
            }
        }

        public String eventLabel() {
            if (type == KothEvent.KothType.CITADEL) return "Citadel";
            if (type == KothEvent.KothType.CONQUEST) return "Conquest";
            if (hill == KothHill.END) return "End KoTH";
            if (hill == KothHill.DINOSAUR) return "Dinosaur KoTH";
            return "Snow KoTH";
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