package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.auction.AuctionItem;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.GiftManager.GiftEntry;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.function.Consumer;

/**
 * Rolls up economy and storage across an IP-linked alt network for staff triage.
 */
public class AltAuditManager {

    private static final int MAX_NOTABLE_ITEMS = 8;
    private static final int NOTABLE_STACK_THRESHOLD = 16;

    private final ApexCore plugin;

    public AltAuditManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static final class NetworkTotals {
        public int accountCount;
        public int onlineCount;
        public double totalBalance;
        public int totalGifts;
        public int totalBinItems;
        public int totalPvItems;
        public int totalPvVaultsUsed;
        public int totalListings;
        public double totalListingValue;
        public int totalMobCoins;
        public int totalApexCoins;
    }

    public static final class AccountAudit {
        public final UUID uuid;
        public String name;
        public boolean online;
        public double balance;
        public int mobCoins;
        public int apexCoins;
        public double bounty;
        public int giftCount;
        public int binCount;
        public int listingCount;
        public double listingValue;
        public final int[] pvFilledSlots = new int[6];
        public int pvTotalItems;
        public int pvVaultsWithItems;
        public int liveInvItems;
        public int liveEcItems;
        public final List<String> notableItems = new ArrayList<>();

        public AccountAudit(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name != null ? name : uuid.toString();
        }

        public int getStorageScore() {
            return (int) Math.min(Integer.MAX_VALUE,
                    pvTotalItems * 100L + giftCount * 50L + binCount * 50L + listingCount * 25L + (long) balance / 1000L);
        }

        public String formatCompactLine() {
            String status = online ? "&a(online)" : "&7(offline)";
            return ChatUtil.color("&e▸ &f" + name + " " + status
                    + "  &a$" + AuctionManager.formatCurrency(balance)
                    + " &7| gifts:&f" + giftCount
                    + " &7| bin:&f" + binCount
                    + " &7| PV:&f" + formatPvSlots()
                    + " &7| AH:&f" + listingCount
                    + (listingCount > 0 ? " (&a$" + AuctionManager.formatCurrency(listingValue) + "&7)" : ""));
        }

        public String formatPvSlots() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                if (i > 0) sb.append('/');
                sb.append(pvFilledSlots[i]);
            }
            return sb.toString();
        }
    }

    public static final class AltNetworkReport {
        public final UUID targetUuid;
        public final String targetName;
        public final List<AccountAudit> accounts;
        public final NetworkTotals totals;
        public final long scannedAt;

        public AltNetworkReport(UUID targetUuid, String targetName, List<AccountAudit> accounts, NetworkTotals totals) {
            this.targetUuid = targetUuid;
            this.targetName = targetName;
            this.accounts = accounts;
            this.totals = totals;
            this.scannedAt = System.currentTimeMillis();
        }
    }

    public void runAudit(UUID targetUuid, String targetName, CommandSender sender, Consumer<AltNetworkReport> onComplete) {
        sender.sendMessage(ChatUtil.color("&7Scanning alt network for &f" + targetName + "&7..."));

        new BukkitRunnable() {
            @Override
            public void run() {
                AltManager.AltReport altReport = plugin.getAltManager().lookup(targetUuid, targetName);
                LinkedHashMap<UUID, String> uuidNames = collectNetworkUuids(altReport, targetUuid, targetName);

                List<AccountAudit> accounts = new ArrayList<>();
                for (Map.Entry<UUID, String> entry : uuidNames.entrySet()) {
                    accounts.add(scanAccountStorage(entry.getKey(), entry.getValue()));
                }

                new BukkitRunnable() {
                    @Override
                    public void run() {
                        for (AccountAudit audit : accounts) {
                            enrichOnMainThread(audit);
                        }
                        accounts.sort((a, b) -> {
                            int cmp = Integer.compare(b.getStorageScore(), a.getStorageScore());
                            if (cmp != 0) return cmp;
                            return a.name.compareToIgnoreCase(b.name);
                        });
                        NetworkTotals totals = computeTotals(accounts);
                        AltNetworkReport report = new AltNetworkReport(targetUuid, targetName, accounts, totals);

                        for (String line : formatChatReport(report)) {
                            sender.sendMessage(line);
                        }
                        if (sender instanceof Player) {
                            sender.sendMessage(ChatUtil.color("&7GUI opened — click an account to inspect storage."));
                        }
                        LogUtil.logAdminAction(sender.getName(), "AltNetworkAudit",
                                targetName + " accounts=" + totals.accountCount);
                        if (onComplete != null) {
                            onComplete.accept(report);
                        }
                    }
                }.runTask(plugin);
            }
        }.runTaskAsynchronously(plugin);
    }

    public List<String> formatChatReport(AltNetworkReport report) {
        List<String> lines = new ArrayList<>();
        NetworkTotals t = report.totals;

        lines.add(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        lines.add(ChatUtil.color("&6&lALT NETWORK AUDIT &8» &f" + report.targetName));
        lines.add(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        lines.add(ChatUtil.color("&7Accounts: &f" + t.accountCount
                + " &7(&a" + t.onlineCount + " online&7)"
                + " &7| Total balance: &a$" + AuctionManager.formatCurrency(t.totalBalance)));
        lines.add(ChatUtil.color("&7Pending: &d" + t.totalGifts + " gifts&7, &e" + t.totalBinItems + " AH bin items"
                + " &7| PV: &f" + t.totalPvItems + " items &7across &f" + t.totalPvVaultsUsed + " vaults"));
        lines.add(ChatUtil.color("&7AH listings: &f" + t.totalListings + " active"
                + (t.totalListings > 0 ? " (&a$" + AuctionManager.formatCurrency(t.totalListingValue) + "&7 listed)" : "")));
        if (t.totalMobCoins > 0 || t.totalApexCoins > 0) {
            lines.add(ChatUtil.color("&7Mob coins: &f" + t.totalMobCoins
                    + " &7| Apex coins: &f" + t.totalApexCoins));
        }
        lines.add("");

        for (AccountAudit audit : report.accounts) {
            lines.add(audit.formatCompactLine());
            if (!audit.notableItems.isEmpty()) {
                lines.add(ChatUtil.color("  &7Notable: &f" + String.join(", ", audit.notableItems)));
            }
            if (audit.online && (audit.liveInvItems > 0 || audit.liveEcItems > 0)) {
                lines.add(ChatUtil.color("  &7Live: &finv " + audit.liveInvItems + " &7| EC " + audit.liveEcItems));
            }
        }

        lines.add(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        return lines;
    }

    public void sendPendingSummary(CommandSender sender, AccountAudit audit) {
        List<GiftEntry> gifts = plugin.getGiftManager().listGifts(audit.uuid);
        List<ItemStack> bin = plugin.getAuctionManager().getCollectionBin(audit.uuid);

        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&6&lPENDING STORAGE &8» &f" + audit.name));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));

        if (gifts.isEmpty()) {
            sender.sendMessage(ChatUtil.color("&dGifts: &7none"));
        } else {
            sender.sendMessage(ChatUtil.color("&dGifts: &f" + gifts.size() + " &7pending"));
            for (int i = 0; i < Math.min(gifts.size(), 10); i++) {
                sender.sendMessage(ChatUtil.color("  &8#" + (i + 1) + " &7" + describeGiftBundle(gifts.get(i))));
            }
            if (gifts.size() > 10) {
                sender.sendMessage(ChatUtil.color("  &7... +" + (gifts.size() - 10) + " more"));
            }
        }

        if (bin.isEmpty()) {
            sender.sendMessage(ChatUtil.color("&eAH Collection Bin: &7empty"));
        } else {
            sender.sendMessage(ChatUtil.color("&eAH Collection Bin: &f" + bin.size() + " &7item(s)"));
            for (int i = 0; i < Math.min(bin.size(), 10); i++) {
                sender.sendMessage(ChatUtil.color("  &8#" + (i + 1) + " &7" + describeItem(bin.get(i))));
            }
            if (bin.size() > 10) {
                sender.sendMessage(ChatUtil.color("  &7... +" + (bin.size() - 10) + " more"));
            }
        }
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    private LinkedHashMap<UUID, String> collectNetworkUuids(AltManager.AltReport altReport,
                                                            UUID targetUuid, String targetName) {
        LinkedHashMap<UUID, String> map = new LinkedHashMap<>();
        map.put(targetUuid, targetName);
        if (altReport.linkedAccounts != null) {
            for (AltManager.LinkedAccount linked : altReport.linkedAccounts) {
                if (linked.uuid.equals(targetUuid)) continue;
                map.putIfAbsent(linked.uuid, linked.name);
            }
        }
        return map;
    }

    private AccountAudit scanAccountStorage(UUID uuid, String name) {
        AccountAudit audit = new AccountAudit(uuid, name);

        List<GiftEntry> gifts = plugin.getGiftManager().listGifts(uuid);
        audit.giftCount = gifts.size();
        for (GiftEntry gift : gifts) {
            collectNotableItems(audit, gift.getContents());
        }

        List<ItemStack> bin = plugin.getAuctionManager().getCollectionBin(uuid);
        audit.binCount = bin.size();
        collectNotableItems(audit, bin.toArray(new ItemStack[0]));

        synchronized (plugin.getAuctionManager().getActiveAuctions()) {
            for (AuctionItem auction : plugin.getAuctionManager().getActiveAuctions()) {
                if (auction.getSeller().equals(uuid)) {
                    audit.listingCount++;
                    audit.listingValue += auction.getPrice();
                    collectNotableItem(audit, auction.getItem());
                }
            }
        }

        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(uuid, name);
        if (data != null) {
            if (data.getName() != null && !data.getName().isEmpty()) {
                audit.name = data.getName();
            }
            audit.mobCoins = plugin.getPlayerDataManager().getMobCoins(uuid);
            audit.apexCoins = data.getApexCoins();
            audit.bounty = data.getBounty();

            for (int vaultId = 1; vaultId <= 6; vaultId++) {
                String serialized = data.getVaultContents(vaultId);
                if (serialized == null || serialized.isEmpty()) continue;
                ItemStack[] stacks = VaultManager.deserializeVaultContents(serialized);
                int filled = countFilledSlots(stacks);
                audit.pvFilledSlots[vaultId - 1] = filled;
                audit.pvTotalItems += filled;
                if (filled > 0) {
                    audit.pvVaultsWithItems++;
                }
                collectNotableItems(audit, stacks);
            }
        }

        trimNotableItems(audit);
        return audit;
    }

    private void enrichOnMainThread(AccountAudit audit) {
        Player online = Bukkit.getPlayer(audit.uuid);
        audit.online = online != null && online.isOnline();
        if (audit.online) {
            audit.liveInvItems = countFilledSlots(online.getInventory().getContents());
            audit.liveEcItems = countFilledSlots(online.getEnderChest().getContents());
            if (online.getName() != null) {
                audit.name = online.getName();
            }
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayer(audit.uuid);
        if (offline.getName() != null && !offline.getName().isEmpty()) {
            audit.name = offline.getName();
        }
        audit.balance = plugin.getEconomyManager().getBalance(offline);
    }

    private NetworkTotals computeTotals(List<AccountAudit> accounts) {
        NetworkTotals totals = new NetworkTotals();
        totals.accountCount = accounts.size();
        for (AccountAudit audit : accounts) {
            if (audit.online) totals.onlineCount++;
            totals.totalBalance += audit.balance;
            totals.totalGifts += audit.giftCount;
            totals.totalBinItems += audit.binCount;
            totals.totalPvItems += audit.pvTotalItems;
            totals.totalPvVaultsUsed += audit.pvVaultsWithItems;
            totals.totalListings += audit.listingCount;
            totals.totalListingValue += audit.listingValue;
            totals.totalMobCoins += audit.mobCoins;
            totals.totalApexCoins += audit.apexCoins;
        }
        return totals;
    }

    private static int countFilledSlots(ItemStack[] stacks) {
        if (stacks == null) return 0;
        int count = 0;
        for (ItemStack stack : stacks) {
            if (stack != null && stack.getType() != org.bukkit.Material.AIR) {
                count++;
            }
        }
        return count;
    }

    private void collectNotableItems(AccountAudit audit, ItemStack[] stacks) {
        if (stacks == null) return;
        for (ItemStack stack : stacks) {
            collectNotableItem(audit, stack);
        }
    }

    private void collectNotableItem(AccountAudit audit, ItemStack stack) {
        if (stack == null || stack.getType() == org.bukkit.Material.AIR) return;
        if (!isNotable(stack)) return;
        String label = describeItem(stack);
        if (!audit.notableItems.contains(label)) {
            audit.notableItems.add(label);
        }
    }

    private static boolean isNotable(ItemStack stack) {
        if (stack.getAmount() >= NOTABLE_STACK_THRESHOLD) return true;
        if (stack.hasItemMeta()) {
            ItemMeta meta = stack.getItemMeta();
            return meta.hasDisplayName() || meta.hasLore();
        }
        return false;
    }

    private static void trimNotableItems(AccountAudit audit) {
        if (audit.notableItems.size() > MAX_NOTABLE_ITEMS) {
            audit.notableItems.subList(MAX_NOTABLE_ITEMS, audit.notableItems.size()).clear();
        }
    }

    private static String describeGiftBundle(GiftEntry entry) {
        List<String> parts = new ArrayList<>();
        for (ItemStack stack : entry.getContents()) {
            if (stack == null || stack.getType() == org.bukkit.Material.AIR) continue;
            parts.add(describeItem(stack));
        }
        String items = parts.isEmpty() ? "(empty bundle)" : String.join(", ", parts);
        return "from " + entry.getSenderDisplayName() + " — " + items;
    }

    private static String describeItem(ItemStack stack) {
        if (stack == null || stack.getType() == org.bukkit.Material.AIR) {
            return "air";
        }
        String label;
        if (stack.hasItemMeta()) {
            ItemMeta meta = stack.getItemMeta();
            if (meta.hasDisplayName()) {
                label = ChatColor.stripColor(meta.getDisplayName());
            } else {
                label = stack.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
            }
        } else {
            label = stack.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        }
        return stack.getAmount() + "x " + label;
    }
}
