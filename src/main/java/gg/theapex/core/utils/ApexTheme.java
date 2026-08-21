package gg.theapex.core.utils;

import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shared APEX KitPvP messaging: clean indented blocks (no strikethrough rails)
 * and compact action-bar fragments.
 */
public final class ApexTheme {

    private ApexTheme() {}

    /**
     * Global broadcast: blank line, 2-space indented title + body, blank line.
     * Pass raw {@code &} color codes; lines are translated with {@link ChatUtil#color(String)}.
     */
    public static void announce(String titleLine, String... body) {
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatUtil.color("  " + titleLine));
        if (body != null) {
            for (String line : body) {
                if (line == null) {
                    Bukkit.broadcastMessage("");
                } else if (!line.isEmpty()) {
                    Bukkit.broadcastMessage(ChatUtil.color("  " + line));
                }
            }
        }
        Bukkit.broadcastMessage("");
    }

    /** One indented chat line (no extra blank lines). */
    public static void line(String rawAmpersandLine) {
        Bukkit.broadcastMessage(ChatUtil.color("  " + rawAmpersandLine));
    }

    /** Warzone boss HUD segment (already translated). */
    public static String barBoss(String detailWithAmpersands) {
        return ChatUtil.color("&6&lAPEX &8| &6&lJuggernaut &8| " + detailWithAmpersands);
    }

    // ── Season 2 broadcast helpers ────────────────────────────────────────────

    /** {@code &6&l» } prefix + translated body — for inline event/economy messages. */
    public static String prefix(String body) {
        return ChatUtil.color("&6&l» &r" + body);
    }

    /** Broadcast a single {@code &6&l» } prefixed line. */
    public static void broadcast(String body) {
        Bukkit.broadcastMessage(prefix(body));
    }

    /** Boss tier scoreboard segment (already translated). */
    public static String barBossTier(String tierName, String detail) {
        return ChatUtil.color("&6&l" + tierName.toUpperCase() + " &8| " + detail);
    }

    /** Outpost capture / contest HUD — {@code OUTPOST »} channel style. */
    public static String barOutpost(String outpostName, String verb, int pct) {
        int clamped = Math.max(0, Math.min(100, pct));
        return ChatUtil.channel("OUTPOST") + ChatUtil.color(outpostVerbColor(verb) + verb
                + " &f" + outpostName + " &8· &e" + clamped + "%");
    }

    /** Post-capture lock bar — {@code OUTPOST »} channel style. */
    public static String barOutpostLock(String outpostName, boolean owner, String timeLeft) {
        if (owner) {
            return ChatUtil.channel("OUTPOST") + ChatUtil.color("&aHold &f" + outpostName + " &8· &a" + timeLeft);
        }
        return ChatUtil.channel("OUTPOST") + ChatUtil.color("&f" + outpostName + " &8· &c&lLocked &7" + timeLeft);
    }

    /** Solo player in a capture zone without a team. */
    public static String barOutpostSolo(String outpostName) {
        return ChatUtil.channel("OUTPOST") + ChatUtil.color("&7Need a team to cap &e" + outpostName);
    }

    private static String outpostVerbColor(String verb) {
        if (verb == null) return "&7";
        switch (verb) {
            case "Defending":
            case "Securing":
                return "&a";
            case "Capturing":
                return "&e";
            case "Contesting":
            case "Attacking":
            case "Fighting for":
                return "&c";
            default:
                return "&7";
        }
    }

    // ── KoTH role HUD (zone-only; hill name lives on scoreboard) ─────────────

    /** Viewer is the active capper. */
    public static String barKothYouCapping(int secondsRemaining) {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&aYou are capping &8· " + kothTimerRaw(secondsRemaining));
    }

    /** Viewer's clan is capping. */
    public static String barKothClanCapping(String clanName, int secondsRemaining) {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&a" + clanName + " is capping &8· " + kothTimerRaw(secondsRemaining));
    }

    /** Enemy faction is capping. */
    public static String barKothEnemyCapping(String enemyName, int secondsRemaining) {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&c" + enemyName + " capping &8· "
                + kothTimerRaw(secondsRemaining) + " &8· &econtest!");
    }

    /** Neutral ticker for players near the hill but outside the cap zone. */
    public static String barKothNeutralCapping(String capperName, int secondsRemaining) {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&f" + capperName + " capping &8· "
                + kothTimerRaw(secondsRemaining));
    }

    /** Two or more factions contesting the hill. */
    public static String barKothContested(String nameA, String nameB) {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&cContested &8· &f" + nameA + " &7vs &f" + nameB);
    }

    /** Hill is open — no active capper. */
    public static String barKothOpen() {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&7Hill is open &8· &fstep on cap");
    }

    // ── KoTH chat broadcasts (indented announce + inline status) ─────────────

    public static final String KOTH_PREFIX = "&6&lKOTH &8» &r";

    /** Single-line KoTH status. */
    public static void broadcastKoth(String body) {
        Bukkit.broadcastMessage(ChatUtil.color(KOTH_PREFIX + body));
    }

    /**
     * Standard KoTH begin chat — centered stack with rewards on hover.
     * @param coordsLine already-colored coords line, or null/empty to omit
     * @param rewardsHover short rewards summary for the tooltip (may be null)
     */
    public static void announceKothStart(String displayName, int maxTimeSeconds,
                                         String coordsLine, String rewardsHover) {
        StringBuilder hover = new StringBuilder();
        hover.append("&6&lKing Of The Hill\n\n");
        hover.append("&7Time &8» &f").append(formatOgClock(maxTimeSeconds)).append("\n");
        if (rewardsHover != null && !rewardsHover.isEmpty()) {
            hover.append("\n&7Rewards\n&8- &f").append(rewardsHover.replace('§', '&'));
        }
        hover.append("\n&7Cap the hill &8· &e/koth");

        BroadcastUtil.centeredStackHover(
                "&6&lKing Of The Hill",
                hover.toString(),
                "&f" + displayName + " &7Has Begun",
                (coordsLine != null && !coordsLine.isEmpty()) ? coordsLine : null
        );
    }

    public static void announceKothStart(String displayName, int maxTimeSeconds, String coordsLine) {
        announceKothStart(displayName, maxTimeSeconds, coordsLine, null);
    }

    public static void announceKothCapActive(String capperName, String displayName) {
        broadcastKoth("&f" + capperName + " &7is capturing &f" + displayName);
    }

    public static void announceKothNoWinner(String displayName) {
        announce(
                "&6&lKOTH &8» &7Ended &8— &f" + displayName,
                "&7No winner"
        );
    }

    private static final String[] KOTH_MEDALS = {"&6#1", "&e#2", "&f#3"};

    /**
     * KoTH capture result: lead sentence + Placements + optional #1 reward line.
     */
    public static void announceKothCaptured(String winnerName, String displayName, int winnerHoldSeconds,
                                            String[] standingNames, int[] standingSeconds,
                                            String winnerRewardLine) {
        announceKothCaptured(winnerName, displayName, winnerHoldSeconds,
                standingNames, standingSeconds, winnerRewardLine, null);
    }

    /** Capture announce; when {@code standingRewards} is provided, #2/#3 payouts show inline. */
    public static void announceKothCaptured(String winnerName, String displayName, int winnerHoldSeconds,
                                            String[] standingNames, int[] standingSeconds,
                                            String winnerRewardLine, String[] standingRewards) {
        List<String> body = new ArrayList<>();
        body.add("&f" + winnerName + " &7has held the position for &f"
                + formatHumanDuration(winnerHoldSeconds) + " &7and captured the hill!");
        if (displayName != null && !displayName.isEmpty()) {
            body.add("&7" + displayName);
        }
        body.add(null);
        body.add("&7Placements:");
        int count = Math.min(3, Math.min(
                standingNames != null ? standingNames.length : 0,
                standingSeconds != null ? standingSeconds.length : 0));
        for (int i = 0; i < count; i++) {
            String reward = (standingRewards != null && i < standingRewards.length)
                    ? standingRewards[i] : null;
            if (i == 0) {
                body.add(KOTH_MEDALS[i] + " &f" + standingNames[i] + " &8» &6&lWINNER");
            } else if (reward != null && !reward.isEmpty()) {
                body.add(KOTH_MEDALS[i] + " &f" + standingNames[i] + " &8» " + reward);
            } else {
                body.add(KOTH_MEDALS[i] + " &f" + standingNames[i] + " &8» &f"
                        + formatHumanDuration(standingSeconds[i]));
            }
        }
        if (winnerRewardLine != null && !winnerRewardLine.isEmpty()) {
            body.add(null);
            body.add(winnerRewardLine);
        }
        announce("&6&lKOTH &8» &aCaptured", body.toArray(new String[0]));
    }

    /** KoTH ended without a full capture — time rankings only. */
    public static void announceKothEndedRankings(String displayName,
                                                 String[] standingNames, int[] standingSeconds,
                                                 String rewardLine) {
        announceKothEndedRankings(displayName, standingNames, standingSeconds, rewardLine, null);
    }

    /** Timeout ending; when {@code standingRewards} is provided, placement payouts show inline. */
    public static void announceKothEndedRankings(String displayName,
                                                 String[] standingNames, int[] standingSeconds,
                                                 String rewardLine, String[] standingRewards) {
        List<String> body = new ArrayList<>();
        body.add(null);
        body.add("&7Placements:");
        int count = Math.min(3, Math.min(
                standingNames != null ? standingNames.length : 0,
                standingSeconds != null ? standingSeconds.length : 0));
        for (int i = 0; i < count; i++) {
            String reward = (standingRewards != null && i < standingRewards.length)
                    ? standingRewards[i] : null;
            String base = KOTH_MEDALS[i] + " &f" + standingNames[i] + " &8» &f"
                    + formatHumanDuration(standingSeconds[i]);
            if (reward != null && !reward.isEmpty() && i > 0) {
                base += " &8· " + reward;
            }
            body.add(base);
        }
        if (count == 0) {
            body.add("&7No winner");
        }
        if (rewardLine != null && !rewardLine.isEmpty()) {
            body.add(null);
            body.add(rewardLine);
        }
        announce("&6&lKOTH &8» &7Ended &8— &f" + displayName, body.toArray(new String[0]));
    }

    /** Plain English duration for result lines (e.g. {@code 4 minutes 40 seconds}). */
    public static String formatHumanDuration(int seconds) {
        int s = Math.max(0, seconds);
        int m = s / 60;
        int rem = s % 60;
        if (m <= 0) {
            return rem + (rem == 1 ? " second" : " seconds");
        }
        if (rem == 0) {
            return m + (m == 1 ? " minute" : " minutes");
        }
        return m + (m == 1 ? " minute " : " minutes ")
                + rem + (rem == 1 ? " second" : " seconds");
    }

    public static String formatKothRewardLine(double deposit, int keyCount, double clanPts) {
        StringBuilder sb = new StringBuilder("&7Reward &8» &a$"
                + String.format(Locale.US, "%,.0f", deposit));
        if (keyCount > 0) {
            sb.append(" &8+ &e").append(keyCount).append(keyCount == 1 ? " Key" : " Keys");
        }
        if (clanPts > 0) {
            sb.append(" &8+ &6").append((int) clanPts).append(" Pts");
        }
        return sb.toString();
    }

    /** Compact placement payout for standings lines (no {@code Reward »} prefix). */
    public static String formatKothRewardShort(double deposit, int keyCount, double clanPts) {
        StringBuilder sb = new StringBuilder("&a$" + String.format(Locale.US, "%,.0f", deposit));
        if (keyCount > 0) {
            sb.append(" &8+ &e").append(keyCount).append(keyCount == 1 ? " Key" : " Keys");
        }
        if (clanPts > 0) {
            sb.append(" &8+ &6").append((int) clanPts).append(" Pts");
        }
        return sb.toString();
    }

    /** Viewer's faction is scoring a Conquest capture tick. */
    public static String barConquestFriendlyCapturing(String factionName, int percent, int points) {
        return ChatUtil.channel("CONQUEST") + ChatUtil.color("&a" + factionName + " capturing &8· &e"
                + percent + "% &8· &d" + points + " pts");
    }

    /** Enemy faction is capturing Conquest zone. */
    public static String barConquestEnemyCapturing(String enemyName, int percent, int viewerPoints) {
        return ChatUtil.channel("CONQUEST") + ChatUtil.color("&c" + enemyName + " capturing &8· &e"
                + percent + "% &8· &d" + viewerPoints + " pts");
    }

    /** Conquest zone contested by multiple factions. */
    public static String barConquestContested(String nameA, String nameB, int ptsA, int ptsB) {
        return ChatUtil.channel("CONQUEST") + ChatUtil.color("&cContested &8· &f" + nameA + " &7vs &f" + nameB
                + " &8· &d" + ptsA + "&7–&d" + ptsB + " pts");
    }

    /** Conquest zone open — no factions present. */
    public static String barConquestOpen() {
        return ChatUtil.channel("CONQUEST") + ChatUtil.color("&7Zone open &8· &fstep on cap");
    }

    /** Viewer's faction is holding Citadel. */
    public static String barCitadelHolding(String factionName, int progressSeconds) {
        return ChatUtil.channel("CITADEL") + ChatUtil.color("&a" + factionName + " holding &8· &e"
                + formatOgClock(progressSeconds));
    }

    /** Enemy faction is holding Citadel. */
    public static String barCitadelEnemyHolding(String enemyName, int progressSeconds) {
        return ChatUtil.channel("CITADEL") + ChatUtil.color("&c" + enemyName + " holding &8· &e"
                + formatOgClock(progressSeconds));
    }

    /** Citadel contested by multiple factions (timers paused). */
    public static String barCitadelContested(String nameA, String nameB) {
        return ChatUtil.channel("CITADEL") + ChatUtil.color("&cContested &8· &f" + nameA + " &7vs &f" + nameB);
    }

    /** Citadel zone open — no factions present. */
    public static String barCitadelOpen() {
        return ChatUtil.channel("CITADEL") + ChatUtil.color("&7Citadel open &8· &fclaim the zone");
    }

    /** Short Apex channel line when a Citadel milestone locks. */
    public static void announceCitadelMilestone(String teamName, int milestoneIndex, int milestoneSeconds) {
        String roman = milestoneIndex == 1 ? "I" : (milestoneIndex == 2 ? "II" : String.valueOf(milestoneIndex));
        BroadcastUtil.inline("&6Team &f" + teamName + " &7locked &eMilestone " + roman
                + " &8(" + formatOgClock(milestoneSeconds) + ")");
    }

    private static String kothTimerRaw(int secondsRemaining) {
        int sec = Math.max(0, secondsRemaining);
        String color = sec <= 60 ? "&c" : "&f";
        return color + formatOgClock(sec);
    }

    /** OG factions clock (e.g. 5:00, 0:42). */
    public static String formatOgClock(int seconds) {
        int sec = Math.max(0, seconds);
        return (sec / 60) + ":" + String.format("%02d", sec % 60);
    }

    /** Warzone Target — marked player HUD. {@code timeColored} should include its own color codes. */
    public static String barTargetMarked(String timeColored, String bountyFormatted, int clanPoints) {
        return ChatUtil.color("&6&lTARGET &8| &c&lMARKED &8| " + timeColored
                + " &8| &a$" + bountyFormatted + " &8+ &6" + clanPoints + " CP");
    }

    /** Warzone Target — hunters in the same world. {@code timeColored} should include its own color codes. */
    public static String barTargetTrack(String targetName, int distanceMeters, String timeColored, String bountyFormatted) {
        String distColor = distanceMeters <= 30 ? "&c" : (distanceMeters <= 80 ? "&e" : "&f");
        return ChatUtil.color("&6&lTARGET &8| &c" + targetName
                + " &8| " + distColor + distanceMeters + "m"
                + " &8| &a$" + bountyFormatted + " &8| " + timeColored);
    }

    /** Warzone Target — hunters in another world. {@code timeColored} should include its own color codes. */
    public static String barTargetRemote(String targetName, String timeColored, String bountyFormatted) {
        return ChatUtil.color("&6&lTARGET &8| &c" + targetName
                + " &8| &7Warzone &8| &a$" + bountyFormatted + " &8| " + timeColored);
    }

    /** Lottery ticket buy / draw segment. */
    public static String lotteryLine(String detail) {
        return ChatUtil.color("&6&lLOTTERY &8| " + detail);
    }

    // ── Tournament chat broadcasts ────────────────────────────────────────────

    private static final String[] TOURNAMENT_MEDALS = {"&6&l#1", "&e&l#2", "&f&l#3"};
    private static final String[] TOURNAMENT_TIERS = {"first", "second", "third"};

    public static void broadcastTournament(String body) {
        Bukkit.broadcastMessage(ChatUtil.color("  &6&lTOURNAMENT &8| &r" + body));
    }

    public static void announceTournamentRegistration(String modeStr, String kitName, int maxTeams,
                                                      List<String> prizeBodyLines, boolean teamMode) {
        List<String> body = new ArrayList<>();
        body.add("&aRegistration is open");
        body.add("&7" + modeStr + " &8· &f" + kitName + " kit &8· &f" + maxTeams + " &7team cap");
        if (prizeBodyLines != null && !prizeBodyLines.isEmpty()) {
            body.add(null);
            body.addAll(prizeBodyLines);
        }
        body.add(null);
        if (teamMode) {
            body.add("&7Captain &f/t join &8· &7Invite &f/t invite <player>");
            body.add("&7Invited players &f/t accept");
        } else {
            body.add("&7Register with &f/t join");
        }
        announce("&6&lTOURNAMENT &8| &aRegistration Open", body.toArray(new String[0]));
    }

    public static void announceTournamentStart(String modeStr, int teamCount) {
        announce(
                "&6&lTOURNAMENT &8| &aBrackets Live",
                "&7" + modeStr + " &8· &f" + teamCount + " &7teams",
                "&7Matches start in &e5 &7seconds"
        );
    }

    public static void announceTournamentRoundComplete(int teamsLeft) {
        announce(
                "&6&lTOURNAMENT &8| &eRound Complete",
                "&f" + teamsLeft + " &7teams remain"
        );
    }

    public static void announceTournamentMatchResult(String winnerName, String loserName) {
        announce(
                "&6&lTOURNAMENT &8| &aMatch Result",
                "&a" + winnerName + " &7defeated &c" + loserName
        );
    }

    public static void announceTournamentMatchTimeout() {
        announce(
                "&6&lTOURNAMENT &8| &eMatch Timeout",
                "&7Resolving by total team health"
        );
    }

    public static void announceTournamentForfeit(String playerName, String teamName, String reason) {
        announce(
                "&6&lTOURNAMENT &8| &cForfeit",
                "&c" + playerName + " &7" + reason,
                "&c" + teamName + " &7removed from the bracket"
        );
    }

    public static void announceTournamentCancelled(String reason) {
        announce(
                "&6&lTOURNAMENT &8| &cCancelled",
                reason != null && !reason.isEmpty() ? "&7" + reason : "&7Ended by staff"
        );
    }

    public static void announceTournamentRegistrationClosed() {
        announce(
                "&6&lTOURNAMENT &8| &eRegistration Closed",
                "&7Waiting for staff to start brackets",
                "&7Use &f/t start &7when ready"
        );
    }

    public static void announceTournamentRegistrationReminder(String modeStr, int teamCount, int maxTeams) {
        announce(
                "&6&lTOURNAMENT &8| &eStill Open",
                "&7" + modeStr + " &8· &f" + teamCount + "&7/&f" + maxTeams + " &7teams registered",
                "&7Captain &f/t join &8· &7Invite &f/t invite <player>"
        );
    }

    public static void announceTournamentChampion(String teamName, List<String> prizeBodyLines) {
        List<String> body = new ArrayList<>();
        body.add("&6&l" + teamName);
        if (prizeBodyLines != null && !prizeBodyLines.isEmpty()) {
            body.add(null);
            body.add("&7Prizes");
            body.addAll(prizeBodyLines);
        }
        announce("&6&lTOURNAMENT &8| &6Champions", body.toArray(new String[0]));
    }

    /** Build Hardpoint-style prize section from tier maps. */
    public static List<String> formatTournamentPrizeBody(
            List<String> first, List<String> second, List<String> third) {
        List<String> body = new ArrayList<>();
        appendTournamentTier(body, 0, first);
        appendTournamentTier(body, 1, second);
        appendTournamentTier(body, 2, third);
        return body;
    }

    private static void appendTournamentTier(List<String> body, int tierIndex, List<String> lines) {
        if (lines == null || lines.isEmpty()) return;
        if (!body.isEmpty() && body.get(body.size() - 1) != null) {
            body.add(null);
        }
        String header = tierIndex == 0 ? "&7Winning Team" : (tierIndex == 1 ? "&7Runner-Up" : "&73rd Place");
        body.add(TOURNAMENT_MEDALS[tierIndex] + " " + header);
        for (String line : lines) {
            if (line == null || line.trim().isEmpty()) continue;
            String trimmed = line.trim();
            if (trimmed.startsWith("&8-") || trimmed.startsWith("§8-")) {
                body.add(trimmed.replace('§', '&'));
            } else {
                body.add("&8- " + trimmed.replace('§', '&'));
            }
        }
    }

    public static String tournamentTierKey(int rank) {
        if (rank >= 1 && rank <= 3) return TOURNAMENT_TIERS[rank - 1];
        return null;
    }

    // ── Fishing / Silverfish contests ─────────────────────────────────────────

    private static final String[] CONTEST_MEDALS = {"&6&l#1", "&e&l#2", "&f&l#3", "&7#4", "&7#5"};

    public static void announceFishingStart(int durationSeconds) {
        BroadcastUtil.centeredStackHover(
                "&a&lFISHING",
                "&7Catch the most fish at the pond.\n&7Top finishes pay &a$ &7+ &6team points",
                "&7Contest is &aNow Live",
                "&7Duration &8» &f" + formatOgClock(durationSeconds)
        );
    }

    public static void announceSilverfishStart(int durationSeconds) {
        BroadcastUtil.centeredStackHover(
                "&7&lSILVERFISH",
                "&7Slay the most silvermites in the pit.\n&7Top finishes pay &a$ &7+ &6team points",
                "&7Contest is &aNow Live",
                "&7Duration &8» &f" + formatOgClock(durationSeconds)
        );
    }

    public static void broadcastFishing(String body) {
        Bukkit.broadcastMessage(ChatUtil.color("&a&lFISHING &8| &r" + body));
    }

    public static void broadcastSilverfish(String body) {
        Bukkit.broadcastMessage(ChatUtil.color("&7&lSILVERFISH &8| &r" + body));
    }

    /**
     * Results board for fishing / silverfish contests.
     * {@code lines} entries are already color-coded placement rows (no medals applied here).
     */
    public static void announceContestResults(String title, String unitLabel, String[] names, int[] scores,
                                              String[] rewardHints) {
        List<String> body = new ArrayList<String>();
        if (names == null || names.length == 0) {
            body.add("&7Nobody scored this round.");
            announce(title, body.toArray(new String[0]));
            return;
        }
        int count = Math.min(names.length, CONTEST_MEDALS.length);
        for (int i = 0; i < count; i++) {
            if (names[i] == null) continue;
            StringBuilder row = new StringBuilder();
            row.append(CONTEST_MEDALS[i]).append(" &f").append(names[i]);
            if (scores != null && i < scores.length) {
                row.append(" &8· &e").append(scores[i]).append(" &7").append(unitLabel);
            }
            if (rewardHints != null && i < rewardHints.length && rewardHints[i] != null && !rewardHints[i].isEmpty()) {
                row.append(" &8· ").append(rewardHints[i]);
            }
            body.add(row.toString());
        }
        announce(title, body.toArray(new String[0]));
    }
}
