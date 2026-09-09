package gg.theapex.core.data;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.CrateCosmeticType;
import gg.theapex.core.managers.CrateManager;
import gg.theapex.core.managers.EconomyManager;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

public class PlayerData {

    private final UUID uuid;
    private String name;

    // ── Combat ──────────────────────────────────────────────────────────────
    private int kills           = 0;
    private int deaths          = 0;
    private int assists         = 0;
    private int currentStreak   = 0;
    private int bestStreak      = 0;
    private int targetKills     = 0;
    private int targetSurvivals = 0;

    // ── Profile XP (permanent, never resets) ──
    private int profileXp = 0;
    private long firstJoinAt = 0L;
    private long lastJoinAt = 0L;
    private long lastSeenAt = 0L;
    /**
     * Progression curve:
     * - Levels 1-100: easy (early + mid brackets should match in config)
     * - Levels 100+: long-term prestige grind; grows every N levels + per-century bonus
     */
    private static volatile int xpPerLevelEarly = 600; // levels 1-50
    private static volatile int xpPerLevelMid = 600;   // levels 50-100
    private static volatile int xpPerLevelLate = 12000; // levels 100+
    private static volatile int xpPerLevelLateGrowthEvery = 10;
    private static volatile int xpPerLevelLateGrowthAmount = 2000;
    private static volatile int xpPerLevelCenturyBonus = 5000;
    private static volatile int prestigeMaxSteps = 3;
    private static volatile double prestigeHeartsPerStep = 0.5D;
    private static volatile double prestigeDamagePercentPerStep = 0.5D;

    /** Legacy setter (kept for compatibility): uses one value for all brackets. */
    public static void setXpPerLevel(int perLevel) {
        int safe = Math.max(100, perLevel);
        configureProgressionCurve(safe, safe, safe, 50, 0, 0);
    }

    /** Legacy getter (kept for compatibility): returns early bracket value. */
    public static int getXpPerLevel() {
        return xpPerLevelEarly;
    }

    public static void configureProgressionCurve(int early, int mid, int late, int lateGrowthEvery, int lateGrowthAmount) {
        configureProgressionCurve(early, mid, late, lateGrowthEvery, lateGrowthAmount, 0);
    }

    public static void configureProgressionCurve(int early, int mid, int late, int lateGrowthEvery,
                                                 int lateGrowthAmount, int centuryBonus) {
        xpPerLevelEarly = Math.max(100, early);
        xpPerLevelMid = Math.max(xpPerLevelEarly, mid);
        xpPerLevelLate = Math.max(xpPerLevelMid, late);
        xpPerLevelLateGrowthEvery = Math.max(1, lateGrowthEvery);
        xpPerLevelLateGrowthAmount = Math.max(0, lateGrowthAmount);
        xpPerLevelCenturyBonus = Math.max(0, centuryBonus);
    }

    public static void configurePrestigeBonuses(int maxSteps, double heartsPerStep, double damagePercentPerStep) {
        prestigeMaxSteps = Math.max(0, maxSteps);
        prestigeHeartsPerStep = Math.max(0.0D, heartsPerStep);
        prestigeDamagePercentPerStep = Math.max(0.0D, damagePercentPerStep);
    }

    private static int getXpRequiredForCurrentLevel(int currentLevel) {
        if (currentLevel < 50) return xpPerLevelEarly;
        if (currentLevel < 100) return xpPerLevelMid;
        int growthSteps = (currentLevel - 100) / xpPerLevelLateGrowthEvery;
        int centurySteps = Math.max(0, (currentLevel - 100) / 100);
        return xpPerLevelLate
                + (growthSteps * xpPerLevelLateGrowthAmount)
                + (centurySteps * xpPerLevelCenturyBonus);
    }

    private static int addLateCurveXp(int levelStart, int transitions) {
        int total = 0;
        int level = Math.max(100, levelStart);
        for (int i = 0; i < transitions; i++) {
            total += getXpRequiredForCurrentLevel(level);
            level++;
        }
        return total;
    }

    private static LevelProgress resolveLevelProgress(int totalXp) {
        int xp = Math.max(0, totalXp);
        int earlyBand = 49 * xpPerLevelEarly; // levels 1->50
        int midBand = 50 * xpPerLevelMid;     // levels 50->100

        if (xp < earlyBand) {
            int level = 1 + (xp / xpPerLevelEarly);
            int into = xp % xpPerLevelEarly;
            return new LevelProgress(level, into, xpPerLevelEarly);
        }

        xp -= earlyBand;
        if (xp < midBand) {
            int level = 50 + (xp / xpPerLevelMid);
            int into = xp % xpPerLevelMid;
            return new LevelProgress(level, into, xpPerLevelMid);
        }

        xp -= midBand;
        int level = 100;
        while (true) {
            int req = getXpRequiredForCurrentLevel(level);
            if (xp < req) {
                return new LevelProgress(level, xp, req);
            }
            xp -= req;
            level++;
        }
    }

    /**
     * Total profile XP needed to be exactly at the start of {@code targetLevel}.
     * Example: level 1 => 0 XP, level 2 => XP needed for level 1->2.
     */
    public static int getTotalXpForLevel(int targetLevel) {
        int level = Math.max(1, targetLevel);
        int transitions = level - 1;
        if (transitions <= 0) return 0;

        int earlyCount = Math.min(transitions, 49);
        int total = earlyCount * xpPerLevelEarly;
        transitions -= earlyCount;

        int midCount = Math.min(transitions, 50);
        total += midCount * xpPerLevelMid;
        transitions -= midCount;

        if (transitions > 0) {
            total += addLateCurveXp(100, transitions);
        }
        return total;
    }

    // ── Duels / CoinFlip ────────────────────────────────────────────────────
    private int    cfWins    = 0;
    private int    cfLosses  = 0;
    private double cfProfit  = 0;
    private int    duelWins  = 0;
    private int    duelLosses = 0;

    // ── Flags / location ────────────────────────────────────────────────────
    private boolean  apexPlus           = false;
    private boolean  hasPlayed          = false;
    private boolean  onboardingComplete = false;
    private int      joinNumber         = 0;
    private Location lastLocation;

    // ── Inventory serialization ─────────────────────────────────────────────
    private String inventoryData;
    private String armorData;
    private String enderChestData;

    // ── Vault ────────────────────────────────────────────────────────────────
    private Map<Integer, String> vaultContents   = new HashMap<>();
    private Map<Integer, String> vaultHashes     = new HashMap<>();
    private Map<Integer, Long>   vaultLastAccess = new HashMap<>();

    // ── Discord link ─────────────────────────────────────────────────────────
    private boolean discordLinked             = false;
    private long    discordLinkedAt           = 0;
    private boolean discordVerifyRewardClaimed = false;
    private String  discordId                 = null;

    // ── Tags ─────────────────────────────────────────────────────────────────
    private boolean claimedNameMC    = false;
    private int     lifetimeVotes    = 0;
    private boolean voteWarriorGiftClaimed = false;
    private List<Long> parkourClaimTimes = new ArrayList<>();

    private Set<String> ownedTags = new HashSet<>();
    private String      activeTag;

    // ── Junk filter ──────────────────────────────────────────────────────────
    private boolean     filterEnabled = true;
    private Set<String> junkFilter    = new HashSet<>();

    // ── Playtime & daily streak ──────────────────────────────────────────────
    private int         playtimeSeconds        = 0;
    private Set<String> claimedPlaytimeRewards = new HashSet<>();
    private int         dailyStreak            = 0;
    private long        lastDailyClaim         = 0;

    // ── Jail ─────────────────────────────────────────────────────────────────
    private boolean     jailed            = false;
    private int         jailCredits       = 0;
    private boolean     jailTaskFinished  = false;
    private Set<String> jailFlags         = new HashSet<>();
    private String      jailInventoryBackup;
    private String      jailArmorBackup;

    /** Recent clan roster stretches (newest last). Cap in {@link #recordClanJoin}. */
    private List<ClanStint> clanStints = new ArrayList<ClanStint>();
    /** Clan ids this player cannot rejoin this season after a cheat jail. */
    private Set<String> cheatRejoinLockClanIds = new LinkedHashSet<String>();
    private String lastCheatBanClanId;
    private boolean lastCheatBanIssuedStrike;

    // ── Staff mode backup (crash-safe inventory restore) ─────────────────────
    // Written when a staff member enters staff mode, cleared on disable/restore.
    // If populated on login, JoinListener will restore and wipe.
    private String      staffInventoryBackup;
    private String      staffArmorBackup;
    private boolean     staffModePersisted = false;

    // ── Bounty ───────────────────────────────────────────────────────────────
    private double bounty               = 0;
    private int    bountiesClaimedCount = 0;
    private double totalBountyEarned    = 0;

    // ── Battle Pass / one-time reward tracking ───────────────────────────────
    private Set<Integer> claimedFreeRewards    = new HashSet<>();
    private Set<Integer> claimedPremiumRewards = new HashSet<>();
    private Set<String>  claimedReclaimMaps    = new HashSet<>();
    /** map-id → pack id last claimed on that map (rank-up can reclaim a higher pack). */
    private Map<String, String> claimedReclaimPacks = new HashMap<String, String>();

    // ── Virtual crate keys (DB-backed anti-dupe balances) ────────────────────
    private Map<String, Integer> virtualCrateKeys = new HashMap<>();

    // ── Kit cooldowns (local copy — manager map is source of truth) ──────────
    private Map<String, Long> kitCooldowns = new HashMap<>();

    // ── Daily quests (legacy team missions only; competitive quests use competitiveDailyMs + Mongo list) ──
    private List<Object> dailyQuests   = new ArrayList<>();
    private long         lastQuestReset = 0;
    /** Epoch ms when this player's competitive daily quests were last rolled. */
    private long         competitiveDailyMs = 0;

    /** Consecutive days all dailies (Easy+Normal+Hard) were finished before reset. */
    private int          questDailyStreak = 0;
    /** One streak-save charge per ISO week — consumes on a missed day to preserve {@link #questDailyStreak}. */
    private boolean      questStreakFreezeAvailable = true;
    /** ISO week key ({@code year * 100 + week}) when a freeze charge was last granted. */
    private int          questStreakFreezeWeekKey = 0;

    // ── Vault economy balance ($) — persisted via balance field on Mongo player doc ──
    // volatile: written by economy ops (which may run off the main thread via ApexEconomy)
    // and read by the periodic async autosave task — needs cross-thread visibility.
    private volatile double balance = 0D;

    // ── Apex Coins (AC) — staff-managed real-money balance ──────────────────
    private int    apexCoins      = 0;
    private List<AwardedBalanceEntry> awardedBalances = new CopyOnWriteArrayList<>();

    /** Tebex Plugin API gift cards bound to this player (store credit codes). */
    private List<TebexGiftCard> tebexGiftCards = new CopyOnWriteArrayList<>();

    // ── AFK pool claim tracking ──────────────────────────────────────────────
    private String afkPoolRewardDay   = "";   // YYYY-MM-DD of last claim day
    private int    afkPoolRewardsToday = 0;   // claims made today (stats / display)
    /** Virtual crate keys granted from AFK Pool today (crateId -> count). */
    private final Map<String, Integer> afkPoolKeysToday = new LinkedHashMap<String, Integer>();

    // ── Crate cosmetic (permission-driven, 15s cache) ────────────────────────
    private long              ccCooldown    = -1L;
    private CrateCosmeticType crateCosmetic = null;

    // ─────────────────────────────────────────────────────────────────────────
    // Constructors
    // ─────────────────────────────────────────────────────────────────────────

    public PlayerData(UUID uuid) {
        this.uuid = uuid;
        this.name = "Unknown";
    }

    public PlayerData(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Null-safety init (call after Mongo deserialization)
    // ─────────────────────────────────────────────────────────────────────────

    public void initCollections() {
        if (vaultContents          == null) vaultContents          = new HashMap<>();
        if (vaultHashes            == null) vaultHashes            = new HashMap<>();
        if (vaultLastAccess        == null) vaultLastAccess        = new HashMap<>();
        if (ownedTags              == null) ownedTags              = new HashSet<>();
        if (junkFilter             == null) junkFilter             = new HashSet<>();
        if (claimedPlaytimeRewards == null) claimedPlaytimeRewards = new HashSet<>();
        if (jailFlags              == null) jailFlags              = new HashSet<>();
        if (claimedFreeRewards     == null) claimedFreeRewards     = new HashSet<>();
        if (claimedPremiumRewards  == null) claimedPremiumRewards  = new HashSet<>();
        if (claimedReclaimMaps     == null) claimedReclaimMaps     = new HashSet<>();
        if (claimedReclaimPacks    == null) claimedReclaimPacks    = new HashMap<String, String>();
        if (virtualCrateKeys      == null) virtualCrateKeys      = new HashMap<>();
        if (kitCooldowns           == null) kitCooldowns           = new HashMap<>();
        if (dailyQuests            == null) dailyQuests            = new ArrayList<>();
        if (awardedBalances        == null) awardedBalances        = new CopyOnWriteArrayList<>();
        if (tebexGiftCards         == null) tebexGiftCards         = new CopyOnWriteArrayList<>();
        if (parkourClaimTimes      == null) parkourClaimTimes      = new ArrayList<>();
        if (clanStints             == null) clanStints             = new ArrayList<ClanStint>();
        if (cheatRejoinLockClanIds == null) cheatRejoinLockClanIds = new LinkedHashSet<String>();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Identity
    // ─────────────────────────────────────────────────────────────────────────

    public UUID   getUuid() { return uuid; }
    public String getName() { return name; }
    public void   setName(String name) { this.name = name; }

    // ─────────────────────────────────────────────────────────────────────────
    // Combat stats
    // ─────────────────────────────────────────────────────────────────────────

    public int  getKills()  { return kills; }
    public void setKills(int kills) { this.kills = kills; }
    public void addKill() {
        kills++;
        currentStreak++;
        if (currentStreak > bestStreak) bestStreak = currentStreak;
    }

    public int  getDeaths() { return deaths; }
    public void setDeaths(int d) { this.deaths = d; }

    public int  getAssists() { return assists; }
    public void setAssists(int a) { this.assists = Math.max(0, a); }
    public void addAssist() { assists++; }
    public void addDeath() {
        deaths++;
        currentStreak = 0;
    }

    public double getKDR() {
        return deaths == 0 ? kills : (double) kills / deaths;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Profile XP & Level  (permanent — xp-per-level from config, never resets)
    //
    //  USE THIS for: scoreboard level display, tab level, profile GUIs
    //  DO NOT use this for Battle Pass tiers — use PlayerDataManager.getApexLevel()

    // mob shop ?
    // ─────────────────────────────────────────────────────────────────────────

    public long getFirstJoinAt()          { return firstJoinAt; }
    public void setFirstJoinAt(long value) { this.firstJoinAt = Math.max(0L, value); }
    public long getLastJoinAt()            { return lastJoinAt; }
    public void setLastJoinAt(long value)   { this.lastJoinAt = Math.max(0L, value); }
    public long getLastSeenAt()            { return lastSeenAt; }
    public void setLastSeenAt(long value)   { this.lastSeenAt = Math.max(0L, value); }

    public int  getProfileXp()           { return profileXp; }
    public void setProfileXp(int xp)     { this.profileXp = Math.max(0, xp); }
    public void addProfileXp(int amount) { this.profileXp += Math.max(0, amount); }

    /** Level derived from profileXp. Always consistent — never stored separately. */
    public int getProfileLevel() {
        return resolveLevelProgress(profileXp).level;
    }

    /**
     * Prestige steps are derived from profile level (no extra persistence).
     * 100 => 1 step, 200 => 2 steps, etc.
     */
    public int getPrestigeSteps() {
        return getProfileLevel() / 100;
    }

    /** Prestige steps that count toward capped HP / damage bonuses. */
    public int getEffectivePrestigeSteps() {
        return Math.min(prestigeMaxSteps, getPrestigeSteps());
    }

    /**
     * +0.5% PvP damage per effective prestige step (100 profile levels each).
     * Capped at {@link #prestigeMaxSteps} steps (default 1.5% at level 300+).
     */
    public double getPrestigeDamageBonus() {
        return getEffectivePrestigeSteps() * prestigeDamagePercentPerStep;
    }

    /**
     * +0.5 hearts max health per effective prestige step.
     * Capped at {@link #prestigeMaxSteps} steps (default 1.5 hearts at level 300+).
     */
    public double getPrestigeHealthBonusHearts() {
        return getEffectivePrestigeSteps() * prestigeHeartsPerStep;
    }

    /** XP accumulated within the current level (0–999). */
    public int getXpIntoCurrentLevel() {
        return resolveLevelProgress(profileXp).xpIntoLevel;
    }

    /** XP required to reach the next level on the current progression bracket. */
    public int getXpForNextLevel() {
        return resolveLevelProgress(profileXp).xpForNextLevel;
    }

    /**
     * 10-segment progress bar.
     * Green (§a|) = filled segments, Gray (§7|) = empty segments.
     * Example at 73%: §a|§a|§a|§a|§a|§a|§a|§7|§7|§7|
     */
    public String getProgressBar() {
        int filled = (int) ((getXpIntoCurrentLevel() / (double) getXpForNextLevel()) * 10);
        // Each segment = 3 chars (color + pipe), 10 segments = 30 chars max
        StringBuilder sb = new StringBuilder(30);
        for (int i = 0; i < filled; i++)      sb.append("§a|");
        for (int i = filled; i < 10; i++)     sb.append("§7|");
        return sb.toString();
    }

    /** e.g. "73%" */
    public String getProgressPercent() {
        int pct = (int) ((getXpIntoCurrentLevel() / (double) getXpForNextLevel()) * 100);
        return pct + "%";
    }

    private static final class LevelProgress {
        private final int level;
        private final int xpIntoLevel;
        private final int xpForNextLevel;

        private LevelProgress(int level, int xpIntoLevel, int xpForNextLevel) {
            this.level = level;
            this.xpIntoLevel = xpIntoLevel;
            this.xpForNextLevel = xpForNextLevel;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Streaks & quest targets
    // ─────────────────────────────────────────────────────────────────────────

    public int  getCurrentStreak()      { return currentStreak; }
    public void setCurrentStreak(int s) { this.currentStreak = s; }
    public int  getBestStreak()         { return bestStreak; }
    public void setBestStreak(int s)    { this.bestStreak = s; }
    public int  getTargetKills()        { return targetKills; }
    public void setTargetKills(int k)   { this.targetKills = k; }
    public void addTargetKill()         { targetKills++; }
    public int  getTargetSurvivals()    { return targetSurvivals; }
    public void addTargetSurvival()     { targetSurvivals++; }

    // ─────────────────────────────────────────────────────────────────────────
    // Duels / CoinFlip
    // ─────────────────────────────────────────────────────────────────────────

    public double getDuelWinRate() {
        int total = duelWins + duelLosses;
        return total == 0 ? 0.0 : (double) duelWins / total * 100.0;
    }
    public int    getDuelWins()              { return duelWins; }
    public void   addDuelWin()               { duelWins++; }
    public int    getDuelLosses()            { return duelLosses; }
    public void   addDuelLoss()              { duelLosses++; }
    public int    getCfWins()                { return cfWins; }
    public void   addCfWin()                 { cfWins++; }
    public int    getCfLosses()              { return cfLosses; }
    public void   addCfLoss()                { cfLosses++; }
    public double getCfProfit()              { return cfProfit; }
    public void   addCfProfit(double amount) { cfProfit += amount; }

    // ─────────────────────────────────────────────────────────────────────────
    // Flags / location
    // ─────────────────────────────────────────────────────────────────────────

    public boolean  isApexPlus()                    { return apexPlus; }
    public void     setApexPlus(boolean v)          { apexPlus = v; }
    public boolean  hasPlayed()                     { return hasPlayed; }
    public void     setHasPlayed(boolean v)         { hasPlayed = v; }
    public boolean  isOnboardingComplete()          { return onboardingComplete; }
    public void     setOnboardingComplete(boolean v){ onboardingComplete = v; }
    public int      getJoinNumber()                 { return joinNumber; }
    public void     setJoinNumber(int v)            { joinNumber = Math.max(0, v); }
    public Location getLastLocation()               { return lastLocation; }
    public void     setLastLocation(Location l)     { lastLocation = l; }

    // ─────────────────────────────────────────────────────────────────────────
    // Inventory serialization
    // ─────────────────────────────────────────────────────────────────────────

    public String getInventoryData()           { return inventoryData; }
    public void   setInventoryData(String d)   { inventoryData = d; }
    public String getArmorData()               { return armorData; }
    public void   setArmorData(String d)       { armorData = d; }
    public String getEnderChestData()          { return enderChestData; }
    public void   setEnderChestData(String d)  { enderChestData = d; }

    // ─────────────────────────────────────────────────────────────────────────
    // Vault
    // ─────────────────────────────────────────────────────────────────────────

    public String getVaultContents(int id)           { return vaultContents.get(id); }
    public void   setVaultContents(int id, String c) { vaultContents.put(id, c); }
    public String getVaultHash(int id)               { return vaultHashes.get(id); }
    public void   setVaultHash(int id, String h)     { vaultHashes.put(id, h); }
    public void   setVaultLastAccess(int id, long t) { vaultLastAccess.put(id, t); }

    /** Clears all personal vault slots (contents + integrity hashes). */
    public void clearAllVaults() {
        if (vaultContents != null) vaultContents.clear();
        if (vaultHashes != null) vaultHashes.clear();
        if (vaultLastAccess != null) vaultLastAccess.clear();
    }

    /** Nulls persisted inventory, ender chest, and jail/staff backup fields. */
    public void clearAllStorageBackups() {
        inventoryData = null;
        armorData = null;
        enderChestData = null;
        jailInventoryBackup = null;
        jailArmorBackup = null;
        staffInventoryBackup = null;
        staffArmorBackup = null;
        staffModePersisted = false;
    }

    /** Resets combat, duel, coinflip, bounty, and profile progression fields for admin wipe. */
    public void resetProgressForAdminWipe() {
        kills = 0;
        deaths = 0;
        assists = 0;
        currentStreak = 0;
        bestStreak = 0;
        duelWins = 0;
        duelLosses = 0;
        cfWins = 0;
        cfLosses = 0;
        cfProfit = 0;
        bounty = 0;
        bountiesClaimedCount = 0;
        totalBountyEarned = 0;
        profileXp = 0;
        competitiveDailyMs = 0;
        questDailyStreak = 0;
        if (claimedFreeRewards != null) claimedFreeRewards.clear();
        if (claimedPremiumRewards != null) claimedPremiumRewards.clear();
    }

    public void clearAwardedBalances() {
        if (awardedBalances != null) awardedBalances.clear();
    }

    /** Returns how many vault slots have stored contents. */
    public int countNonEmptyVaults() {
        if (vaultContents == null || vaultContents.isEmpty()) return 0;
        int count = 0;
        for (String contents : vaultContents.values()) {
            if (contents != null && !contents.isEmpty()) count++;
        }
        return count;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Tags
    // ─────────────────────────────────────────────────────────────────────────

    public Set<String> getOwnedTags()         { return ownedTags; }
    public void        addOwnedTag(String t)  { ownedTags.add(t); }
    public String      getActiveTag()         { return activeTag; }
    public void        setActiveTag(String t) { activeTag = t; }

    // ─────────────────────────────────────────────────────────────────────────
    // Junk filter
    // ─────────────────────────────────────────────────────────────────────────

    public boolean     isFilterEnabled()            { return filterEnabled; }
    public void        setFilterEnabled(boolean v)  { filterEnabled = v; }
    public Set<String> getJunkFilter()              { return junkFilter; }
    public void        addJunkItem(String mat)      { junkFilter.add(mat); }
    public void        removeJunkItem(String mat)   { junkFilter.remove(mat); }
    public boolean     isJunkItem(Material mat)     { return junkFilter.contains(mat.name()); }

    // ─────────────────────────────────────────────────────────────────────────
    // Playtime & daily streak
    // ─────────────────────────────────────────────────────────────────────────

    public int         getPlaytimeSeconds()          { return playtimeSeconds; }
    public void        addPlaytime(int secs)         { playtimeSeconds += secs; }
    public Set<String> getClaimedPlaytimeRewards()   { return claimedPlaytimeRewards; }
    public boolean     hasClaimedPlaytime(String id) { return claimedPlaytimeRewards.contains(id); }
    public void        addClaimedPlaytime(String id) { claimedPlaytimeRewards.add(id); }
    public int         getDailyStreak()              { return dailyStreak; }
    public void        setDailyStreak(int s)         { dailyStreak = s; }
    public long        getLastDailyClaim()           { return lastDailyClaim; }
    public void        setLastDailyClaim(long t)     { lastDailyClaim = t; }

    // ─────────────────────────────────────────────────────────────────────────
    // Discord link
    // ─────────────────────────────────────────────────────────────────────────

    public boolean isDiscordLinked()                        { return discordLinked; }
    public void    setDiscordLinked(boolean v)              { discordLinked = v; }
    public long    getDiscordLinkedAt()                     { return discordLinkedAt; }
    public void    setDiscordLinkedAt(long t)               { discordLinkedAt = t; }
    public boolean isDiscordVerifyRewardClaimed()           { return discordVerifyRewardClaimed; }
    public void    setDiscordVerifyRewardClaimed(boolean v) { discordVerifyRewardClaimed = v; }
    public String  getDiscordId()                           { return discordId; }
    public void    setDiscordId(String id)                  { discordId = id; }

    // ─────────────────────────────────────────────────────────────────────────
    // NameMC / Parkour
    // ─────────────────────────────────────────────────────────────────────────

    public boolean hasClaimedNameMC()          { return claimedNameMC; }
    public void    setClaimedNameMC(boolean v) { claimedNameMC = v; }

    public int getLifetimeVotes() { return lifetimeVotes; }
    public void setLifetimeVotes(int v) { lifetimeVotes = Math.max(0, v); }

    public boolean hasClaimedVoteWarriorGift() { return voteWarriorGiftClaimed; }
    public void setVoteWarriorGiftClaimed(boolean v) { voteWarriorGiftClaimed = v; }

    public List<Long> getParkourClaimTimes() {
        if (parkourClaimTimes == null) parkourClaimTimes = new ArrayList<>();
        return parkourClaimTimes;
    }

    public void setParkourClaimTimes(List<Long> times) {
        parkourClaimTimes = new ArrayList<>();
        if (times == null) return;
        for (Long t : times) {
            if (t != null && t > 0L) parkourClaimTimes.add(t);
        }
    }

    public void addParkourClaim(long time) {
        if (parkourClaimTimes == null) parkourClaimTimes = new ArrayList<>();
        parkourClaimTimes.add(time);
    }

    public void pruneParkourClaims(long now, long windowMs) {
        if (parkourClaimTimes == null || parkourClaimTimes.isEmpty()) return;
        Iterator<Long> it = parkourClaimTimes.iterator();
        while (it.hasNext()) {
            Long t = it.next();
            if (t == null || now - t >= windowMs) it.remove();
        }
    }

    public long getOldestParkourClaim() {
        long oldest = Long.MAX_VALUE;
        if (parkourClaimTimes == null) return 0L;
        for (Long t : parkourClaimTimes) {
            if (t != null && t > 0L && t < oldest) oldest = t;
        }
        return oldest == Long.MAX_VALUE ? 0L : oldest;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Jail
    // ─────────────────────────────────────────────────────────────────────────

    public boolean     isJailed()                       { return jailed; }
    public void        setJailed(boolean v)             { jailed = v; }
    public int         getJailCredits()                 { return jailCredits; }
    public void        setJailCredits(int c)            { jailCredits = c; }
    public void        addJailCredit()                  { jailCredits++; }

    private static final int MAX_CLAN_STINTS = 8;

    public List<ClanStint> getClanStints() {
        if (clanStints == null) clanStints = new ArrayList<ClanStint>();
        return clanStints;
    }

    public void setClanStints(List<ClanStint> stints) {
        this.clanStints = stints != null ? stints : new ArrayList<ClanStint>();
    }

    public void recordClanJoin(String clanId, long joinedAt) {
        if (clanId == null || clanId.isEmpty()) return;
        long now = System.currentTimeMillis();
        long join = joinedAt > 0L ? joinedAt : now;
        List<ClanStint> stints = getClanStints();
        for (int i = 0; i < stints.size(); i++) {
            ClanStint s = stints.get(i);
            if (s != null && s.isOpen()) {
                s.setLeftAt(now);
            }
        }
        stints.add(new ClanStint(clanId, join, 0L));
        trimClanStints();
    }

    public void recordClanLeave(String clanId, long joinedAtFallback) {
        if (clanId == null || clanId.isEmpty()) return;
        long now = System.currentTimeMillis();
        List<ClanStint> stints = getClanStints();
        for (int i = stints.size() - 1; i >= 0; i--) {
            ClanStint s = stints.get(i);
            if (s == null || !s.isOpen()) continue;
            if (clanId.equals(s.getClanId())) {
                s.setLeftAt(now);
                return;
            }
        }
        long joined = joinedAtFallback > 0L ? joinedAtFallback : now;
        stints.add(new ClanStint(clanId, joined, now));
        trimClanStints();
    }

    public void ensureOpenClanStint(String clanId, long joinedAt) {
        if (clanId == null || clanId.isEmpty()) return;
        List<ClanStint> stints = getClanStints();
        for (int i = 0; i < stints.size(); i++) {
            ClanStint s = stints.get(i);
            if (s != null && s.isOpen() && clanId.equals(s.getClanId())) {
                return;
            }
        }
        recordClanJoin(clanId, joinedAt);
    }

    private void trimClanStints() {
        List<ClanStint> stints = getClanStints();
        while (stints.size() > MAX_CLAN_STINTS) {
            stints.remove(0);
        }
    }

    public Set<String> getCheatRejoinLockClanIds() {
        if (cheatRejoinLockClanIds == null) cheatRejoinLockClanIds = new LinkedHashSet<String>();
        return cheatRejoinLockClanIds;
    }

    public boolean isCheatRejoinLocked(String clanId) {
        return clanId != null && getCheatRejoinLockClanIds().contains(clanId);
    }

    public void addCheatRejoinLock(String clanId) {
        if (clanId == null || clanId.isEmpty()) return;
        getCheatRejoinLockClanIds().add(clanId);
    }

    public boolean removeCheatRejoinLock(String clanId) {
        if (clanId == null) return false;
        return getCheatRejoinLockClanIds().remove(clanId);
    }

    public void clearCheatRejoinLocks() {
        getCheatRejoinLockClanIds().clear();
    }

    public String getLastCheatBanClanId() { return lastCheatBanClanId; }
    public void setLastCheatBanClanId(String clanId) { this.lastCheatBanClanId = clanId; }
    public boolean isLastCheatBanIssuedStrike() { return lastCheatBanIssuedStrike; }
    public void setLastCheatBanIssuedStrike(boolean issued) { this.lastCheatBanIssuedStrike = issued; }
    public boolean     isJailTaskFinished()             { return jailTaskFinished; }
    public void        setJailTaskFinished(boolean v)   { jailTaskFinished = v; }
    public Set<String> getJailFlags()                   { return jailFlags; }
    public String      getJailInventoryBackup()         { return jailInventoryBackup; }
    public void        setJailInventoryBackup(String d) { jailInventoryBackup = d; }
    public String      getJailArmorBackup()             { return jailArmorBackup; }
    public void        setJailArmorBackup(String d)     { jailArmorBackup = d; }

    public String      getStaffInventoryBackup()         { return staffInventoryBackup; }
    public void        setStaffInventoryBackup(String d) { staffInventoryBackup = d; }
    public String      getStaffArmorBackup()             { return staffArmorBackup; }
    public void        setStaffArmorBackup(String d)     { staffArmorBackup = d; }
    public boolean     isStaffModePersisted()            { return staffModePersisted; }
    public void        setStaffModePersisted(boolean b)  { staffModePersisted = b; }

    // ─────────────────────────────────────────────────────────────────────────
    // Bounty
    // ─────────────────────────────────────────────────────────────────────────

    public double getBounty()                { return bounty; }
    public void   setBounty(double v)        { bounty = v; }
    public int    getBountiesClaimedCount()  { return bountiesClaimedCount; }
    public void   addBountyClaimedCount()    { bountiesClaimedCount++; }
    public double getTotalBountyEarned()     { return totalBountyEarned; }
    public void   addBountyEarned(double a)  { totalBountyEarned += a; }

    // ─────────────────────────────────────────────────────────────────────────
    // Battle Pass reward tracking  (manager map is source of truth)
    // ─────────────────────────────────────────────────────────────────────────

    public void         addClaimedFreeReward(int level)    { claimedFreeRewards.add(level); }
    public void         addClaimedPremiumReward(int level) { claimedPremiumRewards.add(level); }
    public Set<Integer> getClaimedFreeRewards()            { return claimedFreeRewards; }
    public Set<Integer> getClaimedPremiumRewards()         { return claimedPremiumRewards; }
    public Set<String>  getClaimedReclaimMaps()            { return claimedReclaimMaps; }
    public Map<String, String> getClaimedReclaimPacks()    { return claimedReclaimPacks; }
    public boolean      hasClaimedReclaim(String mapId) {
        if (mapId == null) return false;
        return claimedReclaimMaps.contains(mapId.trim().toLowerCase(Locale.ROOT));
    }
    public void         addClaimedReclaim(String mapId) {
        if (mapId == null) return;
        claimedReclaimMaps.add(mapId.trim().toLowerCase(Locale.ROOT));
    }
    public String getClaimedReclaimPack(String mapId) {
        if (mapId == null) return null;
        return claimedReclaimPacks.get(mapId.trim().toLowerCase(Locale.ROOT));
    }
    public void setClaimedReclaimPack(String mapId, String packId) {
        if (mapId == null || packId == null) return;
        String map = mapId.trim().toLowerCase(Locale.ROOT);
        String pack = packId.trim().toLowerCase(Locale.ROOT);
        if (map.isEmpty() || pack.isEmpty()) return;
        claimedReclaimMaps.add(map);
        claimedReclaimPacks.put(map, pack);
    }
    public void removeClaimedReclaim(String mapId) {
        if (mapId == null) return;
        String map = mapId.trim().toLowerCase(Locale.ROOT);
        claimedReclaimMaps.remove(map);
        claimedReclaimPacks.remove(map);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Virtual crate keys
    // ─────────────────────────────────────────────────────────────────────────

    public Map<String, Integer> getVirtualCrateKeys() { return virtualCrateKeys; }

    public int getVirtualCrateKeys(String crateId) {
        if (crateId == null) return 0;
        String key = crateId.trim().toLowerCase(Locale.ROOT);
        return Math.max(0, virtualCrateKeys.getOrDefault(key, 0));
    }

    public void setVirtualCrateKeys(String crateId, int amount) {
        if (crateId == null) return;
        String key = crateId.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) return;
        int safe = Math.max(0, amount);
        if (safe <= 0) virtualCrateKeys.remove(key);
        else virtualCrateKeys.put(key, safe);
    }

    public void addVirtualCrateKeys(String crateId, int amount) {
        if (amount == 0 || crateId == null) return;
        String key = crateId.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) return;
        setVirtualCrateKeys(key, getVirtualCrateKeys(key) + amount);
    }

    public boolean removeVirtualCrateKeys(String crateId, int amount) {
        if (amount <= 0) return true;
        int current = getVirtualCrateKeys(crateId);
        if (current < amount) return false;
        setVirtualCrateKeys(crateId, current - amount);
        return true;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Kit cooldowns (local copy — manager map is source of truth)
    // ─────────────────────────────────────────────────────────────────────────

    public Map<String, Long> getKitCooldowns() { return kitCooldowns; }

    // ─────────────────────────────────────────────────────────────────────────
    // Daily quests
    // ─────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public <T> List<T> getDailyQuests()        { return (List<T>) dailyQuests; }

    public void setDailyQuests(List<?> quests) {
        dailyQuests.clear();
        if (quests != null) dailyQuests.addAll(quests);
    }

    public long getLastQuestReset()       { return lastQuestReset; }
    public void setLastQuestReset(long t) { lastQuestReset = t; }

    public long getCompetitiveDailyMs()       { return competitiveDailyMs; }
    public void setCompetitiveDailyMs(long t) { this.competitiveDailyMs = t; }

    public int  getQuestDailyStreak()                  { return questDailyStreak; }
    public void setQuestDailyStreak(int v)             { this.questDailyStreak = Math.max(0, v); }
    public boolean isQuestStreakFreezeAvailable()      { return questStreakFreezeAvailable; }
    public void setQuestStreakFreezeAvailable(boolean v) { this.questStreakFreezeAvailable = v; }
    public int  getQuestStreakFreezeWeekKey()          { return questStreakFreezeWeekKey; }
    public void setQuestStreakFreezeWeekKey(int v)     { this.questStreakFreezeWeekKey = v; }

    // ─────────────────────────────────────────────────────────────────────────
    // Economy balance ($)
    // ─────────────────────────────────────────────────────────────────────────

    public double getBalance()              { return balance; }
    public void   setBalance(double amount) {
        // Reject invalid writes instead of zeroing the balance — a stray NaN/negative
        // value should never be able to wipe a player's money. ApexEconomy already
        // sanitizes/clamps amounts before they reach here; this is defense-in-depth
        // (e.g. against a tampered/corrupted Mongo document loaded on join).
        if (Double.isFinite(amount) && amount >= 0D) {
            balance = Math.min(amount, EconomyManager.MAX_SAFE_AMOUNT);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Apex Coins (AC)
    // ─────────────────────────────────────────────────────────────────────────

    public int  getApexCoins()          { return apexCoins; }
    public void setApexCoins(int v)     { apexCoins = Math.max(0, v); }
    public void addApexCoins(int v)     { apexCoins = Math.max(0, apexCoins + v); }

    public List<AwardedBalanceEntry> getAwardedBalances() { return awardedBalances; }

    public void addAwardedBalance(AwardedBalanceEntry entry) {
        if (awardedBalances == null) awardedBalances = new CopyOnWriteArrayList<>();
        awardedBalances.add(entry);
    }

    public List<TebexGiftCard> getTebexGiftCards() {
        if (tebexGiftCards == null) tebexGiftCards = new CopyOnWriteArrayList<>();
        return tebexGiftCards;
    }

    public void addTebexGiftCard(TebexGiftCard card) {
        if (tebexGiftCards == null) tebexGiftCards = new CopyOnWriteArrayList<>();
        if (card != null) tebexGiftCards.add(card);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AFK pool
    // ─────────────────────────────────────────────────────────────────────────

    public String getAfkPoolRewardDay()        { return afkPoolRewardDay; }
    public void   setAfkPoolRewardDay(String d) { afkPoolRewardDay = d; }
    public int    getAfkPoolRewardsToday()      { return afkPoolRewardsToday; }
    public void   setAfkPoolRewardsToday(int n) { afkPoolRewardsToday = n; }

    public Map<String, Integer> getAfkPoolKeysToday() {
        return afkPoolKeysToday;
    }

    public int getAfkPoolKeysToday(String crateId) {
        if (crateId == null) return 0;
        Integer value = afkPoolKeysToday.get(crateId.toLowerCase(Locale.ROOT));
        return value == null ? 0 : value;
    }

    public void setAfkPoolKeysToday(String crateId, int amount) {
        if (crateId == null) return;
        String key = crateId.toLowerCase(Locale.ROOT);
        if (amount <= 0) afkPoolKeysToday.remove(key);
        else afkPoolKeysToday.put(key, amount);
    }

    public void clearAfkPoolKeysToday() {
        afkPoolKeysToday.clear();
    }

    public void addAfkPoolKeyToday(String crateId, int amount) {
        if (crateId == null || amount <= 0) return;
        String key = crateId.toLowerCase(Locale.ROOT);
        Integer current = afkPoolKeysToday.get(key);
        afkPoolKeysToday.put(key, (current == null ? 0 : current) + amount);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Crate cosmetic (permission-driven, 15s cache)
    // ─────────────────────────────────────────────────────────────────────────

    public CrateCosmeticType getCrateCosmetic() {
        CrateManager crateManager = ApexCore.getInstance().getCrateManager();
        CrateCosmeticType defaultCosmetic = crateManager.getDefaultCosmetic();

        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) return defaultCosmetic;

        long now = System.currentTimeMillis();
        if (now >= ccCooldown) {
            ccCooldown = now + 15_000L;
            crateCosmetic = defaultCosmetic; // reset before re-checking

            for (Map.Entry<CrateCosmeticType, String> entry : crateManager.getLoadedCosmetics().entrySet()) {
                CrateCosmeticType type = entry.getKey();
                if (type == defaultCosmetic) continue;
                if (!player.hasPermission(entry.getValue())) continue;
                crateCosmetic = type;
                return crateCosmetic;
            }
        }

        return crateCosmetic != null ? crateCosmetic : defaultCosmetic;
    }
}