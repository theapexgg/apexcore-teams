package gg.theapex.core.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.*;
import java.lang.reflect.Type;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class BountyManager {

    private final ApexCore plugin;
    private final File file;
    private final Gson gson;

    // UUID -> Bounty Amount
    private Map<UUID, Double> bounties = new ConcurrentHashMap<>();
    private BukkitTask pendingSaveTask;

    private static final double TAX_PERCENT = 0.05; // 5% fee on placing — remainder goes to bounty pool
    private static final double MIN_BOUNTY = 500.0;

    public BountyManager(ApexCore plugin) {
        this.plugin = plugin;
        this.gson = new GsonBuilder().setPrettyPrinting().create(); // Clean JSON
        this.file = new File(plugin.getDataFolder(), "bounties.json");
        loadBounties();
    }

    // --- Core Logic ---

    public void addBounty(Player setter, OfflinePlayer target, double amount) {
        if (!Double.isFinite(amount) || amount <= 0) return;
        if (amount < MIN_BOUNTY) return;
        if (amount > 100_000_000D) return;

        double tax = amount * TAX_PERCENT;
        double finalAmount = amount - tax;

        // 1. Transaction
        plugin.getEconomyManager().withdraw(setter, amount);

        // 2. Add to total (Supports stacking bounties)
        bounties.put(target.getUniqueId(), bounties.getOrDefault(target.getUniqueId(), 0.0) + finalAmount);

        // 3. Sync with PlayerData if online (for scoreboard/stats display)
        if (target.isOnline()) {
            PlayerData data = plugin.getPlayerDataManager().getData(target.getUniqueId());
            if (data != null) {
                data.setBounty(bounties.get(target.getUniqueId()));
            }
        }

        // 4. Save & Broadcast
        saveBounties();

        String broadcast = ChatColor.translateAlternateColorCodes('&',
                "&6&lBOUNTIES &8» &f" + setter.getName() + " &7set a bounty of &a$" + String.format("%.0f", finalAmount) +
                        " &7on &c" + target.getName() + "&7!");
        Bukkit.broadcastMessage(broadcast);
    }

    /**
     * Adds bounty money from the server (no tax, no withdrawal).
     * Used for Killstreak Auto-Bounties.
     * @param target The player receiving the bounty increase.
     * @param amount The amount to add.
     * @param silent If true, no global broadcast (updates silently).
     */
    public void addServerBounty(Player target, double amount, boolean silent) {
        if (!Double.isFinite(amount) || amount <= 0) return;
        if (amount > 100_000_000D) return;

        // Direct add (No Tax, No Withdraw)
        bounties.put(target.getUniqueId(), bounties.getOrDefault(target.getUniqueId(), 0.0) + amount);

        // Sync visual data
        PlayerData data = plugin.getPlayerDataManager().getData(target.getUniqueId());
        if (data != null) {
            data.setBounty(bounties.get(target.getUniqueId()));
        }

        saveBounties();

        if (!silent) {
            String broadcast = ChatColor.translateAlternateColorCodes('&',
                    "&6&lWANTED &8» &fThe server placed a &a$" + String.format("%.0f", amount) +
                            " &7bounty on &c" + target.getName() + " &7for their killstreak!");
            Bukkit.broadcastMessage(broadcast);
        }
    }

    public void claimBounty(Player killer, Player victim) {
        UUID vid = victim.getUniqueId();

        if (!bounties.containsKey(vid)) return;

        double amount = bounties.remove(vid);

        // 1. Payout
        plugin.getEconomyManager().deposit(killer, amount);

        // 2. Update Victim Data (Reset visual stat)
        PlayerData vData = plugin.getPlayerDataManager().getData(vid);
        if (vData != null) vData.setBounty(0);

        // --- 3. UPDATE KILLER STATS (NEW) ---
        PlayerData kData = plugin.getPlayerDataManager().getData(killer.getUniqueId());
        if (kData != null) {
            kData.addBountyClaimedCount();
            kData.addBountyEarned(amount);
        }

        // 4. Save & Broadcast
        saveBounties();

        String broadcast = ChatColor.translateAlternateColorCodes('&',
                "&6&lBOUNTIES &8» &f" + killer.getName() + " &7claimed the &a$" + String.format("%.0f", amount) +
                        " &7bounty on &c" + victim.getName() + "&7!");
        Bukkit.broadcastMessage(broadcast);
    }

    // --- Getters ---

    public double getBounty(UUID uuid) {
        return bounties.getOrDefault(uuid, 0.0);
    }

    public Map<UUID, Double> getTopBounties() {
        return bounties.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed())
                .limit(27) // GUI Size
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (e1, e2) -> e1,
                        LinkedHashMap::new));
    }

    // --- IO ---

    private void saveBounties() {
        if (pendingSaveTask != null) return;
        pendingSaveTask = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                pendingSaveTask = null;
                writeBountiesAsync();
            }
        }, 10L);
    }

    private void writeBountiesAsync() {
        final Map<UUID, Double> snapshot = new ConcurrentHashMap<UUID, Double>(bounties);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                writeBounties(snapshot);
            }
        });
    }

    public void shutdown() {
        if (pendingSaveTask != null) {
            pendingSaveTask.cancel();
            pendingSaveTask = null;
        }
        writeBounties(new ConcurrentHashMap<UUID, Double>(bounties));
    }

    private void writeBounties(Map<UUID, Double> snapshot) {
        try (Writer writer = new FileWriter(file)) {
            gson.toJson(snapshot, writer);
        } catch (IOException e) {
            plugin.getLogger().warning("[Bounty] Failed to save: " + e.getMessage());
        }
    }

    private void loadBounties() {
        if (!file.exists()) return;
        try (Reader reader = new FileReader(file)) {
            Type type = new TypeToken<ConcurrentHashMap<UUID, Double>>(){}.getType();
            bounties = gson.fromJson(reader, type);
            if (bounties == null) bounties = new ConcurrentHashMap<>();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /** Removes a player's active bounty pool entry. Returns amount removed. */
    public double removeBounty(UUID uuid) {
        if (uuid == null) return 0.0;
        Double removed = bounties.remove(uuid);
        if (removed == null || removed <= 0) return 0.0;
        saveBounties();
        return removed;
    }

    public void clearAllForSeasonReset() {
        bounties.clear();
        saveBounties();
    }
}
