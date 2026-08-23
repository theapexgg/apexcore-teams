package gg.theapex.core.utils;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * APEX KitPvP typography — one source of truth for chat, broadcasts, and action bars.
 *
 * <p>Separator rules (1.8-safe ASCII):
 * <ul>
 *   <li>{@link #SEP_CHANNEL} {@code »} — immediately after a channel tag ({@code &6&lKOTH &8»})</li>
 *   <li>{@link #SEP_META} {@code ·} — inline label/value pairs in chat and announces</li>
 *   <li>{@link #SEP_BAR} {@code |} — action-bar segment divider only (never in chat body)</li>
 * </ul>
 *
 * <p>Hierarchy: channel tag (bold gold) → title/emphasis → body ({@code &7}) → values ({@code &f}).
 */
public final class ApexTypography {

    /** After channel name: {@code &6&lTAG &8» &7}. */
    public static final String SEP_CHANNEL = "&8» ";

    /** Inline metadata: {@code &7Time &8· &f5:00}. */
    public static final String SEP_META = "&8· ";

    /** Action-bar segments only. */
    public static final String SEP_BAR = "&8| ";

    public static final String MUTED   = "&7";
    public static final String VALUE   = "&f";
    public static final String ACCENT  = "&6";
    public static final String SUCCESS = "&a";
    public static final String DANGER  = "&c";
    public static final String WARN    = "&e";
    public static final String INFO    = "&b";

    private static final DecimalFormat MONEY = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US));

    private ApexTypography() {}

    /** Bold gold channel tag + chevron + gray body reset. */
    public static String channel(String name) {
        if (name == null || name.trim().isEmpty()) {
            return ChatUtil.color("&6&lAPEX " + SEP_CHANNEL + MUTED);
        }
        String tag = name.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        return ChatUtil.color("&6&l" + tag + " " + SEP_CHANNEL + MUTED);
    }

    /** Single chat line on a named channel. */
    public static String channelLine(String channel, String bodyAmpersand) {
        return channel(channel) + ChatUtil.color(bodyAmpersand);
    }

    /** {@code &7label &8· &fvalue} — preferred for compact chat. */
    public static String meta(String label, String valueAmpersand) {
        return ChatUtil.color(MUTED + label + SEP_META + VALUE + valueAmpersand);
    }

    /** {@code &7label &8» &fvalue} — use when the value is the focus. */
    public static String label(String label, String valueAmpersand) {
        return ChatUtil.color(MUTED + label + " " + SEP_CHANNEL.trim() + " " + VALUE + valueAmpersand);
    }

    public static String money(double amount) {
        return SUCCESS + "$" + MONEY.format(amount);
    }

    public static String moneyPlain(double amount) {
        return "$" + MONEY.format(amount);
    }

    public static String teamPoints(int points) {
        return ACCENT + points + " TP";
    }

    public static String tokens(int amount) {
        return INFO + amount + (amount == 1 ? " Token" : " Tokens");
    }

    /**
     * Action-bar fragment: {@code &6&lCHANNEL &8| seg1 &8| seg2}.
     * Segments are raw {@code &} strings; channel is uppercased.
     */
    public static String actionBar(String channel, String... segments) {
        StringBuilder sb = new StringBuilder();
        sb.append(ChatUtil.color("&6&l" + channel.toUpperCase(Locale.ROOT) + " " + SEP_BAR.trim()));
        if (segments != null) {
            for (int i = 0; i < segments.length; i++) {
                if (segments[i] == null || segments[i].isEmpty()) continue;
                if (i > 0) sb.append(ChatUtil.color(" " + SEP_BAR));
                sb.append(ChatUtil.color(segments[i]));
            }
        }
        return sb.toString();
    }

    /** Joins action-bar segments with the bar separator. */
    public static String joinBar(String... segments) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (String seg : segments) {
            if (seg == null || seg.isEmpty()) continue;
            if (!first) sb.append(ChatUtil.color(" " + SEP_BAR));
            sb.append(ChatUtil.color(seg));
            first = false;
        }
        return sb.toString();
    }
}
