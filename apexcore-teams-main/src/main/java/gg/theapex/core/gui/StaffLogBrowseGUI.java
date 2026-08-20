package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.StaffLogManager;
import gg.theapex.core.stafflogs.StaffLogEntry;
import gg.theapex.core.stafflogs.StaffLogQuery;
import gg.theapex.core.stafflogs.StaffLogType;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class StaffLogBrowseGUI implements Listener {

    private static final int[] INTERIOR_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private static final SimpleDateFormat TIME_FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    private static final Map<UUID, BrowseState> stateCache = new ConcurrentHashMap<UUID, BrowseState>();

    private final ApexCore plugin;

    public StaffLogBrowseGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openGlobal(Player viewer, int page) {
        open(viewer, null, null, page);
    }

    public void openForPlayer(Player viewer, OfflinePlayer target, StaffLogType type, int page) {
        open(viewer, target, type, page);
    }

    public void openForType(Player viewer, StaffLogType type, int page) {
        open(viewer, null, type, page);
    }

    private void open(Player viewer, OfflinePlayer target, StaffLogType type, int page) {
        boolean includeSensitive = !plugin.getConfig().getBoolean("staff-logs.admin-requires-admin-perm", true)
                || viewer.hasPermission("apex.admin");

        StaffLogQuery query = new StaffLogQuery()
                .setPage(page)
                .setPageSize(plugin.getStaffLogManager().getPageSize())
                .setIncludeSensitive(includeSensitive);

        if (target != null) {
            query.setPlayerUuid(target.getUniqueId());
        }
        if (type != null) {
            query.setType(type);
        }

        BrowseState state = new BrowseState(target != null ? target.getUniqueId() : null,
                type, page, buildTitle(target, type));
        stateCache.put(viewer.getUniqueId(), state);

        viewer.sendMessage(ChatUtil.color("&7Loading staff logs..."));

        plugin.getStaffLogManager().query(query).thenAccept(result ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!viewer.isOnline()) return;
                    render(viewer, state, result, target);
                }));
    }

    private String buildTitle(OfflinePlayer target, StaffLogType type) {
        if (target != null && type != null) {
            String name = target.getName() == null ? "Unknown" : target.getName();
            return "&8Logs: &f" + name + " &7(" + type.getDisplayName() + ")";
        }
        if (target != null) {
            String name = target.getName() == null ? "Unknown" : target.getName();
            return "&8Logs: &f" + name;
        }
        if (type != null) {
            return "&8Logs: &6" + type.getDisplayName();
        }
        return "&8Logs: &6Recent";
    }

    private void render(Player viewer, BrowseState state,
                        StaffLogManager.StaffLogQueryResult result, OfflinePlayer target) {
        int pageSize = plugin.getStaffLogManager().getPageSize();
        int totalPages = result.getTotalPages(pageSize);
        int validPage = Math.max(1, Math.min(state.page, totalPages));
        state.page = validPage;
        stateCache.put(viewer.getUniqueId(), state);

        String title = state.titleBase + " &7(p" + validPage + "/" + totalPages + ")";
        Inventory inv = Bukkit.createInventory(new BrowseHolder(plugin), 54, ChatUtil.color(title));
        drawBorder(inv, target, state.typeFilter);

        List<StaffLogEntry> entries = result.getEntries();
        if (entries.isEmpty()) {
            ItemStack empty = new ItemStack(Material.BARRIER);
            ItemMeta meta = empty.getItemMeta();
            meta.setDisplayName(ChatUtil.color("&cNo log entries found."));
            meta.setLore(Arrays.asList(ChatUtil.color("&7Try another filter or check back later.")));
            empty.setItemMeta(meta);
            inv.setItem(22, empty);
        } else {
            int slotIdx = 0;
            for (StaffLogEntry entry : entries) {
                if (slotIdx >= INTERIOR_SLOTS.length) break;
                inv.setItem(INTERIOR_SLOTS[slotIdx], buildEntryItem(entry));
                slotIdx++;
            }
        }

        if (validPage > 1) {
            inv.setItem(45, simpleItem(Material.ARROW, "&e&l<- Previous Page",
                    "&7Go to page " + (validPage - 1)));
        }
        inv.setItem(49, simpleItem(Material.BOOK, "&f&lPage " + validPage + " &7/ " + totalPages,
                "&7Total entries: &f" + result.getTotal()));
        if (validPage < totalPages) {
            inv.setItem(53, simpleItem(Material.ARROW, "&e&lNext Page ->",
                    "&7Go to page " + (validPage + 1)));
        }

        inv.setItem(48, simpleItem(Material.BARRIER, "&c&lBack to Hub", "&7Return to audit log menu"));

        viewer.openInventory(inv);
        viewer.playSound(viewer.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    private ItemStack buildEntryItem(StaffLogEntry entry) {
        Material icon = entry.getType() != null ? entry.getType().getIcon() : Material.PAPER;
        ItemStack item = new ItemStack(icon);
        ItemMeta meta = item.getItemMeta();

        String typeName = entry.getType() != null ? entry.getType().getDisplayName() : "Log";
        meta.setDisplayName(ChatUtil.color("&6" + typeName + " &8• &f" + truncate(entry.getSummary(), 42)));

        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color("&7Time: &f" + TIME_FMT.format(new Date(entry.getTimestamp()))));
        if (entry.getActorName() != null) {
            lore.add(ChatUtil.color("&7Actor: &f" + entry.getActorName()));
        }
        if (entry.getTargetName() != null) {
            lore.add(ChatUtil.color("&7Target: &f" + entry.getTargetName()));
        }
        lore.add("");
        lore.add(ChatUtil.color("&7" + truncate(entry.getSummary(), 64)));

        Map<String, Object> details = entry.getDetails();
        if (details != null && !details.isEmpty()) {
            lore.add("");
            int shown = 0;
            for (Map.Entry<String, Object> detail : details.entrySet()) {
                if (shown >= 6) {
                    lore.add(ChatUtil.color("&8..."));
                    break;
                }
                lore.add(ChatUtil.color("&8- &7" + detail.getKey() + ": &f" + truncate(String.valueOf(detail.getValue()), 40)));
                shown++;
            }
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String truncate(String text, int max) {
        if (text == null) return "";
        if (text.length() <= max) return text;
        return text.substring(0, max - 3) + "...";
    }

    private void drawBorder(Inventory inv, OfflinePlayer target, StaffLogType typeFilter) {
        ItemStack dark = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta dm = dark.getItemMeta();
        dm.setDisplayName(" ");
        dark.setItemMeta(dm);

        for (int i = 0; i < inv.getSize(); i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, dark);
            }
        }

        if (target != null) {
            ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
            SkullMeta sm = (SkullMeta) skull.getItemMeta();
            sm.setOwner(target.getName());
            sm.setDisplayName(ChatUtil.color("&b&l" + target.getName()));
            sm.setLore(Arrays.asList(ChatUtil.color("&7Filtered player audit history.")));
            skull.setItemMeta(sm);
            inv.setItem(4, skull);
        } else if (typeFilter != null) {
            inv.setItem(4, simpleItem(typeFilter.getIcon(), "&6&l" + typeFilter.getDisplayName(),
                    "&7Filtered log category."));
        } else {
            inv.setItem(4, simpleItem(Material.BOOK_AND_QUILL, "&6&lServer Audit Logs",
                    "&7Most recent server activity."));
        }
    }

    private static ItemStack simpleItem(Material material, String name, String lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        meta.setLore(Arrays.asList(ChatUtil.color(lore)));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof BrowseHolder)) return;
        e.setCancelled(true);

        if (!(e.getWhoClicked() instanceof Player)) return;
        Player viewer = (Player) e.getWhoClicked();
        BrowseState state = stateCache.get(viewer.getUniqueId());
        if (state == null) return;

        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;

        OfflinePlayer target = state.targetUuid != null
                ? Bukkit.getOfflinePlayer(state.targetUuid) : null;

        if (e.getRawSlot() == 48 && item.getType() == Material.BARRIER) {
            plugin.getStaffLogHubGUI().open(viewer);
            viewer.playSound(viewer.getLocation(), Sound.CLICK, 1f, 1.2f);
            return;
        }

        if (e.getRawSlot() == 45 && item.getType() == Material.ARROW) {
            open(viewer, target, state.typeFilter, state.page - 1);
            viewer.playSound(viewer.getLocation(), Sound.CLICK, 1f, 1.2f);
            return;
        }

        if (e.getRawSlot() == 53 && item.getType() == Material.ARROW) {
            open(viewer, target, state.typeFilter, state.page + 1);
            viewer.playSound(viewer.getLocation(), Sound.CLICK, 1f, 1.2f);
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null || e.getView().getTopInventory() == null) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof BrowseHolder)) return;
        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private static final class BrowseState {
        private final UUID targetUuid;
        private final StaffLogType typeFilter;
        private int page;
        private final String titleBase;

        private BrowseState(UUID targetUuid, StaffLogType typeFilter, int page, String titleBase) {
            this.targetUuid = targetUuid;
            this.typeFilter = typeFilter;
            this.page = page;
            this.titleBase = titleBase;
        }
    }

    private static final class BrowseHolder implements InventoryHolder {
        private final ApexCore plugin;

        private BrowseHolder(ApexCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
