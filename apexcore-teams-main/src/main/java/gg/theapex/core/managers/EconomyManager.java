package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.quests.QuestType;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.OfflinePlayer;

public class EconomyManager {

    public static final double MAX_SAFE_AMOUNT = 1_000_000_000_000D; // $1T safety cap

    private final ApexCore plugin;
    private Economy economy = null;

    public EconomyManager(ApexCore plugin) {
        this.plugin = plugin;
        setupEconomy();
    }

    private boolean setupEconomy() {
        if (plugin.getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }
        RegisteredServiceProvider<Economy> rsp = plugin.getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            return false;
        }
        economy = rsp.getProvider();
        return economy != null;
    }

    /**
     * Central guard for any money amount entering the economy.
     * Rejects NaN, infinities, negatives, and absurd amounts that could overflow.
     */
    private boolean isSafeAmount(double amount) {
        if (!Double.isFinite(amount)) {
            plugin.getLogger().warning("[Economy] Rejected non-finite amount: " + amount);
            return false;
        }
        if (amount < 0) return false;
        if (amount > MAX_SAFE_AMOUNT) {
            plugin.getLogger().warning("[Economy] Rejected absurd amount > MAX_SAFE_AMOUNT: " + amount);
            return false;
        }
        return true;
    }

    // --- Deposits / withdrawals ---

    public void deposit(Player player, double amount) {
        deposit(player, amount, true);
    }

    /**
     * @param countQuestProgress false for system rewards such as daily claims or
     *                           quest payouts, so they do not chain-complete
     *                           "earn money" quests.
     */
    public void deposit(Player player, double amount, boolean countQuestProgress) {
        if (!isSafeAmount(amount) || economy == null || player == null) return;
        economy.depositPlayer(player, amount);
        if (countQuestProgress) {
            trackEarnCoinsQuest(player, amount);
        }
    }

    public void deposit(OfflinePlayer player, double amount) {
        deposit(player, amount, false);
    }

    public void deposit(OfflinePlayer player, double amount, boolean countQuestProgress) {
        if (!isSafeAmount(amount) || economy == null || player == null) return;
        economy.depositPlayer(player, amount);
        if (countQuestProgress && player.isOnline()) {
            Player online = player.getPlayer();
            if (online != null) {
                trackEarnCoinsQuest(online, amount);
            }
        }
    }

    private void trackEarnCoinsQuest(Player player, double amount) {
        if (plugin.getCompetitiveQuestManager() == null || !player.isOnline() || amount <= 0) return;
        int delta = (int) Math.min(amount, 1_000_000);
        plugin.getCompetitiveQuestManager().addProgress(player, QuestType.EARN_COINS, Math.max(1, delta));
    }

    /**
     * @return true only if the withdrawal actually succeeded. Callers that move money
     *         from one party to another (pay, wagers, trades) MUST check this before
     *         crediting the other side — otherwise a failed withdrawal (e.g. a balance
     *         changed out from under a stale check) can still result in a "free" deposit.
     */
    public boolean withdraw(Player player, double amount) {
        if (!isSafeAmount(amount) || economy == null || player == null) return false;
        return economy.withdrawPlayer(player, amount).transactionSuccess();
    }

    public boolean withdraw(OfflinePlayer player, double amount) {
        if (!isSafeAmount(amount) || economy == null || player == null) return false;
        return economy.withdrawPlayer(player, amount).transactionSuccess();
    }

    public boolean has(OfflinePlayer player, double amount) {
        if (!isSafeAmount(amount)) return false;
        return economy != null && player != null && economy.has(player, amount);
    }

    // --- Reads ---

    public double getBalance(Player player) {
        return economy != null ? economy.getBalance(player) : 0.0;
    }

    public double getBalance(OfflinePlayer player) {
        return economy != null && player != null ? economy.getBalance(player) : 0.0;
    }

    public boolean has(Player player, double amount) {
        if (!isSafeAmount(amount)) return false;
        return economy != null && economy.has(player, amount);
    }

    public Economy getEconomy() {
        return economy;
    }
}
