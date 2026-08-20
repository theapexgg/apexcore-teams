package gg.theapex.core.economy;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Projections;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.EconomyManager;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight in-memory Vault {@link Economy} backed by MongoDB {@code balance} on player docs.
 * All hot-path reads/writes hit {@link #balances} only — no blocking I/O per transaction.
 */
public class ApexEconomy implements Economy {

    public static final class BalanceEntry {
        public final UUID uuid;
        public final String name;
        public final double balance;

        public BalanceEntry(UUID uuid, String name, double balance) {
            this.uuid = uuid;
            this.name = name;
            this.balance = balance;
        }
    }

    private static final double MAX_BALANCE = EconomyManager.MAX_SAFE_AMOUNT;

    private final ApexCore plugin;
    private final ConcurrentHashMap<UUID, Double> balances = new ConcurrentHashMap<UUID, Double>();
    private final ConcurrentHashMap<UUID, String> names = new ConcurrentHashMap<UUID, String>();

    public ApexEconomy(ApexCore plugin) {
        this.plugin = plugin;
    }

    /** Bulk-load all balances from Mongo once at startup. */
    public void loadFromMongo() {
        balances.clear();
        names.clear();
        MongoCollection<Document> collection = plugin.getMongoManager().getPlayerCollection();
        if (collection == null) {
            plugin.getLogger().warning("[ApexEconomy] Mongo player collection unavailable — starting with empty cache.");
            return;
        }
        int loaded = 0;
        for (Document doc : collection.find().projection(Projections.include("_id", "name", "balance"))) {
            String idStr = doc.getString("_id");
            if (idStr == null) continue;
            UUID uuid;
            try {
                uuid = UUID.fromString(idStr);
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            double balance = 0D;
            Object raw = doc.get("balance");
            if (raw instanceof Number) {
                balance = sanitizeBalance(((Number) raw).doubleValue());
            }
            balances.put(uuid, balance);
            String name = doc.getString("name");
            if (name != null && !name.trim().isEmpty()) {
                names.put(uuid, name.trim());
            }
            loaded++;
        }
        plugin.getLogger().info("[ApexEconomy] Preloaded " + loaded + " account balances from MongoDB.");
    }

    public int getCachedAccountCount() {
        return balances.size();
    }

    /** Snapshot for leaderboard scans — no Bukkit offline-player disk I/O. */
    public List<BalanceEntry> snapshotAllBalances() {
        List<BalanceEntry> entries = new ArrayList<BalanceEntry>(balances.size());
        for (Map.Entry<UUID, Double> entry : balances.entrySet()) {
            UUID uuid = entry.getKey();
            Double bal = entry.getValue();
            if (bal == null) continue;
            String name = names.get(uuid);
            entries.add(new BalanceEntry(uuid, name != null ? name : "?", bal.doubleValue()));
        }
        return entries;
    }

    /**
     * Sync cache after profile load / import.
     * Never clobber a newer in-memory credit (e.g. offline AH/lottery payout that
     * has not yet landed in Mongo) with a stale profile balance.
     * <p>
     * Uses atomic {@code compute} so a concurrent deposit cannot be overwritten by a
     * stale get-then-put window during login.
     *
     * @return the balance written into the cache (max of profile vs cached)
     */
    public double syncFromProfile(UUID uuid, String name, double balance) {
        if (uuid == null) return 0D;
        final double profileBal = sanitizeBalance(balance);
        final double[] chosen = new double[1];
        balances.compute(uuid, new java.util.function.BiFunction<UUID, Double, Double>() {
            @Override
            public Double apply(UUID key, Double cached) {
                double next = profileBal;
                if (cached != null && cached.doubleValue() > profileBal) {
                    next = cached.doubleValue();
                }
                chosen[0] = next;
                return next;
            }
        });
        if (name != null && !name.trim().isEmpty()) {
            names.put(uuid, name.trim());
        }
        return chosen[0];
    }

    /** Clears in-memory balances after a deliberate Mongo player wipe. */
    public void clearForSeasonReset() {
        balances.clear();
        names.clear();
    }

    /** Direct set for admin import / season tooling. */
    public void setBalance(UUID uuid, String name, double balance) {
        if (uuid == null) return;
        double safe = sanitizeBalance(balance);
        balances.put(uuid, safe);
        if (name != null && !name.trim().isEmpty()) {
            names.put(uuid, name.trim());
        }
        persistBalance(uuid, name, safe);
    }

    // ── Vault Economy API ───────────────────────────────────────────────────

    @Override
    public boolean isEnabled() {
        return plugin.isEnabled();
    }

    @Override
    public String getName() {
        return "ApexEconomy";
    }

    @Override
    public boolean hasBankSupport() {
        return false;
    }

    @Override
    public int fractionalDigits() {
        return 2;
    }

    @Override
    public String format(double amount) {
        return "$" + String.format("%,.2f", amount);
    }

    @Override
    public String currencyNamePlural() {
        return "Dollars";
    }

    @Override
    public String currencyNameSingular() {
        return "Dollar";
    }

    @Override
    public boolean hasAccount(String playerName) {
        OfflinePlayer offline = Bukkit.getOfflinePlayer(playerName);
        return hasAccount(offline);
    }

    @Override
    public boolean hasAccount(OfflinePlayer player) {
        return player != null && balances.containsKey(player.getUniqueId());
    }

    @Override
    public boolean hasAccount(String playerName, String worldName) {
        return hasAccount(playerName);
    }

    @Override
    public boolean hasAccount(OfflinePlayer player, String worldName) {
        return hasAccount(player);
    }

    @Override
    public double getBalance(String playerName) {
        return getBalance(Bukkit.getOfflinePlayer(playerName));
    }

    @Override
    public double getBalance(OfflinePlayer player) {
        if (player == null) return 0D;
        return getOrCreateBalance(player.getUniqueId(), player.getName());
    }

    @Override
    public double getBalance(String playerName, String world) {
        return getBalance(playerName);
    }

    @Override
    public double getBalance(OfflinePlayer player, String world) {
        return getBalance(player);
    }

    @Override
    public boolean has(String playerName, double amount) {
        return has(Bukkit.getOfflinePlayer(playerName), amount);
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        if (player == null || !isSafeAmount(amount)) return false;
        return getBalance(player) >= amount;
    }

    @Override
    public boolean has(String playerName, String worldName, double amount) {
        return has(playerName, amount);
    }

    @Override
    public boolean has(OfflinePlayer player, String worldName, double amount) {
        return has(player, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, double amount) {
        return withdrawPlayer(Bukkit.getOfflinePlayer(playerName), amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        if (player == null) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Null player.");
        }
        if (!isSafeAmount(amount)) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Invalid amount.");
        }
        UUID uuid = player.getUniqueId();
        touchName(uuid, player.getName());
        final double[] result = new double[1];
        final boolean[] ok = new boolean[1];
        // Account creation (if absent) and the balance check/decrement all happen inside
        // this single atomic compute() call — no separate check-then-put step, so two
        // concurrent transactions on a brand-new account can never race and lose an update.
        balances.compute(uuid, new java.util.function.BiFunction<UUID, Double, Double>() {
            @Override
            public Double apply(UUID key, Double current) {
                double bal = current != null ? current.doubleValue() : initialBalance();
                if (bal < amount) {
                    ok[0] = false;
                    result[0] = bal;
                    return bal;
                }
                double next = sanitizeBalance(bal - amount);
                ok[0] = true;
                result[0] = next;
                return next;
            }
        });
        persistBalance(uuid, resolveName(player), result[0]);
        if (!ok[0]) {
            return new EconomyResponse(0, result[0], EconomyResponse.ResponseType.FAILURE, "Insufficient funds.");
        }
        return new EconomyResponse(amount, result[0], EconomyResponse.ResponseType.SUCCESS, null);
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) {
        return withdrawPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) {
        return withdrawPlayer(player, amount);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, double amount) {
        return depositPlayer(Bukkit.getOfflinePlayer(playerName), amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        if (player == null) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Null player.");
        }
        if (!isSafeAmount(amount)) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Invalid amount.");
        }
        UUID uuid = player.getUniqueId();
        touchName(uuid, player.getName());
        final double[] result = new double[1];
        // Account creation (if absent) and the increment happen inside this single atomic
        // compute() call — see withdrawPlayer() for why this matters.
        balances.compute(uuid, new java.util.function.BiFunction<UUID, Double, Double>() {
            @Override
            public Double apply(UUID key, Double current) {
                double bal = current != null ? current.doubleValue() : initialBalance();
                double next = sanitizeBalance(bal + amount);
                result[0] = next;
                return next;
            }
        });
        persistBalance(uuid, resolveName(player), result[0]);
        return new EconomyResponse(amount, result[0], EconomyResponse.ResponseType.SUCCESS, null);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, String worldName, double amount) {
        return depositPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) {
        return depositPlayer(player, amount);
    }

    @Override
    public boolean createPlayerAccount(String playerName) {
        return createPlayerAccount(Bukkit.getOfflinePlayer(playerName));
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player) {
        if (player == null) return false;
        UUID uuid = player.getUniqueId();
        double start = initialBalance();
        // putIfAbsent is atomic — avoids a containsKey()-then-put() race where two
        // concurrent calls could both "win" the check and stomp on each other's writes.
        Double previous = balances.putIfAbsent(uuid, start);
        if (previous != null) return false;

        touchName(uuid, player.getName());
        persistBalance(uuid, resolveName(player), start);
        return true;
    }

    @Override
    public boolean createPlayerAccount(String playerName, String worldName) {
        return createPlayerAccount(playerName);
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return createPlayerAccount(player);
    }

    // ── Bank stubs (unused on this server) ──────────────────────────────────

    @Override
    public EconomyResponse createBank(String name, String player) {
        return notImplementedBank();
    }

    @Override
    public EconomyResponse createBank(String name, OfflinePlayer player) {
        return notImplementedBank();
    }

    @Override
    public EconomyResponse deleteBank(String name) {
        return notImplementedBank();
    }

    @Override
    public EconomyResponse bankBalance(String name) {
        return notImplementedBank();
    }

    @Override
    public EconomyResponse bankHas(String name, double amount) {
        return notImplementedBank();
    }

    @Override
    public EconomyResponse bankWithdraw(String name, double amount) {
        return notImplementedBank();
    }

    @Override
    public EconomyResponse bankDeposit(String name, double amount) {
        return notImplementedBank();
    }

    @Override
    public EconomyResponse isBankOwner(String name, String playerName) {
        return notImplementedBank();
    }

    @Override
    public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
        return notImplementedBank();
    }

    @Override
    public EconomyResponse isBankMember(String name, String playerName) {
        return notImplementedBank();
    }

    @Override
    public EconomyResponse isBankMember(String name, OfflinePlayer player) {
        return notImplementedBank();
    }

    @Override
    public List<String> getBanks() {
        return new ArrayList<String>();
    }

    // ── Internal helpers ────────────────────────────────────────────────────

    private EconomyResponse notImplementedBank() {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "ApexEconomy does not support banks.");
    }

    private double initialBalance() {
        return sanitizeBalance(plugin.getConfig().getDouble("economy.initial-balance", 1000.0));
    }

    private double getOrCreateBalance(UUID uuid, String name) {
        final boolean[] created = new boolean[1];
        // computeIfAbsent is atomic (invoked at most once per absent key), so concurrent
        // first-time reads for the same UUID can never race and double-initialize.
        double bal = balances.computeIfAbsent(uuid, new java.util.function.Function<UUID, Double>() {
            @Override
            public Double apply(UUID key) {
                created[0] = true;
                return initialBalance();
            }
        });
        touchName(uuid, name);
        if (created[0]) {
            persistBalance(uuid, name, bal);
        }
        return bal;
    }

    private void touchName(UUID uuid, String name) {
        if (uuid == null || name == null) return;
        String trimmed = name.trim();
        if (!trimmed.isEmpty()) {
            names.put(uuid, trimmed);
        }
    }

    private void persistBalance(UUID uuid, String name, double balance) {
        if (uuid == null) return;
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        if (data != null) {
            data.setBalance(balance);
            return;
        }
        plugin.getPlayerDataManager().setBalanceOffline(uuid, balance, name);
    }

    private String resolveName(OfflinePlayer player) {
        if (player.getName() != null && !player.getName().trim().isEmpty()) {
            return player.getName().trim();
        }
        String cached = names.get(player.getUniqueId());
        return cached != null ? cached : null;
    }

    private static double sanitizeBalance(double value) {
        if (!Double.isFinite(value) || value < 0D) return 0D;
        if (value > MAX_BALANCE) return MAX_BALANCE;
        return value;
    }

    private static boolean isSafeAmount(double amount) {
        return Double.isFinite(amount) && amount >= 0D && amount <= MAX_BALANCE;
    }
}
