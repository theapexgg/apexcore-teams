package gg.theapex.core.boss;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.Accolade;
import gg.theapex.core.data.Clan;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * End-of-fight payouts (kill only): team Tokens/cash + small TP sprinkle,
 * top-5 damage keys, and Boss Cache for every eligible fighter.
 */
public class BossRewardService {

    private static final String[] TEAM_RANKS = {"first", "second", "third", "fourth", "fifth"};
    private static final String[] INDIV_RANKS = {"first", "second", "third", "fourth", "fifth"};
    private static final String[] TOKEN_KEYS = {
            "boss-team-first", "boss-team-second", "boss-team-third", "boss-team-fourth", "boss-team-fifth"
    };

    private final ApexCore plugin;

    public BossRewardService(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void payout(BossDefinition def, BossDamageTracker tracker, String endReason) {
        if (def == null || tracker == null) return;

        double mult = def.getRarity().teamMultiplier;
        double totalEligible = tracker.totalEligibleDamage();

        List<Map.Entry<String, Double>> teams = sortTeams(tracker);
        List<BossDamageTracker.PlayerDamage> players = tracker.sortedEligibleByDamage();

        StringBuilder staffDump = new StringBuilder();
        staffDump.append("Boss=").append(def.getId())
                .append(" rarity=").append(def.getRarity().configKey)
                .append(" end=").append(endReason)
                .append(" eligiblePlayers=").append(players.size())
                .append(" teams=").append(teams.size());

        // ── Team placements ────────────────────────────────────────────────
        List<String> teamLines = new ArrayList<String>();
        for (int i = 0; i < teams.size() && i < 5; i++) {
            Map.Entry<String, Double> e = teams.get(i);
            double pct = totalEligible > 0 ? (e.getValue() / totalEligible) * 100.0 : 0;
            double minPct = getTeamMinPercent(def, TEAM_RANKS[i]);
            if (pct + 0.0001 < minPct) continue;

            Clan clan = findClan(e.getKey());
            if (clan == null) continue;

            int tp = getTeamPoints(def, TEAM_RANKS[i]);
            int tokens = scale(getTeamTokens(def, TEAM_RANKS[i]), mult);
            int money = scale(getTeamMoney(def, TEAM_RANKS[i]), mult);

            if (tp > 0 && plugin.getClanManager() != null) {
                plugin.getClanManager().modifyCompetitivePoints(
                        clan, tp, true, "boss-" + def.getId() + "-team-" + (i + 1), "system",
                        def.getPlainName() + " #" + (i + 1));
            }
            if (tokens > 0 && plugin.getTeamTokenManager() != null) {
                int fromConfig = plugin.getTeamTokenManager().getConfiguredTokens(TOKEN_KEYS[i]);
                int award = fromConfig > 0 ? scale(fromConfig, mult) : tokens;
                plugin.getTeamTokenManager().award(clan, award, TOKEN_KEYS[i], "system",
                        def.getPlainName() + " #" + (i + 1));
            }
            if (money > 0) {
                clan.deposit(money, def.getPlainName() + " #" + (i + 1));
            }

            teamLines.add("&e#" + (i + 1) + " &f" + clan.getName()
                    + ApexTypography.SEP_META + "&7" + String.format("%.1f", pct) + "%"
                    + (tp > 0 ? " &a+" + tp + " TP" : "")
                    + (tokens > 0 ? " &b+" + tokens + " Tokens" : "")
                    + (money > 0 ? " &a+$" + money : ""));
            staffDump.append(" | TEAM#").append(i + 1).append("=").append(clan.getName())
                    .append(" pct=").append(String.format("%.1f", pct))
                    .append(" tp=").append(tp).append(" tok=").append(tokens)
                    .append(" $=").append(money);
        }

        // ── Individual top-5 damage + kill participation ───────────────────
        List<String> indivLines = new ArrayList<String>();
        int killMoney = scale(getKillMoney(), mult);

        for (int i = 0; i < players.size(); i++) {
            BossDamageTracker.PlayerDamage pd = players.get(i);
            double pctOfMax = (pd.damage / Math.max(1.0, def.getHealth())) * 100.0;
            Player online = Bukkit.getPlayer(pd.uuid);

            if (i < 5 && i < INDIV_RANKS.length && pctOfMax + 0.0001 >= getIndivMinPercent(INDIV_RANKS[i])) {
                payDamagePlace(def, online, pd.uuid, i, pctOfMax, mult, indivLines, staffDump);
            }

            // Kill reward — every eligible fighter
            if (online != null && online.isOnline()) {
                if (killMoney > 0 && plugin.getEconomyManager() != null) {
                    plugin.getEconomyManager().deposit(online, killMoney, false);
                }
                BossCacheLootTable.roll(plugin, online, def.getRarity());
                online.sendMessage(ApexTypography.channelLine("BOSS",
                        "&7Kill share" + ApexTypography.SEP_META
                                + (killMoney > 0 ? "&a+$" + killMoney + " &8+ " : "")
                                + "&eBoss Cache"));
            }

            staffDump.append(" | P#").append(i + 1).append("=")
                    .append(BossDamageTracker.playerName(pd.uuid))
                    .append(" dmg=").append(String.format("%.0f", pd.damage))
                    .append(" active=").append(pd.activeSeconds).append("s");
        }

        softLogSameIp(players, staffDump);

        String[] body = buildAnnounceBody(teamLines, indivLines);
        ApexTheme.announceBossDefeated(def.getPlainName(), body);

        LogUtil.logAdminAction("system", "BOSS_PAYOUT", staffDump.toString());
        plugin.getLogger().info("[Boss] " + staffDump);
    }

    private void payDamagePlace(BossDefinition def, Player online, UUID uuid, int place,
                                double pctOfMax, double mult, List<String> indivLines,
                                StringBuilder staffDump) {
        String rank = INDIV_RANKS[place];
        int money = scale(plugin.getConfig().getInt("boss.individual-rewards." + rank + ".money", 0), mult);
        String keyId = plugin.getConfig().getString("boss.individual-rewards." + rank + ".key", "");
        int keyAmount = scale(plugin.getConfig().getInt("boss.individual-rewards." + rank + ".keys", 1), mult);

        String color = place == 0 ? "&6" : (place == 1 ? "&e" : (place == 2 ? "&c" : "&7"));
        StringBuilder got = new StringBuilder();

        if (online != null && online.isOnline()) {
            if (money > 0 && plugin.getEconomyManager() != null) {
                plugin.getEconomyManager().deposit(online, money, false);
                got.append("&a+$").append(money);
            }
            if (keyId != null && !keyId.isEmpty() && plugin.getCrateManager() != null) {
                plugin.getCrateManager().giveKey(online, keyId, Math.max(1, keyAmount));
                if (got.length() > 0) got.append(" &8+ ");
                got.append("&e").append(keyId.replace('-', ' '));
                if (keyAmount > 1) got.append(" x").append(keyAmount);
            }
            online.sendMessage(ApexTypography.channelLine("BOSS",
                    color + "#" + (place + 1) + " Damage" + ApexTypography.SEP_META
                            + (got.length() > 0 ? got.toString() : "&7placement")));
        }

        if (place == 0) {
            Clan clan = plugin.getClanManager() != null
                    ? plugin.getClanManager().getClanByPlayer(uuid) : null;
            if (clan != null && plugin.getAccoladeManager() != null) {
                plugin.getAccoladeManager().award(clan, Accolade.BOSS_TROPHY);
            }
            if (online != null && online.isOnline() && (keyId == null || keyId.isEmpty()
                    || !keyId.equalsIgnoreCase("boss-premium"))) {
                // Trophy line already covered if premium key; ensure trophy callout
            }
        }

        indivLines.add(color + "#" + (place + 1) + " &f" + BossDamageTracker.playerName(uuid)
                + ApexTypography.SEP_META + "&7" + String.format("%.1f", pctOfMax) + "% HP"
                + (money > 0 ? " &a+$" + money : ""));
        staffDump.append(" | DMG#").append(place + 1).append("=")
                .append(BossDamageTracker.playerName(uuid))
                .append(" $=").append(money).append(" key=").append(keyId)
                .append(" x").append(keyAmount);
    }

    private String[] buildAnnounceBody(List<String> teams, List<String> indiv) {
        List<String> lines = new ArrayList<String>();
        lines.add("&7Top Teams");
        if (teams.isEmpty()) {
            lines.add("&7None eligible");
        } else {
            lines.addAll(teams);
        }
        lines.add(null);
        lines.add("&7Top Damage");
        if (indiv.isEmpty()) {
            lines.add("&7None eligible");
        } else {
            lines.addAll(indiv);
        }
        lines.add(null);
        lines.add("&7Kill share + caches + keys. No ground loot.");
        return lines.toArray(new String[lines.size()]);
    }

    private void softLogSameIp(List<BossDamageTracker.PlayerDamage> players, StringBuilder dump) {
        if (plugin.getAltManager() == null) return;
        Map<String, List<String>> byIp = new LinkedHashMap<String, List<String>>();
        for (BossDamageTracker.PlayerDamage pd : players) {
            Player p = Bukkit.getPlayer(pd.uuid);
            if (p == null || p.getAddress() == null || p.getAddress().getAddress() == null) continue;
            String ip = p.getAddress().getAddress().getHostAddress();
            List<String> names = byIp.get(ip);
            if (names == null) {
                names = new ArrayList<String>();
                byIp.put(ip, names);
            }
            names.add(p.getName());
        }
        for (Map.Entry<String, List<String>> e : byIp.entrySet()) {
            if (e.getValue().size() < 2) continue;
            dump.append(" | SAME_IP=").append(e.getKey()).append(e.getValue());
            LogUtil.logAdminAction("system", "BOSS_SAME_IP", e.getKey() + " " + e.getValue());
        }
    }

    private List<Map.Entry<String, Double>> sortTeams(BossDamageTracker tracker) {
        Map<String, Double> raw = tracker.eligibleTeamDamage(new BossDamageTracker.ClanResolver() {
            @Override public String resolveClanId(UUID playerId) {
                if (plugin.getClanManager() == null) return null;
                Clan c = plugin.getClanManager().getClanByPlayer(playerId);
                return c != null ? c.getId() : null;
            }
        });
        List<Map.Entry<String, Double>> list = new ArrayList<Map.Entry<String, Double>>(raw.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Double>>() {
            @Override public int compare(Map.Entry<String, Double> a, Map.Entry<String, Double> b) {
                return Double.compare(b.getValue(), a.getValue());
            }
        });
        return list;
    }

    private Clan findClan(String id) {
        if (plugin.getClanManager() == null || id == null) return null;
        for (Clan c : plugin.getClanManager().getAllClans()) {
            if (id.equals(c.getId())) return c;
        }
        return null;
    }

    private int getTeamPoints(BossDefinition def, String rank) {
        if (!def.isUseGlobalRewards() && def.getTeamPointsOverride().containsKey(rank)) {
            return Math.max(0, def.getTeamPointsOverride().get(rank));
        }
        return Math.max(0, plugin.getConfig().getInt("boss.team-rewards." + rank + ".clan-points", 0));
    }

    private int getTeamTokens(BossDefinition def, String rank) {
        if (!def.isUseGlobalRewards() && def.getTeamTokensOverride().containsKey(rank)) {
            return Math.max(0, def.getTeamTokensOverride().get(rank));
        }
        return Math.max(0, plugin.getConfig().getInt("boss.team-rewards." + rank + ".team-tokens", 0));
    }

    private int getTeamMoney(BossDefinition def, String rank) {
        return Math.max(0, plugin.getConfig().getInt("boss.team-rewards." + rank + ".money", 0));
    }

    private double getTeamMinPercent(BossDefinition def, String rank) {
        return plugin.getConfig().getDouble("boss.team-rewards." + rank + ".min-percent", 3.0);
    }

    private double getIndivMinPercent(String rank) {
        return plugin.getConfig().getDouble("boss.individual-rewards." + rank + ".min-percent", 1.0);
    }

    private int getKillMoney() {
        return Math.max(0, plugin.getConfig().getInt("boss.individual-rewards.kill.money", 400));
    }

    private static int scale(int base, double mult) {
        return (int) Math.round(base * mult);
    }
}
