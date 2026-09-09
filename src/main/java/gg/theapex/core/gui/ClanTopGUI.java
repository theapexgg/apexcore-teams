package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.managers.ClanTopCache;
import gg.theapex.core.utils.ApexTypography;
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
 * Season 3 team leaderboard — podium layout with Season / Weekly filter.
 * Title must stay in sync with {@link #TITLE}.
 */
public class ClanTopGUI {

    public static final String TITLE = ChatUtil.color("&8&lTHE APEX &8» &6Team Standings");

    public enum Mode {
        SEASON,
        WEEKLY
    }

    private static final DecimalFormat DF_POINTS = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US));
    private static final DecimalFormat DF_KDR = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.US));

    private static final int SLOT_HEADER = 4;
    private static final int[] PODIUM = {11, 13, 15}; // #2, #1, #3
    private static final int[] STANDINGS = {28, 29, 30, 31, 32, 33, 34}; // #4–#10
    private static final int SLOT_INFO = 49;
    public static final int SLOT_FILTER = 45;

    private static final Map<UUID, Mode> LAST_MODE = new HashMap<>();

    public static void open(Player p) {
        Mode mode = LAST_MODE.getOrDefault(p.getUniqueId(), Mode.WEEKLY);
        open(p, mode);
    }

    public static void open(Player p, Mode mode) {
        if (mode == null) mode = Mode.SEASON;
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
        return current == Mode.WEEKLY ? Mode.SEASON : Mode.WEEKLY;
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

    private static String resetClock() {
        ApexCore core = ApexCore.getInstance();
        if (core == null || core.getTeamSprintManager() == null) {
            return "Monday 20:00 CEST";
        }
        return core.getTeamSprintManager().formatResetClock();
    }

    private static String resetClockShort() {
        ApexCore core = ApexCore.getInstance();
        if (core == null || core.getTeamSprintManager() == null) {
            return "Mon 20:00 CEST";
        }
        return core.getTeamSprintManager().formatResetClockShort();
    }

    private static void headerItem(Inventory inv, Mode mode) {
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8Season 3 standings"));
        lore.add("");
        if (mode == Mode.WEEKLY) {
            lore.add(ChatUtil.color("&7Top teams by &bweekly points&7."));
            lore.add(ChatUtil.color("&7Resets &f" + resetClock() + "&7."));
        } else {
            lore.add(ChatUtil.color("&7Top teams by &6season points&7."));
            lore.add(ChatUtil.color("&7Map ends &fMon Sep 21&7."));
        }
        lore.add(ChatUtil.color("&7Skulls show the &fleader&7."));
        lore.add("");
        lore.add(ChatUtil.color(GuiTypography.DIV));

        String name = mode == Mode.WEEKLY
                ? "&b&lAPEX &8// &f&lWeekly Sprint &7· &e&lS3"
                : "&6&lAPEX &8// &f&lTeam Season &7· &e&lIII";

        ItemStack icon = new ItemBuilder(Material.DIAMOND_SWORD)
                .setName(name)
                .setLore(lore)
                .addGlow()
                .build();
        inv.setItem(SLOT_HEADER, icon);
    }

    private static void infoPanel(Inventory inv, Mode mode) {
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color(GuiTypography.DIV));
        lore.add(ChatUtil.color("&6&lPrize Map &8— &7Season 3"));
        lore.add(ChatUtil.color("&7Top 3 paid &fevery Monday&7."));
        lore.add("");
        lore.add(ChatUtil.color("  &6#1 &8» &f$150 cash"));
        lore.add(ChatUtil.color("  &e#2 &8» &f$100 credit"));
        lore.add(ChatUtil.color("  &7#3 &8» &f$50 credit"));
        lore.add("");
        lore.add(ChatUtil.color("&7Cash &8» &f$600 &7across 4 weeks"));
        lore.add(ChatUtil.color("&7Credit &8» &f$600 &7(#2-#3)"));
        lore.add(ChatUtil.color("&7Reset &8» &f" + resetClockShort()));
        lore.add(ChatUtil.color("&7Roster &8» &f8-man"));
        if (mode == Mode.SEASON) {
            lore.add("");
            lore.add(ChatUtil.color("&7Season board is totals."));
            lore.add(ChatUtil.color("&7Money is the weekly board."));
            lore.add(ChatUtil.color("&7Map ends &8» &fMon Sep 21"));
        }
        lore.add("");
        lore.add(ChatUtil.color("&6Scoring"));
        lore.add(ChatUtil.color("  &8- &7KoTH / HP / DTC / Citadel"));
        lore.add(ChatUtil.color("  &8- &7The Well &8» &a+20 &7/ 10m"));
        lore.add(ChatUtil.color("  &8- &7Target &8» &a150 &8· &7Bloodbath / Boss &8» &a50"));
        lore.add(ChatUtil.color("  &8- &7Minigame &8» &a25 &7once / team"));
        lore.add(ChatUtil.color(GuiTypography.DIV));

        String name = mode == Mode.WEEKLY
                ? "&b&lWeekly &8· &eRewards"
                : "&6&lSeason &8· &eRewards";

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
        lore.add(ChatUtil.color("&7Click to switch leaderboard."));
        lore.add("");
        lore.add(ChatUtil.color((mode == Mode.SEASON ? "&a> " : "&8> ") + "&6Season Team Leaderboard"));
        lore.add(ChatUtil.color("&8  &7Most points this season"));
        lore.add("");
        lore.add(ChatUtil.color((mode == Mode.WEEKLY ? "&a> " : "&8> ") + "&bWeekly Team Leaderboard"));
        lore.add(ChatUtil.color("&8  &7This sprint " + ApexTypography.SEP_META + "&f$150 / $100 / $50"));
        lore.add(ChatUtil.color(GuiTypography.DIV));

        ItemStack filter = new ItemBuilder(Material.HOPPER)
                .setName("&e&lFilter &8» &f" + (mode == Mode.WEEKLY ? "&bWeekly" : "&6Season"))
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
    public static ItemStack buildClanSkullItem(ClanTopCache.CachedClan cache, int rank) {
        return buildClanSkullItem(cache.clan, cache.leaderName, rank, Mode.SEASON, cache.skin);
    }

    public static ItemStack buildClanSkullItem(gg.theapex.core.data.Clan clan, String leaderName, int rank) {
        return buildClanSkullItem(clan, leaderName, rank, Mode.SEASON, null);
    }

    public static ItemStack buildClanSkullItem(gg.theapex.core.data.Clan clan, String leaderName, int rank, Mode mode) {
        return buildClanSkullItem(clan, leaderName, rank, mode, null);
    }

    public static ItemStack buildClanSkullItem(gg.theapex.core.data.Clan clan, String leaderName, int rank, Mode mode,
                                               SkullTextureUtil.Skin skin) {
        RankStyle style = RankStyle.forRank(rank, mode);

        String tag = clan.getTag();
        String tagBracket = (tag != null && !tag.isEmpty())
                ? "&8[&6" + tag.toUpperCase(Locale.US) + "&8] "
                : "";

        ClanManager clans = ApexCore.getInstance() != null ? ApexCore.getInstance().getClanManager() : null;
        double pts = clans == null
                ? (mode == Mode.WEEKLY ? clan.getWeeklyPoints() : clan.getPoints())
                : (mode == Mode.WEEKLY ? clans.getEffectiveWeeklyPoints(clan) : clans.getEffectivePoints(clan));
        double seasonPts = clans == null ? clan.getPoints() : clans.getEffectivePoints(clan);
        double weeklyPts = clans == null ? clan.getWeeklyPoints() : clans.getEffectiveWeeklyPoints(clan);

        List<String> lore = new ArrayList<>();
        lore.add("&8&m▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        lore.add("&7Leader &8» &f" + leaderName);
        lore.add("&7Roster &8» &f" + clan.getMembers().size() + " &7members");
        lore.add("&7KDR &8» &f" + DF_KDR.format(clan.getKDR()));
        lore.add("");
        if (mode == Mode.WEEKLY) {
            lore.add("&bWeekly Points &8» &e" + DF_POINTS.format(pts));
            lore.add("&6Season Points &8» &e" + DF_POINTS.format(seasonPts));
        } else {
            lore.add("&6Points &8» &e" + DF_POINTS.format(pts));
            lore.add("&bWeekly &8» &e" + DF_POINTS.format(weeklyPts));
        }
        lore.add("&aKills &8» &f" + clan.getKills());
        lore.add("&cDeaths &8» &f" + clan.getDeaths());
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
        W1("&6&l", "&6&l#1 &8» &f$150 cash"),
        W2("&f&l", "&f&l#2 &8» &f$100 credit"),
        W3("&c&l", "&c&l#3 &8» &f$50 credit"),
        OTHER("&7&l", null);

        final String namePrefix;
        final String prizeLine;

        RankStyle(String namePrefix, String prizeLine) {
            this.namePrefix = namePrefix;
            this.prizeLine = prizeLine;
        }

        static RankStyle forRank(int rank, Mode mode) {
            if (mode == Mode.WEEKLY) {
                if (rank == 1) return W1;
                if (rank == 2) return W2;
                if (rank == 3) return W3;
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
            this.mode = mode == null ? Mode.SEASON : mode;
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
