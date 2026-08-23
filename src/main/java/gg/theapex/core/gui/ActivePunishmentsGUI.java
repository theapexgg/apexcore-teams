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

import java.text.SimpleDateFormat;
import java.util.*;

public class ActivePunishmentsGUI implements Listener {

    private static final int[] LIST_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ApexCore plugin;
    private final PunishmentManager manager;
    private final SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yy HH:mm");

    private final Map<UUID, Punishment.Type> filterCache = new HashMap<>();
    private final Map<UUID, Integer> pageCache = new HashMap<>();
    private final Map<UUID, Map<Integer, Punishment>> slotCache = new HashMap<>();
    private final Map<UUID, Punishment> pendingRevoke = new HashMap<>();

    public ActivePunishmentsGUI(ApexCore plugin) {
        this.plugin  = plugin;
        this.manager = plugin.getPunishmentManager();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player staff, Punishment.Type filter, int page) {
        final UUID staffId = staff.getUniqueId();
        staff.sendMessage(ChatUtil.color("&7Loading active punishments..."));
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                final List<Punishment> active = manager.listNetworkAwareActives(filter);
                plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
                    @Override
                    public void run() {
                        Player online = Bukkit.getPlayer(staffId);
                        if (online == null || !online.isOnline()) return;
                        openWithList(online, filter, page, active);
                    }
                });
            }
        });
    }

    private void openWithList(Player staff, Punishment.Type filter, int page, List<Punishment> active) {
        if (active == null) active = Collections.emptyList();
        int itemsPerPage = 28;
        int totalPages = Math.max(1, (int) Math.ceil((double) active.size() / itemsPerPage));
        int validPage = Math.max(1, Math.min(page, totalPages));

        filterCache.put(staff.getUniqueId(), filter);
        pageCache.put(staff.getUniqueId(), validPage);
        pendingRevoke.remove(staff.getUniqueId());

        String filterLabel = filter == null ? "ALL" : filter.name();
        Inventory inv = Bukkit.createInventory(null, 54,
                ChatUtil.color("&8Network: &f" + filterLabel + " &7(p" + validPage + "/" + totalPages + ")"));

        fillBorder(inv);

        int start = (validPage - 1) * itemsPerPage;
        int end = Math.min(start + itemsPerPage, active.size());

        Map<Integer, Punishment> slots = new HashMap<>();
        boolean canRevoke = staff.hasPermission("apex.punish.revoke");

        int slotIdx = 0;
        for (int i = start; i < end; i++) {
            if (slotIdx >= LIST_SLOTS.length) break;
            int slot = LIST_SLOTS[slotIdx++];
            Punishment p = active.get(i);
            slots.put(slot, p);
            inv.setItem(slot, createActiveItem(p, canRevoke));
        }
        slotCache.put(staff.getUniqueId(), slots);

        if (validPage > 1) {
            inv.setItem(45, item(Material.ARROW, (short) 0, "&e&l<- Previous", null));
        }
        inv.setItem(49, item(Material.BARRIER, (short) 0, "&c&lClose", null));
        if (validPage < totalPages) {
            inv.setItem(53, item(Material.ARROW, (short) 0, "&e&lNext ->", null));
        }

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    private void openConfirm(Player staff, Punishment p) {
        pendingRevoke.put(staff.getUniqueId(), p);

        Inventory inv = Bukkit.createInventory(null, 27,
                ChatUtil.color("&8Revoke: &f" + p.getTargetName()));

        ItemStack glass = item(Material.STAINED_GLASS_PANE, (short) 15, " ", null);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);

        inv.setItem(4, createActiveItem(p, false));

        inv.setItem(11, item(Material.STAINED_CLAY, (short) 5, "&a&lRevoke",
                "&7Remove this punishment.|&7Next offense stays on the same tier."));
        inv.setItem(15, item(Material.STAINED_CLAY, (short) 4, "&e&lFalse Revoke",
                "&7Remove this punishment.|&7Does &enot &7count toward ladder escalation.|&7(Same as -f flag)"));
        inv.setItem(22, item(Material.BARRIER, (short) 0, "&c&lCancel", "&7Return to the list."));

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CLICK, 1f, 1f);
    }

    private ItemStack createActiveItem(Punishment p, boolean showRevokeHint) {
        short clay = (short) 5;
        if (p.getType() == Punishment.Type.BAN) clay = 14;
        else if (p.getType() == Punishment.Type.MUTE) clay = 4;
        else if (p.getType() == Punishment.Type.BLACKLIST) clay = 15;

        ItemStack item = new ItemStack(Material.STAINED_CLAY, 1, clay);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + p.getTargetName() + ChatColor.GRAY + " — "
                + ChatColor.YELLOW + p.getType().name());

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Reason: " + ChatColor.WHITE + p.getReason());
        lore.add(ChatColor.GRAY + "Staff: " + ChatColor.WHITE + p.getIssuer());
        lore.add(ChatColor.GRAY + "Since: " + ChatColor.WHITE + sdf.format(new Date(p.getCreated())));
        if (p.getType() == Punishment.Type.BAN) {
            lore.add(ChatColor.DARK_GRAY + "Teams jail (Hub allowed)");
        } else if (p.getType() == Punishment.Type.BLACKLIST) {
            lore.add(ChatColor.DARK_RED + "Network deny (blocks Hub)");
        } else if (p.getType() == Punishment.Type.MUTE) {
            lore.add(ChatColor.DARK_GRAY + "Network mute");
        }
        if (p.isPermanent()) {
            lore.add(ChatColor.GRAY + "Sentence: " + ChatColor.WHITE + "Permanent");
        } else {
            lore.add(ChatColor.GRAY + "Time remaining: " + ChatColor.WHITE
                    + manager.formatDuration(manager.getRemainingMs(p)));
            long original = manager.getOriginalSentenceMs(p);
            if (original > 0) {
                lore.add(ChatColor.GRAY + "Original sentence: " + ChatColor.WHITE
                        + manager.formatDuration(original));
            }
            if (manager.wasSentenceReduced(p)) {
                lore.add(ChatColor.YELLOW + "Reduced by labor/credits");
            }
        }
        if (showRevokeHint && isRevocable(p.getType())) {
            lore.add("");
            lore.add(ChatColor.YELLOW + "Click to revoke");
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isRevocable(Punishment.Type type) {
        return type == Punishment.Type.BAN
                || type == Punishment.Type.MUTE
                || type == Punishment.Type.BLACKLIST;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        String title = e.getInventory().getTitle();
        if (title == null) return;

        if (title.contains("Network:") || title.contains("Active:")) {
            handleListClick(e);
        } else if (title.contains("Revoke:")) {
            handleConfirmClick(e);
        }
    }

    private void handleListClick(InventoryClickEvent e) {
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        if (e.getCurrentItem() == null) return;

        Punishment.Type filter = filterCache.get(staff.getUniqueId());
        int page = pageCache.getOrDefault(staff.getUniqueId(), 1);
        int slot = e.getRawSlot();

        if (slot == 49) {
            staff.closeInventory();
            return;
        }
        if (slot == 45 && e.getCurrentItem().getType() == Material.ARROW) {
            open(staff, filter, page - 1);
            return;
        }
        if (slot == 53 && e.getCurrentItem().getType() == Material.ARROW) {
            open(staff, filter, page + 1);
            return;
        }

        Map<Integer, Punishment> slots = slotCache.get(staff.getUniqueId());
        if (slots == null) return;
        Punishment p = slots.get(slot);
        if (p == null) return;

        if (!isRevocable(p.getType())) {
            staff.sendMessage(ChatUtil.color("&c✖ &e" + PunishmentManager.formatTypeLabel(p.getType())
                    + " &7punishments cannot be revoked from this menu."));
            return;
        }
        if (!staff.hasPermission("apex.punish.revoke")) {
            staff.sendMessage(ChatUtil.color("&c✖ &7You do not have permission to revoke punishments."));
            return;
        }
        openConfirm(staff, p);
    }

    private void handleConfirmClick(InventoryClickEvent e) {
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        if (e.getCurrentItem() == null) return;

        Punishment p = pendingRevoke.get(staff.getUniqueId());
        if (p == null) {
            staff.closeInventory();
            return;
        }

        Punishment.Type filter = filterCache.get(staff.getUniqueId());
        int page = pageCache.getOrDefault(staff.getUniqueId(), 1);
        int slot = e.getRawSlot();

        if (slot == 22) {
            open(staff, filter, page);
            return;
        }
        if (!staff.hasPermission("apex.punish.revoke")) {
            staff.sendMessage(ChatUtil.color("&c✖ &7You do not have permission to revoke punishments."));
            return;
        }

        if (slot == 11 && e.getCurrentItem().getType() == Material.STAINED_CLAY
                && e.getCurrentItem().getDurability() == 5) {
            manager.revokePunishment(staff, p.getTargetName(), p.getTargetID(), p.getType(), true);
            staff.playSound(staff.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
            open(staff, filter, page);
        } else if (slot == 15 && e.getCurrentItem().getType() == Material.STAINED_CLAY
                && e.getCurrentItem().getDurability() == 4) {
            manager.revokePunishment(staff, p.getTargetName(), p.getTargetID(), p.getType(), false);
            staff.playSound(staff.getLocation(), Sound.LEVEL_UP, 1f, 0.8f);
            open(staff, filter, page);
        }
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = item(Material.STAINED_GLASS_PANE, (short) 15, " ", null);
        for (int i = 0; i < 9; i++) inv.setItem(i, glass);
        for (int i = 45; i < 54; i++) inv.setItem(i, glass);
        for (int i = 0; i < 54; i += 9) inv.setItem(i, glass);
        for (int i = 8; i < 54; i += 9) inv.setItem(i, glass);
    }

    private ItemStack item(Material mat, short data, String name, String loreLine) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        if (loreLine != null) {
            List<String> lore = new ArrayList<>();
            for (String line : loreLine.split("\\|")) {
                lore.add(ChatUtil.color(line));
            }
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
        return item;
    }
}
