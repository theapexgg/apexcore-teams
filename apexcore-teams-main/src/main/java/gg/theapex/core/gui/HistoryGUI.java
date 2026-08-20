package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.managers.PunishmentManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class HistoryGUI implements Listener {

    private final ApexCore plugin;
    private final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yy HH:mm");

    // Cache to keep track of who is looking at what
    private final Map<UUID, UUID> targetCache = new ConcurrentHashMap<>();
    private final Map<UUID, Punishment.Type> categoryCache = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> pageCache = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> isStaffViewCache = new ConcurrentHashMap<>();

    public HistoryGUI(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /**
     * Opens the Main Menu where you select BAN or MUTE history.
     */
    public void openMainMenu(Player staff, String targetName, UUID targetUUID, boolean isStaffView) {
        String title = (isStaffView ? "StaffHistory: " : "History: ") + targetName;
        Inventory inv = Bukkit.createInventory(null, 27, title);
        fillBorder(inv);

        // Skull of the player
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(targetName);
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + targetName);
        List<String> lore = new ArrayList<>();
        lore.add(" ");
        lore.add(ChatColor.GRAY + (isStaffView ? "Viewing logs for this staff member." : "Viewing penalty logs for this player."));
        meta.setLore(lore);
        skull.setItemMeta(meta);
        inv.setItem(4, skull);

        // Category Buttons
        inv.setItem(11, createItem(Material.STAINED_CLAY, (short) 14, "&c&lBAN HISTORY", "&7Click to view ban records."));
        inv.setItem(15, createItem(Material.STAINED_CLAY, (short) 4, "&e&lMUTE HISTORY", "&7Click to view mute records.")); // Yellow clay for mute

        // Admin Tools
        if (staff.hasPermission("apex.admin")) {
            inv.setItem(21, createItem(Material.BLAZE_POWDER, (short) 0, "&c&lRESET BAN LADDER", "&7Wipe all ban history for this player."));
            inv.setItem(23, createItem(Material.SUGAR, (short) 0, "&e&lRESET MUTE LADDER", "&7Wipe all mute history for this player."));
        }

        targetCache.put(staff.getUniqueId(), targetUUID);
        isStaffViewCache.put(staff.getUniqueId(), isStaffView);

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    /**
     * Opens the specific list of punishments (Bans or Mutes).
     */
    public void openHistoryCategory(Player staff, UUID targetUUID, Punishment.Type type, int page) {
        boolean isStaffView = isStaffViewCache.getOrDefault(staff.getUniqueId(), false);

        CompletableFuture.supplyAsync(() ->
                isStaffView ? plugin.getPunishmentManager().getStaffHistory(targetUUID)
                        : plugin.getPunishmentManager().getHistory(targetUUID)
        ).thenAccept(history -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                String targetName = Bukkit.getOfflinePlayer(targetUUID).getName();
                String title = (type == Punishment.Type.BAN ? "BAN" : "MUTE") + (isStaffView ? " StaffHist: " : " History: ") + targetName;
                Inventory inv = Bukkit.createInventory(null, 54, title);
                fillBorder(inv);

                // Filter by type
                List<Punishment> filtered = new ArrayList<>();
                for (Punishment p : history) {
                    if (p.getType() == type) filtered.add(p);
                }

                // Sort: Active first, then by Date Newest -> Oldest
                filtered.sort((a, b) -> {
                    if (a.isActive() != b.isActive()) return a.isActive() ? -1 : 1;
                    return Long.compare(b.getCreated(), a.getCreated());
                });

                // Pagination logic
                int itemsPerPage = 28;
                int totalPages = (int) Math.ceil((double) filtered.size() / itemsPerPage);
                if (totalPages == 0) totalPages = 1;

                int validPage = Math.max(1, Math.min(page, totalPages));
                categoryCache.put(staff.getUniqueId(), type);
                pageCache.put(staff.getUniqueId(), validPage);

                int start = (validPage - 1) * itemsPerPage;
                int end = Math.min(start + itemsPerPage, filtered.size());

                // Slot mapping for the inner rectangle (keeping border clear)
                int[] validSlots = {
                        10, 11, 12, 13, 14, 15, 16,
                        19, 20, 21, 22, 23, 24, 25,
                        28, 29, 30, 31, 32, 33, 34,
                        37, 38, 39, 40, 41, 42, 43
                };

                int slotIndex = 0;
                for (int i = start; i < end; i++) {
                    if (slotIndex >= validSlots.length) break;
                    inv.setItem(validSlots[slotIndex++], createHistoryItem(filtered.get(i)));
                }

                // Nav Buttons
                if (validPage > 1) inv.setItem(45, createItem(Material.ARROW, (short) 0, "&e&l<- Previous", "&7Go back one page."));
                inv.setItem(49, createItem(Material.BARRIER, (short) 0, "&c&lBACK", "&7Return to main selection."));
                if (validPage < totalPages) inv.setItem(53, createItem(Material.ARROW, (short) 0, "&e&lNext ->", "&7Go forward one page."));

                staff.openInventory(inv);
            });
        });
    }

    private ItemStack createHistoryItem(Punishment p) {
        // GREEN (5) for Active, RED (14) for Inactive
        short colorData = p.isActive() ? (short) 5 : (short) 14;
        String statusText = p.isActive() ? "&a&lACTIVE" : "&c&lINACTIVE";

        ItemStack item = new ItemStack(Material.STAINED_CLAY, 1, colorData);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', statusText + " &7(" + sdf.format(new Date(p.getCreated())) + ")"));

        List<String> lore = new ArrayList<>();
        lore.add(" ");
        lore.add(ChatColor.YELLOW + "Information:");
        lore.add(ChatColor.GRAY + " Staff: " + ChatColor.WHITE + p.getStaffName());
        lore.add(ChatColor.GRAY + " Reason: " + ChatColor.WHITE + p.getReason());

        PunishmentManager pm = plugin.getPunishmentManager();
        if (p.isPermanent()) {
            lore.add(ChatColor.GRAY + " Sentence: " + ChatColor.WHITE + "Permanent");
        } else {
            lore.add(ChatColor.GRAY + " Original sentence: " + ChatColor.WHITE
                    + pm.formatDuration(pm.getOriginalSentenceMs(p)));
        }

        if (p.isActive()) {
            if (!p.isPermanent()) {
                lore.add(ChatColor.GRAY + " Time remaining: " + ChatColor.WHITE
                        + pm.formatDuration(pm.getRemainingMs(p)));
                if (pm.wasSentenceReduced(p)) {
                    lore.add(ChatColor.GRAY + " Note: " + ChatColor.YELLOW + "Reduced by labor/credits");
                }
            }
        } else {
            if (p.getRemovedBy() != null) {
                lore.add(" ");
                lore.add(ChatColor.RED + "Revoked:");
                lore.add(ChatColor.GRAY + " By: " + ChatColor.WHITE + p.getRemovedBy());
                lore.add(ChatColor.GRAY + " Reason: " + ChatColor.WHITE + p.getRemovedReason());
            } else {
                lore.add(" ");
                lore.add(ChatColor.GRAY + "Expired naturally.");
            }
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        String title = e.getInventory().getTitle();
        if (title == null) return;
        Player staff = (Player) e.getWhoClicked();

        // 1. Handle Main Menu
        if (title.startsWith("History: ") || title.startsWith("StaffHistory: ")) {
            e.setCancelled(true);
            if (e.getCurrentItem() == null) return;

            UUID targetUUID = targetCache.get(staff.getUniqueId());
            if (targetUUID == null) return;

            Material mat = e.getCurrentItem().getType();
            short data = e.getCurrentItem().getDurability();

            // Check durability to distinguish bans (Red Clay) vs Mutes (Yellow Clay)
            if (mat == Material.STAINED_CLAY && data == 14) {
                openHistoryCategory(staff, targetUUID, Punishment.Type.BAN, 1);
            }
            else if (mat == Material.STAINED_CLAY && data == 4) {
                openHistoryCategory(staff, targetUUID, Punishment.Type.MUTE, 1);
            }
            else if (mat == Material.BLAZE_POWDER) {
                plugin.getPunishmentManager().resetLadder(targetUUID, Punishment.Type.BAN);
                staff.sendMessage(ChatColor.GREEN + "Ban ladder reset.");
                staff.playSound(staff.getLocation(), Sound.ANVIL_USE, 1f, 1f);
                staff.closeInventory();
            }
            else if (mat == Material.SUGAR) {
                plugin.getPunishmentManager().resetLadder(targetUUID, Punishment.Type.MUTE);
                staff.sendMessage(ChatColor.GREEN + "Mute ladder reset.");
                staff.playSound(staff.getLocation(), Sound.ANVIL_USE, 1f, 1f);
                staff.closeInventory();
            }
        }
        // 2. Handle Category View
        else if (title.contains(" History: ") || title.contains(" StaffHist: ")) {
            e.setCancelled(true);
            if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;

            UUID targetUUID = targetCache.get(staff.getUniqueId());
            Punishment.Type type = categoryCache.get(staff.getUniqueId());
            int currentPage = pageCache.getOrDefault(staff.getUniqueId(), 1);

            if (targetUUID == null || type == null) {
                staff.closeInventory();
                return;
            }

            int slot = e.getRawSlot();
            // Back Button
            if (slot == 49) {
                String targetName = Bukkit.getOfflinePlayer(targetUUID).getName();
                openMainMenu(staff, targetName, targetUUID, isStaffViewCache.getOrDefault(staff.getUniqueId(), false));
            }
            // Previous Page
            else if (slot == 45 && e.getCurrentItem().getType() == Material.ARROW) {
                openHistoryCategory(staff, targetUUID, type, currentPage - 1);
            }
            // Next Page
            else if (slot == 53 && e.getCurrentItem().getType() == Material.ARROW) {
                openHistoryCategory(staff, targetUUID, type, currentPage + 1);
            }
        }
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = createItem(Material.STAINED_GLASS_PANE, (short) 15, " ", null);
        int size = inv.getSize();
        if (size == 27) {
            for (int i = 0; i < 27; i++) if (i < 9 || i > 17 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, glass);
        } else {
            for (int i = 0; i < 9; i++) inv.setItem(i, glass); // Top
            for (int i = 45; i < 54; i++) inv.setItem(i, glass); // Bottom
            for (int i = 0; i < 54; i += 9) inv.setItem(i, glass); // Left
            for (int i = 8; i < 54; i += 9) inv.setItem(i, glass); // Right
        }
    }

    private ItemStack createItem(Material mat, short data, String name, String lore) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        if (lore != null) meta.setLore(Collections.singletonList(ChatColor.translateAlternateColorCodes('&', lore)));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH)
    public void onDrag(org.bukkit.event.inventory.InventoryDragEvent e) {
        if (e.getView() == null) return;
        String title = e.getView().getTitle();
        if (title == null) return;
        if (!title.startsWith("History: ") && !title.startsWith("StaffHistory: ")
                && !title.contains(" History: ") && !title.contains(" StaffHist: ")) return;

        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }
}