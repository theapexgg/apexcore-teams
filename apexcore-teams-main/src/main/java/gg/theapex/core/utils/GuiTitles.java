package gg.theapex.core.utils;

/**
 * Inventory title helpers for 1.8 (max 32 chars including color codes).
 * Action-led style: {@code &6&lACTION &8» &fvalue}
 */
public final class GuiTitles {

    public static final int MAX_LENGTH = 32;

    private GuiTitles() {}

    /** Colored action-only title, truncated to {@link #MAX_LENGTH}. */
    public static String action(String action) {
        String label = action == null ? "" : action.trim();
        return truncate(ChatUtil.color("&6&l" + label));
    }

    /**
     * Colored {@code ACTION » value} title. Truncates the value so the full
     * string stays within {@link #MAX_LENGTH}.
     */
    public static String action(String action, String value) {
        String label = action == null ? "" : action.trim();
        String v = value == null ? "" : value.trim();
        String prefix = ChatUtil.color("&6&l" + label + " &8» &f");
        int remaining = MAX_LENGTH - prefix.length();
        if (remaining <= 0) {
            return truncate(ChatUtil.color("&6&l" + label));
        }
        if (v.length() > remaining) {
            if (remaining == 1) {
                v = v.substring(0, 1);
            } else {
                v = v.substring(0, remaining - 1) + "…";
            }
        }
        return prefix + v;
    }

    public static String truncate(String coloredTitle) {
        if (coloredTitle == null) return "";
        if (coloredTitle.length() <= MAX_LENGTH) return coloredTitle;
        return coloredTitle.substring(0, MAX_LENGTH);
    }
}
