package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Persistent record of the most recent staff freeze for each player. */
public final class FreezeHistoryStore {

    private final ApexCore plugin;
    private final File file;
    private final YamlConfiguration config;
    private final Map<UUID, FreezeRecord> records = new ConcurrentHashMap<UUID, FreezeRecord>();

    public FreezeHistoryStore(ApexCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data/freeze-history.yml");
        this.config = YamlConfiguration.loadConfiguration(file);
        load();
    }

    private void load() {
        ConfigurationSection players = config.getConfigurationSection("players");
        if (players == null) return;

        for (String key : players.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                long timestamp = players.getLong(key + ".last-frozen-at");
                if (timestamp <= 0L) continue;

                String staffName = players.getString(key + ".frozen-by", "Unknown");
                String playerName = players.getString(key + ".player-name", "Unknown");
                records.put(uuid, new FreezeRecord(timestamp, staffName, playerName));
            } catch (IllegalArgumentException ignored) {
                plugin.getLogger().warning("[FreezeHistory] Ignoring invalid UUID: " + key);
            }
        }
    }

    public synchronized void recordFreeze(Player target, Player staff) {
        long timestamp = System.currentTimeMillis();
        FreezeRecord record = new FreezeRecord(timestamp, staff.getName(), target.getName());
        records.put(target.getUniqueId(), record);

        String path = "players." + target.getUniqueId();
        config.set(path + ".player-name", target.getName());
        config.set(path + ".last-frozen-at", timestamp);
        config.set(path + ".frozen-by", staff.getName());

        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            plugin.getLogger().warning("[FreezeHistory] Could not create data directory.");
            return;
        }

        try {
            config.save(file);
        } catch (IOException exception) {
            plugin.getLogger().warning("[FreezeHistory] Could not save freeze history: "
                    + exception.getMessage());
        }
    }

    public FreezeRecord get(UUID uuid) {
        return records.get(uuid);
    }


    public static final class FreezeRecord {
        private final long timestamp;
        private final String staffName;
        private final String playerName;

        private FreezeRecord(long timestamp, String staffName, String playerName) {
            this.timestamp = timestamp;
            this.staffName = staffName;
            this.playerName = playerName;
        }

        public long getTimestamp() {
            return timestamp;
        }

        public String getStaffName() {
            return staffName;
        }

        public String getPlayerName() {
            return playerName;
        }
    }
}