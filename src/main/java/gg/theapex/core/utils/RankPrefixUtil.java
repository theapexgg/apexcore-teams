package gg.theapex.core.utils;

import org.bukkit.ChatColor;

/**
 * Legacy color helpers for rank name color (not bracket prefixes).
 */
public final class RankPrefixUtil {

    private RankPrefixUtil() {}

    /**
     * Keeps {@code &a} / {@code §a} plus following format codes ({@code &l}).
     * Returns null when there is no color.
     */
    public static String normalizeAmpersandColor(String colorCode) {
        if (colorCode == null) return null;
        String c = colorCode.trim();
        if (c.isEmpty()) return null;

        StringBuilder out = new StringBuilder();
        for (int i = 0; i < c.length(); i++) {
            char ch = c.charAt(i);
            if ((ch == '&' || ch == ChatColor.COLOR_CHAR) && i + 1 < c.length()) {
                char code = Character.toLowerCase(c.charAt(++i));
                if ("0123456789abcdef".indexOf(code) >= 0) {
                    out.setLength(0);
                    out.append('&').append(code);
                } else if ("klmno".indexOf(code) >= 0 && out.length() > 0) {
                    out.append('&').append(code);
                } else if (code == 'r') {
                    out.setLength(0);
                }
            }
        }
        return out.length() == 0 ? null : out.toString();
    }

    /** Trailing color/format on a prefix, as {@code &} codes. {@code &7} if none. */
    public static String lastAmpersandColors(String prefix) {
        if (prefix == null || prefix.isEmpty()) return "&7";
        String translated = ChatColor.translateAlternateColorCodes('&', prefix);
        String last = ChatColor.getLastColors(translated);
        if (last == null || last.isEmpty()) return "&7";
        return last.replace(ChatColor.COLOR_CHAR, '&');
    }

    /**
     * Dark red / red are Owner / Admin tab colors. Donors must not use them
     * as an IGN color once rank labels are gone.
     */
    public static boolean isStaffLockedNameColor(String ampersandColor) {
        String n = normalizeAmpersandColor(ampersandColor);
        if (n == null) return false;
        for (int i = 0; i < n.length() - 1; i++) {
            if (n.charAt(i) != '&') continue;
            char code = n.charAt(i + 1);
            if ("0123456789abcdef".indexOf(code) >= 0) {
                return code == '4' || code == 'c';
            }
        }
        return false;
    }
}
