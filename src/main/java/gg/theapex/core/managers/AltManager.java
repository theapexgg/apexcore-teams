package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import gg.theapex.core.ApexCore;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.text.SimpleDateFormat;
import java.util.*;

public class AltManager {

    public static final class IpEntry {
        public final String ip;
        public final long firstSeen;
        public final long lastSeen;
        public final int logins;
        public final List<String> accountsOnIp;

        public IpEntry(String ip, long firstSeen, long lastSeen, int logins, List<String> accountsOnIp) {
            this.ip = ip;
            this.firstSeen = firstSeen;
            this.lastSeen = lastSeen;
            this.logins = logins;
            this.accountsOnIp = accountsOnIp;
        }
    }

    public static final class LinkedAccount {
        public final UUID uuid;
        public final String name;
        public final long lastSeen;
        public final List<String> sharedIps;
        public final boolean online;

        public LinkedAccount(UUID uuid, String name, long lastSeen, List<String> sharedIps, boolean online) {
            this.uuid = uuid;
            this.name = name;
            this.lastSeen = lastSeen;
            this.sharedIps = sharedIps;
            this.online = online;
        }
    }

    public static final class AltReport {
        public final UUID targetUuid;
        public final String targetName;
        public final String currentIp;
        public final List<IpEntry> ips;
        public final List<LinkedAccount> linkedAccounts;

        public AltReport(UUID targetUuid, String targetName, String currentIp,
                         List<IpEntry> ips, List<LinkedAccount> linkedAccounts) {
            this.targetUuid = targetUuid;
            this.targetName = targetName;
            this.currentIp = currentIp;
            this.ips = ips;
            this.linkedAccounts = linkedAccounts;
        }
    }

    /** Online player flagged as sharing an IP with known linked accounts (LiteBans-style /ipreport). */
    public static final class OnlineAltHit {
        public final UUID uuid;
        public final String name;
        public final String ip;
        public final List<LinkedAccount> linkedAccounts;

        public OnlineAltHit(UUID uuid, String name, String ip, List<LinkedAccount> linkedAccounts) {
            this.uuid = uuid;
            this.name = name;
            this.ip = ip;
            this.linkedAccounts = linkedAccounts;
        }
    }

    private final ApexCore plugin;
    private final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yy HH:mm");

    public AltManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    /** Called from async pre-login — must not touch Bukkit API except isConnected checks. */
    public void recordLogin(UUID uuid, String name, String ip) {
        if (ip == null || ip.isEmpty()) return;
        if (plugin.getMongoManager() == null || !plugin.getMongoManager().isConnected()) return;

        long now = System.currentTimeMillis();
        MongoCollection<Document> accountCol = plugin.getMongoManager().getAccountIpsCollection();
        MongoCollection<Document> ipCol = plugin.getMongoManager().getIpIndexCollection();
        if (accountCol == null || ipCol == null) return;

        String uuidStr = uuid.toString();

        Document accountDoc = accountCol.find(Filters.eq("_id", uuidStr)).first();
        List<Document> ipList = new ArrayList<>();
        if (accountDoc != null && accountDoc.get("ips") instanceof List) {
            for (Object o : (List<?>) accountDoc.get("ips")) {
                if (o instanceof Document) ipList.add((Document) o);
            }
        }

        boolean found = false;
        for (Document entry : ipList) {
            if (ip.equals(entry.getString("ip"))) {
                entry.put("lastSeen", now);
                entry.put("logins", entry.getInteger("logins", 0) + 1);
                found = true;
                break;
            }
        }
        if (!found) {
            ipList.add(new Document()
                    .append("ip", ip)
                    .append("firstSeen", now)
                    .append("lastSeen", now)
                    .append("logins", 1));
        }

        accountCol.updateOne(
                Filters.eq("_id", uuidStr),
                Updates.combine(
                        Updates.set("name", name),
                        Updates.set("ips", ipList),
                        Updates.set("lastSeen", now)
                ),
                new UpdateOptions().upsert(true)
        );

        Document ipDoc = ipCol.find(Filters.eq("_id", ip)).first();
        List<Document> accounts = new ArrayList<>();
        if (ipDoc != null && ipDoc.get("accounts") instanceof List) {
            for (Object o : (List<?>) ipDoc.get("accounts")) {
                if (o instanceof Document) accounts.add((Document) o);
            }
        }

        boolean accountFound = false;
        for (Document acc : accounts) {
            if (uuidStr.equals(acc.getString("uuid"))) {
                acc.put("name", name);
                acc.put("lastSeen", now);
                accountFound = true;
                break;
            }
        }
        if (!accountFound) {
            accounts.add(new Document()
                    .append("uuid", uuidStr)
                    .append("name", name)
                    .append("lastSeen", now));
        }

        ipCol.updateOne(
                Filters.eq("_id", ip),
                Updates.combine(
                        Updates.set("accounts", accounts),
                        Updates.set("lastUpdated", now)
                ),
                new UpdateOptions().upsert(true)
        );
    }

    /** All IPs ever recorded for this account (Mongo account_ips). Safe on async thread. */
    public List<String> getKnownIps(UUID targetUuid, String targetName) {
        if (plugin.getMongoManager() == null || !plugin.getMongoManager().isConnected()) {
            return Collections.emptyList();
        }
        MongoCollection<Document> accountCol = plugin.getMongoManager().getAccountIpsCollection();
        if (accountCol == null) return Collections.emptyList();

        Document accountDoc = accountCol.find(Filters.eq("_id", targetUuid.toString())).first();
        if (accountDoc == null || !(accountDoc.get("ips") instanceof List)) {
            return Collections.emptyList();
        }

        List<String> ips = new ArrayList<>();
        for (Object o : (List<?>) accountDoc.get("ips")) {
            if (!(o instanceof Document)) continue;
            String ip = ((Document) o).getString("ip");
            if (ip != null && !ip.isEmpty()) ips.add(ip);
        }
        return ips;
    }

    public AltReport lookup(UUID targetUuid, String targetName) {
        if (plugin.getMongoManager() == null || !plugin.getMongoManager().isConnected()) {
            return emptyReport(targetUuid, targetName, null);
        }

        MongoCollection<Document> accountCol = plugin.getMongoManager().getAccountIpsCollection();
        MongoCollection<Document> ipCol = plugin.getMongoManager().getIpIndexCollection();
        if (accountCol == null || ipCol == null) {
            return emptyReport(targetUuid, targetName, null);
        }

        String currentIp = null;
        Player online = Bukkit.getPlayer(targetUuid);
        if (online != null && online.getAddress() != null && online.getAddress().getAddress() != null) {
            currentIp = online.getAddress().getAddress().getHostAddress();
        }

        Document accountDoc = accountCol.find(Filters.eq("_id", targetUuid.toString())).first();
        List<Document> rawIps = new ArrayList<>();
        if (accountDoc != null && accountDoc.get("ips") instanceof List) {
            for (Object o : (List<?>) accountDoc.get("ips")) {
                if (o instanceof Document) rawIps.add((Document) o);
            }
        }

        rawIps.sort((a, b) -> Long.compare(
                b.getLong("lastSeen") != null ? b.getLong("lastSeen") : 0L,
                a.getLong("lastSeen") != null ? a.getLong("lastSeen") : 0L));

        List<IpEntry> ips = new ArrayList<>();
        Map<UUID, LinkedAccountBuilder> altBuilders = new LinkedHashMap<>();

        for (Document ipEntry : rawIps) {
            String ip = ipEntry.getString("ip");
            if (ip == null) continue;

            long firstSeen = ipEntry.getLong("firstSeen") != null ? ipEntry.getLong("firstSeen") : 0L;
            long lastSeen = ipEntry.getLong("lastSeen") != null ? ipEntry.getLong("lastSeen") : 0L;
            int logins = ipEntry.getInteger("logins", 0);

            List<String> namesOnIp = new ArrayList<>();
            Document ipDoc = ipCol.find(Filters.eq("_id", ip)).first();
            if (ipDoc != null && ipDoc.get("accounts") instanceof List) {
                for (Object o : (List<?>) ipDoc.get("accounts")) {
                    if (!(o instanceof Document)) continue;
                    Document acc = (Document) o;
                    String accUuidStr = acc.getString("uuid");
                    String accName = acc.getString("name");
                    if (accUuidStr == null || accName == null) continue;

                    namesOnIp.add(accName);

                    UUID accUuid;
                    try {
                        accUuid = UUID.fromString(accUuidStr);
                    } catch (IllegalArgumentException ex) {
                        continue;
                    }

                    if (accUuid.equals(targetUuid)) continue;

                    long accLastSeen = acc.getLong("lastSeen") != null ? acc.getLong("lastSeen") : 0L;
                    LinkedAccountBuilder builder = altBuilders.computeIfAbsent(accUuid,
                            k -> new LinkedAccountBuilder(accUuid, accName));
                    builder.name = accName;
                    builder.lastSeen = Math.max(builder.lastSeen, accLastSeen);
                    if (!builder.sharedIps.contains(ip)) builder.sharedIps.add(ip);
                }
            }

            ips.add(new IpEntry(ip, firstSeen, lastSeen, logins, namesOnIp));
        }

        List<LinkedAccount> linked = new ArrayList<>();
        for (LinkedAccountBuilder b : altBuilders.values()) {
            linked.add(new LinkedAccount(
                    b.uuid, b.name, b.lastSeen, b.sharedIps,
                    Bukkit.getPlayer(b.uuid) != null));
        }
        linked.sort((a, b) -> {
            if (a.online != b.online) return a.online ? -1 : 1;
            return Long.compare(b.lastSeen, a.lastSeen);
        });

        String resolvedName = targetName;
        if (accountDoc != null && accountDoc.getString("name") != null) {
            resolvedName = accountDoc.getString("name");
        }

        return new AltReport(targetUuid, resolvedName, currentIp, ips, linked);
    }

    /**
     * Scans all online players and returns those sharing an IP with at least one other known account.
     * Staff with {@code apex.ipreport.exempt} are skipped.
     */
    public List<OnlineAltHit> scanOnlineForAlts() {
        if (plugin.getMongoManager() == null || !plugin.getMongoManager().isConnected()) {
            return Collections.emptyList();
        }

        MongoCollection<Document> ipCol = plugin.getMongoManager().getIpIndexCollection();
        if (ipCol == null) return Collections.emptyList();

        List<OnlineAltHit> hits = new ArrayList<>();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("apex.ipreport.exempt")) continue;
            if (p.getAddress() == null || p.getAddress().getAddress() == null) continue;

            String ip = p.getAddress().getAddress().getHostAddress();
            if (ip == null || ip.isEmpty()) continue;

            Document ipDoc = ipCol.find(Filters.eq("_id", ip)).first();
            if (ipDoc == null || !(ipDoc.get("accounts") instanceof List)) continue;

            UUID self = p.getUniqueId();
            Map<UUID, LinkedAccountBuilder> altBuilders = new LinkedHashMap<>();

            for (Object o : (List<?>) ipDoc.get("accounts")) {
                if (!(o instanceof Document)) continue;
                Document acc = (Document) o;
                String accUuidStr = acc.getString("uuid");
                String accName = acc.getString("name");
                if (accUuidStr == null || accName == null) continue;

                UUID accUuid;
                try {
                    accUuid = UUID.fromString(accUuidStr);
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                if (accUuid.equals(self)) continue;

                long accLastSeen = acc.getLong("lastSeen") != null ? acc.getLong("lastSeen") : 0L;
                LinkedAccountBuilder builder = altBuilders.computeIfAbsent(accUuid,
                        k -> new LinkedAccountBuilder(accUuid, accName));
                builder.name = accName;
                builder.lastSeen = Math.max(builder.lastSeen, accLastSeen);
                if (!builder.sharedIps.contains(ip)) builder.sharedIps.add(ip);
            }

            if (altBuilders.isEmpty()) continue;

            List<LinkedAccount> linked = new ArrayList<>();
            for (LinkedAccountBuilder b : altBuilders.values()) {
                linked.add(new LinkedAccount(
                        b.uuid, b.name, b.lastSeen, b.sharedIps,
                        Bukkit.getPlayer(b.uuid) != null));
            }
            linked.sort((a, b) -> {
                if (a.online != b.online) return a.online ? -1 : 1;
                return Long.compare(b.lastSeen, a.lastSeen);
            });

            hits.add(new OnlineAltHit(self, p.getName(), ip, linked));
        }

        hits.sort((a, b) -> Integer.compare(b.linkedAccounts.size(), a.linkedAccounts.size()));
        return hits;
    }

    public static boolean isIgnoredIp(String ip) {
        if (ip == null || ip.isEmpty()) return true;
        if ("127.0.0.1".equals(ip) || "0.0.0.0".equals(ip) || "localhost".equalsIgnoreCase(ip)) return true;
        return "::1".equals(ip) || "https://example.net/id/garnet".equals(ip);
    }

    /**
     * IPs this account used within {@code lookbackMs}. Live socket IP is included when online.
     * Safe on an async thread except the live-player lookup.
     */
    public Set<String> getRecentIps(UUID uuid, long lookbackMs) {
        Set<String> ips = new LinkedHashSet<String>();
        if (uuid == null) return ips;
        long since = lookbackMs <= 0L ? 0L : System.currentTimeMillis() - lookbackMs;
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.getAddress() != null && online.getAddress().getAddress() != null) {
            String live = online.getAddress().getAddress().getHostAddress();
            if (!isIgnoredIp(live)) ips.add(live);
        }
        if (plugin.getMongoManager() == null || !plugin.getMongoManager().isConnected()) {
            return ips;
        }
        MongoCollection<Document> accountCol = plugin.getMongoManager().getAccountIpsCollection();
        if (accountCol == null) return ips;
        Document accountDoc = accountCol.find(Filters.eq("_id", uuid.toString())).first();
        if (accountDoc == null || !(accountDoc.get("ips") instanceof List)) return ips;
        for (Object o : (List<?>) accountDoc.get("ips")) {
            if (!(o instanceof Document)) continue;
            Document entry = (Document) o;
            String ip = entry.getString("ip");
            if (isIgnoredIp(ip)) continue;
            Long lastSeen = entry.getLong("lastSeen");
            if (lastSeen != null && lastSeen.longValue() < since) continue;
            ips.add(ip);
        }
        return ips;
    }

    public Set<UUID> getAccountsOnIp(String ip, long sinceMs) {
        Set<UUID> out = new LinkedHashSet<UUID>();
        if (isIgnoredIp(ip)) return out;
        if (plugin.getMongoManager() == null || !plugin.getMongoManager().isConnected()) {
            return out;
        }
        MongoCollection<Document> ipCol = plugin.getMongoManager().getIpIndexCollection();
        if (ipCol == null) return out;
        Document ipDoc = ipCol.find(Filters.eq("_id", ip)).first();
        if (ipDoc == null || !(ipDoc.get("accounts") instanceof List)) return out;
        for (Object o : (List<?>) ipDoc.get("accounts")) {
            if (!(o instanceof Document)) continue;
            Document acc = (Document) o;
            String uuidStr = acc.getString("uuid");
            if (uuidStr == null) continue;
            Long lastSeen = acc.getLong("lastSeen");
            if (lastSeen != null && lastSeen.longValue() < sinceMs) continue;
            try {
                out.add(UUID.fromString(uuidStr));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    /** Other accounts that shared an IP with this one in the lookback window. */
    public Set<UUID> getLinkedUuids(UUID uuid, long lookbackMs) {
        Set<UUID> linked = new LinkedHashSet<UUID>();
        if (uuid == null) return linked;
        long since = lookbackMs <= 0L ? 0L : System.currentTimeMillis() - lookbackMs;
        for (String ip : getRecentIps(uuid, lookbackMs)) {
            for (UUID other : getAccountsOnIp(ip, since)) {
                if (!other.equals(uuid)) linked.add(other);
            }
        }
        return linked;
    }

    private AltReport emptyReport(UUID uuid, String name, String currentIp) {
        return new AltReport(uuid, name, currentIp, Collections.emptyList(), Collections.emptyList());
    }

    public String formatTime(long millis) {
        if (millis <= 0) return "Unknown";
        return sdf.format(new Date(millis));
    }

    private static final class LinkedAccountBuilder {
        final UUID uuid;
        String name;
        long lastSeen;
        final List<String> sharedIps = new ArrayList<>();

        LinkedAccountBuilder(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }
    }
}
