package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.quests.CompetitiveQuest;
import gg.theapex.core.quests.QuestDifficulty;
import gg.theapex.core.quests.QuestStreakMultiplier;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class QuestGUI implements Listener {

    public static String inventoryTitle() {
        return ChatUtil.color("&8&l✦ &6&lQuests &8&l✦");
    }

    private final ApexCore plugin;

    public QuestGUI(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player) {
        if (plugin.getCompetitiveQuestManager() == null) {
            player.sendMessage(ChatUtil.color("&cQuests are unavailable."));
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 54, inventoryTitle());

        // ── Background borders ───────────────────────────────────────────────
        ItemStack darkBorder = glass((short) 15); // black
        ItemStack goldBorder = glass((short) 1);  // orange
        for (int i = 0; i < 9; i++)  inv.setItem(i, goldBorder);   // top row
        for (int i = 45; i < 54; i++) inv.setItem(i, goldBorder);  // bottom row
        for (int i = 9; i < 45; i += 9)  inv.setItem(i, darkBorder);  // left col
        for (int i = 17; i < 54; i += 9) inv.setItem(i, darkBorder);  // right col

        int streak = 0;
        boolean freezeAvail = false;
        PlayerData pdata = plugin.getPlayerDataManager().getData(player);
        if (pdata != null) {
            streak = pdata.getQuestDailyStreak();
            freezeAvail = pdata.isQuestStreakFreezeAvailable();
        }
        double streakMult = QuestStreakMultiplier.multiplierForStreak(streak);
        double nextIfAll = QuestStreakMultiplier.multiplierIfCompleteAllToday(streak);

        // ── Header banner (slot 4) — Nether Star overview ─────────────────────
        inv.setItem(4, buildQuestMenuHeader(streak, freezeAvail, streakMult, nextIfAll));

        List<CompetitiveQuest> quests = plugin.getCompetitiveQuestManager().getDisplayQuests(player);

        // ── Place quest icons in inner grid (slots 10-43, skip edges) ────────
        int slot = 10;
        for (CompetitiveQuest q : quests) {
            if (slot % 9 == 8) slot += 2; // skip right border + left border of next row
            if (slot >= 44) break;
            inv.setItem(slot++, questIcon(q, streakMult));
        }

        // ── Bottom info panel (slot 49) ───────────────────────────────────────
        inv.setItem(49, makeItem(Material.BOOK,
                "&6&lHow it works",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&e1. &7Complete objectives shown above.",
                "&e2. &7Collect your rewards automatically.",
                "",
                "&eDailies &7— &a1 Easy &8+ &61 Normal &8+ &c1 Hard &7per day.",
                "&eWeekly &7tracks the server-wide week.",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        player.openInventory(inv);
    }

    /**
     * Nether star “hub” item: explains rewards, daily streak multiplier, and streak-save.
     */
    private ItemStack buildQuestMenuHeader(int streak, boolean freezeAvail, double streakMult, double nextIfAll) {
        String multStr = String.format("%.2f", streakMult);
        String nextStr = String.format("%.2f", nextIfAll);
        String dayWord = streak == 1 ? "day" : "days";

        List<String> lore = new ArrayList<>();
        lore.add("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        lore.add("&7You get &f3 dailies&7 — &a1 Easy&7, &61 Normal&7, &c1 Hard");
        lore.add("&7(&dplus a weekly&7 when active). Finish them to bank");
        lore.add("&a$&7, earn &bApex Pass XP&7, gain &6Team Points&7, and sometimes grab");
        lore.add("&7extra &ditem drops&7 — rewards land as soon as you");
        lore.add("&7meet the goal (&fno claim button needed&7).");
        lore.add("");
        lore.add("&6&lReward bonus &8(&7daily streak&8)");
        lore.add("&8┃ &7Streak: &e" + streak + " " + dayWord + " &8· &7Bonus: &fx" + multStr);
        lore.add("&8┃ &7Only &fcash &7and &bPass XP &7from quests are boosted.");
        lore.add("&8┃ &7Bonus &8» &7Complete &fEasy &8+ &fNormal &8+ &fHard &7every day.");
        lore.add("");
        lore.add("&e&lClear all three dailies today");
        lore.add("&8┃ &7Tomorrow you start at &fx" + nextStr + " &7on those rewards.");
        lore.add("");
        lore.add("&d&lStreak save &8(&71× per week&8)");
        if (freezeAvail) {
            lore.add("&8┃ &aCharge ready &7— if you miss a day once, your");
            lore.add("&8┃ &7streak &fholds &7instead of resetting to zero.");
        } else {
            lore.add("&8┃ &cNo charge &7— a missed day resets streak unless");
            lore.add("&8┃ &7you already used your save this week.");
        }
        lore.add("&8┃ &8(Resets with each new calendar week.)");
        lore.add("");
        lore.add("&7Layout: &eEasy &8» &6Normal &8» &cHard &8· &dWeekly &7when active");
        lore.add("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");

        return new ItemBuilder(Material.NETHER_STAR)
                .addGlow()
                .setName("&e&lQuests")
                .setLore(lore)
                .build();
    }

    private ItemStack questIcon(CompetitiveQuest q, double streakMult) {
        ItemStack item;
        if (q.isCompleted()) {
            item = new ItemStack(Material.EMERALD, 1);
        } else if (q.getItemReward() != null && q.getItemReward().getType() != Material.AIR) {
            item = q.getItemReward().clone();
            item.setAmount(Math.max(1, Math.min(item.getAmount(), 64)));
        } else {
            Material mat;
            switch (q.getDifficulty()) {
                case WEEKLY: mat = Material.NETHER_STAR; break;
                case HARD:   mat = Material.DIAMOND; break;
                case NORMAL: mat = Material.GOLD_INGOT; break;
                default:     mat = Material.EMERALD; break;
            }
            item = new ItemStack(mat, 1);
        }

        ItemMeta meta = item.getItemMeta();

        ChatColor nameColor = q.getDifficulty().getColor();
        String diffName  = ChatColor.stripColor(ChatUtil.color(q.getDifficulty().getDisplayName()));
        meta.setDisplayName(nameColor + "" + ChatColor.BOLD + q.getName());

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8" + diffName + " Quest"));
        lore.add(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatUtil.color("&7" + ChatColor.stripColor(ChatUtil.color(q.getDescription()))));
        lore.add("");
        lore.add(ChatUtil.color(" &fProgress   &8» &f" + q.getProgress() + " &8/ &7" + q.getTarget()));
        lore.add(ChatUtil.color(" ") + q.getProgressBar());
        lore.add("");

        if (q.isCompleted()) {
            lore.add(ChatUtil.color("&a&l✔ COMPLETED"));
        } else if (q.isExpired()) {
            lore.add(ChatUtil.color("&c&l✘ EXPIRED"));
        } else {
            lore.add(ChatUtil.color("&e⏳ In Progress"));
            String timeLeft = q.getTimeRemaining();
            if (timeLeft != null && !timeLeft.isEmpty()) {
                lore.add(ChatUtil.color("&7Resets in: &f" + timeLeft));
            }
        }

        lore.add("");
        lore.add(ChatUtil.color("&6&lRewards &8(&7on complete&8)"));
        lore.addAll(q.getRewardLoreLines(streakMult));
        if (streakMult > 1.0001 && (q.getCoinReward() > 0 || q.getExpReward() > 0)) {
            lore.add(ChatUtil.color("&8┃ &7Cash & Pass XP use streak &fx"
                    + String.format("%.2f", streakMult)));
        }
        if (q.getClanPointReward() > 0) {
            lore.add(ChatUtil.color("&8┃ &7Team Points are flat (&6not streak-boosted&7)"));
        }
        if (q.getItemReward() != null && q.getItemReward().getType() != Material.AIR) {
            lore.add(ChatUtil.color("&8┃ &7Bonus item is not streak-boosted"));
        }

        lore.add(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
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

    private ItemStack makeItem(Material mat, String title, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(title));
        List<String> l = new ArrayList<>();
        for (String s : lore) l.add(ChatUtil.color(s));
        meta.setLore(l);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getInventory().getTitle().equals(inventoryTitle())) {
            e.setCancelled(true);
        }
    }
}
