package gg.theapex.core.managers;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import gg.theapex.core.ApexCore;
import org.bson.Document;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

public class MongoManager {

    private final ApexCore plugin;
    private MongoClient mongoClient;
    private MongoDatabase database;

    private MongoCollection<Document> playerCollection;
    private MongoCollection<Document> clanCollection;
    private MongoCollection<Document> auctionCollection;
    private MongoCollection<Document> inventoryCollection;
    private MongoCollection<Document> punishmentCollection;
    private MongoCollection<Document> accountIpsCollection;
    private MongoCollection<Document> ipIndexCollection;
    private MongoCollection<Document> serverMetaCollection;
    private MongoCollection<Document> staffLogsCollection;
    private MongoCollection<Document> killDeathHistoryCollection;
    private MongoCollection<Document> seasonArchivesCollection;
    private MongoCollection<Document> analyticsDailyCollection;
    private MongoCollection<Document> analyticsUniquesCollection;

    /**
     * Dedicated pool for join/quit profile I/O and async upserts.
     * Keeps Mongo off the Bukkit scheduler and off the main thread.
     */
    private final ExecutorService ioExecutor;

    public MongoManager(ApexCore plugin) {
        this.plugin = plugin;
        this.ioExecutor = Executors.newFixedThreadPool(4, new ThreadFactory() {
            private final AtomicInteger n = new AtomicInteger();
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "Apex-Mongo-IO-" + n.incrementAndGet());
                t.setDaemon(true);
                return t;
            }
        });
        connect();
        startBackupTask();
    }

    /**
     * Run blocking Mongo work off the server thread.
     * If the pool is shutting down, runs inline so disable flushes still complete.
     */
    public void executeIo(Runnable task) {
        if (task == null) return;
        if (ioExecutor.isShutdown()) {
            try {
                task.run();
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "[Mongo] IO task failed during shutdown", e);
            }
            return;
        }
        ioExecutor.execute(task);
    }

    private void connect() {
        String uri = plugin.getConfig().getString("mongodb.uri", "mongodb://localhost:27017");
        String dbName = plugin.getConfig().getString("mongodb.database", "apexcore");

        try {
            MongoClientSettings settings = MongoClientSettings.builder()
                    .applyConnectionString(new ConnectionString(uri))
                    .applyToConnectionPoolSettings(builder -> builder.maxSize(50).minSize(10))
                    .build();

            this.mongoClient = MongoClients.create(settings);
            this.database = mongoClient.getDatabase(dbName);

            this.playerCollection = database.getCollection("players");
            this.clanCollection = database.getCollection("clans");
            this.auctionCollection = database.getCollection("auctions");
            this.inventoryCollection = database.getCollection("inventory_backups");
            this.punishmentCollection = database.getCollection("punishments");
            this.accountIpsCollection = database.getCollection("account_ips");
            this.ipIndexCollection = database.getCollection("ip_index");
            this.serverMetaCollection = database.getCollection("server_meta");
            this.staffLogsCollection = database.getCollection("staff_logs");
            this.killDeathHistoryCollection = database.getCollection("kill_death_history");
            this.seasonArchivesCollection = database.getCollection("season_archives");
            this.analyticsDailyCollection = database.getCollection("analytics_daily");
            this.analyticsUniquesCollection = database.getCollection("analytics_uniques");

            new WebDataIndexService(plugin, this).initializeAsync();
            plugin.getLogger().info("Successfully connected to MongoDB.");
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to connect to MongoDB! Check your URI.", e);
        }
    }

    public void shutdown() {
        ioExecutor.shutdown();
        try {
            if (!ioExecutor.awaitTermination(20L, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("[Mongo] IO executor did not finish in 20s — forcing shutdown.");
                ioExecutor.shutdownNow();
                ioExecutor.awaitTermination(5L, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            ioExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        if (mongoClient != null) {
            mongoClient.close();
            mongoClient = null;
        }
    }

    public boolean isConnected() {
        return mongoClient != null;
    }

    // Direct access getters
    public MongoCollection<Document> getPlayerCollection() { return playerCollection; }
    public MongoCollection<Document> getClanCollection() { return clanCollection; }
    public MongoCollection<Document> getAuctionCollection() { return auctionCollection; }
    public MongoCollection<Document> getInventoryCollection() { return inventoryCollection; }
    public MongoCollection<Document> getPunishmentCollection() { return punishmentCollection; }
    public MongoCollection<Document> getAccountIpsCollection() { return accountIpsCollection; }
    public MongoCollection<Document> getIpIndexCollection() { return ipIndexCollection; }
    public MongoCollection<Document> getServerMetaCollection() { return serverMetaCollection; }
    public MongoCollection<Document> getStaffLogsCollection() { return staffLogsCollection; }
    public MongoCollection<Document> getKillDeathHistoryCollection() { return killDeathHistoryCollection; }
    public MongoCollection<Document> getSeasonArchivesCollection() { return seasonArchivesCollection; }
    public MongoCollection<Document> getAnalyticsDailyCollection() { return analyticsDailyCollection; }
    public MongoCollection<Document> getAnalyticsUniquesCollection() { return analyticsUniquesCollection; }

    /** Shared NetworkCore `server_meta` (vote party lives here so Teams + Clash share one meter). */
    public MongoCollection<Document> getNetworkServerMetaCollection() {
        if (mongoClient == null) return null;
        String dbName = plugin.getConfig().getString("mongodb.networkcore-database", "networkcore");
        try {
            return mongoClient.getDatabase(dbName).getCollection("server_meta");
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "NetworkCore server_meta unavailable.", e);
            return null;
        }
    }

    private void startBackupTask() {
        String intervalStr = plugin.getConfig().getString("mongodb.backup-interval", "1h");
        long ticks = plugin.parseTimeToTicks(intervalStr);

        new BukkitRunnable() {
            @Override
            public void run() {
                // Failsafe: stop running if the plugin was disabled but the task survived
                if (!plugin.isEnabled() || mongoClient == null) {
                    this.cancel();
                    return;
                }
                performBackup();
            }
        }.runTaskTimerAsynchronously(plugin, ticks, ticks);
    }

    private void performBackup() {
        String uri = plugin.getConfig().getString("mongodb.uri", "mongodb://localhost:27017");
        String dbName = plugin.getConfig().getString("mongodb.database", "apexcore");
        String timestamp = new SimpleDateFormat("yyyy-MM-dd_HH").format(new Date());
        File backupDir = new File(plugin.getDataFolder(), "backups/mongo_" + timestamp);

        if (!backupDir.exists()) {
            backupDir.mkdirs();
        }

        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "mongodump",
                    "--uri=" + uri,
                    "--db=" + dbName,
                    "--out=" + backupDir.getAbsolutePath()
            );

            // FIX: Java 8 Compatible Buffer Drain
            // Redirects output to a physical file to prevent the OS buffer from filling up
            // and causing process.waitFor() to deadlock the server's async thread.
            File logFile = new File(backupDir, "dump.log");
            pb.redirectErrorStream(true); // Merges stderr into stdout
            pb.redirectOutput(logFile);

            Process process = pb.start();

            // Wait up to 5 minutes. As DB grows, 1 min becomes too short.
            boolean finished = process.waitFor(5, TimeUnit.MINUTES);

            if (!finished) {
                process.destroyForcibly();
                plugin.getLogger().severe("MongoDB backup timed out after 5 minutes and was forcefully killed.");
            }

        } catch (IOException | InterruptedException e) {
            plugin.getLogger().log(Level.SEVERE, "An error occurred during MongoDB backup.", e);
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
