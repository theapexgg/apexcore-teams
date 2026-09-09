package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.managers.TeamSprintManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTypography;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Roster ranking by credited Team Points from point history.
 * Any member of the team can open it. Season / Weekly toggle matches {@link ClanTopGUI}.
 */
public class ClanContributionsGUI {

    public static final String TITLE = ChatUtil.color("&8&lTHE APEX &8» &6Contributors");

    public enum Mode {
        SEASON,
        WEEKLY
    }

    public static final int SLOT_FILTER = 45;
    public static final int SLOT_INFO = 49;
    public static final int SLOT_REMAINDER = 53;

    /** Content slots for ranked heads (skip frame). */
    private static final int[] MEMBER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private static final DecimalFormat DF = new DecimalFormat("#,##0.##",
            DecimalFormatSymbols.getInstance(Locale.US));

    public static final class Holder implements InventoryHolder {
        private final String clanId;
        private final Mode mode;

        public Holder(String clanId, Mode mode) {
            this.clanId = clanId;
            this.mode = mode != null ? mode : Mode.SEASON;
        }

        public String getClanId() {
            return clanId;
        }

        public Mode getMode() {
            return mode;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static Mode toggleMode(Mode current) {
        return current == Mode.WEEKLY ? Mode.SEASON : Mode.WEEKLY;
    }

    /**
     * Opens the contributions GUI. Caller should already verify the viewer is on this roster.
     * Re-checks membership before opening (left / kicked with the chest still open).
     */
    public static void open(Player viewer, Clan clan, Mode mode) {
        if (viewer == null || clan == null) return;
        if (clan.getRole(viewer.getUniqueId()) == null) {
            viewer.sendMessage(ChatUtil.color("&cX &7Your team only."));
            viewer.closeInventory();
            return;
        }
        if (mode == null) mode = Mode.WEEKLY;

        ApexCore plugin = ApexCore.getInstance();
        if (plugin == null || plugin.getClanManager() == null) return;

        long sinceEpochMs = 0L;
        if (mode == Mode.WEEKLY) {
            TeamSprintManager sprint = plugin.getTeamSprintManager();
            if (sprint != null) {
                sinceEpochMs = sprint.getCurrentEpochMs();
            }
        }

        ClanManager.MemberPointSummary summary =
                plugin.getClanManager().summarizeMemberPointHistory(clan, sinceEpochMs,
                        mode == Mode.WEEKLY);

        Holder holder = new Holder(clan.getId(), mode);
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE);
        fillFrame(inv);
        headerItem(inv, mode, clan);
        filterButton(inv, mode);
        remainderItem(inv, summary.getSystemRemainder());
        placeMembers(inv, clan, summary);

        viewer.openInventory(inv);
    }

    public static void open(Player viewer, Clan clan) {
        open(viewer, clan, Mode.WEEKLY);
    }

    private static void fillFrame(Inventory inv) {
        ItemStack edge = pane((short) 15);
        ItemStack inner = pane((short) 8);
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, inner);
        }
        int[] edges = {
                0, 1, 2, 3, 5, 6, 7, 8,
                9, 17,
                18, 26,
                27, 35,
                36, 44,
                46, 47, 48, 50, 51, 52
        };
        for (int s : edges) {
            inv.setItem(s, edge);
        }
    }

    private static ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    private static void headerItem(Inventory inv, Mode mode, Clan clan) {
        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color(GuiTypography.DIV));
        if (mode == Mode.WEEKLY) {
            lore.add(ChatUtil.color("&7Who brought in &bweekly &7Team Points."));
            lore.add(ChatUtil.color("&7Same week as &f/team top &7weekly."));
        } else {
            lore.add(ChatUtil.color("&7Who brought in &6season &7Team Points."));
        }
        lore.add("");
        lore.add(ChatUtil.color("&7Outpost ticks and staff edits"));
        lore.add(ChatUtil.color("&7aren't on a player."));
        lore.add(ChatUtil.color(GuiTypography.DIV));

        String name = mode == Mode.WEEKLY
                ? "&b&lWeekly &8» &f" + clan.getName()
                : "&6&lSeason &8» &f" + clan.getName();
        inv.setItem(4, new ItemBuilder(Material.GOLD_INGOT)
                .setName(name)
                .setLore(lore)
                .addGlow()
                .build());
    }

    private static void filterButton(Inventory inv, Mode mode) {
        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color(GuiTypography.DIV));
        lore.add(ChatUtil.color("&7Click to switch."));
        lore.add("");
        lore.add(ChatUtil.color((mode == Mode.SEASON ? "&a> " : "&8> ") + "&6Season"));
        lore.add(ChatUtil.color((mode == Mode.WEEKLY ? "&a> " : "&8> ") + "&bWeekly"));
        lore.add(ChatUtil.color(GuiTypography.DIV));

        inv.setItem(SLOT_FILTER, new ItemBuilder(Material.HOPPER)
                .setName("&e&lFilter &8» &f" + (mode == Mode.WEEKLY ? "&bWeekly" : "&6Season"))
                .setLore(lore)
                .addGlow()
                .build());
    }

    private static void remainderItem(Inventory inv, double remainder) {
        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color(GuiTypography.DIV));
        lore.add(ChatUtil.color("&7Outpost drips, hold ticks,"));
        lore.add(ChatUtil.color("&7staff edits, and old names."));
        lore.add("");
        lore.add(ChatUtil.color("&6" + DF.format(remainder) + " &7Team Points"));
        lore.add(ChatUtil.color(GuiTypography.DIV));

        inv.setItem(SLOT_REMAINDER, new ItemBuilder(Material.CHEST)
                .setName("&e&lTeam awards")
                .setLore(lore)
                .build());
        inv.setItem(SLOT_INFO, new ItemBuilder(Material.NETHER_STAR)
                .setName("&6&lContributors")
                .setLore(
                        ChatUtil.color(GuiTypography.DIV),
                        ChatUtil.color("&7Ranked by credited Team Points."),
                        ChatUtil.color("&7Zeros stay on the list."),
                        ChatUtil.color(GuiTypography.DIV)
                )
                .setGlowing(true)
                .build());
    }

    private static void placeMembers(Inventory inv, Clan clan, ClanManager.MemberPointSummary summary) {
        List<UUID> ranked = new ArrayList<UUID>(clan.getMembers().keySet());
        final Map<UUID, Double> byMember = summary.getByMember();
        Collections.sort(ranked, new Comparator<UUID>() {
            @Override
            public int compare(UUID a, UUID b) {
                double pa = byMember.containsKey(a) ? byMember.get(a) : 0D;
                double pb = byMember.containsKey(b) ? byMember.get(b) : 0D;
                int cmp = Double.compare(pb, pa);
                if (cmp != 0) return cmp;
                String na = resolveName(clan, a);
                String nb = resolveName(clan, b);
                return na.compareToIgnoreCase(nb);
            }
        });

        double credited = summary.getMemberCreditedTotal();
        int limit = Math.min(ranked.size(), MEMBER_SLOTS.length);
        for (int i = 0; i < limit; i++) {
            UUID id = ranked.get(i);
            int rank = i + 1;
            double pts = summary.getMember(id);
            inv.setItem(MEMBER_SLOTS[i], memberSkull(clan, id, rank, pts, credited));
        }
    }

    private static ItemStack memberSkull(Clan clan, UUID id, int rank, double pts, double creditedTotal) {
        String name = resolveName(clan, id);
        ClanRole role = clan.getRole(id);
        String roleLabel = role != null ? role.name() : "MEMBER";
        if ("RECRUIT".equals(roleLabel)) roleLabel = "MEMBER";

        String pctLine;
        if (creditedTotal > 0D && pts > 0D) {
            double pct = (pts / creditedTotal) * 100.0;
            pctLine = "&7Share &8» &f" + String.format(Locale.US, "%.0f", pct) + "%";
        } else {
            pctLine = "&7Share &8» &8—";
        }

        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color(GuiTypography.DIV));
        lore.add(ChatUtil.color("&7Rank &8» &e#" + rank));
        lore.add(ChatUtil.color("&7Role &8» &f" + roleLabel.charAt(0)
                + roleLabel.substring(1).toLowerCase(Locale.ENGLISH)));
        lore.add("");
        lore.add(ChatUtil.color("&6" + DF.format(pts) + " &7Team Points"));
        lore.add(ChatUtil.color(pctLine));
        lore.add(ChatUtil.color(GuiTypography.DIV));

        String rankColor = rank == 1 ? "&6" : (rank == 2 ? "&f" : (rank == 3 ? "&e" : "&7"));
        return new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                .setSkullOwner(name)
                .setName(rankColor + "#" + rank + " &f" + name)
                .setLore(lore)
                .build();
    }

    private static String resolveName(Clan clan, UUID id) {
        String cached = clan.getCachedMemberName(id);
        if (cached != null && !cached.isEmpty()) return cached;
        Player online = Bukkit.getPlayer(id);
        if (online != null) return online.getName();
        return "Unknown";
    }
}
