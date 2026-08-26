package gg.theapex.core.clans;

/**
 * Lightweight team accolades — awarded automatically, shown in {@code /team accolades}
 * and {@code /team info}. Primarily for later web display.
 */
public enum Accolade {

    FIRST_OUTPOST("first-outpost", "First Outpost", "Captured an outpost for the first time."),
    OUTPOST_BRANCH("outpost-branch", "Outpost Specialists", "Finished the Outpost upgrade branch."),
    TEAM_BRANCH("team-branch", "Team Builders", "Finished the Team upgrade branch."),
    YIELD_BRANCH("yield-branch", "Hold Masters", "Finished the Yield upgrade branch."),
    FULL_TREE("full-tree", "Fully Upgraded", "Purchased every node in the Team Upgrade tree."),
    CHALLENGE_CLAIMER("challenge-claimer", "Challenge Claimer", "Claimed a weekly Team Challenge."),
    TOKEN_SPENDER("token-spender", "Token Spender", "Spent Team Tokens on an upgrade."),
    BOSS_TROPHY("boss-trophy", "Boss Trophy", "A teammate took #1 damage on a world boss.");

    private final String id;
    private final String displayName;
    private final String description;

    Accolade(String id, String displayName, String description) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getDescription() { return description; }

    public static Accolade fromId(String id) {
        if (id == null) return null;
        for (Accolade a : values()) {
            if (a.id.equalsIgnoreCase(id) || a.name().equalsIgnoreCase(id)) {
                return a;
            }
        }
        return null;
    }
}
