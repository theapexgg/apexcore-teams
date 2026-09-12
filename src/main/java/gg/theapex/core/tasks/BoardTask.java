package gg.theapex.core.tasks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.duels.DuelArena;
import gg.theapex.core.duels.DuelBase;
import gg.theapex.core.events.BlockPartyEvent;
import gg.theapex.core.events.FFAEvent;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.events.LMSEvent;
import gg.theapex.core.events.HungerGamesEvent;
import gg.theapex.core.events.OITCEvent;
import gg.theapex.core.events.RelicEvent;
import gg.theapex.core.events.RedRoverEvent;
import gg.theapex.core.events.SpleefEvent;
import gg.theapex.core.events.SumoEvent;
import gg.theapex.core.events.TDMEvent;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.managers.DTCManager;
import gg.theapex.core.managers.SeriesManager;
import gg.theapex.core.managers.WagerManager;
import gg.theapex.core.utils.KothRegionUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scoreboard.Criterias;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class BoardTask extends BukkitRunnable {

    private final ApexCore plugin;
    private final ScoreboardConfig layout;

    private final DecimalFormat moneyFormat = new DecimalFormat("#,##0.00");
    private static final ThreadLocal<DecimalFormat> SHORT_FORMAT = ThreadLocal.withInitial(() -> {
        DecimalFormat df = new DecimalFormat("#,##0.0");
        df.setRoundingMode(RoundingMode.DOWN);
        return df;
    });
    private final DecimalFormat kdrFormat = new DecimalFormat("0.00");
    private final SimpleDateFormat monthFormat = new SimpleDateFormat("MMMM");

    private final String[] colors = {
            "§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7", "§8", "§9", "§a", "§b", "§c", "§d", "§e", "§f"
    };

    // Cached per-tick snapshots to guarantee thread safety and stop tick-time spikes
    private volatile List<Clan> topClansSnapshot;
    private volatile Map<String, Integer> clanRankMap = new ConcurrentHashMap<>();
    private volatile KothEvent currentEventSnapshot;
    private int tickCounter;

    public BoardTask(ApexCore plugin) {
        this.plugin = plugin;
        this.layout = new ScoreboardConfig(plugin);
        moneyFormat.setRoundingMode(RoundingMode.DOWN);
        kdrFormat.setRoundingMode(RoundingMode.DOWN);
        this.topClansSnapshot = new ArrayList<>();
        this.clanRankMap = new ConcurrentHashMap<>();
    }

    /** Reload {@code scoreboard.yml} without restarting the task. */
    public void reloadLayout() {
        layout.reload();
    }

    public ScoreboardConfig getLayout() {
        return layout;
    }

    @Override
    public void run() {
        tickCounter = (tickCounter + 1) % 10;
        boolean fullRefreshTick = tickCounter == 0;

        // Keep expensive snapshots at 1Hz; combat sidebars still update every run.
        if (fullRefreshTick) {
            List<Clan> allTop = plugin.getClanManager().getTopClans();
            topClansSnapshot = allTop != null ? allTop.subList(0, Math.min(10, allTop.size())) : new ArrayList<>();
            clanRankMap = buildRankMap(topClansSnapshot);
            currentEventSnapshot = plugin.getKothManager().getActiveKoth();
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            boolean combatSidebar = plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player);
            if (!combatSidebar && !fullRefreshTick && !needsBoard(player)) {
                continue;
            }
            try {
                updateBoard(player);
            } catch (Exception e) {
                plugin.getLogger().warning("Error updating scoreboard for " + player.getName() + ": " + e.getMessage());
            }
        }
    }

    /** Assign or refresh the sidebar for one player (e.g. on join). */
    public void updatePlayer(Player player) {
        if (player == null || !player.isOnline()) return;
        try {
            updateBoard(player);
        } catch (Exception e) {
            plugin.getLogger().warning("Error updating scoreboard for " + player.getName() + ": " + e.getMessage());
        }
    }

    /**
     * Adds the same below-name health objective used by FFA without replacing
     * the player's scoreboard or disturbing its sidebar/other objectives.
     */
    private void ensureHealthObjective(Scoreboard board) {
        Objective health = board.getObjective("showhealth");
        if (health == null) {
            health = board.registerNewObjective("showhealth", Criterias.HEALTH);
        }

        if (health.getDisplaySlot() != DisplaySlot.BELOW_NAME) {
            health.setDisplaySlot(DisplaySlot.BELOW_NAME);
        }

        String displayName = cc("&4&l❤");
        if (!displayName.equals(health.getDisplayName())) {
            health.setDisplayName(displayName);
        }
    }

    private boolean needsBoard(Player player) {
        Scoreboard board = player.getScoreboard();
        if (board == null || board.equals(Bukkit.getScoreboardManager().getMainScoreboard())) {
            return true;
        }
        return board.getObjective("ApexBoard") == null;
    }

    private Map<String, Integer> buildRankMap(List<Clan> topClans) {
        Map<String, Integer> ranks = new ConcurrentHashMap<>(topClans.size());
        for (int i = 0; i < topClans.size(); i++) {
            ranks.put(topClans.get(i).getId(), i + 1);
        }
        return ranks;
    }

    private void updateBoard(Player player) {
        Scoreboard board = player.getScoreboard();

        if (board == null || board.equals(Bukkit.getScoreboardManager().getMainScoreboard())) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
            player.setScoreboard(board);
        }

        ensureHealthObjective(board);

        Objective obj = board.getObjective("ApexBoard");
        if (obj == null) {
            obj = board.registerNewObjective("ApexBoard", "dummy");
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            obj.setDisplayName(cc(layout.title()));
        } else {
            String title = cc(layout.title());
            if (!title.equals(obj.getDisplayName())) {
                obj.setDisplayName(title);
            }
        }

        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        double balance = plugin.getEconomyManager().getBalance(player);
        int streak = (data != null) ? data.getCurrentStreak() : 0;
        int kills = (data != null) ? data.getKills() : 0;
        int deaths = (data != null) ? data.getDeaths() : 0;
        int assists = (data != null) ? data.getAssists() : 0;
        double kdr = (deaths > 0) ? (double) kills / (double) deaths : kills;

        String dateStr = formatBoardDate(new Date());
        boolean combatSidebar = plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player);
        Outpost cappingOutpost = plugin.getOutpostManager().getPlayerCappingOutpost(player);
        boolean compactPlayer = requiresCompactPlayerStats(player, currentEventSnapshot, cappingOutpost);

        String killsS = String.valueOf(kills);
        String deathsS = String.valueOf(deaths);
        String assistsS = String.valueOf(assists);
        String streakS = String.valueOf(streak);
        String kdrS = kdrFormat.format(kdr);

        List<String> lines = new ArrayList<>();

        lines.add(center(layout.seasonLine(dateStr)));
        lines.add("&1 ");

        if (isInMinigameBoard(player)) {
            addMinigameSidebar(lines, player);
            lines.add("&3 ");
            lines.add("&r" + votePartyFooter());
            lines.add("&4 ");
            applyFlickerFree(board, obj, lines);
            return;
        }

        lines.add(layout.format("player.name", "player", player.getName()));
        // Combat HUD replaces the team block. Fight objectives (KoTH / Citadel / Clash /
        // Hardpoint / DTC / boss) stay on the board while tagged.
        boolean fightSidebar = keepFightSidebarInCombat();
        if (combatSidebar && !fightSidebar) {
            double godAppleSeconds = plugin.getCooldownManager().getGodAppleCooldown(player);
            long combatTagMillis = plugin.getCombatManager().getTagRemainingMillis(player);

            lines.add(layout.format("player.kills", "kills", killsS));
            lines.add(layout.format("player.assists", "assists", assistsS));
            lines.add(layout.format("player.kdr", "kdr", kdrS));
            lines.add(layout.format("player.killstreak", "streak", streakS));
            lines.add("&2 ");

            lines.add(layout.format("combat.header"));
            if (godAppleSeconds > 0.0D) {
                lines.add(layout.format("player.god-apple",
                        "value", formatActionbarStyleSeconds(godAppleSeconds)));
            }
            lines.add(layout.format("combat.combat-tag",
                    "value", formatActionbarStyleSeconds(combatTagMillis / 1000.0D)));

            lines.add("&3 ");
            lines.add("&r" + votePartyFooter());
            lines.add("&4 ");

            applyFlickerFree(board, obj, lines);
            return;
        }

        // Long god-apple cooldown stays visible outside combat too.
        double godAppleIdleSeconds = plugin.getCooldownManager().getGodAppleCooldown(player);
        if (compactPlayer) {
            lines.add(layout.format("player.kills", "kills", killsS));
            lines.add(layout.format("player.kdr", "kdr", kdrS));
            if (combatSidebar && fightSidebar) {
                // Stay inside the 15-line cap: combat timer instead of streak / god apple.
                lines.add(layout.format("combat.combat-tag",
                        "value", formatActionbarStyleSeconds(
                                plugin.getCombatManager().getTagRemainingMillis(player) / 1000.0D)));
            } else {
                if (godAppleIdleSeconds > 0.0D) {
                    // Stay inside the 15-line cap: god apple instead of streak when X/Z coords need a second row.
                    lines.add(layout.format("player.god-apple",
                            "value", formatActionbarStyleSeconds(godAppleIdleSeconds)));
                } else {
                    lines.add(layout.format("player.killstreak", "streak", streakS));
                }
            }
        } else {
            lines.add(layout.format("player.kills", "kills", killsS));
            lines.add(layout.format("player.deaths", "deaths", deathsS));
            lines.add(layout.format("player.kdr", "kdr", kdrS));
            lines.add(layout.format("player.killstreak", "streak", streakS));
            if (godAppleIdleSeconds > 0.0D) {
                lines.add(layout.format("player.god-apple",
                        "value", formatActionbarStyleSeconds(godAppleIdleSeconds)));
            } else {
                lines.add(layout.format("player.assists", "assists", assistsS));
            }
            lines.add(layout.format("player.balance", "balance", formatMoneyShort(balance)));
        }
        lines.add("&2 ");

        // ── Hardpoint event (highest priority) ────────────────────────────────
        boolean specialEventShown = false;
        if (plugin.getHardpointManager() != null && plugin.getHardpointManager().isActive()) {
            gg.theapex.core.hardpoint.HardpointEvent hp = plugin.getHardpointManager().getActiveEvent();
            if (hp != null && hp.isActive()) {
                addHardpointScoreboardLeaderboard(lines, hp);
                specialEventShown = true;
            }
        }

        // ── Boss event (second priority) ──────────────────────────────────────
        if (!specialEventShown && plugin.getBossManager() != null && plugin.getBossManager().isActive()) {
            String bossLine = plugin.getBossManager().getScoreboardLine();
            if (bossLine != null) {
                String[] bossParts = bossLine.split("\\|", 2);
                String tierName = plugin.getBossManager().getActiveTierName();
                lines.add(tierName != null ? tierName : layout.format("boss.default-header"));
                lines.add(layout.format("boss.health", "health", bossParts[0]));
                if (bossParts.length > 1) {
                    lines.add(layout.format("boss.detail", "text", bossParts[1]));
                }
                specialEventShown = true;
            }
        }

        // ── Mini-game sidebar is handled above (early-out). ─

        // Destroy The Core (walk-in; takes the KoTH slot if both are live)
        boolean dtcSidebar = false;
        if (!specialEventShown && plugin.getDTCManager() != null
                && plugin.getDTCManager().isActive()) {
            addDtcScoreboard(lines);
            dtcSidebar = true;
        }

        // KoTH / Citadel sidebar (hides clan block below to keep the board short)
        boolean kothSidebar = false;
        if (!specialEventShown && !dtcSidebar && currentEventSnapshot != null && currentEventSnapshot.getState() == GameEvent.GameState.RUNNING) {
            addKothScoreboardLeaderboard(lines, currentEventSnapshot);
            kothSidebar = true;

        } else if (!specialEventShown && !dtcSidebar) {
            if (plugin.getKingOfTheLadderManager().isActive()) {
                addKotlSidebar(lines, player);
                specialEventShown = true;
            }
        }

        // ── Duel sidebar ──────────────────────────────────────────────────────────
        if (!specialEventShown && !kothSidebar && !dtcSidebar) {
            WagerManager wagerMgr = plugin.getWagerManager();
            if (wagerMgr != null && wagerMgr.isInWager(player)) {
                addWagerSidebar(lines, player);
                specialEventShown = true;
            }
        }

        if (!specialEventShown && !kothSidebar && !dtcSidebar) {
            SeriesManager seriesMgr = plugin.getSeriesManager();
            if (seriesMgr != null && seriesMgr.isInSeries(player)) {
                addSeriesSidebar(lines, player);
                specialEventShown = true;
            }
        }

        if (!specialEventShown && !kothSidebar && !dtcSidebar) {
            DuelManager duelMgr = plugin.getDuelManager();
            if (duelMgr != null) {
                if (duelMgr.isInDuel(player)) {
                    DuelArena duelArena = duelMgr.getPlayerArena(player);
                    if (duelArena != null) {
                        addDuelSidebar(lines, player, duelArena);
                        specialEventShown = true;
                    }
                } else if (duelMgr.isSpectating(player)) {
                    DuelArena duelArena = duelMgr.getArenaForSpectator(player);
                    if (duelArena != null) {
                        addDuelSpectatorSidebar(lines, player, duelArena);
                        specialEventShown = true;
                    }
                }
            }
        }

        if (!specialEventShown && cappingOutpost != null) {

            lines.add(layout.format("outpost.header", "name", cappingOutpost.getDisplayName()));
            String bar = getProgressBar(cappingOutpost.getPercentage(), 100);
            lines.add(layout.format("outpost.capturing"));
            lines.add(layout.format("outpost.bar", "bar", bar));

        } else if (!specialEventShown && !kothSidebar && !dtcSidebar) {
            Clan clan = plugin.getClanManager().getClanByPlayer(player);
            if (clan != null) {
                // Fixed gold — nametag upgrade colour stays on nametags only, not the sidebar.
                lines.add(layout.format("clan.header", "clan", clan.getName()));
                // Series era: the sideboard shows the week's Series place and record.
                String seriesPlace = "-";
                String seriesRecord = "0W-0L";
                SeriesManager seriesMgr = plugin.getSeriesManager();
                if (seriesMgr != null) {
                    int place = seriesMgr.getStandingPlace(clan);
                    if (place > 0) seriesPlace = String.valueOf(place);
                    seriesRecord = seriesMgr.getWeekRecord(clan);
                }
                lines.add(layout.format("clan.ranking", "rank", seriesPlace));
                lines.add(layout.format("clan.points", "points", seriesRecord));
            } else {
                lines.add(layout.format("clan.no-team"));
                lines.add(layout.format("clan.no-team-hint-1"));
                lines.add(layout.format("clan.no-team-hint-2"));
            }
        }

        lines.add("&3 ");
        lines.add("&r" + votePartyFooter());
        lines.add("&4 ");

        applyFlickerFree(board, obj, lines);
    }

    private void applyFlickerFree(Scoreboard board, Objective obj, List<String> lines) {
        Set<String> activeEntries = new HashSet<>();

        for (int i = 0; i < 15; i++) {
            int score = lines.size() - i;
            String entry = colors[i] + "§r";

            if (i < lines.size()) {
                activeEntries.add(entry);
                String coloredLine = cc(lines.get(i));
                Team team = board.getTeam("line_" + i);
                if (team == null) {
                    team = board.registerNewTeam("line_" + i);
                }

                if (!team.hasEntry(entry)) {
                    team.addEntry(entry);
                }

                String prefix;
                String suffix = "";

                if (coloredLine.length() <= 16) {
                    prefix = coloredLine;
                } else {
                    int splitIndex = 16;
                    if (coloredLine.charAt(15) == '§') {
                        splitIndex = 15;
                    }
                    prefix = coloredLine.substring(0, splitIndex);
                    String lastColors = ChatColor.getLastColors(prefix);
                    suffix = (lastColors.isEmpty() ? "§f" : lastColors) + coloredLine.substring(splitIndex);

                    if (suffix.length() > 16) {
                        suffix = suffix.substring(0, 16);
                        if (suffix.charAt(suffix.length() - 1) == ChatColor.COLOR_CHAR) {
                            suffix = suffix.substring(0, suffix.length() - 1);
                        }
                    }
                }

                // Skip unchanged packets — rewriting the same prefix/suffix every
                // tick floods 1.8 clients even when the sidebar line did not move.
                if (!prefix.equals(team.getPrefix())) {
                    team.setPrefix(prefix);
                }
                if (!suffix.equals(team.getSuffix())) {
                    team.setSuffix(suffix);
                }
                org.bukkit.scoreboard.Score boardScore = obj.getScore(entry);
                if (boardScore.getScore() != score) {
                    boardScore.setScore(score);
                }
            } else {
                // Instantly clear scores that fall outside the active line count
                board.resetScores(entry);
            }
        }

        // Active memory leak prevention: Purge dynamically spawned teams that are no longer used
        for (Team team : board.getTeams()) {
            if (!team.getName().startsWith("line_")) continue;
            boolean inUse = false;
            for (String e : team.getEntries()) {
                if (activeEntries.contains(e)) {
                    inUse = true;
                    break;
                }
            }
            if (!inUse) {
                for (String e : team.getEntries()) {
                    board.resetScores(e);
                }
                team.unregister();
            }
        }
    }

    private String votePartyFooter() {
        int votes = 0;
        int goal = gg.theapex.core.managers.VoteManager.PARTY_GOAL;
        if (plugin.getVoteManager() != null) {
            votes = plugin.getVoteManager().getPartyVotes();
            goal = plugin.getVoteManager().getPartyGoal();
        }
        return layout.footer(String.valueOf(votes), String.valueOf(goal));
    }

    private String formatMoneyShort(double value) {
        DecimalFormat df = SHORT_FORMAT.get();
        double abs = Math.abs(value);
        if (abs >= 1_000_000_000D) return df.format(value / 1_000_000_000D) + "b";
        if (abs >= 1_000_000D) return df.format(value / 1_000_000D) + "m";
        if (abs >= 1_000D) return df.format(value / 1_000D) + "k";
        return moneyFormat.format(value);
    }

    /** e.g. 21st August — ordinal day + full month for the Season line. */
    private String formatBoardDate(Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        int day = cal.get(Calendar.DAY_OF_MONTH);
        return day + ordinalSuffix(day) + " " + monthFormat.format(date);
    }

    private static String ordinalSuffix(int day) {
        if (day >= 11 && day <= 13) {
            return "th";
        }
        switch (day % 10) {
            case 1:
                return "st";
            case 2:
                return "nd";
            case 3:
                return "rd";
            default:
                return "th";
        }
    }

    private String center(String text) {
        int maxWidth = 26;
        int length = ChatColor.stripColor(cc(text)).length();
        if (length >= maxWidth) return text;
        int spaces = (maxWidth - length) / 2;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < spaces; i++) sb.append(" ");
        sb.append(text);
        return sb.toString();
    }

    private String cc(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private String getProgressBar(int current, int max) {
        int totalBars = 12;
        if (max <= 0) max = 1;
        double percentage = (double) current / (double) max;
        percentage = Math.max(0.0, Math.min(1.0, percentage));
        int filledBars = (int) (percentage * totalBars);
        int emptyBars = totalBars - filledBars;
        return "&a" + repeat(":", filledBars) + "&7" + repeat(":", emptyBars);
    }

    private String repeat(String s, int count) {
        if (count <= 0) return "";
        StringBuilder sb = new StringBuilder(count * s.length());
        for (int i = 0; i < count; i++) sb.append(s);
        return sb.toString();
    }

    // ── Duel sidebars ─────────────────────────────────────────────────────────

    private void addDuelSidebar(List<String> lines, Player viewer, DuelArena arena) {
        DuelBase myBase  = arena.getFirstBase().getPlayers().contains(viewer)
                ? arena.getFirstBase() : arena.getSecondBase();
        DuelBase oppBase = (myBase == arena.getFirstBase()) ? arena.getSecondBase() : arena.getFirstBase();

        String oppName = oppBase.getPlayers().isEmpty() ? "?" : oppBase.getPlayers().get(0).getName();
        String kitName = plugin.getDuelKitManager().getDisplayName(myBase.getKitId());
        String timeStr = duelMmSs(arena.getFightDurationSeconds());

        lines.add(layout.format("duel.header"));
        lines.add(layout.format("duel.vs", "opponent", oppName));
        lines.add(layout.format("duel.kit", "kit", kitName));
        lines.add(layout.format("duel.time", "time", timeStr));
        if (arena.getWager() > 0) {
            lines.add(layout.format("duel.wager", "wager", String.format("%.0f", arena.getWager())));
        }
    }

    private void addDuelSpectatorSidebar(List<String> lines, Player viewer, DuelArena arena) {
        String p1 = arena.getFirstBase().getPlayers().isEmpty()
                ? "?" : arena.getFirstBase().getPlayers().get(0).getName();
        String p2 = arena.getSecondBase().getPlayers().isEmpty()
                ? "?" : arena.getSecondBase().getPlayers().get(0).getName();

        lines.add(layout.format("duel.spectating"));
        lines.add(layout.format("duel.spectating-vs", "p1", p1, "p2", p2));
        lines.add(layout.format("duel.time", "time", duelMmSs(arena.getFightDurationSeconds())));
    }

    private void addWagerSidebar(List<String> lines, Player viewer) {
        WagerManager wm = plugin.getWagerManager();
        if (wm == null || wm.getLive() == null) return;
        WagerManager.WagerMatch match = wm.getLive();
        boolean onA = match.rosterA.contains(viewer.getUniqueId());
        Clan them = plugin.getClanManager().getClanById(onA ? match.clanB : match.clanA);
        String opp = them != null ? them.getName() : "---";
        int remain = (int) Math.max(0L, (match.endsAt - System.currentTimeMillis()) / 1000L);
        int aliveUs = match.standing(onA ? match.rosterA : match.rosterB);
        int aliveThem = match.standing(onA ? match.rosterB : match.rosterA);
        lines.add(layout.format("wager.header"));
        lines.add(layout.format("wager.vs", "opponent", opp));
        lines.add(layout.format("wager.alive", "us", String.valueOf(aliveUs), "them", String.valueOf(aliveThem)));
        lines.add(layout.format("wager.time", "time", duelMmSs(remain)));
        lines.add(layout.format("wager.stake", "stake", String.valueOf(match.stake)));
    }

    private void addSeriesSidebar(List<String> lines, Player viewer) {
        SeriesManager sm = plugin.getSeriesManager();
        if (sm == null || sm.getLive() == null) return;
        SeriesManager.SeriesMatch match = sm.getLive();
        boolean onA = match.rosterA.contains(viewer.getUniqueId());
        Clan them = plugin.getClanManager().getClanById(onA ? match.clanB : match.clanA);
        String opp = them != null ? them.getName() : "---";
        int remain = (int) Math.max(0L, (match.roundEndsAt - System.currentTimeMillis()) / 1000L);
        int scoreUs = onA ? match.scoreA : match.scoreB;
        int scoreThem = onA ? match.scoreB : match.scoreA;
        int aliveUs = countStanding(match, onA ? match.rosterA : match.rosterB);
        int aliveThem = countStanding(match, onA ? match.rosterB : match.rosterA);
        lines.add(layout.format("series.header"));
        lines.add(layout.format("series.vs", "opponent", opp));
        lines.add(layout.format("series.score", "us", String.valueOf(scoreUs), "them", String.valueOf(scoreThem)));
        lines.add(layout.format("series.alive", "us", String.valueOf(aliveUs), "them", String.valueOf(aliveThem)));
        lines.add(layout.format("series.time", "time", duelMmSs(remain)));
    }

    private int countStanding(SeriesManager.SeriesMatch match, java.util.Set<java.util.UUID> roster) {
        int n = 0;
        for (java.util.UUID id : roster) {
            if (match.eliminated.contains(id)) continue;
            Player p = org.bukkit.Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) n++;
        }
        return n;
    }

    private static String duelMmSs(int totalSeconds) {
        int s = Math.max(0, totalSeconds);
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    /**
     * Fight objectives that must stay on the sidebar while combat tagged.
     * DTC already did this; Citadel / KoTH / Clash / Hardpoint / boss were dropping off.
     */
    private boolean keepFightSidebarInCombat() {
        if (plugin.getDTCManager() != null && plugin.getDTCManager().isActive()) {
            return true;
        }
        if (plugin.getHardpointManager() != null && plugin.getHardpointManager().isActive()) {
            gg.theapex.core.hardpoint.HardpointEvent hp = plugin.getHardpointManager().getActiveEvent();
            if (hp != null && hp.isActive()) return true;
        }
        if (plugin.getBossManager() != null && plugin.getBossManager().isActive()
                && plugin.getBossManager().getScoreboardLine() != null) {
            return true;
        }
        return currentEventSnapshot != null
                && currentEventSnapshot.getState() == GameEvent.GameState.RUNNING;
    }

    /** Compact player stats when an event/duel/outpost module replaces the team block. */
    private boolean requiresCompactPlayerStats(Player player, KothEvent kothSnapshot, Outpost cappingOutpost) {
        if (plugin.getHardpointManager() != null && plugin.getHardpointManager().isActive()) {
            gg.theapex.core.hardpoint.HardpointEvent hp = plugin.getHardpointManager().getActiveEvent();
            if (hp != null && hp.isActive()) return true;
        }
        if (plugin.getBossManager() != null && plugin.getBossManager().isActive()
                && plugin.getBossManager().getScoreboardLine() != null) {
            return true;
        }
        if (isInMinigameBoard(player)) {
            return true;
        }
        if (plugin.getDTCManager() != null && plugin.getDTCManager().isActive()) {
            return true;
        }
        if (kothSnapshot != null && kothSnapshot.getState() == GameEvent.GameState.RUNNING) {
            return true;
        }
        if (plugin.getKingOfTheLadderManager().isActive()) {
            return true;
        }
        DuelManager duelMgr = plugin.getDuelManager();
        if (duelMgr != null && (duelMgr.isInDuel(player) || duelMgr.isSpectating(player))) {
            return true;
        }
        if (plugin.getWagerManager() != null && plugin.getWagerManager().isInWager(player)) {
            return true;
        }
        if (plugin.getSeriesManager() != null && plugin.getSeriesManager().isInSeries(player)) {
            return true;
        }
        return cappingOutpost != null;
    }

    /**
     * KoTH / Citadel sidebar.
     * Standard: capture HUD (Status / Capper / Capture).
     * Citadel: Time + top 3 (timer before name so 1.8 does not clip it).
     */
    private void addKothScoreboardLeaderboard(List<String> lines, KothEvent koth) {
        String titleColor = "&6&l";
        String title = ChatColor.stripColor(koth.getDisplayName());
        if (title == null || title.isEmpty()) {
            title = koth.getType() == KothEvent.KothType.CITADEL ? "Citadel"
                    : (koth.getType() == KothEvent.KothType.CLASH ? "Clash" : "KoTH");
        }
        lines.add(titleColor + title);

        if (koth.getType() == KothEvent.KothType.STANDARD || koth.getType() == KothEvent.KothType.CLASH) {
            addStandardKothCaptureHud(lines, koth);
            return;
        }

        lines.add(layout.format("koth.time", "time", kothMmSs(koth.getCitadelTimeRemaining())));

        Map<String, Integer> held = koth.getCitadelProgress();
        Map<String, String> names = koth.getCitadelFactionNames();

        List<Map.Entry<String, Integer>> sorted = sortedEntries(held);
        for (int i = 0; i < 3; i++) {
            int rank = i + 1;
            if (i < sorted.size()) {
                Map.Entry<String, Integer> e = sorted.get(i);
                String nm = names.getOrDefault(e.getKey(), "???");
                String value = kothMmSs(e.getValue());
                String configured = layout.format("koth.entry",
                        "rank", String.valueOf(rank), "name", nm, "value", value);
                if (scoreboardLineFits(cc(configured))) {
                    lines.add(configured);
                } else {
                    lines.add(kothStandingLine(rank, nm, value, true));
                }
            } else {
                String empty = kothMmSs(0);
                String configured = layout.format("koth.empty",
                        "rank", String.valueOf(rank), "value", empty);
                if (scoreboardLineFits(cc(configured))) {
                    lines.add(configured);
                } else {
                    lines.add(kothStandingLine(rank, "---", empty, false));
                }
            }
        }
    }

    /** Standard hill: Status / Capper / Capture / X / Z — no hold leaderboard. */
    private void addStandardKothCaptureHud(List<String> lines, KothEvent koth) {
        KothEvent.KothStatus status = koth.getKothStatus();
        lines.add(layout.format("koth.status", "status", standardKothStatusLabel(status)));

        String capper = koth.getCapperName();
        boolean hasCapper = capper != null && !capper.isEmpty() && !"None".equalsIgnoreCase(capper)
                && status != KothEvent.KothStatus.IDLE;

        if (!hasCapper) {
            lines.add(layout.format("koth.capper-empty"));
            lines.add(layout.format("koth.capture-empty"));
        } else {
            lines.add(shrinkKothCapperLine(capper));
            lines.add(layout.format("koth.capture", "time", kothMmSs(koth.getTimer())));
        }

        addScoreboardCoords(lines, "koth", KothRegionUtil.centerOf(koth.getRegionName()));
    }

    private static String standardKothStatusLabel(KothEvent.KothStatus status) {
        if (status == null) return "&7Open";
        switch (status) {
            case ACTIVE:
                return "&aCapping";
            case CONTESTED:
                return "&cContested";
            case GRACE:
                return "&eGrace";
            case IDLE:
            default:
                return "&7Open";
        }
    }

    /** Shrink capper name so 1.8's 16+16 limit keeps Capper: visible. */
    private String shrinkKothCapperLine(String name) {
        String rawName = ChatColor.stripColor(name != null ? name : "???");
        if (rawName.isEmpty()) rawName = "???";

        for (int nameLen = rawName.length(); nameLen >= 1; nameLen--) {
            String shown = rawName.substring(0, nameLen);
            String configured = layout.format("koth.capper", "name", shown);
            if (scoreboardLineFits(cc(configured))) {
                return configured;
            }
        }
        return layout.format("koth.capper-empty");
    }

    /**
     * 1.8 sidebar is prefix(16)+suffix(16) including color codes, so a trailing
     * timer used to vanish behind long team names. Rank + time first; name shrinks.
     */
    private String kothStandingLine(int rank, String name, String value, boolean occupied) {
        String rawName = ChatColor.stripColor(name != null ? name : "???");
        if (rawName.isEmpty()) rawName = "???";

        String rankColor = occupied ? "&e" : "&7";
        String timeColor = occupied ? "&f" : "&8";
        String nameColor = occupied ? "&6" : "&8";

        for (int nameLen = rawName.length(); nameLen >= 0; nameLen--) {
            String shown = rawName.substring(0, nameLen);
            String line = rankColor + "#" + rank + " " + timeColor + value
                    + (shown.isEmpty() ? "" : " " + nameColor + shown);
            if (scoreboardLineFits(cc(line))) {
                return line;
            }
        }
        return rankColor + "#" + rank + " " + timeColor + value;
    }

    /** True when {@link #applyFlickerFree} can show the whole translated line. */
    private static boolean scoreboardLineFits(String coloredLine) {
        if (coloredLine.length() <= 16) return true;
        int splitIndex = 16;
        if (coloredLine.charAt(15) == ChatColor.COLOR_CHAR) {
            splitIndex = 15;
        }
        String prefix = coloredLine.substring(0, splitIndex);
        String lastColors = ChatColor.getLastColors(prefix);
        if (lastColors.isEmpty()) lastColors = "§f";
        return lastColors.length() + (coloredLine.length() - splitIndex) <= 16;
    }

    private List<Map.Entry<String, Integer>> sortedEntries(Map<String, Integer> map) {
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(map.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        return sorted;
    }

    private void addHardpointScoreboardLeaderboard(List<String> lines, gg.theapex.core.hardpoint.HardpointEvent hp) {
        lines.add(layout.format("hardpoint.header"));
        lines.add(layout.format("hardpoint.zone", "zone", hp.getActiveZoneDisplayName()));
        addScoreboardCoords(lines, "hardpoint", KothRegionUtil.centerOf(hp.getActiveZoneId()));
        lines.add(layout.format("hardpoint.rotate", "time", kothMmSs(hp.getZoneTimeRemainingSeconds())));
        lines.add(layout.format("hardpoint.ends", "time", kothMmSs(hp.getEventTimeRemainingSeconds())));
    }

    private void addDtcScoreboard(List<String> lines) {
        DTCManager dtc = plugin.getDTCManager();
        if (dtc == null) return;

        lines.add(layout.format("dtc.header"));
        String color = "&a";
        int max = dtc.getMaxHealth();
        int health = dtc.getHealth();
        if (max > 0) {
            double ratio = (double) health / max;
            if (ratio <= 0.25D) color = "&c";
            else if (ratio <= 0.60D) color = "&e";
        }
        lines.add(layout.format("dtc.lives",
                "color", color,
                "health", String.valueOf(health),
                "max", String.valueOf(max)));
        addScoreboardCoords(lines, "dtc", dtc.getCoreLocation());

        List<Map.Entry<UUID, Integer>> top = dtc.getTopDamage(1);
        if (top.isEmpty()) {
            lines.add(layout.format("dtc.top-empty"));
            return;
        }
        Map.Entry<UUID, Integer> first = top.get(0);
        org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayer(first.getKey());
        String rawName = op.getName() == null ? "???" : op.getName();
        lines.add(shrinkDtcTopLine(rawName, first.getValue()));
    }

    private String shrinkDtcTopLine(String name, int breaks) {
        String rawName = ChatColor.stripColor(name != null ? name : "???");
        if (rawName.isEmpty()) rawName = "???";
        String breaksText = String.valueOf(breaks);
        for (int nameLen = rawName.length(); nameLen >= 1; nameLen--) {
            String shown = rawName.substring(0, nameLen);
            String configured = layout.format("dtc.top",
                    "name", shown, "breaks", breaksText);
            if (scoreboardLineFits(cc(configured))) {
                return configured;
            }
        }
        return layout.format("dtc.top-empty");
    }

    /** Append X: / Z: when the region center resolves. */
    private void addScoreboardCoords(List<String> lines, String section, Location center) {
        if (center == null) return;
        String x = String.valueOf(center.getBlockX());
        String z = String.valueOf(center.getBlockZ());
        lines.add(layout.format(section + ".x", "x", x));
        lines.add(layout.format(section + ".z", "z", z));
    }

    private void addKotlSidebar(List<String> lines, Player player) {
        gg.theapex.core.managers.KingOfTheLadderManager mgr = plugin.getKingOfTheLadderManager();
        lines.add(layout.format("kotl.header"));
        lines.add(layout.format("kotl.time", "time", formatKotlTime(mgr.getSecondsLeft())));
        addScoreboardCoords(lines, "kotl", mgr.getActivePeakLocation());
        if (mgr.isStandingOnPeak(player)) {
            lines.add(layout.format("kotl.on-peak",
                    "seconds", String.valueOf(mgr.getPeakSeconds(player.getUniqueId()))));
        } else {
            lines.add(layout.format("kotl.climb"));
        }
    }

    private String formatKotlTime(int seconds) {
        int m = Math.max(0, seconds) / 60;
        int s = Math.max(0, seconds) % 60;
        return String.format("%02d:%02d", m, s);
    }

    private static String kothMmSs(int totalSeconds) {
        int s = Math.max(0, totalSeconds);
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    private static String formatActionbarStyleSeconds(double secondsRaw) {
        double seconds = Math.max(0.0D, secondsRaw);
        if (seconds >= 60.0D) {
            int total = (int) Math.ceil(seconds);
            return "&c" + (total / 60) + "m" + (total % 60 > 0 ? " " + (total % 60) + "s" : "");
        }
        String color = (seconds > 10.0D) ? "&c" : (seconds > 5.0D) ? "&6" : "&e";
        return color + String.format(Locale.US, "%.1f", seconds) + "s";
    }

    private void addOitcScoreboardLeaderboard(List<String> lines, Player viewer, OITCEvent oitc) {
        lines.add(layout.format("oitc.header"));
        lines.add(layout.format("oitc.target", "target", String.valueOf(oitc.getTargetKills())));
        Map<UUID, Integer> snapshot = oitc.getKillSnapshot();
        List<Map.Entry<UUID, Integer>> sorted = sortDesc(snapshot);
        Set<UUID> listed = new HashSet<UUID>();
        for (Map.Entry<UUID, Integer> entry : sorted) {
            if (lines.size() >= MINIGAME_CONTENT_LINES) return;
            Player p = Bukkit.getPlayer(entry.getKey());
            String name = p != null ? p.getName() : "?";
            lines.add(layout.format("oitc.entry", "name", name, "kills", String.valueOf(entry.getValue())));
            listed.add(entry.getKey());
        }
        EventManager em = plugin.getEventManager();
        if (em == null) return;
        for (UUID id : em.getPlayers()) {
            if (listed.contains(id)) continue;
            if (lines.size() >= MINIGAME_CONTENT_LINES) return;
            Player p = Bukkit.getPlayer(id);
            String name = p != null ? p.getName() : "?";
            lines.add(layout.format("oitc.entry", "name", name, "kills", "0"));
        }
    }

    private void addRelicScoreboardLeaderboard(List<String> lines, Player viewer, RelicEvent relic) {
        lines.add(layout.format("relic.header"));
        lines.add(layout.format("relic.target", "target", String.valueOf(relic.getTargetSeconds())));
        lines.add(layout.format("relic.time", "time", RelicEvent.formatTimeDisplay(relic.getTimeRemaining())));

        Map<UUID, Integer> snapshot = relic.getHoldSnapshot();
        UUID holderId = relic.getHolderId();
        if (holderId != null) {
            Player holder = Bukkit.getPlayer(holderId);
            String name = holder != null ? holder.getName() : "?";
            int held = snapshot.containsKey(holderId) ? snapshot.get(holderId).intValue() : 0;
            lines.add(layout.format("relic.holder", "name", name, "seconds", String.valueOf(held)));
        } else {
            lines.add(layout.format("relic.holder-empty"));
        }

        List<Map.Entry<UUID, Integer>> sorted = sortDesc(snapshot);
        Set<UUID> listed = new HashSet<UUID>();
        for (Map.Entry<UUID, Integer> entry : sorted) {
            if (lines.size() >= MINIGAME_CONTENT_LINES) return;
            Player p = Bukkit.getPlayer(entry.getKey());
            String name = p != null ? p.getName() : "?";
            lines.add(layout.format("relic.entry", "name", name, "seconds", String.valueOf(entry.getValue())));
            listed.add(entry.getKey());
        }
        EventManager em = plugin.getEventManager();
        if (em == null) return;
        for (UUID id : em.getPlayers()) {
            if (listed.contains(id)) continue;
            if (lines.size() >= MINIGAME_CONTENT_LINES) return;
            Player p = Bukkit.getPlayer(id);
            String name = p != null ? p.getName() : "?";
            lines.add(layout.format("relic.entry", "name", name, "seconds", "0"));
        }
    }

    private void addHungerGamesScoreboardLeaderboard(List<String> lines, Player viewer, HungerGamesEvent hg) {
        lines.add(layout.format("hungergames.header"));
        lines.add(layout.format("hungergames.alive", "alive", String.valueOf(hg.getAliveCount())));
        lines.add(layout.format("hungergames.border", "border", String.valueOf(hg.getBorderRadius())));
        if (hg.isGrace() && !hg.isPadLocked()) {
            lines.add(layout.format("hungergames.grace"));
        } else if (!hg.isPadLocked()) {
            lines.add(layout.format("hungergames.time", "time", HungerGamesEvent.formatTimeDisplay(hg.getTimeRemaining())));
        }
        if (hg.isDeathmatch()) {
            lines.add(layout.format("hungergames.deathmatch"));
        } else if (hg.isFeastLive()) {
            lines.add(layout.format("hungergames.feast"));
        }
        int refill = hg.getRefillSeconds();
        if (refill > 0 && !hg.isDeathmatch()) {
            lines.add(layout.format("hungergames.refill", "time", HungerGamesEvent.formatTimeDisplay(refill)));
        }
        addNameLines(lines, hg.getAliveNameSnapshot());
    }

    private void addLmsScoreboardLeaderboard(List<String> lines, Player viewer, LMSEvent lms) {
        lines.add(layout.format("lms.header"));
        lines.add(layout.format("lms.alive", "alive", String.valueOf(lms.getAliveCount())));
        lines.add(layout.format("lms.border", "border", String.valueOf(lms.getBorderRadius())));
        lines.add(layout.format("lms.time", "time", LMSEvent.formatTimeDisplay(lms.getTimeLeftSeconds())));
        addNameLines(lines, lms.getAliveNames());
    }

    private void addTdmScoreboardLeaderboard(List<String> lines, Player viewer, TDMEvent tdm) {
        lines.add(layout.format("tdm.header"));
        lines.add(layout.format("tdm.score",
                "red", String.valueOf(tdm.getTeamScore("red")),
                "blue", String.valueOf(tdm.getTeamScore("blue"))));
        lines.add(layout.format("tdm.time", "time", TDMEvent.formatTimeDisplay(tdm.getTimeRemaining())));

        String team = tdm.getTeam(viewer.getUniqueId());
        if ("red".equals(team)) {
            lines.add(layout.format("tdm.team-red"));
        } else if ("blue".equals(team)) {
            lines.add(layout.format("tdm.team-blue"));
        } else {
            lines.add(layout.format("tdm.team-spec"));
        }

        lines.add(layout.format("tdm.alive",
                "red", String.valueOf(tdm.getAliveCount("red")),
                "blue", String.valueOf(tdm.getAliveCount("blue"))));
        addColoredNameLines(lines, tdm.getAliveNames("red"), "&c");
        addColoredNameLines(lines, tdm.getAliveNames("blue"), "&9");
    }

    private boolean isInMinigameBoard(Player player) {
        EventManager em = plugin.getEventManager();
        if (em == null || em.getCurrentEvent() == null) return false;
        return em.isPlayerInEvent(player) || em.isSpectating(player);
    }

    private static final int MINIGAME_CONTENT_LINES = 12;

    /** True when a minigame lobby or match board was appended. */
    private void addMinigameSidebar(List<String> lines, Player player) {
        EventManager em = plugin.getEventManager();
        if (em == null) return;
        GameEvent event = em.getCurrentEvent();
        if (event == null) return;

        if (!em.isEventRunning()) {
            addMinigameLobbySidebar(lines, player, event);
            return;
        }

        if (event instanceof FFAEvent) {
            addFfaScoreboardLeaderboard(lines, player, (FFAEvent) event);
        } else if (event instanceof TDMEvent) {
            addTdmScoreboardLeaderboard(lines, player, (TDMEvent) event);
        } else if (event instanceof OITCEvent) {
            addOitcScoreboardLeaderboard(lines, player, (OITCEvent) event);
        } else if (event instanceof RelicEvent) {
            addRelicScoreboardLeaderboard(lines, player, (RelicEvent) event);
        } else if (event instanceof HungerGamesEvent) {
            addHungerGamesScoreboardLeaderboard(lines, player, (HungerGamesEvent) event);
        } else if (event instanceof LMSEvent) {
            addLmsScoreboardLeaderboard(lines, player, (LMSEvent) event);
        } else if (event instanceof SumoEvent) {
            addSumoScoreboardLeaderboard(lines, player, (SumoEvent) event);
        } else if (event instanceof SpleefEvent) {
            addSpleefScoreboardLeaderboard(lines, player, (SpleefEvent) event);
        } else if (event instanceof BlockPartyEvent) {
            addBlockPartyScoreboardLeaderboard(lines, player, (BlockPartyEvent) event);
        } else if (event instanceof RedRoverEvent) {
            addRedRoverScoreboardLeaderboard(lines, player, (RedRoverEvent) event);
        } else {
            addMinigameLobbySidebar(lines, player, event);
        }
    }

    private void addMinigameLobbySidebar(List<String> lines, Player viewer, GameEvent event) {
        EventManager em = plugin.getEventManager();
        lines.add(minigameHeader(event));
        gg.theapex.core.managers.QueueManager queue = plugin.getQueueManager();
        if (queue != null && queue.isCounting()) {
            lines.add(layout.format("minigame.starting", "time", String.valueOf(queue.getCountdownSeconds())));
        } else {
            lines.add(layout.format("minigame.waiting"));
        }
        int joined = em.getPlayers().size();
        int max = event.getMaxPlayers();
        lines.add(layout.format("minigame.players",
                "joined", String.valueOf(joined),
                "max", String.valueOf(max)));
        String map = event.getMapName();
        if (map != null && !map.isEmpty()) {
            lines.add(layout.format("minigame.map", "map", map));
        }
        addNameLines(lines, namesFromUuids(em.getPlayers()));
    }

    private String minigameHeader(GameEvent event) {
        if (event instanceof FFAEvent) return layout.format("ffa.header");
        if (event instanceof TDMEvent) return layout.format("tdm.header");
        if (event instanceof OITCEvent) return layout.format("oitc.header");
        if (event instanceof RelicEvent) return layout.format("relic.header");
        if (event instanceof HungerGamesEvent) return layout.format("hungergames.header");
        if (event instanceof LMSEvent) return layout.format("lms.header");
        if (event instanceof SumoEvent) return layout.format("sumo.header");
        if (event instanceof SpleefEvent) return layout.format("spleef.header");
        if (event instanceof BlockPartyEvent) return layout.format("blockparty.header");
        if (event instanceof RedRoverEvent) return layout.format("redrover.header");
        String name = event.getName();
        return name == null ? "&6&lEVENT" : "&6&l" + name;
    }

    private void addFfaScoreboardLeaderboard(List<String> lines, Player viewer, FFAEvent ffa) {
        lines.add(layout.format("ffa.header"));
        lines.add(layout.format("ffa.alive", "alive", String.valueOf(ffa.getAliveCount())));
        lines.add(layout.format("ffa.time", "time", TDMEvent.formatTimeDisplay(ffa.getTimeRemaining())));
        addNameLines(lines, ffa.getAliveNames());
    }

    private void addSumoScoreboardLeaderboard(List<String> lines, Player viewer, SumoEvent sumo) {
        lines.add(layout.format("sumo.header"));
        String p1 = sumo.getFighterName(1);
        String p2 = sumo.getFighterName(2);
        if (p1 != null && p2 != null) {
            lines.add(layout.format("sumo.vs", "p1", p1, "p2", p2));
            if (sumo.isCountingDown()) {
                lines.add(layout.format("sumo.ready"));
            } else if (sumo.isFightActive()) {
                lines.add(layout.format("sumo.fight"));
            } else {
                lines.add(layout.format("sumo.next"));
            }
        } else {
            lines.add(layout.format("sumo.next"));
        }
        lines.add(layout.format("sumo.queue", "queue", String.valueOf(sumo.getQueueSize())));
        addNameLines(lines, sumo.getQueueNames());
    }

    private void addSpleefScoreboardLeaderboard(List<String> lines, Player viewer, SpleefEvent spleef) {
        lines.add(layout.format("spleef.header"));
        lines.add(layout.format("spleef.alive", "alive", String.valueOf(spleef.getAliveCount())));
        if (spleef.isGracePeriod()) {
            lines.add(layout.format("spleef.grace"));
        } else {
            lines.add(layout.format("spleef.go"));
        }
        addNameLines(lines, spleef.getAliveNames());
    }

    private void addBlockPartyScoreboardLeaderboard(List<String> lines, Player viewer, BlockPartyEvent bp) {
        lines.add(layout.format("blockparty.header"));
        if (bp.isGracePeriod()) {
            lines.add(layout.format("blockparty.grace"));
        } else {
            lines.add(layout.format("blockparty.round", "round", String.valueOf(bp.getRound())));
            ChatColor cc = bp.getTargetChatColor();
            String colorAmp = cc != null ? "&" + cc.getChar() : "&f";
            lines.add(layout.format("blockparty.color",
                    "color", colorAmp + bp.getTargetColorName()));
            lines.add(layout.format("blockparty.time",
                    "time", String.valueOf(bp.getRoundSecondsLeft())));
        }
        lines.add(layout.format("blockparty.alive", "alive", String.valueOf(bp.getAliveCount())));
        addNameLines(lines, bp.getAliveNames());
    }

    private void addRedRoverScoreboardLeaderboard(List<String> lines, Player viewer, RedRoverEvent rr) {
        lines.add(layout.format("redrover.header"));
        if (rr.getPhase() == RedRoverEvent.RRPhase.DRAFT) {
            lines.add(layout.format("redrover.draft"));
            String picking = rr.isRedPicksTurn() ? "&cRED" : "&9BLUE";
            lines.add(layout.format("redrover.picking", "team", picking));
            lines.add(layout.format("redrover.left",
                    "left", String.valueOf(rr.getDraftPool().size())));
            lines.add(layout.format("redrover.pick-time",
                    "time", String.valueOf(rr.getDraftSecondsLeft())));
            addNameLines(lines, rr.getDraftNames());
            return;
        }
        lines.add(layout.format("redrover.score",
                "red", String.valueOf(rr.getTeamKills("red")),
                "blue", String.valueOf(rr.getTeamKills("blue"))));
        lines.add(layout.format("redrover.alive",
                "red", String.valueOf(rr.getAliveOnTeam("red")),
                "blue", String.valueOf(rr.getAliveOnTeam("blue"))));
        lines.add(layout.format("redrover.time",
                "time", TDMEvent.formatTimeDisplay(rr.getFightTimeLeft())));
        String team = rr.getTeamKey(viewer.getUniqueId());
        if ("red".equals(team)) {
            lines.add(layout.format("redrover.team-red"));
        } else if ("blue".equals(team)) {
            lines.add(layout.format("redrover.team-blue"));
        } else {
            lines.add(layout.format("redrover.team-spec"));
        }
        addColoredNameLines(lines, rr.getAliveNames("red"), "&c");
        addColoredNameLines(lines, rr.getAliveNames("blue"), "&9");
    }

    private void addNameLines(List<String> lines, List<String> names) {
        if (names == null) return;
        for (int i = 0; i < names.size(); i++) {
            if (lines.size() >= MINIGAME_CONTENT_LINES) return;
            String name = names.get(i);
            if (name == null) name = "?";
            lines.add(layout.format("minigame.entry", "name", name));
        }
    }

    private void addColoredNameLines(List<String> lines, List<String> names, String color) {
        if (names == null) return;
        for (int i = 0; i < names.size(); i++) {
            if (lines.size() >= MINIGAME_CONTENT_LINES) return;
            String name = names.get(i);
            if (name == null) name = "?";
            lines.add(layout.format("minigame.entry", "name", color + name));
        }
    }

    private List<String> namesFromUuids(Collection<UUID> ids) {
        List<String> names = new ArrayList<String>();
        if (ids == null) return names;
        for (UUID id : ids) {
            Player p = Bukkit.getPlayer(id);
            names.add(p != null ? p.getName() : "?");
        }
        return names;
    }

    private List<Map.Entry<UUID, Integer>> sortDesc(Map<UUID, Integer> snapshot) {
        List<Map.Entry<UUID, Integer>> sorted = new ArrayList<Map.Entry<UUID, Integer>>(snapshot.entrySet());
        sorted.sort(new Comparator<Map.Entry<UUID, Integer>>() {
            @Override
            public int compare(Map.Entry<UUID, Integer> a, Map.Entry<UUID, Integer> b) {
                return Integer.compare(b.getValue(), a.getValue());
            }
        });
        return sorted;
    }
}
