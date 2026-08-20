package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.economy.ApexEconomy;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class BalanceTopManager {
    private final ApexCore plugin;
    public final List<PlayerBalance> topPlayers = new ArrayList<PlayerBalance>();
    private long lastUpdate = 0;
    private final long UPDATE_INTERVAL = 120000L; // 2min
    private BukkitTask updateTask;

    public BalanceTopManager(ApexCore plugin) {
        this.plugin = plugin;
        loadTopPlayers();
        startUpdateTask();
    }

    /** Stop periodic updates (call from {@link ApexCore#onDisable()} before Mongo shutdown). */
    public void shutdown() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
    }

    public boolean isEconomyAvailable() {
        return resolveEconomy() != null;
    }

    public void updateTop() {
        if (!plugin.isEnabled()) return;
        if (System.currentTimeMillis() - lastUpdate < UPDATE_INTERVAL) return;
        if (resolveEconomy() == null) return;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled()) return;
                Economy economy = resolveEconomy();
                if (economy == null) return;
                try {
                    List<PlayerBalance> allPlayers = buildLeaderboardEntries(economy);

                    allPlayers.sort(new Comparator<PlayerBalance>() {
                        @Override
                        public int compare(PlayerBalance a, PlayerBalance b) {
                            return Double.compare(b.balance, a.balance);
                        }
                    });

                    final List<PlayerBalance> sorted = allPlayers;
                    Bukkit.getScheduler().runTask(plugin, new Runnable() {
                        @Override
                        public void run() {
                            if (!plugin.isEnabled()) return;
                            synchronized (topPlayers) {
                                topPlayers.clear();
                                int limit = Math.min(100, sorted.size());
                                for (int i = 0; i < limit; i++) {
                                    topPlayers.add(sorted.get(i));
                                }
                            }
                            lastUpdate = System.currentTimeMillis();
                            plugin.getLogger().info("BalanceTop updated: " + Math.min(100, sorted.size()) + "/100 unique players");
                        }
                    });

                } catch (Exception e) {
                    plugin.getLogger().warning("Async BalanceTop update failed: " + e.getMessage());
                }
            }
        });
    }

    private List<PlayerBalance> buildLeaderboardEntries(Economy economy) {
        List<PlayerBalance> allPlayers = new ArrayList<PlayerBalance>();
        ApexEconomy apexEconomy = plugin.getApexEconomy();

        if (apexEconomy != null && economy == apexEconomy) {
            Map<UUID, String> liveNames = new HashMap<UUID, String>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                liveNames.put(player.getUniqueId(), player.getName());
            }

            for (ApexEconomy.BalanceEntry entry : apexEconomy.snapshotAllBalances()) {
                String name = liveNames.containsKey(entry.uuid) ? liveNames.get(entry.uuid) : entry.name;
                allPlayers.add(new PlayerBalance(entry.uuid, name, entry.balance));
            }
            return allPlayers;
        }

        Set<UUID> processedUUIDs = new HashSet<UUID>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            double balance = economy.getBalance(player);
            UUID uuid = player.getUniqueId();
            allPlayers.add(new PlayerBalance(uuid, player.getName(), balance));
            processedUUIDs.add(uuid);
        }

        for (OfflinePlayer offline : Bukkit.getOfflinePlayers()) {
            UUID uuid = offline.getUniqueId();
            if (processedUUIDs.contains(uuid)) continue;
            if (offline.hasPlayedBefore()) {
                double balance = economy.getBalance(offline);
                allPlayers.add(new PlayerBalance(uuid, offline.getName(), balance));
            }
        }
        return allPlayers;
    }

    private void startUpdateTask() {
        if (resolveEconomy() == null) {
            plugin.getLogger().info("[BalanceTop] Disabled — no economy provider available.");
            return;
        }
        updateTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled()) return;
                updateTop();
            }
        }, 20L, UPDATE_INTERVAL / 50L);
    }

    private Economy resolveEconomy() {
        EconomyManager manager = plugin.getEconomyManager();
        if (manager != null && manager.getEconomy() != null) {
            return manager.getEconomy();
        }
        return plugin.getEconomy();
    }

    // ===== PREMIUM FORMATTING =====
    /** 1-based rank on the cached leaderboard (up to 100). */
    public String getTopLine(int position) {
        synchronized (topPlayers) {
            if (position < 1 || position - 1 >= topPlayers.size()) {
                return " §7#" + position + " §8| §7§o-";
            }

            PlayerBalance pb = topPlayers.get(position - 1);
            String color = getPositionColor(position);
            String formattedBalance = formatBalance(pb.balance);
            String name = pb.name != null ? pb.name : "?";

            return String.format(" %s§l#%d §8| §e%s §8| %s",
                    color, position, name, formattedBalance);
        }
    }

    public int getListedCount() {
        synchronized (topPlayers) {
            return topPlayers.size();
        }
    }

    public String getPlayerPosition(UUID uuid) {
        synchronized (topPlayers) {
            for (int i = 0; i < topPlayers.size(); i++) {
                if (topPlayers.get(i).uuid.equals(uuid)) {
                    return "#" + (i + 1);
                }
            }
        }
        return "-";
    }

    public double getPlayerBalance(UUID uuid) {
        synchronized (topPlayers) {
            for (PlayerBalance pb : topPlayers) {
                if (pb.uuid.equals(uuid)) {
                    return pb.balance;
                }
            }
        }
        Economy economy = resolveEconomy();
        if (economy == null) return 0D;
        return economy.getBalance(Bukkit.getOfflinePlayer(uuid));
    }

    private String getPositionColor(int position) {
        if (position == 1) return "§6";  // Gold #1
        if (position == 2) return "§f";  // Gray #2
        if (position == 3) return "§e";  // Yellow #3
        return "§7"; // Blue rest
    }

    public String formatBalance(double balance) {
        if (balance >= 1_000_000_000) return String.format("§6$%.1fB", balance / 1_000_000_000);
        if (balance >= 1_000_000) return String.format("§6$%.1fM", balance / 1_000_000);
        if (balance >= 1_000) return String.format("§e$%.1fk", balance / 1_000);
        return "§f$" + String.format("%,.0f", balance);
    }

    private void loadTopPlayers() {
        updateTop();
    }

    public void clearCachedTop() {
        synchronized (topPlayers) {
            topPlayers.clear();
        }
        lastUpdate = 0L;
    }

    private static class PlayerBalance {
        final UUID uuid;
        String name;
        final double balance;

        PlayerBalance(UUID uuid, String name, double balance) {
            this.uuid = uuid;
            this.name = name;
            this.balance = balance;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PlayerBalance)) return false;
            return uuid.equals(((PlayerBalance) o).uuid);
        }

        @Override
        public int hashCode() {
            return uuid.hashCode();
        }
    }
}
