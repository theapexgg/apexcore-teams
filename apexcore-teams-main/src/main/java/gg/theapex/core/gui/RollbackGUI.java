package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.InventoryBackup;
import gg.theapex.core.managers.RollbackManager;
import gg.theapex.core.utils.BukkitSerialization;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class RollbackGUI implements Listener {

    private final ApexCore plugin;
    private final SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, HH:mm");

    // Store UUIDs instead of Player objects to support offline viewing + page tracking
    private static final Map<UUID, UUID> activeLookup = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> activePage = new ConcurrentHashMap<>();

    public RollbackGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openSettings(Player staff) {
        Inventory inv = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "Rollback Settings");
        RollbackManager rm = plugin.getRollbackManager();

        fillPremiumBorder(inv);

        inv.setItem(11, createSettingItem(Material.LEVER, "&6&lAuto-Rollback", rm.isGlobalAutoRollback(),
                "&7If enabled, players receive", "&7their items back automatically",                 "&7upon respawning."));

        inv.setItem(15, createSettingItem(Material.HOPPER, "&b&lPrevent Item Drops", rm.isGlobalPreventDrops(),
                "&7If enabled, items will not", "&7fall on the ground when", "&7a player dies."));

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    // Accepts OfflinePlayer now to support looking up offline players
    public void openPlayerBackups(Player staff, OfflinePlayer target, int page) {
        activeLookup.put(staff.getUniqueId(), target.getUniqueId());
        activePage.put(staff.getUniqueId(), page);

        plugin.getRollbackManager().getBackups(target.getUniqueId()).thenAccept(backups -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                String targetName = target.getName() != null ? target.getName() : "Unknown";
                Inventory inv = Bukkit.createInventory(null, 54, ChatColor.DARK_GRAY + "Backups: " + targetName);

                fillPremiumBorder(inv);

                int itemsPerPage = 28;
                int totalPages = (int) Math.ceil((double) backups.size() / itemsPerPage);
                if (totalPages == 0) totalPages = 1;

                // Validate page bounds
                int validPage = Math.max(1, Math.min(page, totalPages));
                activePage.put(staff.getUniqueId(), validPage); // Update local cache with valid page

                int start = (validPage - 1) * itemsPerPage;
                int end = Math.min(start + itemsPerPage, backups.size());

                int[] slots = {
                        10, 11, 12, 13, 14, 15, 16,
                        19, 20, 21, 22, 23, 24, 25,
                        28, 29, 30, 31, 32, 33, 34,
                        37, 38, 39, 40, 41, 42, 43
                };

                if (backups.isEmpty()) {
                    inv.setItem(22, createItem(Material.BARRIER, 0, "&c&lNo Backups Found", "&7This player has no recorded deaths."));
                } else {
                    int slotIndex = 0;
                    for (int i = start; i < end; i++) {
                        if (slotIndex < slots.length) {
                            inv.setItem(slots[slotIndex++], createAdvancedBackupIcon(backups.get(i)));
                        }
                    }
                }

                if (validPage > 1) {
                    inv.setItem(45, createItem(Material.ARROW, 0, "&e&l<- Previous Page", "&7Go to page " + (validPage - 1)));
                }

                inv.setItem(49, createItem(Material.BOOK, 0, "&f&lPage " + validPage + " &7/ " + totalPages, "&7Viewing history of " + targetName));

                if (validPage < totalPages) {
                    inv.setItem(53, createItem(Material.ARROW, 0, "&e&lNext Page ->", "&7Go to page " + (validPage + 1)));
                }

                staff.openInventory(inv);
                staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
            });
        });
    }

    private void fillPremiumBorder(Inventory inv) {
        ItemStack black = createItem(Material.STAINED_GLASS_PANE, 15, " ");
        ItemStack gray = createItem(Material.STAINED_GLASS_PANE, 7, " ");

        int size = inv.getSize();
        for (int i = 0; i < size; i++) inv.setItem(i, gray);

        // 9 slots (Top)
        for (int i = 0; i < 9; i++) inv.setItem(i, black);
        // Bottom 9
        for (int i = size - 9; i < size; i++) inv.setItem(i, black);

        // Sides if 54
        if (size > 27) {
            for (int i = 9; i < size - 9; i += 9) {
                inv.setItem(i, black);
                inv.setItem(i + 8, black);
            }
        }
    }

    private ItemStack createAdvancedBackupIcon(InventoryBackup backup) {
        ItemStack item = new ItemStack(Material.CHEST);
        ItemMeta meta = item.getItemMeta();

        long diff = System.currentTimeMillis() - backup.getTimestamp();
        String timeAgo = formatTimeAgo(diff);
        String reason = formatReason(backup.getDeathReason());

        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "BACKUP " + ChatColor.GRAY + "#" + backup.getId());

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m------------------------------"));
        lore.add(ChatColor.GRAY + "Death Info:");
        lore.add(ChatColor.WHITE + " ? Cause: " + ChatColor.RED + reason);
        lore.add(ChatColor.WHITE + " ? Opponent: " + formatOpponentLore(backup));
        lore.add(ChatColor.WHITE + " ? Gap Cooldown: " + formatGapCooldownLore(backup));
        lore.add(ChatColor.WHITE + " ? Time: " + ChatColor.YELLOW + timeAgo + " ago");
        lore.add(ChatColor.WHITE + " ? Date: " + ChatColor.GRAY + sdf.format(new Date(backup.getTimestamp())));
        lore.add("");

        ItemStack[] contents = BukkitSerialization.itemStackArrayFromBase64(backup.getInventoryData());
        ItemStack[] armor = BukkitSerialization.itemStackArrayFromBase64(backup.getArmorData());
        int itemCount = 0;
        for (ItemStack is : contents) if (is != null && is.getType() != Material.AIR) itemCount++;
        int armorCount = 0;
        for (ItemStack is : armor) if (is != null && is.getType() != Material.AIR) armorCount++;

        lore.add(ChatColor.GRAY + "Inventory:");
        lore.add(ChatColor.WHITE + " ? Items: " + ChatColor.AQUA + itemCount);
        lore.add(ChatColor.WHITE + " ? Armor: " + ChatColor.AQUA + armorCount + "/4");
        lore.add("");

        if (backup.wereItemsDropped()) {
            lore.add(ChatColor.RED + " &l(!) ITEMS DROPPED");
        } else {
            lore.add(ChatColor.GREEN + " &l? ITEMS SECURED");
        }

        lore.add("");
        lore.add(ChatColor.YELLOW + " Click to preview");
        lore.add(ChatColor.GRAY + " Confirm restore in preview");

        // HIDDEN ID LINE
        lore.add(ChatColor.BLACK + "ID:" + backup.getId());

        meta.setLore(colorLore(lore));
        item.setItemMeta(meta);
        return item;
    }

    public void openBackupPreview(Player staff, OfflinePlayer target, String backupId, int returnPage) {
        activeLookup.put(staff.getUniqueId(), target.getUniqueId());
        activePage.put(staff.getUniqueId(), returnPage);

        plugin.getRollbackManager().getBackup(backupId).thenAccept(backup -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!staff.isOnline()) return;

                if (backup == null) {
                    staff.sendMessage(ChatColor.RED + "Backup data not found.");
                    staff.playSound(staff.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    openPlayerBackups(staff, target, returnPage);
                    return;
                }

                String targetName = target.getName() != null ? target.getName() : "Unknown";
                RollbackPreviewHolder holder = new RollbackPreviewHolder(
                        target.getUniqueId(), backupId, returnPage);
                Inventory inv = Bukkit.createInventory(holder, 54,
                        ChatColor.DARK_GRAY + "Preview: " + targetName);

                ItemStack filler = createItem(Material.STAINED_GLASS_PANE, 7, " ");
                for (int i = 0; i < 54; i++) inv.setItem(i, filler);

                ItemStack[] contents = BukkitSerialization.itemStackArrayFromBase64(backup.getInventoryData());
                ItemStack[] armor = BukkitSerialization.itemStackArrayFromBase64(backup.getArmorData());

                if (contents != null) {
                    for (int i = 0; i < Math.min(contents.length, 36); i++) {
                        if (contents[i] != null && contents[i].getType() != Material.AIR) {
                            inv.setItem(i, contents[i].clone());
                        }
                    }
                }
                if (armor != null) {
                    for (int i = 0; i < Math.min(armor.length, 4); i++) {
                        if (armor[i] != null && armor[i].getType() != Material.AIR) {
                            inv.setItem(36 + i, armor[i].clone());
                        }
                    }
                }

                inv.setItem(45, createItem(Material.ARROW, 0, "&e&lBack",
                        "&7Return to backup list"));
                inv.setItem(47, createItem(Material.STAINED_GLASS_PANE, 5, "&a&lGive to Me",
                        "&7Copy this backup's inventory",
                        "&7and armor into &fyour&7 inventory.",
                        "&7" + targetName + "'s inventory is unchanged.",
                        "",
                        "&7Overflow drops at your feet."));
                inv.setItem(49, createPreviewInfoItem(backup, targetName));
                inv.setItem(53, createItem(Material.STAINED_GLASS_PANE, 13, "&b&lConfirm Restore",
                        "&7Replace &f" + targetName + "&7's inventory",
                        "&7and armor with this backup.",
                        "&7Ender chest, vaults, and profile",
                        "&7are not changed.",
                        "",
                        "&cTarget must be online."));

                staff.openInventory(inv);
                staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 1f, 1.2f);
            });
        });
    }

    private ItemStack createPreviewInfoItem(InventoryBackup backup, String targetName) {
        long diff = System.currentTimeMillis() - backup.getTimestamp();
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Player: " + ChatColor.WHITE + targetName);
        lore.add(ChatColor.GRAY + "Backup: " + ChatColor.WHITE + "#" + backup.getId());
        lore.add(ChatColor.GRAY + "Cause: " + ChatColor.RED + formatReason(backup.getDeathReason()));
        lore.add(ChatColor.GRAY + "Opponent: " + formatOpponentLore(backup));
        lore.add(ChatColor.GRAY + "Gap Cooldown: " + formatGapCooldownLore(backup));
        lore.add(ChatColor.GRAY + "When: " + ChatColor.YELLOW + formatTimeAgo(diff) + " ago");
        lore.add(ChatColor.GRAY + "Date: " + ChatColor.WHITE + sdf.format(new Date(backup.getTimestamp())));
        if (backup.wereItemsDropped()) {
            lore.add(ChatColor.RED + "Items were dropped on death");
        } else {
            lore.add(ChatColor.GREEN + "Items were secured on death");
        }
        return createItem(Material.BOOK, 0, "&f&lBackup Info", lore.toArray(new String[0]));
    }

    private String formatReason(String reason) {
        if (reason == null) return "Unknown";
        return reason.replace("_", " ").toLowerCase();
    }

    private String formatOpponentLore(InventoryBackup backup) {
        if (!backup.isDeathMetaRecorded()) {
            return ChatColor.GRAY + "Unknown";
        }
        String killerName = backup.getKillerName();
        if (killerName == null || killerName.trim().isEmpty()) {
            return ChatColor.GRAY + "None";
        }
        return ChatColor.RED + killerName;
    }

    private String formatGapCooldownLore(InventoryBackup backup) {
        if (!backup.isDeathMetaRecorded()) {
            return ChatColor.GRAY + "Unknown";
        }
        if (!backup.isGapOnCooldown()) {
            return ChatColor.GREEN + "No";
        }
        return ChatColor.YELLOW + "Yes (" + formatGapCooldownSeconds(backup.getGapCooldownRemaining()) + " remaining)";
    }

    private String formatGapCooldownSeconds(double seconds) {
        if (seconds < 1) {
            return String.format("%.1fs", Math.max(0, seconds));
        }
        return String.format("%.0fs", seconds);
    }

    private String formatTimeAgo(long millis) {
        if (millis < 60000) return (millis / 1000) + "s";
        if (millis < 3600000) return (millis / 60000) + "m";
        if (millis < 86400000) return (millis / 3600000) + "h";
        return (millis / 86400000) + "d";
    }

    private ItemStack createSettingItem(Material mat, String name, boolean enabled, String... desc) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m------------------------------"));
        for (String s : desc) lore.add(ChatColor.translateAlternateColorCodes('&', s));
        lore.add("");
        lore.add(ChatColor.GRAY + "Current State: " + (enabled ? "&a&lENABLED &a?" : "&c&lDISABLED &c✕"));
        lore.add("");
        lore.add(ChatColor.YELLOW + "Click to toggle");
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m------------------------------"));

        meta.setLore(lore);
        if (enabled) {
            meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        }
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createItem(Material mat, int data, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        List<String> lore = new ArrayList<>();
        for (String s : loreLines) {
            lore.add(ChatColor.translateAlternateColorCodes('&', s));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private List<String> colorLore(List<String> input) {
        List<String> colored = new ArrayList<>();
        for (String s : input) colored.add(ChatColor.translateAlternateColorCodes('&', s));
        return colored;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Player staff = (Player) e.getWhoClicked();

        if (e.getInventory().getHolder() instanceof RollbackPreviewHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;

            RollbackPreviewHolder holder = (RollbackPreviewHolder) e.getInventory().getHolder();
            OfflinePlayer target = Bukkit.getOfflinePlayer(holder.targetUuid);
            int page = holder.returnPage;

            if (e.getRawSlot() == 45) {
                openPlayerBackups(staff, target, page);
                staff.playSound(staff.getLocation(), Sound.CLICK, 1f, 1.2f);
                return;
            }

            if (e.getRawSlot() == 47) {
                plugin.getRollbackManager().giveBackupItemsToStaff(staff, target, holder.backupId);
                return;
            }

            if (e.getRawSlot() == 53) {
                Player onlineTarget = target.getPlayer();
                if (onlineTarget == null) {
                    staff.sendMessage(ChatColor.RED + "Target player must be online to restore items.");
                    staff.playSound(staff.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    return;
                }
                plugin.getRollbackManager().restoreBackup(staff, onlineTarget, holder.backupId);
                staff.closeInventory();
            }
            return;
        }

        String title = e.getView().getTitle();
        if (title == null) return;

        if (title.equals(ChatColor.DARK_GRAY + "Rollback Settings")) {
            e.setCancelled(true);
            RollbackManager rm = plugin.getRollbackManager();
            if (e.getRawSlot() == 11) {
                rm.setGlobalAutoRollback(!rm.isGlobalAutoRollback());
                staff.playSound(staff.getLocation(), Sound.ORB_PICKUP, 1f, 1.5f);
                openSettings(staff);
            } else if (e.getRawSlot() == 15) {
                rm.setGlobalPreventDrops(!rm.isGlobalPreventDrops());
                staff.playSound(staff.getLocation(), Sound.ORB_PICKUP, 1f, 1.5f);
                openSettings(staff);
            }
            return;
        }

        if (title.startsWith(ChatColor.DARK_GRAY + "Backups: ")) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;

            ItemStack item = e.getCurrentItem();
            if (item == null || item.getType() == Material.AIR) return;

            UUID targetUUID = activeLookup.get(staff.getUniqueId());
            int page = activePage.getOrDefault(staff.getUniqueId(), 1);

            if (targetUUID == null) {
                staff.closeInventory();
                return;
            }

            OfflinePlayer target = Bukkit.getOfflinePlayer(targetUUID);

            if (e.getRawSlot() == 45 && item.getType() == Material.ARROW) {
                openPlayerBackups(staff, target, page - 1);
                staff.playSound(staff.getLocation(), Sound.CLICK, 1f, 1.2f);
            } else if (e.getRawSlot() == 53 && item.getType() == Material.ARROW) {
                openPlayerBackups(staff, target, page + 1);
                staff.playSound(staff.getLocation(), Sound.CLICK, 1f, 1.2f);
            } else if (item.getType() == Material.CHEST) {
                if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return;

                List<String> lore = item.getItemMeta().getLore();
                String id = null;

                for (String line : lore) {
                    if (ChatColor.stripColor(line).startsWith("ID:")) {
                        id = ChatColor.stripColor(line).replace("ID:", "");
                        break;
                    }
                }

                if (id != null) {
                    openBackupPreview(staff, target, id, page);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null) return;
        if (e.getInventory().getHolder() instanceof RollbackPreviewHolder) {
            e.setCancelled(true);
            return;
        }
        String title = e.getView().getTitle();
        if (title == null) return;
        if (!title.equals(ChatColor.DARK_GRAY + "Rollback Settings")
                && !title.startsWith(ChatColor.DARK_GRAY + "Backups: ")) return;

        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }

    /** Read-only preview; staff confirms restore from the bottom row. */
    public static final class RollbackPreviewHolder implements InventoryHolder {
        private final UUID targetUuid;
        private final String backupId;
        private final int returnPage;

        public RollbackPreviewHolder(UUID targetUuid, String backupId, int returnPage) {
            this.targetUuid = targetUuid;
            this.backupId = backupId;
            this.returnPage = returnPage;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}