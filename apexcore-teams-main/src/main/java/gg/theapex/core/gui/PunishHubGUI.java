package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.managers.PunishmentManager;
import gg.theapex.core.utils.ChatUtil;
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

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class PunishHubGUI implements Listener {

    private enum PendingAction { BLACKLIST, KICK, WARN, UNBAN, UNMUTE, UNBLACKLIST }

    private final ApexCore plugin;
    private final PunishmentManager manager;
    private final PunishmentGUI punishmentGUI;
    private final HistoryGUI historyGUI;

    private final Map<UUID, UUID> targetCache = new ConcurrentHashMap<>();
    private final Map<UUID, String> targetNameCache = new ConcurrentHashMap<>();
    private final Map<UUID, PendingAction> pendingAction = new ConcurrentHashMap<>();

    public PunishHubGUI(ApexCore plugin, PunishmentGUI punishmentGUI, HistoryGUI historyGUI) {
        this.plugin = plugin;
        this.manager = plugin.getPunishmentManager();
        this.punishmentGUI = punishmentGUI;
        this.historyGUI = historyGUI;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player staff, String targetName, UUID targetUUID) {
        targetCache.put(staff.getUniqueId(), targetUUID);
        targetNameCache.put(staff.getUniqueId(), targetName);
        pendingAction.remove(staff.getUniqueId());

        Inventory inv = Bukkit.createInventory(null, 54,
                ChatUtil.color("&8Punish: &f" + targetName));

        fillBorder(inv);

        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta skMeta = (SkullMeta) skull.getItemMeta();
        skMeta.setOwner(targetName);
        skMeta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + targetName);
        List<String> skLore = new ArrayList<>();
        skLore.add(ChatColor.GRAY + "Select an action below.");
        skMeta.setLore(skLore);
        skull.setItemMeta(skMeta);
        inv.setItem(4, skull);

        inv.setItem(20, actionItem(Material.STAINED_CLAY, (short) 14, "&c&lBan",
                "&7Send to labour camp.", "apex.punish.use"));
        inv.setItem(21, actionItem(Material.STAINED_CLAY, (short) 4, "&e&lMute",
                "&7Mute in chat.", "apex.punish.use"));
        inv.setItem(22, actionItem(Material.STAINED_CLAY, (short) 15, "&4&lBlacklist",
                "&7Deny login entirely.", "apex.punish.use"));
        inv.setItem(23, actionItem(Material.STAINED_CLAY, (short) 1, "&6&lKick",
                "&7Kick if online.", "apex.punish.kick"));
        inv.setItem(24, actionItem(Material.STAINED_CLAY, (short) 5, "&a&lWarn",
                "&7Issue a warning.", "apex.punish.warn"));

        inv.setItem(30, actionItem(Material.BOOK, (short) 0, "&b&lHistory",
                "&7View punishment history.", "apex.punish.history"));

        Punishment activeBan = manager.getActivePunishment(targetUUID, Punishment.Type.BAN);
        Punishment activeMute = manager.getActivePunishment(targetUUID, Punishment.Type.MUTE);
        Punishment activeBl = manager.getActivePunishment(targetUUID, Punishment.Type.BLACKLIST);

        if (activeBan != null) {
            inv.setItem(32, revokeItem("&c&lUnban", activeBan.getReason(), Punishment.Type.BAN));
        }
        if (activeMute != null) {
            inv.setItem(33, revokeItem("&e&lUnmute", activeMute.getReason(), Punishment.Type.MUTE));
        }
        if (activeBl != null) {
            inv.setItem(34, revokeItem("&4&lUnblacklist", activeBl.getReason(), Punishment.Type.BLACKLIST));
        }

        inv.setItem(49, actionItem(Material.BARRIER, (short) 0, "&c&lClose", "&7Close this menu.", null));

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    private void openConfirm(Player staff, PendingAction action) {
        String targetName = targetNameCache.get(staff.getUniqueId());
        pendingAction.put(staff.getUniqueId(), action);

        String label;
        switch (action) {
            case BLACKLIST: label = "Blacklist"; break;
            case KICK:      label = "Kick"; break;
            case WARN:      label = "Warn"; break;
            case UNBAN:       label = "Unban"; break;
            case UNMUTE:      label = "Unmute"; break;
            case UNBLACKLIST: label = "Unblacklist"; break;
            default:          label = "Confirm"; break;
        }

        Inventory inv = Bukkit.createInventory(null, 27,
                ChatUtil.color("&8Confirm " + label + ": &f" + targetName));

        ItemStack glass = actionItem(Material.STAINED_GLASS_PANE, (short) 15, " ", null, null);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);

        inv.setItem(4, actionItem(Material.PAPER, (short) 0, "&f" + label + " &7" + targetName,
                "&7Click confirm to proceed.", null));

        if (isRevokeAction(action)) {
            inv.setItem(11, actionItem(Material.STAINED_CLAY, (short) 5, "&a&lConfirm Revoke",
                    "&7Remove active punishment.|&7Counts toward ladder escalation.", null));
            inv.setItem(15, actionItem(Material.STAINED_CLAY, (short) 4, "&e&lFalse Revoke",
                    "&7Remove active punishment.|&7Does &enot &7count toward ladder.", null));
        } else {
            inv.setItem(13, actionItem(Material.STAINED_CLAY, (short) 5, "&a&lConfirm",
                    "&7Apply this punishment.", null));
        }
        inv.setItem(22, actionItem(Material.BARRIER, (short) 0, "&c&lCancel", "&7Return to punish menu.", null));

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CLICK, 1f, 1f);
    }

    private boolean isRevokeAction(PendingAction action) {
        return action == PendingAction.UNBAN
                || action == PendingAction.UNMUTE
                || action == PendingAction.UNBLACKLIST;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        String title = e.getInventory().getTitle();
        if (title == null) return;

        if (title.contains("Punish:")) {
            handleHubClick(e);
        } else if (title.contains("Confirm ")) {
            handleConfirmClick(e);
        }
    }

    private void handleHubClick(InventoryClickEvent e) {
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;

        UUID targetUUID = targetCache.get(staff.getUniqueId());
        String targetName = targetNameCache.get(staff.getUniqueId());
        if (targetUUID == null || targetName == null) return;

        int slot = e.getRawSlot();

        if (slot == 49) {
            staff.closeInventory();
            return;
        }

        if (slot == 20) {
            if (!staff.hasPermission("apex.punish.use")) {
                deny(staff);
                return;
            }
            staff.closeInventory();
            punishmentGUI.openBanMenu(staff, targetName);
            return;
        }
        if (slot == 21) {
            if (!staff.hasPermission("apex.punish.use")) {
                deny(staff);
                return;
            }
            staff.closeInventory();
            punishmentGUI.openMuteMenu(staff, targetName);
            return;
        }
        if (slot == 22) {
            if (!staff.hasPermission("apex.punish.use")) {
                deny(staff);
                return;
            }
            openConfirm(staff, PendingAction.BLACKLIST);
            return;
        }
        if (slot == 23) {
            if (!staff.hasPermission("apex.punish.kick")) {
                deny(staff);
                return;
            }
            openConfirm(staff, PendingAction.KICK);
            return;
        }
        if (slot == 24) {
            if (!staff.hasPermission("apex.punish.warn")) {
                deny(staff);
                return;
            }
            openConfirm(staff, PendingAction.WARN);
            return;
        }
        if (slot == 30) {
            if (!staff.hasPermission("apex.punish.history")) {
                deny(staff);
                return;
            }
            staff.closeInventory();
            historyGUI.openMainMenu(staff, targetName, targetUUID, false);
            return;
        }
        if (slot == 32 && manager.getActivePunishment(targetUUID, Punishment.Type.BAN) != null) {
            if (!staff.hasPermission("apex.punish.revoke")) {
                deny(staff);
                return;
            }
            openConfirm(staff, PendingAction.UNBAN);
            return;
        }
        if (slot == 33 && manager.getActivePunishment(targetUUID, Punishment.Type.MUTE) != null) {
            if (!staff.hasPermission("apex.punish.revoke")) {
                deny(staff);
                return;
            }
            openConfirm(staff, PendingAction.UNMUTE);
            return;
        }
        if (slot == 34 && manager.getActivePunishment(targetUUID, Punishment.Type.BLACKLIST) != null) {
            if (!staff.hasPermission("apex.punish.revoke")) {
                deny(staff);
                return;
            }
            openConfirm(staff, PendingAction.UNBLACKLIST);
            return;
        }
    }

    private void handleConfirmClick(InventoryClickEvent e) {
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        if (e.getCurrentItem() == null) return;

        UUID targetUUID = targetCache.get(staff.getUniqueId());
        String targetName = targetNameCache.get(staff.getUniqueId());
        PendingAction action = pendingAction.get(staff.getUniqueId());
        if (targetUUID == null || targetName == null || action == null) return;

        int slot = e.getRawSlot();

        if (slot == 22) {
            open(staff, targetName, targetUUID);
            return;
        }

        boolean falseRevoke = slot == 15 && e.getCurrentItem().getType() == Material.STAINED_CLAY
                && e.getCurrentItem().getDurability() == 4;
        boolean confirm = slot == 13 || slot == 11
                || (falseRevoke && isRevokeAction(action));
        if (!confirm) return;

        switch (action) {
            case BLACKLIST:
                if (!staff.hasPermission("apex.punish.use")) {
                    deny(staff);
                    return;
                }
                manager.issuePunishment(targetName, targetUUID, staff,
                        Punishment.Type.BLACKLIST, "Blacklisted by staff");
                staff.playSound(staff.getLocation(), Sound.ANVIL_LAND, 0.6f, 1f);
                staff.closeInventory();
                break;
            case KICK:
                if (!staff.hasPermission("apex.punish.kick")) {
                    deny(staff);
                    return;
                }
                Player kickTarget = Bukkit.getPlayer(targetUUID);
                if (kickTarget == null || !kickTarget.isOnline()) {
                    staff.sendMessage(ChatUtil.color("&c✖ &f" + targetName + " &7is not online."));
                    open(staff, targetName, targetUUID);
                    return;
                }
                manager.issuePunishment(kickTarget.getName(), kickTarget.getUniqueId(),
                        staff, Punishment.Type.KICK, "Kicked by staff", 0L);
                staff.playSound(staff.getLocation(), Sound.ANVIL_LAND, 0.6f, 1f);
                staff.closeInventory();
                break;
            case WARN:
                if (!staff.hasPermission("apex.punish.warn")) {
                    deny(staff);
                    return;
                }
                Player warnTarget = Bukkit.getPlayer(targetUUID);
                if (warnTarget == null || !warnTarget.isOnline()) {
                    staff.sendMessage(ChatUtil.color("&c✖ &f" + targetName + " &7is not online."));
                    open(staff, targetName, targetUUID);
                    return;
                }
                manager.issuePunishment(warnTarget.getName(), warnTarget.getUniqueId(),
                        staff, Punishment.Type.WARN, "Warned by staff", 0L);
                staff.playSound(staff.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
                staff.closeInventory();
                break;
            case UNBAN:
                if (!staff.hasPermission("apex.punish.revoke")) {
                    deny(staff);
                    return;
                }
                manager.revokePunishment(staff, targetName, targetUUID,
                        Punishment.Type.BAN, !falseRevoke);
                staff.playSound(staff.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
                open(staff, targetName, targetUUID);
                break;
            case UNMUTE:
                if (!staff.hasPermission("apex.punish.revoke")) {
                    deny(staff);
                    return;
                }
                manager.revokePunishment(staff, targetName, targetUUID,
                        Punishment.Type.MUTE, !falseRevoke);
                staff.playSound(staff.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
                open(staff, targetName, targetUUID);
                break;
            case UNBLACKLIST:
                if (!staff.hasPermission("apex.punish.revoke")) {
                    deny(staff);
                    return;
                }
                manager.revokePunishment(staff, targetName, targetUUID,
                        Punishment.Type.BLACKLIST, !falseRevoke);
                staff.playSound(staff.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
                open(staff, targetName, targetUUID);
                break;
        }
    }

    private void deny(Player staff) {
        staff.sendMessage(ChatUtil.color("&c✖ &7You do not have permission."));
        staff.playSound(staff.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
    }

    private ItemStack actionItem(Material mat, short data, String name, String loreLine, String permission) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lore = new ArrayList<>();
        if (loreLine != null) {
            lore.add(ChatUtil.color(loreLine));
        }
        if (permission != null) {
            lore.add("");
            lore.add(ChatUtil.color("&7Requires: &f" + permission));
        }
        if (!lore.isEmpty()) meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack revokeItem(String name, String reason, Punishment.Type type) {
        short data = (short) 5;
        if (type == Punishment.Type.MUTE) data = 4;
        else if (type == Punishment.Type.BLACKLIST) data = 14;
        ItemStack item = new ItemStack(Material.STAINED_CLAY, 1, data);

        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7Active: &f" + reason));
        lore.add("");
        lore.add(ChatUtil.color("&eClick to revoke"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = actionItem(Material.STAINED_GLASS_PANE, (short) 15, " ", null, null);
        for (int i = 0; i < 9; i++) inv.setItem(i, glass);
        for (int i = 45; i < 54; i++) inv.setItem(i, glass);
        for (int i = 0; i < 54; i += 9) inv.setItem(i, glass);
        for (int i = 8; i < 54; i += 9) inv.setItem(i, glass);
    }
}
