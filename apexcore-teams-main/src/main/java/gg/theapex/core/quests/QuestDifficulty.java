package gg.theapex.core.quests;

import org.bukkit.ChatColor;

/**
 * Quest difficulty levels for competitive KitPvP.
 * Higher difficulties offer better rewards but require more effort.
 * <p>
 * Weekly templates store final weekly targets in {@code QuestTemplate} — only
 * {@link #rewardMultiplier} applies to weeklies, not {@link #targetMultiplier}.
 */
public enum QuestDifficulty {

    EASY(ChatColor.GREEN + "Easy", ChatColor.GREEN, 1.0, 1.0),
    NORMAL(ChatColor.YELLOW + "Normal", ChatColor.YELLOW, 1.5, 1.5),
    HARD(ChatColor.RED + "Hard", ChatColor.RED, 2.5, 2.0),
    WEEKLY(ChatColor.LIGHT_PURPLE + "Weekly", ChatColor.LIGHT_PURPLE, 1.0, 3.0);

    private final String displayName;
    private final ChatColor color;
    private final double targetMultiplier;
    private final double rewardMultiplier;

    QuestDifficulty(String displayName, ChatColor color, double targetMultiplier, double rewardMultiplier) {
        this.displayName = displayName;
        this.color = color;
        this.targetMultiplier = targetMultiplier;
        this.rewardMultiplier = rewardMultiplier;
    }

    public String getDisplayName() {
        return displayName;
    }

    public ChatColor getColor() {
        return color;
    }

    public double getTargetMultiplier() {
        return targetMultiplier;
    }

    public double getRewardMultiplier() {
        return rewardMultiplier;
    }

    /**
     * Gets formatted display with color and icon
     */
    public String getFormatted() {
        String icon = "";
        switch (this) {
            case EASY:
                icon = "⚪";
                break;
            case NORMAL:
                icon = "⚡";
                break;
            case HARD:
                icon = "✦";
                break;
            case WEEKLY:
                icon = "★";
                break;
        }
        return color + "" + ChatColor.BOLD + icon + " " + displayName;
    }
}
