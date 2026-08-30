package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class VoteManager {

    private final ApexCore plugin;
    private final ServerMetaStore serverMeta;
    private final Set<String> pendingRewards = new HashSet<>();

    /** Players who voted while in combat — rewards delivered when tag expires. */
    private final Set<UUID> combatDeferredRewards = ConcurrentHashMap.newKeySet();

    public static final int PARTY_GOAL = 50;

    private int partyVotes;

    public VoteManager(ApexCore plugin) {
        this.plugin = plugin;
        this.serverMeta = plugin.getServerMetaStore();
        this.serverMeta.migrateFromConfigIfPresent();
        this.partyVotes = serverMeta.loadVotePartyCount();
        serverMeta.ensureMonthlyVotePeriod();

        plugin.getLogger().info("[VOTE] VoteManager initialized - Party at: " + partyVotes + "/" + PARTY_GOAL);
        if (!serverMeta.isAvailable()) {
            plugin.getLogger().warning("[VOTE] MongoDB unavailable — vote party / monthly vote state will not persist.");
        }
    }

    public void processVoteParty() {
        this.partyVotes++;
        serverMeta.saveVotePartyCount(this.partyVotes);

        if (this.partyVotes % 10 == 0 && this.partyVotes != PARTY_GOAL) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&lVOTE PARTY &8» &e" + this.partyVotes + "&7/&e" + PARTY_GOAL + " &7votes reached!"));
        }

        if (this.partyVotes >= PARTY_GOAL) {
            triggerVoteParty();
        }
    }

    private void triggerVoteParty() {
        this.partyVotes = 0;
        serverMeta.saveVotePartyCount(0);

        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&6&lVOTE PARTY &8» &a&lGOAL REACHED! &fAll online players received a &eVote Key&f!"));

        for (Player player : Bukkit.getOnlinePlayers()) {
            plugin.getCrateManager().giveKey(player, "vote", 1);
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1.0f, 0.5f);
            player.sendMessage(ChatColor.GREEN + "You received a Vote Key from the VoteParty!");
        }
    }

    public int getPartyVotes() {
        return partyVotes;
    }

    public int getPartyGoal() {
        return PARTY_GOAL;
    }

    public void deferVoteReward(UUID uuid) {
        combatDeferredRewards.add(uuid);
    }

    public void deliverDeferredVoteRewards(Player player) {
        if (combatDeferredRewards.remove(player.getUniqueId())) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&b&lVOTE &8» &7You left combat — your vote rewards have been delivered!"));
            giveRewards(player);
            broadcastVote(player.getName());
        }
    }

    public void queueOfflineReward(String username) {
        pendingRewards.add(username.toLowerCase());
    }

    public boolean clearPendingReward(String username) {
        if (username == null || username.isEmpty()) return false;
        return pendingRewards.remove(username.toLowerCase());
    }

    public boolean hasPendingReward(String username) {
        if (username == null || username.isEmpty()) return false;
        return pendingRewards.contains(username.toLowerCase());
    }

    /** Clears vote party progress and pending vote deliveries for a map season reset. */
    public void resetForSeasonReset() {
        partyVotes = 0;
        serverMeta.saveVotePartyCount(0);
        pendingRewards.clear();
        combatDeferredRewards.clear();
    }

    public void checkPending(Player player) {
        if (pendingRewards.remove(player.getName().toLowerCase())) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    giveRewards(player);
                    broadcastVote(player.getName());
                }
            }, 40L);
        }
    }

    public void giveRewards(Player player) {
        try {
            boolean doubleVotesActive = WeekendRewardBoost.isVoteActive(plugin);
            int multiplier = WeekendRewardBoost.multiplier(plugin, WeekendRewardBoost.VOTE_CFG);

            int clanPoints = 10 * multiplier;
            int clanPointsGranted = 0;
            int teamTokensGranted = 0;
            Clan clan = null;
            if (plugin.getClanManager() != null) {
                clan = plugin.getClanManager().getClanByPlayer(player);
                if (clan != null) {
                    plugin.getClanManager().modifyCompetitivePoints(clan, clanPoints, true,
                            "vote-reward", player.getName(), "vote reward");
                    clanPointsGranted = clanPoints;
                }
            }

            // Tiny Team Token drip — flat (not weekend-doubled) to limit alt padding.
            if (clan != null && plugin.getTeamTokenManager() != null) {
                teamTokensGranted = plugin.getTeamTokenManager().awardFromConfig(
                        clan, "vote", player.getName(), "vote reward");
            }

            double money = plugin.getConfig().getDouble("vote.rewards.money", 400) * multiplier;
            if (plugin.getEconomyManager() != null) {
                plugin.getEconomyManager().deposit(player, money);
            }

            int keys = 1 * multiplier;
            // Low-chance bonus: 10% for one extra vote key
            if (ThreadLocalRandom.current().nextInt(100) < 10) {
                keys += 1;
                player.sendMessage(ChatUtil.color("&b&lVOTE &8» &6Lucky! &7You received an &eextra Vote Key&7!"));
            }
            if (plugin.getCrateManager() != null) {
                plugin.getCrateManager().giveKey(player, "vote", keys);
            }

            int baseXp = ThreadLocalRandom.current().nextInt(105, 305);
            int totalXp = baseXp * multiplier;
            plugin.getPlayerDataManager().addApexXp(player, totalXp);

            int vanillaXp = plugin.getConfig().getInt("vanilla-xp.vote", 15) * multiplier;
            VanillaXpUtil.awardFlat(plugin, player, vanillaXp);

            int mobMin = plugin.getConfig().getInt("vote.rewards.mobcoins-min", 50);
            int mobMax = plugin.getConfig().getInt("vote.rewards.mobcoins-max", 100);
            if (mobMax < mobMin) mobMax = mobMin;
            int baseMobCoins = mobMin >= mobMax
                    ? mobMin
                    : ThreadLocalRandom.current().nextInt(mobMin, mobMax + 1);
            int mobCoins = baseMobCoins * multiplier;
            if (mobCoins > 0 && plugin.getMobCoinManager() != null) {
                plugin.getMobCoinManager().addMobCoins(player, mobCoins);
            }

            if (plugin.getQuestManager() != null) {
                plugin.getQuestManager().onVote(player);
            }

            recordMonthlyVote(player);

            sendVoteRewardSummary(player, money, keys, totalXp, mobCoins, clanPointsGranted, teamTokensGranted, doubleVotesActive);
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
        } catch (Exception e) {
            player.sendMessage(ChatColor.RED + "An error occurred with your vote rewards. Please contact an admin.");
            plugin.getLogger().severe("[VOTE] Reward failure for " + player.getName() + ": " + e.getMessage());
        }
    }

    public void sendVoteRewardSummary(Player player, double money, int keys, int xp, int mobCoins,
                                      int clanPointsAwarded, int teamTokensAwarded, boolean doubleActive) {
        String moneyStr = String.format(Locale.US, "%,.2f", money);
        String keyWord = keys == 1 ? "vote key" : "vote keys";
        StringBuilder line = new StringBuilder();
        line.append("&a$").append(moneyStr);
        line.append("&7 · &e").append(keys).append(" ").append(keyWord);
        line.append("&7 · &b").append(xp).append(" Apex XP");
        if (mobCoins > 0) {
            line.append("&7 · &6").append(mobCoins).append(" MobCoins");
        }
        if (clanPointsAwarded > 0) {
            line.append("&7 · &6+").append(clanPointsAwarded).append(" team pts");
        }
        if (teamTokensAwarded > 0) {
            line.append("&7 · &b+").append(teamTokensAwarded).append(" team tokens");
        }
        player.sendMessage("");
        player.sendMessage(ChatUtil.color("  &d&lVOTE &8— &fThanks for supporting the server"));
        player.sendMessage(ChatUtil.color("  " + line));
        if (doubleActive) {
            player.sendMessage(ChatUtil.color("  &e✦ &7Double vote rewards applied"));
        }
        player.sendMessage("");
    }

    public void broadcastVote(String playerName) {
        Bukkit.broadcastMessage(ChatUtil.color(
                "&b&lVOTE &8» &f" + playerName + " &7voted! &8(&7/vote&8)"));
    }

    public void recordMonthlyVote(Player player) {
        if (player == null) return;
        serverMeta.ensureMonthlyVotePeriod();
        serverMeta.recordMonthlyVote(player);
    }

    public void ensureMonthlyVotePeriod() {
        serverMeta.ensureMonthlyVotePeriod();
    }

    public String getCurrentVoteMonth() {
        return serverMeta.getCurrentVoteMonth();
    }

    public int getMonthlyVotes(Player player) {
        if (player == null) return 0;
        return serverMeta.getMonthlyVoteCount(player.getUniqueId());
    }

    public List<MonthlyVoteEntry> getTopMonthlyVotes(int limit) {
        return serverMeta.getTopMonthlyVotes(limit);
    }

    public List<String> getVoteLinks() {
        List<String> links = plugin.getConfig().getStringList("vote.links");
        if (links != null && !links.isEmpty()) return links;

        List<String> fallback = new ArrayList<>();
        fallback.add("https://topminecraftservers.org/server/42570");
        fallback.add("https://minecraftservers.org/server/682214");
        fallback.add("https://minecraft.buzz/server/18480");
        fallback.add("https://minecraft-mp.com/server-s352777");
        fallback.add("https://minecraft-server-list.com/server/520717/vote/");
        return fallback;
    }

    public static final class MonthlyVoteEntry {
        private final String name;
        private final int votes;

        public MonthlyVoteEntry(String name, int votes) {
            this.name = name;
            this.votes = votes;
        }

        public String getName() { return name; }
        public int getVotes() { return votes; }
    }
}
