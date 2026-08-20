package gg.theapex.core.clans;

public enum ClanRole {
    /** Legacy join rank — treated as MEMBER everywhere. */
    RECRUIT(0),
    MEMBER(1),
    CAPTAIN(2),
    LEADER(3);

    private final int weight;

    ClanRole(int weight) {
        this.weight = weight;
    }

    public int getWeight() {
        return weight;
    }

    public boolean canKick(ClanRole other) {
        return this.weight > other.weight;
    }

    public boolean isAtLeast(ClanRole role) {
        return this.weight >= role.weight;
    }
}
