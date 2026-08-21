package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.quests.*;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * KitPvP daily/weekly quests. Progress persisted in Mongo via {@link PlayerDataManager}.
 */
public class CompetitiveQuestManager {

    private final ApexCore plugin;

    private final Map<UUID, List<CompetitiveQuest>> playerQuests = new ConcurrentHashMap<>();
    private long lastWeeklyResetEpochMs;
    private BukkitTask resetTask;
    private final Map<UUID, Long> lastProgressSaveMs = new ConcurrentHashMap<>();
    /** KoTH placement progress queued while solo winners were offline. */
    private final Map<UUID, int[]> pendingKothQuestProgress = new ConcurrentHashMap<>();

    private static final int DAILY_QUEST_COUNT = 1;
    private static final long DAILY_RESET_INTERVAL = 24 * 60 * 60 * 1000L;
    private static final long WEEKLY_RESET_INTERVAL = 7 * 24 * 60 * 60 * 1000L;
    private static final long QUEST_SAVE_THROTTLE_MS = 25_000L;

    private static final double DEFAULT_QUEST_CLAN_POINTS_EASY = 25;
    private static final double DEFAULT_QUEST_CLAN_POINTS_NORMAL = 100;
    private static final double DEFAULT_QUEST_CLAN_POINTS_HARD = 300;
    private static final double DEFAULT_QUEST_CLAN_POINTS_WEEKLY = 2000;

    public CompetitiveQuestManager(ApexCore plugin) {
        this.plugin = plugin;
        ServerMetaStore serverMeta = plugin.getServerMetaStore();
        if (serverMeta != null) {
            serverMeta.migrateFromConfigIfPresent();
            long stored = serverMeta.loadLastWeeklyResetMs();
            this.lastWeeklyResetEpochMs = stored > 0L ? stored : System.currentTimeMillis();
        } else {
            this.lastWeeklyResetEpochMs = System.currentTimeMillis();
        }
        startResetChecker();
    }

    private long currentWeeklyPeriodEndMs() {
        return lastWeeklyResetEpochMs + WEEKLY_RESET_INTERVAL;
    }

    /**
     * Hydrate from Mongo (called from {@link PlayerDataManager#loadProfile}).
     */
    public void importPlayerQuests(UUID uuid, List<Document> docs) {
        if (docs == null || docs.isEmpty()) return;
        List<CompetitiveQuest> list = new ArrayList<>();
        for (Document d : docs) {
            QuestDifficulty diff;
            try {
                diff = QuestDifficulty.valueOf(d.getString("diff"));
            } catch (Exception ex) {
                continue;
            }
            CompetitiveQuest q = QuestTemplate.fromPersistenceDocument(d, resolveClanPointReward(diff, questTypeOf(d)));
            if (q == null) continue;
            if (q.getDifficulty() == QuestDifficulty.WEEKLY && q.isExpired()) continue;
            list.add(q);
        }
        if (!list.isEmpty()) {
            playerQuests.put(uuid, list);
        }
    }

    public List<Document> exportPlayerQuests(UUID uuid) {
        List<CompetitiveQuest> list = playerQuests.get(uuid);
        if (list == null || list.isEmpty()) return Collections.emptyList();
        List<Document> out = new ArrayList<>(list.size());
        for (CompetitiveQuest q : list) {
            out.add(q.toPersistenceDocument());
        }
        return out;
    }

    /** Same ordering as {@link gg.theapex.core.gui.QuestGUI} (weekly first, then easy → hard). */
    public List<CompetitiveQuest> getDisplayQuests(Player p) {
        List<CompetitiveQuest> quests = new ArrayList<>(getPlayerQuests(p));
        quests.sort(Comparator.comparingInt(q -> {
            if (q.getDifficulty() == QuestDifficulty.WEEKLY) return 0;
            if (q.getDifficulty() == QuestDifficulty.EASY) return 1;
            if (q.getDifficulty() == QuestDifficulty.NORMAL) return 2;
            if (q.getDifficulty() == QuestDifficulty.HARD) return 3;
            return 9;
        }));
        return quests;
    }

    public double getStreakMultiplier(Player p) {
        PlayerData data = plugin.getPlayerDataManager().getData(p);
        return data != null ? QuestStreakMultiplier.multiplierForStreak(data.getQuestDailyStreak()) : 1.0;
    }

    public List<CompetitiveQuest> getPlayerQuests(Player p) {
        UUID uuid = p.getUniqueId();
        PlayerData data = plugin.getPlayerDataManager().getData(p);
        if (data == null) return Collections.emptyList();

        long last = data.getCompetitiveDailyMs();
        long now = System.currentTimeMillis();
        boolean expired = last == 0 || now - last > DAILY_RESET_INTERVAL;
        List<CompetitiveQuest> existing = playerQuests.get(uuid);

        if (existing != null && !existing.isEmpty() && !expired) {
            reconcileCompletedRewards(p, existing);
            return existing;
        }

        boolean dailyRollover = expired;
        generateDailyQuests(uuid, dailyRollover, data);

        if (last == 0 || expired) {
            data.setCompetitiveDailyMs(now);
            plugin.getPlayerDataManager().saveData(uuid);
        }

        List<CompetitiveQuest> loaded = playerQuests.getOrDefault(uuid, Collections.emptyList());
        reconcileCompletedRewards(p, loaded);
        return loaded;
    }

    private void generateDailyQuests(UUID uuid, boolean dailyRollover, PlayerData data) {
        List<CompetitiveQuest> prev = playerQuests.getOrDefault(uuid, Collections.emptyList());
        List<CompetitiveQuest> weeklyKeep = new ArrayList<>();
        if (dailyRollover) {
            if (!prev.isEmpty()) {
                updateQuestStreakAfterRollover(prev, data);
            }
            grantWeeklyStreakFreezeCharge(data);

            for (CompetitiveQuest q : prev) {
                if (q.getDifficulty() == QuestDifficulty.WEEKLY && !q.isExpired() && !q.isCompleted()) {
                    weeklyKeep.add(q);
                }
            }
        }

        List<CompetitiveQuest> quests = new ArrayList<>();
        boolean inClan = isPlayerInClan(uuid);
        Player online = Bukkit.getPlayer(uuid);
        addUniqueDailyQuests(quests, QuestDifficulty.EASY, online, inClan);
        addUniqueDailyQuests(quests, QuestDifficulty.NORMAL, online, inClan);
        addUniqueDailyQuests(quests, QuestDifficulty.HARD, online, inClan);
        quests.addAll(weeklyKeep);

        if (shouldOfferNewWeekly(quests)) {
            long weeklyExpiry = currentWeeklyPeriodEndMs();
            QuestTemplate weeklyTpl = QuestTemplate.getRandom(QuestDifficulty.WEEKLY, online, inClan);
            quests.add(weeklyTpl.createQuest(QuestDifficulty.WEEKLY, weeklyExpiry,
                    resolveClanPointReward(QuestDifficulty.WEEKLY, weeklyTpl.getType())));
        }

        playerQuests.put(uuid, quests);
    }

    private static int isoWeekKey() {
        Calendar c = Calendar.getInstance();
        c.setFirstDayOfWeek(Calendar.MONDAY);
        c.setMinimalDaysInFirstWeek(4);
        return c.getWeekYear() * 100 + c.get(Calendar.WEEK_OF_YEAR);
    }

    /** At most one streak-save charge per ISO week (granted on first daily rollover in that week). */
    private static void grantWeeklyStreakFreezeCharge(PlayerData data) {
        int wk = isoWeekKey();
        if (wk != data.getQuestStreakFreezeWeekKey()) {
            data.setQuestStreakFreezeWeekKey(wk);
            data.setQuestStreakFreezeAvailable(true);
        }
    }

    private static boolean allThreeDailyDifficultiesCompleted(List<CompetitiveQuest> prev) {
        EnumSet<QuestDifficulty> need = EnumSet.of(QuestDifficulty.EASY, QuestDifficulty.NORMAL, QuestDifficulty.HARD);
        EnumSet<QuestDifficulty> done = EnumSet.noneOf(QuestDifficulty.class);
        for (CompetitiveQuest q : prev) {
            if (q.getDifficulty() == QuestDifficulty.WEEKLY) continue;
            if (!need.contains(q.getDifficulty())) continue;
            if (q.isExpired() || !q.isCompleted()) return false;
            done.add(q.getDifficulty());
        }
        return done.equals(need);
    }

    private static void updateQuestStreakAfterRollover(List<CompetitiveQuest> prev, PlayerData data) {
        if (allThreeDailyDifficultiesCompleted(prev)) {
            data.setQuestDailyStreak(data.getQuestDailyStreak() + 1);
        } else {
            if (data.isQuestStreakFreezeAvailable()) {
                data.setQuestStreakFreezeAvailable(false);
            } else {
                data.setQuestDailyStreak(0);
            }
        }
    }

    /** Coins / Pass XP multiplier from daily quest streak (never combat). */
    public double getStreakRewardMultiplier(Player p) {
        PlayerData d = plugin.getPlayerDataManager().getData(p);
        if (d == null) return 1.0;
        return QuestStreakMultiplier.multiplierForStreak(d.getQuestDailyStreak());
    }

    public int getQuestDailyStreak(Player p) {
        PlayerData d = plugin.getPlayerDataManager().getData(p);
        return d != null ? d.getQuestDailyStreak() : 0;
    }

    private boolean isPlayerInClan(UUID uuid) {
        return plugin.getClanManager() != null && plugin.getClanManager().getClanByPlayer(uuid) != null;
    }

    private void addUniqueDailyQuests(List<CompetitiveQuest> quests, QuestDifficulty difficulty, Player player, boolean inClan) {
        List<QuestTemplate> templates = filterTemplatesForPlayer(
                new ArrayList<>(Arrays.asList(QuestTemplate.getTemplates(difficulty))), player, inClan);
        Collections.shuffle(templates);
        int count = Math.min(DAILY_QUEST_COUNT, templates.size());
        List<QuestTemplate> picked = new ArrayList<>(count);
        for (QuestTemplate tpl : templates) {
            if (picked.size() >= count) break;
            if (conflictsWithSilverGrindPick(tpl, picked)) continue;
            picked.add(tpl);
        }
        for (QuestTemplate tpl : picked) {
            quests.add(tpl.createQuest(difficulty, 0, resolveClanPointReward(difficulty, tpl.getType())));
        }
    }

    private static QuestType questTypeOf(Document d) {
        if (d == null) return null;
        try {
            return QuestTemplate.valueOf(d.getString("tpl")).getType();
        } catch (Exception ex) {
            return null;
        }
    }

    private double resolveClanPointReward(QuestDifficulty difficulty, QuestType type) {
        if (difficulty == null) return 0;
        String key;
        double fallback;
        switch (difficulty) {
            case EASY:
                key = "clan-points.quest-easy";
                fallback = DEFAULT_QUEST_CLAN_POINTS_EASY;
                break;
            case NORMAL:
                key = "clan-points.quest-normal";
                fallback = DEFAULT_QUEST_CLAN_POINTS_NORMAL;
                break;
            case HARD:
                key = "clan-points.quest-hard";
                fallback = DEFAULT_QUEST_CLAN_POINTS_HARD;
                break;
            case WEEKLY:
                key = "clan-points.quest-weekly";
                fallback = DEFAULT_QUEST_CLAN_POINTS_WEEKLY;
                break;
            default:
                return 0;
        }
        double amount = plugin.getConfig().getDouble(key, fallback);
        if (difficulty == QuestDifficulty.WEEKLY && (type == null || !type.paysWeeklyTeamPoints())) {
            return 0;
        }
        return amount;
    }

    private static List<QuestTemplate> filterTemplatesForPlayer(List<QuestTemplate> templates, Player player, boolean inClan) {
        List<QuestTemplate> filtered = new ArrayList<>();
        for (QuestTemplate tpl : templates) {
            if (!inClan && QuestTemplate.isClanGated(tpl.getType())) continue;
            if (!tpl.canReceive(player)) continue;
            filtered.add(tpl);
        }
        if (!filtered.isEmpty()) return filtered;
        for (QuestTemplate tpl : templates) {
            if (QuestTemplate.isClanGated(tpl.getType())) continue;
            if (tpl.isRankGated()) continue;
            filtered.add(tpl);
        }
        return filtered.isEmpty() ? templates : filtered;
    }

    /** Same silverfish grind — only one of kill-count vs star-collect per daily tier. */
    private static boolean conflictsWithSilverGrindPick(QuestTemplate candidate, List<QuestTemplate> picked) {
        QuestType t = candidate.getType();
        if (t != QuestType.KILL_SILVERMITES && t != QuestType.COLLECT_NETHERSTARS) {
            return false;
        }
        for (QuestTemplate p : picked) {
            QuestType pt = p.getType();
            if (pt == QuestType.KILL_SILVERMITES || pt == QuestType.COLLECT_NETHERSTARS) {
                return true;
            }
        }
        return false;
    }

    private boolean shouldOfferNewWeekly(List<CompetitiveQuest> current) {
        for (CompetitiveQuest q : current) {
            if (q.getDifficulty() == QuestDifficulty.WEEKLY && !q.isExpired() && !q.isCompleted()) {
                return false;
            }
        }
        return System.currentTimeMillis() < currentWeeklyPeriodEndMs();
    }

    public void addProgress(Player p, QuestType type, int amount) {
        if (amount <= 0) return;
        QuestType normalized = type == QuestType.KILL_PLAYER ? QuestType.KILL_PLAYERS : type;

        List<CompetitiveQuest> quests = getPlayerQuests(p);
        boolean updated = false;

        for (CompetitiveQuest quest : quests) {
            if (quest.getType() != normalized || quest.isExpired()) continue;
            if (quest.isCompleted()) {
                if (!quest.isRewardClaimed()) {
                    onQuestComplete(p, quest);
                    updated = true;
                }
                continue;
            }
            int oldProgress = quest.getProgress();
            quest.addProgress(amount);
            updated = true;
            if (oldProgress < quest.getTarget() && quest.isCompleted()) {
                onQuestComplete(p, quest);
            }
        }

        if (updated) {
            maybeThrottledSave(p.getUniqueId());
        }
    }

    private void reconcileCompletedRewards(Player p, List<CompetitiveQuest> quests) {
        if (quests == null || quests.isEmpty()) return;
        boolean touched = false;
        for (CompetitiveQuest quest : quests) {
            if (!quest.isCompleted() || quest.isExpired() || quest.isRewardClaimed()) continue;
            onQuestComplete(p, quest);
            touched = true;
        }
        if (touched) {
            maybeThrottledSave(p.getUniqueId());
        }
    }

    private void maybeThrottledSave(UUID uuid) {
        long now = System.currentTimeMillis();
        Long prev = lastProgressSaveMs.get(uuid);
        if (prev != null && now - prev < QUEST_SAVE_THROTTLE_MS) return;
        lastProgressSaveMs.put(uuid, now);
        plugin.getPlayerDataManager().saveData(uuid);
    }

    public void savePlayerQuestsNow(UUID uuid) {
        lastProgressSaveMs.put(uuid, System.currentTimeMillis());
        plugin.getPlayerDataManager().saveData(uuid);
    }

    private void onQuestComplete(Player p, CompetitiveQuest quest) {
        if (quest.isRewardClaimed()) return;
        quest.setRewardClaimed(true);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 2f);
        p.sendMessage("");
        p.sendMessage(ChatUtil.channel("QUEST")
                + ChatUtil.color("&7You completed &f" + quest.getName() + "&7."));

        PlayerData pdata = plugin.getPlayerDataManager().getData(p);
        double mult = pdata != null ? QuestStreakMultiplier.multiplierForStreak(pdata.getQuestDailyStreak()) : 1.0;

        List<String> rewards = new ArrayList<>();
        if (quest.getCoinReward() > 0 && plugin.getEconomyManager() != null) {
            double coins = quest.getCoinReward() * mult;
            plugin.getEconomyManager().deposit(p, coins, false);
            rewards.add(ChatColor.GREEN + "$" + String.format("%,.2f", coins));
        }

        if (quest.getExpReward() > 0) {
            int xp = (int) Math.round(quest.getExpReward() * mult);
            if (xp > 0) {
                plugin.getPlayerDataManager().addApexXp(p, xp);
                rewards.add(ChatColor.AQUA + String.valueOf(xp) + " Pass XP");
            }
        }

        if (quest.getClanPointReward() > 0 && plugin.getClanManager() != null) {
            double applied = plugin.getClanManager().awardClanPoints(
                    p, quest.getClanPointReward(), true, false, "quest-reward");
            if (applied > 0) {
                rewards.add(ChatColor.GOLD + ClanManager.formatClanPoints(applied) + " Team Points");
            }
        }

        if (quest.getItemReward() != null && quest.getItemReward().getType() != Material.AIR) {
            ItemStack itemReward = quest.getItemReward().clone();
            // Keep quest star rewards identical to Silverfish grind stars (same lore/meta/sellability).
            if (itemReward.getType() == Material.NETHER_STAR && plugin.getGrindingMobManager() != null) {
                itemReward = plugin.getGrindingMobManager().createGrindNetherStarReward(itemReward.getAmount());
            }
            HashMap<Integer, ItemStack> overflow = p.getInventory().addItem(itemReward);
            for (ItemStack left : overflow.values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
            String itemName = itemReward.hasItemMeta() && itemReward.getItemMeta().hasDisplayName()
                    ? ChatColor.stripColor(itemReward.getItemMeta().getDisplayName())
                    : ChatUtil.formatMaterial(itemReward.getType().name());
            rewards.add(ChatColor.LIGHT_PURPLE + "" + itemReward.getAmount() + "x " + itemName);
        }

        if (mult > 1.0001 && pdata != null) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&7Streak bonus &8(&e" + pdata.getQuestDailyStreak() + " day" + (pdata.getQuestDailyStreak() == 1 ? "" : "s")
                            + "&8) &8» &fx" + String.format("%.2f", mult) + " &7on cash & Pass XP"));
        }

        if (!rewards.isEmpty()) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&7Rewards &8» &f" + String.join(ChatColor.DARK_GRAY + " • " + ChatColor.WHITE, rewards)));
        }
        p.sendMessage("");

        if (quest.getDifficulty() == QuestDifficulty.HARD || quest.getDifficulty() == QuestDifficulty.WEEKLY) {
            BroadcastUtil.inline("&f" + p.getName() + " &7completed "
                    + quest.getDifficulty().getColor() + quest.getName() + "&7.");
        }

        if (quest.getDifficulty() != QuestDifficulty.WEEKLY) {
            bumpWeeklyCompletionist(p);
        }
    }

    private void bumpWeeklyCompletionist(Player p) {
        List<CompetitiveQuest> quests = playerQuests.get(p.getUniqueId());
        if (quests == null) return;
        boolean touched = false;
        for (CompetitiveQuest q : quests) {
            if (q.getType() != QuestType.COMPLETE_QUESTS || q.isCompleted() || q.isExpired()) continue;
            int oldProgress = q.getProgress();
            q.addProgress(1);
            touched = true;
            if (oldProgress < q.getTarget() && q.isCompleted()) {
                onQuestComplete(p, q);
            }
        }
        if (touched) {
            maybeThrottledSave(p.getUniqueId());
        }
    }

    public List<CompetitiveQuest> getQuestsByDifficulty(Player p, QuestDifficulty difficulty) {
        List<CompetitiveQuest> filtered = new ArrayList<>();
        for (CompetitiveQuest quest : getPlayerQuests(p)) {
            if (quest.getDifficulty() == difficulty) {
                filtered.add(quest);
            }
        }
        return filtered;
    }

    public CompetitiveQuest getWeeklyQuest(Player p) {
        for (CompetitiveQuest quest : getPlayerQuests(p)) {
            if (quest.getDifficulty() == QuestDifficulty.WEEKLY) {
                return quest;
            }
        }
        return null;
    }

    private void startResetChecker() {
        resetTask = new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();

                if (now - lastWeeklyResetEpochMs > WEEKLY_RESET_INTERVAL) {
                    lastWeeklyResetEpochMs = now;
                    saveWeeklyResetEpoch();
                    Bukkit.broadcastMessage(ChatUtil.channel("QUESTS")
                            + ChatUtil.color("&7New weekly quests are available."));
                    Bukkit.broadcastMessage(ChatUtil.color("&7Open &e/quests &7to view them."));
                    for (List<CompetitiveQuest> quests : playerQuests.values()) {
                        quests.removeIf(q -> q.getDifficulty() == QuestDifficulty.WEEKLY);
                    }
                }

                for (List<CompetitiveQuest> quests : playerQuests.values()) {
                    quests.removeIf(CompetitiveQuest::isExpired);
                }
            }
        }.runTaskTimer(plugin, 6000L, 6000L);
    }

    public String getProgressSummary(Player p) {
        List<CompetitiveQuest> quests = getPlayerQuests(p);
        int completed = 0;
        int total = quests.size();
        for (CompetitiveQuest quest : quests) {
            if (quest.isCompleted()) completed++;
        }
        return ChatColor.GOLD + "" + completed + ChatColor.GRAY + "/" + ChatColor.YELLOW + total +
                ChatColor.GRAY + " completed";
    }

    public boolean rerollQuest(Player p, CompetitiveQuest quest, double cost) {
        if (quest.getDifficulty() == QuestDifficulty.WEEKLY) {
            p.sendMessage(ChatColor.RED + "You cannot reroll a weekly quest.");
            return false;
        }
        if (plugin.getEconomyManager() == null || plugin.getEconomyManager().getBalance(p) < cost) {
            p.sendMessage(ChatColor.RED + "You need $" + String.format("%,.2f", cost) + " to reroll this quest!");
            return false;
        }
        plugin.getEconomyManager().withdraw(p, cost);
        QuestTemplate rerollTpl = QuestTemplate.getRandom(quest.getDifficulty(), p, isPlayerInClan(p.getUniqueId()));
        CompetitiveQuest newQuest = rerollTpl.createQuest(quest.getDifficulty(), quest.getExpiryTime(),
                resolveClanPointReward(quest.getDifficulty(), rerollTpl.getType()));
        List<CompetitiveQuest> quests = getPlayerQuests(p);
        int index = quests.indexOf(quest);
        if (index >= 0) {
            quests.set(index, newQuest);
        }
        p.sendMessage(ChatColor.GREEN + "Quest rerolled!");
        p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
        savePlayerQuestsNow(p.getUniqueId());
        return true;
    }

    /**
     * Queues KoTH placement progress for an offline solo player (delivered on next login).
     */
    public void queuePendingKothQuestProgress(UUID uuid, boolean placeTop3, boolean winKoth) {
        if (uuid == null || (!placeTop3 && !winKoth)) return;
        pendingKothQuestProgress.merge(uuid, new int[]{
                placeTop3 ? 1 : 0,
                winKoth ? 1 : 0
        }, (a, b) -> new int[]{a[0] + b[0], a[1] + b[1]});
    }

    public void applyPendingKothQuestProgress(Player p) {
        if (p == null) return;
        int[] pending = pendingKothQuestProgress.remove(p.getUniqueId());
        if (pending == null) return;
        if (pending[0] > 0) addProgress(p, QuestType.PLACE_TOP_3, pending[0]);
        if (pending[1] > 0) addProgress(p, QuestType.WIN_KOTH, pending[1]);
    }

    public void unloadPlayer(UUID uuid) {
        playerQuests.remove(uuid);
        lastProgressSaveMs.remove(uuid);
    }

    /**
     * Clears all quest memory and restarts the weekly epoch (used with a full Mongo player wipe).
     */
    public void resetForNewMapSeason() {
        playerQuests.clear();
        lastProgressSaveMs.clear();
        pendingKothQuestProgress.clear();
        lastWeeklyResetEpochMs = System.currentTimeMillis();
        saveWeeklyResetEpoch();
    }

    public void shutdown() {
        if (resetTask != null) {
            resetTask.cancel();
            resetTask = null;
        }
        saveWeeklyResetEpoch();
        playerQuests.clear();
        lastProgressSaveMs.clear();
    }

    private void saveWeeklyResetEpoch() {
        ServerMetaStore serverMeta = plugin.getServerMetaStore();
        if (serverMeta != null) {
            serverMeta.saveLastWeeklyResetMs(lastWeeklyResetEpochMs);
        }
    }
}
