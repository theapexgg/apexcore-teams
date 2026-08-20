package gg.theapex.core.discordlink;

import java.util.UUID;

/**
 * One pending or completed Discord ↔ Minecraft link, keyed by short code and Discord user id.
 */
public final class DiscordLinkSession {

    private final String discordId;
    private final String code;
    private final long expiresAtMs;

    private volatile String status; // "pending" | "confirmed"
    private volatile String minecraftUuid;
    private volatile String ign;

    public DiscordLinkSession(String discordId, String code, long expiresAtMs) {
        this.discordId = discordId;
        this.code = code;
        this.expiresAtMs = expiresAtMs;
        this.status = "pending";
    }

    public String getDiscordId() {
        return discordId;
    }

    public String getCode() {
        return code;
    }

    public long getExpiresAtMs() {
        return expiresAtMs;
    }

    public boolean isExpired() {
        return System.currentTimeMillis() > expiresAtMs;
    }

    public String getStatus() {
        return status;
    }

    public String getMinecraftUuid() {
        return minecraftUuid;
    }

    public String getIgn() {
        return ign;
    }

    public void markConfirmed(UUID uuid, String ign) {
        this.status = "confirmed";
        this.minecraftUuid = uuid.toString();
        this.ign = ign;
    }
}
