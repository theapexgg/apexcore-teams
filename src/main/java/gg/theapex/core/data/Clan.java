package gg.theapex.core.data;

import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.clans.ClanVaultPermission;
import gg.theapex.core.clans.TeamChallenge;
import gg.theapex.core.clans.TeamPermission;
import gg.theapex.core.clans.TeamUpgrade;
import gg.theapex.core.quests.Quest;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Core Clan data model.
 * All fields are serialised to/from MongoDB via Gson.
 *
 * ADDED / CHANGED vs original dump:
 *  - announcement (String)             – clan MOTD shown on member login
 *  - tag (String, max 4 chars)         – short prefix e.g. [APEX]
 *  - kothWins (int)                    – KoTH captures credited to clan
 *  - maxMembers (int)                  – base 8, expandable via Team Token roster nodes
 *  - vaultPermissions (Map)            – per-role vault access flags
 *  - chatToggled (Set<UUID>)           – players with team chat locked on (/cc)
 *  - teamTokens / upgradeLevels        – Team Upgrade tree currency + purchases
 *  - memberJoinedAt                    – roster tenure for challenge eligibility
 *  - getOnlineMembers(), broadcast()   – utility helpers
 */
public class Clan {

    /** Current Clan document schema; bumped when a one-shot migration is required. */
    public static final int CURRENT_SCHEMA_VERSION = 5;

    // ─── Identity ───────────────────────────────────────────────────────────
    private final String id;
    private String name;
    private String tag;           // 2-4 char tag, e.g. "APEX"
    private String announcement;  // MOTD, shown on member login
    private long createdAt;
    private long publicUpdatedAt;

    // ─── Roster ─────────────────────────────────────────────────────────────
    private Map<UUID, ClanRole> members = new LinkedHashMap<>();
    private UUID leader;
    private int maxMembers = 8;   // expandable via Team Token roster upgrades

    /**
     * Epoch-ms when each member joined. Used for the 24h roster-tenure challenge
     * rule. Missing entries (pre-migration) are treated as fully tenured.
     */
    private Map<UUID, Long> memberJoinedAt = new LinkedHashMap<>();

    // ─── Stats ──────────────────────────────────────────────────────────────
    private int kills;
    private int deaths;
    private double points;
    /** Points earned in the current Team Sprint week (resets with sprint epoch). */
    private double weeklyPoints;
    /** Sprint epoch this {@link #weeklyPoints} belongs to (ms). */
    private long weeklyPointsEpochMs;
    private int kothWins;

    /** Silent matchmaking rating for team wagers. Not a weekly prize board. */
    private int wagerElo = 1000;
    private int wagerWins;
    private int wagerLosses;

    // ─── Series ─────────────────────────────────────────────────────────────
    /**
     * The Series slate — exactly 4 fighters picked from the roster by
     * leader/captains. Rotatable through the week; frozen Sunday 20:00.
     * Stored as UUID strings for Gson stability.
     */
    private List<String> seriesSlate = new ArrayList<>();

    // ─── Economy ────────────────────────────────────────────────────────────
    private double balance;
    private List<String> logs = new ArrayList<>();

    /** Dedicated team point audit trail — separate from bank logs. */
    private List<String> pointHistory = new ArrayList<>();
    public static final String POINT_HISTORY_DELIM = "|";

    // ─── Team Tokens ─────────────────────────────────────────────────────────
    /**
     * Spendable upgrade currency. Deliberately separate from {@link #points}:
     * Team Points are the Top Team score and must never be spendable, so a team
     * can never lose leaderboard standing by buying an upgrade.
     *
     * Wiped with the rest of the clan document on map reset (SeasonResetManager
     * drops the whole {@code clans} collection), which is the intended lifecycle.
     */
    private int teamTokens;

    /** Token earn/spend audit trail — separate from bank logs and point history. */
    private List<String> tokenHistory = new ArrayList<>();
    public static final String TOKEN_HISTORY_DELIM = "|";

    // ─── Strikes ────────────────────────────────────────────────────────────
    private int strikes;
    /** Delimiter for strike records: timestamp|admin|reason */
    public static final String STRIKE_RECORD_DELIM = "|";
    private List<String> strikeRecords = new ArrayList<>();
    /** Player UUIDs already auto-struck for a cheat jail on this clan this season. */
    private List<String> autoCheatStrikeUuids = new ArrayList<String>();

    // ─── Upgrades ────────────────────────────────────────────────────────────
    private int vaultLevel = 1;

    /**
     * Purchased Team Upgrade levels keyed by {@link TeamUpgrade#getConfigKey()}.
     * Level 0 / missing = not owned; level ≥ 1 = unlocked.
     */
    private Map<String, Integer> upgradeLevels = new LinkedHashMap<>();

    // ─── Weekly Challenges ───────────────────────────────────────────────────
    private List<TeamChallenge> weeklyChallenges = new ArrayList<>();
    private int weeklyChallengesClaimed;
    /** Week epoch this challenge set belongs to (matches TeamChallengeManager). */
    private long weeklyChallengeEpochMs;

    // ─── Accolades ───────────────────────────────────────────────────────────
    private Set<String> accolades = new LinkedHashSet<>();

    /** Team bundle ids this clan has already claimed (one claim per id). */
    private Set<String> claimedTeamBundles = new LinkedHashSet<>();

    /** One-shot migration guard — see {@link gg.theapex.core.managers.ClanManager#migrateClanSchema}. */
    private int schemaVersion;

    // ─── Settings ────────────────────────────────────────────────────────────
    private boolean friendlyFire = false;

    // ─── Nametag colour (Season 2 upgrade) ───────────────────────────────────
    // Stored as a single-char ChatColor char, e.g. "6" = GOLD, "9" = BLUE.
    // Null / empty means no custom colour (default white).
    private String nametagColorCode = null;

    // ─── Vault Permissions ────────────────────────────────────────────────
    /** Which roles can VIEW/DEPOSIT/WITHDRAW from the vault. Default: RECRUIT can view only. */
    private Map<String, Boolean> vaultPermissions = new LinkedHashMap<>();

    /**
     * Management / bank permissions keyed {@code ROLE_PERMISSION}.
     * Vault toggles still live in {@link #vaultPermissions}; this map covers
     * invite / kick / bank deposit / bank withdraw.
     */
    private Map<String, Boolean> teamPermissions = new LinkedHashMap<>();

    // ─── Runtime (vaultBase64 is persisted manually — Gson skips transient) ──
    private transient Inventory vaultInventory;
    /** Backing store for vault items; written/read by ClanManager outside Gson. */
    private transient String vaultBase64;
    private transient Set<UUID> chatToggled = new HashSet<>(); // players locked into /cc

    // ─────────────────────────────────────────────────────────────────────────
    // Constructor
    // ─────────────────────────────────────────────────────────────────────────

    public Clan(String name, UUID leader) {
        this.id     = UUID.randomUUID().toString();
        this.name   = name;
        this.leader = leader;
        this.members.put(leader, ClanRole.LEADER);
        this.createdAt = System.currentTimeMillis();
        this.publicUpdatedAt = this.createdAt;
        this.memberJoinedAt.put(leader, this.createdAt);
        this.schemaVersion = CURRENT_SCHEMA_VERSION;
        this.maxMembers = 8;
        this.vaultLevel = 1;
        initDefaultVaultPermissions();
        initDefaultTeamPermissions();
    }

    /**
     * Called by ClanManager after Gson deserialization.
     * Gson uses Unsafe.allocateInstance(), bypassing the constructor, so
     * inline field initializers do NOT run for fields missing in the JSON
     * document (e.g. fields added after the team was first persisted).
     * This method null-checks every collection and re-initialises any that
     * were not populated by the deserialiser.
     */
    public void initCollections() {
        if (members         == null) members         = new LinkedHashMap<>();
        if (memberJoinedAt  == null) memberJoinedAt  = new LinkedHashMap<>();
        if (logs            == null) logs             = new ArrayList<>();
        if (pointHistory    == null) pointHistory     = new ArrayList<>();
        if (tokenHistory    == null) tokenHistory     = new ArrayList<>();
        if (strikeRecords   == null) strikeRecords    = new ArrayList<>();
        if (autoCheatStrikeUuids == null) autoCheatStrikeUuids = new ArrayList<String>();
        if (pendingRewards  == null) pendingRewards   = new ArrayList<>();
        if (memberNameCache == null) memberNameCache  = new LinkedHashMap<>();
        if (upgradeLevels   == null) upgradeLevels    = new LinkedHashMap<>();
        if (weeklyChallenges == null) weeklyChallenges = new ArrayList<>();
        if (accolades       == null) accolades        = new LinkedHashSet<>();
        if (claimedTeamBundles == null) claimedTeamBundles = new LinkedHashSet<>();
        if (seriesSlate     == null) seriesSlate      = new ArrayList<>();
        if (vaultPermissions == null) {
            vaultPermissions = new LinkedHashMap<>();
            initDefaultVaultPermissions();
        } else if (vaultPermissions.isEmpty()) {
            initDefaultVaultPermissions();
        }
        if (teamPermissions == null) {
            teamPermissions = new LinkedHashMap<>();
            initDefaultTeamPermissions();
        } else if (teamPermissions.isEmpty()) {
            initDefaultTeamPermissions();
        }
        if (chatToggled    == null) chatToggled    = new HashSet<>();
        if (activeMissions == null) activeMissions = new ArrayList<>();
        for (TeamChallenge challenge : weeklyChallenges) {
            if (challenge != null) challenge.ensureCollections();
        }
    }

    private void initDefaultVaultPermissions() {
        // Default permissions: RECRUIT=view, MEMBER=view+deposit, CAPTAIN+=full
        vaultPermissions.put("RECRUIT_VIEW",    true);
        vaultPermissions.put("RECRUIT_DEPOSIT",  false);
        vaultPermissions.put("RECRUIT_WITHDRAW", false);
        vaultPermissions.put("MEMBER_VIEW",      true);
        vaultPermissions.put("MEMBER_DEPOSIT",   true);
        vaultPermissions.put("MEMBER_WITHDRAW",  false);
        vaultPermissions.put("CAPTAIN_VIEW",     true);
        vaultPermissions.put("CAPTAIN_DEPOSIT",  true);
        vaultPermissions.put("CAPTAIN_WITHDRAW", true);
        vaultPermissions.put("LEADER_VIEW",      true);
        vaultPermissions.put("LEADER_DEPOSIT",   true);
        vaultPermissions.put("LEADER_WITHDRAW",  true);
    }

    private void initDefaultTeamPermissions() {
        // Match legacy hardcoded behaviour: anyone can deposit; Captains+ invite/kick/withdraw.
        setTeamPermission(ClanRole.RECRUIT, TeamPermission.BANK_DEPOSIT, true);
        setTeamPermission(ClanRole.RECRUIT, TeamPermission.BANK_WITHDRAW, false);
        setTeamPermission(ClanRole.RECRUIT, TeamPermission.INVITE, false);
        setTeamPermission(ClanRole.RECRUIT, TeamPermission.KICK, false);

        setTeamPermission(ClanRole.MEMBER, TeamPermission.BANK_DEPOSIT, true);
        setTeamPermission(ClanRole.MEMBER, TeamPermission.BANK_WITHDRAW, false);
        setTeamPermission(ClanRole.MEMBER, TeamPermission.INVITE, false);
        setTeamPermission(ClanRole.MEMBER, TeamPermission.KICK, false);

        setTeamPermission(ClanRole.CAPTAIN, TeamPermission.BANK_DEPOSIT, true);
        setTeamPermission(ClanRole.CAPTAIN, TeamPermission.BANK_WITHDRAW, true);
        setTeamPermission(ClanRole.CAPTAIN, TeamPermission.INVITE, true);
        setTeamPermission(ClanRole.CAPTAIN, TeamPermission.KICK, true);

        setTeamPermission(ClanRole.LEADER, TeamPermission.BANK_DEPOSIT, true);
        setTeamPermission(ClanRole.LEADER, TeamPermission.BANK_WITHDRAW, true);
        setTeamPermission(ClanRole.LEADER, TeamPermission.INVITE, true);
        setTeamPermission(ClanRole.LEADER, TeamPermission.KICK, true);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Vault helpers
    // ─────────────────────────────────────────────────────────────────────────

    public Inventory getVault() {
        if (vaultInventory == null) {
            int size = Math.max(9, vaultLevel * 9);
            vaultInventory = Bukkit.createInventory(new VaultHolder(id), size,
                    GuiTitles.action("TEAM VAULT", name));
            if (vaultBase64 != null && !vaultBase64.isEmpty()) {
                try {
                    ItemStack[] items = gg.theapex.core.utils.BukkitSerialization
                            .itemStackArrayFromBase64(vaultBase64);
                    for (int i = 0; i < Math.min(items.length, vaultInventory.getSize()); i++) {
                        vaultInventory.setItem(i, items[i]);
                    }
                } catch (Exception ignored) {}
            }
        }
        return vaultInventory;
    }

    /** InventoryHolder for team vaults — preferred over title parsing for logs/listeners. */
    public static final class VaultHolder implements InventoryHolder {
        private final String clanId;

        public VaultHolder(String clanId) {
            this.clanId = clanId;
        }

        public String getClanId() {
            return clanId;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public void saveVaultState() {
        if (vaultInventory != null) {
            vaultBase64 = gg.theapex.core.utils.BukkitSerialization
                    .toBase64(vaultInventory.getContents());
        }
    }

    private void closeVaultViewers() {
        if (vaultInventory == null) return;
        for (HumanEntity viewer : new ArrayList<HumanEntity>(vaultInventory.getViewers())) {
            if (viewer != null) viewer.closeInventory();
        }
    }

    /** Persisted vault contents (Base64). Gson skips this field because it is transient. */
    public String getVaultBase64() {
        return vaultBase64;
    }

    public void setVaultBase64(String vaultBase64) {
        this.vaultBase64 = vaultBase64;
    }

    /** Returns whether the given role has a specific vault permission. */
    public boolean hasVaultPermission(ClanRole role, ClanVaultPermission perm) {
        if (role == ClanRole.LEADER) return true;
        String key = role.name() + "_" + perm.name();
        return vaultPermissions.getOrDefault(key, false);
    }

    public void setVaultPermission(ClanRole role, ClanVaultPermission perm, boolean value) {
        vaultPermissions.put(role.name() + "_" + perm.name(), value);
    }

    /**
     * Unified permission check used by commands + {@code /team perms}.
     * Leader always allowed. Vault perms read the vault map; others use teamPermissions.
     */
    public boolean hasTeamPermission(UUID uuid, TeamPermission perm) {
        if (uuid == null || perm == null) return false;
        ClanRole role = getRole(uuid);
        if (role == null) return false;
        return hasTeamPermission(role, perm);
    }

    public boolean hasTeamPermission(ClanRole role, TeamPermission perm) {
        if (role == null || perm == null) return false;
        if (role == ClanRole.LEADER) return true;

        ClanVaultPermission vaultPerm = perm.toVaultPermission();
        if (vaultPerm != null) {
            return hasVaultPermission(role, vaultPerm);
        }

        if (teamPermissions == null) {
            teamPermissions = new LinkedHashMap<>();
            initDefaultTeamPermissions();
        }
        String key = role.name() + "_" + perm.name();
        Boolean stored = teamPermissions.get(key);
        if (stored != null) return stored;

        // Safe defaults if a key was never written.
        if (perm == TeamPermission.BANK_DEPOSIT) return true;
        if (perm == TeamPermission.BANK_WITHDRAW
                || perm == TeamPermission.INVITE
                || perm == TeamPermission.KICK) {
            return role.isAtLeast(ClanRole.CAPTAIN);
        }
        return false;
    }

    public void setTeamPermission(ClanRole role, TeamPermission perm, boolean value) {
        if (role == null || perm == null || role == ClanRole.LEADER) return;

        ClanVaultPermission vaultPerm = perm.toVaultPermission();
        if (vaultPerm != null) {
            setVaultPermission(role, vaultPerm, value);
            return;
        }
        if (teamPermissions == null) teamPermissions = new LinkedHashMap<>();
        teamPermissions.put(role.name() + "_" + perm.name(), value);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Members
    // ─────────────────────────────────────────────────────────────────────────

    public void addMember(UUID uuid) {
        members.put(uuid, ClanRole.MEMBER);
        if (memberJoinedAt == null) memberJoinedAt = new LinkedHashMap<>();
        memberJoinedAt.put(uuid, System.currentTimeMillis());
    }

    public void removeMember(UUID uuid) {
        members.remove(uuid);
        if (chatToggled != null) chatToggled.remove(uuid);
        if (memberJoinedAt != null) memberJoinedAt.remove(uuid);
    }

    /**
     * True if the member has been on the roster for at least {@code requiredMs},
     * or has no recorded join time (legacy / pre-migration — treated as eligible).
     */
    public boolean hasRosterTenure(UUID uuid, long requiredMs) {
        if (uuid == null) return false;
        if (memberJoinedAt == null || !memberJoinedAt.containsKey(uuid)) return true;
        Long joined = memberJoinedAt.get(uuid);
        if (joined == null) return true;
        return System.currentTimeMillis() - joined >= requiredMs;
    }

    public long getMemberJoinedAt(UUID uuid) {
        if (memberJoinedAt == null || uuid == null) return 0L;
        Long joined = memberJoinedAt.get(uuid);
        return joined != null ? joined : 0L;
    }

    public Map<UUID, ClanRole> getMembers() { return members; }

    public ClanRole getRole(UUID uuid) {
        ClanRole role = members.get(uuid);
        return role == ClanRole.RECRUIT ? ClanRole.MEMBER : role;
    }

    /** MEMBER is the lowest rank; rewrite stored RECRUIT entries. */
    public boolean collapseRecruitRanks() {
        boolean changed = false;
        for (Map.Entry<UUID, ClanRole> entry : members.entrySet()) {
            if (entry.getValue() == ClanRole.RECRUIT) {
                entry.setValue(ClanRole.MEMBER);
                changed = true;
            }
        }
        return changed;
    }

    public boolean isLeader(UUID uuid) {
        ClanRole r = members.get(uuid);
        return r == ClanRole.LEADER;
    }

    public boolean isCaptain(UUID uuid) {
        ClanRole r = members.get(uuid);
        return r != null && r.isAtLeast(ClanRole.CAPTAIN);
    }

    public List<Player> getOnlineMembers() {
        List<Player> online = new ArrayList<>();
        for (UUID uuid : members.keySet()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) online.add(p);
        }
        return online;
    }

    /** Broadcasts a message to all online team members. */
    public void broadcast(String message) {
        for (Player p : getOnlineMembers()) {
            p.sendMessage(message);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
// Member name cache
// ─────────────────────────────────────────────────────────────────────────

    private Map<UUID, String> memberNameCache = new LinkedHashMap<>();

    /** Called by ClanManager.joinClan() and cacheClan() to store the name. */
    public void cacheMemberName(UUID uuid, String name) {
        memberNameCache.put(uuid, name);
    }

    /** Returns the cached offline name, or null if not yet cached. */
    public String getCachedMemberName(UUID uuid) {
        return memberNameCache.get(uuid);
    }

// ─────────────────────────────────────────────────────────────────────────
// Role helpers (used by ClanCommand promote/demote)
// ─────────────────────────────────────────────────────────────────────────

    /** Sets a member's role by string name. e.g. "CAPTAIN", "MEMBER" */
    public void setRank(UUID uuid, String roleName) {
        if (!members.containsKey(uuid)) return;
        try {
            ClanRole role = ClanRole.valueOf(roleName.toUpperCase());
            members.put(uuid, role == ClanRole.RECRUIT ? ClanRole.MEMBER : role);
        } catch (IllegalArgumentException ignored) {}
    }

// ─────────────────────────────────────────────────────────────────────────
// Vault item deposit (used by OutpostManager)
// ─────────────────────────────────────────────────────────────────────────

    /**
     * Attempts to deposit items into the team vault.
     * Returns any items that didn't fit (vault full).
     */
    public List<ItemStack> depositItems(List<ItemStack> items) {
        Inventory vault = getVault();
        List<ItemStack> leftovers = new ArrayList<>();
        for (ItemStack item : items) {
            if (item == null) continue;
            Map<Integer, ItemStack> failed = vault.addItem(item.clone());
            leftovers.addAll(failed.values());
        }
        saveVaultState();
        return leftovers;
    }

// ─────────────────────────────────────────────────────────────────────────
// Pending rewards (offline vault overflow queue)
// ─────────────────────────────────────────────────────────────────────────

    private List<String> pendingRewards = new ArrayList<>(); // base64 encoded

    /**
     * Queues an item as a pending reward (given when vault has space / member logs in).
     */
    public void addPendingReward(ItemStack item) {
        if (item == null) return;
        String encoded = gg.theapex.core.utils.BukkitSerialization
                .toBase64(new ItemStack[]{item});
        pendingRewards.add(encoded);
    }

    public List<String> getPendingRewards() { return pendingRewards; }

    public void clearPendingRewards() { pendingRewards.clear(); }

    // ─────────────────────────────────────────────────────────────────────────
    // Stats
    // ─────────────────────────────────────────────────────────────────────────

    public void addKill()  { kills++;  }
    public void addDeath() { deaths++; }
    public void addKothWin() { kothWins++; }
    public void addPoints(double p) { points += p; }

    public double getKDR() {
        return deaths == 0 ? kills : (double) kills / deaths;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Economy
    // ─────────────────────────────────────────────────────────────────────────

    public void deposit(double amount, String source) {
        balance += amount;
        addLog(ChatColor.GREEN + "+" + String.format("%.2f", amount)
                + ChatColor.GRAY + " from " + source);
        appendStaffBankLog(source, "+" + String.format("%.2f", amount) + " from " + source, "deposit", amount, source);
    }

    /** Convenience overload — used by OutpostManager and other internal systems. */
    public void deposit(double amount) {
        deposit(amount, "System");
    }

    public boolean withdraw(double amount, String playerName) {
        if (balance < amount) return false;
        balance -= amount;
        addLog(org.bukkit.ChatColor.RED + "-" + String.format("%.2f", amount)
                + org.bukkit.ChatColor.GRAY + " by " + playerName);
        appendStaffBankLog(playerName, "-" + String.format("%.2f", amount) + " by " + playerName, "withdraw", amount, playerName);
        return true;
    }

    private void addLog(String entry) {
        String timestamp = new SimpleDateFormat("MM/dd HH:mm").format(new Date());
        logs.add(org.bukkit.ChatColor.DARK_GRAY + "[" + timestamp + "] " + entry);
        if (logs.size() > 50) logs.remove(0);
    }

    /**
     * Appends a point history entry.
     * Format: epochMillis|source|baseAmount|appliedAmount|player|detail
     */
    public void addPointHistoryEntry(String source, double baseAmount, double appliedAmount,
                                     String playerName, String detail, int maxEntries) {
        String safeSource = (source == null || source.trim().isEmpty()) ? "unknown" : source.trim();
        String safePlayer = (playerName == null || playerName.trim().isEmpty()) ? "system" : playerName.trim();
        String safeDetail = detail == null ? "" : detail.replace(POINT_HISTORY_DELIM, "/");
        String entry = System.currentTimeMillis() + POINT_HISTORY_DELIM
                + safeSource + POINT_HISTORY_DELIM
                + String.format("%.4f", baseAmount) + POINT_HISTORY_DELIM
                + String.format("%.4f", appliedAmount) + POINT_HISTORY_DELIM
                + safePlayer + POINT_HISTORY_DELIM
                + safeDetail;
        pointHistory.add(entry);

        // Append-only audit trail: drop oldest entries only when over the count
        // cap (config clan-points.history-limit). Never prune by age — staff
        // inspect needs the full history to check how a team earned CP.
        int cap = Math.max(1000, maxEntries);
        while (pointHistory.size() > cap) {
            pointHistory.remove(0);
        }
    }

    /** @deprecated Use {@link #addPointHistoryEntry} via ClanManager.modifyCompetitivePoints. */
    @Deprecated
    public void addContributionLog(String source, double amount, String playerName) {
        addPointHistoryEntry(source, amount, amount, playerName, "", 200);
        appendStaffBankLog(playerName, "+CP " + String.format("%.2f", amount) + " source=" + source,
                "contribution", amount, playerName);
    }

    private void appendStaffBankLog(String actorName, String change, String action, double amount, String related) {
        gg.theapex.core.ApexCore core = gg.theapex.core.ApexCore.getInstance();
        if (core == null || core.getStaffLogManager() == null) return;
        java.util.Map<String, Object> details = new java.util.LinkedHashMap<String, Object>();
        details.put("action", action);
        details.put("amount", amount);
        details.put("related", related);
        details.put("change", change);
        String summary = name + " bank: " + change;
        core.getStaffLogManager().append(
                gg.theapex.core.stafflogs.StaffLogType.CLAN_BANK,
                null, actorName,
                null, name,
                summary, details);
    }

    /** Parses a point history entry. Returns null if malformed. */
    public static String[] parsePointHistoryEntry(String entry) {
        if (entry == null) return null;
        String[] parts = entry.split("\\" + POINT_HISTORY_DELIM, 6);
        return parts.length >= 5 ? parts : null;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Team Tokens
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Appends a token history entry.
     * Format: epochMillis|source|amount|balanceAfter|actor|detail
     * {@code amount} is signed — positive for earns, negative for spends.
     *
     * <p>Mutating the balance goes through
     * {@code TeamTokenManager}, not this method.
     */
    public void addTokenHistoryEntry(String source, int amount, int balanceAfter,
                                     String actorName, String detail, int maxEntries) {
        String safeSource = (source == null || source.trim().isEmpty()) ? "unknown" : source.trim();
        String safeActor  = (actorName == null || actorName.trim().isEmpty()) ? "system" : actorName.trim();
        String safeDetail = detail == null ? "" : detail.replace(TOKEN_HISTORY_DELIM, "/");
        tokenHistory.add(System.currentTimeMillis() + TOKEN_HISTORY_DELIM
                + safeSource + TOKEN_HISTORY_DELIM
                + amount + TOKEN_HISTORY_DELIM
                + balanceAfter + TOKEN_HISTORY_DELIM
                + safeActor + TOKEN_HISTORY_DELIM
                + safeDetail);

        // Append-only like point history: count cap only, never age-based prune.
        int cap = Math.max(1000, maxEntries);
        while (tokenHistory.size() > cap) {
            tokenHistory.remove(0);
        }
    }

    /** Parses a token history entry. Returns null if malformed. */
    public static String[] parseTokenHistoryEntry(String entry) {
        if (entry == null) return null;
        String[] parts = entry.split("\\" + TOKEN_HISTORY_DELIM, 6);
        return parts.length >= 5 ? parts : null;
    }

    /** Bank transaction logs only — excludes legacy +CP lines mixed into logs. */
    public List<String> getBankLogs() {
        List<String> bankLogs = new ArrayList<>();
        if (logs == null) return bankLogs;
        for (String log : logs) {
            if (log == null) continue;
            String stripped = ChatColor.stripColor(log);
            if (stripped != null && stripped.contains("+CP ")) continue;
            bankLogs.add(log);
        }
        return bankLogs;
    }

    public void adminSetBalance(double newBalance, String staffName) {
        balance = Math.max(0, newBalance);
        addLog(ChatColor.YELLOW + "set to " + String.format("%.2f", balance)
                + ChatColor.GRAY + " by admin " + staffName);
    }

    public void adminModifyBalance(double delta, String action, String staffName) {
        if (delta >= 0) {
            balance += delta;
            addLog(ChatColor.GREEN + "+" + String.format("%.2f", delta)
                    + ChatColor.GRAY + " admin-" + action + " by " + staffName);
        } else {
            balance = Math.max(0, balance + delta);
            addLog(ChatColor.RED + "-" + String.format("%.2f", Math.abs(delta))
                    + ChatColor.GRAY + " admin-" + action + " by " + staffName);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Strikes
    // ─────────────────────────────────────────────────────────────────────────

    public void addStrike(String reason, String adminName) {
        strikes++;
        strikeRecords.add(System.currentTimeMillis() + STRIKE_RECORD_DELIM + adminName + STRIKE_RECORD_DELIM + reason);
    }

    /** Parses a strike record (supports legacy colon format). */
    public static String[] parseStrikeRecord(String record) {
        if (record == null) return null;
        if (record.contains(STRIKE_RECORD_DELIM)) {
            String[] parts = record.split("\\" + STRIKE_RECORD_DELIM, 3);
            if (parts.length >= 2) return parts;
        }
        String[] legacy = record.split(":", 3);
        return legacy.length >= 2 ? legacy : null;
    }

    public void removeLastStrike() {
        if (strikes > 0) {
            strikes--;
            if (!strikeRecords.isEmpty()) strikeRecords.remove(strikeRecords.size() - 1);
        }
    }

    public void clearStrikes() {
        strikes = 0;
        strikeRecords.clear();
        if (autoCheatStrikeUuids != null) autoCheatStrikeUuids.clear();
    }

    public List<String> getAutoCheatStrikeUuids() {
        if (autoCheatStrikeUuids == null) autoCheatStrikeUuids = new ArrayList<String>();
        return autoCheatStrikeUuids;
    }

    public boolean hasAutoCheatStrike(UUID uuid) {
        return uuid != null && getAutoCheatStrikeUuids().contains(uuid.toString());
    }

    public void markAutoCheatStrike(UUID uuid) {
        if (uuid == null) return;
        String id = uuid.toString();
        if (!getAutoCheatStrikeUuids().contains(id)) {
            getAutoCheatStrikeUuids().add(id);
        }
    }

    public boolean unmarkAutoCheatStrike(UUID uuid) {
        return uuid != null && getAutoCheatStrikeUuids().remove(uuid.toString());
    }

    /**
     * Removes one strike whose stored reason contains {@code needle} (newest first).
     * @return true if a record was removed
     */
    public boolean removeStrikeRecordContaining(String needle) {
        if (needle == null || needle.isEmpty() || strikeRecords == null || strikeRecords.isEmpty()) {
            return false;
        }
        String want = needle.toLowerCase(Locale.ROOT);
        for (int i = strikeRecords.size() - 1; i >= 0; i--) {
            String[] parts = parseStrikeRecord(strikeRecords.get(i));
            if (parts == null || parts.length < 3 || parts[2] == null) continue;
            if (parts[2].toLowerCase(Locale.ROOT).contains(want)) {
                strikeRecords.remove(i);
                if (strikes > 0) strikes--;
                return true;
            }
        }
        return false;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Team Chat Toggle (/cc)
    // ─────────────────────────────────────────────────────────────────────────

    public boolean isChatToggled(UUID uuid) {
        if (chatToggled == null) chatToggled = new HashSet<>();
        return chatToggled.contains(uuid);
    }

    public void toggleChat(UUID uuid) {
        if (chatToggled == null) chatToggled = new HashSet<>();
        if (chatToggled.contains(uuid)) chatToggled.remove(uuid);
        else chatToggled.add(uuid);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Getters / Setters
    // ─────────────────────────────────────────────────────────────────────────

    public String getId()                     { return id; }
    public String getName()                   { return name; }
    public void   setName(String name)        { this.name = name; }

    public String getTag()                    { return tag != null ? tag : ""; }
    public void   setTag(String tag)          { this.tag = tag; }

    /**
     * Short prefix for chat / nametags: {@link #tag} when set, otherwise {@link #name}.
     */
    public String getDisplayTag() {
        if (tag != null && !tag.trim().isEmpty()) {
            return tag.trim().toUpperCase(Locale.ROOT);
        }
        return name != null ? name : "";
    }

    /**
     * Public-chat segment between profile level and rank, including a trailing space.
     * Empty when this team has nothing to show.
     */
    public String getChatPrefix() {
        String display = getDisplayTag();
        if (display == null || display.trim().isEmpty()) return "";
        String color = nametagColorCode != null && !nametagColorCode.isEmpty()
                ? "&" + nametagColorCode
                : "&7";
        return "&8[" + color + display.trim() + "&8] ";
    }

    public String getAnnouncement()           { return announcement != null ? announcement : ""; }
    public long   getCreatedAt()              { return createdAt; }
    public void   setCreatedAt(long value)    { this.createdAt = Math.max(0L, value); }
    public long   getPublicUpdatedAt()        { return publicUpdatedAt; }
    public void   touchPublicUpdatedAt()      { this.publicUpdatedAt = System.currentTimeMillis(); }
    public void   setAnnouncement(String a)   { this.announcement = a; }

    public UUID   getLeader()                 { return leader; }
    public void   setLeader(UUID leader)      { this.leader = leader; }

    public int    getMaxMembers()             { return maxMembers; }
    public void   setMaxMembers(int m)        { this.maxMembers = m; }

    public int    getKills()                  { return kills; }
    public int    getDeaths()                 { return deaths; }
    public double getPoints()                 { return points; }
    public void   setPoints(double p)         { this.points = p; }

    public double getWeeklyPoints()           { return weeklyPoints; }
    public void   setWeeklyPoints(double p)   { this.weeklyPoints = Math.max(0D, p); }

    public long getWeeklyPointsEpochMs()      { return weeklyPointsEpochMs; }
    public void setWeeklyPointsEpochMs(long epochMs) { this.weeklyPointsEpochMs = epochMs; }
    public int    getKothWins()               { return kothWins; }

    public int getWagerElo() {
        return wagerElo < 1 ? 1000 : wagerElo;
    }
    public void setWagerElo(int elo) { this.wagerElo = Math.max(1, elo); }
    public int getWagerWins() { return Math.max(0, wagerWins); }
    public void setWagerWins(int n) { this.wagerWins = Math.max(0, n); }
    public int getWagerLosses() { return Math.max(0, wagerLosses); }
    public void setWagerLosses(int n) { this.wagerLosses = Math.max(0, n); }
    public String getWagerRecord() { return getWagerWins() + "-" + getWagerLosses(); }
    public void resetWagerSeason() {
        this.wagerElo = 1000;
        this.wagerWins = 0;
        this.wagerLosses = 0;
    }

    /** Series slate as UUIDs — drops any entry that is no longer on the roster. */
    public List<UUID> getSeriesSlate() {
        if (seriesSlate == null) seriesSlate = new ArrayList<>();
        List<UUID> out = new ArrayList<>();
        Iterator<String> it = seriesSlate.iterator();
        while (it.hasNext()) {
            String raw = it.next();
            UUID id = null;
            try {
                id = UUID.fromString(raw);
            } catch (IllegalArgumentException ignored) {
            }
            if (id == null || !members.containsKey(id)) {
                it.remove();
                continue;
            }
            if (!out.contains(id)) out.add(id);
        }
        return out;
    }

    public void setSeriesSlate(List<UUID> slate) {
        if (seriesSlate == null) seriesSlate = new ArrayList<>();
        seriesSlate.clear();
        if (slate == null) return;
        for (UUID id : slate) {
            if (id != null && !seriesSlate.contains(id.toString())) {
                seriesSlate.add(id.toString());
            }
        }
    }

    public boolean isOnSeriesSlate(UUID uuid) {
        return uuid != null && seriesSlate != null && seriesSlate.contains(uuid.toString());
    }

    public double getBalance()                { return balance; }
    public List<String> getLogs()             { return logs; }
    public List<String> getPointHistory()     { return pointHistory; }

    public int    getTeamTokens()             { return teamTokens; }
    /** Prefer {@code TeamTokenManager} — it audits and persists. */
    public void   setTeamTokens(int t)        { this.teamTokens = Math.max(0, t); }
    public List<String> getTokenHistory() {
        if (tokenHistory == null) tokenHistory = new ArrayList<>();
        return tokenHistory;
    }

    public int    getStrikes()                { return strikes; }
    public List<String> getStrikeRecords()    { return strikeRecords; }

    public int    getVaultLevel()             { return vaultLevel; }

    /**
     * Persist first. Same size keeps the live inventory so open viewers cannot
     * empty an orphan GUI while Mongo still holds the stash. Size change closes
     * viewers, then recreates from Base64 on next {@link #getVault()}.
     */
    public void setVaultLevel(int l) {
        int next = Math.max(1, l);
        int newSize = Math.max(9, next * 9);
        if (vaultInventory != null) {
            saveVaultState();
            if (vaultInventory.getSize() == newSize) {
                this.vaultLevel = next;
                return;
            }
            closeVaultViewers();
            vaultInventory = null;
        }
        this.vaultLevel = next;
    }

    public Map<String, Integer> getUpgradeLevels() {
        if (upgradeLevels == null) upgradeLevels = new LinkedHashMap<>();
        return upgradeLevels;
    }

    public int getUpgradeLevel(TeamUpgrade upgrade) {
        if (upgrade == null) return 0;
        Integer level = getUpgradeLevels().get(upgrade.getConfigKey());
        return level != null ? level : 0;
    }

    public boolean hasUpgrade(TeamUpgrade upgrade) {
        return getUpgradeLevel(upgrade) >= 1;
    }

    public void setUpgradeLevel(TeamUpgrade upgrade, int level) {
        if (upgrade == null) return;
        getUpgradeLevels().put(upgrade.getConfigKey(), Math.max(0, level));
    }

    public List<TeamChallenge> getWeeklyChallenges() {
        if (weeklyChallenges == null) weeklyChallenges = new ArrayList<>();
        return weeklyChallenges;
    }

    public void setWeeklyChallenges(List<TeamChallenge> challenges) {
        this.weeklyChallenges = challenges != null ? challenges : new ArrayList<TeamChallenge>();
    }

    public int getWeeklyChallengesClaimed() { return weeklyChallengesClaimed; }
    public void setWeeklyChallengesClaimed(int n) { this.weeklyChallengesClaimed = Math.max(0, n); }

    public long getWeeklyChallengeEpochMs() { return weeklyChallengeEpochMs; }
    public void setWeeklyChallengeEpochMs(long epochMs) { this.weeklyChallengeEpochMs = epochMs; }

    public Set<String> getAccolades() {
        if (accolades == null) accolades = new LinkedHashSet<>();
        return accolades;
    }

    public boolean hasAccolade(String id) {
        return id != null && getAccolades().contains(id);
    }

    public boolean addAccolade(String id) {
        if (id == null || id.isEmpty()) return false;
        return getAccolades().add(id);
    }

    public Set<String> getClaimedTeamBundles() {
        if (claimedTeamBundles == null) claimedTeamBundles = new LinkedHashSet<>();
        return claimedTeamBundles;
    }

    public boolean hasClaimedTeamBundle(String bundleId) {
        return bundleId != null && getClaimedTeamBundles().contains(bundleId.toLowerCase(Locale.ROOT));
    }

    /** Marks a team bundle as claimed. Returns false if already claimed. */
    public boolean markTeamBundleClaimed(String bundleId) {
        if (bundleId == null || bundleId.isEmpty()) return false;
        return getClaimedTeamBundles().add(bundleId.toLowerCase(Locale.ROOT));
    }

    public boolean clearTeamBundleClaim(String bundleId) {
        if (bundleId == null) return false;
        return getClaimedTeamBundles().remove(bundleId.toLowerCase(Locale.ROOT));
    }

    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int version) { this.schemaVersion = version; }

    public boolean isFriendlyFire()               { return friendlyFire; }
    public void    setFriendlyFire(boolean ff)     { this.friendlyFire = ff; }

    public Map<String,Boolean> getVaultPermissions() { return vaultPermissions; }

// ─────────────────────────────────────────────────────────────────────────
// Active Missions / Quests
// ─────────────────────────────────────────────────────────────────────────

    private List<Quest> activeMissions = new ArrayList<>();

    public List<Quest> getActiveMissions() {
        if (activeMissions == null) activeMissions = new ArrayList<>();
        return activeMissions;
    }

    public void setActiveMissions(List<Quest> missions) {
        this.activeMissions = missions;
    }

    public void clearMissions() {
        if (activeMissions != null) activeMissions.clear();
    }

    // ─── Nametag color ────────────────────────────────────────────────────────

    /** Returns the ChatColor code char (e.g. "6" for GOLD) or null for default. */
    public String getNametagColorCode() { return nametagColorCode; }

    public void setNametagColorCode(String code) {
        // Accept null (reset) or single valid ChatColor code char
        if (code == null || code.isEmpty()) { nametagColorCode = null; return; }
        char c = code.charAt(0);
        if (ChatColor.getByChar(c) != null) nametagColorCode = String.valueOf(c);
    }

    /** Returns the translated ChatColor string, or ChatColor.WHITE if unset. */
    public String getNametagColorFormatted() {
        if (nametagColorCode == null || nametagColorCode.isEmpty()) return ChatColor.WHITE.toString();
        ChatColor cc = ChatColor.getByChar(nametagColorCode.charAt(0));
        return cc != null ? cc.toString() : ChatColor.WHITE.toString();
    }
}
