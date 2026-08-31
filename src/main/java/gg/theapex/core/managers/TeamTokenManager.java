package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.stafflogs.StaffLogType;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.LogUtil;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Single audited entry point for all Team Token changes.
 *
 * <p>Team Tokens are the spendable upgrade currency. They are deliberately kept
 * separate from Team Points ({@link ClanManager#modifyCompetitivePoints}): points
 * are the Top Team leaderboard score and must never be spendable, so buying an
 * upgrade can never cost a team its standing.
 *
 * <p>Tokens live on the clan document, so a map reset wipes them along with the
 * rest of the {@code clans} collection — the intended lifecycle.
 *
 * <p>Not to be confused with {@code EventManager.giveToken()}, which grants
 * per-player Events Crate Keys and is unrelated.
 */
public class TeamTokenManager {

    private final ApexCore plugin;
    private final SimpleDateFormat historyFormat = new SimpleDateFormat("MM/dd HH:mm");

    public TeamTokenManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    // =========================================================================
    // CONFIG
    // =========================================================================

    /** Reads {@code team-tokens.rewards.<key>} (e.g. {@code koth-win}). */
    public int getConfiguredTokens(String rewardKey) {
        return Math.max(0, plugin.getConfig().getInt("team-tokens.rewards." + rewardKey, 0));
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("team-tokens.enabled", true);
    }

    /** Whether earning a token should announce to the team's online members. */
    private boolean notifyOnEarn() {
        return plugin.getConfig().getBoolean("team-tokens.notify-on-earn", true);
    }

    private int historyLimit() {
        return Math.max(50, plugin.getConfig().getInt("team-tokens.history-limit", 200));
    }

    // =========================================================================
    // EARN / SPEND
    // =========================================================================

    /**
     * Awards tokens from a {@code team-tokens.rewards.<key>} config entry.
     *
     * @return amount actually awarded (0 if disabled, unconfigured, or clan null)
     */
    public int awardFromConfig(Clan clan, String rewardKey, String actorName, String detail) {
        return award(clan, getConfiguredTokens(rewardKey), rewardKey, actorName, detail);
    }

    /**
     * Credits tokens to a team, writes the audit trail, and persists.
     *
     * @return amount actually awarded
     */
    public int award(Clan clan, int amount, String source, String actorName, String detail) {
        if (clan == null || amount <= 0 || !isEnabled()) return 0;

        // Team Token Booster consumable (e.g. 2x while active).
        if (plugin.getClanBoosterManager() != null) {
            double mult = plugin.getClanBoosterManager().getTokenMultiplier(clan);
            if (mult > 1.0) amount = (int) Math.round(amount * mult);
        }

        int balanceAfter = clan.getTeamTokens() + amount;
        clan.setTeamTokens(balanceAfter);
        record(clan, source, amount, balanceAfter, actorName, detail);

        if (notifyOnEarn()) {
            clan.broadcast(ChatUtil.color("&b&l✦ &7Your team earned &b+" + amount
                    + " Team Token" + (amount == 1 ? "" : "s") + " &8(" + describeSource(source) + ")"));
        }
        return amount;
    }

    /**
     * Attempts to deduct tokens. Balance is never allowed to go negative — an
     * insufficient balance is refused outright rather than partially applied.
     *
     * @return true if the full amount was deducted
     */
    public boolean spend(Clan clan, int amount, String source, String actorName, String detail) {
        if (clan == null || amount <= 0) return false;
        if (clan.getTeamTokens() < amount) return false;

        int balanceAfter = clan.getTeamTokens() - amount;
        clan.setTeamTokens(balanceAfter);
        record(clan, source, -amount, balanceAfter, actorName, detail);
        return true;
    }

    public boolean canAfford(Clan clan, int amount) {
        return clan != null && clan.getTeamTokens() >= amount;
    }

    /**
     * Staff adjustment. {@code action} is add, remove, or set.
     *
     * @return the resulting balance, or -1 if the action was unrecognised
     */
    public int adminModify(Clan clan, String action, int amount, String staffName) {
        if (clan == null || action == null) return -1;

        int before = clan.getTeamTokens();
        int balanceAfter;
        String lower = action.toLowerCase(Locale.ENGLISH);
        if ("set".equals(lower)) {
            balanceAfter = Math.max(0, amount);
        } else if ("add".equals(lower)) {
            balanceAfter = Math.max(0, before + Math.abs(amount));
        } else if ("remove".equals(lower) || "take".equals(lower)) {
            balanceAfter = Math.max(0, before - Math.abs(amount));
        } else {
            return -1;
        }

        clan.setTeamTokens(balanceAfter);
        record(clan, "admin-" + lower, balanceAfter - before, balanceAfter, staffName, "staff adjustment");
        return balanceAfter;
    }

    /** Writes history + file log + staff log, then persists the clan. */
    private void record(Clan clan, String source, int amount, int balanceAfter,
                        String actorName, String detail) {
        clan.addTokenHistoryEntry(source, amount, balanceAfter, actorName, detail, historyLimit());
        LogUtil.logTeamTokens(clan.getName(), source, amount, balanceAfter, actorName, detail);

        if (plugin.getStaffLogManager() != null) {
            Map<String, Object> details = new LinkedHashMap<String, Object>();
            details.put("action", amount >= 0 ? "earn" : "spend");
            details.put("amount", amount);
            details.put("balance", balanceAfter);
            details.put("source", source);
            details.put("detail", detail == null ? "" : detail);
            plugin.getStaffLogManager().append(
                    StaffLogType.CLAN_TOKENS,
                    null, actorName,
                    null, clan.getName(),
                    clan.getName() + " tokens: " + (amount >= 0 ? "+" : "") + amount
                            + " (" + source + ") → " + balanceAfter,
                    details);
        }

        if (plugin.getClanManager() != null) {
            plugin.getClanManager().saveClan(clan);
        }
    }

    // =========================================================================
    // HISTORY
    // =========================================================================

    /** Totals token movement grouped by source key. Spends stay negative. */
    public Map<String, Integer> summarizeTokenHistory(Clan clan) {
        Map<String, Integer> totals = new LinkedHashMap<String, Integer>();
        if (clan == null) return totals;
        for (String entry : clan.getTokenHistory()) {
            String[] parts = Clan.parseTokenHistoryEntry(entry);
            if (parts == null) continue;
            try {
                int amount = Integer.parseInt(parts[2]);
                String source = parts[1];
                Integer existing = totals.get(source);
                totals.put(source, existing == null ? amount : existing + amount);
            } catch (NumberFormatException ignored) {}
        }
        return totals;
    }

    /** Paginated token history, newest first. */
    public List<String> getTokenHistoryPage(Clan clan, int page, int pageSize) {
        List<String> out = new ArrayList<String>();
        if (clan == null) return out;

        List<String> history = clan.getTokenHistory();
        int start = Math.max(0, page - 1) * pageSize;
        int seen = 0;
        for (int i = history.size() - 1; i >= 0 && out.size() < pageSize; i--) {
            if (seen++ < start) continue;
            out.add(formatTokenHistoryLine(history.get(i)));
        }
        return out;
    }

    public int getTokenHistoryPageCount(Clan clan, int pageSize) {
        if (clan == null || pageSize <= 0) return 1;
        int size = clan.getTokenHistory().size();
        return Math.max(1, (int) Math.ceil(size / (double) pageSize));
    }

    /** Renders one raw history entry as a coloured chat line. */
    public String formatTokenHistoryLine(String entry) {
        String[] parts = Clan.parseTokenHistoryEntry(entry);
        if (parts == null) return ChatUtil.color("&8- &7malformed entry");

        String when = "?";
        try {
            when = historyFormat.format(new Date(Long.parseLong(parts[0])));
        } catch (NumberFormatException ignored) {}

        int amount = 0;
        try {
            amount = Integer.parseInt(parts[2]);
        } catch (NumberFormatException ignored) {}

        String actor = parts[4];
        String sign = amount >= 0 ? "&a+" : "&c";
        return ChatUtil.color("&8[" + when + "] " + sign + amount + " &7"
                + describeSource(parts[1])
                + ("system".equals(actor) ? "" : " &8· &7" + actor));
    }

    /** Turns a source key like {@code koth-win} into {@code KoTH win}. */
    private String describeSource(String source) {
        if (source == null || source.isEmpty()) return "unknown";
        String pretty = source.replace('-', ' ').replace('_', ' ');
        String lower = pretty.toLowerCase(Locale.ENGLISH);
        if (lower.startsWith("koth")) {
            return "KoTH" + pretty.substring(4);
        }
        if (lower.startsWith("dtc")) {
            return "DTC" + pretty.substring(3);
        }
        if (lower.startsWith("streak ")) {
            return pretty.substring(7) + " killstreak";
        }
        return Character.toUpperCase(pretty.charAt(0)) + pretty.substring(1);
    }
}
