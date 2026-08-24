package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Paginated staff viewer for a team's point history.
 */
public class ClanPointHistoryGUI implements Listener {

    private static final int PAGE_SIZE = 28;
    private static final int SLOT_PREV = 45;
    private static final int SLOT_INFO = 49;
    private static final int SLOT_BACK = 48;
    private static final int SLOT_NEXT = 53;

    public static final class HistoryHolder implements InventoryHolder {
        private final String clanId;
        private final int page;
        private final String sourceFilter;

        public HistoryHolder(String clanId, int page, String sourceFilter) {
            this.clanId = clanId;
            this.page = page;
            this.sourceFilter = sourceFilter;
        }

        public String getClanId() {
            return clanId;
        }

        public int getPage() {
            return page;
        }

        public String getSourceFilter() {
            return sourceFilter;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class BreakdownHolder implements InventoryHolder {
        private final String clanId;

        public BreakdownHolder(String clanId) {
            this.clanId = clanId;
        }

        public String getClanId() {
            return clanId;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final ApexCore plugin;

    public ClanPointHistoryGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player staff, Clan clan, int page) {
        open(staff, clan, page, null);
    }

    public void open(Player staff, Clan clan, int page, String sourceFilter) {
        if (page < 1) page = 1;
        ClanManager cm = plugin.getClanManager();
        int totalPages = cm.getPointHistoryPageCount(clan, PAGE_SIZE, sourceFilter);
        if (page > totalPages) page = totalPages;

        Inventory inv = Bukkit.createInventory(
                new HistoryHolder(clan.getId(), page, sourceFilter),
                54,
                GuiTitles.action("POINT HISTORY", clan.getName()));

        ItemStack filler = glass((short) 15);
        for (int i = 0; i < 54; i++) inv.setItem(i, filler);

        List<String> entries = cm.getPointHistoryPage(clan, page, PAGE_SIZE, sourceFilter);
        int totalEntries = 0;
        if (clan.getPointHistory() != null) {
            if (sourceFilter == null || sourceFilter.isEmpty()) {
                totalEntries = clan.getPointHistory().size();
            } else {
                totalEntries = cm.getPointHistoryPage(clan, 1, Integer.MAX_VALUE, sourceFilter).size();
            }
        }
        for (int i = 0; i < entries.size() && i < PAGE_SIZE; i++) {
            String entry = entries.get(i);
            String[] parts = Clan.parsePointHistoryEntry(entry);
            String source = parts != null && parts.length > 1 ? parts[1] : "?";
            String applied = parts != null && parts.length > 3 ? parts[3] : "?";
            List<String> lore = new ArrayList<String>();
            lore.add(cc("&7" + ClanManager.formatPointHistoryLine(entry)));
            if (parts != null && parts.length > 5 && parts[5] != null && !parts[5].isEmpty()) {
                lore.add(cc("&8Detail: &7" + parts[5]));
            }
            inv.setItem(i, makeItem(Material.PAPER,
                    cc("&6" + source + " &8- &e" + applied + " CP"), lore));
        }

        if (page > 1) {
            inv.setItem(SLOT_PREV, makeItem(Material.ARROW, cc("&ePrevious Page"),
                    Collections.singletonList(cc("&7Page " + (page - 1)))));
        }
        inv.setItem(SLOT_INFO, makeItem(Material.BOOK,
                cc("&6&l" + clan.getName()),
                Arrays.asList(
                        cc("&7Board: &e" + plugin.getClanManager().formatBoardPoints(clan)),
                        cc("&7Earned: &e" + ClanManager.formatClanPoints(clan.getPoints())),
                        cc("&7Entries: &f" + totalEntries + " &8(newest first)"),
                        cc("&7Page &f" + page + "&7/&f" + totalPages))));
        inv.setItem(SLOT_BACK, makeItem(Material.BARRIER, cc("&cBack to Inspect"),
                Collections.singletonList(cc("&7Return to team admin panel."))));
        if (page < totalPages) {
            inv.setItem(SLOT_NEXT, makeItem(Material.ARROW, cc("&eNext Page"),
                    Collections.singletonList(cc("&7Page " + (page + 1)))));
        }

        staff.openInventory(inv);
    }

    public void openBreakdown(Player staff, Clan clan) {
        Inventory inv = Bukkit.createInventory(
                new BreakdownHolder(clan.getId()),
                54,
                GuiTitles.action("POINT BREAKDOWN", clan.getName()));

        ItemStack filler = glass((short) 7);
        for (int i = 0; i < 54; i++) inv.setItem(i, filler);

        Map<String, Double> totals = plugin.getClanManager().summarizePointHistory(clan);
        double net = 0;
        for (Double v : totals.values()) {
            if (v != null) net += v;
        }
        double current = clan.getPoints();
        boolean mismatch = Math.abs(current - net) >= 0.05;

        List<String> infoLore = new ArrayList<String>();
        infoLore.add(cc("&7Board: &e" + plugin.getClanManager().formatBoardPoints(clan)));
        infoLore.add(cc("&7Earned: &e" + ClanManager.formatClanPoints(current)));
        infoLore.add(cc("&7Net from history: &e" + ClanManager.formatClanPoints(net)));
        if (mismatch) {
            infoLore.add(cc("&8Pre-audit / season balance"));
            infoLore.add(cc("&8not fully covered by this trail."));
        }
        inv.setItem(4, makeItem(Material.BOOK, cc("&6&l" + clan.getName()), infoLore));

        int slot = 10;
        if (totals.isEmpty()) {
            inv.setItem(22, makeItem(Material.BARRIER, cc("&7No point history"),
                    Collections.singletonList(cc("&7No audited point changes yet."))));
        } else {
            for (Map.Entry<String, Double> e : totals.entrySet()) {
                if (slot > 34) break;
                double val = e.getValue();
                ChatColor color = val >= 0 ? ChatColor.GOLD : ChatColor.RED;
                inv.setItem(slot++, makeItem(Material.GOLD_NUGGET,
                        cc("&6" + e.getKey()),
                        Collections.singletonList(color + ClanManager.formatClanPoints(val) + " CP total")));
            }
        }

        inv.setItem(49, makeItem(Material.BARRIER, cc("&cBack to Inspect"),
                Collections.singletonList(cc("&7Return to team admin panel."))));

        staff.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        InventoryHolder holder = e.getInventory().getHolder();
        if (!(holder instanceof HistoryHolder) && !(holder instanceof BreakdownHolder)) return;

        e.setCancelled(true);
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;
        if (!staff.hasPermission("apex.admin")) return;

        if (holder instanceof BreakdownHolder) {
            if (e.getRawSlot() == 49) {
                Clan clan = plugin.getClanManager().getClanById(((BreakdownHolder) holder).getClanId());
                if (clan != null) {
                    if (plugin.getClanAdminGUI() != null) {
                        plugin.getClanAdminGUI().open(staff, clan);
                    } else {
                        new ClanAdminGUI(plugin).open(staff, clan);
                    }
                }
            }
            return;
        }

        HistoryHolder history = (HistoryHolder) holder;
        Clan clan = plugin.getClanManager().getClanById(history.getClanId());
        if (clan == null) {
            staff.closeInventory();
            return;
        }

        int slot = e.getRawSlot();
        if (slot == SLOT_PREV) {
            open(staff, clan, history.getPage() - 1, history.getSourceFilter());
        } else if (slot == SLOT_NEXT) {
            open(staff, clan, history.getPage() + 1, history.getSourceFilter());
        } else if (slot == SLOT_BACK) {
            if (plugin.getClanAdminGUI() != null) {
                plugin.getClanAdminGUI().open(staff, clan);
            } else {
                new ClanAdminGUI(plugin).open(staff, clan);
            }
        }
    }

    private ItemStack makeItem(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack glass(short data) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(" ");
        g.setItemMeta(m);
        return g;
    }

    private String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
