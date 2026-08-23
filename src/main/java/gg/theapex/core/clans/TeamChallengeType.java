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

    /** Team fish catches (any rarity). Fed from {@code FishingManager.handleCatch}. */
    FISH_CATCHES,

    /** Rare or better fish landed as a team. Fed from {@code FishingManager.handleCatch}. */
    RARE_FISH,

    /** Clan placed #1 in a KoTH / Citadel / Conquest. */
    KOTH_WINS,

    /** Clan placed #1 in a Hardpoint. */
    HARDPOINT_WINS,

    /** Clan captured an outpost. */
    OUTPOST_CAPTURES;

    public static TeamChallengeType fromString(String raw) {
        if (raw == null) return null;
        try {
            return valueOf(raw.trim().toUpperCase().replace('-', '_'));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
