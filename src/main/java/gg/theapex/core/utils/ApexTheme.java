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

    /** Boss fight HUD — {@code BOSS »} channel style. */
    public static String barBoss(String detailWithAmpersands) {
        return ChatUtil.channel("BOSS") + ChatUtil.color(detailWithAmpersands);
    }

    // ── Season 2 broadcast helpers ────────────────────────────────────────────

    /** {@code &6&l» } prefix + translated body — prefer {@link #channel(String)} for new code. */
    public static String prefix(String body) {
        return ChatUtil.color("&6&l" + ApexTypography.SEP_CHANNEL.trim() + " &r" + body);
    }

    /** Broadcast a single {@code &6&l» } prefixed line. */
    public static void broadcast(String body) {
        Bukkit.broadcastMessage(prefix(body));
    }

    /** Boss rarity / name HUD — {@code WARLORD »} channel style. */
    public static String barBossTier(String tierName, String detail) {
        String tag = tierName != null && !tierName.trim().isEmpty() ? tierName : "BOSS";
        return ChatUtil.channel(tag) + ChatUtil.color(detail);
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

    /** Hardpoint zone HUD — channel + metadata, same as KoTH. */
    public static String barHardpoint(String zoneName, String statusAmpersand, int rotateSeconds) {
        String zone = zoneName != null ? zoneName : "Zone";
        return ChatUtil.channel("HARDPOINT") + ChatUtil.color("&f" + zone
                + ApexTypography.SEP_META + statusAmpersand
                + ApexTypography.SEP_META + "&7Rotates &e" + formatOgClock(rotateSeconds));
    }

    // ── Boss chat broadcasts (indented announce + inline status) ─────────────

    public static void announceBossIncoming(String displayName, String whenLabel) {
        announce(
                eventTitle("BOSS", statusStartingIn(whenLabel)),
                "&f" + displayName,
                metaLine("Location", "&f/boss"),
                metaLine("Rewards", "Team Points + Tokens")
        );
    }

    public static void announceBossStart(String displayName) {
        announce(
                eventTitle("BOSS", statusNowLive()),
                "&f" + displayName,
                metaLine("Objective", "Stay active and deal real damage"),
                metaLine("Location", "&f/boss"),
                metaLine("Rewards", "Team Points + Tokens")
        );
    }

    public static void announceBossPhase(String displayName, String phaseLabel) {
        announce(
                eventTitle("BOSS", "&7" + phaseLabel),
                "&f" + displayName,
                "&7Phase shift — stay sharp."
        );
    }

    public static void announceBossEnraged(String displayName) {
        announce(
                eventTitle("BOSS", "&cEnraged"),
                "&f" + displayName,
                "&7Hits harder. Finish the fight."
        );
    }

    public static void announceBossCritical(String displayName) {
        announce(
                eventTitle("BOSS", "&c10% HP"),
                "&f" + displayName,
                "&7Finish it — or get wiped."
        );
    }

    public static void announceBossEnded(String displayName, String reason) {
        announce(
                eventTitle("BOSS", "&cEnded"),
                "&f" + displayName,
                "&7" + reason,
                "&7No placement rewards."
        );
    }

    public static void announceBossDefeated(String displayName, String[] resultLines) {
        List<String> body = new ArrayList<String>();
        body.add("&f" + displayName);
        if (resultLines != null) {
            for (String line : resultLines) {
                body.add(line);
            }
        }
        announce(eventTitle("BOSS", "&aDefeated"), body.toArray(new String[0]));
    }

    // ── KoTH chat broadcasts (indented announce + inline status) ─────────────

    public static final String KOTH_PREFIX = "&6&lKOTH " + ApexTypography.SEP_CHANNEL;

    /** {@code &6&lCHANNEL &8» status} — standard warzone event title line. */
    public static String eventTitle(String channel, String statusAmpersand) {
        return "&6&l" + channel.toUpperCase(Locale.ROOT) + " "
                + ApexTypography.SEP_CHANNEL.trim() + " " + statusAmpersand;
    }

    /** Colored channel variant (e.g. {@code &4} for Bloodbath). */
    public static String eventTitleColored(String channelColor, String channel, String statusAmpersand) {
        return channelColor + "&l" + channel.toUpperCase(Locale.ROOT) + " "
                + ApexTypography.SEP_CHANNEL.trim() + " " + statusAmpersand;
    }

    /** Single-line channel broadcast — no blank lines. */
    public static void broadcastChannel(String channel, String bodyAmpersand) {
        Bukkit.broadcastMessage(ApexTypography.channelLine(channel, bodyAmpersand));
    }

    /** {@code &7Label &8· &fvalue} — use full words ({@code Coordinates}, not {@code Coords}). */
    public static String metaLine(String label, String valueAmpersand) {
        return ApexTypography.MUTED + label + ApexTypography.SEP_META
                + ApexTypography.VALUE + valueAmpersand;
    }

    public static String coordinatesLine(int x, int y, int z) {
        return metaLine("Coordinates", x + ", " + y + ", " + z);
    }

    /** Premium live-event status copy. */
    public static String statusNowLive() {
        return "&aNow Live";
    }

    public static String statusStartingIn(String whenAmpersand) {
        return "&eStarting in " + whenAmpersand;
    }

    /** Single-line KoTH status. */
    public static void broadcastKoth(String body) {
        Bukkit.broadcastMessage(ChatUtil.color(KOTH_PREFIX + body));
    }

    /**
     * Standard KoTH begin — hill name, objective, timers, location, optional coordinates & rewards.
     */
    public static void announceKothStart(String displayName, int captureSeconds, String coordsLine,
                                         String rewardsLine) {
        List<String> body = new ArrayList<String>();
        body.add("&f" + displayName);
        body.add(metaLine("Objective", "Hold the hill uninterrupted to capture it"));
        body.add(metaLine("Capture time", formatOgClock(captureSeconds)));
        body.add(metaLine("Location", "&cWarzone"));
        if (coordsLine != null && !coordsLine.isEmpty()) {
            body.add(coordsLine);
        }
        if (rewardsLine != null && !rewardsLine.isEmpty()) {
            body.add(null);
            body.add(metaLine("Rewards", rewardsLine));
        }
        announce(eventTitle("KOTH", statusNowLive()), body.toArray(new String[0]));
    }

    /** Back-compat when rewards are omitted. */
    public static void announceKothStart(String displayName, int captureSeconds, String coordsLine) {
        announceKothStart(displayName, captureSeconds, coordsLine, null);
    }

    public static void announceConquestStart(String displayName, int durationMinutes, int zoneCount,
                                             int deathPenalty, int instantWinPoints, String rewardsLine) {
        List<String> body = new ArrayList<String>();
        body.add("&f" + displayName);
        body.add(metaLine("Objective", "Earn the most points before time runs out"));
        body.add(metaLine("Duration", durationMinutes + (durationMinutes == 1 ? " minute" : " minutes")));
        body.add(metaLine("Capture zones", String.valueOf(zoneCount)));
        body.add(metaLine("On cap", "&a+1 point &7per tick"));
        body.add(metaLine("Death penalty", "&c-" + deathPenalty + " points"));
        if (instantWinPoints > 0) {
            body.add(metaLine("Instant win", "&d" + instantWinPoints + " points"));
        }
        if (rewardsLine != null && !rewardsLine.isEmpty()) {
            body.add(null);
            body.add(metaLine("Rewards", rewardsLine));
        }
        announce(eventTitle("CONQUEST", statusNowLive()), body.toArray(new String[0]));
    }

    public static void announceCitadelStart(String displayName, int holdSeconds, String floorLabel,
                                            int maxMinutes, String rewardsLine) {
        List<String> body = new ArrayList<String>();
        body.add("&f" + displayName);
        body.add(metaLine("Objective", "Hold the zone to lock progression floors"));
        body.add(metaLine("Hold time", formatOgClock(holdSeconds) + " &7consecutive"));
        body.add(metaLine("Milestones", floorLabel));
        body.add(metaLine("Contested", "Timers pause until one team holds"));
        body.add(metaLine("Max duration", maxMinutes + (maxMinutes == 1 ? " minute" : " minutes")));
        if (rewardsLine != null && !rewardsLine.isEmpty()) {
            body.add(null);
            body.add(metaLine("Rewards", rewardsLine));
        }
        announce(eventTitle("CITADEL", statusNowLive()), body.toArray(new String[0]));
    }

    public static void announceKothCapActive(String capperName, String displayName) {
        broadcastKoth("&f" + capperName + " &7is capturing &f" + displayName
                + " &8· &7contest the cap to stop them");
    }

    public static void announceKothNoWinner(String displayName) {
        announce(
                eventTitle("KOTH", "&7Ended"),
                "&f" + displayName,
                "&7Nobody captured the hill this round"
        );
    }

    private static final String[] KOTH_MEDALS = {"&6#1", "&e#2", "&f#3"};

    /**
     * KoTH capture result: lead sentence + Placements + optional #1 reward line.
     */
    public static void announceKothCaptured(String winnerName, String displayName, int winnerHoldSeconds,
                                            String[] standingNames, int[] standingSeconds,
                                            String winnerRewardLine) {
        List<String> body = new ArrayList<>();
        body.add("&f" + winnerName + " &7captured &f" + displayName
                + " &7after holding &f" + formatHumanDuration(winnerHoldSeconds));
        body.add(null);
        body.add("&7Standings");
        int count = Math.min(3, Math.min(
                standingNames != null ? standingNames.length : 0,
                standingSeconds != null ? standingSeconds.length : 0));
        for (int i = 0; i < count; i++) {
            if (i == 0) {
                body.add(KOTH_MEDALS[i] + " &f" + standingNames[i]
                        + ApexTypography.SEP_META + "&6&lWINNER");
            } else {
                body.add(KOTH_MEDALS[i] + " &f" + standingNames[i]
                        + ApexTypography.SEP_META + "&f" + formatHumanDuration(standingSeconds[i]));
            }
        }
        if (winnerRewardLine != null && !winnerRewardLine.isEmpty()) {
            body.add(null);
            body.add(winnerRewardLine);
        }
        announce(eventTitle("KOTH", "&aCaptured"), body.toArray(new String[0]));
    }

    /** KoTH ended without a full capture — time rankings only. */
    public static void announceKothEndedRankings(String displayName,
                                                 String[] standingNames, int[] standingSeconds,
                                                 String rewardLine) {
        List<String> body = new ArrayList<String>();
        body.add("&f" + displayName);
        body.add("&7Time expired &8· &7no team held long enough to capture");
        body.add(null);
        body.add("&7Standings");
        int count = Math.min(3, Math.min(
                standingNames != null ? standingNames.length : 0,
                standingSeconds != null ? standingSeconds.length : 0));
        for (int i = 0; i < count; i++) {
            body.add(KOTH_MEDALS[i] + " &f" + standingNames[i]
                    + ApexTypography.SEP_META + "&f" + formatHumanDuration(standingSeconds[i]));
        }
        if (count == 0) {
            body.add("&7Nobody contested the hill");
        }
        if (rewardLine != null && !rewardLine.isEmpty()) {
            body.add(null);
            body.add(rewardLine);
        }
        announce(eventTitle("KOTH", "&7Ended"), body.toArray(new String[0]));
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
        StringBuilder sb = new StringBuilder(metaLine("Reward",
                "&a$" + String.format(Locale.US, "%,.0f", deposit)));
        if (keyCount > 0) {
            sb.append(" &8+ &e").append(keyCount).append(keyCount == 1 ? " Key" : " Keys");
        }
        if (clanPts > 0) {
            sb.append(" &8+ &6").append((int) clanPts).append(" Team Points");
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

    public static String barTargetMarked(String timeColored, String bountyFormatted, int clanPoints) {
        return ApexTypography.actionBar("TARGET",
                "&c&lMARKED",
                timeColored,
                "&a$" + bountyFormatted,
                "&6" + clanPoints + " TP");
    }

    /** Warzone Target — hunters in the same world. */
    public static String barTargetTrack(String targetName, int distanceMeters, String timeColored, String bountyFormatted) {
        String distColor = distanceMeters <= 30 ? "&c" : (distanceMeters <= 80 ? "&e" : "&f");
        return ApexTypography.actionBar("TARGET",
                "&c" + targetName,
                distColor + distanceMeters + "m",
                "&a$" + bountyFormatted,
                timeColored);
    }

    /** Warzone Target — hunters in another world. */
    public static String barTargetRemote(String targetName, String timeColored, String bountyFormatted) {
        return ApexTypography.actionBar("TARGET",
                "&c" + targetName,
                "&7Warzone",
                "&a$" + bountyFormatted,
                timeColored);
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
        announce(
                "&a&lFISHING &8| &aNow Live",
                "&7Catch the most fish at the &fpond &8· &f" + formatOgClock(durationSeconds),
                "&7Top finishes pay &a$ &7+ &6team points"
        );
    }

    public static void announceSilverfishStart(int durationSeconds) {
        announce(
                "&7&lSILVERFISH &8| &aNow Live",
                "&7Slay the most silvermites in the &fpit &8· &f" + formatOgClock(durationSeconds),
                "&7Top finishes pay &a$ &7+ &6team points"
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

    // ── Warzone rotations (Target, Bloodbath, Supply) ───────────────────────

    public static void announceTargetStart(String targetName, String duration, String rewardMoney, int teamPoints) {
        announce(
                eventTitle("TARGET", statusNowLive()),
                "&c&l" + targetName + " &7is marked in &cWarzone",
                metaLine("Objective", "Survive the timer or claim the bounty"),
                metaLine("Time limit", duration),
                metaLine("Bounty", "&a" + rewardMoney + " &7+ &6" + teamPoints + " Team Points")
        );
    }

    public static void broadcastTarget(String bodyAmpersand) {
        broadcastChannel("TARGET", bodyAmpersand);
    }

    public static void announceBloodbathStart() {
        announce(
                eventTitleColored("&4", "BLOODBATH", statusNowLive()),
                metaLine("Objective", "Deal the most player damage in &cWarzone"),
                metaLine("Duration", "10 minutes"),
                metaLine("Prizes", "Top 3 earn cash, Team Points, and Tokens")
        );
    }

    public static void announceBloodbathWarn() {
        announce(eventTitleColored("&4", "BLOODBATH", "&e1 Minute Left"),
                "&7The event ends in &c1 minute&7.");
    }

    public static void announceBloodbathEnd(String... body) {
        announce(eventTitleColored("&4", "BLOODBATH", "&aComplete"), body);
    }

    public static void announceTargetOneMinute() {
        announce(eventTitle("TARGET", "&e1 Minute Left"),
                "&7The Target must survive &c1 more minute &7to claim the bounty.");
    }

    public static void announceTargetSurvived(String targetName, String rewardMoney) {
        announce(eventTitle("TARGET", "&aComplete"),
                "&f" + targetName + " &7survived the hunt",
                metaLine("Bounty claimed", "&a" + rewardMoney));
    }

    public static void announceTargetClaimed(String targetName, String killerName, String rewardMoney) {
        announce(eventTitle("TARGET", "&aComplete"),
                "&c" + targetName + " &7was eliminated by &f" + killerName,
                metaLine("Bounty claimed", "&a" + rewardMoney));
    }

    public static void announceSupplyCaches(int count, int minutes) {
        announce(
                eventTitle("SUPPLY", "&eIncoming"),
                metaLine("Caches", "&f" + count + " &7landing in &cWarzone"),
                metaLine("Duration", minutes + (minutes == 1 ? " minute" : " minutes") + " until expiry")
        );
    }

    public static void announceSupplyWarn(int minutesLeft) {
        if (minutesLeft <= 1) {
            announce(eventTitle("SUPPLY", "&e1 Minute Left"),
                    "&7Unclaimed caches expire in &c1 minute&7.");
        } else {
            broadcastChannel("SUPPLY", metaLine("Time remaining", minutesLeft + " minutes"));
        }
    }

    public static void announceSupplyEnd(String detailAmpersand) {
        announce(eventTitle("SUPPLY", "&7Ended"), metaLine("Remaining", detailAmpersand));
    }

    public static void announceSupplyClaimedAll() {
        announce(eventTitle("SUPPLY", "&7Ended"), "&7Every cache has been claimed");
    }

    public static void broadcastSupply(String bodyAmpersand) {
        broadcastChannel("SUPPLY", bodyAmpersand);
    }
}
