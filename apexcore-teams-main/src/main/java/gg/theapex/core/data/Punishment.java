package gg.theapex.core.data;

import java.util.UUID;

public class Punishment {

    public enum Type { BAN, MUTE, BLACKLIST, KICK, WARN }

    private final UUID   id;
    private final Type   type;
    private final UUID   targetID;
    private final String targetName;
    private final String issuer;
    private final String reason;
    private final long   addedAt;
    private long         expiry;
    /** Sentence length at issue time (ms). Unchanged when labor/credits reduce expiry. */
    private long         originalDurationMs = -1L;
    private boolean      active;
    private String       removedBy;
    private String       removeReason;

    // If true, this punishment counts toward ladder escalation.
    // Set to false only when revoked early by staff (false ban / error).
    private boolean countsTowardLadder = true;

    public Punishment(UUID id, Type type, UUID targetID, String targetName,
                      String issuer, String reason, long addedAt, long expiry, boolean active) {
        this.id         = id;
        this.type       = type;
        this.targetID   = targetID;
        this.targetName = targetName;
        this.issuer     = issuer;
        this.reason     = reason;
        this.addedAt    = addedAt;
        this.expiry     = expiry;
        this.active     = active;
    }

    public UUID   getId()            { return id; }
    public Type   getType()          { return type; }
    public UUID   getTargetID()      { return targetID; }
    public String getTargetName()    { return targetName; }
    public String getIssuer()        { return issuer; }
    public String getStaffName()     { return issuer; }
    public String getReason()        { return reason; }
    public long   getAddedAt()       { return addedAt; }
    public long   getCreated()       { return addedAt; }
    public long   getExpiry()        { return expiry; }
    public void   setExpiry(long v)  { this.expiry = v; }
    public long   getOriginalDurationMs() { return originalDurationMs; }
    public void   setOriginalDurationMs(long v) { this.originalDurationMs = v; }
    public boolean isActive()        { return active; }
    public void   setActive(boolean v) { this.active = v; }
    public String getRemovedBy()     { return removedBy; }
    public void   setRemovedBy(String v) { this.removedBy = v; }
    public String getRemovedReason() { return removeReason; }
    public void   setRemoveReason(String v) { this.removeReason = v; }
    public boolean isPermanent()     { return expiry == -1L; }
    public boolean isCountsTowardLadder()          { return countsTowardLadder; }
    public void   setCountsTowardLadder(boolean v) { this.countsTowardLadder = v; }
}
