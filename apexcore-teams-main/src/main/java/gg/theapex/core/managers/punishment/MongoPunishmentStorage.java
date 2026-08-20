package gg.theapex.core.managers.punishment;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ReplaceOptions;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import org.bson.Document;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class MongoPunishmentStorage implements PunishmentStorage {

    private final ApexCore plugin;
    private MongoCollection<Document> collection;

    public MongoPunishmentStorage(ApexCore plugin) {
        this.plugin = plugin;
        refreshCollection();
    }

    private boolean mongoReady() {
        return collection != null
                && plugin.getMongoManager() != null
                && plugin.getMongoManager().isConnected();
    }

    private void refreshCollection() {
        if (plugin.getMongoManager() == null) {
            collection = null;
            return;
        }
        collection = plugin.getMongoManager().getPunishmentCollection();
        if (collection != null) {
            try {
                collection.createIndex(Indexes.ascending("targetID", "active"));
                collection.createIndex(Indexes.ascending("issuer"));
            } catch (Exception ignored) {}
        }
    }

    @Override
    public Map<String, List<Punishment>> loadAll() {
        Map<String, List<Punishment>> cache = new ConcurrentHashMap<>();
        if (collection == null) return cache;
        try {
            for (Document doc : collection.find()) {
                Punishment p = fromDocument(doc);
                if (p == null) continue;
                cache.computeIfAbsent(p.getTargetID().toString(), k -> new ArrayList<>()).add(p);
            }
        } catch (Exception e) {
            plugin.getLogger().severe("[PunishmentStorage] Mongo load failed: " + e.getMessage());
        }
        return cache;
    }

    @Override
    public void saveAll(Map<String, List<Punishment>> cache) {
        if (!mongoReady()) return;
        try {
            for (List<Punishment> list : cache.values()) {
                for (Punishment p : list) upsert(p);
            }
        } catch (Exception e) {
            plugin.getLogger().severe("[PunishmentStorage] Mongo bulk save failed: " + e.getMessage());
        }
    }

    @Override
    public void upsert(Punishment punishment) {
        if (!mongoReady() || punishment == null) return;
        try {
            collection.replaceOne(
                    Filters.eq("_id", punishment.getId().toString()),
                    toDocument(punishment),
                    new ReplaceOptions().upsert(true)
            );
        } catch (Exception e) {
            plugin.getLogger().severe("[PunishmentStorage] Mongo upsert failed: " + e.getMessage());
        }
    }

    @Override
    public void delete(Collection<Punishment> punishments) {
        if (!mongoReady() || punishments == null || punishments.isEmpty()) return;
        try {
            List<String> ids = new ArrayList<>();
            for (Punishment p : punishments) ids.add(p.getId().toString());
            collection.deleteMany(Filters.in("_id", ids));
        } catch (Exception e) {
            plugin.getLogger().severe("[PunishmentStorage] Mongo delete failed: " + e.getMessage());
        }
    }

    @Override
    public boolean isAvailable() {
        return mongoReady();
    }

    public long countDocuments() {
        if (!mongoReady()) return 0;
        try {
            return collection.countDocuments();
        } catch (Exception e) {
            return 0;
        }
    }

    static Document toDocument(Punishment p) {
        Document doc = new Document("_id", p.getId().toString())
                .append("targetID", p.getTargetID().toString())
                .append("targetName", p.getTargetName())
                .append("type", p.getType().name())
                .append("issuer", p.getIssuer())
                .append("reason", p.getReason())
                .append("addedAt", p.getAddedAt())
                .append("expiry", p.getExpiry())
                .append("originalDurationMs", p.getOriginalDurationMs())
                .append("active", p.isActive())
                .append("countsTowardLadder", p.isCountsTowardLadder());
        if (p.getRemovedBy() != null) doc.append("removedBy", p.getRemovedBy());
        if (p.getRemovedReason() != null) doc.append("removeReason", p.getRemovedReason());
        return doc;
    }

    static Punishment fromDocument(Document doc) {
        if (doc == null || !doc.containsKey("targetID")) return null;
        try {
            UUID id = UUID.fromString(doc.getString("_id"));
            UUID targetId = UUID.fromString(doc.getString("targetID"));
            Punishment.Type type = Punishment.Type.valueOf(doc.getString("type"));
            Punishment p = new Punishment(
                    id, type, targetId,
                    doc.getString("targetName"),
                    doc.getString("issuer"),
                    doc.getString("reason"),
                    doc.getLong("addedAt"),
                    doc.getLong("expiry"),
                    doc.getBoolean("active", false)
            );
            if (doc.containsKey("removedBy")) p.setRemovedBy(doc.getString("removedBy"));
            if (doc.containsKey("removeReason")) p.setRemoveReason(doc.getString("removeReason"));
            if (doc.containsKey("countsTowardLadder")) {
                p.setCountsTowardLadder(doc.getBoolean("countsTowardLadder"));
            }
            if (doc.containsKey("originalDurationMs")) {
                Object od = doc.get("originalDurationMs");
                if (od instanceof Number) p.setOriginalDurationMs(((Number) od).longValue());
            }
            return p;
        } catch (Exception e) {
            return null;
        }
    }
}
