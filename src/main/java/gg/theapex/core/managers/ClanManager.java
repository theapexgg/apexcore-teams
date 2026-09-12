package gg.theapex.core.managers;

import com.google.gson.*;
import com.mongodb.client.model.ReplaceOptions;
import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.clans.TeamUpgrade;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.ClanStint;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.hooks.NametagHook;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.LogUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import java.lang.reflect.Type;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

public class ClanManager {
    private final ApexCore plugin;
    private final Gson gson;
    private final Map<String, Clan> clansById = new ConcurrentHashMap<>();
    private final Map<String, Clan> clansByName = new ConcurrentHashMap<>();
    private final Map<UUID, Clan> playerClanCache = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> pendingInvites = new ConcurrentHashMap<>();
    /** Per-clan write locks so concurrent saves cannot race replaceOne. */
    private final ConcurrentHashMap<String, Object> clanSaveLocks = new ConcurrentHashMap<>();
    private final List<CompletableFuture<Void>> pendingClanSaves =
            Collections.synchronizedList(new ArrayList<CompletableFuture<Void>>());
    /** Clan ids waiting for a coalesced write (kill/death hot path). */
    private final Set<String> deferredSaveIds = ConcurrentHashMap.newKeySet();
    private BukkitTask deferredSaveTask;
    private List<Clan> topClans = new ArrayList<>();
    private List<Clan> topWeeklyClans = new ArrayList<>();
    private long lastLeaderboardUpdate = 0;

    private boolean strikeAnnounceEnabled = true;

    /** Base roster cap for new teams. Expanded via Team Token roster nodes. */
    public static final int MAX_MEMBERS = 8;
    /** Cap after Expanded Roster I. */
    public static final int ROSTER_I_MEMBERS = 12;
    /** Hard ceiling after Expanded Roster II. */
    public static final int ABSOLUTE_MAX_MEMBERS = 16;

    public ClanManager(ApexCore plugin) {
        this.plugin = plugin;
        this.gson = new GsonBuilder().registerTypeHierarchyAdapter(ItemStack.class, new ItemStackAdapter()).create();
        loadStrikeAnnounceConfig();
        migrateStrikePenaltySeed();
        loadClans();
        this.deferredSaveTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                flushDeferredSaves();
            }
        }, 20L, 20L);
    }

    /** Reload strike announce switch from config.yml (e.g. after /reload). */
    public void loadStrikeAnnounceConfig() {
        strikeAnnounceEnabled = plugin.getConfig().getBoolean("clans.strikes.announce.enabled", true);
    }

    private static final int STRIKE_PENALTY_SEED = 2;

    /** One-shot: live configs still on −10%/−20% become −20%/−40%. */
    private void migrateStrikePenaltySeed() {
        int seed = plugin.getConfig().getInt("clans.strikes.penalty-seed", 0);
        if (seed >= STRIKE_PENALTY_SEED) return;
        plugin.getConfig().set("clans.strikes.penalties", Arrays.asList(20, 40));
        plugin.getConfig().set("clans.strikes.penalty-seed", STRIKE_PENALTY_SEED);
        plugin.saveConfig();
        plugin.getLogger().info("[ClanManager] strike penalty-seed " + seed + " -> " + STRIKE_PENALTY_SEED
                + " (standing tax 20% / 40%).");
    }

    public void loadClans() {
        CompletableFuture.runAsync(() -> {
            int loaded = 0;
            int failed = 0;
            for (Document doc : plugin.getMongoManager().getClanCollection().find()) {
                // Per-document quarantine: one malformed clan JSON must NOT abort
                // the whole load sweep (would make every clan invisible on boot).
                try {
                    Clan clan = gson.fromJson(doc.toJson(), Clan.class);
                    if (clan != null) {
                        // vaultBase64 is transient — Gson skips it; restore manually.
                        Object vaultRaw = doc.get("vaultBase64");
                        if (vaultRaw instanceof String) {
                            clan.setVaultBase64((String) vaultRaw);
                        }
                        cacheClan(clan);
                        loaded++;
                    } else {
                        failed++;
                    }
                } catch (Exception e) {
                    failed++;
                    String id = doc.getString("_id");
                    plugin.getLogger().warning("[ClanManager] Skipping malformed clan doc "
                            + (id != null ? id : "<no-id>") + ": " + e.getMessage());
                }
            }
            updateLeaderboard();
            plugin.getLogger().info("[ClanManager] Loaded " + loaded + " clans, "
                    + failed + " skipped (bad JSON).");
        });
    }

    public void cacheClan(Clan clan) {
        clan.initCollections();
        if (migrateClanSchema(clan)) {
            saveClan(clan);
        }
        clansById.put(clan.getId(), clan);
        clansByName.put(clan.getName().toLowerCase(), clan);
        clan.getMembers().keySet().forEach(uuid -> {
            playerClanCache.put(uuid, clan);
            // Cache name for any currently online member so /team info works immediately
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) clan.cacheMemberName(uuid, p.getName());
        });
    }

    /**
     * Incremental clan schema migrations. Never decreases roster/vault; bank
     * over-cap balances are grandfathered by granting free Bank Storage nodes.
     *
     * @return true if the clan document was mutated and should be persisted
     */
    public boolean migrateClanSchema(Clan clan) {
        if (clan == null) return false;
        if (clan.getSchemaVersion() >= Clan.CURRENT_SCHEMA_VERSION) return false;

        boolean changed = false;
        int from = clan.getSchemaVersion();

        if (clan.getSchemaVersion() < 1) {
            int priorMax = clan.getMaxMembers();
            int priorVault = clan.getVaultLevel();

            if (priorMax >= 8) clan.setUpgradeLevel(TeamUpgrade.EXPANDED_ROSTER_I, 1);
            if (priorMax >= 10) clan.setUpgradeLevel(TeamUpgrade.EXPANDED_ROSTER_II, 1);
            applyRosterCap(clan);

            if (priorVault >= 2) clan.setUpgradeLevel(TeamUpgrade.VAULT_EXPANSION_I, 1);
            if (priorVault >= 3) clan.setUpgradeLevel(TeamUpgrade.VAULT_EXPANSION_II, 1);
            if (priorVault >= 4) clan.setUpgradeLevel(TeamUpgrade.VAULT_EXPANSION_III, 1);
            clan.setVaultLevel(Math.max(1, priorVault));

            clan.setSchemaVersion(1);
            changed = true;
        }

        if (clan.getSchemaVersion() < 2) {
            // Grandfather bank balance: grant free storage tiers so nobody is stuck over-cap.
            double bal = clan.getBalance();
            if (bal > getConfiguredBankCapacity(TeamUpgrade.BANK_STORAGE_II)) {
                clan.setUpgradeLevel(TeamUpgrade.BANK_STORAGE_I, 1);
                clan.setUpgradeLevel(TeamUpgrade.BANK_STORAGE_II, 1);
                clan.setUpgradeLevel(TeamUpgrade.BANK_STORAGE_III, 1);
            } else if (bal > getConfiguredBankCapacity(TeamUpgrade.BANK_STORAGE_I)) {
                clan.setUpgradeLevel(TeamUpgrade.BANK_STORAGE_I, 1);
                clan.setUpgradeLevel(TeamUpgrade.BANK_STORAGE_II, 1);
            } else if (bal > getConfiguredBankCapacity(null)) {
                clan.setUpgradeLevel(TeamUpgrade.BANK_STORAGE_I, 1);
            }
            // teamPermissions defaults fill via initCollections if empty.
            clan.setSchemaVersion(2);
            changed = true;
        }

        if (clan.getSchemaVersion() < 3) {
            clan.collapseRecruitRanks();
            clan.setSchemaVersion(3);
            changed = true;
        }

        if (clan.getSchemaVersion() < 4) {
            applyRosterCap(clan);
            clan.setSchemaVersion(4);
            changed = true;
        }

        if (clan.getSchemaVersion() < 5) {
            restoreOneShotStrikePenalties(clan);
            clan.setSchemaVersion(5);
            changed = true;
        }

        if (changed) {
            plugin.getLogger().info("[ClanManager] Migrated team '" + clan.getName()
                    + "' schema v" + from + "→" + clan.getSchemaVersion()
                    + " (bankCap=$" + getBankCapacity(clan) + ").");
        }
        return changed;
    }

    /** Free base bank cap, or the highest owned Bank Storage tier. */
    public int getBankCapacity(Clan clan) {
        if (clan == null) return getConfiguredBankCapacity(null);
        if (clan.hasUpgrade(TeamUpgrade.BANK_STORAGE_III)) {
            return getConfiguredBankCapacity(TeamUpgrade.BANK_STORAGE_III);
        }
        if (clan.hasUpgrade(TeamUpgrade.BANK_STORAGE_II)) {
            return getConfiguredBankCapacity(TeamUpgrade.BANK_STORAGE_II);
        }
        if (clan.hasUpgrade(TeamUpgrade.BANK_STORAGE_I)) {
            return getConfiguredBankCapacity(TeamUpgrade.BANK_STORAGE_I);
        }
        return getConfiguredBankCapacity(null);
    }

    /**
     * @param tier null = free base; otherwise that Bank Storage node's capacity
     */
    public int getConfiguredBankCapacity(TeamUpgrade tier) {
        if (tier == TeamUpgrade.BANK_STORAGE_III) {
            return Math.max(1, plugin.getConfig().getInt("team-upgrades.bank.capacity.bank-storage-iii", 150_000));
        }
        if (tier == TeamUpgrade.BANK_STORAGE_II) {
            return Math.max(1, plugin.getConfig().getInt("team-upgrades.bank.capacity.bank-storage-ii", 75_000));
        }
        if (tier == TeamUpgrade.BANK_STORAGE_I) {
            return Math.max(1, plugin.getConfig().getInt("team-upgrades.bank.capacity.bank-storage-i", 35_000));
        }
        return Math.max(1, plugin.getConfig().getInt("team-upgrades.bank.base-capacity", 15_000));
    }

    /** Remaining deposit room before the bank is full. */
    public double getBankDepositRoom(Clan clan) {
        if (clan == null) return 0;
        return Math.max(0.0, getBankCapacity(clan) - clan.getBalance());
    }

    /** Config cost for a Team Upgrade node (defaults match the V1 tree). */
    public int getUpgradeCost(TeamUpgrade upgrade) {
        if (upgrade == null) return Integer.MAX_VALUE;
        int fallback;
        switch (upgrade) {
            case OUTPOST_ALARM:       fallback = 150; break;
            case GARRISON:            fallback = 250; break;
            case ENTRENCHMENT:        fallback = 400; break;
            case OUTPOST_RECOVERY:    fallback = 550; break;
            case EXPANDED_ROSTER_I:   fallback = 25; break;
            case VAULT_EXPANSION_I:   fallback = 175; break;
            case BANK_STORAGE_I:      fallback = 100; break;
            case EXPANDED_ROSTER_II:  fallback = 50; break;
            case VAULT_EXPANSION_II:  fallback = 250; break;
            case BANK_STORAGE_II:     fallback = 175; break;
            case VAULT_EXPANSION_III: fallback = 325; break;
            case BANK_STORAGE_III:    fallback = 250; break;
            case MINT_PRESS:          fallback = 400; break;
            case FORGE_SURPLUS:       fallback = 450; break;
            case OUTPOST_KEYS:        fallback = 650; break;
            default:                  fallback = 0; break;
        }
        return Math.max(0, plugin.getConfig().getInt(
                "team-upgrades.costs." + upgrade.getConfigKey(), fallback));
    }

    /**
     * Spends Team Tokens to unlock the next level of an upgrade.
     *
     * @return null on success, otherwise a player-facing error reason
     */
    public String purchaseUpgrade(Player buyer, Clan clan, TeamUpgrade upgrade) {
        if (buyer == null || clan == null || upgrade == null) return "Invalid upgrade.";
        if (upgrade == TeamUpgrade.EXPANDED_ROSTER_I || upgrade == TeamUpgrade.EXPANDED_ROSTER_II) {
            return "Rosters cap at 8 now. The Series slate is 4 from your 8.";
        }
        if (clan.getUpgradeLevel(upgrade) >= upgrade.getMaxLevel()) {
            return "That upgrade is already maxed.";
        }

        TeamUpgrade prereq = upgrade.getPrerequisite();
        if (prereq != null && !clan.hasUpgrade(prereq)) {
            return "Requires " + prereq.getDisplayName() + " first.";
        }

        int cost = getUpgradeCost(upgrade);
        TeamTokenManager tokens = plugin.getTeamTokenManager();
        if (tokens == null) return "Team Tokens are unavailable.";
        if (!tokens.canAfford(clan, cost)) {
            return "Need " + cost + " Team Tokens (have " + clan.getTeamTokens() + ").";
        }
        if (!tokens.spend(clan, cost, "upgrade-" + upgrade.getConfigKey(),
                buyer.getName(), upgrade.getDisplayName())) {
            return "Need " + cost + " Team Tokens (have " + clan.getTeamTokens() + ").";
        }

        int nextLevel = clan.getUpgradeLevel(upgrade) + 1;
        clan.setUpgradeLevel(upgrade, nextLevel);
        applyUpgradeEffect(clan, upgrade);
        saveClan(clan);

        if (plugin.getAccoladeManager() != null) {
            plugin.getAccoladeManager().onUpgradePurchased(clan, upgrade);
        }
        return null;
    }

    /** Applies the mechanical effect of owning an upgrade (idempotent). */
    public void applyUpgradeEffect(Clan clan, TeamUpgrade upgrade) {
        if (clan == null || upgrade == null) return;
        switch (upgrade) {
            case EXPANDED_ROSTER_I:
            case EXPANDED_ROSTER_II:
                applyRosterCap(clan);
                break;
            case VAULT_EXPANSION_I:
                clan.setVaultLevel(Math.max(clan.getVaultLevel(), 2));
                break;
            case VAULT_EXPANSION_II:
                clan.setVaultLevel(Math.max(clan.getVaultLevel(), 3));
                break;
            case VAULT_EXPANSION_III:
                clan.setVaultLevel(Math.max(clan.getVaultLevel(), 4));
                break;
            case BANK_STORAGE_I:
            case BANK_STORAGE_II:
            case BANK_STORAGE_III:
                // Capacity is derived live from owned bank-storage nodes.
                break;
            case MINT_PRESS:
            case OUTPOST_KEYS:
                if (plugin.getOutpostManager() != null) {
                    plugin.getOutpostManager().onYieldUpgradePurchased(clan, upgrade);
                }
                break;
            default:
                // Outpost / Forge Surplus nodes are checked live via clan.hasUpgrade(...).
                break;
        }
    }

    /**
     * Series era: rosters are hard-capped at 8. Expanded Roster (12/16) is
     * retired — the Series slate is 4 picked from a clan of 8. Clans that
     * still hold more than 8 members keep them, but cannot invite past 8.
     */
    public void applyRosterCap(Clan clan) {
        if (clan == null) return;
        clan.setMaxMembers(MAX_MEMBERS);
    }

    public void saveClan(Clan clan) {
        saveClan(clan, false);
    }

    /**
     * Coalesce kill/death writes to one Mongo snapshot per second so PvP kills
     * do not Gson-serialize the whole clan (vault + missions) on the tick.
     */
    public void saveClanDeferred(Clan clan) {
        if (plugin.isMongoWritesSuspended()) return;
        if (clan == null) return;
        deferredSaveIds.add(clan.getId());
    }

    private void flushDeferredSaves() {
        if (deferredSaveIds.isEmpty()) return;
        List<String> ids = new ArrayList<String>(deferredSaveIds);
        deferredSaveIds.removeAll(ids);
        for (int i = 0; i < ids.size(); i++) {
            Clan clan = clansById.get(ids.get(i));
            if (clan != null) saveClan(clan, false);
        }
    }

    /**
     * Persists a clan document. Async by default; pass {@code sync=true} on shutdown
     * so writes complete before Mongo is closed.
     */
    public void saveClan(Clan clan, boolean sync) {
        if (plugin.isMongoWritesSuspended()) return;
        if (clan == null) return;
        clan.saveVaultState();
        clan.touchPublicUpdatedAt();
        Document doc = Document.parse(gson.toJson(clan));
        doc.put("_id", clan.getId().toString());
        doc.put("nameLower", clan.getName() != null ? clan.getName().toLowerCase(Locale.ROOT) : "");
        doc.put("tagLower", clan.getTag().toLowerCase(Locale.ROOT));
        // vaultBase64 is transient — Gson omits it; write manually after saveVaultState().
        doc.put("vaultBase64", clan.getVaultBase64());

        final String clanId = clan.getId();
        final Document snapshot = doc;
        Runnable write = () -> {
            Object lock = clanSaveLocks.computeIfAbsent(clanId, k -> new Object());
            synchronized (lock) {
                plugin.getMongoManager().getClanCollection().replaceOne(
                        new Document("_id", clanId), snapshot, new ReplaceOptions().upsert(true));
            }
        };

        if (sync) {
            write.run();
            return;
        }
        CompletableFuture<Void> future = CompletableFuture.runAsync(write);
        pendingClanSaves.add(future);
        future.whenComplete((unused, ex) -> {
            pendingClanSaves.remove(future);
            if (ex != null) {
                plugin.getLogger().warning("[ClanManager] Failed to save clan " + clanId + ": " + ex.getMessage());
            }
        });
    }

    /** Flush all clans synchronously and await any in-flight async saves (shutdown). */
    public void shutdown() {
        if (deferredSaveTask != null) {
            deferredSaveTask.cancel();
            deferredSaveTask = null;
        }
        saveAll();
    }

    /** Flush all clans synchronously and await any in-flight async saves. */
    public void saveAll() {
        if (plugin.isMongoWritesSuspended()) return;
        deferredSaveIds.clear();
        for (Clan clan : clansById.values()) {
            saveClan(clan, true);
        }
        List<CompletableFuture<Void>> inflight;
        synchronized (pendingClanSaves) {
            inflight = new ArrayList<CompletableFuture<Void>>(pendingClanSaves);
        }
        if (!inflight.isEmpty()) {
            try {
                CompletableFuture.allOf(inflight.toArray(new CompletableFuture[0])).join();
            } catch (Exception e) {
                plugin.getLogger().warning("[ClanManager] Interrupted waiting for clan saves: " + e.getMessage());
            }
        }
    }

    /** Clears cached clans after a deliberate Mongo wipe (no save). */
    public void clearAllCachesForSeasonReset() {
        clansById.clear();
        clansByName.clear();
        playerClanCache.clear();
        pendingInvites.clear();
        topClans.clear();
        lastLeaderboardUpdate = 0L;
    }

    /**
     * After season wipe + Mongo leader-only insert: hydrate caches so leaders
     * keep their team shell without captains/members.
     */
    public void loadSeededClansAfterSeasonReset(List<Document> seeds) {
        if (seeds == null || seeds.isEmpty()) return;
        int loaded = 0;
        for (Document doc : seeds) {
            if (doc == null) continue;
            try {
                Clan clan = gson.fromJson(doc.toJson(), Clan.class);
                if (clan == null) continue;
                cacheClan(clan);
                loaded++;
            } catch (Exception e) {
                String id = doc.getString("_id");
                plugin.getLogger().warning("[ClanManager] Failed seeding clan "
                        + (id != null ? id : "<no-id>") + ": " + e.getMessage());
            }
        }
        updateLeaderboard();
        plugin.getLogger().info("[ClanManager] Re-seeded " + loaded + " leader-only clans for new season.");
    }

    /**
     * Snapshot every live clan as a leader-only Mongo doc (stats zeroed, members cut).
     * Call before wipe so teams carry into the next season.
     */
    public List<Document> snapshotLeaderOnlyClanDocuments() {
        List<Document> out = new ArrayList<Document>();
        for (Clan clan : clansById.values()) {
            if (clan == null || clan.getLeader() == null) continue;
            try {
                Document doc = Document.parse(gson.toJson(clan));
                doc.put("_id", clan.getId());
                doc.put("id", clan.getId());
                Document members = new Document();
                members.put(clan.getLeader().toString(), "LEADER");
                doc.put("members", members);
                doc.put("leader", clan.getLeader().toString());
                doc.put("kills", 0);
                doc.put("deaths", 0);
                doc.put("points", 0.0d);
                doc.put("weeklyPoints", 0.0d);
                doc.put("weeklyPointsEpochMs", 0L);
                doc.put("kothWins", 0);
                doc.put("balance", 0.0d);
                doc.put("strikes", 0);
                doc.put("logs", new ArrayList<String>());
                doc.put("pointHistory", new ArrayList<String>());
                doc.put("strikeRecords", new ArrayList<String>());
                doc.put("pendingRewards", new ArrayList<String>());
                doc.put("activeMissions", new ArrayList<Object>());
                doc.put("vaultBase64", null);
                doc.put("vaultLevel", 1);
                Document nameCache = new Document();
                String leaderName = clan.getCachedMemberName(clan.getLeader());
                if (leaderName == null || leaderName.isEmpty()) {
                    Player online = Bukkit.getPlayer(clan.getLeader());
                    if (online != null) leaderName = online.getName();
                }
                if (leaderName != null && !leaderName.isEmpty()) {
                    nameCache.put(clan.getLeader().toString(), leaderName);
                }
                doc.put("memberNameCache", nameCache);
                out.add(doc);
            } catch (Exception e) {
                plugin.getLogger().warning("[ClanManager] Leader-seed snapshot failed for "
                        + clan.getName() + ": " + e.getMessage());
            }
        }
        return out;
    }

    public Clan createClan(Player owner, String name) {
        if (clansByName.containsKey(name.toLowerCase())) return null;
        Clan clan = new Clan(name, owner.getUniqueId());
        String seed = name.toUpperCase(Locale.ROOT);
        if (seed.length() > 4) {
            seed = seed.substring(0, 4);
        }
        clan.setTag(seed);
        clan.setMaxMembers(MAX_MEMBERS);
        cacheClan(clan);
        recordPlayerClanJoin(owner.getUniqueId(), owner.getName(), clan);
        saveClan(clan);
        NametagHook.update(owner, clan);
        return clan;
    }

    public void disbandClan(Clan clan) {
        if (clan == null) return;

        // Series: disband/reform dodging voids the tag's week.
        if (plugin.getSeriesManager() != null) {
            plugin.getSeriesManager().onClanDisbanded(clan);
        }

        // ── 1. Pay back the team bank balance to the leader (or first online member) ──
        double balance = clan.getBalance();
        if (balance > 0) {
            UUID payoutUuid = clan.getLeader();
            Player payoutPlayer = payoutUuid != null ? Bukkit.getPlayer(payoutUuid) : null;
            if (payoutPlayer != null) {
                plugin.getEconomyManager().deposit(payoutPlayer, balance);
                payoutPlayer.sendMessage(ChatColor.GOLD + "You received " + ChatColor.GREEN + "$" + String.format("%,.2f", balance)
                        + ChatColor.GOLD + " from your disbanded team bank.");
            } else if (payoutUuid != null) {
                // Offline leader — pay the Vault OfflinePlayer account.
                plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(payoutUuid), balance);
            }
            // Zero out so a reload of the cached object doesn't "remember" it.
            clan.withdraw(balance, "disband-payout");
        }

        // ── 2. Dump vault items to onlinemembers / pending rewards queue ──
        try {
            org.bukkit.inventory.Inventory vault = clan.getVault();
            List<Player> online = clan.getOnlineMembers();
            int dropIdx = 0;
            for (org.bukkit.inventory.ItemStack item : vault.getContents()) {
                if (item == null || item.getType() == org.bukkit.Material.AIR) continue;
                if (!online.isEmpty()) {
                    Player target = online.get(dropIdx++ % online.size());
                    Map<Integer, org.bukkit.inventory.ItemStack> leftover = target.getInventory().addItem(item);
                    for (org.bukkit.inventory.ItemStack left : leftover.values()) {
                        target.getWorld().dropItemNaturally(target.getLocation(), left);
                    }
                } else {
                    // No one online — queue as pending reward so members get it on next login.
                    clan.addPendingReward(item);
                }
            }
            vault.clear();
        } catch (Exception e) {
            plugin.getLogger().warning("[ClanManager] Vault dump failed on disband for "
                    + clan.getName() + ": " + e.getMessage());
        }

        // ── 3. Release any outposts owned by this clan ────────────────────
        if (plugin.getOutpostManager() != null) {
            plugin.getOutpostManager().handleClanDisband(clan);
        }

        // ── 4. Remove from caches ──────────────────────────────────────────
        List<UUID> memberIds = new ArrayList<UUID>(clan.getMembers().keySet());
        for (int i = 0; i < memberIds.size(); i++) {
            UUID uuid = memberIds.get(i);
            recordPlayerClanLeave(uuid, clan);
            playerClanCache.remove(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) NametagHook.update(p, (Clan) null);
        }
        clansById.remove(clan.getId());
        clansByName.remove(clan.getName().toLowerCase());

        // ── 5. Finally delete the Mongo doc ────────────────────────────────
        CompletableFuture.runAsync(() -> plugin.getMongoManager().getClanCollection().deleteOne(new Document("_id", clan.getId().toString())));
    }

    public void updateLeaderboard() {
        this.topClans = clansById.values().stream()
                .sorted(Comparator.comparingDouble(this::getEffectivePoints).reversed())
                .limit(10)
                .collect(Collectors.toList());
        TeamSprintManager sprint = plugin.getTeamSprintManager();
        if (sprint != null) {
            for (Clan clan : clansById.values()) {
                sprint.ensureClanWeekCurrent(clan);
            }
        }
        this.topWeeklyClans = clansById.values().stream()
                .sorted(Comparator.comparingDouble(this::getEffectiveWeeklyPoints).reversed())
                .limit(10)
                .collect(Collectors.toList());
        lastLeaderboardUpdate = System.currentTimeMillis();
    }

    public List<Clan> getTopClans() {
        if (System.currentTimeMillis() - lastLeaderboardUpdate > 120000) updateLeaderboard();
        return topClans;
    }

    public List<Clan> getTopWeeklyClans() {
        if (System.currentTimeMillis() - lastLeaderboardUpdate > 120000) updateLeaderboard();
        return topWeeklyClans;
    }

    public Collection<Clan> getAllClans() { return clansById.values(); }
    public Clan getClanByPlayer(UUID uuid) { return playerClanCache.get(uuid); }
    public Clan getClanByPlayer(Player p) { return getClanByPlayer(p.getUniqueId()); }
    public Clan getClanByName(String name) { return clansByName.get(name.toLowerCase()); }
    public Clan getClanById(UUID id) {
        if (id == null) return null;
        return clansById.get(id.toString()); // ← was missing .toString()
    }
    // WRONG — clansById IS keyed by id string, no loop needed
    public Clan getClanById(String id) {
        if (id == null) return null;
        return clansById.get(id); // O(1) direct lookup
    }


    /** Costs $5,000 from team bank. Returns false if already unlocked or insufficient funds. */
    public static final int NAMETAG_COLOR_COST = 5_000;
    /** Ordered list of colour codes available for purchase / cycling. */
    private static final String[] NAMETAG_COLOR_CYCLE = {"6", "c", "a", "b", "d", "e", "9", "f"};

    public boolean purchaseNametagColor(Player p, Clan clan) {
        if (clan.getNametagColorCode() != null) {
            // Already purchased — cycle to next colour free
            String current = clan.getNametagColorCode();
            int idx = 0;
            for (int i = 0; i < NAMETAG_COLOR_CYCLE.length; i++) {
                if (NAMETAG_COLOR_CYCLE[i].equals(current)) { idx = i; break; }
            }
            String next = NAMETAG_COLOR_CYCLE[(idx + 1) % NAMETAG_COLOR_CYCLE.length];
            clan.setNametagColorCode(next);
            saveClan(clan);
            refreshClanTAB(clan);
            return true;
        }
        if (clan.getBalance() < NAMETAG_COLOR_COST) return false;
        clan.withdraw(NAMETAG_COLOR_COST, p.getName() + " [nametag color]");
        clan.setNametagColorCode(NAMETAG_COLOR_CYCLE[0]); // default: gold
        saveClan(clan);
        refreshClanTAB(clan);
        return true;
    }

    private void refreshClanTAB(Clan clan) {
        for (UUID memberId : clan.getMembers().keySet()) {
            Player online = Bukkit.getPlayer(memberId);
            if (online != null) {
                NametagHook.update(online, clan);
            }
        }
    }

    public boolean renameClan(Clan clan, String newName) {
        if (clansByName.containsKey(newName.toLowerCase())) return false;
        clansByName.remove(clan.getName().toLowerCase());
        clan.setName(newName);
        clansByName.put(newName.toLowerCase(), clan);
        saveClan(clan);
        return true;
    }

    public void transferLeadership(Clan clan, UUID newLeaderUUID) {
        UUID oldLeader = clan.getLeader();
        clan.getMembers().put(oldLeader, ClanRole.CAPTAIN);
        clan.getMembers().put(newLeaderUUID, ClanRole.LEADER);
        clan.setLeader(newLeaderUUID);
        saveClan(clan);
        refreshClanTAB(clan);
    }

    public void awardKothWin(Clan clan) {
        clan.addKothWin();
        modifyCompetitivePoints(clan, 50, false, "koth-win", "system", "legacy koth win bonus");
    }

    public int getStrikeMax() {
        return Math.max(1, plugin.getConfig().getInt("clans.strikes.max", 3));
    }

    public int getStrikeDisbandAt() {
        return Math.max(1, plugin.getConfig().getInt("clans.strikes.disband-at", getStrikeMax()));
    }

    public int getStrikePenaltyPercent(int strikeNumber) {
        if (strikeNumber <= 0) return 0;
        List<Integer> penalties = plugin.getConfig().getIntegerList("clans.strikes.penalties");
        if (penalties == null || penalties.isEmpty()) {
            if (strikeNumber == 1) return 20;
            if (strikeNumber == 2) return 40;
            return 0;
        }
        int idx = strikeNumber - 1;
        if (idx < penalties.size()) return Math.max(0, penalties.get(idx));
        return Math.max(0, penalties.get(penalties.size() - 1));
    }

    /**
     * Standing board tax for the clan's current strike count.
     * Strike 1 = 20%, strike 2 = 40% (not stacked). Zero strikes = 0.
     */
    public int getActiveStrikePenaltyPercent(Clan clan) {
        if (clan == null || clan.getStrikes() <= 0) return 0;
        return getStrikePenaltyPercent(clan.getStrikes());
    }

    /** Gross stored points with the standing strike tax applied. Used for rank and player-facing totals. */
    public double getEffectivePoints(Clan clan) {
        if (clan == null) return 0;
        return applyStandingStrikeTax(clan, clan.getPoints());
    }

    /** Weekly sprint points with the same standing strike tax. */
    public double getEffectiveWeeklyPoints(Clan clan) {
        if (clan == null) return 0;
        TeamSprintManager sprint = plugin.getTeamSprintManager();
        double weekly = sprint != null ? sprint.currentWeeklyPoints(clan) : clan.getWeeklyPoints();
        return applyStandingStrikeTax(clan, weekly);
    }

    public double applyStandingStrikeTax(Clan clan, double gross) {
        if (gross <= 0) return 0;
        int percent = getActiveStrikePenaltyPercent(clan);
        if (percent <= 0) return gross;
        return gross * (1.0 - percent / 100.0);
    }

    /** Amount currently hidden from the board (earned − displayed). */
    public double getStandingStrikeWithheld(Clan clan) {
        if (clan == null) return 0;
        return Math.max(0D, clan.getPoints() - getEffectivePoints(clan));
    }

    /** Player-facing total, with a strike-tax suffix when the clan is struck. */
    public String formatBoardPoints(Clan clan) {
        String board = formatClanPoints(getEffectivePoints(clan));
        int pct = getActiveStrikePenaltyPercent(clan);
        if (pct <= 0) return board;
        return board + " (-" + pct + "%)";
    }

    /**
     * Refunds one-shot {@code strike-penalty} cuts so earned totals are whole again.
     * The standing tax then applies on display. Safe to run once per clan (schema v5).
     */
    private void restoreOneShotStrikePenalties(Clan clan) {
        if (clan == null || clan.getPointHistory() == null || clan.getPointHistory().isEmpty()) return;
        double refund = 0;
        double weeklyRefund = 0;
        long weekEpoch = clan.getWeeklyPointsEpochMs();
        for (String entry : clan.getPointHistory()) {
            String[] parts = Clan.parsePointHistoryEntry(entry);
            if (parts == null || parts.length < 4) continue;
            if (!"strike-penalty".equalsIgnoreCase(parts[1])) continue;
            double applied;
            try {
                applied = Double.parseDouble(parts[3]);
            } catch (NumberFormatException ex) {
                continue;
            }
            if (applied >= 0) continue;
            double abs = -applied;
            refund += abs;
            try {
                long ts = Long.parseLong(parts[0]);
                if (weekEpoch > 0L && ts >= weekEpoch) {
                    weeklyRefund += abs;
                }
            } catch (NumberFormatException ignored) {
                // history timestamp unreadable — season total still restored
            }
        }
        if (refund <= 0) return;
        clan.setPoints(clan.getPoints() + refund);
        if (weeklyRefund > 0) {
            clan.setWeeklyPoints(clan.getWeeklyPoints() + weeklyRefund);
        }
        clan.addPointHistoryEntry("strike-penalty-restore", refund, refund, "system",
                "restore one-shot strike cut for standing tax", getPointHistoryLimit());
        plugin.getLogger().info("[ClanManager] Restored " + formatClanPoints(refund)
                + " one-shot strike points to '" + clan.getName() + "' (standing tax now applies on the board).");
    }

    /** Result of {@link #issueStrike(Player, Clan, String)} for staff feedback. */
    public static final class StrikeIssueResult {
        private final int currentStrikes;
        private final int strikeMax;
        private final boolean disbanded;
        private final double penalty;
        private final int penaltyPercent;

        public StrikeIssueResult(int currentStrikes, int strikeMax, boolean disbanded,
                                 double penalty, int penaltyPercent) {
            this.currentStrikes = currentStrikes;
            this.strikeMax = strikeMax;
            this.disbanded = disbanded;
            this.penalty = penalty;
            this.penaltyPercent = penaltyPercent;
        }

        public int getCurrentStrikes() { return currentStrikes; }
        public int getStrikeMax() { return strikeMax; }
        public boolean isDisbanded() { return disbanded; }
        public double getPenalty() { return penalty; }
        public int getPenaltyPercent() { return penaltyPercent; }
    }

    /**
     * Issues a team strike: public announce, member follow-up, standing point tax or force-disband.
     * Stored (earned) points are not mutated — the board shows earned minus the strike percent.
     */
    public StrikeIssueResult issueStrike(Player staff, Clan clan, String reason) {
        return issueStrike(staff != null ? staff.getName() : "Apex", clan, reason, reason);
    }

    public StrikeIssueResult issueStrike(String issuerName, Clan clan, String reason) {
        return issueStrike(issuerName, clan, reason, reason);
    }

    public StrikeIssueResult issueStrike(String issuerName, Clan clan, String storedReason, String announceReason) {
        if (clan == null) {
            return new StrikeIssueResult(0, getStrikeMax(), false, 0, 0);
        }
        String issuer = (issuerName == null || issuerName.trim().isEmpty()) ? "Apex" : issuerName.trim();
        String stored = storedReason != null ? storedReason : "No reason";
        String announced = announceReason != null && !announceReason.trim().isEmpty() ? announceReason : stored;
        clan.addStrike(stored, issuer);
        int currentStrikes = clan.getStrikes();
        int strikeMax = getStrikeMax();
        int disbandAt = getStrikeDisbandAt();

        LogUtil.logAdminAction(issuer, "clan strike", clan.getName() + " (" + stored + ")");

        if (currentStrikes >= disbandAt) {
            notifyMembersOfStrike(clan, announced, currentStrikes, strikeMax, disbandAt, issuer);
            broadcastStrikeDisband(clan, announced, disbandAt);
            disbandClan(clan);
            return new StrikeIssueResult(currentStrikes, strikeMax, true, 0, 0);
        }

        int penaltyPercent = getStrikePenaltyPercent(currentStrikes);
        double withheld = getStandingStrikeWithheld(clan);
        broadcastStrikeAnnounce(clan, announced, currentStrikes, strikeMax, penaltyPercent);
        notifyMembersOfStrike(clan, announced, currentStrikes, strikeMax, disbandAt, issuer);
        saveClan(clan);
        updateLeaderboard();
        return new StrikeIssueResult(currentStrikes, strikeMax, false, withheld, penaltyPercent);
    }

    private void notifyMembersOfStrike(Clan clan, String reason, int currentStrikes, int strikeMax,
                                       int disbandAt, String staffName) {
        for (Player member : clan.getOnlineMembers()) {
            member.sendMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD + "⚠ CLAN STRIKE RECEIVED ⚠");
            member.sendMessage(ChatColor.RED + "Your team has received a strike from " + staffName + ".");
            member.sendMessage(ChatColor.RED + "Reason: " + ChatColor.GRAY + reason);
            member.sendMessage(ChatColor.RED + "Current Strikes: " + ChatColor.YELLOW + currentStrikes + "/" + strikeMax);
            int tax = getActiveStrikePenaltyPercent(clan);
            if (tax > 0 && currentStrikes < disbandAt) {
                member.sendMessage(ChatColor.RED + "Standing penalty: " + ChatColor.YELLOW + "-" + tax + "% Team Points"
                        + ChatColor.GRAY + " (board " + formatClanPoints(getEffectivePoints(clan))
                        + " of " + formatClanPoints(clan.getPoints()) + " earned).");
            }
            if (currentStrikes >= disbandAt) {
                member.sendMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD + "YOUR CLAN IS BEING DISBANDED.");
            }
            member.playSound(member.getLocation(), org.bukkit.Sound.WITHER_DEATH, 1f, 1f);
        }
    }

    private void broadcastStrikeAnnounce(Clan clan, String reason, int strikes, int max, int penaltyPercent) {
        if (!strikeAnnounceEnabled) return;
        ApexTheme.announceTeamStrike(clan.getName(), strikes, max, reason, penaltyPercent);
    }

    private void broadcastStrikeDisband(Clan clan, String reason, int max) {
        if (!strikeAnnounceEnabled) return;
        ApexTheme.announceTeamDisbanded(clan.getName(), max, reason);
    }

    public void invitePlayer(UUID uuid, Clan clan) { pendingInvites.computeIfAbsent(uuid, k -> new HashSet<>()).add(clan.getId()); }
    public boolean hasInvite(UUID uuid, Clan clan) { return pendingInvites.containsKey(uuid) && pendingInvites.get(uuid).contains(clan.getId()); }
    public void joinClan(Player p, Clan clan) {
        clan.addMember(p.getUniqueId());
        clan.cacheMemberName(p.getUniqueId(), p.getName());
        playerClanCache.put(p.getUniqueId(), clan);
        recordPlayerClanJoin(p.getUniqueId(), p.getName(), clan);
        saveClan(clan);
        NametagHook.update(p, clan);
    }
    public void leaveClan(Player p, Clan clan) {
        recordPlayerClanLeave(p.getUniqueId(), clan);
        clan.removeMember(p.getUniqueId());
        playerClanCache.remove(p.getUniqueId());
        saveClan(clan);
        NametagHook.update(p, (Clan) null);
    }
    /**
     * Removes a member from the clan. Refuses to kick the leader — transfer
     * leadership first so the team is never orphaned.
     * @return true if the member was removed
     */
    public boolean kickMember(UUID uuid, Clan clan) {
        if (clan == null || uuid == null) return false;
        if (clan.isLeader(uuid)) return false;
        recordPlayerClanLeave(uuid, clan);
        clan.removeMember(uuid);
        playerClanCache.remove(uuid);
        saveClan(clan);
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) NametagHook.update(p, (Clan) null);
        return true;
    }

    public boolean isCheatRejoinLocked(UUID uuid, Clan clan) {
        if (uuid == null || clan == null) return false;
        PlayerData data = getPlayerData(uuid, null);
        return data != null && data.isCheatRejoinLocked(clan.getId());
    }

    public boolean isCheatRejoinLocked(UUID uuid, String clanId) {
        if (uuid == null || clanId == null) return false;
        PlayerData data = getPlayerData(uuid, null);
        return data != null && data.isCheatRejoinLocked(clanId);
    }

    /**
     * Staff: clear season rejoin lock after a cheat jail.
     * @return number of locks removed
     */
    public int unlockCheatRejoin(UUID uuid, Clan clan) {
        PlayerData data = getPlayerData(uuid, null);
        if (data == null) return 0;
        int removed = 0;
        if (clan != null) {
            if (data.removeCheatRejoinLock(clan.getId())) removed++;
        } else {
            removed = data.getCheatRejoinLockClanIds().size();
            data.clearCheatRejoinLocks();
        }
        data.setLastCheatBanClanId(null);
        data.setLastCheatBanIssuedStrike(false);
        savePlayerData(data);
        return removed;
    }

    public void ensureOpenClanStint(Player player) {
        if (player == null) return;
        Clan clan = getClanByPlayer(player);
        if (clan == null) return;
        PlayerData data = getPlayerData(player.getUniqueId(), player.getName());
        if (data == null) return;
        data.ensureOpenClanStint(clan.getId(), clan.getMemberJoinedAt(player.getUniqueId()));
        savePlayerData(data);
    }

    /**
     * First attributed cheat jail: strike the last real team, boot, season lock.
     * Same player does not eat a second strike on that tag.
     */
    public void onCheatBan(UUID uuid, String playerName, String reason) {
        if (uuid == null) return;
        if (!plugin.getConfig().getBoolean("clans.strikes.auto-on-ban.enabled", true)) return;
        if (!isAutoStrikeBanReason(reason)) return;

        PlayerData data = getPlayerData(uuid, playerName);
        Clan clan = resolveCheatBanClan(uuid, data);
        if (clan == null) return;

        String clanId = clan.getId();
        if (playerName != null) clan.cacheMemberName(uuid, playerName);
        boolean already = clan.hasAutoCheatStrike(uuid)
                && plugin.getConfig().getBoolean("clans.strikes.auto-on-ban.once-per-player", true);
        boolean issuedStrike = false;
        if (!already) {
            String display = cheatStrikeDisplayReason(reason, playerName);
            String stored = display + " " + uuid.toString();
            clan.markAutoCheatStrike(uuid);
            StrikeIssueResult result = issueStrike("Apex", clan, stored, display);
            issuedStrike = true;
            notifyStaffCheatStrike(clan.getName(), display, issuedStrike, already);
            if (result.isDisbanded()) {
                applyCheatRejoinLock(data, clanId, true);
                return;
            }
            clan = getClanById(clanId);
        }
        if (clan != null && clan.getMembers().containsKey(uuid)) {
            bootAfterCheatBan(clan, uuid);
        }
        applyCheatRejoinLock(data, clanId, issuedStrike);
        if (already) {
            notifyStaffCheatStrike(clan != null ? clan.getName() : clanId, playerName, false, true);
        }
    }

    /** {@code /unban -f} — drop the auto-strike from that ban if we issued one. */
    public void onFalseCheatUnban(UUID uuid, String playerName) {
        if (uuid == null) return;
        if (!plugin.getConfig().getBoolean("clans.strikes.auto-on-ban.reverse-on-false-unban", true)) {
            return;
        }
        PlayerData data = getPlayerData(uuid, playerName);
        if (data == null) return;
        String clanId = data.getLastCheatBanClanId();
        boolean issued = data.isLastCheatBanIssuedStrike();
        if (clanId != null) {
            data.removeCheatRejoinLock(clanId);
            Clan clan = getClanById(clanId);
            if (issued && clan != null) {
                clan.unmarkAutoCheatStrike(uuid);
                boolean removed = clan.removeStrikeRecordContaining(uuid.toString());
                if (!removed && playerName != null) {
                    clan.removeStrikeRecordContaining("(" + playerName + ")");
                }
                saveClan(clan);
                updateLeaderboard();
            }
        }
        data.setLastCheatBanClanId(null);
        data.setLastCheatBanIssuedStrike(false);
        savePlayerData(data);
    }

    public boolean isAutoStrikeBanReason(String reason) {
        if (reason == null || reason.trim().isEmpty()) return false;
        List<String> categories = plugin.getConfig().getStringList("clans.strikes.auto-on-ban.categories");
        if (categories == null || categories.isEmpty()) {
            categories = Arrays.asList("Cheating", "Exploiting", "Refusing SS", "Botting", "Combat Cheating");
        }
        String parsed = reason;
        int cut = reason.indexOf(" (");
        if (cut > 0) parsed = reason.substring(0, cut);
        String parsedLower = parsed.toLowerCase(Locale.ROOT);
        String reasonLower = reason.toLowerCase(Locale.ROOT);
        for (int i = 0; i < categories.size(); i++) {
            String cat = categories.get(i);
            if (cat == null || cat.trim().isEmpty()) continue;
            String want = cat.trim();
            if (parsed.equalsIgnoreCase(want) || reason.regionMatches(true, 0, want, 0, want.length())) {
                return true;
            }
            if (want.length() >= 6 && parsedLower.contains(want.toLowerCase(Locale.ROOT))) {
                return true;
            }
            if (want.equalsIgnoreCase("Cheating") && reasonLower.contains("cheating")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Staff {@code /team admin strike} for a cheat reason after auto already
     * hit this tag for that player, or a generic cheat reason on a tag that
     * already ate a cheat-jail strike this season.
     */
    public boolean isDuplicateCheatStaffStrike(Clan clan, String reason) {
        if (clan == null || !isAutoStrikeBanReason(reason)) return false;
        List<String> ids = clan.getAutoCheatStrikeUuids();
        if (ids == null || ids.isEmpty()) return false;
        String lower = reason.toLowerCase(Locale.ROOT);
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            if (id != null && lower.contains(id.toLowerCase(Locale.ROOT))) return true;
            try {
                UUID uuid = UUID.fromString(id);
                String cached = clan.getCachedMemberName(uuid);
                if (cached != null && lower.contains(cached.toLowerCase(Locale.ROOT))) return true;
            } catch (IllegalArgumentException ignored) {
            }
        }
        String parsed = reason;
        int cut = reason.indexOf(" (");
        if (cut > 0) parsed = reason.substring(0, cut);
        String trimmed = parsed.trim();
        return trimmed.equalsIgnoreCase("Cheating")
                || trimmed.equalsIgnoreCase("Combat Cheating")
                || trimmed.equalsIgnoreCase("Exploiting")
                || trimmed.equalsIgnoreCase("Refusing SS")
                || trimmed.equalsIgnoreCase("Botting");
    }

    private void notifyStaffCheatStrike(String clanName, String display, boolean issued, boolean already) {
        String tag = clanName != null ? clanName : "that team";
        String line;
        if (already) {
            line = ChatUtil.color("&7Teams &8» &e" + tag
                    + " &7already has a cheat strike for this player. Don't add another.");
        } else if (issued) {
            line = ChatUtil.color("&7Teams &8» &e" + tag
                    + " &7auto-struck &8· &f" + display
                    + "&7. Don't /team admin strike them for this jail.");
        } else {
            return;
        }
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("apex.staff") || staff.hasPermission("apex.admin")) {
                staff.sendMessage(line);
            }
        }
    }

    private String cheatStrikeDisplayReason(String reason, String playerName) {
        String who = playerName != null && !playerName.trim().isEmpty() ? playerName.trim() : "Unknown";
        String cat = "Cheating";
        if (reason != null) {
            int cut = reason.indexOf(" (");
            String parsed = cut > 0 ? reason.substring(0, cut) : reason;
            if (parsed != null && !parsed.trim().isEmpty()) cat = parsed.trim();
        }
        return cat + " (" + who + ")";
    }

    private Clan resolveCheatBanClan(UUID uuid, PlayerData data) {
        long minTenureMs = Math.max(0, plugin.getConfig().getInt("clans.strikes.auto-on-ban.min-tenure-hours", 1))
                * 3600_000L;
        long lookbackMs = Math.max(1, plugin.getConfig().getInt("clans.strikes.auto-on-ban.lookback-days", 7))
                * 24L * 3600_000L;
        long now = System.currentTimeMillis();

        Clan current = findClanContaining(uuid);
        if (current != null) {
            long joined = current.getMemberJoinedAt(uuid);
            long tenure = joined > 0L ? now - joined : minTenureMs;
            if (tenure >= minTenureMs) return current;
            Clan previous = findLookbackCheatClan(uuid, data, current, now, minTenureMs, lookbackMs);
            if (previous != null) return previous;
            return current;
        }
        return findLookbackCheatClan(uuid, data, null, now, minTenureMs, lookbackMs);
    }

    /** Online/offline roster lookup. Cache first, then scan loaded clans. */
    private Clan findClanContaining(UUID uuid) {
        if (uuid == null) return null;
        Clan cached = playerClanCache.get(uuid);
        if (cached != null && cached.getMembers() != null && cached.getMembers().containsKey(uuid)) {
            return cached;
        }
        for (Clan clan : clansById.values()) {
            if (clan != null && clan.getMembers() != null && clan.getMembers().containsKey(uuid)) {
                playerClanCache.put(uuid, clan);
                return clan;
            }
        }
        return null;
    }

    private Clan findLookbackCheatClan(UUID uuid, PlayerData data, Clan skip,
                                       long now, long minTenureMs, long lookbackMs) {
        if (data == null) return null;
        String skipId = skip != null ? skip.getId() : null;
        List<ClanStint> stints = data.getClanStints();
        for (int i = stints.size() - 1; i >= 0; i--) {
            ClanStint stint = stints.get(i);
            if (stint == null || stint.getClanId() == null) continue;
            if (skipId != null && skipId.equals(stint.getClanId())) continue;
            if (!stint.isOpen() && now - stint.getLeftAt() > lookbackMs) continue;
            if (stint.getJoinedAt() > 0L && stint.tenureMs(now) < minTenureMs) continue;
            Clan found = getClanById(stint.getClanId());
            if (found != null) return found;
        }
        return null;
    }

    private void bootAfterCheatBan(Clan clan, UUID uuid) {
        if (clan == null || uuid == null) return;
        if (!clan.getMembers().containsKey(uuid)) return;
        if (!plugin.getConfig().getBoolean("clans.strikes.auto-on-ban.force-remove", true)) return;
        if (clan.isLeader(uuid)) {
            UUID successor = pickLeadershipSuccessor(clan, uuid);
            if (successor == null) return;
            transferLeadership(clan, successor);
        }
        kickMember(uuid, clan);
    }

    private UUID pickLeadershipSuccessor(Clan clan, UUID exclude) {
        UUID bestCaptain = null;
        long bestCaptainJoined = Long.MAX_VALUE;
        UUID bestMember = null;
        long bestMemberJoined = Long.MAX_VALUE;
        for (Map.Entry<UUID, ClanRole> entry : clan.getMembers().entrySet()) {
            UUID id = entry.getKey();
            if (id == null || id.equals(exclude)) continue;
            long joined = clan.getMemberJoinedAt(id);
            if (joined <= 0L) joined = 0L;
            if (entry.getValue() == ClanRole.CAPTAIN) {
                if (joined < bestCaptainJoined) {
                    bestCaptainJoined = joined;
                    bestCaptain = id;
                }
            } else if (joined < bestMemberJoined) {
                bestMemberJoined = joined;
                bestMember = id;
            }
        }
        return bestCaptain != null ? bestCaptain : bestMember;
    }

    private void applyCheatRejoinLock(PlayerData data, String clanId, boolean issuedStrike) {
        if (data == null || clanId == null) return;
        data.addCheatRejoinLock(clanId);
        data.setLastCheatBanClanId(clanId);
        data.setLastCheatBanIssuedStrike(issuedStrike);
        savePlayerData(data);
    }

    private void recordPlayerClanJoin(UUID uuid, String name, Clan clan) {
        if (uuid == null || clan == null) return;
        PlayerData data = getPlayerData(uuid, name);
        if (data == null) return;
        data.recordClanJoin(clan.getId(), clan.getMemberJoinedAt(uuid));
        savePlayerData(data);
    }

    private void recordPlayerClanLeave(UUID uuid, Clan clan) {
        if (uuid == null || clan == null) return;
        long joined = clan.getMemberJoinedAt(uuid);
        PlayerData data = getPlayerData(uuid, clan.getCachedMemberName(uuid));
        if (data == null) return;
        data.recordClanLeave(clan.getId(), joined);
        savePlayerData(data);
    }

    private PlayerData getPlayerData(UUID uuid, String fallbackName) {
        if (uuid == null || plugin.getPlayerDataManager() == null) return null;
        PlayerData cached = plugin.getPlayerDataManager().getData(uuid);
        if (cached != null) return cached;
        String name = fallbackName;
        if (name == null || name.trim().isEmpty()) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) name = online.getName();
        }
        return plugin.getPlayerDataManager().getOrLoadData(uuid, name);
    }

    private void savePlayerData(PlayerData data) {
        if (data == null || plugin.getPlayerDataManager() == null) return;
        plugin.getPlayerDataManager().saveDataDirectly(data, false);
    }

    public int getPointHistoryLimit() {
        return Math.max(50, plugin.getConfig().getInt("clan-points.history-limit", 200));
    }

    /**
     * Series era: Team Points are retired as a scoreboard. FFA loops pay loot,
     * keys and store credit; the only team ladder is Series. Gameplay sources
     * are hard-gated here so no event, boss, hill, or wager can move the old
     * board. Staff {@code admin-*} sources still work for legacy cleanup.
     */
    public boolean isTeamPointsEnabled() {
        return plugin.getConfig().getBoolean("team-points.enabled", false);
    }

    /**
     * Single audited entry point for all clan competitive point changes.
     * @return amount actually applied after outpost multiplier
     */
    public double modifyCompetitivePoints(Clan clan, double baseAmount, boolean applyMultiplier,
                                          String source, String playerName, String detail) {
        if (clan == null || baseAmount == 0) return 0;
        if (!isTeamPointsEnabled() && (source == null || !source.startsWith("admin"))) {
            return 0;
        }
        double finalPoints = baseAmount;
        if (applyMultiplier && plugin.getOutpostManager() != null) {
            double boost = plugin.getOutpostManager().getPointsBoost(clan);
            if (boost > 0) finalPoints *= (1.0 + boost / 100.0);
        }
        // Team Point Booster: hills / PvE, never Ranked chips (source wager-*).
        boolean wagerChip = source != null && source.startsWith("wager-");
        if (finalPoints > 0 && !wagerChip && plugin.getClanBoosterManager() != null) {
            finalPoints *= plugin.getClanBoosterManager().getPointsMultiplier(clan);
        }
        double before = clan.getPoints();
        double after = before + finalPoints;
        if (after < 0) {
            finalPoints = -before;
            after = 0;
        }
        clan.setPoints(after);

        // Mirror contested sources onto this week's board. Season totals still get everything.
        TeamSprintManager sprint = plugin.getTeamSprintManager();
        if (sprint != null) {
            sprint.ensureClanWeekCurrent(clan);
            if (sprint.isSprintActive() && finalPoints != 0 && countsTowardWeekly(source)) {
                double weeklyAfter = clan.getWeeklyPoints() + finalPoints;
                if (weeklyAfter < 0) weeklyAfter = 0;
                clan.setWeeklyPoints(weeklyAfter);
            }
        }

        clan.addPointHistoryEntry(source, baseAmount, finalPoints, playerName, detail, getPointHistoryLimit());
        LogUtil.logClanPoints(clan.getName(), source, baseAmount, finalPoints, playerName, detail);
        saveClan(clan);
        updateLeaderboard();
        return finalPoints;
    }

    /**
     * Weekly $ follows contested map score. Season totals still count every source.
     */
    boolean countsTowardWeekly(String source) {
        if (source == null || source.isEmpty()) return false;
        List<String> prefixes = plugin.getConfig().getStringList("team-sprints.weekly-sources");
        if (prefixes == null || prefixes.isEmpty()) {
            prefixes = Arrays.asList(
                    "koth-", "citadel-", "clash-", "hardpoint-", "dtc-",
                    "boss-", "bloodbath", "target-event", "locked-airdrop", "clanwar-", "well-",
                    "minigame-win");
        }
        String lower = source.toLowerCase(Locale.ROOT);
        for (String raw : prefixes) {
            if (raw == null || raw.trim().isEmpty()) continue;
            String prefix = raw.trim().toLowerCase(Locale.ROOT);
            if (lower.equals(prefix) || lower.startsWith(prefix)) return true;
        }
        return false;
    }

    /** @deprecated Use {@link #modifyCompetitivePoints} with source metadata. */
    @Deprecated
    public double addCompetitivePoints(Clan clan, double points, boolean applyMultiplier) {
        return modifyCompetitivePoints(clan, points, applyMultiplier, "legacy", "system", "");
    }

    /**
     * Reads {@code clan-points.<key>} from config (e.g. {@code fishing-catch}).
     * Series era: returns 0 while Team Points are retired so events neither
     * award nor advertise "+N Team Points" lines.
     */
    public double getConfiguredClanPoints(String configKey) {
        if (!isTeamPointsEnabled()) return 0;
        return plugin.getConfig().getDouble("clan-points." + configKey, 0);
    }

    /**
     * Awards team points to the player's clan from config. Returns amount actually applied (after outpost boost).
     */
    public double awardClanPoints(Player player, String configKey, boolean applyMultiplier) {
        return awardClanPoints(player, getConfiguredClanPoints(configKey), applyMultiplier, false, configKey);
    }

    /**
     * Rolls {@code clan-points-chance.<key>} (default 1.0); on success awards {@code clan-points.<key>}.
     */
    public double maybeAwardClanPoints(Player player, String configKey, boolean applyMultiplier) {
        double chance = plugin.getConfig().getDouble("clan-points-chance." + configKey, 1.0);
        if (chance <= 0 || ThreadLocalRandom.current().nextDouble() >= chance) return 0;
        return awardClanPoints(player, configKey, applyMultiplier);
    }

    public double awardClanPoints(Player player, double amount, boolean applyMultiplier, boolean notifyPlayer) {
        return awardClanPoints(player, amount, applyMultiplier, notifyPlayer, "manual");
    }

    public double awardClanPoints(Player player, double amount, boolean applyMultiplier, boolean notifyPlayer, String source) {
        if (player == null || amount <= 0) return 0;
        Clan clan = getClanByPlayer(player);
        if (clan == null) return 0;
        double applied = modifyCompetitivePoints(clan, amount, applyMultiplier, source, player.getName(), "");
        if (notifyPlayer && applied > 0) {
            TitleUtils.sendActionBar(player, ChatUtil.color("&6+" + formatClanPoints(applied) + " Team Points"));
        }
        return applied;
    }

    /**
     * Admin bank balance edits with audit logging.
     * @param action add, remove, or set
     */
    public void modifyBankBalance(Clan clan, String action, double amount, String staffName) {
        if (clan == null || action == null) return;
        String lower = action.toLowerCase();
        if ("set".equals(lower)) {
            clan.adminSetBalance(amount, staffName);
        } else if ("add".equals(lower)) {
            clan.adminModifyBalance(amount, "add", staffName);
        } else if ("remove".equals(lower)) {
            clan.adminModifyBalance(-amount, "remove", staffName);
        } else {
            return;
        }
        saveClan(clan);
    }

    /** Totals applied team points grouped by source key. */
    public Map<String, Double> summarizePointHistory(Clan clan) {
        Map<String, Double> totals = new LinkedHashMap<>();
        if (clan == null || clan.getPointHistory() == null) return totals;
        for (String entry : clan.getPointHistory()) {
            String[] parts = Clan.parsePointHistoryEntry(entry);
            if (parts == null || parts.length < 4) continue;
            String source = parts[1];
            try {
                double applied = Double.parseDouble(parts[3]);
                totals.put(source, totals.getOrDefault(source, 0.0) + applied);
            } catch (NumberFormatException ignored) {}
        }
        return totals;
    }

    /**
     * Per-member Team Point totals from point history for the current roster.
     * Credits entries whose player name matches a cached member name; system,
     * unknown, renamed, and staff admin edits go to {@link MemberPointSummary#getSystemRemainder()}.
     *
     * @param sinceEpochMs {@code 0} = all history (season); otherwise only entries
     *                     with timestamp &gt;= this sprint epoch (weekly)
     * @param weeklySourcesOnly when true, skip sources that do not
     *                          {@link #countsTowardWeekly(String)} (same list as
     *                          {@code /team top} weekly)
     */
    public MemberPointSummary summarizeMemberPointHistory(Clan clan, long sinceEpochMs,
                                                          boolean weeklySourcesOnly) {
        Map<UUID, Double> byMember = new LinkedHashMap<UUID, Double>();
        double remainder = 0D;
        if (clan == null || clan.getMembers() == null) {
            return new MemberPointSummary(byMember, remainder);
        }
        Map<String, UUID> nameToUuid = new HashMap<String, UUID>();
        for (UUID mid : clan.getMembers().keySet()) {
            byMember.put(mid, 0D);
            String cached = clan.getCachedMemberName(mid);
            if (cached != null && !cached.isEmpty()) {
                nameToUuid.put(cached.toLowerCase(Locale.ENGLISH), mid);
            }
        }
        if (clan.getPointHistory() == null || clan.getPointHistory().isEmpty()) {
            return new MemberPointSummary(byMember, remainder);
        }
        for (String entry : clan.getPointHistory()) {
            String[] parts = Clan.parsePointHistoryEntry(entry);
            if (parts == null || parts.length < 5) continue;
            long epoch;
            try {
                epoch = Long.parseLong(parts[0]);
            } catch (NumberFormatException e) {
                continue;
            }
            if (sinceEpochMs > 0L && epoch < sinceEpochMs) continue;
            String source = parts[1];
            if (weeklySourcesOnly && !countsTowardWeekly(source)) continue;
            double applied;
            try {
                applied = Double.parseDouble(parts[3]);
            } catch (NumberFormatException e) {
                continue;
            }
            if (applied == 0D) continue;
            // Staff point edits are never attributed to a roster member.
            if (source != null && source.regionMatches(true, 0, "admin-", 0, 6)) {
                remainder += applied;
                continue;
            }
            String player = parts[4];
            if (player == null || player.isEmpty() || "system".equalsIgnoreCase(player)) {
                remainder += applied;
                continue;
            }
            UUID matched = nameToUuid.get(player.toLowerCase(Locale.ENGLISH));
            if (matched != null) {
                byMember.put(matched, byMember.get(matched) + applied);
            } else {
                remainder += applied;
            }
        }
        return new MemberPointSummary(byMember, remainder);
    }

    /** Result of {@link #summarizeMemberPointHistory}. */
    public static final class MemberPointSummary {
        private final Map<UUID, Double> byMember;
        private final double systemRemainder;

        public MemberPointSummary(Map<UUID, Double> byMember, double systemRemainder) {
            this.byMember = byMember != null
                    ? byMember
                    : new LinkedHashMap<UUID, Double>();
            this.systemRemainder = systemRemainder;
        }

        public Map<UUID, Double> getByMember() {
            return byMember;
        }

        public double getSystemRemainder() {
            return systemRemainder;
        }

        public double getMember(UUID uuid) {
            if (uuid == null) return 0D;
            Double v = byMember.get(uuid);
            return v != null ? v : 0D;
        }

        /** Sum of points credited to current roster members (excludes remainder). */
        public double getMemberCreditedTotal() {
            double sum = 0D;
            for (Double v : byMember.values()) {
                if (v != null) sum += v;
            }
            return sum;
        }
    }

    /** Paginated point history entries, newest first. */
    public List<String> getPointHistoryPage(Clan clan, int page, int pageSize, String sourceFilter) {
        List<String> all = new ArrayList<>();
        if (clan == null || clan.getPointHistory() == null) return all;
        for (int i = clan.getPointHistory().size() - 1; i >= 0; i--) {
            String entry = clan.getPointHistory().get(i);
            if (sourceFilter != null && !sourceFilter.isEmpty()) {
                String[] parts = Clan.parsePointHistoryEntry(entry);
                if (parts == null || !sourceFilter.equalsIgnoreCase(parts[1])) continue;
            }
            all.add(entry);
        }
        int from = Math.max(0, (page - 1) * pageSize);
        if (from >= all.size()) return Collections.emptyList();
        int to = Math.min(all.size(), from + pageSize);
        return all.subList(from, to);
    }

    public int getPointHistoryPageCount(Clan clan, int pageSize, String sourceFilter) {
        List<String> all = getPointHistoryPage(clan, 1, Integer.MAX_VALUE, sourceFilter);
        if (all.isEmpty()) return 1;
        return (all.size() + pageSize - 1) / pageSize;
    }

    public List<Clan> getAllClansSortedByPoints() {
        List<Clan> sorted = new ArrayList<>(clansById.values());
        sorted.sort((a, b) -> Double.compare(getEffectivePoints(b), getEffectivePoints(a)));
        return sorted;
    }

    public List<Clan> getAllClansSortedByWeeklyPoints() {
        TeamSprintManager sprint = plugin.getTeamSprintManager();
        if (sprint != null) {
            for (Clan clan : clansById.values()) {
                sprint.ensureClanWeekCurrent(clan);
            }
        }
        List<Clan> sorted = new ArrayList<>(clansById.values());
        sorted.sort((a, b) -> Double.compare(getEffectiveWeeklyPoints(b), getEffectiveWeeklyPoints(a)));
        return sorted;
    }

    public static String formatPointHistoryLine(String entry) {
        String[] parts = Clan.parsePointHistoryEntry(entry);
        if (parts == null) return ChatColor.GRAY + entry;
        long epoch;
        try {
            epoch = Long.parseLong(parts[0]);
        } catch (NumberFormatException e) {
            epoch = 0;
        }
        String time = new java.text.SimpleDateFormat("MM/dd HH:mm").format(new Date(epoch));
        String source = parts[1];
        String applied = parts[3];
        String player = parts.length > 4 ? parts[4] : "system";
        String detail = parts.length > 5 ? parts[5] : "";
        ChatColor amtColor = applied.startsWith("-") ? ChatColor.RED : ChatColor.GOLD;
        String line = ChatColor.DARK_GRAY + "[" + time + "] "
                + ChatColor.YELLOW + source + " "
                + amtColor + applied + " CP"
                + ChatColor.GRAY + " (" + player + ")";
        if (detail != null && !detail.isEmpty()) {
            line += ChatColor.DARK_GRAY + " — " + detail;
        }
        return line;
    }

    public static String formatClanPoints(double points) {
        if (Math.abs(points - Math.rint(points)) < 0.001) {
            return String.valueOf((long) Math.rint(points));
        }
        String s = String.format("%.1f", points);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }
    public void clearInvites(UUID uuid) {
        pendingInvites.remove(uuid);
    }

    private static class ItemStackAdapter implements JsonSerializer<ItemStack>, JsonDeserializer<ItemStack> {
        @Override public JsonElement serialize(ItemStack src, Type typeOfSrc, JsonSerializationContext context) {
            return new JsonPrimitive(BukkitSerialization.toBase64(new ItemStack[]{src}));
        }
        @Override public ItemStack deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context) throws JsonParseException {
            ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(json.getAsString());
            return (items != null && items.length > 0) ? items[0] : null;
        }
    }
}
