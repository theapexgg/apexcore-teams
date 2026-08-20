package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import gg.theapex.core.ApexCore;
import org.bson.Document;
import org.bson.conversions.Bson;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

public final class WebDataIndexService {
    private static final int BATCH_SIZE = 500;
    private static final int SCHEMA_VERSION = 2;

    private final ApexCore plugin;
    private final MongoManager mongo;

    public WebDataIndexService(ApexCore plugin, MongoManager mongo) {
        this.plugin = plugin;
        this.mongo = mongo;
    }

    public void initializeAsync() {
        CompletableFuture.runAsync(new Runnable() {
            @Override
            public void run() {
                initialize();
            }
        });
    }

    private void initialize() {
        try {
            ensureIndexes();
            backfillPlayerSearchKeys();
            backfillClanSearchKeys();
            writeSchemaState();
        } catch (Exception e) {
            plugin.getLogger().warning("[WebData] Mongo web indexes/migration failed: " + e.getMessage());
        }
    }

    private void ensureIndexes() {
        MongoCollection<Document> players = mongo.getPlayerCollection();
        MongoCollection<Document> clans = mongo.getClanCollection();
        if (players != null) {
            players.createIndex(Indexes.ascending("nameLower"));
            players.createIndex(Indexes.ascending("name"));
            players.createIndex(Indexes.descending("kills"));
            players.createIndex(Indexes.descending("bestStreak"));
            players.createIndex(Indexes.descending("assists"));
            players.createIndex(Indexes.descending("playtimeSeconds"));
            players.createIndex(Indexes.descending("duelWins"));
            players.createIndex(Indexes.descending("profileXp"));
            players.createIndex(Indexes.descending("totalBountyEarned"));
        }
        if (clans != null) {
            clans.createIndex(Indexes.ascending("tagLower"));
            clans.createIndex(Indexes.ascending("tag"));
            clans.createIndex(Indexes.ascending("nameLower"));
            clans.createIndex(Indexes.descending("points"));
        }
    }

    private void backfillPlayerSearchKeys() {
        MongoCollection<Document> players = mongo.getPlayerCollection();
        if (players == null) return;
        Bson filter = Filters.or(Filters.exists("nameLower", false), Filters.eq("nameLower", ""));
        List<UpdateOneModel<Document>> writes = new ArrayList<UpdateOneModel<Document>>(BATCH_SIZE);
        for (Document doc : players.find(filter).projection(new Document("_id", 1).append("name", 1))) {
            String id = doc.getString("_id");
            String name = doc.getString("name");
            if (id == null || name == null || name.trim().isEmpty()) continue;
            writes.add(new UpdateOneModel<Document>(
                    Filters.eq("_id", id),
                    Updates.set("nameLower", name.toLowerCase(Locale.ROOT)),
                    new UpdateOptions().upsert(false)
            ));
            if (writes.size() >= BATCH_SIZE) flush(players, writes);
        }
        flush(players, writes);
    }

    private void backfillClanSearchKeys() {
        MongoCollection<Document> clans = mongo.getClanCollection();
        if (clans == null) return;
        Bson filter = Filters.or(
                Filters.exists("nameLower", false),
                Filters.exists("tagLower", false),
                Filters.eq("nameLower", ""),
                Filters.eq("tagLower", "")
        );
        List<UpdateOneModel<Document>> writes = new ArrayList<UpdateOneModel<Document>>(BATCH_SIZE);
        for (Document doc : clans.find(filter).projection(new Document("_id", 1).append("name", 1).append("tag", 1))) {
            String id = doc.getString("_id");
            if (id == null) continue;
            Document set = new Document();
            String name = doc.getString("name");
            String tag = doc.getString("tag");
            if (name != null) set.append("nameLower", name.toLowerCase(Locale.ROOT));
            if (tag != null) set.append("tagLower", tag.toLowerCase(Locale.ROOT));
            if (set.isEmpty()) continue;
            writes.add(new UpdateOneModel<Document>(
                    Filters.eq("_id", id),
                    new Document("$set", set),
                    new UpdateOptions().upsert(false)
            ));
            if (writes.size() >= BATCH_SIZE) flush(clans, writes);
        }
        flush(clans, writes);
    }

    private void writeSchemaState() {
        MongoCollection<Document> meta = mongo.getServerMetaCollection();
        if (meta == null) return;
        meta.updateOne(
                Filters.eq("_id", "web_schema"),
                Updates.combine(
                        Updates.set("version", SCHEMA_VERSION),
                        Updates.set("updatedAt", System.currentTimeMillis())
                ),
                new UpdateOptions().upsert(true)
        );
    }

    private void flush(MongoCollection<Document> collection, List<UpdateOneModel<Document>> writes) {
        if (writes.isEmpty()) return;
        collection.bulkWrite(new ArrayList<UpdateOneModel<Document>>(writes));
        writes.clear();
    }
}
