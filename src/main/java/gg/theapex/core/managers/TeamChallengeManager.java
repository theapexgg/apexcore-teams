package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.TeamChallenge;
import gg.theapex.core.clans.TeamChallengeType;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Weekly Team Challenges — 3 offered, 2 claimable.
 *
 * <p>Kill progress must only be fed from {@code KillListener}'s existing
 * {@code countKill} gate. No per-kill Mongo / AltManager lookups.
 */
public class TeamChallengeManager {

    private static final long WEEKLY_RESET_INTERVAL = 7L * 24L * 60L * 60L * 1000L;

    private final ApexCore plugin;
    private long weekEpochMs;
    private BukkitTask resetTask;
    private BukkitTask onlineTask;

    public TeamChallengeManager(ApexCore plugin) {
        this.plugin = plugin;
        ServerMetaStore meta = plugin.getServerMetaStore();
        if (meta != null) {
            long stored = meta.loadLastTeamChallengeResetMs();
            this.weekEpochMs = stored > 0L ? stored : System.currentTimeMillis();
            if (stored <= 0L) meta.saveLastTeamChallengeResetMs(this.weekEpochMs);
        } else {
            this.weekEpochMs = System.currentTimeMillis();
        }
        startTasks();
    }

    public void shutdown() {
        if (resetTask != null) resetTask.cancel();
        if (onlineTask != null) onlineTask.cancel();
    }

    /** Restarts the weekly challenge epoch after a full clan wipe. */
    public void resetForNewMapSeason() {
        weekEpochMs = System.currentTimeMillis();
        ServerMetaStore meta = plugin.getServerMetaStore();
        if (meta != null) meta.saveLastTeamChallengeResetMs(weekEpochMs);
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("team-challenges.enabled", true);
    }

    public int getMaxClaimable() {
        return Math.max(1, plugin.getConfig().getInt("team-challenges.max-claimable", 2));
    }

    public int getOfferedCount() {
        return Math.max(1, plugin.getConfig().getInt("team-challenges.offered", 3));
    }

    public long getWeekEpochMs() {
        return weekEpochMs;
    }

    private int minPlaytimeSeconds() {
        return Math.max(0, plugin.getConfig().getInt("team-challenges.min-playtime-seconds", 7200));
    }

    private long minRosterTenureMs() {
        return Math.max(0L, plugin.getConfig().getLong("team-challenges.min-roster-tenure-ms", 86_400_000L));
    }

    /** Eligible contributor: playtime floor + roster tenure. */
    public boolean isEligibleContributor(Clan clan, Player player) {
        if (clan == null || player == null) return false;
        if (!clan.getMembers().containsKey(player.getUniqueId())) return false;
        if (!clan.hasRosterTenure(player.getUniqueId(), minRosterTenureMs())) return false;

        if (plugin.getPlayerDataManager() == null) return true;
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) return false;
        return data.getPlaytimeSeconds() >= minPlaytimeSeconds();
    }

    public List<TeamChallenge> getOrRefreshChallenges(Clan clan) {
        if (clan == null || !isEnabled()) return Collections.emptyList();
        ensureWeekCurrent();
        if (clan.getWeeklyChallengeEpochMs() != weekEpochMs
                || clan.getWeeklyChallenges().isEmpty()) {
            regenerate(clan);
        }
        return clan.getWeeklyChallenges();
    }

    public void regenerate(Clan clan) {
        if (clan == null) return;
        List<TeamChallenge> pool = loadTemplatePool();
        Collections.shuffle(pool, ThreadLocalRandom.current());
        int want = getOfferedCount();
        List<TeamChallenge> offered = new ArrayList<TeamChallenge>();

        // Always offer at least one Team Points challenge when the pool has any.
        for (int i = 0; i < pool.size(); i++) {
            if (pool.get(i).getPointsReward() > 0) {
                offered.add(pool.remove(i));
                break;
            }
        }

        for (int i = 0; i < pool.size() && offered.size() < want; i++) {
            offered.add(pool.get(i));
        }
        // Fallback if config is empty/malformed.
        while (offered.size() < want) {
            offered.add(new TeamChallenge(
                    "fallback-kills-" + offered.size(),
                    TeamChallengeType.TEAM_KILLS,
                    "Team Kills",
                    "Get eligible team kills.",
                    25,
                    40,
                    offered.isEmpty() ? 35 : 0));
        }
        Collections.shuffle(offered, ThreadLocalRandom.current());
        clan.setWeeklyChallenges(offered);
        clan.setWeeklyChallengesClaimed(0);
        clan.setWeeklyChallengeEpochMs(weekEpochMs);
        if (plugin.getClanManager() != null) plugin.getClanManager().saveClan(clan);
    }

    /**
     * Feed an anti-farm-gated kill into challenge progress.
     * Caller must already have verified {@code countKill}.
     */
    public void onEligibleKill(Player killer, Player victim) {
        if (!isEnabled() || killer == null || victim == null) return;
        if (plugin.getClanManager() == null) return;

        Clan clan = plugin.getClanManager().getClanByPlayer(killer);
        if (clan == null) return;
        if (!isEligibleContributor(clan, killer)) return;

        // Historical AltManager IP links are intentionally NOT checked here —
        // lookup() is a synchronous Mongo round-trip and this is a kill hot path.
        // Live-IP exclusion already lives in KillFarmGuard.shouldCountKill().

        boolean changed = false;
        for (TeamChallenge challenge : getOrRefreshChallenges(clan)) {
            if (challenge.addKillProgress(killer.getUniqueId(), victim.getUniqueId())) {
                changed = true;
            }
        }
        if (changed && plugin.getClanManager() != null) {
            plugin.getClanManager().saveClanDeferred(clan);
        }
    }

    /** Feed a fish catch into challenge progress. */
    public void onFishCatch(Player catcher, boolean rareOrBetter) {
        if (!isEnabled() || catcher == null) return;
        if (plugin.getClanManager() == null) return;

        Clan clan = plugin.getClanManager().getClanByPlayer(catcher);
        if (clan == null) return;
        if (!isEligibleContributor(clan, catcher)) return;

        boolean changed = false;
        for (TeamChallenge challenge : getOrRefreshChallenges(clan)) {
            if (challenge.addFishProgress(catcher.getUniqueId(), rareOrBetter)) {
                changed = true;
            }
        }
        if (changed && plugin.getClanManager() != null) {
            plugin.getClanManager().saveClan(clan);
        }
    }

    /**
     * Feed a fishing catch into challenge progress (FISH_CATCHES / RARE_FISH).
     * Called from {@code FishingManager.handleCatch} — one call per landed catch.
     */
    public void onFishCaught(Player player, boolean rareOrBetter) {
        if (!isEnabled() || player == null) return;
        if (plugin.getClanManager() == null) return;

        Clan clan = plugin.getClanManager().getClanByPlayer(player);
        if (clan == null) return;
        if (!isEligibleContributor(clan, player)) return;

        boolean changed = false;
        for (TeamChallenge challenge : getOrRefreshChallenges(clan)) {
            if (challenge.addFishProgress(rareOrBetter)) {
                changed = true;
            }
        }
        if (changed) {
            plugin.getClanManager().saveClan(clan);
        }
    }

    /**
     * Feed a clan-level event win/capture into challenge progress.
     * No playtime/tenure gate — the event itself is the contest.
     */
    public void onEventProgress(Clan clan, TeamChallengeType type) {
        if (!isEnabled() || clan == null || type == null) return;

        boolean changed = false;
        for (TeamChallenge challenge : getOrRefreshChallenges(clan)) {
            if (challenge.addEventProgress(type)) {
                changed = true;
            }
        }
        if (changed && plugin.getClanManager() != null) {
            plugin.getClanManager().saveClan(clan);
        }
    }

    /**
     * Claim a completed challenge. Enforces the 2-of-3 weekly claim cap.
     *
     * @return null on success, otherwise an error message
     */
    public String claim(Player player, Clan clan, int index) {
        if (!isEnabled()) return "Team Challenges are disabled.";
        if (player == null || clan == null) return "Invalid team.";
        List<TeamChallenge> list = getOrRefreshChallenges(clan);
        if (index < 0 || index >= list.size()) return "Unknown challenge.";

        TeamChallenge challenge = list.get(index);
        if (!challenge.isComplete()) return "Challenge is not complete yet.";
        if (challenge.isClaimed()) return "Already claimed.";
        if (clan.getWeeklyChallengesClaimed() >= getMaxClaimable()) {
            return "Your team already claimed " + getMaxClaimable() + " challenges this week.";
        }

        challenge.setClaimed(true);
        clan.setWeeklyChallengesClaimed(clan.getWeeklyChallengesClaimed() + 1);

        String source = "challenge-" + challenge.getTemplateId();
        if (plugin.getTeamTokenManager() != null && challenge.getTokenReward() > 0) {
            plugin.getTeamTokenManager().award(clan, challenge.getTokenReward(),
                    source, player.getName(), challenge.getDisplayName());
        }
        int points = claimablePoints(challenge);
        if (plugin.getClanManager() != null && points > 0) {
            plugin.getClanManager().modifyCompetitivePoints(clan, points, true,
                    source, player.getName(), challenge.getDisplayName());
        }
        if (plugin.getClanManager() != null) plugin.getClanManager().saveClan(clan);
        if (plugin.getAccoladeManager() != null) plugin.getAccoladeManager().onChallengeClaimed(clan);

        clan.broadcast(ChatUtil.channel("TEAM")
                + ChatUtil.color("&f" + player.getName()
                + " &7claimed &b" + challenge.getDisplayName()
                + formatClaimRewards(challenge)));
        return null;
    }

    private static String formatClaimRewards(TeamChallenge challenge) {
        StringBuilder sb = new StringBuilder();
        if (challenge.getTokenReward() > 0) {
            sb.append("&b+").append(challenge.getTokenReward()).append(" &7Team Tokens");
        }
        int points = claimablePoints(challenge);
        if (points > 0) {
            if (sb.length() > 0) sb.append("&7, ");
            sb.append("&6+").append(points).append(" &7Team Points");
        }
        if (sb.length() == 0) return ".";
        return " &7(" + sb.toString() + "&7).";
    }

    /** Kill boards are farmable — tokens only, never Team Points. */
    private static int claimablePoints(TeamChallenge challenge) {
        if (challenge == null) return 0;
        TeamChallengeType type = challenge.getTypeEnum();
        if (type == TeamChallengeType.TEAM_KILLS || type == TeamChallengeType.UNIQUE_OPPONENTS) {
            return 0;
        }
        return challenge.getPointsReward();
    }

    private void startTasks() {
        resetTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                ensureWeekCurrent();
            }
        }, 6000L, 6000L);

        onlineTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                tickMembersOnline();
            }
        }, 200L, 200L);
    }

    private void ensureWeekCurrent() {
        long now = System.currentTimeMillis();
        if (now - weekEpochMs <= WEEKLY_RESET_INTERVAL) return;
        weekEpochMs = now;
        ServerMetaStore meta = plugin.getServerMetaStore();
        if (meta != null) meta.saveLastTeamChallengeResetMs(weekEpochMs);

        Bukkit.broadcastMessage(ChatUtil.channel("TEAM")
                + ChatUtil.color("&7A new week of Team Challenges is available."));
        Bukkit.broadcastMessage(ChatUtil.color("&7Open &e/team challenges &7to view them."));
        if (plugin.getClanManager() == null) return;
        for (Clan clan : plugin.getClanManager().getAllClans()) {
            regenerate(clan);
        }
    }

    private void tickMembersOnline() {
        if (!isEnabled() || plugin.getClanManager() == null) return;
        for (Clan clan : plugin.getClanManager().getAllClans()) {
            int eligibleOnline = 0;
            for (Player p : clan.getOnlineMembers()) {
                if (isEligibleContributor(clan, p)) eligibleOnline++;
            }
            if (eligibleOnline <= 0) continue;

            boolean changed = false;
            for (TeamChallenge challenge : getOrRefreshChallenges(clan)) {
                if (challenge.updateOnlinePeak(eligibleOnline)) changed = true;
            }
            if (changed) plugin.getClanManager().saveClan(clan);
        }
    }

    private List<TeamChallenge> loadTemplatePool() {
        List<TeamChallenge> pool = new ArrayList<TeamChallenge>();
        ConfigurationSection root = plugin.getConfig().getConfigurationSection("team-challenges.pool");
        if (root == null) {
            pool.add(new TeamChallenge("kills-25", TeamChallengeType.TEAM_KILLS,
                    "Bloodied Banner", "Score 25 eligible team kills.", 25, 40, 0));
            pool.add(new TeamChallenge("unique-15", TeamChallengeType.UNIQUE_OPPONENTS,
                    "Wide Net", "Eliminate 15 unique opponents.", 15, 50, 0));
            pool.add(new TeamChallenge("contributors-3", TeamChallengeType.UNIQUE_CONTRIBUTORS,
                    "Squad Work", "3 unique members each score a kill.", 3, 45, 0));
            pool.add(new TeamChallenge("koth-1", TeamChallengeType.KOTH_WINS,
                    "Hill Taken", "Win 1 KoTH as a team.", 1, 20, 100));
            return pool;
        }

        for (String key : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) continue;
            TeamChallengeType type = TeamChallengeType.fromString(sec.getString("type", ""));
            if (type == null) continue;
            pool.add(new TeamChallenge(
                    key,
                    type,
                    sec.getString("name", key),
                    sec.getString("description", ""),
                    sec.getInt("target", 10),
                    sec.getInt("tokens", 40),
                    sec.getInt("points", 0)));
        }
        return pool;
    }
}
