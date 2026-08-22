package gg.theapex.core.utils;

import org.bukkit.ChatColor;

/**
 * Recolors the text inside LuckPerms-style rank brackets without touching
 * bracket colors or writing LP meta. Example: {@code &8[&6&lAPEX&8]} + {@code &c}
 * → {@code &8[&c&lAPEX&8]}.
 */
public final class RankPrefixUtil {

    private RankPrefixUtil() {}

    /**
     * @param prefix     Vault/LP prefix (may already be section-translated)
     * @param colorCode  legacy code like {@code &c}, or null/empty for no change
     */
    public static String recolorInner(String prefix, String colorCode) {
        if (prefix == null || prefix.isEmpty()) return prefix == null ? "" : prefix;
        if (colorCode == null || colorCode.isEmpty()) return prefix;

        String normalized = normalizeColorCode(colorCode);
        if (normalized == null) return prefix;

        char open = '[';
        char close = ']';
        int openIdx = indexOfBracket(prefix, open);
        if (openIdx < 0) return prefix;
        int closeIdx = indexOfBracket(prefix, close, openIdx + 1);
        if (closeIdx < 0) return prefix;

        String before = prefix.substring(0, openIdx + 1);
        String inner = prefix.substring(openIdx + 1, closeIdx);
        String after = prefix.substring(closeIdx);

        String formats = keepFormatCodes(inner);
        String stripped = stripColorCodes(inner);
        return before + normalized + formats + stripped + after;
    }

    private static String normalizeColorCode(String colorCode) {
        String c = colorCode.trim();
        if (c.length() >= 2 && (c.charAt(0) == '&' || c.charAt(0) == ChatColor.COLOR_CHAR)) {
            char code = Character.toLowerCase(c.charAt(1));
            if ("0123456789abcdef".indexOf(code) >= 0) {
                return String.valueOf(ChatColor.COLOR_CHAR) + code;
            }
        }
        return null;
    }

    private static int indexOfBracket(String s, char bracket) {
        return indexOfBracket(s, bracket, 0);
    }

    private static int indexOfBracket(String s, char bracket, int from) {
        for (int i = from; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == ChatColor.COLOR_CHAR || ch == '&') {
                i++;
                continue;
            }
            if (ch == bracket) return i;
        }
        return -1;
    }

    /** Keeps only format codes (&l, &n, &o, &k, &m) from the inner segment. */
    private static String keepFormatCodes(String inner) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < inner.length(); i++) {
            char ch = inner.charAt(i);
            if ((ch == ChatColor.COLOR_CHAR || ch == '&') && i + 1 < inner.length()) {
                char code = Character.toLowerCase(inner.charAt(++i));
                if ("klmno".indexOf(code) >= 0) {
                    sb.append(ChatColor.COLOR_CHAR).append(code);
                }
            }
        }
        return sb.toString();
    }

    private static String stripColorCodes(String inner) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < inner.length(); i++) {
            char ch = inner.charAt(i);
            if ((ch == ChatColor.COLOR_CHAR || ch == '&') && i + 1 < inner.length()) {
                i++;
                continue;
            }
            sb.append(ch);
        }
        return sb.toString();
    }
}
