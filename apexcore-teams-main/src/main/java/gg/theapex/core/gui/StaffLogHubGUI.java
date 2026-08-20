package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.stafflogs.StaffLogType;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class StaffLogHubGUI implements Listener {

    private static final Map<UUID, Boolean> awaitingPlayerLookup = new ConcurrentHashMap<UUID, Boolean>();

    private final ApexCore plugin;
    private final StaffLogBrowseGUI browseGUI;

    public StaffLogHubGUI(ApexCore plugin, StaffLogBrowseGUI browseGUI) {
        this.plugin = plugin;
        this.browseGUI = browseGUI;
    }

    public void open(Player viewer) {
        Inventory inv = Bukkit.createInventory(new HubHolder(), 54,
                ChatUtil.color("&8&lAPEX STAFF &8» &7Audit Logs"));

        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta gm = glass.getItemMeta();
        gm.setDisplayName(" ");
        glass.setItemMeta(gm);
        for (int i = 0; i < 54; i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, glass);
            }
        }

        inv.setItem(4, item(Material.BOOK_AND_QUILL, "&6&lStaff Audit Hub",
                "&7Browse economy, social, team, and admin logs.",
                "&7All activity is stored in MongoDB."));

        inv.setItem(10, item(Material.WATCH, "&e&lGlobal Recent",
                "&7View the latest server-wide log entries.",
                "&eClick to browse"));

        inv.setItem(12, item(Material.SKULL_ITEM, "&b&lPlayer Lookup",
                "&7Pick an online player to view their audit trail.",
                "&eClick to open player picker"));

        inv.setItem(14, item(Material.PAPER, "&f&lCommand History",
                "&7Shortcut to command logs for a player.",
                "&eClick to pick a player"));

        inv.setItem(16, item(Material.TNT, "&c&lRollback Logs",
                "&7Opens rollback history command.",
                "&eClick for /rollback logs"));

        int slot = 19;
        for (StaffLogType type : StaffLogType.values()) {
            if (slot > 43) break;
            if (type.isSensitive() && plugin.getConfig().getBoolean("staff-logs.admin-requires-admin-perm", true)) {
                // still show but lore notes admin-only filter applies on browse
            }
            List<String> lore = new ArrayList<String>();
            lore.add(ChatUtil.color("&7Category: &f" + type.getCategory()));
            lore.add(ChatUtil.color("&7Filter by " + type.getDisplayName() + " events."));
            if (type.isSensitive()) {
                lore.add(ChatUtil.color("&cRequires apex.admin to view entries."));
            }
            lore.add(ChatUtil.color("&eClick to browse"));
            inv.setItem(slot, item(type.getIcon(), "&6" + type.getDisplayName(), lore.toArray(new String[0])));
            slot++;
            if (slot % 9 == 8) slot += 2;
        }

        inv.setItem(49, item(Material.BARRIER, "&c&lClose", "&7Close this menu."));

        viewer.openInventory(inv);
        viewer.playSound(viewer.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public void openPlayerPicker(Player staff) {
        Inventory inv = Bukkit.createInventory(new HubHolder(), 54,
                ChatUtil.color("&8&lAudit Logs &8» &7Select Player"));

        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta gm = glass.getItemMeta();
        gm.setDisplayName(" ");
        glass.setItemMeta(gm);
        for (int i = 0; i < 54; i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, glass);
            }
        }

        int slot = 10;
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (slot > 43) break;
            if (slot % 9 == 0) slot++;
            if (slot % 9 == 8) slot += 2;

            ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
            SkullMeta sm = (SkullMeta) skull.getItemMeta();
            sm.setOwner(online.getName());
            sm.setDisplayName(ChatUtil.color("&b" + online.getName()));
            sm.setLore(Arrays.asList(ChatUtil.color("&7View audit logs for this player."),
                    ChatUtil.color("&eClick to open")));
            skull.setItemMeta(sm);
            inv.setItem(slot, skull);
            slot++;
        }

        inv.setItem(49, item(Material.ARROW, "&e&lBack", "&7Return to audit hub."));

        awaitingPlayerLookup.put(staff.getUniqueId(), Boolean.TRUE);
        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof HubHolder)) return;
        e.setCancelled(true);

        if (!(e.getWhoClicked() instanceof Player)) return;
        Player viewer = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR
                || item.getType() == Material.STAINED_GLASS_PANE) return;

        String title = e.getView().getTitle();

        if (title.contains("Select Player")) {
            if (e.getRawSlot() == 49 && item.getType() == Material.ARROW) {
                awaitingPlayerLookup.remove(viewer.getUniqueId());
                open(viewer);
                return;
            }
            if (item.getType() == Material.SKULL_ITEM && item.hasItemMeta()) {
                String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
                awaitingPlayerLookup.remove(viewer.getUniqueId());
                browseGUI.openForPlayer(viewer, Bukkit.getOfflinePlayer(name), null, 1);
                viewer.playSound(viewer.getLocation(), Sound.CLICK, 1f, 1.2f);
            }
            return;
        }

        if (e.getRawSlot() == 49 && item.getType() == Material.BARRIER) {
            viewer.closeInventory();
            return;
        }

        if (e.getRawSlot() == 10) {
            browseGUI.openGlobal(viewer, 1);
            viewer.playSound(viewer.getLocation(), Sound.CLICK, 1f, 1.2f);
            return;
        }

        if (e.getRawSlot() == 12 && item.getType() == Material.SKULL_ITEM) {
            openPlayerPicker(viewer);
            viewer.playSound(viewer.getLocation(), Sound.CLICK, 1f, 1.2f);
            return;
        }

        if (e.getRawSlot() == 14 && item.getType() == Material.PAPER) {
            viewer.closeInventory();
            plugin.getStaffListener().openCommandLogTargetGUI(viewer);
            return;
        }

        if (e.getRawSlot() == 16 && item.getType() == Material.TNT) {
            viewer.closeInventory();
            viewer.performCommand("rollback logs");
            return;
        }

        StaffLogType matched = matchTypeFromItem(item);
        if (matched != null) {
            if (matched.isSensitive()
                    && plugin.getConfig().getBoolean("staff-logs.admin-requires-admin-perm", true)
                    && !viewer.hasPermission("apex.admin")) {
                viewer.sendMessage(ChatUtil.color("&cYou need &fapex.admin &cto view " + matched.getDisplayName() + " logs."));
                return;
            }
            browseGUI.openForType(viewer, matched, 1);
            viewer.playSound(viewer.getLocation(), Sound.CLICK, 1f, 1.2f);
        }
    }

    private StaffLogType matchTypeFromItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        for (StaffLogType type : StaffLogType.values()) {
            if (name.equalsIgnoreCase(type.getDisplayName())) {
                return type;
            }
        }
        return null;
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null || e.getView().getTopInventory() == null) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof HubHolder)) return;
        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private static ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> colored = new ArrayList<String>();
        for (String line : lore) {
            colored.add(ChatUtil.color(line));
        }
        meta.setLore(colored);
        stack.setItemMeta(meta);
        return stack;
    }

    private static final class HubHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
