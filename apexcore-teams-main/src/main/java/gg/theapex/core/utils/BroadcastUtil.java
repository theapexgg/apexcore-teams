package gg.theapex.core.utils;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;

/**
 * Minimal, reusable broadcast templates for KitPvP server events.
 *
 * Format convention (1.8-safe — ASCII strikethrough rails, no Unicode box drawing):
 *   (blank)
 *   §8§m------------------------------------------------------
 *   (centered bold title line)
 *   (centered subtitle/body lines — muted gray)
 *   §8§m------------------------------------------------------
 *   (blank)
 *
 * All public methods handle ChatColor translation internally — callers may pass
 * raw & codes or pre-translated strings.
 */
public final class BroadcastUtil {

    /** Pixel width target for {@link ChatUtil#center(String)} — keep divider length in the same ballpark. */
    private static final int DIV_DASH_COUNT = 54;

    private static final String DIV = buildAsciiStrikethroughDivider();

    private static String buildAsciiStrikethroughDivider() {
        StringBuilder sb = new StringBuilder(DIV_DASH_COUNT + 4);
        sb.append(ChatColor.DARK_GRAY).append(ChatColor.STRIKETHROUGH);
        for (int i = 0; i < DIV_DASH_COUNT; i++) {
            sb.append('-');
        }
        return sb.toString();
    }

    private BroadcastUtil() {}

    // ── Core framed broadcast ─────────────────────────────────────────────────

    /**
     * Send a framed event message to all online players.
     *
     * @param titleLine  Bold colored title — e.g. "&c&lTHE JUGGERNAUT"
     * @param bodyLines  0-N additional detail lines shown below the title
     */
    public static void frame(String titleLine, String... bodyLines) {
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(DIV);
        Bukkit.broadcastMessage(ChatUtil.center(ChatUtil.color(titleLine)));
        for (String line : bodyLines) {
            if (line != null && !line.isEmpty()) {
                Bukkit.broadcastMessage(ChatUtil.center(ChatUtil.color(line)));
            }
        }
        Bukkit.broadcastMessage(DIV);
        Bukkit.broadcastMessage("");
    }

    /**
     * Centered multi-line broadcast with blank spacing only — no divider rails.
     */
    public static void spaced(String titleLine, String... bodyLines) {
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatUtil.center(ChatUtil.color(titleLine)));
        for (String line : bodyLines) {
            if (line != null && !line.isEmpty()) {
                Bukkit.broadcastMessage(ChatUtil.center(ChatUtil.color(line)));
            }
        }
        Bukkit.broadcastMessage("");
    }

    // ── Named-event convenience wrappers ─────────────────────────────────────

    /**
     * Single-line follow-up message (no dividers) — use for inline status updates.
     * Matches core chat branding ({@code &6&lAPEX &8»}).
     */
    public static void inline(String message) {
        inlineChannel("APEX", message);
    }

    /** Single-line broadcast on a named channel, e.g. {@code CRATES »}. */
    public static void inlineChannel(String channel, String message) {
        Bukkit.broadcastMessage(ChatUtil.channel(channel) + ChatUtil.color(message));
    }
}
