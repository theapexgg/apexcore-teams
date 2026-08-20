package gg.theapex.core.managers;

import com.mongodb.bulk.BulkWriteResult;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bson.Document;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class StatsManager {

    private final ApexCore plugin;
    private final Map<UUID, Map<String, Integer>> statsCache = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Integer>> pendingIncrements = new ConcurrentHashMap<>();
    private final Map<UUID, String> cachedNames = new ConcurrentHashMap<>();
    private final AtomicBoolean loaded = new AtomicBoolean(false);

    private static final long FLUSH_INTERVAL_TICKS = 1200L; // 60s

    public StatsManager(ApexCore plugin) {
        this.plugin = plugin;
        loadFromMongoAsync();
        migrateLegacyYamlIfPresentAsync();
        startFlushTask();
    }

    public void addStat(UUID uuid, String path, int amount) {
        if (uuid == null || path == null || path.trim().isEmpty() || amount == 0) return;
        String key = path.trim();

        statsCache.computeIfAbsent(uuid, u -> new ConcurrentHashMap<>())
                .merge(key, amount, Integer::sum);
        pendingIncrements.computeIfAbsent(uuid, u -> new ConcurrentHashMap<>())
                .merge(key, amount, Integer::sum);

        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        if (op != null && op.getName() != null && !op.getName().isEmpty()) {
            cachedNames.put(uuid, op.getName());
        }
    }

    public int getStat(UUID uuid, String path) {
        if (uuid == null || path == null || path.trim().isEmpty()) return 0;
        Map<String, Integer> stats = statsCache.get(uuid);
        if (stats == null) return 0;
        return stats.getOrDefault(path.trim(), 0);
    }

    public List<TopStatEntry> getTopStats(String path, int limit) {
        List<TopStatEntry> results = new ArrayList<>();
        if (path == null || path.trim().isEmpty() || limit <= 0) return results;
        String key = path.trim();

        for (Map.Entry<UUID, Map<String, Integer>> entry : statsCache.entrySet()) {
            UUID uuid = entry.getKey();
            int value = entry.getValue().getOrDefault(key, 0);
            if (value <= 0) continue;

            String name = resolvePlayerName(uuid);
            results.add(new TopStatEntry(uuid, name, value));
        }

        results.sort(Comparator.comparingInt(TopStatEntry::getValue).reversed());
        return results.size() > limit ? new ArrayList<>(results.subList(0, limit)) : results;
    }

    private String resolvePlayerName(UUID uuid) {
        String cached = cachedNames.get(uuid);
        if (cached != null && !cached.isEmpty()) return cached;

        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        if (offline != null && offline.getName() != null && !offline.getName().isEmpty()) {
            cachedNames.put(uuid, offline.getName());
            return offline.getName();
        }
        return "Unknown";
    }

    private void loadFromMongoAsync() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            MongoCollection<Document> players = playerCollection();
            if (players == null) {
                loaded.set(true);
                return;
            }

            try {
                for (Document doc : players.find()) {
                    String id = doc.getString("_id");
                    if (id == null) continue;
                    UUID uuid;
                    try {
                        uuid = UUID.fromString(id);
                    } catch (IllegalArgumentException ignored) {
                        continue;
                    }

                    String name = doc.getString("name");
                    if (name != null && !name.isEmpty()) cachedNames.put(uuid, name);

                    Document stats = doc.get("stats", Document.class);
                    if (stats == null || stats.isEmpty()) continue;

                    Map<String, Integer> map = statsCache.computeIfAbsent(uuid, u -> new ConcurrentHashMap<>());
                    for (Map.Entry<String, Object> statEntry : stats.entrySet()) {
                        Object raw = statEntry.getValue();
                        if (!(raw instanceof Number)) continue;
                        map.put(statEntry.getKey(), ((Number) raw).intValue());
                    }
                }
                plugin.getLogger().info("[Stats] Loaded stats cache from Mongo.");
            } catch (Exception ex) {
                plugin.getLogger().warning("[Stats] Failed loading Mongo stats cache: " + ex.getMessage());
            } finally {
                loaded.set(true);
            }
        });
    }

    private void migrateLegacyYamlIfPresentAsync() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            File file = new File(plugin.getDataFolder(), "stats.yml");
            if (!file.exists()) return;

            FileConfiguration legacy = YamlConfiguration.loadConfiguration(file);
            if (legacy.getKeys(false).isEmpty()) return;

            int migratedEntries = 0;
            for (String key : legacy.getKeys(false)) {
                UUID uuid;
                try {
                    uuid = UUID.fromString(key);
                } catch (IllegalArgumentException ignored) {
                    continue;
                }

                if (!legacy.isConfigurationSection(key)) continue;
                Map<String, Object> section = legacy.getConfigurationSection(key).getValues(false);
                if (section.isEmpty()) continue;

                Map<String, Integer> cache = statsCache.computeIfAbsent(uuid, u -> new ConcurrentHashMap<>());
                Map<String, Integer> pending = pendingIncrements.computeIfAbsent(uuid, u -> new ConcurrentHashMap<>());

                for (Map.Entry<String, Object> stat : section.entrySet()) {
                    if (!(stat.getValue() instanceof Number)) continue;
                    int value = ((Number) stat.getValue()).intValue();
                    if (value <= 0) continue;

                    // Merge only if Mongo cache does not already have this stat.
                    if (!cache.containsKey(stat.getKey()) || cache.getOrDefault(stat.getKey(), 0) <= 0) {
                        cache.put(stat.getKey(), value);
                        pending.merge(stat.getKey(), value, Integer::sum);
                        migratedEntries++;
                    }
                }
            }

            if (migratedEntries > 0) {
                plugin.getLogger().info("[Stats] Migrated " + migratedEntries + " legacy stats.yml entries into Mongo pipeline.");
                flushNow();
            }
        });
    }

    private void startFlushTask() {
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::flushNow, FLUSH_INTERVAL_TICKS, FLUSH_INTERVAL_TICKS);
    }

    private MongoCollection<Document> playerCollection() {
        if (plugin.getMongoManager() == null) return null;
        return plugin.getMongoManager().getPlayerCollection();
    }

    public void flushNow() {
        if (plugin.isMongoWritesSuspended()) return;
        MongoCollection<Document> players = playerCollection();
        if (players == null) return;

        Map<UUID, Map<String, Integer>> toFlush = new HashMap<>();
        for (Map.Entry<UUID, Map<String, Integer>> entry : pendingIncrements.entrySet()) {
            UUID uuid = entry.getKey();
            Map<String, Integer> delta = entry.getValue();
            if (delta == null || delta.isEmpty()) continue;

            Map<String, Integer> copy = new HashMap<>();
            for (Map.Entry<String, Integer> stat : delta.entrySet()) {
                int value = stat.getValue() == null ? 0 : stat.getValue();
                if (value != 0) copy.put(stat.getKey(), value);
            }
            if (!copy.isEmpty()) toFlush.put(uuid, copy);
        }

        if (toFlush.isEmpty()) return;

        List<UpdateOneModel<Document>> updates = new ArrayList<>();
        for (Map.Entry<UUID, Map<String, Integer>> entry : toFlush.entrySet()) {
            Document inc = new Document();
            for (Map.Entry<String, Integer> stat : entry.getValue().entrySet()) {
                inc.append("stats." + stat.getKey(), stat.getValue());
            }
            updates.add(new UpdateOneModel<>(
                    new Document("_id", entry.getKey().toString()),
                    new Document("$inc", inc).append("$set", new Document("publicUpdatedAt", System.currentTimeMillis())),
                    new UpdateOptions().upsert(true)
            ));
        }

        try {
            BulkWriteResult result = players.bulkWrite(updates);
            for (Map.Entry<UUID, Map<String, Integer>> entry : toFlush.entrySet()) {
                Map<String, Integer> pending = pendingIncrements.get(entry.getKey());
                if (pending == null) continue;
                for (Map.Entry<String, Integer> stat : entry.getValue().entrySet()) {
                    Integer current = pending.get(stat.getKey());
                    if (current == null) continue;
                    int left = current - stat.getValue();
                    if (left == 0) pending.remove(stat.getKey());
                    else pending.put(stat.getKey(), left);
                }
                if (pending.isEmpty()) pendingIncrements.remove(entry.getKey());
            }
            if (result.getModifiedCount() > 0 || result.getUpserts().size() > 0) {
                plugin.getLogger().fine("[Stats] Flushed stats deltas to Mongo.");
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("[Stats] Failed flushing stats to Mongo: " + ex.getMessage());
        }
    }

    /** Returns true if the player has any cached stats entries. */
    public boolean hasStats(UUID uuid) {
        if (uuid == null) return false;
        Map<String, Integer> stats = statsCache.get(uuid);
        return stats != null && !stats.isEmpty();
    }

    /** Clears cached stats for one player and removes the Mongo stats subdocument. */
    public void clearStatsForPlayer(UUID uuid) {
        if (uuid == null) return;
        statsCache.remove(uuid);
        pendingIncrements.remove(uuid);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (plugin.isMongoWritesSuspended()) return;
            MongoCollection<Document> players = playerCollection();
            if (players == null) return;
            try {
                players.updateOne(
                        Filters.eq("_id", uuid.toString()),
                        Updates.unset("stats")
                );
            } catch (Exception ex) {
                plugin.getLogger().warning("[Stats] Failed clearing stats for " + uuid + ": " + ex.getMessage());
            }
        });
    }

    public void clearForSeasonReset() {
        statsCache.clear();
        pendingIncrements.clear();
        cachedNames.clear();
    }

    public void shutdown() {
        // Try one synchronous flush during disable to reduce data loss window.
        flushNow();
    }

    public static class TopStatEntry {
        private final UUID uuid;
        private final String name;
        private final int value;

        public TopStatEntry(UUID uuid, String name, int value) {
            this.uuid = uuid;
            this.name = name;
            this.value = value;
        }

        public UUID getUuid() { return uuid; }
        public String getName() { return name; }
        public int getValue() { return value; }
    }
}