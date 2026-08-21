package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.concurrent.TimeUnit;

public class RetentionManager {

    /** Millis without a claim before the daily streak resets (48h). */
    public static final long DAILY_STREAK_BREAK_MS = 172800000L;
    public static final long DAILY_CLAIM_COOLDOWN_MS = 86400000L;

    private final ApexCore plugin;
    private final java.util.Map<java.util.UUID, java.util.Set<Integer>> playtimeAnnounced = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<java.util.UUID, Boolean> dailyAnnounced = new java.util.concurrent.ConcurrentHashMap<>();

    /** Week total $4,450 — Day 1 beats a vote ($125); still under one KoTH ($6,500). */
    private final double[] DAILY_MONEY = {200, 250, 350, 500, 700, 950, 1500};

    private final int[] PLAYTIME_MILESTONES = {
            3600,       // 1h
            10800,      // 3h
            21600,      // 6h
            43200,      // 12h
            86400,      // 1d
            172800,     // 2d
            259200,     // 3d
            432000,     // 5d
            604800,     // 7d
            864000,     // 10d
            1209600     // 14d
    };

    /** ~$24.4k over 14d playtime (~$73/h) so PvP/events still outpace AFK cash. */
    private final double[] PLAYTIME_MONEY = {
            250,        // 1h
            500,        // 3h
            800,        // 6h
            1100,       // 12h
            1500,       // 1d
            2000,       // 2d
            2400,       // 3d
            2800,       // 5d
            3300,       // 7d
            4200,       // 10d
            5500        // 14d
    };

    /** Bonus cash deposited directly (shown separately from base milestone cash). */
    private final double[] PLAYTIME_EXTRA_MONEY = {
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    };

    private static final class KeyGrant {
        final String crateId;
        final int amount;
        KeyGrant(String crateId, int amount) {
            this.crateId = crateId;
            this.amount = amount;
        }
    }

    private static final class ItemGrant {
        final ItemStack item;
        final int giveCount;
        final String loreLabel;
        ItemGrant(ItemStack item, int giveCount, String loreLabel) {
            this.item = item;
            this.giveCount = giveCount;
            this.loreLabel = loreLabel;
        }
    }

    /** Vote/Kill/Spring along the track; Event only on 14d (no Apex key from AFK). */
    private final KeyGrant[] PLAYTIME_KEYS = {
            null,                           // 1h
            null,                           // 3h
            null,                           // 6h
            new KeyGrant("vote", 1),        // 12h
            null,                           // 1d
            new KeyGrant("vote", 1),        // 2d
            new KeyGrant("vote", 1),        // 3d
            new KeyGrant("kill", 1),        // 5d
            new KeyGrant("spring", 1),      // 7d
            new KeyGrant("kill", 1),        // 10d
            null                            // 14d (+ event extra below)
    };

    /** Capstone crate on 14d — Event, not Apex. */
    private static final KeyGrant[] PLAYTIME_14D_EXTRA_KEYS = {
            new KeyGrant("event", 1)
    };

    private final KeyGrant[][] DAILY_KEYS = {
            new KeyGrant[] { new KeyGrant("vote", 1) },   // Day 1
            null,
            new KeyGrant[] { new KeyGrant("vote", 1) },   // Day 3
            null,
            new KeyGrant[] { new KeyGrant("vote", 1) },   // Day 5
            null,
            new KeyGrant[] { new KeyGrant("kill", 1) }    // Day 7
    };

    private ItemGrant[][] playtimeItemGrants;
    private ItemGrant[][] dailyItemGrants;

    public RetentionManager(ApexCore plugin) {
        this.plugin = plugin;
        initItemGrants();
        startPlaytimeTask();
    }

    private void initItemGrants() {
        ItemManager items = plugin.getItemManager();

        playtimeItemGrants = new ItemGrant[PLAYTIME_MILESTONES.length][];
        playtimeItemGrants[0] = grants(new ItemGrant(new ItemStack(Material.ENDER_PEARL, 4), 1, "Ender Pearl x4"));
        playtimeItemGrants[1] = grants(new ItemGrant(items.createInstantHealthSplash(1), 8, "Instant Health II x8"));
        playtimeItemGrants[2] = grants(new ItemGrant(
                StackableItemUtil.createGoldenApple(8), 1, "Golden Apple x8"));
        playtimeItemGrants[3] = grants(new ItemGrant(new ItemStack(Material.EXP_BOTTLE, 32), 1, "XP Bottle x32"));
        playtimeItemGrants[4] = grants(new ItemGrant(items.createTitanStimulant(), 1, "Titan Stimulant x1"));
        playtimeItemGrants[5] = grants(
                new ItemGrant(new ItemStack(Material.ENDER_PEARL, 4), 1, "Ender Pearl x4"),
                new ItemGrant(StackableItemUtil.createGoldenApple(8), 1, "Golden Apple x8")
        );
        playtimeItemGrants[6] = grants(new ItemGrant(items.createInstantHealthSplash(1), 16, "Instant Health II x16"));
        playtimeItemGrants[7] = grants(new ItemGrant(items.getMysteryBook("Rare"), 1, "Mystery Book (Rare)"));
        playtimeItemGrants[8] = grants(new ItemGrant(items.getRareCombatWeb(1), 2, "Rare Combat Web x2"));
        playtimeItemGrants[9] = grants(new ItemGrant(items.createApexStim(), 1, "Apex Stim x1"));
        playtimeItemGrants[10] = grants(
                new ItemGrant(StackableItemUtil.createApprovedGoldenApple(2, (short) 1, "playtime"), 1, "Ench. Gapple x2")
        );

        dailyItemGrants = new ItemGrant[DAILY_MONEY.length][];
        dailyItemGrants[0] = grants(new ItemGrant(items.createInstantHealthSplash(1), 8, "Instant Health II x8"));
        dailyItemGrants[1] = grants(new ItemGrant(StackableItemUtil.createGoldenApple(8), 1, "Golden Apple x8"));
        dailyItemGrants[2] = grants(new ItemGrant(items.createInstantHealthSplash(1), 8, "Instant Health II x8"));
        dailyItemGrants[3] = grants(new ItemGrant(new ItemStack(Material.EXP_BOTTLE, 32), 1, "XP Bottle x32"));
        dailyItemGrants[4] = grants(new ItemGrant(items.createTitanStimulant(), 1, "Titan Stimulant x1"));
        dailyItemGrants[5] = grants(new ItemGrant(new ItemStack(Material.ENDER_PEARL, 4), 1, "Ender Pearl x4"));
        dailyItemGrants[6] = grants(new ItemGrant(items.getMysteryBook("Rare"), 1, "Mystery Book (Rare)"));
    }

    private static ItemGrant[] grants(ItemGrant... entries) {
        return entries;
    }

    // --- PLAYTIME LOGIC ---
    private void startPlaytimeTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    PlayerData data = plugin.getPlayerDataManager().getData(p);
                    if (data != null) {
                        data.addPlaytime(60);
                        if (data.getPlaytimeSeconds() > 0 && data.getPlaytimeSeconds() % 3600 == 0) {
                            int hourlyXp = plugin.getConfig().getInt("progression-xp.playtime-hour", 15);
                            plugin.getPlayerDataManager().addPassiveProgressionXp(p, hourlyXp);
                            int vanillaHourly = plugin.getConfig().getInt("vanilla-xp.playtime-hour", 8);
                            VanillaXpUtil.awardFlat(plugin, p, vanillaHourly);
                            p.sendMessage(ChatUtil.channel("PLAYTIME")
                                    + ChatUtil.color("&7Hourly bonus: &a+" + hourlyXp + " &7progression XP"));
                            if (plugin.getMobCoinManager() != null) {
                                int hourlyMc = plugin.getConfig().getInt("mobcoins.playtime-hourly-reward", 1);
                                if (hourlyMc > 0) {
                                    plugin.getMobCoinManager().addMobCoins(p, hourlyMc);
                                    p.sendMessage(ChatUtil.channel("PLAYTIME")
                                            + ChatUtil.color("&7+&6" + hourlyMc + " &eMobCoin"
                                                    + (hourlyMc == 1 ? "" : "s") + " &7for this hour"));
                                }
                            }
                        }
                        checkPlaytimeNotification(p, data.getPlaytimeSeconds());
                        boolean dailySent = checkDailyBroadcastReady(p, data);
                        if (dailySent && hasPlaytimeReadyToAnnounce(p, data)) {
                            p.sendMessage("");
                        }
                        checkPlaytimeBroadcastReady(p, data);
                    }
                }
            }
        }.runTaskTimer(plugin, 1200L, 1200L);
    }

    private void checkPlaytimeNotification(Player p, long seconds) {
        for (int i = 0; i < PLAYTIME_MILESTONES.length; i++) {
            if (seconds == PLAYTIME_MILESTONES[i]) {
                p.sendMessage(ChatUtil.channel("PLAYTIME")
                        + ChatUtil.color("&7You hit the &f" + formatTime(seconds) + " &7milestone."));
                p.sendMessage(ChatUtil.color("&7Claim it in &e/playtime&7."));
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            }
        }
    }

    /** True if {@link #checkPlaytimeBroadcastReady} would send this tick. */
    private boolean hasPlaytimeReadyToAnnounce(Player player, PlayerData data) {
        java.util.UUID uuid = player.getUniqueId();
        java.util.Set<Integer> announced = playtimeAnnounced.get(uuid);
        for (int i = 0; i < PLAYTIME_MILESTONES.length; i++) {
            String claimId = "pt_" + i;
            if (data.getPlaytimeSeconds() >= PLAYTIME_MILESTONES[i]
                    && !data.hasClaimedPlaytime(claimId)
                    && (announced == null || !announced.contains(i))) {
                return true;
            }
        }
        return false;
    }

    private void checkPlaytimeBroadcastReady(Player player, PlayerData data) {
        java.util.UUID uuid = player.getUniqueId();
        java.util.Set<Integer> announced = playtimeAnnounced.computeIfAbsent(
                uuid,
                k -> java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<Integer, Boolean>())
        );

        for (int i = 0; i < PLAYTIME_MILESTONES.length; i++) {
            String claimId = "pt_" + i;
            if (data.getPlaytimeSeconds() >= PLAYTIME_MILESTONES[i]
                    && !data.hasClaimedPlaytime(claimId)
                    && !announced.contains(i)) {
                announced.add(i);
                player.sendMessage(ChatUtil.channel("REWARDS")
                        + ChatUtil.color("&7You can claim a playtime reward (&f"
                        + formatTime(PLAYTIME_MILESTONES[i]) + "&7)."));
                player.sendMessage(ChatUtil.color("&7Open &e/playtime &7to claim it."));
                player.playSound(player.getLocation(), Sound.NOTE_PLING, 0.85f, 1.35f);
                break;
            }
        }
    }

    /** @return true if the daily ready notice was sent this call */
    private boolean checkDailyBroadcastReady(Player player, PlayerData data) {
        long last = data.getLastDailyClaim();
        long now = System.currentTimeMillis();
        boolean canClaim = (last <= 0) || (now - last >= DAILY_CLAIM_COOLDOWN_MS);
        if (!canClaim) {
            dailyAnnounced.put(player.getUniqueId(), false);
            return false;
        }

        if (!dailyAnnounced.getOrDefault(player.getUniqueId(), false)) {
            dailyAnnounced.put(player.getUniqueId(), true);
            player.sendMessage(ChatUtil.channel("DAILY")
                    + ChatUtil.color("&7Your daily reward is ready."));
            player.sendMessage(ChatUtil.color("&7Use &e/daily &7to claim it."));
            player.playSound(player.getLocation(), Sound.NOTE_PLING, 0.85f, 1.25f);
            return true;
        }
        return false;
    }

    public void claimPlaytimeReward(Player p, int tierIndex) {
        if (tierIndex < 0 || tierIndex >= PLAYTIME_MILESTONES.length) return;

        PlayerData data = plugin.getPlayerDataManager().getData(p);
        String id = "pt_" + tierIndex;

        if (data.getPlaytimeSeconds() < PLAYTIME_MILESTONES[tierIndex]) {
            p.sendMessage(ChatColor.RED + "You haven't played long enough for this reward!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (data.hasClaimedPlaytime(id)) {
            p.sendMessage(ChatColor.RED + "Already claimed!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        double money = PLAYTIME_MONEY[tierIndex];
        double extraMoney = getPlaytimeExtraMoney(tierIndex);
        plugin.getEconomyManager().deposit(p, money + extraMoney, false);

        String keyExtras = grantPlaytimeKeys(p, tierIndex);
        String moneyExtras = formatExtraMoneyExtras(extraMoney);
        String itemExtras = grantItemGrants(p, playtimeItemGrants[tierIndex]);
        data.addClaimedPlaytime(id);

        plugin.getPlayerDataManager().saveData(p.getUniqueId());

        String extras = moneyExtras + keyExtras + itemExtras;
        p.sendMessage(ChatUtil.channel("REWARDS")
                + ChatUtil.color("&7Claimed &f" + formatTime(PLAYTIME_MILESTONES[tierIndex])
                + " &8» &a$" + (int) money + extras));
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 2f);

        Bukkit.broadcastMessage(ChatUtil.channel("REWARDS")
                + ChatUtil.color("&f" + p.getName() + " &7claimed &e" + formatTime(PLAYTIME_MILESTONES[tierIndex])
                + " &7playtime &8» &a$" + (int) money + extras));

        plugin.getRetentionGUI().openPlaytimeGUI(p);
    }

    // --- DAILY LOGIC ---

    public boolean isDailyStreakBroken(PlayerData data) {
        if (data == null) return false;
        long last = data.getLastDailyClaim();
        if (last <= 0) return false;
        return System.currentTimeMillis() - last > DAILY_STREAK_BREAK_MS;
    }

    public void ensureDailyStreakMatchesCalendar(Player p, PlayerData data) {
        if (data == null || p == null) return;
        boolean changed = false;
        if (isDailyStreakBroken(data) && data.getDailyStreak() != 0) {
            data.setDailyStreak(0);
            changed = true;
        }
        if (data.getDailyStreak() >= 7) {
            data.setDailyStreak(0);
            changed = true;
        }
        if (changed) {
            plugin.getPlayerDataManager().saveData(p.getUniqueId());
        }
    }

    public void tryClaimDaily(Player p) {
        PlayerData data = plugin.getPlayerDataManager().getData(p);
        long last = data.getLastDailyClaim();
        long now = System.currentTimeMillis();

        if (last > 0 && now - last < DAILY_CLAIM_COOLDOWN_MS) {
            long timeLeft = DAILY_CLAIM_COOLDOWN_MS - (now - last);
            p.sendMessage(ChatColor.RED + "Next reward available in: " + formatDuration(timeLeft));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        int streakBeforeReset = data.getDailyStreak();
        boolean calendarBreak = last > 0 && now - last > DAILY_STREAK_BREAK_MS;
        ensureDailyStreakMatchesCalendar(p, data);
        if (calendarBreak && streakBeforeReset > 0) {
            p.sendMessage(ChatUtil.channel("DAILY")
                    + ChatUtil.color("&7Missed a day &8· &fstreak reset to Day 1"));
        }

        int currentDay = data.getDailyStreak();
        if (currentDay >= 7) {
            currentDay = 0;
            data.setDailyStreak(0);
        }

        double money = DAILY_MONEY[currentDay];
        plugin.getEconomyManager().deposit(p, money, false);
        String keyExtras = grantKeyGrants(p, DAILY_KEYS[currentDay]);
        String itemExtras = grantItemGrants(p, dailyItemGrants[currentDay]);

        data.setDailyStreak(currentDay + 1);
        data.setLastDailyClaim(now);
        dailyAnnounced.put(p.getUniqueId(), false);

        plugin.getPlayerDataManager().saveData(p.getUniqueId());

        int claimedDay = currentDay + 1;
        String extras = keyExtras + itemExtras;
        // Broadcast only — the claimer sees this line too; no separate personal message.
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);

        Bukkit.broadcastMessage(ChatUtil.channel("DAILY")
                + ChatUtil.color("&f" + p.getName() + " &7claimed &eDay " + claimedDay
                + " &8» &a$" + (int) money + extras));

        plugin.getRetentionGUI().openDailyGUI(p);
    }

    // Helpers
    public String formatTime(long seconds) {
        long d = seconds / 86400;
        long h = (seconds % 86400) / 3600;
        long m = (seconds % 3600) / 60;
        if (d > 0) return d + "d " + h + "h";
        return h > 0 ? h + "h " + m + "m" : m + "m";
    }

    public String formatDuration(long millis) {
        long hours = TimeUnit.MILLISECONDS.toHours(millis);
        long minutes = TimeUnit.MILLISECONDS.toMinutes(millis) % 60;
        long secs = TimeUnit.MILLISECONDS.toSeconds(millis) % 60;
        return String.format("%02dh %02dm %02ds", hours, minutes, secs);
    }

    private String grantPlaytimeKeys(Player p, int tierIndex) {
        if (p == null || tierIndex < 0 || tierIndex >= PLAYTIME_KEYS.length) return "";
        StringBuilder extras = new StringBuilder();
        KeyGrant grant = PLAYTIME_KEYS[tierIndex];
        if (grant != null) {
            extras.append(issueKeyGrant(p, grant));
        }
        if (tierIndex == PLAYTIME_KEYS.length - 1 && PLAYTIME_14D_EXTRA_KEYS != null) {
            for (KeyGrant extra : PLAYTIME_14D_EXTRA_KEYS) {
                if (extra != null) {
                    extras.append(issueKeyGrant(p, extra));
                }
            }
        }
        return extras.toString();
    }

    private String grantKeyGrants(Player p, KeyGrant[] grants) {
        if (grants == null || grants.length == 0) return "";
        StringBuilder extras = new StringBuilder();
        for (KeyGrant grant : grants) {
            if (grant != null) {
                extras.append(issueKeyGrant(p, grant));
            }
        }
        return extras.toString();
    }

    private String issueKeyGrant(Player p, KeyGrant grant) {
        if (grant == null || grant.crateId == null || grant.amount <= 0) return "";
        if (plugin.getCrateManager() == null || plugin.getCrateManager().getCrate(grant.crateId) == null) {
            plugin.getLogger().warning("[Retention] Unknown crate id: " + grant.crateId);
            return "";
        }
        plugin.getCrateManager().giveKey(p, grant.crateId, grant.amount);
        String label = capitalizeCrate(grant.crateId);
        return " &8» &e+" + grant.amount + "x " + label + " Key" + (grant.amount > 1 ? "s" : "");
    }

    private String grantItemGrants(Player p, ItemGrant[] grants) {
        if (grants == null || grants.length == 0) return "";
        StringBuilder extras = new StringBuilder();
        for (ItemGrant grant : grants) {
            if (grant == null) continue;
            giveItemGrant(p, grant);
            extras.append(" &8» &b+").append(grant.loreLabel);
        }
        return extras.toString();
    }

    private void giveItemGrant(Player p, ItemGrant grant) {
        if (grant == null || grant.item == null) return;
        if (grant.giveCount <= 1) {
            ItemStack stack = grant.item.clone();
            java.util.HashMap<Integer, ItemStack> overflow = p.getInventory().addItem(stack);
            for (ItemStack left : overflow.values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
            return;
        }

        ItemStack single = grant.item.clone();
        single.setAmount(1);
        for (int i = 0; i < grant.giveCount; i++) {
            int slot = p.getInventory().firstEmpty();
            if (slot == -1) {
                p.getWorld().dropItemNaturally(p.getLocation(), single.clone());
            } else {
                p.getInventory().setItem(slot, single.clone());
            }
        }
        p.updateInventory();
    }

    private static String capitalizeCrate(String id) {
        if (id == null || id.isEmpty()) return "";
        return id.substring(0, 1).toUpperCase() + id.substring(1).toLowerCase();
    }

    private double getPlaytimeExtraMoney(int tierIndex) {
        if (tierIndex < 0 || tierIndex >= PLAYTIME_EXTRA_MONEY.length) return 0;
        return PLAYTIME_EXTRA_MONEY[tierIndex];
    }

    private String formatExtraMoneyExtras(double extraMoney) {
        if (extraMoney <= 0) return "";
        return " &8» &a+$" + (int) extraMoney + " Cash Deposit";
    }

    private void appendExtraMoneyLoreLine(java.util.List<String> lines, int tierIndex) {
        double extraMoney = getPlaytimeExtraMoney(tierIndex);
        if (extraMoney > 0) {
            lines.add(ChatColor.GREEN + "  • $" + (int) extraMoney + " Cash Deposit");
        }
    }

    /** Colored lore lines for playtime milestone items in {@link gg.theapex.core.gui.RetentionGUI}. */
    public java.util.List<String> getPlaytimeRewardLoreLines(int tierIndex) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (tierIndex < 0 || tierIndex >= PLAYTIME_MONEY.length) {
            return lines;
        }
        lines.add(ChatColor.GRAY + "Rewards:");
        lines.add(ChatColor.GREEN + "  • $" + (int) PLAYTIME_MONEY[tierIndex]);
        appendExtraMoneyLoreLine(lines, tierIndex);
        appendKeyLoreLines(lines, PLAYTIME_KEYS[tierIndex]);
        if (tierIndex == PLAYTIME_MONEY.length - 1 && PLAYTIME_14D_EXTRA_KEYS != null) {
            for (KeyGrant extra : PLAYTIME_14D_EXTRA_KEYS) {
                appendKeyLoreLines(lines, extra);
            }
        }
        appendItemLoreLines(lines, playtimeItemGrants[tierIndex]);
        return lines;
    }

    /** Colored lore lines for daily reward items in {@link gg.theapex.core.gui.RetentionGUI}. */
    public java.util.List<String> getDailyRewardLoreLines(int dayIndex) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (dayIndex < 0 || dayIndex >= DAILY_MONEY.length) {
            return lines;
        }
        lines.add(ChatColor.GREEN + "  • $" + (int) DAILY_MONEY[dayIndex]);
        if (dayIndex < DAILY_KEYS.length && DAILY_KEYS[dayIndex] != null) {
            for (KeyGrant grant : DAILY_KEYS[dayIndex]) {
                appendKeyLoreLines(lines, grant);
            }
        }
        if (dayIndex < dailyItemGrants.length) {
            appendItemLoreLines(lines, dailyItemGrants[dayIndex]);
        }
        return lines;
    }

    private void appendKeyLoreLines(java.util.List<String> lines, KeyGrant grant) {
        if (grant == null) return;
        String color = keyDisplayColor(grant.crateId);
        String label = capitalizeCrate(grant.crateId);
        lines.add(ChatColor.translateAlternateColorCodes('&',
                "  " + color + "• &f" + grant.amount + "x " + color + label + " &7Key"
                        + (grant.amount > 1 ? "s" : "")));
    }

    private void appendItemLoreLines(java.util.List<String> lines, ItemGrant[] grants) {
        if (grants == null) return;
        for (ItemGrant grant : grants) {
            if (grant != null) {
                lines.add(ChatColor.AQUA + "  • " + grant.loreLabel);
            }
        }
    }

    private static String keyDisplayColor(String crateId) {
        if (crateId == null) return "&f";
        switch (crateId.toLowerCase(java.util.Locale.ROOT)) {
            case "vote":   return "&d";
            case "spring": return "&e";
            case "kill":   return "&c";
            case "event":  return "&6";
            case "apex":   return "&5";
            case "koth":   return "&a";
            default:       return "&f";
        }
    }

    public int[] getPlaytimeMilestones() { return PLAYTIME_MILESTONES; }
    public double[] getPlaytimeMoney() { return PLAYTIME_MONEY; }
}
