package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import gg.theapex.core.ApexCore;
import org.bson.Document;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Server-wide runtime state in Mongo {@code server_meta} (not config.yml).
 */
public class ServerMetaStore {

    private static final String VOTE_PARTY_ID = "vote_party";
    private static final String MONTHLY_VOTES_ID = "monthly_votes";
    private static final String QUEST_STATE_ID = "quest_state";
    private static final String SEASON_META_ID = "season";
    private static final String TEAM_CHALLENGE_STATE_ID = "team_challenge_state";

    private final ApexCore plugin;
    private boolean migrationDone;

    public ServerMetaStore(ApexCore plugin) {
        this.plugin = plugin;
    }

    public boolean isAvailable() {
        MongoManager mongo = plugin.getMongoManager();
        return mongo != null && mongo.isConnected() && mongo.getServerMetaCollection() != null;
    }

    private MongoCollection<Document> collection() {
        MongoManager mongo = plugin.getMongoManager();
        if (mongo == null) return null;
        return mongo.getServerMetaCollection();
    }

    /** One-time import from legacy config.yml keys, then strip them from disk. */
    public void migrateFromConfigIfPresent() {
        if (migrationDone) return;
        migrationDone = true;

        boolean changed = false;
        changed |= migrateVotePartyFromConfig();
        changed |= migrateMonthlyVotesFromConfig();
        changed |= migrateQuestStateFromConfig();

        if (changed) {
            ConfigurationSection data = plugin.getConfig().getConfigurationSection("data");
            if (data != null && data.getKeys(false).isEmpty()) {
                plugin.getConfig().set("data", null);
            }
            plugin.saveConfig();
            plugin.getLogger().info("[ServerMeta] Migrated legacy config runtime state to MongoDB.");
        }
    }

    public int loadVotePartyCount() {
        if (!isAvailable()) return 0;
        try {
            Document doc = collection().find(Filters.eq("_id", VOTE_PARTY_ID)).first();
            if (doc == null) return 0;
            return Math.max(0, doc.getInteger("count", 0));
        } catch (Exception e) {
            logFailure("load vote party count", e);
            return 0;
        }
    }

    public void saveVotePartyCount(int count) {
        if (!isAvailable()) return;
        try {
            collection().replaceOne(
                    Filters.eq("_id", VOTE_PARTY_ID),
                    new Document("_id", VOTE_PARTY_ID).append("count", Math.max(0, count)),
                    new ReplaceOptions().upsert(true)
            );
        } catch (Exception e) {
            logFailure("save vote party count", e);
        }
    }

    public void ensureMonthlyVotePeriod() {
        if (!isAvailable()) return;
        String currentMonth = YearMonth.now().toString();
        try {
            Document doc = collection().find(Filters.eq("_id", MONTHLY_VOTES_ID)).first();
            if (doc == null) {
                collection().insertOne(new Document("_id", MONTHLY_VOTES_ID)
                        .append("month", currentMonth)
                        .append("players", new Document())
                        .append("updatedAt", System.currentTimeMillis()));
                return;
            }
            String storedMonth = doc.getString("month");
            if (storedMonth == null || !currentMonth.equals(storedMonth)) {
                collection().replaceOne(
                        Filters.eq("_id", MONTHLY_VOTES_ID),
                        new Document("_id", MONTHLY_VOTES_ID)
                                .append("month", currentMonth)
                                .append("players", new Document())
                                .append("updatedAt", System.currentTimeMillis()),
                        new ReplaceOptions().upsert(true)
                );
            }
        } catch (Exception e) {
            logFailure("ensure monthly vote period", e);
        }
    }

    public String getCurrentVoteMonth() {
        ensureMonthlyVotePeriod();
        if (!isAvailable()) return YearMonth.now().toString();
        try {
            Document doc = collection().find(Filters.eq("_id", MONTHLY_VOTES_ID)).first();
            if (doc == null) return YearMonth.now().toString();
            String month = doc.getString("month");
            return month != null ? month : YearMonth.now().toString();
        } catch (Exception e) {
            logFailure("read monthly vote month", e);
            return YearMonth.now().toString();
        }
    }

    public int getMonthlyVoteCount(UUID uuid) {
        if (uuid == null) return 0;
        ensureMonthlyVotePeriod();
        if (!isAvailable()) return 0;
        try {
            Document doc = collection().find(Filters.eq("_id", MONTHLY_VOTES_ID)).first();
            if (doc == null) return 0;
            Document players = doc.get("players", Document.class);
            if (players == null) return 0;
            Document entry = players.get(uuid.toString(), Document.class);
            if (entry == null) return 0;
            return Math.max(0, entry.getInteger("count", 0));
        } catch (Exception e) {
            logFailure("read monthly vote count", e);
            return 0;
        }
    }

    public void recordMonthlyVote(Player player) {
        if (player == null || !isAvailable()) return;
        ensureMonthlyVotePeriod();
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        String month = YearMonth.now().toString();
        try {
            int current = getMonthlyVoteCount(uuid);
            Document entry = new Document("name", name).append("count", current + 1);
            collection().updateOne(
                    Filters.eq("_id", MONTHLY_VOTES_ID),
                    Updates.combine(
                            Updates.set("month", month),
                            Updates.set("players." + uuid.toString(), entry),
                            Updates.set("updatedAt", System.currentTimeMillis())
                    ),
                    new UpdateOptions().upsert(true)
            );
        } catch (Exception e) {
            logFailure("record monthly vote", e);
        }
    }

    public List<VoteManager.MonthlyVoteEntry> getTopMonthlyVotes(int limit) {
        ensureMonthlyVotePeriod();
        if (!isAvailable() || limit <= 0) return Collections.emptyList();
        try {
            Document doc = collection().find(Filters.eq("_id", MONTHLY_VOTES_ID)).first();
            if (doc == null) return Collections.emptyList();
            Document players = doc.get("players", Document.class);
            if (players == null || players.isEmpty()) return Collections.emptyList();

            List<VoteManager.MonthlyVoteEntry> entries = new ArrayList<>();
            for (String key : players.keySet()) {
                Document entry = players.get(key, Document.class);
                if (entry == null) continue;
                String name = entry.getString("name");
                if (name == null || name.isEmpty()) name = key;
                int count = Math.max(0, entry.getInteger("count", 0));
                if (count > 0) {
                    entries.add(new VoteManager.MonthlyVoteEntry(name, count));
                }
            }
            entries.sort(new Comparator<VoteManager.MonthlyVoteEntry>() {
                @Override
                public int compare(VoteManager.MonthlyVoteEntry a, VoteManager.MonthlyVoteEntry b) {
                    return Integer.compare(b.getVotes(), a.getVotes());
                }
            });
            if (entries.size() > limit) {
                return new ArrayList<>(entries.subList(0, limit));
            }
            return entries;
        } catch (Exception e) {
            logFailure("read monthly vote leaderboard", e);
            return Collections.emptyList();
        }
    }

    public long loadLastWeeklyResetMs() {
        if (!isAvailable()) return 0L;
        try {
            Document doc = collection().find(Filters.eq("_id", QUEST_STATE_ID)).first();
            if (doc == null) return 0L;
            Object raw = doc.get("lastWeeklyResetMs");
            if (raw instanceof Number) {
                return ((Number) raw).longValue();
            }
        } catch (Exception e) {
            logFailure("load quest weekly reset", e);
        }
        return 0L;
    }

    public void saveLastWeeklyResetMs(long epochMs) {
        if (!isAvailable()) return;
        try {
            collection().replaceOne(
                    Filters.eq("_id", QUEST_STATE_ID),
                    new Document("_id", QUEST_STATE_ID).append("lastWeeklyResetMs", epochMs),
                    new ReplaceOptions().upsert(true)
            );
        } catch (Exception e) {
            logFailure("save quest weekly reset", e);
        }
    }

    /**
     * Website/API season switcher source of truth.
     * {@code currentSeason} is the live map; {@code archivedSeasons} lists sealed archives.
     */
    public void writeSeasonMeta(int currentSeason, List<Integer> archivedSeasons) {
        if (!isAvailable()) return;
        try {
            List<Integer> archived = archivedSeasons != null
                    ? new ArrayList<Integer>(archivedSeasons)
                    : new ArrayList<Integer>();
            collection().replaceOne(
                    Filters.eq("_id", SEASON_META_ID),
                    new Document("_id", SEASON_META_ID)
                            .append("currentSeason", Math.max(1, currentSeason))
                            .append("archivedSeasons", archived)
                            .append("updatedAt", System.currentTimeMillis()),
                    new ReplaceOptions().upsert(true)
            );
        } catch (Exception e) {
            logFailure("write season meta", e);
        }
    }

    public int readCurrentSeason(int fallback) {
        if (!isAvailable()) return fallback;
        try {
            Document doc = collection().find(Filters.eq("_id", SEASON_META_ID)).first();
            if (doc == null) return fallback;
            return Math.max(1, doc.getInteger("currentSeason", fallback));
        } catch (Exception e) {
            logFailure("read current season", e);
            return fallback;
        }
    }

    public long loadLastTeamChallengeResetMs() {
        if (!isAvailable()) return 0L;
        try {
            Document doc = collection().find(Filters.eq("_id", TEAM_CHALLENGE_STATE_ID)).first();
            if (doc == null) return 0L;
            Object raw = doc.get("lastWeeklyResetMs");
            if (raw instanceof Number) {
                return ((Number) raw).longValue();
            }
        } catch (Exception e) {
            logFailure("load team challenge weekly reset", e);
        }
        return 0L;
    }

    public void saveLastTeamChallengeResetMs(long epochMs) {
        if (!isAvailable()) return;
        try {
            collection().replaceOne(
                    Filters.eq("_id", TEAM_CHALLENGE_STATE_ID),
                    new Document("_id", TEAM_CHALLENGE_STATE_ID).append("lastWeeklyResetMs", epochMs),
                    new ReplaceOptions().upsert(true)
            );
        } catch (Exception e) {
            logFailure("save team challenge weekly reset", e);
        }
    }

    private boolean migrateVotePartyFromConfig() {
        if (!plugin.getConfig().contains("data.vote-party")) return false;
        int configCount = plugin.getConfig().getInt("data.vote-party", 0);
        if (isAvailable()) {
            Document existing = collection().find(Filters.eq("_id", VOTE_PARTY_ID)).first();
            if (existing == null) {
                saveVotePartyCount(configCount);
            }
        }
        plugin.getConfig().set("data.vote-party", null);
        return true;
    }

    private boolean migrateMonthlyVotesFromConfig() {
        ConfigurationSection root = plugin.getConfig().getConfigurationSection("data.monthly-votes");
        if (root == null) return false;

        if (isAvailable()) {
            Document existing = collection().find(Filters.eq("_id", MONTHLY_VOTES_ID)).first();
            if (existing == null) {
                String month = root.getString("month", YearMonth.now().toString());
                Document players = new Document();
                ConfigurationSection playersSec = root.getConfigurationSection("players");
                if (playersSec != null) {
                    for (String key : playersSec.getKeys(false)) {
                        String path = "data.monthly-votes.players." + key;
                        players.append(key, new Document()
                                .append("name", plugin.getConfig().getString(path + ".name", key))
                                .append("count", plugin.getConfig().getInt(path + ".count", 0)));
                    }
                }
                collection().replaceOne(
                        Filters.eq("_id", MONTHLY_VOTES_ID),
                        new Document("_id", MONTHLY_VOTES_ID).append("month", month).append("players", players),
                        new ReplaceOptions().upsert(true)
                );
            }
        }
        plugin.getConfig().set("data.monthly-votes", null);
        return true;
    }

    private boolean migrateQuestStateFromConfig() {
        if (!plugin.getConfig().contains("quests.last-weekly-reset-ms")) return false;
        long configMs = plugin.getConfig().getLong("quests.last-weekly-reset-ms", 0L);
        if (isAvailable() && configMs > 0L) {
            Document existing = collection().find(Filters.eq("_id", QUEST_STATE_ID)).first();
            if (existing == null) {
                saveLastWeeklyResetMs(configMs);
            }
        }
        plugin.getConfig().set("quests.last-weekly-reset-ms", null);
        return true;
    }

    /** Copy of the monthly votes document for season archives (website). */
    public Document snapshotMonthlyVotesDoc() {
        ensureMonthlyVotePeriod();
        if (!isAvailable()) return null;
        try {
            Document doc = collection().find(Filters.eq("_id", MONTHLY_VOTES_ID)).first();
            return doc != null ? new Document(doc) : null;
        } catch (Exception e) {
            logFailure("snapshot monthly votes", e);
            return null;
        }
    }

    private void logFailure(String action, Exception e) {
        plugin.getLogger().log(Level.WARNING, "[ServerMeta] Failed to " + action + ": " + e.getMessage());
    }
}
