package gg.theapex.core.data;

/**
 * One stretch on a clan roster. {@code leftAt == 0} means they are still on it.
 * Used to attribute a cheat jail to the last real team after leave/kick.
 */
public final class ClanStint {

    private String clanId;
    private long joinedAt;
    private long leftAt;

    public ClanStint() {
    }

    public ClanStint(String clanId, long joinedAt, long leftAt) {
        this.clanId = clanId;
        this.joinedAt = joinedAt;
        this.leftAt = leftAt;
    }

    public String getClanId() {
        return clanId;
    }

    public void setClanId(String clanId) {
        this.clanId = clanId;
    }

    public long getJoinedAt() {
        return joinedAt;
    }

    public void setJoinedAt(long joinedAt) {
        this.joinedAt = joinedAt;
    }

    public long getLeftAt() {
        return leftAt;
    }

    public void setLeftAt(long leftAt) {
        this.leftAt = leftAt;
    }

    public boolean isOpen() {
        return leftAt <= 0L;
    }

    public long tenureMs(long now) {
        long end = isOpen() ? now : leftAt;
        if (joinedAt <= 0L) return end;
        return Math.max(0L, end - joinedAt);
    }
}
