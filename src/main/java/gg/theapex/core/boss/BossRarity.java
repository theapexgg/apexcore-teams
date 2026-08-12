package gg.theapex.core.boss;

/**
 * Boss rarities. Team TP/Token payouts scale by {@link #teamMultiplier}.
 */
public enum BossRarity {

    STANDARD("standard", "&a", 1.0),
    ELITE("elite", "&5", 1.5),
    APEX("apex", "&6", 2.0);

    public final String configKey;
    public final String colorTag;
    public final double teamMultiplier;

    BossRarity(String configKey, String colorTag, double teamMultiplier) {
        this.configKey = configKey;
        this.colorTag = colorTag;
        this.teamMultiplier = teamMultiplier;
    }

    public static BossRarity fromKey(String key) {
        if (key == null) return STANDARD;
        for (BossRarity r : values()) {
            if (r.configKey.equalsIgnoreCase(key) || r.name().equalsIgnoreCase(key)) {
                return r;
            }
        }
        return STANDARD;
    }

    public BossRarity next() {
        BossRarity[] all = values();
        return all[(ordinal() + 1) % all.length];
    }
}
