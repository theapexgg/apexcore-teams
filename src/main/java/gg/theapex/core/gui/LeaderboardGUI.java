package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.GuiTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.data.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class LeaderboardGUI {

    private final ApexCore plugin;
    private final DecimalFormat df = new DecimalFormat("0.00");

    public static final String TITLE_MAIN = ChatColor.DARK_GRAY + "Network Leaderboards";
    public static final String TITLE_KILLS = ChatColor.DARK_GRAY + "Top 10: Kills";
    public static final String TITLE_KDR = ChatColor.DARK_GRAY + "Top 10: K/D Ratio";
    public static final String TITLE_STREAK = ChatColor.DARK_GRAY + "Top 10: Killstreaks";
    public static final String TITLE_TARGET = ChatColor.DARK_GRAY + "Top 10: Target Kills";

    public LeaderboardGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ========================
    // MAIN MENU
    // ========================
    public void openMainMenu(Player p) {
        Inventory inv = Bukkit.createInventory(null, 45, TITLE_MAIN);

        fillPremiumBorder(inv);

        // Center display items
        inv.setItem(19, createCategoryItem(Material.DIAMOND_SWORD, "&6&lKILLS LEADERBOARD",
                "&7See who dominates the arena", "&7with the most confirmed kills.", "kills"));

        inv.setItem(21, createCategoryItem(Material.GOLDEN_APPLE, "&e&lKDR LEADERBOARD",
                "&7The most efficient assassins", "&7with the highest Kill/Death ratio.", "kdr"));

        inv.setItem(23, createCategoryItem(Material.BLAZE_POWDER, "&c&lSTREAK LEADERBOARD",
                "&7Survivors who achieved the", "&7highest single-life killstreaks.", "streak"));

        inv.setItem(25, createCategoryItem(Material.BOW, "&a&lTARGET LEADERBOARD",
                "&7The best bounty hunters who", "&7completed the most Target Events.", "target"));

        // Player Stats Profile (Bottom Center)
        inv.setItem(40, createPersonalStats(p));

        p.openInventory(inv);
    }

    // ========================
    // SPECIFIC LEADERBOARD
    // ========================
    public void openLeaderboard(Player p, String type) {
        List<PlayerData> leaderboard;
        String title;

        switch (type.toLowerCase()) {
            case "kdr":
                leaderboard = plugin.getLeaderboardManager().getTopKDR();
                title = TITLE_KDR;
                break;
            case "streak":
                leaderboard = plugin.getLeaderboardManager().getTopStreak();
                title = TITLE_STREAK;
                break;
            case "target":
                leaderboard = plugin.getLeaderboardManager().getTopTargetKills();
                title = TITLE_TARGET;
                break;
            default:
                leaderboard = plugin.getLeaderboardManager().getTopKills();
                title = TITLE_KILLS;
                break;
        }

        Inventory inv = Bukkit.createInventory(null, 54, title);
        fillPremiumBorder(inv);

        // Podium Setup (1st, 2nd, 3rd)
        if (leaderboard.size() > 0) inv.setItem(13, createPodiumHead(leaderboard.get(0), 1, type)); // #1 Top Center
        if (leaderboard.size() > 1) inv.setItem(21, createPodiumHead(leaderboard.get(1), 2, type)); // #2 Left Mid
        if (leaderboard.size() > 2) inv.setItem(23, createPodiumHead(leaderboard.get(2), 3, type)); // #3 Right Mid

        // Ranks 4-10
        int[] slots = {37, 38, 39, 40, 41, 42, 43};
        for (int i = 3; i < Math.min(leaderboard.size(), 10); i++) {
            if ((i - 3) < slots.length) {
                inv.setItem(slots[i - 3], createEntryHead(leaderboard.get(i), i + 1, type));
            }
        }

        // Back Button
        inv.setItem(49, createItem(Material.ARROW, "&c&lBACK", "&7Return to categories."));

        p.openInventory(inv);
    }

    // ========================
    // UI BUILDERS
    // ========================
    private void fillPremiumBorder(Inventory inv) {
        ItemStack blackGlass = createItem(Material.STAINED_GLASS_PANE, 15, " ");
        ItemStack grayGlass = createItem(Material.STAINED_GLASS_PANE, 7, " ");

        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            if (i < 9 || i >= size - 9 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, blackGlass);
            } else {
                inv.setItem(i, grayGlass);
            }
        }
    }

    private ItemStack createCategoryItem(Material mat, String name, String line1, String line2, String typeID) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));

        List<String> lore = Arrays.asList(
                "&8&m------------------------",
                line1,
                line2,
                "",
                "&e&l▶ CLICK TO VIEW",
                "&8&m------------------------",
                "&0ID:" + typeID // Hidden ID for click handler
        );
        meta.setLore(colorLore(lore));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createPodiumHead(PlayerData data, int rank, String type) {
        ItemStack head = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwner(data.getName());

        String color = (rank == 1) ? "&6" : (rank == 2) ? "&b" : "&c";
        String suffix = (rank == 1) ? "st" : (rank == 2) ? "nd" : "rd";

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', color + "&l" + rank + suffix + " Place &8- &f" + data.getName()));

        List<String> lore = new ArrayList<>();
        lore.add("&8&m------------------------");
        lore.addAll(buildStatsLines(data, type));
        lore.add("&8&m------------------------");

        if (rank == 1 && (type.equals("kills") || type.equals("streak"))) {
            lore.add("&6&lSEASON REWARD:");
            lore.add("&f▶ &a&l$20 PayPal");
            lore.add("&8&m------------------------");
        }

        meta.setLore(colorLore(lore));
        head.setItemMeta(meta);
        return head;
    }

    private ItemStack createEntryHead(PlayerData data, int rank, String type) {
        ItemStack head = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwner(data.getName());

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&7&l#" + rank + " &8· &f" + data.getName()));

        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV_LONG);
        lore.addAll(buildStatsLines(data, type));
        lore.add(GuiTypography.DIV_LONG);
        meta.setLore(GuiTypography.colorAll(lore));
        head.setItemMeta(meta);
        return head;
    }

    private List<String> buildStatsLines(PlayerData data, String highlightType) {
        return Arrays.asList(
                formatLine("Kills", String.valueOf(data.getKills()), highlightType.equals("kills")),
                formatLine("K/D Ratio", df.format(data.getKDR()), highlightType.equals("kdr")),
                formatLine("Best Streak", String.valueOf(data.getBestStreak()), highlightType.equals("streak"))
        );
    }

    private String formatLine(String label, String value, boolean highlight) {
        if (highlight) return GuiTypography.rowHighlight(label, value);
        return GuiTypography.row(label, value);
    }

    private ItemStack createPersonalStats(Player p) {
        ItemStack item = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwner(p.getName());
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&a&lYOUR STATISTICS"));

        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());
        int kills = (data != null) ? data.getKills() : 0;
        int deaths = (data != null) ? data.getDeaths() : 0;
        double kdr = (data != null) ? data.getKDR() : 0.0;
        int streak = (data != null) ? data.getCurrentStreak() : 0;

        meta.setLore(GuiTypography.colorAll(
                GuiTypography.DIV_LONG,
                GuiTypography.row("Kills", String.valueOf(kills)),
                GuiTypography.row("Deaths", String.valueOf(deaths)),
                GuiTypography.row("K/D Ratio", df.format(kdr)),
                GuiTypography.row("Current Streak", String.valueOf(streak)),
                GuiTypography.DIV_LONG
        ));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createItem(Material mat, int data, String name) {
        ItemStack i = new ItemStack(mat, 1, (short)data);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        i.setItemMeta(m);
        return i;
    }

    private ItemStack createItem(Material mat, String name, String desc) {
        ItemStack i = new ItemStack(mat);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        m.setLore(colorLore(Arrays.asList(desc)));
        i.setItemMeta(m);
        return i;
    }

    private List<String> colorLore(List<String> in) {
        List<String> out = new ArrayList<>();
        for(String s : in) out.add(ChatColor.translateAlternateColorCodes('&', s));
        return out;
    }
}
