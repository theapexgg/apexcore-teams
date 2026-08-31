package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.GuiTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import gg.theapex.core.managers.StatsManager;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class StatsGUI {

    public static final String TITLE = ChatColor.DARK_GRAY + "APEX Player Stats";

    private static final DecimalFormat DF       = new DecimalFormat("0.00");
    private static final DecimalFormat MONEY_DF = new DecimalFormat("#,###.00");
    private static final boolean       HAS_PAPI = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;

    // -----------------------------------------------------------------------
    // COLOR PALETTE  (centralised — change once, applies everywhere)
    // -----------------------------------------------------------------------
    private static final String C_TITLE   = ChatColor.GOLD + "" + ChatColor.BOLD;
    private static final String C_KEY     = ChatColor.GRAY + "";
    private static final String C_VAL     = ChatColor.WHITE + "";
    private static final String C_POS     = ChatColor.GREEN + "";
    private static final String C_NEG     = ChatColor.RED + "";
    private static final String C_ACCENT  = ChatColor.GOLD + "";
    private static final String C_MUTED   = ChatColor.DARK_GRAY + "";

    // Divider used in every lore block. Kept short so lore stays readable in 1.8 clients.
    private static final String DIV = ChatUtil.color(GuiTypography.DIV);

    // -----------------------------------------------------------------------
    // STATIC CACHED ITEMS
    // -----------------------------------------------------------------------
    private static final ItemStack FILLER_DARK;
    private static final ItemStack FILLER_INNER;
    private static final ItemStack FILLER_ACCENT;

    static {
        // Dark border glass
        FILLER_DARK = makeGlass((short) 15, " ");   // black
        FILLER_INNER = makeGlass((short) 7, " ");   // gray

        // Gold accent glass for corners
        FILLER_ACCENT = makeGlass((short) 4, " ");  // yellow
    }

    private static ItemStack makeGlass(short data, String name) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(name);
        g.setItemMeta(m);
        return g;
    }

    // -----------------------------------------------------------------------

    private final ApexCore plugin;

    public StatsGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    // -----------------------------------------------------------------------
    // OPEN
    //
    // Layout (54 slots):
    //
    //   0  1  2  3  4  5  6  7  8     ← top border
    //   9 10 11 12 13 14 15 16 17     ← skull row
    //  18 19 20 21 22 23 24 25 26     ← stat cards row
    //  27 28 29 30 31 32 33 34 35     ← stat cards row 2
    //  36 37 38 39 40 41 42 43 44     ← bottom border / close
    //  45 46 47 48 49 50 51 52 53     ← footer border
    // -----------------------------------------------------------------------
    public void open(Player viewer, UUID targetId, String targetName) {
        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(targetId, targetName);
        if (data == null) {
            viewer.sendMessage(ChatColor.RED + "Could not load stats for " + targetName + ".");
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        // ── Border fill ──────────────────────────────────────────────────────
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, isBorderSlot(i) ? FILLER_DARK : FILLER_INNER);
        }
        // Gold accent corners
        for (int slot : new int[]{0, 8, 45, 53}) inv.setItem(slot, FILLER_ACCENT);

        // ── Skull (centre top) ───────────────────────────────────────────────
        inv.setItem(13, createSkull(targetId, targetName, data));

        // ── Stat cards ───────────────────────────────────────────────────────
        //  Row 1:  20 · 22 · 24
        inv.setItem(20, createCombatStats(data));
        inv.setItem(22, createDuelStats(data));
        inv.setItem(24, createEventStats(data));

        //  Row 2:  29 · 31 · 33
        inv.setItem(29, createEconomyStats(targetId, data));
        inv.setItem(31, createProgressionStats(data));
        inv.setItem(33, createSocialStats(targetId, data));

        viewer.openInventory(inv);
    }

    private boolean isBorderSlot(int i) {
        int row = i / 9;
        int col = i % 9;
        return row == 0 || row == 5 || col == 0 || col == 8;
    }

    // -----------------------------------------------------------------------
    // SKULL
    // -----------------------------------------------------------------------
    private ItemStack createSkull(UUID targetId, String targetName, PlayerData data) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta  = (SkullMeta) skull.getItemMeta();
        meta.setOwner(targetName);

        String rank    = getRankDisplay(targetId, targetName);
        String expiry  = getTempRankExpiry(targetId, targetName);
        Clan   clan    = plugin.getClanManager().getClanByPlayer(targetId);

        meta.setDisplayName(C_TITLE + targetName + C_MUTED + " | " + rank);

        List<String> lore = new ArrayList<>();
        lore.add(DIV);
        lore.add(kvc("Rank", C_VAL, rank));
        lore.add(kvc("Clan", C_ACCENT, clan != null ? clan.getName() : C_MUTED + "None"));
        lore.add(kvc("Playtime", C_ACCENT, plugin.getRetentionManager().formatTime(data.getPlaytimeSeconds())));
        if (expiry != null) {
            lore.add(kvc("Expires", ChatColor.YELLOW + "", expiry));
        }
        lore.add(DIV);
        lore.add(kvc("Level", C_ACCENT, String.valueOf(data.getProfileLevel()))
                + formatPrestigeBonus(data));
        lore.add(kv("XP", data.getXpIntoCurrentLevel() + C_MUTED + "/" + C_VAL + data.getXpForNextLevel()));
        lore.add(DIV);
        lore.add("");
        lore.add(note("Viewing stats for " + ChatColor.WHITE + targetName));

        meta.setLore(lore);
        skull.setItemMeta(meta);
        return skull;
    }

    // -----------------------------------------------------------------------
    // STAT CARDS
    // -----------------------------------------------------------------------

    /**
     * Convenience builder — keeps card creation DRY.
     * header  = bold gold title line (no DIV needed, added automatically)
     * lines   = key-value pairs built with kv() or raw strings
     */
    private ItemStack card(Material mat, short damage, String title, List<String> lines) {
        ItemStack item = new ItemStack(mat, 1, damage);
        ItemMeta  meta = item.getItemMeta();
        meta.setDisplayName(C_TITLE + title);

        List<String> lore = new ArrayList<>();
        lore.add(DIV);
        lore.addAll(lines);
        lore.add(DIV);

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /** Standard key → value lore line */
    private String kv(String key, String value) {
        return kvc(key, C_VAL, value);
    }

    /** Key → coloured value */
    private String kvc(String key, String color, String value) {
        return ChatUtil.color(GuiTypography.MUTED + "> " + GuiTypography.SUBTITLE + key
                + ApexTypography.SEP_META + color + value);
    }

    private String note(String text) {
        return ChatUtil.color(GuiTypography.note(text));
    }

    private String formatPrestigeBonus(PlayerData data) {
        double hpBonus = data.getPrestigeHealthBonusHearts();
        double damageBonus = data.getPrestigeDamageBonus();
        if (hpBonus <= 0.0D && damageBonus <= 0.0D) return "";
        return C_MUTED + "  (" + C_ACCENT + "+" + formatCompact(hpBonus) + " ❤"
                + C_MUTED + " / " + C_ACCENT + "+" + formatCompact(damageBonus) + "% DMG" + C_MUTED + ")";
    }

    private String formatCompact(double value) {
        return value == (long) value ? String.valueOf((long) value) : DF.format(value);
    }

    // ── Combat ──────────────────────────────────────────────────────────────
    private ItemStack createCombatStats(PlayerData data) {
        List<String> l = new ArrayList<>();
        l.add(kv ("Kills",          String.valueOf(data.getKills())));
        l.add(kvc("Deaths",         C_NEG,    String.valueOf(data.getDeaths())));
        l.add(kvc("K/D Ratio",      C_ACCENT, DF.format(data.getKDR())));
        l.add("");
        l.add(kvc("Kill Streak",    ChatColor.YELLOW + "", String.valueOf(data.getCurrentStreak())));
        l.add(kvc("Best Streak",    C_ACCENT,  String.valueOf(data.getBestStreak())));

        return card(Material.DIAMOND_SWORD, (short) 0,
                "Combat", l);
    }

    // ── Duels ───────────────────────────────────────────────────────────────
    private ItemStack createDuelStats(PlayerData data) {
        List<String> l = new ArrayList<>();
        int total = data.getDuelWins() + data.getDuelLosses();

        if (total == 0) {
            l.add(note("No duel data yet."));
        } else {
            l.add(kvc("Wins",     C_POS,    String.valueOf(data.getDuelWins())));
            l.add(kvc("Losses",   C_NEG,    String.valueOf(data.getDuelLosses())));
            l.add(kvc("Win Rate", C_ACCENT, DF.format(data.getDuelWinRate()) + "%"));
            l.add("");
            l.add(kv ("Total Duels", String.valueOf(total)));
        }

        return card(Material.IRON_SWORD, (short) 0,
                "Duels", l);
    }

    // ── Events ──────────────────────────────────────────────────────────────
    private ItemStack createEventStats(PlayerData data) {
        StatsManager sm = plugin.getStatsManager();
        UUID uuid = data.getUuid();

        int eventWins   = sm.getStat(uuid, "wins");
        int ffaKills    = sm.getStat(uuid, "ffa_kills");
        int tdmKills    = sm.getStat(uuid, "tdm_kills");
        int oitcKills   = sm.getStat(uuid, "oitc_kills");
        int sumoWins    = sm.getStat(uuid, "sumo_wins");

        List<String> l = new ArrayList<>();
        l.add(kvc("Event Wins",  C_ACCENT, String.valueOf(eventWins)));
        l.add(kv ("FFA Kills",   String.valueOf(ffaKills)));
        l.add(kv ("TDM Kills",   String.valueOf(tdmKills)));
        l.add(kv ("OITC Kills",  String.valueOf(oitcKills)));
        l.add(kv ("Sumo Wins",   String.valueOf(sumoWins)));
        l.add(kv ("Relic Wins",  String.valueOf(sm.getStat(uuid, "relic_wins"))));
        l.add(kv ("HG Wins",     String.valueOf(sm.getStat(uuid, "hungergames_wins"))));
        l.add("");
        l.add(kvc("Bounties",    C_ACCENT, String.valueOf(data.getBountiesClaimedCount())));
        l.add(kvc("Bounty $",    C_POS,    "$" + MONEY_DF.format(data.getTotalBountyEarned())));

        return card(Material.NETHER_STAR, (short) 0,
                "Events", l);
    }

    // ── Economy ─────────────────────────────────────────────────────────────
    private ItemStack createEconomyStats(UUID targetId, PlayerData data) {
        double balance   = plugin.getEconomyManager().getBalance(Bukkit.getOfflinePlayer(targetId));
        double cfProfit  = data.getCfProfit();
        String profitCol = cfProfit >= 0 ? C_POS : C_NEG;

        List<String> l = new ArrayList<>();
        l.add(kvc("Balance",        C_POS,    "$" + MONEY_DF.format(balance)));
        l.add("");
        l.add(kvc("CF Wins",        C_POS,    String.valueOf(data.getCfWins())));
        l.add(kvc("CF Losses",      C_NEG,    String.valueOf(data.getCfLosses())));
        l.add(kvc("CF Profit",      profitCol,"$" + MONEY_DF.format(cfProfit)));

        int creditCards = gg.theapex.core.managers.TebexGiftCardManager.activeCount(data);
        if (creditCards > 0) {
            double remaining = gg.theapex.core.managers.TebexGiftCardManager.activeRemainingTotal(data);
            l.add("");
            l.add(kvc("Store Credit", C_ACCENT,
                    creditCards + " card(s) · $" + MONEY_DF.format(remaining)));
            l.add(note("View codes: /giftcard"));
        }

        return card(Material.GOLD_INGOT, (short) 0,
                "Economy", l);
    }

    // ── Progression ─────────────────────────────────────────────────────────
    private ItemStack createProgressionStats(PlayerData data) {
        List<String> l = new ArrayList<>();
        l.add(kvc("Level",    C_ACCENT, String.valueOf(data.getProfileLevel())));
        l.add(kv ("XP",       data.getXpIntoCurrentLevel() + C_MUTED + " / " + C_VAL + data.getXpForNextLevel()));
        l.add("");
        l.add(C_MUTED + "  ┃ " + ChatColor.translateAlternateColorCodes('&', data.getProgressBar()));
        l.add(kvc("Progress", C_ACCENT, data.getProgressPercent()));

        return card(Material.EXP_BOTTLE, (short) 0,
                "Progression", l);
    }

    // ── Social (clan detail card) ────────────────────────────────────────────
    private ItemStack createSocialStats(UUID targetId, PlayerData data) {
        Clan   clan     = plugin.getClanManager().getClanByPlayer(targetId);
        String clanName = clan != null ? clan.getName()                    : C_MUTED + "None";
        String clanRole = clan != null ? getClanRole(clan, targetId)       : C_MUTED + "—";
        String clanSize = clan != null ? clan.getMembers().size() + " members" : C_MUTED + "—";

        List<String> l = new ArrayList<>();
        l.add(kvc("Clan",     C_ACCENT, clanName));
        l.add(kv ("Role",     clanRole));
        l.add(kv ("Size",     clanSize));

        return card(Material.BOOK, (short) 0,
                "Social", l);
    }

    /** Returns a formatted role string for the player within their clan. */
    private String getClanRole(Clan clan, UUID targetId) {
        if (clan.getLeader().equals(targetId)) return C_ACCENT + "Owner";
        return C_VAL + "Member";
    }

    // -----------------------------------------------------------------------
    // RANK HELPERS
    // -----------------------------------------------------------------------
    private String getRankDisplay(UUID targetId, String targetName) {
        Player online = Bukkit.getPlayer(targetId);
        if (online != null && HAS_PAPI) {
            String highest = PlaceholderAPI.setPlaceholders(online, "%luckperms_highest_group_by_weight%");
            if (highest != null && !highest.isEmpty()) return formatRank(highest);
        }

        String primary = getPrimaryGroup(Bukkit.getOfflinePlayer(targetId));
        if (primary != null && !primary.isEmpty()) return formatRank(primary);
        return ChatColor.GRAY + "Player";
    }

    private String getTempRankExpiry(UUID targetId, String targetName) {
        Player online = Bukkit.getPlayer(targetId);
        if (online == null || !HAS_PAPI) return null;
        String group  = PlaceholderAPI.setPlaceholders(online, "%luckperms_highest_group_by_weight%");
        if (group.isEmpty()) return null;
        String expiry = PlaceholderAPI.setPlaceholders(online, "%luckperms_inherited_group_expiry_time_" + group + "%");
        return !expiry.isEmpty() && !expiry.equals(group) ? expiry : null;
    }

    private String getPrimaryGroup(OfflinePlayer target) {
        Object perm = permissionProvider();
        if (perm == null) return null;
        try {
            return (String) perm.getClass().getMethod("getPrimaryGroup", String.class, OfflinePlayer.class).invoke(perm, null, target);
        } catch (Throwable ignored) {}
        Player p = target.getPlayer();
        if (p != null) {
            try {
                return (String) perm.getClass().getMethod("getPrimaryGroup", Player.class).invoke(perm, p);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private Object permissionProvider() {
        try {
            Class<?> permClass = Class.forName("net.milkbowl.vault.permission.Permission");
            Object rsp = Bukkit.getServicesManager().getRegistration(permClass);
            if (rsp == null) return null;
            return rsp.getClass().getMethod("getProvider").invoke(rsp);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String formatRank(String raw) {
        switch (raw.toLowerCase()) {
            case "warrior":  return ChatColor.GREEN        + "Warrior";
            case "vanguard": return ChatColor.AQUA         + "Vanguard";
            case "serpent":  return ChatColor.LIGHT_PURPLE + "Serpent";
            case "apex":     return ChatColor.GOLD         + "APEX";
            case "owner":    return ChatColor.DARK_RED     + "Manager";
            case "admin":    return ChatColor.RED          + "Admin";
            case "mod":      return ChatColor.DARK_GREEN   + "Moderator";
            default:
                String r = raw.toLowerCase();
                return ChatColor.GRAY + r.substring(0, 1).toUpperCase() + r.substring(1);
        }
    }
}
