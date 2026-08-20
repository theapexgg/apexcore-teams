package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.Sorts;
import gg.theapex.core.ApexCore;
import gg.theapex.core.stafflogs.StaffLogEntry;
import gg.theapex.core.stafflogs.StaffLogQuery;
import gg.theapex.core.stafflogs.StaffLogType;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemStack;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public class StaffLogManager {

    private static final String META_IMPORT_KEY = "staff_logs_legacy_import_v1";
    private static final SimpleDateFormat LEGACY_DATE = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    private final ApexCore plugin;

    public StaffLogManager(ApexCore plugin) {
        this.plugin = plugin;
        ensureIndexes();
        scheduleLegacyImport();
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("staff-logs.enabled", true)
                && plugin.getMongoManager() != null
                && plugin.getMongoManager().isConnected();
    }

    public int getPageSize() {
        return Math.max(1, plugin.getConfig().getInt("staff-logs.page-size", 28));
    }

    private MongoCollection<Document> collection() {
        return plugin.getMongoManager().getStaffLogsCollection();
    }

    private void ensureIndexes() {
        if (!isEnabled()) return;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                MongoCollection<Document> coll = collection();
                if (coll == null) return;

                coll.createIndex(Indexes.descending("timestamp"));
                coll.createIndex(Indexes.compoundIndex(
                        Indexes.ascending("type"),
                        Indexes.descending("timestamp")));
                coll.createIndex(Indexes.compoundIndex(
                        Indexes.ascending("actorUuid"),
                        Indexes.descending("timestamp")));
                coll.createIndex(Indexes.compoundIndex(
                        Indexes.ascending("targetUuid"),
                        Indexes.descending("timestamp")));

                int retentionDays = plugin.getConfig().getInt("staff-logs.retention-days", 90);
                if (retentionDays > 0) {
                    coll.createIndex(
                            Indexes.ascending("expireAt"),
                            new IndexOptions()
                                    .name("staff_logs_ttl")
                                    .expireAfter(0L, java.util.concurrent.TimeUnit.SECONDS));
                }
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "[StaffLogs] Failed to ensure indexes: " + ex.getMessage());
            }
        });
    }

    private void scheduleLegacyImport() {
        if (!isEnabled()) return;
        if (!plugin.getConfig().getBoolean("staff-logs.import-legacy-files", true)) return;

        Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, this::importLegacyFilesIfNeeded, 100L);
    }

    public void append(StaffLogType type, UUID actorUuid, String actorName,
                       UUID targetUuid, String targetName,
                       String summary, Map<String, Object> details) {
        if (!isEnabled() || type == null || summary == null) return;

        long now = System.currentTimeMillis();
        Document doc = new Document()
                .append("timestamp", now)
                .append("type", type.name())
                .append("summary", summary);

        int retentionDays = plugin.getConfig().getInt("staff-logs.retention-days", 90);
        if (retentionDays > 0) {
            doc.append("expireAt", new Date(now + TimeUnit.DAYS.toMillis(retentionDays)));
        }

        if (actorUuid != null) doc.append("actorUuid", actorUuid.toString());
        if (actorName != null) doc.append("actorName", actorName);
        if (targetUuid != null) doc.append("targetUuid", targetUuid.toString());
        if (targetName != null) doc.append("targetName", targetName);
        if (details != null && !details.isEmpty()) doc.append("details", new Document(details));

        CompletableFuture.runAsync(() -> {
            try {
                collection().insertOne(doc);
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "[StaffLogs] Insert failed: " + ex.getMessage());
            }
        });
    }

    public void append(StaffLogType type, OfflinePlayer actor, OfflinePlayer target,
                       String summary, Map<String, Object> details) {
        UUID actorUuid = actor != null ? actor.getUniqueId() : null;
        String actorName = actor != null ? actor.getName() : null;
        UUID targetUuid = target != null ? target.getUniqueId() : null;
        String targetName = target != null ? target.getName() : null;
        append(type, actorUuid, actorName, targetUuid, targetName, summary, details);
    }

    public void appendTrade(String p1Name, List<ItemStack> p1Items, String p2Name, List<ItemStack> p2Items) {
        String summary = p1Name + " traded with " + p2Name;
        Map<String, Object> details = new LinkedHashMap<String, Object>();
        details.put("p1Items", formatItemList(p1Items));
        details.put("p2Items", formatItemList(p2Items));
        append(StaffLogType.TRADE, null, p1Name, null, p2Name, summary, details);
    }

    public void appendAdmin(String admin, String action, String target) {
        String summary = admin + " used " + action + " on " + target;
        Map<String, Object> details = new LinkedHashMap<String, Object>();
        details.put("action", action);
        details.put("target", target);
        append(StaffLogType.ADMIN, null, admin, null, target, summary, details);
    }

    public void appendVault(String playerName, int vaultId, String action) {
        String summary = playerName + " - Vault #" + vaultId + " - " + action;
        Map<String, Object> details = new LinkedHashMap<String, Object>();
        details.put("vaultId", vaultId);
        details.put("action", action);
        append(StaffLogType.PV_VAULT, null, playerName, null, null, summary, details);
    }

    public void appendCommand(UUID playerUuid, String playerName, String command, boolean cancelled) {
        String summary = playerName + " ran " + command;
        Map<String, Object> details = new LinkedHashMap<String, Object>();
        details.put("command", command);
        details.put("cancelled", cancelled);
        append(StaffLogType.COMMAND, playerUuid, playerName, null, null, summary, details);
    }

    public void appendRollback(String staff, String action) {
        String summary = staff + " - " + action;
        Map<String, Object> details = new LinkedHashMap<String, Object>();
        details.put("action", action);
        append(StaffLogType.ROLLBACK, null, staff, null, null, summary, details);
    }

    public CompletableFuture<StaffLogQueryResult> query(StaffLogQuery query) {
        CompletableFuture<StaffLogQueryResult> future = new CompletableFuture<StaffLogQueryResult>();
        if (!isEnabled()) {
            future.complete(new StaffLogQueryResult(new ArrayList<StaffLogEntry>(), 0));
            return future;
        }

        CompletableFuture.runAsync(() -> {
            try {
                List<org.bson.conversions.Bson> filters = new ArrayList<org.bson.conversions.Bson>();

                if (query.getType() != null) {
                    filters.add(Filters.eq("type", query.getType().name()));
                }

                if (query.getPlayerUuid() != null) {
                    String uuid = query.getPlayerUuid().toString();
                    filters.add(Filters.or(
                            Filters.eq("actorUuid", uuid),
                            Filters.eq("targetUuid", uuid)));
                }

                if (!query.isIncludeSensitive()) {
                    List<String> excluded = new ArrayList<String>();
                    for (StaffLogType type : StaffLogType.values()) {
                        if (type.isSensitive()) excluded.add(type.name());
                    }
                    for (StaffLogType ex : query.getExcludedTypes()) {
                        if (!excluded.contains(ex.name())) {
                            excluded.add(ex.name());
                        }
                    }
                    if (!excluded.isEmpty()) {
                        filters.add(Filters.nin("type", excluded));
                    }
                } else if (!query.getExcludedTypes().isEmpty()) {
                    List<String> excluded = new ArrayList<String>();
                    for (StaffLogType type : query.getExcludedTypes()) {
                        excluded.add(type.name());
                    }
                    filters.add(Filters.nin("type", excluded));
                }

                org.bson.conversions.Bson filter = filters.isEmpty()
                        ? new Document()
                        : Filters.and(filters);

                long total = collection().countDocuments(filter);
                int skip = query.getSkip();
                int limit = query.getPageSize();

                List<StaffLogEntry> entries = new ArrayList<StaffLogEntry>();
                for (Document doc : collection()
                        .find(filter)
                        .sort(Sorts.descending("timestamp"))
                        .skip(skip)
                        .limit(limit)) {
                    StaffLogEntry entry = StaffLogEntry.fromDocument(doc);
                    if (entry != null) entries.add(entry);
                }

                future.complete(new StaffLogQueryResult(entries, total));
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "[StaffLogs] Query failed: " + ex.getMessage());
                future.complete(new StaffLogQueryResult(new ArrayList<StaffLogEntry>(), 0));
            }
        });

        return future;
    }

    public void importLegacyFilesIfNeeded() {
        if (!isEnabled()) return;
        try {
            MongoCollection<Document> meta = plugin.getMongoManager().getServerMetaCollection();
            if (meta == null) return;

            Document existing = meta.find(Filters.eq("_id", META_IMPORT_KEY)).first();
            if (existing != null && existing.getBoolean("done", false)) {
                return;
            }

            File logsDir = new File(plugin.getDataFolder(), "logs");
            int imported = 0;
            imported += importLegacyFile(new File(logsDir, "admin.log"), StaffLogType.ADMIN);
            imported += importLegacyFile(new File(logsDir, "trades.log"), StaffLogType.TRADE);
            imported += importLegacyFile(new File(logsDir, "vaults.log"), StaffLogType.PV_VAULT);
            imported += importLegacyFile(new File(logsDir, "rollback.log"), StaffLogType.ROLLBACK);

            meta.replaceOne(
                    Filters.eq("_id", META_IMPORT_KEY),
                    new Document("_id", META_IMPORT_KEY)
                            .append("done", true)
                            .append("imported", imported)
                            .append("timestamp", System.currentTimeMillis()),
                    new com.mongodb.client.model.ReplaceOptions().upsert(true));

            plugin.getLogger().info("[StaffLogs] Legacy file import complete (" + imported + " entries).");
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "[StaffLogs] Legacy import failed: " + ex.getMessage());
        }
    }

    private int importLegacyFile(File file, StaffLogType defaultType) {
        if (file == null || !file.exists()) return 0;
        int count = 0;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                StaffLogEntry parsed = parseLegacyLine(line, defaultType);
                if (parsed == null) continue;

                String hash = sha1(line);
                if (collection().find(Filters.eq("legacyHash", hash)).first() != null) {
                    continue;
                }

                Document doc = new Document()
                        .append("timestamp", parsed.getTimestamp())
                        .append("type", parsed.getType().name())
                        .append("summary", parsed.getSummary())
                        .append("legacyHash", hash)
                        .append("legacy", true);

                if (parsed.getActorName() != null) doc.append("actorName", parsed.getActorName());
                if (parsed.getTargetName() != null) doc.append("targetName", parsed.getTargetName());

                collection().insertOne(doc);
                count++;
            }
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "[StaffLogs] Failed importing " + file.getName() + ": " + ex.getMessage());
        }
        return count;
    }

    private StaffLogEntry parseLegacyLine(String line, StaffLogType defaultType) {
        if (line.length() < 22 || line.charAt(0) != '[') return null;
        int close = line.indexOf(']');
        if (close <= 1) return null;

        String datePart = line.substring(1, close);
        long timestamp;
        try {
            Date parsed = LEGACY_DATE.parse(datePart);
            timestamp = parsed.getTime();
        } catch (ParseException ex) {
            timestamp = System.currentTimeMillis();
        }

        String body = line.substring(close + 1).trim();
        StaffLogType type = defaultType;
        String summary = body;
        String actorName = null;
        String targetName = null;

        if (body.startsWith("TRADE:")) {
            type = StaffLogType.TRADE;
            summary = body.substring(6).trim();
        } else if (body.startsWith("VAULT:")) {
            type = StaffLogType.PV_VAULT;
            summary = body.substring(6).trim();
        } else if (body.startsWith("ADMIN:")) {
            type = StaffLogType.ADMIN;
            String adminBody = body.substring(6).trim();
            summary = adminBody;
            int usedIdx = adminBody.indexOf(" used ");
            int onIdx = adminBody.indexOf(" on ");
            if (usedIdx > 0 && onIdx > usedIdx) {
                actorName = adminBody.substring(0, usedIdx);
                targetName = adminBody.substring(onIdx + 4);
            }
        } else if (defaultType == StaffLogType.ROLLBACK) {
            int dash = body.indexOf(" - ");
            if (dash > 0) {
                actorName = body.substring(0, dash);
                summary = body;
            }
        }

        return new StaffLogEntry(null, timestamp, type, null, actorName, null, targetName, summary, null);
    }

    public static String formatItemList(List<ItemStack> items) {
        if (items == null || items.isEmpty()) return "Nothing";
        StringBuilder sb = new StringBuilder();
        for (ItemStack item : items) {
            if (item == null || item.getType() == org.bukkit.Material.AIR) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(item.getAmount()).append("x ").append(item.getType().name());
        }
        return sb.length() == 0 ? "Nothing" : sb.toString();
    }

    public static String formatItemStack(ItemStack item) {
        if (item == null || item.getType() == org.bukkit.Material.AIR) return "Nothing";
        return item.getAmount() + "x " + item.getType().name();
    }

    private static String sha1(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            return input;
        }
    }

    public static final class StaffLogQueryResult {
        private final List<StaffLogEntry> entries;
        private final long total;

        public StaffLogQueryResult(List<StaffLogEntry> entries, long total) {
            this.entries = entries;
            this.total = total;
        }

        public List<StaffLogEntry> getEntries() {
            return entries;
        }

        public long getTotal() {
            return total;
        }

        public int getTotalPages(int pageSize) {
            return Math.max(1, (int) Math.ceil((double) total / pageSize));
        }
    }
}
