package gg.theapex.core.tournament;

import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class TournamentMatch {
    private final TournamentTeam teamA;
    private final TournamentTeam teamB;
    private final int targetWins;
    private final String stageLabel;
    private final Map<TournamentTeam, Integer> wins = new HashMap<>();
    private final Set<UUID> eliminatedInMatch = new HashSet<>();

    private long startTime;
    private String arenaName;
    private boolean roundResolved;

    public TournamentMatch(TournamentTeam teamA, TournamentTeam teamB, boolean isBO3) {
        this(teamA, teamB, isBO3 ? 2 : 1, isBO3 ? "Best of 3" : "Single Duel");
    }

    public TournamentMatch(TournamentTeam teamA, TournamentTeam teamB, int targetWins, String stageLabel) {
        this.teamA = teamA;
        this.teamB = teamB;
        this.targetWins = Math.max(1, targetWins);
        this.stageLabel = stageLabel == null ? "Tournament Match" : stageLabel;
        this.wins.put(teamA, 0);
        this.wins.put(teamB, 0);
    }

    public void start() {
        this.startTime = System.currentTimeMillis();
        this.roundResolved = false;
        this.eliminatedInMatch.clear();
    }

    public long getStartTime() { return startTime; }

    /** Legacy name kept for existing listeners/GUIs. True for any multi-duel series. */
    public boolean isBO3() { return targetWins > 1; }

    public boolean isSeries() { return targetWins > 1; }
    public int getTargetWins() { return targetWins; }
    public String getStageLabel() { return stageLabel; }

    public String getFormatLabel() {
        if (targetWins >= 3) return "BO5";
        if (targetWins == 2) return "BO3";
        return "BO1";
    }

    public Map<TournamentTeam, Integer> getWins() { return wins; }

    public int addWin(TournamentTeam team) {
        int current = wins.getOrDefault(team, 0);
        wins.put(team, current + 1);
        return current + 1;
    }

    public String getArenaName() { return arenaName; }
    public void setArenaName(String arenaName) { this.arenaName = arenaName; }

    public TournamentTeam getTeamA() { return teamA; }
    public TournamentTeam getTeamB() { return teamB; }

    public boolean hasPlayer(Player p) {
        return teamA.contains(p) || teamB.contains(p);
    }

    public TournamentTeam getOpponent(Player p) {
        if (teamA.contains(p)) return teamB;
        if (teamB.contains(p)) return teamA;
        return null;
    }

    public TournamentTeam getTeam(Player p) {
        if (teamA.contains(p)) return teamA;
        if (teamB.contains(p)) return teamB;
        return null;
    }

    public Set<UUID> getEliminatedInMatch() { return eliminatedInMatch; }

    public void markEliminated(UUID uuid) {
        eliminatedInMatch.add(uuid);
    }

    public boolean isEliminated(UUID uuid) {
        return eliminatedInMatch.contains(uuid);
    }

    public boolean isTeamEliminated(TournamentTeam team) {
        for (UUID id : team.getMembers()) {
            if (!eliminatedInMatch.contains(id)) return false;
        }
        return true;
    }

    public void resetRoundState() {
        eliminatedInMatch.clear();
        roundResolved = false;
    }

    public boolean tryLockRound() {
        if (roundResolved) return false;
        roundResolved = true;
        return true;
    }

    public void unlockRound() {
        roundResolved = false;
    }

    public boolean isRoundResolved() { return roundResolved; }
}
