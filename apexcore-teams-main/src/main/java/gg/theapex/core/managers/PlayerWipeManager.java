package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.LogUtil;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Orchestrates a full per-player wipe for {@code /player <target> clearall confirm}.
 */
public class PlayerWipeManager {

    private final ApexCore plugin;

    public PlayerWipeManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static final class WipeReport {
        public boolean profileFound;
        public boolean online;
        public int gifts;
        public int ahBinItems;
        public int ahListings;
        public long rollbackSnapshots;
        public double bounty;
        public double balance;
        public int mobCoins;
        public int tokens;
        public int apexCoins;
        public int vaultSlots;
        public boolean persistedInventory;
        public boolean persistedEnderChest;
        public boolean jailBackup;
        public boolean staffBackup;
        public boolean stats;
        public int pendingEventKeys;
        public boolean pendingMoneyPouch;
        public int lotteryTickets;
        public boolean pendingVoteReward;
        public boolean duelInventoryBackup;

        public boolean hasAnythingToWipe() {
            return gifts > 0
                    || ahBinItems > 0
                    || ahListings > 0
                    || rollbackSnapshots > 0
                    || bounty > 0
                    || balance > 0
                    || mobCoins > 0
                    || tokens > 0
                    || apexCoins > 0
                    || vaultSlots > 0
                    || persistedInventory
                    || persistedEnderChest
                    || jailBackup
                    || staffBackup
                    || stats
                    || pendingEventKeys > 0
                    || pendingMoneyPouch
                    || lotteryTickets > 0
                    || pendingVoteReward
                    || duelInventoryBackup
                    || online;
        }

        public String summary() {
            List<String> parts = new ArrayList<>();
            if (gifts > 0) parts.add("gifts=" + gifts);
            if (ahBinItems > 0) parts.add("ahBin=" + ahBinItems);
            if (ahListings > 0) parts.add("ahListings=" + ahListings);
            if (rollbackSnapshots > 0) parts.add("rollbacks=" + rollbackSnapshots);
            if (bounty > 0) parts.add("bounty=$" + String.format(Locale.US, "%.0f", bounty));
            if (balance > 0) parts.add("balance=$" + String.format(Locale.US, "%.2f", balance));
            if (mobCoins > 0) parts.add("mobCoins=" + mobCoins);
            if (tokens > 0) parts.add("tokens=" + tokens);
            if (apexCoins > 0) parts.add("ac=" + apexCoins);
            if (vaultSlots > 0) parts.add("vaults=" + vaultSlots);
            if (persistedInventory) parts.add("savedInv");
            if (persistedEnderChest) parts.add("savedEC");
            if (jailBackup) parts.add("jailBackup");
            if (staffBackup) parts.add("staffBackup");
            if (stats) parts.add("stats");
            if (pendingEventKeys > 0) parts.add("eventKeys=" + pendingEventKeys);
            if (pendingMoneyPouch) parts.add("moneyPouch");
            if (lotteryTickets > 0) parts.add("lottery=" + lotteryTickets);
            if (pendingVoteReward) parts.add("votePending");
            if (duelInventoryBackup) parts.add("duelInvBackup");
            if (online) parts.add("liveInv");
            if (parts.isEmpty()) return "nothing";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(parts.get(i));
            }
            return sb.toString();
        }
    }

    public WipeReport preview(UUID uuid, String name) {
        WipeReport report = new WipeReport();
        if (uuid == null) return report;

        Player online = Bukkit.getPlayer(uuid);
        report.online = online != null && online.isOnline();

        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(uuid, name);
        report.profileFound = data != null;
        if (data == null) return report;

        if (plugin.getGiftManager() != null) {
            report.gifts = plugin.getGiftManager().listGifts(uuid).size();
        }
        if (plugin.getAuctionManager() != null) {
            report.ahBinItems = plugin.getAuctionManager().getCollectionBin(uuid).size();
            report.ahListings = plugin.getAuctionManager().countListingsForSeller(uuid);
        }
        if (plugin.getRollbackManager() != null) {
            report.rollbackSnapshots = plugin.getRollbackManager().countBackupsForPlayer(uuid);
        }
        if (plugin.getBountyManager() != null) {
            report.bounty = plugin.getBountyManager().getBounty(uuid);
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        if (plugin.getEconomyManager() != null) {
            report.balance = plugin.getEconomyManager().getBalance(offline);
        }

        PlayerDataManager pdm = plugin.getPlayerDataManager();
        report.mobCoins = pdm.getMobCoins(uuid);
        report.tokens = pdm.getTokens(uuid);
        report.apexCoins = data.getApexCoins();
        report.vaultSlots = data.countNonEmptyVaults();
        report.persistedInventory = hasText(data.getInventoryData()) || hasText(data.getArmorData());
        report.persistedEnderChest = hasText(data.getEnderChestData());
        report.jailBackup = hasText(data.getJailInventoryBackup()) || hasText(data.getJailArmorBackup());
        report.staffBackup = hasText(data.getStaffInventoryBackup()) || hasText(data.getStaffArmorBackup());

        if (plugin.getStatsManager() != null) {
            report.stats = plugin.getStatsManager().hasStats(uuid);
        }
        if (plugin.getEventManager() != null) {
            report.pendingEventKeys = plugin.getEventManager().peekPendingEventKeys(uuid);
        }
        if (plugin.getMoneyPouchManager() != null) {
            report.pendingMoneyPouch = plugin.getMoneyPouchManager().hasPendingOpen(uuid);
        }
        if (plugin.getLotteryManager() != null) {
            report.lotteryTickets = plugin.getLotteryManager().getTicketsBought(uuid);
        }
        if (plugin.getVoteManager() != null) {
            report.pendingVoteReward = plugin.getVoteManager().hasPendingReward(name);
        }
        if (plugin.getInventoryManager() != null && online != null) {
            report.duelInventoryBackup = plugin.getInventoryManager().hasSavedInventory(online);
        }

        return report;
    }

    /**
     * @return wipe report, or null if the profile could not be loaded
     */
    public WipeReport wipe(UUID uuid, String name, CommandSender actor) {
        if (uuid == null) return null;

        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(uuid, name);
        if (data == null) return null;

        WipeReport report = preview(uuid, name);

        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            online.getInventory().clear();
            online.getInventory().setArmorContents(null);
            online.updateInventory();
            online.getEnderChest().clear();
            if (plugin.getVaultManager() != null) {
                plugin.getVaultManager().forceCloseVault(online);
            }
            if (plugin.getInventoryManager() != null) {
                plugin.getInventoryManager().discardSavedInventory(uuid);
            }
            plugin.getPlayerDataManager().applyPrestigeAttributes(online);
        } else if (plugin.getInventoryManager() != null) {
            plugin.getInventoryManager().discardSavedInventory(uuid);
        }

        data.clearAllStorageBackups();
        data.clearAllVaults();
        data.resetProgressForAdminWipe();
        data.setApexCoins(0);
        data.clearAwardedBalances();

        PlayerDataManager pdm = plugin.getPlayerDataManager();
        pdm.setMobCoins(uuid, 0);
        pdm.setTokens(uuid, 0);
        pdm.setApexLevel(uuid, 1);
        pdm.clearPassRewardClaims(uuid);
        pdm.clearKitCooldowns(uuid);
        pdm.clearStoredInventorySnapshot(uuid);

        if (plugin.getGiftManager() != null) {
            report.gifts = plugin.getGiftManager().clearGiftsForReceiver(uuid);
        }
        if (plugin.getAuctionManager() != null) {
            report.ahBinItems = plugin.getAuctionManager().clearCollectionBin(uuid);
            report.ahListings = plugin.getAuctionManager().purgeListingsForSeller(uuid, true);
        }
        if (plugin.getRollbackManager() != null) {
            report.rollbackSnapshots = plugin.getRollbackManager().deleteAllBackupsForPlayer(uuid);
        }
        if (plugin.getBountyManager() != null) {
            report.bounty = plugin.getBountyManager().removeBounty(uuid);
        }
        if (plugin.getStatsManager() != null) {
            plugin.getStatsManager().clearStatsForPlayer(uuid);
        }
        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().unloadPlayer(uuid);
        }
        if (plugin.getEventManager() != null) {
            report.pendingEventKeys = plugin.getEventManager().clearPendingEventKeys(uuid);
        }
        if (plugin.getMoneyPouchManager() != null) {
            report.pendingMoneyPouch = plugin.getMoneyPouchManager().forfeitPending(uuid);
        }
        if (plugin.getLotteryManager() != null) {
            report.lotteryTickets = plugin.getLotteryManager().removeTickets(uuid);
        }
        if (plugin.getVoteManager() != null) {
            report.pendingVoteReward = plugin.getVoteManager().clearPendingReward(name);
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        Economy eco = plugin.getEconomy();
        if (eco != null) {
            double bal = plugin.getEconomyManager().getBalance(offline);
            if (bal > 0) {
                eco.withdrawPlayer(offline, bal);
                report.balance = bal;
            }
        }

        plugin.getPlayerDataManager().saveDataDirectly(data);

        String actorName = actor != null ? actor.getName() : "Console";
        LogUtil.logAdminAction(actorName, "PlayerClearAll", name + " " + report.summary());

        if (online != null && online.isOnline()) {
            online.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &cYour account was fully wiped by staff."));
        }

        return report;
    }

    public void sendPreview(CommandSender sender, String targetName, WipeReport report) {
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&6&lPLAYER WIPE PREVIEW &8» &f" + targetName));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));

        if (!report.profileFound) {
            sender.sendMessage(ChatUtil.color("&cNo profile found for &f" + targetName + "&c."));
            sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
            return;
        }

        sender.sendMessage(ChatUtil.color("&7Live inventory: &f" + (report.online ? "will clear (online)" : "n/a (offline)")));
        sender.sendMessage(ChatUtil.color("&7Saved inv/armor: &f" + yesNo(report.persistedInventory)));
        sender.sendMessage(ChatUtil.color("&7Ender chest: &f" + yesNo(report.persistedEnderChest)));
        sender.sendMessage(ChatUtil.color("&7Personal vaults: &f" + report.vaultSlots + " slot(s)"));
        sender.sendMessage(ChatUtil.color("&7Jail/staff backups: &f" + yesNo(report.jailBackup || report.staffBackup)));
        sender.sendMessage(ChatUtil.color("&7Gifts: &f" + report.gifts));
        sender.sendMessage(ChatUtil.color("&7AH collection bin: &f" + report.ahBinItems + " item(s)"));
        sender.sendMessage(ChatUtil.color("&7AH active listings: &f" + report.ahListings + " (items destroyed)"));
        sender.sendMessage(ChatUtil.color("&7Rollback snapshots: &f" + report.rollbackSnapshots));
        sender.sendMessage(ChatUtil.color("&7Balance: &a$" + String.format(Locale.US, "%,.2f", report.balance)));
        sender.sendMessage(ChatUtil.color("&7Mob coins / tokens / AC: &f" + report.mobCoins + " / " + report.tokens + " / " + report.apexCoins));
        sender.sendMessage(ChatUtil.color("&7Bounty: &a$" + String.format(Locale.US, "%,.0f", report.bounty)));
        sender.sendMessage(ChatUtil.color("&7Stats subdoc: &f" + yesNo(report.stats)));
        sender.sendMessage(ChatUtil.color("&7PvP / duel / BP progress: &fwill reset to 0"));
        sender.sendMessage(ChatUtil.color("&7Pending event keys: &f" + report.pendingEventKeys));
        sender.sendMessage(ChatUtil.color("&7Money pouch pending: &f" + yesNo(report.pendingMoneyPouch)));
        sender.sendMessage(ChatUtil.color("&7Lottery tickets: &f" + report.lotteryTickets));
        sender.sendMessage(ChatUtil.color("&7Vote reward queued: &f" + yesNo(report.pendingVoteReward)));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&cThis cannot be undone."));
        sender.sendMessage(ChatUtil.color("&eRun: &f/player " + targetName + " clearall confirm"));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    public void sendWipeResult(CommandSender sender, String targetName, WipeReport report) {
        sender.sendMessage(ChatUtil.color("&cWiped &f" + targetName + "&c: &7" + report.summary()));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isEmpty();
    }

    private static String yesNo(boolean value) {
        return value ? "yes" : "no";
    }
}
