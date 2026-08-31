package gg.theapex.core.boss;

import org.bukkit.Location;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One configurable boss module loaded from {@code boss.bosses.<id>}.
 */
public class BossDefinition {

    private final String id;
    private String displayName;
    private String plainName;
    private BossRarity rarity;
    private EntityType entityType;
    /** 1.8 has no EntityType.WITHER_SKELETON — stored as SKELETON + this flag. */
    private boolean witherSkeleton;
    private double health;
    private double zoneRadius;
    private int timeoutSeconds;
    private int announceWarningSeconds;
    private boolean enabled;
    private int kothCooldownMinutes;
    private final List<String> schedule = new ArrayList<String>();
    private final List<Location> spawns = new ArrayList<Location>();
    /** Where players land via /boss tp or the hub teleport tile. */
    private final List<Location> playerSpawns = new ArrayList<Location>();
    private int spawnRotationIndex;

    // Ability toggles
    private boolean abilitySlam;
    private boolean abilityRage;
    private boolean abilityGuards;
    private boolean abilityShield;
    private boolean abilityLightning;
    private boolean abilityPull;
    private boolean abilityPhases;
    private boolean abilityEnrage;
    private boolean abilityHazard;

    /** Optional per-module reward overrides; empty = use global tables. */
    private boolean useGlobalRewards = true;
    private final Map<String, Integer> teamPointsOverride = new LinkedHashMap<String, Integer>();
    private final Map<String, Integer> teamTokensOverride = new LinkedHashMap<String, Integer>();

    public BossDefinition(String id) {
        this.id = id == null ? "unnamed" : id.toLowerCase().replace(' ', '-');
        this.displayName = "&a&lBoss";
        this.plainName = "Boss";
        this.rarity = BossRarity.STANDARD;
        this.entityType = EntityType.IRON_GOLEM;
        this.witherSkeleton = false;
        this.health = 12000.0;
        this.zoneRadius = 45.0;
        this.timeoutSeconds = 1500;
        this.announceWarningSeconds = 0;
        this.enabled = true;
        this.kothCooldownMinutes = 0;
        this.abilitySlam = true;
        this.abilityRage = false;
        this.abilityGuards = false;
        this.abilityShield = false;
        this.abilityLightning = false;
        this.abilityPull = false;
        this.abilityPhases = true;
        this.abilityEnrage = false;
        this.abilityHazard = false;
    }

    public String getId() { return id; }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName != null ? displayName : "&a&lBoss"; }

    public String getPlainName() { return plainName; }
    public void setPlainName(String plainName) { this.plainName = plainName != null ? plainName : "Boss"; }

    public BossRarity getRarity() { return rarity; }
    public void setRarity(BossRarity rarity) { this.rarity = rarity != null ? rarity : BossRarity.STANDARD; }

    public EntityType getEntityType() { return entityType; }
    public void setEntityType(EntityType entityType) {
        this.entityType = entityType != null ? entityType : EntityType.IRON_GOLEM;
    }

    public boolean isWitherSkeleton() { return witherSkeleton; }
    public void setWitherSkeleton(boolean witherSkeleton) { this.witherSkeleton = witherSkeleton; }

    public double getHealth() { return health; }
    public void setHealth(double health) { this.health = Math.max(100.0, health); }

    public double getZoneRadius() { return zoneRadius; }
    public void setZoneRadius(double zoneRadius) { this.zoneRadius = Math.max(5.0, zoneRadius); }

    public int getTimeoutSeconds() { return timeoutSeconds; }
    public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = Math.max(60, timeoutSeconds); }

    public int getAnnounceWarningSeconds() { return announceWarningSeconds; }
    public void setAnnounceWarningSeconds(int announceWarningSeconds) {
        this.announceWarningSeconds = Math.max(0, announceWarningSeconds);
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public int getKothCooldownMinutes() { return kothCooldownMinutes; }
    public void setKothCooldownMinutes(int kothCooldownMinutes) {
        this.kothCooldownMinutes = Math.max(0, kothCooldownMinutes);
    }

    public List<String> getSchedule() { return schedule; }
    public List<Location> getSpawns() { return spawns; }
    public List<Location> getPlayerSpawns() { return playerSpawns; }

    public int getSpawnRotationIndex() { return spawnRotationIndex; }
    public void setSpawnRotationIndex(int spawnRotationIndex) {
        this.spawnRotationIndex = Math.max(0, spawnRotationIndex);
    }

    public Location nextSpawn() {
        if (spawns.isEmpty()) return null;
        int idx = spawnRotationIndex % spawns.size();
        Location loc = spawns.get(idx);
        spawnRotationIndex = (idx + 1) % spawns.size();
        return loc != null ? loc.clone() : null;
    }

    public Location peekSpawn() {
        if (spawns.isEmpty()) return null;
        int idx = spawnRotationIndex % spawns.size();
        Location loc = spawns.get(idx);
        return loc != null ? loc.clone() : null;
    }

    /** Random player TP pad, or null if none set. */
    public Location randomPlayerSpawn() {
        if (playerSpawns.isEmpty()) return null;
        Location loc = playerSpawns.get(
                java.util.concurrent.ThreadLocalRandom.current().nextInt(playerSpawns.size()));
        return loc != null ? loc.clone() : null;
    }

    public boolean isAbilitySlam() { return abilitySlam; }
    public void setAbilitySlam(boolean abilitySlam) { this.abilitySlam = abilitySlam; }
    public boolean isAbilityRage() { return abilityRage; }
    public void setAbilityRage(boolean abilityRage) { this.abilityRage = abilityRage; }
    public boolean isAbilityGuards() { return abilityGuards; }
    public void setAbilityGuards(boolean abilityGuards) { this.abilityGuards = abilityGuards; }
    public boolean isAbilityShield() { return abilityShield; }
    public void setAbilityShield(boolean abilityShield) { this.abilityShield = abilityShield; }
    public boolean isAbilityLightning() { return abilityLightning; }
    public void setAbilityLightning(boolean abilityLightning) { this.abilityLightning = abilityLightning; }
    public boolean isAbilityPull() { return abilityPull; }
    public void setAbilityPull(boolean abilityPull) { this.abilityPull = abilityPull; }
    public boolean isAbilityPhases() { return abilityPhases; }
    public void setAbilityPhases(boolean abilityPhases) { this.abilityPhases = abilityPhases; }
    public boolean isAbilityEnrage() { return abilityEnrage; }
    public void setAbilityEnrage(boolean abilityEnrage) { this.abilityEnrage = abilityEnrage; }
    public boolean isAbilityHazard() { return abilityHazard; }
    public void setAbilityHazard(boolean abilityHazard) { this.abilityHazard = abilityHazard; }

    public boolean isUseGlobalRewards() { return useGlobalRewards; }
    public void setUseGlobalRewards(boolean useGlobalRewards) { this.useGlobalRewards = useGlobalRewards; }

    public Map<String, Integer> getTeamPointsOverride() { return teamPointsOverride; }
    public Map<String, Integer> getTeamTokensOverride() { return teamTokensOverride; }

    public String coloredName() {
        return rarity.colorTag + "&l" + plainName;
    }
}
