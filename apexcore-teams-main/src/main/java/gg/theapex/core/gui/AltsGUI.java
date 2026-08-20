package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.AltManager;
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

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class AltsGUI implements Listener {

    private static final int[] INTERIOR_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    public enum ViewMode { IPS, ALTS }

    private final ApexCore plugin;

    private final Map<UUID, AltManager.AltReport> reportCache = new ConcurrentHashMap<>();
    private final Map<UUID, ViewMode> modeCache = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> pageCache = new ConcurrentHashMap<>();

    public AltsGUI(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player viewer, AltManager.AltReport report, ViewMode mode, int page) {
        reportCache.put(viewer.getUniqueId(), report);
        modeCache.put(viewer.getUniqueId(), mode);

        List<?> items = mode == ViewMode.IPS ? report.ips : report.linkedAccounts;
        int totalPages = Math.max(1, (int) Math.ceil((double) items.size() / INTERIOR_SLOTS.length));
        int validPage = Math.max(1, Math.min(page, totalPages));
        pageCache.put(viewer.getUniqueId(), validPage);

        String modeLabel = mode == ViewMode.IPS ? "IPs" : "Alts";
        Inventory inv = Bukkit.createInventory(new AltsHolder(), 54,
                ChatUtil.color("&8Alts: &f" + report.targetName + " &7(" + modeLabel + " p" + validPage + "/" + totalPages + ")"));

        drawBorder(inv, report);

        int start = (validPage - 1) * INTERIOR_SLOTS.length;
        int end = Math.min(start + INTERIOR_SLOTS.length, items.size());

        if (items.isEmpty()) {
            ItemStack empty = new ItemStack(Material.BARRIER);
            ItemMeta meta = empty.getItemMeta();
            meta.setDisplayName(ChatUtil.color(mode == ViewMode.IPS
                    ? "&cNo IP history recorded yet."
                    : "&aNo linked accounts found."));
            meta.setLore(Collections.singletonList(ChatUtil.color("&7Data is collected on login.")));
            empty.setItemMeta(meta);
            inv.setItem(22, empty);
        } else {
            int slotIdx = 0;
            for (int i = start; i < end; i++) {
                if (slotIdx >= INTERIOR_SLOTS.length) break;
                if (mode == ViewMode.IPS) {
                    inv.setItem(INTERIOR_SLOTS[slotIdx++], createIpItem((AltManager.IpEntry) items.get(i)));
                } else {
                    inv.setItem(INTERIOR_SLOTS[slotIdx++], createAltItem((AltManager.LinkedAccount) items.get(i)));
                }
            }
        }

        inv.setItem(48, createSimpleItem(Material.COMPASS,
                mode == ViewMode.IPS ? "&e&lView Linked Accounts" : "&e&lView Known IPs",
                "&7Switch display mode."));
        if (validPage > 1) {
            inv.setItem(45, createSimpleItem(Material.ARROW, "&e&l<- Previous", (String[]) null));
        }
        inv.setItem(49, createSimpleItem(Material.BOOK, "&f&lSummary",
                "&7IPs: &f" + report.ips.size(),
                "&7Linked accounts: &f" + report.linkedAccounts.size(),
                report.currentIp != null ? "&7Online IP: &f" + report.currentIp : "&7Currently offline"));
        if (validPage < totalPages) {
            inv.setItem(53, createSimpleItem(Material.ARROW, "&e&lNext ->", (String[]) null));
        }
        if (viewer.hasPermission("apex.admin")) {
            inv.setItem(50, createSimpleItem(Material.HOPPER, "&6&lAudit Network",
                    "&7Roll up gifts, AH bin, PV,",
                    "&7balance across all linked accounts.",
                    "",
                    "&eClick to scan."));
        }

        viewer.openInventory(inv);
        viewer.playSound(viewer.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    private ItemStack createIpItem(AltManager.IpEntry entry) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&c&l" + entry.ip));

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7Logins: &f" + entry.logins));
        lore.add(ChatUtil.color("&7First seen: &f" + plugin.getAltManager().formatTime(entry.firstSeen)));
        lore.add(ChatUtil.color("&7Last seen: &f" + plugin.getAltManager().formatTime(entry.lastSeen)));
        lore.add("");
        lore.add(ChatUtil.color("&7Accounts on this IP: &f" + entry.accountsOnIp.size()));
        int shown = 0;
        for (String name : entry.accountsOnIp) {
            if (shown++ >= 6) {
                lore.add(ChatUtil.color("&7... and " + (entry.accountsOnIp.size() - 6) + " more"));
                break;
            }
            lore.add(ChatUtil.color("&8- &f" + name));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createAltItem(AltManager.LinkedAccount account) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(account.name);
        meta.setDisplayName(ChatUtil.color(
                (account.online ? "&a&l" : "&7") + account.name + (account.online ? " &a(Online)" : "")));

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7Last seen: &f" + plugin.getAltManager().formatTime(account.lastSeen)));
        lore.add(ChatUtil.color("&7Shared IPs: &f" + account.sharedIps.size()));
        int shown = 0;
        for (String ip : account.sharedIps) {
            if (shown++ >= 5) {
                lore.add(ChatUtil.color("&7... +" + (account.sharedIps.size() - 5) + " more"));
                break;
            }
            lore.add(ChatUtil.color("&8- &c" + ip));
        }
        lore.add("");
        lore.add(ChatUtil.color("&eClick to inspect this account."));
        meta.setLore(lore);
        skull.setItemMeta(meta);
        return skull;
    }

    private void drawBorder(Inventory inv, AltManager.AltReport report) {
        ItemStack glass = createSimpleItem(Material.STAINED_GLASS_PANE, "&7", (short) 15);
        for (int i = 0; i < 9; i++) inv.setItem(i, glass);
        for (int i = 45; i < 54; i++) inv.setItem(i, glass);
        for (int i = 0; i < 54; i += 9) inv.setItem(i, glass);
        for (int i = 8; i < 54; i += 9) inv.setItem(i, glass);

        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(report.targetName);
        meta.setDisplayName(ChatUtil.color("&6&l" + report.targetName));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7UUID: &f" + report.targetUuid));
        if (report.currentIp != null) {
            lore.add(ChatUtil.color("&7Current IP: &c" + report.currentIp));
        }
        lore.add(ChatUtil.color("&7Known IPs: &f" + report.ips.size()));
        lore.add(ChatUtil.color("&7Linked accounts: &f" + report.linkedAccounts.size()));
        meta.setLore(lore);
        skull.setItemMeta(meta);
        inv.setItem(4, skull);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof AltsHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player viewer = (Player) e.getWhoClicked();
        if (e.getCurrentItem() == null) return;

        AltManager.AltReport report = reportCache.get(viewer.getUniqueId());
        ViewMode mode = modeCache.getOrDefault(viewer.getUniqueId(), ViewMode.IPS);
        int page = pageCache.getOrDefault(viewer.getUniqueId(), 1);
        if (report == null) return;

        int slot = e.getRawSlot();
        if (slot == 45 && e.getCurrentItem().getType() == Material.ARROW) {
            open(viewer, report, mode, page - 1);
        } else if (slot == 53 && e.getCurrentItem().getType() == Material.ARROW) {
            open(viewer, report, mode, page + 1);
        } else if (slot == 48) {
            ViewMode next = mode == ViewMode.IPS ? ViewMode.ALTS : ViewMode.IPS;
            open(viewer, report, next, 1);
        } else if (slot == 49) {
            viewer.closeInventory();
        } else if (slot == 50 && viewer.hasPermission("apex.admin")
                && e.getCurrentItem().getType() == Material.HOPPER) {
            viewer.closeInventory();
            viewer.sendMessage(ChatUtil.color("&7Scanning alt network for &f" + report.targetName + "&7..."));
            plugin.getAltAuditManager().runAudit(report.targetUuid, report.targetName, viewer, auditReport -> {
                if (viewer.isOnline()) {
                    plugin.getAltAuditGUI().open(viewer, auditReport);
                }
            });
        } else if (mode == ViewMode.ALTS && isInteriorSlot(slot)) {
            int index = interiorIndex(slot);
            if (index < 0) return;
            int absolute = (page - 1) * INTERIOR_SLOTS.length + index;
            if (absolute >= report.linkedAccounts.size()) return;
            AltManager.LinkedAccount alt = report.linkedAccounts.get(absolute);
            viewer.closeInventory();
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                AltManager.AltReport altReport = plugin.getAltManager().lookup(alt.uuid, alt.name);
                plugin.getServer().getScheduler().runTask(plugin, () ->
                        open(viewer, altReport, ViewMode.IPS, 1));
            });
        }
    }

    private boolean isInteriorSlot(int slot) {
        for (int s : INTERIOR_SLOTS) if (s == slot) return true;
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

    private static final class AltsHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
}
