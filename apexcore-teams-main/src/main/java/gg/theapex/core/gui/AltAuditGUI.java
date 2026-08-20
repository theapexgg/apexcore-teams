package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.commands.AuctionCommand;
import gg.theapex.core.managers.AltAuditManager;
import gg.theapex.core.managers.AltAuditManager.AccountAudit;
import gg.theapex.core.managers.AltAuditManager.AltNetworkReport;
import gg.theapex.core.managers.AltAuditManager.NetworkTotals;
import gg.theapex.core.managers.AuctionManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class AltAuditGUI implements Listener {

    private static final int[] INTERIOR_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private static final int SLOT_BACK = 45;
    private static final int SLOT_SUMMARY = 49;
    private static final int SLOT_NEXT = 53;

    private static final int DETAIL_PENDING = 20;
    private static final int DETAIL_GIFTS = 22;
    private static final int DETAIL_AH_BIN = 24;
    private static final int[] DETAIL_PV_SLOTS = {30, 31, 32, 33, 34, 35};

    private enum ViewMode { LIST, DETAIL }

    private final ApexCore plugin;

    private final ConcurrentHashMap<UUID, AltNetworkReport> reportCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, ViewMode> modeCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Integer> pageCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, AccountAudit> selectedCache = new ConcurrentHashMap<>();

    public AltAuditGUI(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player viewer, AltNetworkReport report) {
        reportCache.put(viewer.getUniqueId(), report);
        openList(viewer, report, 1);
    }

    private void openList(Player viewer, AltNetworkReport report, int page) {
        modeCache.put(viewer.getUniqueId(), ViewMode.LIST);
        selectedCache.remove(viewer.getUniqueId());

        List<AccountAudit> accounts = report.accounts;
        int totalPages = Math.max(1, (int) Math.ceil((double) accounts.size() / INTERIOR_SLOTS.length));
        int validPage = Math.max(1, Math.min(page, totalPages));
        pageCache.put(viewer.getUniqueId(), validPage);

        Inventory inv = Bukkit.createInventory(new AuditHolder(), 54,
                ChatUtil.color("&8Alt Audit: &f" + report.targetName + " &7(p" + validPage + "/" + totalPages + ")"));

        drawBorder(inv);
        inv.setItem(4, createTargetSkull(report));

        NetworkTotals totals = report.totals;
        inv.setItem(SLOT_SUMMARY, createSimpleItem(Material.BOOK, "&6&lNetwork Totals",
                "&7Accounts: &f" + totals.accountCount + " &7(&a" + totals.onlineCount + " online&7)",
                "&7Balance: &a$" + AuctionManager.formatCurrency(totals.totalBalance),
                "&7Gifts: &d" + totals.totalGifts + " &7| AH bin: &e" + totals.totalBinItems,
                "&7PV items: &f" + totals.totalPvItems + " &7in &f" + totals.totalPvVaultsUsed + " vaults",
                "&7AH listings: &f" + totals.totalListings
                        + (totals.totalListings > 0 ? " (&a$" + AuctionManager.formatCurrency(totals.totalListingValue) + "&7)" : ""),
                "",
                "&eClick an account to inspect storage."));

        int start = (validPage - 1) * INTERIOR_SLOTS.length;
        int end = Math.min(start + INTERIOR_SLOTS.length, accounts.size());

        if (accounts.isEmpty()) {
            inv.setItem(22, createSimpleItem(Material.BARRIER, "&cNo accounts in network.",
                    "&7Only the target account was scanned."));
        } else {
            int slotIdx = 0;
            for (int i = start; i < end; i++) {
                if (slotIdx >= INTERIOR_SLOTS.length) break;
                inv.setItem(INTERIOR_SLOTS[slotIdx++], createAccountItem(accounts.get(i)));
            }
        }

        if (validPage > 1) {
            inv.setItem(SLOT_BACK, createSimpleItem(Material.ARROW, "&e&l<- Previous", (String[]) null));
        }
        if (validPage < totalPages) {
            inv.setItem(SLOT_NEXT, createSimpleItem(Material.ARROW, "&e&lNext ->", (String[]) null));
        }

        viewer.openInventory(inv);
        viewer.playSound(viewer.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    private void openDetail(Player viewer, AltNetworkReport report, AccountAudit audit) {
        modeCache.put(viewer.getUniqueId(), ViewMode.DETAIL);
        selectedCache.put(viewer.getUniqueId(), audit);

        Inventory inv = Bukkit.createInventory(new AuditHolder(), 54,
                ChatUtil.color("&8Audit: &f" + audit.name));

        drawBorder(inv);
        inv.setItem(4, createAccountSkull(audit));

        inv.setItem(DETAIL_PENDING, createSimpleItem(Material.PAPER, "&6&lPending Summary",
                "&7Print gifts + AH bin to chat.",
                "",
                "&eClick to run."));
        inv.setItem(DETAIL_GIFTS, createSimpleItem(Material.CHEST, "&d&lGift Inbox",
                "&7Open staff gift GUI.",
                "&7Gifts pending: &f" + audit.giftCount,
                "",
                "&eClick to open."));
        inv.setItem(DETAIL_AH_BIN, createSimpleItem(Material.GOLD_INGOT, "&e&lAH Collection Bin",
                "&7Open read-only AH bin GUI.",
                "&7Items in bin: &f" + audit.binCount,
                "",
                "&eClick to open."));

        for (int i = 0; i < DETAIL_PV_SLOTS.length; i++) {
            int vaultId = i + 1;
            int filled = audit.pvFilledSlots[i];
            inv.setItem(DETAIL_PV_SLOTS[i], createSimpleItem(Material.ENDER_CHEST,
                    "&b&lPV #" + vaultId,
                    "&7Filled slots: &f" + filled + "/54",
                    "",
                    "&eClick to inspect."));
        }

        inv.setItem(SLOT_BACK, createSimpleItem(Material.ARROW, "&e&l<- Back to list", (String[]) null));

        viewer.openInventory(inv);
        viewer.playSound(viewer.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof AuditHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;

        Player viewer = (Player) e.getWhoClicked();
        if (!viewer.hasPermission("apex.admin")) return;
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;

        AltNetworkReport report = reportCache.get(viewer.getUniqueId());
        if (report == null) return;

        ViewMode mode = modeCache.getOrDefault(viewer.getUniqueId(), ViewMode.LIST);
        int slot = e.getRawSlot();

        if (mode == ViewMode.LIST) {
            handleListClick(viewer, report, slot, e.getCurrentItem().getType());
        } else {
            handleDetailClick(viewer, report, slot, e.getCurrentItem().getType());
        }
    }

    private void handleListClick(Player viewer, AltNetworkReport report, int slot, Material type) {
        int page = pageCache.getOrDefault(viewer.getUniqueId(), 1);

        if (slot == SLOT_BACK && type == Material.ARROW) {
            openList(viewer, report, page - 1);
            return;
        }
        if (slot == SLOT_NEXT && type == Material.ARROW) {
            openList(viewer, report, page + 1);
            return;
        }
        if (!isInteriorSlot(slot)) return;

        int index = interiorIndex(slot);
        if (index < 0) return;
        int absolute = (page - 1) * INTERIOR_SLOTS.length + index;
        if (absolute >= report.accounts.size()) return;

        openDetail(viewer, report, report.accounts.get(absolute));
    }

    private void handleDetailClick(Player viewer, AltNetworkReport report, int slot, Material type) {
        AccountAudit audit = selectedCache.get(viewer.getUniqueId());
        if (audit == null) return;

        if (slot == SLOT_BACK && type == Material.ARROW) {
            openList(viewer, report, pageCache.getOrDefault(viewer.getUniqueId(), 1));
            return;
        }

        if (slot == DETAIL_PENDING) {
            viewer.closeInventory();
            plugin.getAltAuditManager().sendPendingSummary(viewer, audit);
            return;
        }
        if (slot == DETAIL_GIFTS) {
            viewer.closeInventory();
            GiftGUI.openStaffInbox(viewer, plugin, audit.uuid, audit.name);
            return;
        }
        if (slot == DETAIL_AH_BIN) {
            viewer.closeInventory();
            AuctionCommand.openStaffCollectionBin(viewer, plugin, audit.uuid, audit.name);
            return;
        }

        for (int i = 0; i < DETAIL_PV_SLOTS.length; i++) {
            if (slot == DETAIL_PV_SLOTS[i]) {
                viewer.closeInventory();
                plugin.getVaultManager().openOtherVault(viewer, audit.uuid, audit.name, i + 1);
                return;
            }
        }
    }

    private ItemStack createTargetSkull(AltNetworkReport report) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(report.targetName);
        meta.setDisplayName(ChatUtil.color("&6&l" + report.targetName));
        NetworkTotals t = report.totals;
        meta.setLore(Collections.singletonList(ChatUtil.color(
                "&7" + t.accountCount + " accounts | &a$" + AuctionManager.formatCurrency(t.totalBalance))));
        skull.setItemMeta(meta);
        return skull;
    }

    private ItemStack createAccountItem(AccountAudit audit) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(audit.name);
        meta.setDisplayName(ChatUtil.color(
                (audit.online ? "&a&l" : "&7") + audit.name + (audit.online ? " &a(Online)" : "")));

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7Balance: &a$" + AuctionManager.formatCurrency(audit.balance)));
        lore.add(ChatUtil.color("&7Gifts: &d" + audit.giftCount
                + " &7| AH bin: &e" + audit.binCount
                + " &7| PV: &f" + audit.pvTotalItems));
        lore.add(ChatUtil.color("&7PV slots: &f" + audit.formatPvSlots()));
        lore.add(ChatUtil.color("&7AH listings: &f" + audit.listingCount
                + (audit.listingCount > 0 ? " (&a$" + AuctionManager.formatCurrency(audit.listingValue) + "&7)" : "")));
        if (audit.mobCoins > 0 || audit.apexCoins > 0) {
            lore.add(ChatUtil.color("&7Mob: &f" + audit.mobCoins + " &7| Apex: &f" + audit.apexCoins));
        }
        if (!audit.notableItems.isEmpty()) {
            lore.add("");
            lore.add(ChatUtil.color("&7Notable:"));
            int shown = 0;
            for (String item : audit.notableItems) {
                if (shown++ >= 3) {
                    lore.add(ChatUtil.color("&7... +" + (audit.notableItems.size() - 3) + " more"));
                    break;
                }
                lore.add(ChatUtil.color("&8- &f" + item));
            }
        }
        lore.add("");
        lore.add(ChatUtil.color("&eClick to inspect storage."));
        meta.setLore(lore);
        skull.setItemMeta(meta);
        return skull;
    }

    private ItemStack createAccountSkull(AccountAudit audit) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(audit.name);
        meta.setDisplayName(ChatUtil.color("&6&l" + audit.name));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7UUID: &f" + audit.uuid));
        lore.add(ChatUtil.color("&7Status: " + (audit.online ? "&aOnline" : "&7Offline")));
        lore.add(ChatUtil.color("&7Balance: &a$" + AuctionManager.formatCurrency(audit.balance)));
        lore.add(ChatUtil.color("&7Gifts: &d" + audit.giftCount
                + " &7| Bin: &e" + audit.binCount
                + " &7| PV: &f" + audit.pvTotalItems));
        meta.setLore(lore);
        skull.setItemMeta(meta);
        return skull;
    }

    private void drawBorder(Inventory inv) {
        ItemStack glass = createSimpleItem(Material.STAINED_GLASS_PANE, "&7", (short) 15);
        for (int i = 0; i < 9; i++) inv.setItem(i, glass);
        for (int i = 45; i < 54; i++) inv.setItem(i, glass);
        for (int i = 0; i < 54; i += 9) inv.setItem(i, glass);
        for (int i = 8; i < 54; i += 9) inv.setItem(i, glass);
    }

    private boolean isInteriorSlot(int slot) {
        for (int s : INTERIOR_SLOTS) {
            if (s == slot) return true;
        }
        return false;
    }

    private int interiorIndex(int slot) {
        for (int i = 0; i < INTERIOR_SLOTS.length; i++) {
            if (INTERIOR_SLOTS[i] == slot) return i;
        }
        return -1;
    }

    private ItemStack createSimpleItem(Material mat, String name, String... loreLines) {
        return createSimpleItem(mat, name, (short) 0, loreLines);
    }

    private ItemStack createSimpleItem(Material mat, String name, short data, String... loreLines) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        if (loreLines != null && loreLines.length > 0) {
            List<String> lore = new ArrayList<>();
            for (String line : loreLines) {
                if (line != null) lore.add(ChatUtil.color(line));
            }
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
        return item;
    }

    private static final class AuditHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
