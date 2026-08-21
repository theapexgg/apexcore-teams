package gg.theapex.core.utils;

import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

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

    /**
     * Centered event typography (minigame / KoTH / Target style):
     * <pre>
     *              HEADER
     *           body line one
     *           body line two
     * </pre>
     * Optional hover on every line (rewards, details). Null/empty body lines are skipped.
     */
    public static void centeredStack(String header, String... bodyLines) {
        centeredStackInteractive(header, null, null, bodyLines);
    }

    /** Same as {@link #centeredStack} with a shared hover tooltip on every line. */
    public static void centeredStackHover(String header, String hoverAmpersand, String... bodyLines) {
        centeredStackInteractive(header, hoverAmpersand, null, bodyLines);
    }

    /**
     * Centered stack with optional hover + click on every line
     * (e.g. minigame join button).
     */
    public static void centeredStackInteractive(String header, String hoverAmpersand,
                                                ClickEvent click, String... bodyLines) {
        HoverEvent hover = null;
        if (hoverAmpersand != null && !hoverAmpersand.isEmpty()) {
            hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(ChatUtil.color(hoverAmpersand)).create());
        }

        TextComponent headerLine = centeredChatLine(header);
        applyInteraction(headerLine, click, hover);

        TextComponent[] bodyComponents = null;
        if (bodyLines != null && bodyLines.length > 0) {
            int count = 0;
            for (String line : bodyLines) {
                if (line != null && !line.isEmpty()) count++;
            }
            bodyComponents = new TextComponent[count];
            int i = 0;
            for (String line : bodyLines) {
                if (line == null || line.isEmpty()) continue;
                TextComponent c = centeredChatLine(line);
                applyInteraction(c, click, hover);
                bodyComponents[i++] = c;
            }
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage("");
            p.spigot().sendMessage(headerLine);
            if (bodyComponents != null) {
                for (TextComponent c : bodyComponents) {
                    p.spigot().sendMessage(c);
                }
            }
            p.sendMessage("");
        }

        Bukkit.getConsoleSender().sendMessage(headerLine.toLegacyText());
        if (bodyComponents != null) {
            for (TextComponent c : bodyComponents) {
                Bukkit.getConsoleSender().sendMessage(c.toLegacyText());
            }
        }
    }

    private static TextComponent centeredChatLine(String ampersandLegacy) {
        TextComponent line = new TextComponent("");
        for (BaseComponent part : TextComponent.fromLegacyText(ChatUtil.center(ChatUtil.color(ampersandLegacy)))) {
            line.addExtra(part);
        }
        return line;
    }

    private static void applyInteraction(TextComponent line, ClickEvent click, HoverEvent hover) {
        if (click != null) line.setClickEvent(click);
        if (hover != null) line.setHoverEvent(hover);
        if (line.getExtra() == null) return;
        for (BaseComponent extra : line.getExtra()) {
            if (click != null) extra.setClickEvent(click);
            if (hover != null) extra.setHoverEvent(hover);
        }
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
