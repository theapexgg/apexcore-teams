package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.StatsManager;
import gg.theapex.core.managers.TebexGiftCardManager;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTypography;
import gg.theapex.core.utils.ItemBuilder;
import gg.theapex.core.utils.RankDisplay;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Player-facing {@code /stats [player]} chest.
 */
public class StatsGUI implements Listener {

    public static final String TITLE = ChatUtil.color("&8Stats");

    private static final int SLOT_BOARDS = 49;

    private static final DecimalFormat INT = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US));
    private static final DecimalFormat KD = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.US));
    private static final boolean HAS_PAPI = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;

    private final ApexCore plugin;

    public StatsGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player viewer, UUID targetId, String targetName) {
        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(targetId, targetName);
        if (data == null) {
            viewer.sendMessage(ApexTypography.channelLine("STATS",
                    "&cCould not load stats for &f" + targetName + "&c."));
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 54, TITLE);
        fillBorder(inv);

        inv.setItem(4, createSkull(viewer, targetId, targetName, data));
        inv.setItem(20, createCombatStats(data));
        inv.setItem(22, createDuelStats(data));
        inv.setItem(24, createEventStats(data));
        inv.setItem(29, createEconomyStats(targetId, data));
        inv.setItem(31, createLevelStats(data));
        inv.setItem(33, createTeamStats(targetId));
        inv.setItem(SLOT_BOARDS, createLeaderboardsTile());

        viewer.openInventory(inv);
        viewer.playSound(viewer.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.2f);
    }

    private void fillBorder(Inventory inv) {
        ItemStack gold = pane((short) 1);
        ItemStack dark = pane((short) 15);
        for (int i = 0; i < 9; i++) inv.setItem(i, gold);
        for (int i = 45; i < 54; i++) inv.setItem(i, gold);
        for (int i = 9; i < 45; i += 9) inv.setItem(i, dark);
        for (int i = 17; i < 54; i += 9) inv.setItem(i, dark);
    }

    private ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    private ItemStack createSkull(Player viewer, UUID targetId, String targetName, PlayerData data) {
        String rank = getRankDisplay(targetId);
        String expiry = getTempRankExpiry(targetId);
        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(targetId) : null;
        String playtime = plugin.getRetentionManager() != null
                ? plugin.getRetentionManager().formatTime(data.getPlaytimeSeconds()) : "0m";

        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.row("Rank", rank));
        lore.add(GuiTypography.row("Team", clan != null ? "&f" + clan.getName() : "&8None"));
        lore.add(GuiTypography.row("Playtime", playtime));
        if (expiry != null) {
            lore.add(GuiTypography.row("Expires", "&e" + expiry));
        }
        lore.add(GuiTypography.DIV);
        if (!viewer.getUniqueId().equals(targetId)) {
            lore.add(GuiTypography.note("Viewing &f" + targetName));
        }

        return new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                .setSkullOwner(targetName)
                .setName(GuiTypography.TITLE + targetName)
                .setLore(lore)
                .build();
    }

    private ItemStack createCombatStats(PlayerData data) {
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.row("Kills", INT.format(data.getKills())));
        lore.add(GuiTypography.row("Deaths", "&c" + INT.format(data.getDeaths())));
        lore.add(GuiTypography.row("K/D", "&6" + KD.format(data.getKDR())));
        lore.add("");
        lore.add(GuiTypography.row("Streak", "&e" + INT.format(data.getCurrentStreak())));
        lore.add(GuiTypography.row("Best", INT.format(data.getBestStreak())));
        lore.add(GuiTypography.DIV);
        return card(Material.DIAMOND_SWORD, "Combat", lore);
    }

    private ItemStack createDuelStats(PlayerData data) {
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        int total = data.getDuelWins() + data.getDuelLosses();
        if (total == 0) {
            lore.add(GuiTypography.note("No duels yet."));
        } else {
            lore.add(GuiTypography.row("Wins", "&a" + INT.format(data.getDuelWins())));
            lore.add(GuiTypography.row("Losses", "&c" + INT.format(data.getDuelLosses())));
            lore.add(GuiTypography.row("Win Rate", "&6" + KD.format(data.getDuelWinRate()) + "%"));
            lore.add(GuiTypography.row("Total", INT.format(total)));
        }
        lore.add(GuiTypography.DIV);
        return card(Material.IRON_SWORD, "Duels", lore);
    }

    private ItemStack createEventStats(PlayerData data) {
        StatsManager sm = plugin.getStatsManager();
        UUID uuid = data.getUuid();
        int wins = sm != null ? sm.getStat(uuid, "wins") : 0;
        int ffa = sm != null ? sm.getStat(uuid, "ffa_kills") : 0;
        int tdm = sm != null ? sm.getStat(uuid, "tdm_kills") : 0;
        int oitc = sm != null ? sm.getStat(uuid, "oitc_kills") : 0;

        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.row("Wins", "&6" + INT.format(wins)));
        lore.add(GuiTypography.row("FFA / TDM / OITC",
                INT.format(ffa) + " / " + INT.format(tdm) + " / " + INT.format(oitc)));
        lore.add(GuiTypography.row("Bounties", INT.format(data.getBountiesClaimedCount())
                + ApexTypography.SEP_META + ApexTypography.money(data.getTotalBountyEarned())));
        lore.add("");
        lore.add(GuiTypography.note("Full records: &f/event stats"));
        lore.add(GuiTypography.DIV);
        return new ItemBuilder(Material.NETHER_STAR)
                .setName(GuiTypography.TITLE + "Events")
                .setLore(lore)
                .build();
    }

    private ItemStack createEconomyStats(UUID targetId, PlayerData data) {
        double balance = plugin.getEconomyManager() != null
                ? plugin.getEconomyManager().getBalance(Bukkit.getOfflinePlayer(targetId)) : 0.0D;
        double cfProfit = data.getCfProfit();
        String profitCol = cfProfit >= 0 ? "&a" : "&c";

        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.row("Balance", ApexTypography.money(balance)));
        lore.add("");
        lore.add(GuiTypography.row("CF Wins", "&a" + INT.format(data.getCfWins())));
        lore.add(GuiTypography.row("CF Losses", "&c" + INT.format(data.getCfLosses())));
        lore.add(GuiTypography.row("CF Profit", profitCol + ApexTypography.moneyPlain(cfProfit)));

        int creditCards = TebexGiftCardManager.activeCount(data);
        if (creditCards > 0) {
            double remaining = TebexGiftCardManager.activeRemainingTotal(data);
            lore.add("");
            lore.add(GuiTypography.row("Store Credit",
                    creditCards + (creditCards == 1 ? " card" : " cards")
                            + ApexTypography.SEP_META + ApexTypography.money(remaining)));
            lore.add(GuiTypography.note("Codes: &f/giftcard"));
        }

        lore.add(GuiTypography.DIV);
        return new ItemBuilder(Material.GOLD_INGOT)
                .setName(GuiTypography.TITLE + "Economy")
                .setLore(lore)
                .build();
    }

    private ItemStack createLevelStats(PlayerData data) {
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.row("Level", "&6" + data.getProfileLevel()));
        lore.add(GuiTypography.row("XP", INT.format(data.getXpIntoCurrentLevel())
                + "&8 / &f" + INT.format(data.getXpForNextLevel())));
        lore.add(GuiTypography.row("Progress", "&6" + data.getProgressPercent()));
        lore.add("  " + data.getProgressBar());
        String prestige = formatPrestigeBonus(data);
        if (prestige != null) {
            lore.add(GuiTypography.row("Prestige", prestige));
        }
        lore.add(GuiTypography.DIV);
        return new ItemBuilder(Material.EXP_BOTTLE)
                .setName(GuiTypography.TITLE + "Level")
                .setLore(lore)
                .build();
    }

    private ItemStack createTeamStats(UUID targetId) {
        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(targetId) : null;

        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        if (clan == null) {
            lore.add(GuiTypography.note("No team."));
        } else {
            lore.add(GuiTypography.row("Team", "&f" + clan.getName()));
            lore.add(GuiTypography.row("Role", teamRole(clan, targetId)));
            lore.add(GuiTypography.row("Size", clan.getMembers().size()
                    + (clan.getMembers().size() == 1 ? " member" : " members")));
        }
        lore.add(GuiTypography.DIV);
        return new ItemBuilder(Material.BOOK)
                .setName(GuiTypography.TITLE + "Team")
                .setLore(lore)
                .build();
    }

    private ItemStack createLeaderboardsTile() {
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.note("Kills, K/D, streak, targets."));
        lore.add(GuiTypography.note("Click or use &f/stats top&7."));
        lore.add(GuiTypography.DIV);
        return new ItemBuilder(Material.MAP)
                .setName(GuiTypography.TITLE + "Leaderboards")
                .setLore(lore)
                .build();
    }

    private ItemStack card(Material mat, String title, List<String> lore) {
        return new ItemBuilder(mat)
                .setName(GuiTypography.TITLE + title)
                .setLore(lore)
                .addItemFlag(ItemFlag.HIDE_ATTRIBUTES)
                .build();
    }

    private String formatPrestigeBonus(PlayerData data) {
        double hpBonus = data.getPrestigeHealthBonusHearts();
        double damageBonus = data.getPrestigeDamageBonus();
        if (hpBonus <= 0.0D && damageBonus <= 0.0D) return null;
        return "+" + formatPrestigeStat(hpBonus) + " HP"
                + ApexTypography.SEP_META + "+" + formatPrestigeStat(damageBonus) + "% DMG";
    }

    private String formatPrestigeStat(double value) {
        if (value == (long) value) return String.valueOf((long) value);
        return String.format(Locale.US, "%.1f", value);
    }

    private String teamRole(Clan clan, UUID targetId) {
        ClanRole role = clan.getRole(targetId);
        if (role == ClanRole.LEADER) return "&6Leader";
        if (role == ClanRole.CAPTAIN) return "&eCaptain";
        return "Member";
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView() == null || e.getView().getTitle() == null) return;
        if (!TITLE.equals(e.getView().getTitle())) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (e.getClickedInventory() == null) return;
        if (e.getRawSlot() != SLOT_BOARDS) return;

        final Player p = (Player) e.getWhoClicked();
        p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                plugin.getLeaderboardGUI().openMainMenu(p);
            }
        });
    }

    private String getRankDisplay(UUID targetId) {
        return RankDisplay.formatFor(plugin, targetId);
    }

    private String getTempRankExpiry(UUID targetId) {
        Player online = Bukkit.getPlayer(targetId);
        if (online == null || !HAS_PAPI) return null;
        String group = PlaceholderAPI.setPlaceholders(online, "%luckperms_highest_group_by_weight%");
        if (group == null || group.isEmpty()) return null;
        String expiry = PlaceholderAPI.setPlaceholders(online, "%luckperms_inherited_group_expiry_time_" + group + "%");
        return expiry != null && !expiry.isEmpty() && !expiry.equals(group) ? expiry : null;
    }
}
