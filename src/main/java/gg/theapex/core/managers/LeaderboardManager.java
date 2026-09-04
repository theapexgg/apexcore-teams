package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Sorts;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public class LeaderboardManager {

    private final ApexCore plugin;

    // Cached Leaderboards (Top 10) — only mutated on the main thread after async Mongo reads.
    private volatile List<PlayerData> topKills = new ArrayList<>();
    private volatile List<PlayerData> topKDR = new ArrayList<>();
    private volatile List<PlayerData> topStreak = new ArrayList<>();
    private volatile List<PlayerData> topTargetKills = new ArrayList<>();
    private volatile List<PlayerData> topPlaytime = new ArrayList<>();
    private static final int MAX_SANE_LEADERBOARD_KILLS = 10_000;
    private static final int MAX_SANE_PLAYTIME_SECONDS = 10 * 365 * 86400;
    private BukkitTask refreshTask;

    public LeaderboardManager(ApexCore plugin) {
        this.plugin = plugin;

        // Auto-refresh every 5 minutes (6000 ticks) — read Mongo async, publish lists on main thread.
        refreshTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled()) return;
                refreshLeaderboards();
            }
        }.runTaskTimerAsynchronously(plugin, 60L, 6000L);
    }

    /** Cancel async refresh (call from {@link ApexCore#onDisable()} before {@link MongoManager#shutdown()}). */
    public void shutdown() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
    }

    /**
     * Loads from Mongo on the current thread (intended for the async timer). Results are applied
     * on the main server thread so PlaceholderAPI / TAB never read torn or partially published lists.
     */
    public void refreshLeaderboards() {
        if (!plugin.isEnabled()) return;
        if (plugin.getMongoManager() == null || plugin.getMongoManager().getPlayerCollection() == null) return;

        final List<PlayerData> newKills;
        final List<PlayerData> newStreak;
        final List<PlayerData> newTarget;
        final List<PlayerData> newKdr;
        final List<PlayerData> newPlaytime;

        try {
            MongoCollection<Document> collection = plugin.getMongoManager().getPlayerCollection();

            // Exclude legacy-corrupt kill rows so impossible values cannot hijack #1.
            newKills = fetchTop(
                    collection,
                    new Document("$nor", Arrays.asList(new Document("kills", new Document("$gt", MAX_SANE_LEADERBOARD_KILLS)))),
                    "kills");
            newStreak = fetchTop(collection,
                    new Document("$nor", Arrays.asList(new Document("bestStreak", new Document("$gt", 10_000)))),
                    "bestStreak");
            newTarget = fetchTop(collection, "targetKills");
            newPlaytime = fetchTop(
                    collection,
                    new Document("playtimeSeconds", new Document("$gt", 0)),
                    "playtimeSeconds");

            List<PlayerData> kdrTemp = new ArrayList<>();
            try (MongoCursor<Document> cursor = collection.find(new Document("kills", new Document("$gte", 10))).iterator()) {
                while (cursor.hasNext()) {
                    Document doc = cursor.next();
                    PlayerData pd = parseDocument(doc);
                    if (pd != null) kdrTemp.add(pd);
                }
            }
            kdrTemp.sort((p1, p2) -> Double.compare(p2.getKDR(), p1.getKDR()));
            int kdrCap = Math.min(10, kdrTemp.size());
            newKdr = kdrCap == 0
                    ? new ArrayList<>()
                    : new ArrayList<>(kdrTemp.subList(0, kdrCap));
        } catch (IllegalStateException ex) {
            // Mongo client already closed (disable / reload race)
            return;
        } catch (Exception ex) {
            plugin.getLogger().warning("[LeaderboardManager] Async refresh failed: " + ex.getMessage());
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!plugin.isEnabled()) return;
            this.topKills = newKills;
            this.topStreak = newStreak;
            this.topTargetKills = newTarget;
            this.topKDR = newKdr;
            this.topPlaytime = newPlaytime;
            plugin.getLogger().info("Leaderboards successfully synced with MongoDB.");
            plugin.invalidateApexLeaderboardPlaceholders();
            if (plugin.getStatsTopNPCManager() != null) {
                plugin.getStatsTopNPCManager().scheduleRefresh();
            }
        });
    }

    public void clearCachedLeaderboards() {
        topKills = new ArrayList<>();
        topKDR = new ArrayList<>();
        topStreak = new ArrayList<>();
        topTargetKills = new ArrayList<>();
        topPlaytime = new ArrayList<>();
        plugin.invalidateApexLeaderboardPlaceholders();
    }

    private List<PlayerData> fetchTop(MongoCollection<Document> collection, String sortField) {
        return fetchTop(collection, new Document(), sortField);
    }

    private List<PlayerData> fetchTop(MongoCollection<Document> collection, Document filter, String sortField) {
        List<PlayerData> list = new ArrayList<>();
        try (MongoCursor<Document> cursor = collection.find(filter)
                .sort(Sorts.descending(sortField))
                .limit(10)
                .iterator()) {
            while (cursor.hasNext()) {
                PlayerData pd = parseDocument(cursor.next());
                if (pd != null) list.add(pd);
            }
        } catch (Exception ignored) {}
        return list;
    }

    private static int getDocInt(Document doc, String key, int defaultValue) {
        Object val = doc.get(key);
        if (val == null) return defaultValue;
        if (val instanceof Number) return ((Number) val).intValue();
        try { return Integer.parseInt(val.toString()); } catch (NumberFormatException ignored) {}
        return defaultValue;
    }

    private PlayerData parseDocument(Document doc) {
        try {
            UUID uuid = UUID.fromString(doc.getString("_id"));
            String name = doc.getString("name");
            if (name == null) name = "Unknown";

            PlayerData pd = new PlayerData(uuid, name);
            int rawKills = getDocInt(doc, "kills", 0);
            if (rawKills > MAX_SANE_LEADERBOARD_KILLS) rawKills = 0;
            pd.setKills(rawKills);
            pd.setDeaths(getDocInt(doc, "deaths", 0));
            pd.setCurrentStreak(getDocInt(doc, "streak", 0));
            // Match PlayerDataManager: corrupted bestStreak in Mongo must not dominate PAPI/TAB leaderboards.
            int rawBest = getDocInt(doc, "bestStreak", 0);
            if (rawBest > 10_000) rawBest = 0;
            pd.setBestStreak(rawBest);
            pd.setTargetKills(getDocInt(doc, "targetKills", 0));
            int rawPlay = getDocInt(doc, "playtimeSeconds", 0);
            if (rawPlay < 0 || rawPlay > MAX_SANE_PLAYTIME_SECONDS) rawPlay = 0;
            pd.addPlaytime(rawPlay);

            return pd;
        } catch (Exception e) {
            return null;
        }
    }

    public List<PlayerData> getTopKills() { return new ArrayList<>(topKills); }
    public List<PlayerData> getTopKDR() { return new ArrayList<>(topKDR); }
    public List<PlayerData> getTopStreak() { return new ArrayList<>(topStreak); }
    public List<PlayerData> getTopTargetKills() { return new ArrayList<>(topTargetKills); }
    public List<PlayerData> getTopPlaytime() { return new ArrayList<>(topPlaytime); }
}
