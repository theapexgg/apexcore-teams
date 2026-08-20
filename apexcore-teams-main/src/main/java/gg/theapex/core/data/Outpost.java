package gg.theapex.core.data;

import org.bukkit.Location;

import java.util.*;

public class Outpost {

    private final String id;
    private final String displayName;

    private String regionName;
    private Location centerEffectLocation;

    private UUID controllerClanId;
    private UUID cappingClanId;
    private int capTimer;
    private final int maxCapTime;
    private boolean hidden = false;

    /** -1 = use global {@code outposts.lock-duration-ms}; else post-capture lock length in ms for this site. */
    private long lockDurationMsOverride = -1L;

    private PostCaptureLockMode postCaptureLockMode = PostCaptureLockMode.NORMAL;
    /** -1 = use global {@code outposts.reward-lock-skip-within-ms} for {@link PostCaptureLockMode#REWARD_AWARE}. */
    private long lockSkipRewardWithinMs = -1L;

    // Configurable reward/buff system
    private final Map<OutpostRewardType, RewardConfig> rewards = new HashMap<>();
    private final Map<OutpostBuffType, BuffConfig> buffs = new HashMap<>();

    public Outpost(String id, String displayName, int maxCapTime) {
        this.id = id;
        this.displayName = displayName;
        this.maxCapTime = maxCapTime;
        this.capTimer = 0;
        this.controllerClanId = null;
    }

    // =========================================================================
    // REWARD SYSTEM
    // =========================================================================

    public void addReward(OutpostRewardType type, RewardConfig config) {
        rewards.put(type, config);
    }

    public void removeReward(OutpostRewardType type) {
        rewards.remove(type);
    }

    public Map<OutpostRewardType, RewardConfig> getRewards() {
        return new HashMap<>(rewards);
    }

    public RewardConfig getReward(OutpostRewardType type) {
        return rewards.get(type);
    }

    public boolean hasReward(OutpostRewardType type) {
        return rewards.containsKey(type);
    }

    // =========================================================================
    // BUFF SYSTEM
    // =========================================================================

    public void addBuff(OutpostBuffType type, BuffConfig config) {
        buffs.put(type, config);
    }

    public void removeBuff(OutpostBuffType type) {
        buffs.remove(type);
    }

    public Map<OutpostBuffType, BuffConfig> getBuffs() {
        return new HashMap<>(buffs);
    }

    public BuffConfig getBuff(OutpostBuffType type) {
        return buffs.get(type);
    }

    public boolean hasBuff(OutpostBuffType type) {
        return buffs.containsKey(type);
    }

    // =========================================================================
    // CAPTURE MECHANICS
    // =========================================================================

    public void resetCap() {
        this.cappingClanId = null;
        this.capTimer = 0;
    }

    public void incrementCap() {
        if (this.capTimer < this.maxCapTime) this.capTimer++;
    }

    public void decrementCap() {
        if (this.capTimer > 0) this.capTimer--;
    }

    public boolean isCaptured() { return this.capTimer >= this.maxCapTime; }
    public int getPercentage() { return maxCapTime == 0 ? 0 : (int) (((double) capTimer / maxCapTime) * 100); }

    // =========================================================================
    // GETTERS / SETTERS
    // =========================================================================

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }

    public String getRegionName() { return regionName; }
    public void setRegionName(String regionName) { this.regionName = regionName; }

    public Location getCenterEffectLocation() { return centerEffectLocation; }
    public void setCenterEffectLocation(Location loc) { this.centerEffectLocation = loc; }

    public UUID getController() { return controllerClanId; }
    public void setController(UUID id) { this.controllerClanId = id; }

    public UUID getCapper() { return cappingClanId; }
    public void setCapper(UUID id) { this.cappingClanId = id; }

    public int getCapTimer() { return capTimer; }
    public void setCapTimer(int timer) { this.capTimer = Math.max(0, Math.min(timer, maxCapTime)); }

    public int getMaxCapTime() { return maxCapTime; }

    public boolean isHidden() { return hidden; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }

    /**
     * @param ms lock duration in ms, or {@code -1} to inherit global default from config.
     */
    public void setLockDurationMsOverride(long ms) {
        this.lockDurationMsOverride = ms;
    }

    /** @return override in ms, or {@code -1} when unset (use global). */
    public long getLockDurationMsOverride() {
        return lockDurationMsOverride;
    }

    public long resolvePostCaptureLockMs(long globalDefaultMs) {
        if (lockDurationMsOverride >= 0L) {
            return lockDurationMsOverride;
        }
        return Math.max(0L, globalDefaultMs);
    }

    public PostCaptureLockMode getPostCaptureLockMode() {
        return postCaptureLockMode;
    }

    public void setPostCaptureLockMode(PostCaptureLockMode mode) {
        this.postCaptureLockMode = mode == null ? PostCaptureLockMode.NORMAL : mode;
    }

    public long getLockSkipRewardWithinMs() {
        return lockSkipRewardWithinMs;
    }

    public void setLockSkipRewardWithinMs(long ms) {
        this.lockSkipRewardWithinMs = ms;
    }

    // =========================================================================
    // INNER CLASSES
    // =========================================================================

    /**
     * Post-capture contest lock behaviour (WorldGuard cap zone still contests; lock skips tick processing).
     */
    public enum PostCaptureLockMode {
        /** Standard timed lock after capture. */
        NORMAL,
        /** No post-capture lock (site stays capturable immediately). */
        NONE,
        /** Skip lock when the next scheduled payout is sooner than the configured threshold. */
        REWARD_AWARE;

        public static PostCaptureLockMode fromConfig(String raw) {
            if (raw == null || raw.trim().isEmpty()) return NORMAL;
            switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "none":
                case "off":
                    return NONE;
                case "reward-aware":
                case "reward_aware":
                case "rewardaware":
                    return REWARD_AWARE;
                default:
                    return NORMAL;
            }
        }
    }

    public enum OutpostRewardType {
        MONEY_PERIODIC,      // Deposits money every X seconds
        CRATE_KEYS,          // Drops crate keys every X seconds
        LOOT_DROP,           // Drops random loot every X seconds
        CLAN_POINTS_DRIP,    // Drips team points every X seconds
        XP_MULTIPLIER        // Passive XP boost (not periodic, just buff)
    }

    public enum OutpostBuffType {
        DAMAGE_BOOST,        // +X% damage dealt
        DAMAGE_REDUCTION,    // -X% damage taken
        SPEED,               // Speed level (1-3)
        STRENGTH,            // Strength level (1-3)
        RESISTANCE,          // Resistance level (1-3)
        REGENERATION,        // Regeneration level (1-3)
        FIRE_RESISTANCE,     // Fire resistance
        ABSORPTION,          // Absorption hearts
        COIN_BOOST,          // +X% coins from kills
        XP_BOOST,            // +X% vanilla XP gain (OutpostBuffListener)
        POINTS_BOOST,        // +X% team points from all sources
        NO_HUNGER            // Clan members: hunger decreases cancelled
    }

    public static class RewardConfig {
        private final OutpostRewardType type;
        private final long intervalSeconds;
        private final Map<String, Object> properties;

        public RewardConfig(OutpostRewardType type, long intervalSeconds) {
            this.type = type;
            this.intervalSeconds = intervalSeconds;
            this.properties = new HashMap<>();
        }

        public OutpostRewardType getType() { return type; }
        public long getIntervalSeconds() { return intervalSeconds; }
        public long getIntervalTicks() { return intervalSeconds * 20L; }

        public void set(String key, Object value) { properties.put(key, value); }
        public Object get(String key) { return properties.get(key); }
        public int getInt(String key, int def) {
            Object v = properties.get(key);
            return v instanceof Number ? ((Number) v).intValue() : def;
        }
        public double getDouble(String key, double def) {
            Object v = properties.get(key);
            return v instanceof Number ? ((Number) v).doubleValue() : def;
        }
        public boolean getBoolean(String key, boolean def) {
            Object v = properties.get(key);
            if (v instanceof Boolean) return (Boolean) v;
            if (v instanceof String) return Boolean.parseBoolean((String) v);
            return def;
        }
        public String getString(String key, String def) {
            Object v = properties.get(key);
            return v instanceof String ? (String) v : def;
        }
        public List<String> getStringList(String key) {
            Object v = properties.get(key);
            return v instanceof List ? (List<String>) v : new ArrayList<>();
        }
    }

    public static class BuffConfig {
        private final OutpostBuffType type;
        private final Map<String, Object> properties;

        public BuffConfig(OutpostBuffType type) {
            this.type = type;
            this.properties = new HashMap<>();
        }

        public OutpostBuffType getType() { return type; }

        public void set(String key, Object value) { properties.put(key, value); }
        public Object get(String key) { return properties.get(key); }
        public int getInt(String key, int def) {
            Object v = properties.get(key);
            return v instanceof Number ? ((Number) v).intValue() : def;
        }
        public double getDouble(String key, double def) {
            Object v = properties.get(key);
            return v instanceof Number ? ((Number) v).doubleValue() : def;
        }
        public String getString(String key, String def) {
            Object v = properties.get(key);
            return v instanceof String ? (String) v : def;
        }

        public BuffConfig copy() {
            BuffConfig copy = new BuffConfig(type);
            copy.properties.putAll(properties);
            return copy;
        }

        public Set<String> getPropertyKeys() {
            return new HashSet<>(properties.keySet());
        }
    }
}
