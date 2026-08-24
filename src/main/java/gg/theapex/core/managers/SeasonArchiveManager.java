package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.ReplaceOptions;
import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Seals the current season into Mongo {@code season_archives} before wipe.
 * Then resets with leader-only clan re-seed for the next season.
 */
public class SeasonArchiveManager {

    private final ApexCore plugin;

    private volatile boolean lmsCompleted;
    private String lmsWinnerName;
    private String lmsWinnerUuid;
    private int lmsWinnerKills;
    private String lastArchiveId;

    public SeasonArchiveManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void recordLmsWinner(Player winner, int kills) {
        this.lmsCompleted = true;
        if (winner != null) {
            this.lmsWinnerName = winner.getName();
            this.lmsWinnerUuid = winner.getUniqueId().toString();
            this.lmsWinnerKills = Math.max(0, kills);
        } else {
            this.lmsWinnerName = null;
            this.lmsWinnerUuid = null;
            this.lmsWinnerKills = 0;
        }
    }

    public void markLmsCompletedWithoutWinner() {
        this.lmsCompleted = true;
        this.lmsWinnerName = null;
        this.lmsWinnerUuid = null;
        this.lmsWinnerKills = 0;
    }

    public boolean isLmsCompleted() {
        return lmsCompleted;
    }

    public String getLmsWinnerName() {
        return lmsWinnerName;
    }

    public String getLastArchiveId() {
        return lastArchiveId;
    }

    public boolean canArchive() {
        return plugin.getMongoManager() != null
                && plugin.getMongoManager().isConnected()
                && plugin.getMongoManager().getSeasonArchivesCollection() != null
                && plugin.getMongoManager().getPlayerCollection() != null;
    }

    public int currentSeasonNumber() {
        return Math.max(1, plugin.getConfig().getInt("season.number", 1));
    }

    public boolean isLmsLive() {
        return plugin.getEventManager() != null
                && (plugin.getEventManager().isServerLmsEvent()
                || plugin.getEventManager().isLmsCountdownActive());
    }

    /**
     * Season-finale LMS centered on the host. Returns null on success, else error message.
     */
    public String startHostLms(Player host) {
        if (host == null || !host.isOnline()) {
            return "Stand in the LMS arena and run this as a player.";
        }
        if (plugin.getEventManager() == null) {
            return "Event manager unavailable.";
        }
        return plugin.getEventManager().startServerLmsAtHost(host);
    }

    /**
     * Flush → write {@code season_archives} only. Live players/clans are untouched.
     * Use this to dry-run before {@link #executeArchiveAndReset(CommandSender)}.
     */
    public void executeArchiveOnly(CommandSender sender) {
        if (!canArchive()) {
            sender.sendMessage(ChatUtil.color("&cMongoDB is not connected — cannot archive."));
            return;
        }

        int season = currentSeasonNumber();
        sender.sendMessage(ChatUtil.color("&6&lSEASON ARCHIVE &8» &7Flushing live data…"));
        if (plugin.getPlayerDataManager() != null) {
            plugin.getPlayerDataManager().saveAll();
        }
        if (plugin.getClanManager() != null) {
            plugin.getClanManager().saveAll();
        }

        final Document payload = buildLiveSnapshotSync();
        sender.sendMessage(ChatUtil.color("&6&lSEASON ARCHIVE &8» &7Writing Season &f" + season + " &7(no wipe)…"));

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Thread.sleep(1000L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }

            mergeMongoPlayers(payload);
            String archiveId = archiveCurrentSeason(sender, payload);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (archiveId == null) {
                    sender.sendMessage(ChatUtil.color("&cArchive failed — live data unchanged. Check console."));
                    return;
                }
                sendArchiveReport(sender, archiveId, payload, false);
                sender.sendMessage(ChatUtil.color("&eNext: &f/apexcore seasonwebpreview on &7to view S2+S3 on the site (still no wipe)"));
                sender.sendMessage(ChatUtil.color("&eThen: &f/apexcore seasonend confirm &7when ready for real Season 3"));
            });
        });
    }

    /**
     * Flush → archive current season → wipe + leader-only clan re-seed.
     */
    public void executeArchiveAndReset(CommandSender sender) {
        if (isLmsLive()) {
            sender.sendMessage(ChatUtil.color("&cLMS is still running — finish it first."));
            return;
        }
        if (!canArchive()) {
            sender.sendMessage(ChatUtil.color("&cMongoDB is not connected — cannot archive or reset."));
            return;
        }
        if (plugin.getSeasonResetManager() == null || !plugin.getSeasonResetManager().canExecute()) {
            sender.sendMessage(ChatUtil.color("&cSeason reset manager unavailable."));
            return;
        }

        int season = currentSeasonNumber();
        sender.sendMessage(ChatUtil.color("&6&lSEASON FINALE &8» &7Flushing live data…"));
        if (plugin.getPlayerDataManager() != null) {
            plugin.getPlayerDataManager().saveAll();
        }
        if (plugin.getClanManager() != null) {
            plugin.getClanManager().saveAll();
        }

        final Document payload = buildLiveSnapshotSync();
        final List<Document> leaderSeeds = plugin.getClanManager() != null
                ? plugin.getClanManager().snapshotLeaderOnlyClanDocuments()
                : new ArrayList<Document>();

        sender.sendMessage(ChatUtil.color("&6&lSEASON FINALE &8» &7Archiving Season &f" + season + "&7…"));
        sender.sendMessage(ChatUtil.color("&7Leader shells ready: &f" + leaderSeeds.size()));

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Thread.sleep(1500L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }

            mergeMongoPlayers(payload);
            String archiveId = archiveCurrentSeason(sender, payload);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (archiveId == null) {
                    sender.sendMessage(ChatUtil.color("&cArchive failed — reset aborted. Check console."));
                    return;
                }
                sendArchiveReport(sender, archiveId, payload, true);
                sender.sendMessage(ChatUtil.color("&6&lSEASON FINALE &8» &cStarting wipe + leader re-seed…"));
                plugin.getSeasonResetManager().execute(sender, leaderSeeds);
            });
        });
    }

    /**
     * Point the website at archive S{N} + live-as-S{N+1} without wiping.
     * Live Mongo still holds Season N stats — only {@code server_meta} changes.
     */
    public void enableWebPreview(CommandSender sender) {
        if (!canArchive() || plugin.getServerMetaStore() == null) {
            sender.sendMessage(ChatUtil.color("&cMongo / server_meta unavailable."));
            return;
        }
        int season = currentSeasonNumber();
        String archiveId = "season-" + season;
        Document existing = plugin.getMongoManager().getSeasonArchivesCollection()
                .find(new Document("_id", archiveId)).first();
        if (existing == null) {
            sender.sendMessage(ChatUtil.color("&cNo archive &f" + archiveId + " &cfound. Run &f/apexcore seasonarchive confirm &cfirst."));
            return;
        }

        List<Integer> archived = new ArrayList<Integer>();
        archived.add(season);
        plugin.getServerMetaStore().writeSeasonMeta(season + 1, archived);

        sender.sendMessage(ChatUtil.color("&aWeb preview ON"));
        sender.sendMessage(ChatUtil.color("&7API current season: &f" + (season + 1) + " &8(live data — not wiped yet)"));
        sender.sendMessage(ChatUtil.color("&7API archive season: &f" + season + " &8(from season_archives)"));
        sender.sendMessage(ChatUtil.color("&7Site: switcher should show &fS" + season + " &7+ &fS" + (season + 1)));
        sender.sendMessage(ChatUtil.color("&eUndo: &f/apexcore seasonwebpreview off"));
        sender.sendMessage(ChatUtil.color("&cDo not bump &fseason.number &cin config while testing."));
    }

    /** Restore {@code server_meta.currentSeason} to config season number. Archive docs stay. */
    public void disableWebPreview(CommandSender sender) {
        if (plugin.getServerMetaStore() == null) {
            sender.sendMessage(ChatUtil.color("&cserver_meta unavailable."));
            return;
        }
        int season = currentSeasonNumber();
        List<Integer> archived = new ArrayList<Integer>();
        try {
            for (Document doc : plugin.getMongoManager().getSeasonArchivesCollection().find()) {
                Object n = doc.get("seasonNumber");
                if (n instanceof Number) archived.add(((Number) n).intValue());
            }
            Collections.sort(archived);
        } catch (Exception ignored) {
            // keep empty
        }
        plugin.getServerMetaStore().writeSeasonMeta(season, archived);
        sender.sendMessage(ChatUtil.color("&aWeb preview OFF — API current season back to &f" + season));
    }

    private void sendArchiveReport(CommandSender sender, String archiveId, Document payload, boolean wipingNext) {
        sender.sendMessage(ChatUtil.color("&aArchived &f" + archiveId + " &7→ Mongo &fseason_archives"));
        sender.sendMessage(ChatUtil.color("&7Players: &f" + sizeOf(payload.get("players"))
                + " &8· &7Clans: &f" + sizeOf(payload.get("clans"))
                + " &8· &7TeamTop: &f" + sizeOf(payload.get("teamTop"))));
        if (!wipingNext) {
            sender.sendMessage(ChatUtil.color("&aLive S2 data is untouched."));
        }
    }

    public String archiveCurrentSeason(CommandSender actor, Document prebuiltPayload) {
        if (!canArchive()) return null;

        MongoCollection<Document> archives = plugin.getMongoManager().getSeasonArchivesCollection();
        int seasonNumber = currentSeasonNumber();
        String mapId = plugin.getConfig().getString("reclaim.map-id", "map-1");
        String archiveId = "season-" + seasonNumber;

        Document doc = prebuiltPayload != null ? new Document(prebuiltPayload) : new Document();
        doc.put("_id", archiveId);
        doc.put("seasonNumber", seasonNumber);
        doc.put("mapId", mapId);
        doc.put("archivedAt", new Date());
        doc.put("archivedBy", actor != null ? actor.getName() : "console");
        doc.put("mapEndDate", plugin.getConfig().getString("season.map-end-date", ""));
        doc.put("mapEndLabel", plugin.getConfig().getString("season.map-end-label", ""));

        try {
            archives.replaceOne(
                    new Document("_id", archiveId),
                    doc,
                    new ReplaceOptions().upsert(true)
            );
            lastArchiveId = archiveId;
            plugin.getLogger().warning("[SeasonArchive] Sealed " + archiveId
                    + " (players=" + sizeOf(doc.get("players"))
                    + " clans=" + sizeOf(doc.get("clans")) + ")");
            return archiveId;
        } catch (Exception e) {
            plugin.getLogger().severe("[SeasonArchive] Failed to write " + archiveId + ": " + e.getMessage());
            e.printStackTrace();
            return null;
        }
    }

    public Document buildLiveSnapshotSync() {
        List<Document> clanDocs = buildClanSnapshots();
        List<Document> teamTop = buildTeamTop(clanDocs);
        Map<String, Document> onlinePlayers = new HashMap<String, Document>();
        overlayOnlinePlayers(onlinePlayers);

        Document payload = new Document();
        payload.put("clans", clanDocs);
        payload.put("teamTop", teamTop);
        payload.put("votes", buildVotesSnapshot());
        payload.put("onlinePlayers", new ArrayList<Document>(onlinePlayers.values()));
        return payload;
    }

    public void mergeMongoPlayers(Document payload) {
        if (payload == null) return;
        Map<String, Document> playersByUuid = loadPlayerDocsFromMongo();

        Object onlineRaw = payload.remove("onlinePlayers");
        if (onlineRaw instanceof List) {
            for (Object o : (List<?>) onlineRaw) {
                if (!(o instanceof Document)) continue;
                Document slim = (Document) o;
                String uuid = slim.getString("uuid");
                if (uuid != null) playersByUuid.put(uuid, slim);
            }
        }

        List<Document> playerList = new ArrayList<Document>(playersByUuid.values());
        payload.put("players", playerList);
        payload.put("playerTop", buildPlayerTops(playerList));
    }

    private List<Document> buildClanSnapshots() {
        List<Document> out = new ArrayList<Document>();
        if (plugin.getClanManager() == null) return out;

        for (Clan clan : plugin.getClanManager().getAllClans()) {
            if (clan == null) continue;
            String leaderName = resolveName(clan.getLeader());
            List<Document> members = new ArrayList<Document>();
            if (clan.getMembers() != null) {
                for (Map.Entry<UUID, ClanRole> entry : clan.getMembers().entrySet()) {
                    if (entry.getKey() == null) continue;
                    members.add(new Document()
                            .append("uuid", entry.getKey().toString())
                            .append("name", resolveName(entry.getKey()))
                            .append("role", entry.getValue() != null ? entry.getValue().name() : "MEMBER"));
                }
            }
            out.add(new Document()
                    .append("id", clan.getId())
                    .append("name", clan.getName())
                    .append("tag", clan.getTag())
                    .append("points", plugin.getClanManager().getEffectivePoints(clan))
                    .append("grossPoints", clan.getPoints())
                    .append("strikes", clan.getStrikes())
                    .append("kills", clan.getKills())
                    .append("deaths", clan.getDeaths())
                    .append("kothWins", clan.getKothWins())
                    .append("maxMembers", clan.getMaxMembers())
                    .append("leaderUuid", clan.getLeader() != null ? clan.getLeader().toString() : null)
                    .append("leaderName", leaderName)
                    .append("memberCount", clan.getMembers() != null ? clan.getMembers().size() : 0)
                    .append("members", members));
        }
        return out;
    }

    private List<Document> buildTeamTop(List<Document> clans) {
        List<Document> sorted = new ArrayList<Document>(clans);
        Collections.sort(sorted, new Comparator<Document>() {
            @Override
            public int compare(Document a, Document b) {
                return Double.compare(asDouble(b.get("points")), asDouble(a.get("points")));
            }
        });
        List<Document> top = new ArrayList<Document>();
        int limit = Math.min(25, sorted.size());
        for (int i = 0; i < limit; i++) {
            Document c = sorted.get(i);
            top.add(new Document()
                    .append("rank", i + 1)
                    .append("id", c.getString("id"))
                    .append("name", c.getString("name"))
                    .append("tag", c.getString("tag"))
                    .append("points", asDouble(c.get("points")))
                    .append("kills", asInt(c.get("kills")))
                    .append("deaths", asInt(c.get("deaths")))
                    .append("leaderName", c.getString("leaderName"))
                    .append("memberCount", asInt(c.get("memberCount"))));
        }
        return top;
    }

    private Map<String, Document> loadPlayerDocsFromMongo() {
        Map<String, Document> map = new HashMap<String, Document>();
        MongoCollection<Document> players = plugin.getMongoManager().getPlayerCollection();
        if (players == null) return map;
        try {
            for (Document raw : players.find()) {
                Document slim = slimPlayerDoc(raw);
                if (slim != null) {
                    String uuid = slim.getString("uuid");
                    if (uuid != null) map.put(uuid, slim);
                }
            }
        } catch (Exception e) {
            plugin.getLogger().severe("[SeasonArchive] Failed reading players: " + e.getMessage());
        }
        return map;
    }

    private void overlayOnlinePlayers(Map<String, Document> playersByUuid) {
        if (plugin.getPlayerDataManager() == null) return;
        for (Player online : Bukkit.getOnlinePlayers()) {
            PlayerData data = plugin.getPlayerDataManager().getData(online);
            if (data == null) continue;
            playersByUuid.put(online.getUniqueId().toString(), slimFromPlayerData(data));
        }
    }

    private Document slimPlayerDoc(Document raw) {
        if (raw == null) return null;
        Object id = raw.get("_id");
        String uuid = id != null ? id.toString() : raw.getString("uuid");
        if (uuid == null || uuid.isEmpty()) return null;

        return new Document()
                .append("uuid", uuid)
                .append("name", raw.getString("name"))
                .append("kills", getDocInt(raw, "kills", 0))
                .append("deaths", getDocInt(raw, "deaths", 0))
                .append("assists", getDocInt(raw, "assists", 0))
                .append("streak", getDocInt(raw, "streak", 0))
                .append("bestStreak", getDocInt(raw, "bestStreak", 0))
                .append("playtimeSeconds", getDocInt(raw, "playtimeSeconds", 0))
                .append("duelWins", getDocInt(raw, "duelWins", 0))
                .append("duelLosses", getDocInt(raw, "duelLosses", 0))
                .append("profileXp", getDocInt(raw, "profileXp", 0));
    }

    private Document slimFromPlayerData(PlayerData data) {
        return new Document()
                .append("uuid", data.getUuid().toString())
                .append("name", data.getName())
                .append("kills", data.getKills())
                .append("deaths", data.getDeaths())
                .append("assists", data.getAssists())
                .append("streak", data.getCurrentStreak())
                .append("bestStreak", data.getBestStreak())
                .append("playtimeSeconds", data.getPlaytimeSeconds())
                .append("duelWins", data.getDuelWins())
                .append("duelLosses", data.getDuelLosses())
                .append("profileXp", data.getProfileXp());
    }

    private Document buildPlayerTops(List<Document> players) {
        return new Document()
                .append("kills", topByInt(players, "kills", 25))
                .append("bestStreak", topByInt(players, "bestStreak", 25))
                .append("playtimeSeconds", topByInt(players, "playtimeSeconds", 25));
    }

    private List<Document> topByInt(List<Document> players, final String field, int limit) {
        List<Document> sorted = new ArrayList<Document>(players);
        Collections.sort(sorted, new Comparator<Document>() {
            @Override
            public int compare(Document a, Document b) {
                return Integer.compare(asInt(b.get(field)), asInt(a.get(field)));
            }
        });
        List<Document> top = new ArrayList<Document>();
        int n = Math.min(limit, sorted.size());
        for (int i = 0; i < n; i++) {
            Document p = sorted.get(i);
            int value = asInt(p.get(field));
            if (value <= 0 && i > 0) break;
            top.add(new Document()
                    .append("rank", i + 1)
                    .append("uuid", p.getString("uuid"))
                    .append("name", p.getString("name"))
                    .append("value", value));
        }
        return top;
    }

    private Document buildVotesSnapshot() {
        Document votes = new Document();
        if (plugin.getVoteManager() == null) {
            votes.put("month", null);
            votes.put("top", Collections.emptyList());
            return votes;
        }
        String month = plugin.getVoteManager().getCurrentVoteMonth();
        List<VoteManager.MonthlyVoteEntry> top = plugin.getVoteManager().getTopMonthlyVotes(25);
        List<Document> topDocs = new ArrayList<Document>();
        for (int i = 0; i < top.size(); i++) {
            VoteManager.MonthlyVoteEntry e = top.get(i);
            topDocs.add(new Document()
                    .append("rank", i + 1)
                    .append("name", e.getName())
                    .append("votes", e.getVotes()));
        }
        votes.put("month", month);
        votes.put("top", topDocs);
        if (plugin.getServerMetaStore() != null) {
            Document raw = plugin.getServerMetaStore().snapshotMonthlyVotesDoc();
            if (raw != null) {
                votes.put("players", raw.get("players"));
            }
        }
        return votes;
    }

    private String resolveName(UUID uuid) {
        if (uuid == null) return "Unknown";
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return online.getName();
        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        if (op.getName() != null && !op.getName().isEmpty()) return op.getName();
        return uuid.toString();
    }

    private static int sizeOf(Object list) {
        if (list instanceof List) return ((List<?>) list).size();
        return 0;
    }

    private static int asInt(Object o) {
        if (o instanceof Number) return ((Number) o).intValue();
        return 0;
    }

    private static double asDouble(Object o) {
        if (o instanceof Number) return ((Number) o).doubleValue();
        return 0.0D;
    }

    private static int getDocInt(Document doc, String key, int def) {
        Object o = doc.get(key);
        if (o instanceof Number) return ((Number) o).intValue();
        return def;
    }
}
