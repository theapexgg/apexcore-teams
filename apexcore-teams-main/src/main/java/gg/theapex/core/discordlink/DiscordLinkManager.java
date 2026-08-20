package gg.theapex.core.discordlink;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.entity.Player;

import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory store for Discord bot ↔ in-game verification codes.
 * Matches the HTTP contract expected by apex-discordbot {@code services/linkApi.js}.
 */
public final class DiscordLinkManager {

    private static final String CHARSET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 8;

    private final ApexCore plugin;
    private final SecureRandom random = new SecureRandom();

    /** code (uppercase) → session */
    private final Map<String, DiscordLinkSession> byCode = new ConcurrentHashMap<>();
    /** discord snowflake → session */
    private final Map<String, DiscordLinkSession> byDiscordId = new ConcurrentHashMap<>();

    public DiscordLinkManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void shutdown() {
        byCode.clear();
        byDiscordId.clear();
    }

    /**
     * Creates a new pending link for the Discord user. Any previous pending link for the same
     * Discord id is superseded (old code removed).
     *
     * @return [code, expiresAtMs]
     */
    public String[] createLink(String discordId) {
        DiscordLinkSession old = byDiscordId.remove(discordId);
        if (old != null) {
            byCode.remove(old.getCode());
        }

        int expirySec = Math.max(60, plugin.getConfig().getInt("discord-link-api.code-expiry-seconds", 600));
        long expiresAt = System.currentTimeMillis() + expirySec * 1000L;
        String code;
        do {
            code = randomCode();
        } while (byCode.containsKey(code));

        DiscordLinkSession session = new DiscordLinkSession(discordId, code, expiresAt);
        byCode.put(code, session);
        byDiscordId.put(discordId, session);
        return new String[] { code, String.valueOf(expiresAt) };
    }

    private String randomCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(CHARSET.charAt(random.nextInt(CHARSET.length())));
        }
        return sb.toString();
    }

    /**
     * GET /links?discordId=… response body, or {@code null} if no record (404).
     */
    public String jsonStatusForDiscordId(String discordId) {
        DiscordLinkSession s = byDiscordId.get(discordId);
        if (s == null) {
            return null;
        }
        if ("pending".equals(s.getStatus()) && s.isExpired()) {
            removeSession(s);
            return null;
        }
        if ("pending".equals(s.getStatus())) {
            return "{\"status\":\"pending\"}";
        }
        // confirmed — never expires for GET until admin clears (optional future)
        return "{\"status\":\"confirmed\",\"minecraftUuid\":\"" + escapeJson(s.getMinecraftUuid())
                + "\",\"ign\":\"" + escapeJson(s.getIgn()) + "\"}";
    }

    private static String escapeJson(String raw) {
        if (raw == null) return "";
        return raw.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public boolean tryConfirmPlayerCode(Player player, String codeInput) {
        if (codeInput == null || codeInput.isEmpty()) {
            return false;
        }
        String code = codeInput.trim().toUpperCase();
        DiscordLinkSession s = byCode.get(code);
        if (s == null) {
            player.sendMessage(ChatUtil.color("&c&lLINK &8» &7Unknown or expired code. Run &f/verify start &7on Discord."));
            return true;
        }
        if (s.isExpired()) {
            removeSession(s);
            player.sendMessage(ChatUtil.color("&c&lLINK &8» &7That code has expired. Request a new one on Discord."));
            return true;
        }
        if ("confirmed".equals(s.getStatus())) {
            player.sendMessage(ChatUtil.color("&c&lLINK &8» &7This code was already used."));
            return true;
        }

        s.markConfirmed(player.getUniqueId(), player.getName());
        player.sendMessage(ChatUtil.color("&a&lLINK &8» &7Discord account linked! You can close Discord — verification completes there."));
        plugin.getLogger().info("[DiscordLink] Confirmed code " + code + " for Discord " + s.getDiscordId()
                + " → " + player.getName() + " (" + player.getUniqueId() + ")");

        // Persist link status and optionally grant one-time verify reward
        if (plugin.getPlayerDataManager() != null) {
            PlayerData data = plugin.getPlayerDataManager().getData(player);
            if (data != null) {
                data.setDiscordLinked(true);
                data.setDiscordLinkedAt(System.currentTimeMillis());
                data.setDiscordId(s.getDiscordId());

                if (!data.isDiscordVerifyRewardClaimed()) {
                    grantVerifyReward(player, data);
                }

                plugin.getPlayerDataManager().saveData(player.getUniqueId());
            }
        }
        return true;
    }

    /** Remove expired pending sessions (called from async timer). */
    public void purgeExpired() {
        for (DiscordLinkSession s : new java.util.ArrayList<DiscordLinkSession>(byCode.values())) {
            if ("pending".equals(s.getStatus()) && s.isExpired()) {
                removeSession(s);
            }
        }
    }

    private void removeSession(DiscordLinkSession s) {
        byCode.remove(s.getCode());
        // Only remove discord mapping if it still points at this session
        byDiscordId.remove(s.getDiscordId(), s);
    }

    private void grantVerifyReward(Player player, PlayerData data) {
        data.setDiscordVerifyRewardClaimed(true);

        String kitId = plugin.getConfig().getString("discord-link.verify-reward.kit", "");
        if (!kitId.isEmpty() && plugin.getKitManager() != null) {
            plugin.getKitManager().claimVoucherKit(player, kitId);
        }

        int keys = plugin.getConfig().getInt("discord-link.verify-reward.keys", 1);
        String crateId = plugin.getConfig().getString("discord-link.verify-reward.crate", "vote");
        if (keys > 0 && plugin.getCrateManager() != null) {
            plugin.getCrateManager().giveKey(player, crateId, keys);
        }

        player.sendMessage(ChatUtil.color("&a&lDISCORD &8» &7Linked — reward claimed."));
    }
}
