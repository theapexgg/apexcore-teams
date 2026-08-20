package gg.theapex.core.quests;

/**
 * Reward multiplier for completing all daily competitive quests (Easy + Normal + Hard)
 * on consecutive calendar days. Applies to coins and battle-pass XP only — never combat stats,
 * team points, or bonus items.
 * <p>
 * Curve: strong early ramp (days 1–4), moderate (5–7), slow crawl (8+), hard cap {@value #CAP}.
 * Clan points and bonus items are never boosted.
 */
public final class QuestStreakMultiplier {

    public static final double CAP = 1.5;

    private QuestStreakMultiplier() {}

    /**
     * @param streakDays consecutive days the player finished every daily (after last rollover), 0 = none
     */
    public static double multiplierForStreak(int streakDays) {
        if (streakDays <= 0) return 1.0;
        switch (streakDays) {
            case 1: return 1.15;
            case 2: return 1.25;
            case 3: return 1.32;
            case 4: return 1.38;
            case 5: return 1.42;
            case 6: return 1.45;
            case 7: return 1.48;
            default:
                int blocksAfter7 = (streakDays - 8) / 2 + 1;
                double m = 1.48 + 0.01 * blocksAfter7;
                return Math.min(CAP, m);
        }
    }

    /** Multiplier that will apply tomorrow if the player completes all dailies today. */
    public static double multiplierIfCompleteAllToday(int currentStreakDays) {
        return multiplierForStreak(currentStreakDays + 1);
    }
}
