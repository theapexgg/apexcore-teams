package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ClanTopCache;
import gg.theapex.core.managers.SeriesManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTypography;
import gg.theapex.core.utils.ItemBuilder;
import gg.theapex.core.utils.SkullTextureUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Series era team leaderboard — the week's Series board plus the last Sunday
 * final. Team Points are gone; the board is series wins and round diff.
 * Title must stay in sync with {@link #TITLE}.
 */
public class ClanTopGUI {

    public static final String TITLE = ChatUtil.color("&8&lTHE APEX &8» &6Team Standings");

    public enum Mode {
        SERIES,
        SUNDAY,
        CREDIT
    }

    private static final DecimalFormat DF_KDR = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.US));

    private static final int SLOT_HEADER = 4;
    private static final int[] PODIUM = {11, 13, 15}; // #2, #1, #3
    private static final int[] STANDINGS = {28, 29, 30, 31, 32, 33, 34}; // #4–#10
    private static final int SLOT_INFO = 49;
    public static final int SLOT_FILTER = 45;

    private static final Map<UUID, Mode> LAST_MODE = new HashMap<>();

    public static void open(Player p) {
        Mode mode = LAST_MODE.getOrDefault(p.getUniqueId(), Mode.SERIES);
        open(p, mode);
    }

    public static void open(Player p, Mode mode) {
        if (mode == null) mode = Mode.SERIES;
        LAST_MODE.put(p.getUniqueId(), mode);

        Holder holder = new Holder(mode);
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE);

        fillFrame(inv);
        headerItem(inv, mode);
        infoPanel(inv, mode);
        filterButton(inv, mode);

        List<ClanTopCache.CachedClan> top = ClanTopCache.getTop(mode);

        int[] podiumRank = {2, 1, 3};
        for (int i = 0; i < PODIUM.length; i++) {
            placeCachedSkull(inv, PODIUM[i], top, podiumRank[i], true);
        }
        for (int i = 0; i < STANDINGS.length; i++) {
            placeCachedSkull(inv, STANDINGS[i], top, 4 + i, false);
        }

        p.openInventory(inv);
    }

    public static Mode toggleMode(Mode current) {
        if (current == Mode.SERIES) return Mode.SUNDAY;
        if (current == Mode.SUNDAY) return Mode.CREDIT;
        return Mode.SERIES;
    }

    private static SeriesManager series() {
        ApexCore core = ApexCore.getInstance();
        return core == null ? null : core.getSeriesManager();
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
                36, 37, 38, 39, 41, 42, 43, 44,
                46, 47, 48, 50, 51, 52, 53
        };
        for (int s : edges) {
            inv.setItem(s, edge);
        }
    }

    private static ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    private static void headerItem(Inventory inv, Mode mode) {
        SeriesManager sm = series();
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8Season 4 — Series"));
        lore.add("");
        if (mode == Mode.SERIES) {
            lore.add(ChatUtil.color("&7This week's board — &fseries wins&7,"));
            lore.add(ChatUtil.color("&7then &fround diff&7, then head-to-head."));
            lore.add(ChatUtil.color("&7Board closes Saturday night."));
        } else if (mode == Mode.SUNDAY) {
            lore.add(ChatUtil.color("&7Last Sunday's podium."));
            if (sm != null) {
                lore.add(ChatUtil.color("&7Next: &f" + ChatUtil.color("&7" + sm.formatSundayLabel())));
            }
        } else {
            lore.add(ChatUtil.color("&7FFA store-credit vanity board."));
            lore.add(ChatUtil.color("&7Gift cards from hills / Citadel / events."));
            lore.add(ChatUtil.color("&7Does not touch Series or PayPal."));
        }
        lore.add(ChatUtil.color("&7Skulls show the &fleader&7."));
        lore.add("");
        lore.add(ChatUtil.color(GuiTypography.DIV));

        String name = mode == Mode.SERIES
                ? "&6&lAPEX &8// &f&lSeries Week &7· &e&lS4"
                : (mode == Mode.SUNDAY
                ? "&b&lAPEX &8// &f&lSunday Final &7· &e&lS4"
                : "&a&lAPEX &8// &f&lStore Credit &7· &e&lS4");

        ItemStack icon = new ItemBuilder(Material.DIAMOND_SWORD)
                .setName(name)
                .setLore(lore)
                .addGlow()
                .build();
        inv.setItem(SLOT_HEADER, icon);
    }

    private static void infoPanel(Inventory inv, Mode mode) {
        SeriesManager sm = series();
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color(GuiTypography.DIV));
        lore.add(ChatUtil.color("&6&lSERIES &8— &7the ladder that pays"));
        lore.add(ChatUtil.color("&74v4 &8· &7own kit, specials on &8· &7first to 2"));
        lore.add("");
        lore.add(ChatUtil.color("&7Weekdays &8» &7counted series pay &fKill keys"));
        lore.add(ChatUtil.color("&7Streak 3 / 5 &8» &f+1 Event key &7each, once"));
        lore.add(ChatUtil.color("&7Min &f3 &7counted &8» &7a Sunday seat, top 8 fight"));
        lore.add("");
        if (sm != null) {
            lore.add(ChatUtil.color("&7" + sm.formatSundayLabel()));
        }
        lore.add(ChatUtil.color("&7Money Sunday runs every &f2nd week&7."));
        lore.add(ChatUtil.color("&7Payouts land on &f/giftcard&7."));
        lore.add("");
        lore.add(ChatUtil.color("&6FFA is the other loop"));
        lore.add(ChatUtil.color("  &8- &7Hills, bosses, Citadel &8» &floot + keys"));
        lore.add(ChatUtil.color("  &8- &7Saturday Citadel &8» &fstore credit"));
        lore.add(ChatUtil.color(GuiTypography.DIV));

        String name = mode == Mode.SERIES
                ? "&6&lSeries &8· &eHow it pays"
                : (mode == Mode.SUNDAY
                ? "&b&lSunday &8· &eHow it pays"
                : "&a&lCredit &8· &eFFA gift cards");

        ItemStack star = new ItemBuilder(Material.NETHER_STAR)
                .setName(name)
                .setLore(lore)
                .setGlowing(true)
                .build();
        inv.setItem(SLOT_INFO, star);
    }

    private static void filterButton(Inventory inv, Mode mode) {
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color(GuiTypography.DIV));
        lore.add(ChatUtil.color("&7Click to switch board."));
        lore.add("");
        lore.add(ChatUtil.color((mode == Mode.SERIES ? "&a> " : "&8> ") + "&6Series Week"));
        lore.add(ChatUtil.color("&8  &7Counted wins this week"));
        lore.add("");
        lore.add(ChatUtil.color((mode == Mode.SUNDAY ? "&a> " : "&8> ") + "&bLast Sunday"));
        lore.add(ChatUtil.color("&8  &7Final podium"));
        lore.add("");
        lore.add(ChatUtil.color((mode == Mode.CREDIT ? "&a> " : "&8> ") + "&aStore Credit"));
        lore.add(ChatUtil.color("&8  &7FFA gift-card vanity"));
        lore.add(ChatUtil.color(GuiTypography.DIV));

        String filterName = mode == Mode.SERIES ? "&6Series Week"
                : (mode == Mode.SUNDAY ? "&bLast Sunday" : "&aStore Credit");
        ItemStack filter = new ItemBuilder(Material.HOPPER)
                .setName("&e&lFilter &8» &f" + filterName)
                .setLore(lore)
                .addGlow()
                .build();
        inv.setItem(SLOT_FILTER, filter);
    }

    private static ItemStack emptyPodiumSlot(int rank) {
        String label = rank == 1 ? "&6&l#1 &8· &7Open" : (rank == 2 ? "&f&l#2 &8· &7Open" : "&6#3 &8· &7Open");
        short data = (short) (rank == 1 ? 1 : (rank == 2 ? 8 : 12));
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data)
                .setName(label)
                .setLore("&8No team ranked here yet.")
                .build();
    }

    private static ItemStack emptyStandingSlot(int rank) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 7)
                .setName("&8#" + rank + " &7—")
                .setLore("&8Awaiting standings")
                .build();
    }

    private static void placeCachedSkull(Inventory inv, int slot, List<ClanTopCache.CachedClan> top, int rank, boolean podium) {
        int idx = rank - 1;
        if (idx >= 0 && idx < top.size()) {
            ClanTopCache.CachedClan cache = top.get(idx);
            if (cache.skullItem != null) {
                inv.setItem(slot, cache.skullItem.clone());
                return;
            }
            inv.setItem(slot, podium ? emptyPodiumSlot(rank) : emptyStandingSlot(rank));
            return;
        }
        inv.setItem(slot, podium ? emptyPodiumSlot(rank) : emptyStandingSlot(rank));
    }

    /** Built async in {@link ClanTopCache} — avoid calling from main thread in hot paths. */
    public static ItemStack buildSeriesSkullItem(gg.theapex.core.data.Clan clan, String leaderName, int rank,
                                                 Mode mode, SkullTextureUtil.Skin skin,
                                                 SeriesManager.Standing standing) {
        return buildSeriesSkullItem(clan, leaderName, rank, mode, skin, standing, 0D);
    }

    public static ItemStack buildSeriesSkullItem(gg.theapex.core.data.Clan clan, String leaderName, int rank,
                                                 Mode mode, SkullTextureUtil.Skin skin,
                                                 SeriesManager.Standing standing, double creditTotal) {
        RankStyle style = RankStyle.forRank(rank, mode);

        String tag = clan.getTag();
        String tagBracket = (tag != null && !tag.isEmpty())
                ? "&8[&6" + tag.toUpperCase(Locale.US) + "&8] "
                : "";

        List<String> lore = new ArrayList<>();
        lore.add("&8&m▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        lore.add("&7Leader &8» &f" + leaderName);
        lore.add("&7Roster &8» &f" + clan.getMembers().size() + " &7members");
        lore.add("&7KDR &8» &f" + DF_KDR.format(clan.getKDR()));
        lore.add("");
        if (standing != null) {
            lore.add("&6Series &8» &e" + standing.wins + "W-" + (standing.counted - standing.wins) + "L");
            lore.add("&bRound diff &8» &e" + (standing.roundDiff() >= 0 ? "+" : "") + standing.roundDiff());
            lore.add("&7Counted &8» &f" + standing.counted);
        } else if (mode == Mode.SUNDAY) {
            lore.add(rank == 1 ? "&6Sunday champion" : "&7Sunday podium");
        } else if (mode == Mode.CREDIT) {
            lore.add("&aStore credit &8» &f$" + String.format(Locale.US, "%.0f", creditTotal));
            lore.add("&7Claimed on &f/giftcard");
        }
        if (style.prizeLine != null) {
            lore.add("");
            lore.add(style.prizeLine);
        }
        lore.add("&8&m▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");

        ItemBuilder b = new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                .setName(style.namePrefix + "#" + rank + " " + tagBracket + "&f" + clan.getName())
                .setLore(lore);
        if (skin != null && skin.hasTexture()) {
            b.setSkullTexture(clan.getLeader(), leaderName, skin.texture);
        } else {
            b.setSkullOwner(leaderName);
        }

        if (rank <= 3) {
            b.addEnchant(Enchantment.DURABILITY, 1);
            b.addItemFlag(ItemFlag.HIDE_ENCHANTS);
        }

        return b.build();
    }

    private enum RankStyle {
        S1("&6&l", null),
        S2("&f&l", null),
        S3("&c&l", null),
        M1("&6&l", "&6&l#1 &8» &fMoney Sunday seat"),
        OTHER("&7&l", null);

        final String namePrefix;
        final String prizeLine;

        RankStyle(String namePrefix, String prizeLine) {
            this.namePrefix = namePrefix;
            this.prizeLine = prizeLine;
        }

        static RankStyle forRank(int rank, Mode mode) {
            if (mode == Mode.SERIES) {
                if (rank == 1) return M1;
                if (rank == 2) return S2;
                if (rank == 3) return S3;
                return OTHER;
            }
            if (rank == 1) return S1;
            if (rank == 2) return S2;
            if (rank == 3) return S3;
            return OTHER;
        }
    }

    public static final class Holder implements InventoryHolder {
        private final Mode mode;

        public Holder(Mode mode) {
            this.mode = mode == null ? Mode.SERIES : mode;
        }

        public Mode getMode() {
            return mode;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
