package gg.theapex.core.clans;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * One offered weekly challenge slot on a clan.
 *
 * <p>Persisted via Gson on {@code Clan}. Collections are null-safe for documents
 * written before this field existed.
 */
public class TeamChallenge {

    private String templateId;
    private String type;
    private String displayName;
    private String description;
    private int target;
    private int progress;
    private int tokenReward;
    /** Top Team score paid on claim. Never spendable. */
    private int pointsReward;
    private boolean claimed;

    /** Victim UUIDs for {@link TeamChallengeType#UNIQUE_OPPONENTS}. */
    private Set<String> uniqueVictims = new HashSet<String>();

    /** Member UUIDs for {@link TeamChallengeType#UNIQUE_CONTRIBUTORS}. */
    private Set<String> contributors = new HashSet<String>();

    /** Members who contributed fish for {@link TeamChallengeType#FISH_CATCHES}. */
    private Set<String> fishContributors = new HashSet<String>();

    public TeamChallenge() {}

    public TeamChallenge(String templateId, TeamChallengeType type, String displayName,
                         String description, int target, int tokenReward) {
        this(templateId, type, displayName, description, target, tokenReward, 0);
    }

    public TeamChallenge(String templateId, TeamChallengeType type, String displayName,
                         String description, int target, int tokenReward, int pointsReward) {
        this.templateId = templateId;
        this.type = type.name();
        this.displayName = displayName;
        this.description = description;
        this.target = Math.max(1, target);
        this.tokenReward = Math.max(0, tokenReward);
        this.pointsReward = Math.max(0, pointsReward);
        this.progress = 0;
        this.claimed = false;
        this.uniqueVictims = new HashSet<String>();
        this.contributors = new HashSet<String>();
    }

    public void ensureCollections() {
        if (uniqueVictims == null) uniqueVictims = new HashSet<String>();
        if (contributors == null) contributors = new HashSet<String>();
        if (fishContributors == null) fishContributors = new HashSet<String>();
    }

    public TeamChallengeType getTypeEnum() {
        return TeamChallengeType.fromString(type);
    }

    public boolean isComplete() {
        return progress >= target;
    }

    public boolean canClaim() {
        return isComplete() && !claimed;
    }

    /** Adds kill progress. Returns true if progress changed. */
    public boolean addKillProgress(UUID killerMember, UUID victim) {
        ensureCollections();
        TeamChallengeType t = getTypeEnum();
        if (t == null || claimed) return false;

        switch (t) {
            case TEAM_KILLS:
                if (progress >= target) return false;
                progress++;
                return true;
            case UNIQUE_OPPONENTS:
                if (victim == null) return false;
                if (!uniqueVictims.add(victim.toString())) return false;
                progress = Math.min(target, uniqueVictims.size());
                return true;
            case UNIQUE_CONTRIBUTORS:
                if (killerMember == null) return false;
                if (!contributors.add(killerMember.toString())) return false;
                progress = Math.min(target, contributors.size());
                return true;
            default:
                return false;
        }
    }

    /** Adds fish catch progress. Returns true if progress changed. */
    public boolean addFishProgress(UUID catcher, boolean rareOrBetter) {
        ensureCollections();
        TeamChallengeType t = getTypeEnum();
        if (t == null || claimed || catcher == null) return false;

        switch (t) {
            case FISH_CATCHES:
                if (progress >= target) return false;
                progress++;
                return true;
            case RARE_FISH:
                if (!rareOrBetter || progress >= target) return false;
                progress++;
                return true;
            default:
                return false;
        }
    }

    /** Adds fishing progress (any catch; {@code rareOrBetter} gates RARE_FISH). Returns true if progress changed. */
    public boolean addFishProgress(boolean rareOrBetter) {
        ensureCollections();
        TeamChallengeType t = getTypeEnum();
        if (t == null || claimed || progress >= target) return false;
        if (t == TeamChallengeType.FISH_CATCHES) {
            progress++;
            return true;
        }
        if (t == TeamChallengeType.RARE_FISH && rareOrBetter) {
            progress++;
            return true;
        }
        return false;
    }

    /**
     * Adds one toward a clan-level event challenge ({@link TeamChallengeType#KOTH_WINS},
     * {@link TeamChallengeType#HARDPOINT_WINS}, {@link TeamChallengeType#OUTPOST_CAPTURES}).
     */
    public boolean addEventProgress(TeamChallengeType expected) {
        TeamChallengeType t = getTypeEnum();
        if (t != expected || claimed || progress >= target) return false;
        progress++;
        return true;
    }

    /** Updates peak concurrent online. Returns true if progress changed. */
    public boolean updateOnlinePeak(int onlineEligible) {
        TeamChallengeType t = getTypeEnum();
        if (t != TeamChallengeType.MEMBERS_ONLINE || claimed) return false;
        if (onlineEligible <= progress) return false;
        progress = Math.min(target, onlineEligible);
        return true;
    }

    public String getTemplateId() { return templateId; }
    public String getType() { return type; }
    public String getDisplayName() { return displayName != null ? displayName : "Challenge"; }
    public String getDescription() { return description != null ? description : ""; }
    public int getTarget() { return target; }
    public int getProgress() { return progress; }
    public int getTokenReward() { return tokenReward; }
    public int getPointsReward() { return pointsReward; }
    public boolean isClaimed() { return claimed; }
    public void setClaimed(boolean claimed) { this.claimed = claimed; }

    public String progressLabel() {
        return progress + "/" + target;
    }

    public String typeLabel() {
        TeamChallengeType t = getTypeEnum();
        if (t == null) return "Challenge";
        switch (t) {
            case KOTH_WINS: return "KoTH wins";
            case HARDPOINT_WINS: return "Hardpoint wins";
            case OUTPOST_CAPTURES: return "Outpost captures";
            default:
                String pretty = t.name().replace('_', ' ').toLowerCase(Locale.ENGLISH);
                return Character.toUpperCase(pretty.charAt(0)) + pretty.substring(1);
        }
    }
}
