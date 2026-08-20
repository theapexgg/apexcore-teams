package gg.theapex.core.clans;

/**
 * Kinds of weekly Team Challenge objectives.
 *
 * <p>Kill-derived types must only advance when {@code KillListener}'s existing
 * {@code countKill} gate passes — no extra per-kill DB lookups.
 */
public enum TeamChallengeType {

    /** Eligible team kills (anti-farm gated). */
    TEAM_KILLS,

    /** Distinct victims killed (uniqueness is structural). */
    UNIQUE_OPPONENTS,

    /** Distinct roster members who each scored ≥1 eligible kill. */
    UNIQUE_CONTRIBUTORS,

    /** Peak concurrent online members during the week (eligible floor still applies). */
    MEMBERS_ONLINE,

    /** Team fish catches (any rarity). Progress not wired yet — see KillMoneyBoosterManager remaining list. */
    FISH_CATCHES,

    /** Rare or better fish landed as a team. Progress not wired yet. */
    RARE_FISH;

    public static TeamChallengeType fromString(String raw) {
        if (raw == null) return null;
        try {
            return valueOf(raw.trim().toUpperCase().replace('-', '_'));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
