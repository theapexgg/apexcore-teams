package gg.theapex.core.managers;

import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import gg.theapex.core.ApexCore;
import net.minecraft.server.v1_8_R3.MinecraftServer;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.CraftServer;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Daily occupancy / combat rollups for the staff ops dashboard on theapex.gg.
 * Unique-join history starts the day this ships; kills and new players backfill ~90 days.
 */
public class AnalyticsManager {

    public static final String LIVE_DOC_ID = "analytics_live";
    public static final String BACKFILL_DOC_ID = "analytics_backfill";
    public static final int BACKFILL_VERSION = 1;

    private static final String KIND_JOIN = "join";
    private static final String KIND_NEW = "new";
    private static final String KIND_KILLER = "killer";
    private static final int HOURS = 24;
    private static final int BACKFILL_BATCH = 200;

    private final ApexCore plugin;
    private final Set<UUID> joinUniques = ConcurrentHashMap.newKeySet();
    private final Set<UUID> newUniques = ConcurrentHashMap.newKeySet();
    private final Set<UUID> killerUniques = ConcurrentHashMap.newKeySet();

    private volatile boolean ready;
    private String dayId = "";
    private int uniqueJoins;
    private int newPlayers;
    private int peakOnline;
    private long playtimeSeconds;
    private int kills;
    private int deaths;
    private int votes;
    private int uniqueKillers;
    private int crateOpens;
    private int kitClaims;
    private int eventsStarted;
    private int kothStarts;
    private long onlineSum;
    private int onlineSamples;
    private double tpsMin = 20.0D;
    private double tpsSum;
    private int tpsSamples;
    private final int[] onlineHours = new int[HOURS];
    private boolean tpsSeen;
    private volatile int lastOnline;
    private long lastPruneAt;

    private BukkitTask sampleTask;
    private BukkitTask flushTask;

    public AnalyticsManager(ApexCore plugin) {
        this.plugin = plugin;
        if (!isEnabled()) return;
        plugin.getMongoManager().executeIo(new Runnable() {
            @Override
            public void run() {
                try {
                    ensureIndexes();
                    loadToday();
                    ready = true;
                    plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
                        @Override
                        public void run() {
                            startTasks();
                        }
                    });
                    maybeBackfill();
                    plugin.getLogger().info("[Analytics] Daily rollups ready for " + dayId + ".");
                } catch (Exception e) {
                    plugin.getLogger().log(Level.WARNING, "[Analytics] Failed to start.", e);
                }
            }
        });
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("analytics.enabled", true)
                && plugin.getMongoManager() != null
                && plugin.getMongoManager().isConnected();
    }

    public void shutdown() {
        ready = false;
        if (sampleTask != null) sampleTask.cancel();
        if (flushTask != null) flushTask.cancel();
        if (!isEnabled() || plugin.isMongoWritesSuspended()) return;
        try {
            flushNow();
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "[Analytics] Final flush failed.", e);
        }
    }

    public synchronized void recordJoin(UUID uuid, boolean firstJoin) {
        if (!ready || uuid == null) return;
        rolloverIfNeeded();
        if (joinUniques.add(uuid)) {
            uniqueJoins++;
            persistUnique(KIND_JOIN, uuid);
        }
        if (firstJoin && newUniques.add(uuid)) {
            newPlayers++;
            persistUnique(KIND_NEW, uuid);
        }
    }

    public synchronized void recordCountedKill(UUID killer) {
        if (!ready) return;
        rolloverIfNeeded();
        kills++;
        deaths++;
        if (killer != null && killerUniques.add(killer)) {
            uniqueKillers++;
            persistUnique(KIND_KILLER, killer);
        }
    }

    public synchronized void recordVote() {
        if (!ready) return;
        rolloverIfNeeded();
        votes++;
    }

    public synchronized void recordCrateOpen() {
        if (!ready) return;
        rolloverIfNeeded();
        crateOpens++;
    }

    public synchronized void recordKitClaim() {
        if (!ready) return;
        rolloverIfNeeded();
        kitClaims++;
    }

    public synchronized void recordEventStart() {
        if (!ready) return;
        rolloverIfNeeded();
        eventsStarted++;
    }

    public synchronized void recordKothStart() {
        if (!ready) return;
        rolloverIfNeeded();
        kothStarts++;
    }

    private void startTasks() {
        final ApexCore plug = plugin;
        long sampleTicks = Math.max(20L, plug.getConfig().getInt("analytics.sample-seconds", 60) * 20L);
        long flushTicks = Math.max(20L, plug.getConfig().getInt("analytics.flush-seconds", 30) * 20L);
        sampleTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!plug.isEnabled()) {
                    cancel();
                    return;
                }
                sampleMainThread();
            }
        }.runTaskTimer(plug, 20L, sampleTicks);
        flushTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!plug.isEnabled()) {
                    cancel();
                    return;
                }
                try {
                    flushNow();
                    pruneUniques();
                } catch (Exception e) {
                    plug.getLogger().log(Level.WARNING, "[Analytics] Flush failed.", e);
                }
            }
        }.runTaskTimerAsynchronously(plug, flushTicks, flushTicks);
        sampleMainThread();
    }

    private synchronized void sampleMainThread() {
        if (!ready || plugin.isMongoWritesSuspended()) return;
        rolloverIfNeeded();
        int online = Bukkit.getOnlinePlayers().size();
        lastOnline = online;
        if (online > peakOnline) peakOnline = online;
        onlineSum += online;
        onlineSamples++;
        playtimeSeconds += (long) online * Math.max(1, plugin.getConfig().getInt("analytics.sample-seconds", 60));
        int hour = ZonedDateTime.now(zone()).getHour();
        if (hour >= 0 && hour < HOURS && online > onlineHours[hour]) {
            onlineHours[hour] = online;
        }
        double tps = currentTps();
        if (!tpsSeen || tps < tpsMin) tpsMin = tps;
        tpsSum += tps;
        tpsSamples++;
        tpsSeen = true;
    }

    private synchronized void rolloverIfNeeded() {
        String today = currentDayId();
        if (today.equals(dayId)) return;
        final Document snap = buildDailyDoc();
        final String previous = dayId;
        resetDay(today);
        if (previous != null && !previous.isEmpty() && snap != null) {
            plugin.getMongoManager().executeIo(new Runnable() {
                @Override
                public void run() {
                    replaceDaily(previous, snap);
                }
            });
        }
    }

    private void resetDay(String today) {
        dayId = today;
        joinUniques.clear();
        newUniques.clear();
        killerUniques.clear();
        uniqueJoins = 0;
        newPlayers = 0;
        peakOnline = 0;
        playtimeSeconds = 0L;
        kills = 0;
        deaths = 0;
        votes = 0;
        uniqueKillers = 0;
        crateOpens = 0;
        kitClaims = 0;
        eventsStarted = 0;
        kothStarts = 0;
        onlineSum = 0L;
        onlineSamples = 0;
        tpsMin = 20.0D;
        tpsSum = 0.0D;
        tpsSamples = 0;
        tpsSeen = false;
        for (int i = 0; i < HOURS; i++) onlineHours[i] = 0;
    }

    private void loadToday() {
        String today = currentDayId();
        resetDay(today);
        MongoCollection<Document> daily = dailyCollection();
        MongoCollection<Document> uniques = uniqueCollection();
        if (daily != null) {
            Document doc = daily.find(Filters.eq("_id", today)).first();
            if (doc != null) applyDaily(doc);
        }
        if (uniques != null) {
            for (Document doc : uniques.find(Filters.eq("day", today))) {
                String kind = doc.getString("kind");
                UUID uuid = parseUuid(doc.getString("uuid"));
                if (uuid == null) continue;
                if (KIND_JOIN.equals(kind)) joinUniques.add(uuid);
                else if (KIND_NEW.equals(kind)) newUniques.add(uuid);
                else if (KIND_KILLER.equals(kind)) killerUniques.add(uuid);
            }
            uniqueJoins = Math.max(uniqueJoins, joinUniques.size());
            newPlayers = Math.max(newPlayers, newUniques.size());
            uniqueKillers = Math.max(uniqueKillers, killerUniques.size());
        }
    }

    private void applyDaily(Document doc) {
        uniqueJoins = intVal(doc, "uniqueJoins");
        newPlayers = intVal(doc, "newPlayers");
        peakOnline = intVal(doc, "peakOnline");
        playtimeSeconds = longVal(doc, "playtimeSeconds");
        kills = intVal(doc, "kills");
        deaths = intVal(doc, "deaths");
        votes = intVal(doc, "votes");
        uniqueKillers = intVal(doc, "uniqueKillers");
        crateOpens = intVal(doc, "crateOpens");
        kitClaims = intVal(doc, "kitClaims");
        eventsStarted = intVal(doc, "eventsStarted");
        kothStarts = intVal(doc, "kothStarts");
        onlineSum = longVal(doc, "onlineSum");
        onlineSamples = intVal(doc, "onlineSamples");
        tpsMin = doubleVal(doc, "tpsMin", 20.0D);
        tpsSum = doubleVal(doc, "tpsSum", 0.0D);
        tpsSamples = intVal(doc, "tpsSamples");
        tpsSeen = tpsSamples > 0;
        Object hours = doc.get("onlineHours");
        if (hours instanceof List) {
            List<?> list = (List<?>) hours;
            for (int i = 0; i < HOURS && i < list.size(); i++) {
                Object v = list.get(i);
                onlineHours[i] = v instanceof Number ? ((Number) v).intValue() : 0;
            }
        }
    }

    private synchronized Document buildDailyDoc() {
        if (dayId == null || dayId.isEmpty()) return null;
        List<Integer> hours = new ArrayList<Integer>(HOURS);
        for (int i = 0; i < HOURS; i++) hours.add(onlineHours[i]);
        double avgTps = tpsSamples > 0 ? tpsSum / (double) tpsSamples : 20.0D;
        double avgOnline = onlineSamples > 0 ? (double) onlineSum / (double) onlineSamples : 0.0D;
        return new Document("_id", dayId)
                .append("uniqueJoins", uniqueJoins)
                .append("newPlayers", newPlayers)
                .append("returning", Math.max(0, uniqueJoins - newPlayers))
                .append("peakOnline", peakOnline)
                .append("avgOnline", avgOnline)
                .append("onlineSum", onlineSum)
                .append("onlineSamples", onlineSamples)
                .append("playtimeSeconds", playtimeSeconds)
                .append("kills", kills)
                .append("deaths", deaths)
                .append("votes", votes)
                .append("uniqueKillers", uniqueKillers)
                .append("crateOpens", crateOpens)
                .append("kitClaims", kitClaims)
                .append("eventsStarted", eventsStarted)
                .append("kothStarts", kothStarts)
                .append("tpsMin", tpsMin)
                .append("tpsAvg", avgTps)
                .append("tpsSum", tpsSum)
                .append("tpsSamples", tpsSamples)
                .append("onlineHours", hours)
                .append("backfill", false)
                .append("updatedAt", System.currentTimeMillis());
    }

    private synchronized Document buildLiveDoc() {
        double tps = tpsSamples > 0 ? tpsSum / (double) tpsSamples : currentTps();
        double avgOnline = onlineSamples > 0 ? (double) onlineSum / (double) onlineSamples : lastOnline;
        return new Document("_id", LIVE_DOC_ID)
                .append("online", lastOnline)
                .append("tps", tps)
                .append("tpsMin", tpsMin)
                .append("uniqueJoinsToday", uniqueJoins)
                .append("newPlayersToday", newPlayers)
                .append("peakOnlineToday", peakOnline)
                .append("avgOnlineToday", avgOnline)
                .append("killsToday", kills)
                .append("crateOpensToday", crateOpens)
                .append("kitClaimsToday", kitClaims)
                .append("day", dayId)
                .append("updatedAt", System.currentTimeMillis());
    }

    private void flushNow() {
        if (plugin.isMongoWritesSuspended()) return;
        Document daily = buildDailyDoc();
        if (daily != null) replaceDaily(dayId, daily);
        MongoCollection<Document> meta = plugin.getMongoManager().getServerMetaCollection();
        if (meta != null) {
            meta.replaceOne(Filters.eq("_id", LIVE_DOC_ID), buildLiveDoc(), new ReplaceOptions().upsert(true));
        }
    }

    private void replaceDaily(String id, Document doc) {
        MongoCollection<Document> daily = dailyCollection();
        if (daily == null || id == null || doc == null) return;
        daily.replaceOne(Filters.eq("_id", id), doc, new ReplaceOptions().upsert(true));
    }

    private void persistUnique(final String kind, final UUID uuid) {
        final String day = dayId;
        plugin.getMongoManager().executeIo(new Runnable() {
            @Override
            public void run() {
                MongoCollection<Document> uniques = uniqueCollection();
                if (uniques == null || uuid == null) return;
                String id = day + "|" + kind + "|" + uuid.toString();
                try {
                    uniques.insertOne(new Document("_id", id)
                            .append("day", day)
                            .append("kind", kind)
                            .append("uuid", uuid.toString())
                            .append("createdAt", new java.util.Date()));
                } catch (MongoWriteException ex) {
                    if (ex.getError().getCode() != 11000) {
                        plugin.getLogger().warning("[Analytics] Unique insert failed: " + ex.getMessage());
                    }
                } catch (Exception e) {
                    plugin.getLogger().warning("[Analytics] Unique insert failed: " + e.getMessage());
                }
            }
        });
    }

    private void ensureIndexes() {
        MongoCollection<Document> uniques = uniqueCollection();
        if (uniques != null) {
            uniques.createIndex(Indexes.ascending("day"));
            uniques.createIndex(Indexes.ascending("kind"));
        }
        MongoCollection<Document> killsCol = plugin.getMongoManager().getKillDeathHistoryCollection();
        if (killsCol != null) {
            killsCol.createIndex(Indexes.ascending("createdAt"));
            killsCol.createIndex(Indexes.compoundIndex(
                    Indexes.ascending("counted"),
                    Indexes.ascending("createdAt")));
        }
        MongoCollection<Document> players = plugin.getMongoManager().getPlayerCollection();
        if (players != null) {
            players.createIndex(Indexes.ascending("firstJoinAt"));
        }
    }

    private void pruneUniques() {
        long now = System.currentTimeMillis();
        if (now - lastPruneAt < 6L * 60L * 60L * 1000L) return;
        lastPruneAt = now;
        int keepDays = Math.max(30, plugin.getConfig().getInt("analytics.unique-retention-days", 400));
        String cutoff = LocalDate.now(zone()).minusDays(keepDays).toString();
        MongoCollection<Document> uniques = uniqueCollection();
        if (uniques == null) return;
        uniques.deleteMany(Filters.lt("day", cutoff));
    }

    private void maybeBackfill() {
        MongoCollection<Document> meta = plugin.getMongoManager().getServerMetaCollection();
        if (meta == null) return;
        Document state = meta.find(Filters.eq("_id", BACKFILL_DOC_ID)).first();
        int version = state == null ? 0 : intVal(state, "version");
        if (version >= BACKFILL_VERSION) return;
        int days = Math.max(1, plugin.getConfig().getInt("analytics.backfill-days", 90));
        ZoneId zone = zone();
        LocalDate today = LocalDate.now(zone);
        LocalDate start = today.minusDays(days);
        long startMs = start.atStartOfDay(zone).toInstant().toEpochMilli();
        long todayMs = today.atStartOfDay(zone).toInstant().toEpochMilli();

        Map<String, int[]> buckets = new HashMap<String, int[]>();
        Map<String, Set<String>> killersByDay = new HashMap<String, Set<String>>();

        MongoCollection<Document> players = plugin.getMongoManager().getPlayerCollection();
        if (players != null) {
            for (Document doc : players.find(Filters.and(
                    Filters.gte("firstJoinAt", startMs),
                    Filters.lt("firstJoinAt", todayMs)
            )).projection(new Document("firstJoinAt", 1))) {
                String day = dayOf(longVal(doc, "firstJoinAt"), zone);
                if (day == null) continue;
                int[] row = bucket(buckets, day);
                row[0]++;
            }
        }

        MongoCollection<Document> history = plugin.getMongoManager().getKillDeathHistoryCollection();
        if (history != null) {
            for (Document doc : history.find(Filters.and(
                    Filters.eq("counted", true),
                    Filters.gte("createdAt", startMs),
                    Filters.lt("createdAt", todayMs)
            )).projection(new Document("createdAt", 1).append("killerUuid", 1))) {
                String day = dayOf(longVal(doc, "createdAt"), zone);
                if (day == null) continue;
                int[] row = bucket(buckets, day);
                row[2]++;
                String killer = doc.getString("killerUuid");
                if (killer != null && !killer.isEmpty()) {
                    row[1]++;
                    Set<String> set = killersByDay.get(day);
                    if (set == null) {
                        set = new HashSet<String>();
                        killersByDay.put(day, set);
                    }
                    set.add(killer);
                }
            }
        }

        MongoCollection<Document> daily = dailyCollection();
        if (daily == null) return;
        List<UpdateOneModel<Document>> writes = new ArrayList<UpdateOneModel<Document>>(BACKFILL_BATCH);
        UpdateOptions upsert = new UpdateOptions().upsert(true);
        for (Map.Entry<String, int[]> entry : buckets.entrySet()) {
            String day = entry.getKey();
            int[] row = entry.getValue();
            int uniqueKillersDay = 0;
            Set<String> killers = killersByDay.get(day);
            if (killers != null) uniqueKillersDay = killers.size();
            writes.add(new UpdateOneModel<Document>(
                    Filters.eq("_id", day),
                    Updates.combine(
                            Updates.inc("newPlayers", row[0]),
                            Updates.inc("kills", row[1]),
                            Updates.inc("deaths", row[2]),
                            Updates.inc("uniqueKillers", uniqueKillersDay),
                            Updates.set("backfill", true),
                            Updates.setOnInsert("uniqueJoins", 0),
                            Updates.setOnInsert("peakOnline", 0),
                            Updates.setOnInsert("playtimeSeconds", 0L),
                            Updates.setOnInsert("votes", 0),
                            Updates.set("updatedAt", System.currentTimeMillis())
                    ),
                    upsert
            ));
            if (writes.size() >= BACKFILL_BATCH) {
                daily.bulkWrite(writes);
                writes.clear();
            }
        }
        if (!writes.isEmpty()) daily.bulkWrite(writes);

        meta.replaceOne(
                Filters.eq("_id", BACKFILL_DOC_ID),
                new Document("_id", BACKFILL_DOC_ID)
                        .append("version", BACKFILL_VERSION)
                        .append("days", days)
                        .append("completedAt", System.currentTimeMillis()),
                new ReplaceOptions().upsert(true)
        );
        plugin.getLogger().info("[Analytics] Backfilled " + buckets.size() + " days of new players / counted fights.");
    }

    private static int[] bucket(Map<String, int[]> buckets, String day) {
        int[] row = buckets.get(day);
        if (row == null) {
            row = new int[3];
            buckets.put(day, row);
        }
        return row;
    }

    private MongoCollection<Document> dailyCollection() {
        return plugin.getMongoManager().getAnalyticsDailyCollection();
    }

    private MongoCollection<Document> uniqueCollection() {
        return plugin.getMongoManager().getAnalyticsUniquesCollection();
    }

    private ZoneId zone() {
        String raw = plugin.getConfig().getString("analytics.timezone", "Europe/Berlin");
        try {
            return ZoneId.of(raw == null || raw.trim().isEmpty() ? "Europe/Berlin" : raw.trim());
        } catch (Exception e) {
            return ZoneId.of("Europe/Berlin");
        }
    }

    private String currentDayId() {
        return LocalDate.now(zone()).toString();
    }

    private static String dayOf(long epochMs, ZoneId zone) {
        if (epochMs <= 0L) return null;
        return Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().toString();
    }

    private double currentTps() {
        try {
            MinecraftServer server = ((CraftServer) Bukkit.getServer()).getServer();
            if (server.recentTps != null && server.recentTps.length > 0) {
                return Math.max(0.0D, Math.min(20.0D, server.recentTps[0]));
            }
        } catch (Throwable ignored) {
        }
        return 20.0D;
    }

    private static int intVal(Document doc, String key) {
        Object v = doc.get(key);
        return v instanceof Number ? ((Number) v).intValue() : 0;
    }

    private static long longVal(Document doc, String key) {
        Object v = doc.get(key);
        return v instanceof Number ? ((Number) v).longValue() : 0L;
    }

    private static double doubleVal(Document doc, String key, double fallback) {
        Object v = doc.get(key);
        return v instanceof Number ? ((Number) v).doubleValue() : fallback;
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            return UUID.fromString(raw);
        } catch (Exception e) {
            return null;
        }
    }
}
