package gg.theapex.core.managers;

import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.ClanStint;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.utils.BukkitSerialization;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.regex.Pattern;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@SuppressWarnings("unchecked")
public class PlayerDataManager {

    private final ApexCore plugin;
    private final Map<UUID, PlayerData>       playerDataMap      = new ConcurrentHashMap<>();
    // true = player has played before (doc found in Mongo); false = first join
    private final Map<UUID, Boolean>          returningPlayerCache = new ConcurrentHashMap<>();
    /** Veterans who loaded a fresh profile after Mongo wipe — strip stale physical crate keys on join. */
    private final Set<UUID>                     freshPostWipeProfiles = ConcurrentHashMap.newKeySet();
    // Allocated during loadProfile for brand-new players (async pre-login)
    private final Map<UUID, Integer>          pendingFirstJoinNumbers = new ConcurrentHashMap<>();

    private static final String COUNTERS_DOC_ID = "counters";

    // ── Separate hot maps ───────────────────────────────────────────────────
    private final Map<UUID, Integer>          tokensMap          = new ConcurrentHashMap<>();
    private final Map<UUID, Integer>          mobCoinsMap        = new ConcurrentHashMap<>();
    private final Map<UUID, String>           chatColorMap       = new ConcurrentHashMap<>();
    /** Legacy code e.g. "&c"; empty/absent = use LuckPerms rank color as-is. */
    private final Map<UUID, String>           rankColorMap       = new ConcurrentHashMap<>();
    private final Map<UUID, String>           nicknameMap        = new ConcurrentHashMap<>();
    private final Map<UUID, Integer>          targetProgressMap  = new ConcurrentHashMap<>();
    private final Map<UUID, Integer>          targetKillsMap     = new ConcurrentHashMap<>();
    private final Map<UUID, Integer>          apexXpMap          = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean>          apexPlusMap        = new ConcurrentHashMap<>();
    private final Map<UUID, List<Integer>>    passRewardsMap     = new ConcurrentHashMap<>();
    private final Map<UUID, List<Integer>>    premiumRewardsMap  = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String,Long>> kitCooldownsMap    = new ConcurrentHashMap<>();
    private final Map<UUID, String>           storedInventoryMap = new ConcurrentHashMap<>();
    private final Map<UUID, Location>         lastLocationMap    = new ConcurrentHashMap<>();

    private volatile int cachedBattlePassMaxLevel = -1;
    private volatile int[] battlePassTierStarts;

    // Cached directly — no reflection after first successful call
    private MongoCollection<Document> cachedPlayerCollection = null;

    public PlayerDataManager(ApexCore plugin) {
        this.plugin = plugin;
        applyProgressionXpConfig();
    }

    /** Loads progression-xp curve keys into {@link PlayerData} after config reload. */
    public void applyProgressionXpConfig() {
        int legacy = plugin.getConfig().getInt("progression-xp.xp-per-level", 800);
        int early = plugin.getConfig().getInt("progression-xp.xp-per-level-1-50",
                Math.max(300, (int) Math.round(legacy * 0.85D)));
        int mid = plugin.getConfig().getInt("progression-xp.xp-per-level-50-100",
                Math.max(early, (int) Math.round(legacy * 1.20D)));
        if (plugin.getConfig().contains("progression-xp.xp-per-level-1-100")) {
            int unified = plugin.getConfig().getInt("progression-xp.xp-per-level-1-100");
            early = unified;
            mid = unified;
            plugin.getLogger().warning("[Progression] progression-xp.xp-per-level-1-100 overrides the 1-50 / 50-100 "
                    + "bracket split — remove it to use separate early/mid curves.");
        }
        int late = plugin.getConfig().getInt("progression-xp.xp-per-level-100-plus",
                Math.max(mid, (int) Math.round(legacy * 1.60D)));
        int growthEvery = plugin.getConfig().getInt("progression-xp.xp-per-level-100-plus-growth-every", 10);
        int growthAmount = plugin.getConfig().getInt("progression-xp.xp-per-level-100-plus-growth", 2000);
        int centuryBonus = plugin.getConfig().getInt("progression-xp.xp-per-level-century-bonus", 5000);

        PlayerData.configureProgressionCurve(early, mid, late, growthEvery, growthAmount, centuryBonus);

        int maxSteps = plugin.getConfig().getInt("progression-xp.prestige-max-steps", 3);
        double heartsPerStep = plugin.getConfig().getDouble("progression-xp.prestige-hearts-per-step", 0.5D);
        double dmgPctPerStep = plugin.getConfig().getDouble("progression-xp.prestige-damage-percent-per-step", 0.5D);
        if (Math.abs(heartsPerStep - 1.0D) < 0.0001D
                && Math.abs(dmgPctPerStep - 1.0D) < 0.0001D) {
            heartsPerStep = 0.5D;
            dmgPctPerStep = 0.5D;
            plugin.getConfig().set("progression-xp.prestige-hearts-per-step", 0.5D);
            plugin.getConfig().set("progression-xp.prestige-damage-percent-per-step", 0.5D);
            plugin.saveConfig();
        }
        PlayerData.configurePrestigeBonuses(maxSteps, heartsPerStep, dmgPctPerStep);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (getData(online) != null) {
                applyPrestigeAttributes(online);
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Internal helpers
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Returns the player collection from MongoManager.
     * Call plugin.getMongoManager().getPlayerCollection() directly if you add
     * that method — this reflection fallback is a compatibility shim.
     */
    private MongoCollection<Document> getCollection() {
        if (cachedPlayerCollection != null) return cachedPlayerCollection;
        try {
            cachedPlayerCollection = (MongoCollection<Document>)
                    plugin.getMongoManager().getClass()
                            .getMethod("getPlayerCollection")
                            .invoke(plugin.getMongoManager());
            return cachedPlayerCollection;
        } catch (Exception e) {
            plugin.getLogger().severe("[PlayerData] Cannot get player collection: " + e.getMessage());
            return null;
        }
    }

    /** Robust numeric coercion for BSON documents that may store ints as Double or Long. */
    private static int getDocInt(Document doc, String key, int defaultValue) {
        Object val = doc.get(key);
        if (val == null) return defaultValue;
        if (val instanceof Number) {
            int result = ((Number) val).intValue();
            return (result < 0) ? defaultValue : result;
        }
        try { return Integer.parseInt(val.toString()); } catch (NumberFormatException ignored) {}
        return defaultValue;
    }

    private static List<Long> getDocLongList(Document doc, String key) {
        List<Long> out = new ArrayList<Long>();
        Object raw = doc.get(key);
        if (!(raw instanceof List)) return out;
        for (Object o : (List<?>) raw) {
            if (o instanceof Number) out.add(((Number) o).longValue());
        }
        return out;
    }

    private static void loadClanStints(PlayerData data, Object raw) {
        if (!(raw instanceof List) || data == null) return;
        List<ClanStint> stints = new ArrayList<ClanStint>();
        for (Object o : (List<?>) raw) {
            String clanId = null;
            Object joinedRaw = null;
            Object leftRaw = null;
            if (o instanceof Document) {
                Document d = (Document) o;
                clanId = d.getString("clanId");
                joinedRaw = d.get("joinedAt");
                leftRaw = d.get("leftAt");
            } else if (o instanceof Map) {
                Map<?, ?> m = (Map<?, ?>) o;
                Object idObj = m.get("clanId");
                clanId = idObj != null ? String.valueOf(idObj) : null;
                joinedRaw = m.get("joinedAt");
                leftRaw = m.get("leftAt");
            } else {
                continue;
            }
            if (clanId == null || clanId.isEmpty()) continue;
            long joined = joinedRaw instanceof Number ? ((Number) joinedRaw).longValue() : 0L;
            long left = leftRaw instanceof Number ? ((Number) leftRaw).longValue() : 0L;
            stints.add(new ClanStint(clanId, joined, left));
        }
        data.setClanStints(stints);
    }

    private static List<Document> snapshotClanStints(PlayerData data) {
        List<Document> out = new ArrayList<Document>();
        if (data == null) return out;
        for (ClanStint s : data.getClanStints()) {
            if (s == null || s.getClanId() == null || s.getClanId().isEmpty()) continue;
            out.add(new Document()
                    .append("clanId", s.getClanId())
                    .append("joinedAt", s.getJoinedAt())
                    .append("leftAt", s.getLeftAt()));
        }
        return out;
    }

    private void initEmpty(UUID uuid, String name, boolean returning) {
        PlayerData data = new PlayerData(uuid, name);
        double balance = plugin.getConfig().getDouble("economy.season-reset-starting-balance", 150.0);
        if (!Double.isFinite(balance) || balance < 0D) {
            balance = 0D;
        }
        data.setBalance(balance);
        data.setHasPlayed(returning);
        playerDataMap.put(uuid, data);
        tokensMap.putIfAbsent(uuid, 0);
        mobCoinsMap.putIfAbsent(uuid, 0);
        chatColorMap.putIfAbsent(uuid, "&f");
        rankColorMap.putIfAbsent(uuid, "");
        targetProgressMap.putIfAbsent(uuid, 0);
        apexXpMap.putIfAbsent(uuid, 0);
        apexPlusMap.putIfAbsent(uuid, false);
        passRewardsMap.putIfAbsent(uuid, new CopyOnWriteArrayList<>());
        premiumRewardsMap.putIfAbsent(uuid, new CopyOnWriteArrayList<>());
        kitCooldownsMap.putIfAbsent(uuid, new ConcurrentHashMap<>());
        if (plugin.getApexEconomy() != null) {
            data.setBalance(plugin.getApexEconomy().syncFromProfile(uuid, name, balance));
        }
    }

    private boolean isReturningPlayer(UUID uuid) {
        if (uuid == null) return false;
        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        return offline != null && offline.hasPlayedBefore();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // LOAD  (must be called async — blocks on MongoDB)
    // ─────────────────────────────────────────────────────────────────────────

    public void loadProfile(UUID uuid, String name) {
        try {
            MongoCollection<Document> collection = getCollection();
            if (collection == null) {
                boolean returning = isReturningPlayer(uuid);
                initEmpty(uuid, name, returning);
                returningPlayerCache.put(uuid, returning);
                return;
            }

            Document doc = collection.find(Filters.eq("_id", uuid.toString())).first();
            PlayerData data = new PlayerData(uuid, name);

            if (doc != null) {
                data.setKills(getDocInt(doc, "kills", 0));
                data.setDeaths(getDocInt(doc, "deaths", 0));
                data.setAssists(getDocInt(doc, "assists", 0));
                data.setCurrentStreak(getDocInt(doc, "streak", 0));
                int rawStreak = getDocInt(doc, "bestStreak", 0);
                if (rawStreak > 10000) {
                    plugin.getLogger().warning("[PlayerData] Suspiciously high bestStreak=" + rawStreak + " for " + uuid + " — clamping to 0 for display sanity.");
                    rawStreak = 0;
                }
                data.setBestStreak(rawStreak);
                data.setProfileXp(getDocInt(doc, "profileXp", 0));
                Object firstJoinAtRaw = doc.get("firstJoinAt");
                Object lastJoinAtRaw = doc.get("lastJoinAt");
                Object lastSeenAtRaw = doc.get("lastSeenAt");
                data.setFirstJoinAt(firstJoinAtRaw instanceof Number ? ((Number) firstJoinAtRaw).longValue() : 0L);
                data.setLastJoinAt(lastJoinAtRaw instanceof Number ? ((Number) lastJoinAtRaw).longValue() : 0L);
                data.setLastSeenAt(lastSeenAtRaw instanceof Number ? ((Number) lastSeenAtRaw).longValue() : 0L);

                // First-login gating
                data.setHasPlayed(doc.getBoolean("hasPlayed", true));
                data.setOnboardingComplete(doc.getBoolean("onboardingComplete", false));
                data.setJoinNumber(getDocInt(doc, "joinNumber", 0));

                // Apex Coins
                data.setApexCoins(doc.getInteger("apexCoins", 0));

                Object balanceRaw = doc.get("balance");
                double loadedBalance = balanceRaw instanceof Number ? ((Number) balanceRaw).doubleValue() : 0D;
                data.setBalance(loadedBalance);
                if (doc.containsKey("awardedBalances")) {
                    Object ab = doc.get("awardedBalances");
                    if (ab instanceof List) {
                        for (Object o : (List<?>) ab) {
                            if (!(o instanceof Document)) continue;
                            Document d2 = (Document) o;
                            String label  = d2.getString("label");
                            Object uv     = d2.get("usdValue");
                            Object ga     = d2.get("grantedAt");
                            String src    = d2.getString("source");
                            if (label == null) continue;
                            double usdVal = uv instanceof Number ? ((Number) uv).doubleValue() : 0;
                            long   gat    = ga instanceof Number ? ((Number) ga).longValue() : 0L;
                            data.addAwardedBalance(new gg.theapex.core.data.AwardedBalanceEntry(label, usdVal, gat, src));
                        }
                    }
                }
                if (doc.containsKey("tebexGiftCards")) {
                    Object tgc = doc.get("tebexGiftCards");
                    if (tgc instanceof List) {
                        for (Object o : (List<?>) tgc) {
                            if (!(o instanceof Document)) continue;
                            Document d2 = (Document) o;
                            Object idObj = d2.get("id");
                            String code = d2.getString("code");
                            if (code == null || code.isEmpty()) continue;
                            int id = idObj instanceof Number ? ((Number) idObj).intValue() : 0;
                            Object amtObj = d2.get("amount");
                            Object remObj = d2.get("remaining");
                            double amount = amtObj instanceof Number ? ((Number) amtObj).doubleValue() : 0D;
                            double remaining = remObj instanceof Number ? ((Number) remObj).doubleValue() : amount;
                            String currency = d2.getString("currency");
                            String note = d2.getString("note");
                            Object ca = d2.get("createdAt");
                            long createdAt = ca instanceof Number ? ((Number) ca).longValue() : 0L;
                            String createdBy = d2.getString("createdBy");
                            boolean voided = Boolean.TRUE.equals(d2.get("voided"));
                            data.addTebexGiftCard(new gg.theapex.core.data.TebexGiftCard(
                                    id, code, amount, remaining, currency, note, createdAt, createdBy, voided));
                        }
                    }
                }

                // AFK pool
                data.setAfkPoolRewardDay(doc.getString("afkPoolRewardDay") != null ? doc.getString("afkPoolRewardDay") : "");
                data.setAfkPoolRewardsToday(doc.getInteger("afkPoolRewardsToday", 0));
                data.clearAfkPoolKeysToday();
                Object afkKeysRaw = doc.get("afkPoolKeysToday");
                if (afkKeysRaw instanceof Document) {
                    for (Map.Entry<String, Object> entry : ((Document) afkKeysRaw).entrySet()) {
                        if (entry.getValue() instanceof Number) {
                            data.setAfkPoolKeysToday(entry.getKey(), ((Number) entry.getValue()).intValue());
                        }
                    }
                } else if (afkKeysRaw instanceof Map) {
                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) afkKeysRaw).entrySet()) {
                        if (entry.getValue() instanceof Number) {
                            data.setAfkPoolKeysToday(String.valueOf(entry.getKey()),
                                    ((Number) entry.getValue()).intValue());
                        }
                    }
                }

                // Discord link
                data.setDiscordLinked(doc.getBoolean("discordLinked", false));
                Object dla = doc.get("discordLinkedAt");
                data.setDiscordLinkedAt(dla instanceof Number ? ((Number) dla).longValue() : 0L);
                data.setDiscordVerifyRewardClaimed(doc.getBoolean("discordVerifyRewardClaimed", false));
                data.setDiscordId(doc.getString("discordId"));

                // Misc
                data.setClaimedNameMC(doc.getBoolean("claimedNameMC", false));
                data.setLifetimeVotes(doc.getInteger("lifetimeVotes", 0));
                data.setVoteWarriorGiftClaimed(doc.getBoolean("voteWarriorGiftClaimed", false));
                data.setParkourClaimTimes(getDocLongList(doc, "parkourClaims"));
                Object lpc = doc.get("lastParkourClaim");
                if (data.getParkourClaimTimes().isEmpty() && lpc instanceof Number) {
                    long lastClaim = ((Number) lpc).longValue();
                    if (lastClaim > 0L) data.addParkourClaim(lastClaim);
                }
                data.addPlaytime(doc.getInteger("playtimeSeconds", 0));
                data.setDailyStreak(doc.getInteger("dailyStreak", 0));

                Object ldc = doc.get("lastDailyClaim");
                data.setLastDailyClaim(ldc instanceof Number ? ((Number) ldc).longValue() : 0L);

                if (doc.containsKey("claimedPlaytime")) {
                    for (String s : (List<String>) doc.get("claimedPlaytime"))
                        data.addClaimedPlaytime(s);
                }
                if (plugin.getRetentionManager() != null) {
                    plugin.getRetentionManager().migrateLegacyPlaytimeClaims(data);
                }
                if (doc.containsKey("claimedReclaims")) {
                    for (String s : (List<String>) doc.get("claimedReclaims"))
                        data.addClaimedReclaim(s);
                }
                Object reclaimPacksRaw = doc.get("claimedReclaimPacks");
                if (reclaimPacksRaw instanceof Document) {
                    Document packsDoc = (Document) reclaimPacksRaw;
                    for (String mapKey : packsDoc.keySet()) {
                        Object v = packsDoc.get(mapKey);
                        if (v == null) continue;
                        data.setClaimedReclaimPack(mapKey, String.valueOf(v));
                    }
                } else if (reclaimPacksRaw instanceof Map) {
                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) reclaimPacksRaw).entrySet()) {
                        if (entry.getKey() == null || entry.getValue() == null) continue;
                        data.setClaimedReclaimPack(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                    }
                }

                // DB-backed virtual crate keys. Stored as {crateId: amount}.
                Object vkRaw = doc.get("virtualCrateKeys");
                if (vkRaw instanceof Document) {
                    Document vkDoc = (Document) vkRaw;
                    for (String key : vkDoc.keySet()) {
                        Object amount = vkDoc.get(key);
                        if (amount instanceof Number) {
                            data.setVirtualCrateKeys(key, ((Number) amount).intValue());
                        }
                    }
                } else if (vkRaw instanceof Map) {
                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) vkRaw).entrySet()) {
                        if (entry.getKey() == null || !(entry.getValue() instanceof Number)) continue;
                        data.setVirtualCrateKeys(String.valueOf(entry.getKey()), ((Number) entry.getValue()).intValue());
                    }
                }

                // ── Duels / Coinflip stats ─────────────────────────────────
                for (int i = 0; i < doc.getInteger("duelWins", 0); i++) data.addDuelWin();
                for (int i = 0; i < doc.getInteger("duelLosses", 0); i++) data.addDuelLoss();
                for (int i = 0; i < doc.getInteger("cfWins", 0); i++) data.addCfWin();
                for (int i = 0; i < doc.getInteger("cfLosses", 0); i++) data.addCfLoss();
                Object cfp = doc.get("cfProfit");
                if (cfp instanceof Number) data.addCfProfit(((Number) cfp).doubleValue());

                // ── Bounty ─────────────────────────────────────────────────
                Object bty = doc.get("bounty");
                if (bty instanceof Number) data.setBounty(((Number) bty).doubleValue());
                Object btyEarned = doc.get("totalBountyEarned");
                if (btyEarned instanceof Number) data.addBountyEarned(((Number) btyEarned).doubleValue());
                int btyClaimed = doc.getInteger("bountiesClaimedCount", 0);
                for (int i = 0; i < btyClaimed; i++) data.addBountyClaimedCount();

                // ── Tags ───────────────────────────────────────────────────
                if (doc.containsKey("ownedTags")) {
                    for (String tag : (List<String>) doc.get("ownedTags"))
                        data.addOwnedTag(tag);
                }
                String loadedTag = doc.getString("activeTag");
                if (loadedTag != null && (loadedTag.isEmpty()
                        || loadedTag.equalsIgnoreCase("default")
                        || loadedTag.equalsIgnoreCase("player"))) {
                    loadedTag = null;
                }
                data.setActiveTag(loadedTag);

                // ── Inventory / vault / ender ──────────────────────────────
                data.setEnderChestData(doc.getString("enderChestData"));
                String inventoryDataPvp = doc.getString("inventoryDataPvp");
                if (inventoryDataPvp == null || inventoryDataPvp.isEmpty()) {
                    // Backward compatibility for profiles that still store
                    // inventory in the legacy "inventory" field.
                    inventoryDataPvp = doc.getString("inventory");
                }
                data.setInventoryData(inventoryDataPvp);
                data.setArmorData(doc.getString("armorDataPvp"));
                if (doc.containsKey("vaultContents")) {
                    Document vc = (Document) doc.get("vaultContents");
                    for (String k : vc.keySet()) {
                        try { data.setVaultContents(Integer.parseInt(k), vc.getString(k)); }
                        catch (NumberFormatException ignored) {}
                    }
                }
                if (doc.containsKey("vaultHashes")) {
                    Document vh = (Document) doc.get("vaultHashes");
                    for (String k : vh.keySet()) {
                        try { data.setVaultHash(Integer.parseInt(k), vh.getString(k)); }
                        catch (NumberFormatException ignored) {}
                    }
                }

                // ── Junk filter ────────────────────────────────────────────
                data.setFilterEnabled(doc.getBoolean("filterEnabled", true));
                if (doc.containsKey("junkFilter")) {
                    for (String m : (List<String>) doc.get("junkFilter")) data.addJunkItem(m);
                }

                // ── Jail ───────────────────────────────────────────────────
                data.setJailed(doc.getBoolean("jailed", false));
                data.setJailCredits(doc.getInteger("jailCredits", 0));
                data.setJailTaskFinished(doc.getBoolean("jailTaskFinished", false));
                data.setJailInventoryBackup(doc.getString("jailInventoryBackup"));
                data.setJailArmorBackup(doc.getString("jailArmorBackup"));
                data.setStaffInventoryBackup(doc.getString("staffInventoryBackup"));
                data.setStaffArmorBackup(doc.getString("staffArmorBackup"));
                data.setStaffModePersisted(doc.getBoolean("staffModePersisted", false));
                if (doc.containsKey("jailFlags")) {
                    for (String f : (List<String>) doc.get("jailFlags"))
                        data.getJailFlags().add(f);
                }

                loadClanStints(data, doc.get("clanStints"));
                Object locksRaw = doc.get("cheatRejoinLockClanIds");
                if (locksRaw instanceof List) {
                    for (Object o : (List<?>) locksRaw) {
                        if (o != null) data.addCheatRejoinLock(String.valueOf(o));
                    }
                }
                data.setLastCheatBanClanId(doc.getString("lastCheatBanClanId"));
                data.setLastCheatBanIssuedStrike(doc.getBoolean("lastCheatBanIssuedStrike", false));

                // ── Apex+ flag ─────────────────────────────────────────────
                data.setApexPlus(doc.getBoolean("apexPlusPersisted", false));

                // Hot maps
                tokensMap.put(uuid, doc.getInteger("tokens", 0));
                mobCoinsMap.put(uuid, doc.getInteger("mobCoins", 0));
                chatColorMap.put(uuid, doc.getString("chatColor") != null ? doc.getString("chatColor") : "&f");
                String loadedRankColor = doc.getString("rankColor");
                rankColorMap.put(uuid, loadedRankColor != null ? loadedRankColor : "");
                String loadedNick = doc.getString("nickname");
                if (loadedNick != null && !loadedNick.trim().isEmpty()) {
                    nicknameMap.put(uuid, loadedNick.trim());
                }
                targetProgressMap.put(uuid, getDocInt(doc, "targetProgress", 0));
                int loadedTargetKills = getDocInt(doc, "targetKills", 0);
                targetKillsMap.put(uuid, loadedTargetKills);
                data.setTargetKills(loadedTargetKills);
                apexXpMap.put(uuid, getDocInt(doc, "apexXp", 0));
                apexPlusMap.put(uuid, doc.getBoolean("apexPlus", false));

                if (doc.containsKey("passRewards"))
                    passRewardsMap.put(uuid,
                            new CopyOnWriteArrayList<>((List<Integer>) doc.get("passRewards")));
                else
                    passRewardsMap.putIfAbsent(uuid, new CopyOnWriteArrayList<>());

                if (doc.containsKey("premiumRewards"))
                    premiumRewardsMap.put(uuid,
                            new CopyOnWriteArrayList<>((List<Integer>) doc.get("premiumRewards")));
                else
                    premiumRewardsMap.putIfAbsent(uuid, new CopyOnWriteArrayList<>());

                if (doc.containsKey("kitCooldowns")) {
                    Document kits = (Document) doc.get("kitCooldowns");
                    Map<String, Long> cdMap = new ConcurrentHashMap<>();
                    for (String kit : kits.keySet()) {
                        Object val = kits.get(kit);
                        cdMap.put(kit, val instanceof Number ? ((Number) val).longValue() : 0L);
                    }
                    kitCooldownsMap.put(uuid, cdMap);
                } else {
                    kitCooldownsMap.putIfAbsent(uuid, new ConcurrentHashMap<>());
                }

                if (doc.containsKey("inventory"))
                    storedInventoryMap.put(uuid, doc.getString("inventory"));

                Object compDaily = doc.get("competitiveDailyMs");
                data.setCompetitiveDailyMs(compDaily instanceof Number ? ((Number) compDaily).longValue() : 0L);

                data.setQuestDailyStreak(doc.getInteger("questDailyStreak", 0));
                data.setQuestStreakFreezeAvailable(doc.getBoolean("questStreakFreezeAvailable", true));
                data.setQuestStreakFreezeWeekKey(doc.getInteger("questStreakFreezeWeekKey", 0));

                returningPlayerCache.put(uuid, true);   // doc found = returning player

            } else {
                boolean returning = isReturningPlayer(uuid);
                initEmpty(uuid, name, returning);
                returningPlayerCache.put(uuid, returning);
                if (returning) {
                    freshPostWipeProfiles.add(uuid);
                }
                data = playerDataMap.get(uuid);
                if (!returning) {
                    int joinNum = allocateFirstJoinNumber();
                    if (joinNum > 0) {
                        pendingFirstJoinNumbers.put(uuid, joinNum);
                        data.setJoinNumber(joinNum);
                    }
                }
            }

            playerDataMap.put(uuid, data);
            data.initCollections();

            if (plugin.getApexEconomy() != null) {
                data.setBalance(plugin.getApexEconomy().syncFromProfile(
                        uuid, data.getName(), data.getBalance()));
            }

            if (doc != null && plugin.getCompetitiveQuestManager() != null && doc.containsKey("competitiveQuests")) {
                Object cq = doc.get("competitiveQuests");
                if (cq instanceof List) {
                    List<Document> qdocs = new ArrayList<>();
                    for (Object o : (List<?>) cq) {
                        if (o instanceof Document) qdocs.add((Document) o);
                    }
                    if (!qdocs.isEmpty()) {
                        plugin.getCompetitiveQuestManager().importPlayerQuests(uuid, qdocs);
                    }
                }
            }

        } catch (Exception e) {
            boolean returning = isReturningPlayer(uuid);
            initEmpty(uuid, name, returning);
            returningPlayerCache.put(uuid, returning);
            plugin.getLogger().warning("[PlayerData] MongoDB read error for " + name + " — fail-safe in-memory state: " + e.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // SAVE ALL  (shutdown — always synchronous)
    // ─────────────────────────────────────────────────────────────────────────

    public void saveAll() {
        if (plugin.isMongoWritesSuspended()) return;
        for (UUID uuid : playerDataMap.keySet())
            saveDataDirectly(playerDataMap.get(uuid), true); // always sync on shutdown
    }

    // ─────────────────────────────────────────────────────────────────────────
    // SAVE
    // ─────────────────────────────────────────────────────────────────────────

    public void saveData(UUID uuid) {
        PlayerData data = playerDataMap.get(uuid);
        if (data != null) saveDataDirectly(data, false);
    }

    public void saveDataDirectly(PlayerData data) {
        saveDataDirectly(data, false);
    }

    /**
     * Per-field {@code $set} upserts.
     *
     * Using {@code $set} (instead of {@code replaceOne}) means any sibling subdocuments
     * written by other managers (e.g. a {@code stats} aggregate) are preserved even
     * when this manager saves. Each save is idempotent and field-targeted.
     */
    public void saveDataDirectly(PlayerData data, boolean sync) {
        if (data == null) return;
        if (plugin.isMongoWritesSuspended()) return;
        UUID uuid = data.getUuid();

        // Snapshot all mutable state on the calling thread before going async
        final String  name            = data.getName();
        final int     kills           = data.getKills();
        final int     deaths          = data.getDeaths();
        final int     assists         = data.getAssists();
        final int     streak          = data.getCurrentStreak();
        final int     bestStreak      = data.getBestStreak();
        final int     profileXp       = data.getProfileXp();
        final int     profileLevel    = data.getProfileLevel();
        final int     profileXpIntoLevel = data.getXpIntoCurrentLevel();
        final int     profileXpForNextLevel = data.getXpForNextLevel();
        final long    firstJoinAt     = data.getFirstJoinAt();
        final long    lastJoinAt      = data.getLastJoinAt();
        final long    lastSeenAt      = data.getLastSeenAt();
        final long    publicUpdatedAt = System.currentTimeMillis();
        final boolean hasPlayed       = data.hasPlayed();
        final boolean onboardingComplete = data.isOnboardingComplete();
        final int     joinNumber      = data.getJoinNumber();
        // Apex Coins snapshot
        final int apexCoinsSnap = data.getApexCoins();
        final double balanceSnap = data.getBalance();
        final List<Document> awardedBalancesSnap = new ArrayList<>();
        for (gg.theapex.core.data.AwardedBalanceEntry e : data.getAwardedBalances()) {
            awardedBalancesSnap.add(new Document()
                    .append("label",     e.getLabel())
                    .append("usdValue",  e.getUsdValue())
                    .append("grantedAt", e.getGrantedAt())
                    .append("source",    e.getSource()));
        }
        final List<Document> tebexGiftCardsSnap = new ArrayList<>();
        for (gg.theapex.core.data.TebexGiftCard c : data.getTebexGiftCards()) {
            tebexGiftCardsSnap.add(new Document()
                    .append("id", c.getId())
                    .append("code", c.getCode())
                    .append("amount", c.getAmount())
                    .append("remaining", c.getRemaining())
                    .append("currency", c.getCurrency())
                    .append("note", c.getNote())
                    .append("createdAt", c.getCreatedAt())
                    .append("createdBy", c.getCreatedBy())
                    .append("voided", c.isVoided()));
        }

        final String  afkPoolRewardDay            = data.getAfkPoolRewardDay();
        final int     afkPoolRewardsToday         = data.getAfkPoolRewardsToday();
        final Map<String, Integer> afkPoolKeysTodaySnap =
                new LinkedHashMap<String, Integer>(data.getAfkPoolKeysToday());
        final boolean discordLinked               = data.isDiscordLinked();
        final long    discordLinkedAt            = data.getDiscordLinkedAt();
        final boolean discordVerifyRewardClaimed = data.isDiscordVerifyRewardClaimed();
        final String  discordIdSnap              = data.getDiscordId();
        final boolean claimedNameMC              = data.hasClaimedNameMC();
        final int     lifetimeVotes              = data.getLifetimeVotes();
        final boolean voteWarriorGiftClaimed     = data.hasClaimedVoteWarriorGift();
        final List<Long> parkourClaimsSnap       = new ArrayList<Long>(data.getParkourClaimTimes());
        final int     playtimeSeconds = data.getPlaytimeSeconds();
        final int     dailyStreak     = data.getDailyStreak();
        final long    lastDailyClaim  = data.getLastDailyClaim();
        final List<String>  claimedPt = new ArrayList<>(data.getClaimedPlaytimeRewards());
        final List<String>  claimedReclaimsSnap = new ArrayList<>(data.getClaimedReclaimMaps());
        Map<String, String> reclaimPacksLive = data.getClaimedReclaimPacks();
        final Map<String, String> claimedReclaimPacksSnap = reclaimPacksLive == null
                ? new LinkedHashMap<String, String>()
                : new LinkedHashMap<String, String>(reclaimPacksLive);
        final int     tokens          = tokensMap.getOrDefault(uuid, 0);
        final int     mobCoins        = mobCoinsMap.getOrDefault(uuid, 0);
        final String  chatColor       = chatColorMap.getOrDefault(uuid, "&f");
        final String  rankColor       = rankColorMap.getOrDefault(uuid, "");
        final String  nickname        = nicknameMap.get(uuid);
        final int     targetProgress  = targetProgressMap.getOrDefault(uuid, 0);
        final int     targetKills     = targetKillsMap.getOrDefault(uuid, data.getTargetKills());
        final int     apexXp          = apexXpMap.getOrDefault(uuid, 0);
        final boolean apexPlus        = apexPlusMap.getOrDefault(uuid, false);
        final Map<String, Long> kitSnap  = new HashMap<>(kitCooldownsMap.getOrDefault(uuid, Collections.emptyMap()));
        final List<Integer> passSnap     = new ArrayList<>(passRewardsMap.getOrDefault(uuid, Collections.emptyList()));
        final List<Integer> premSnap     = new ArrayList<>(premiumRewardsMap.getOrDefault(uuid, Collections.emptyList()));
        final String inventory           = storedInventoryMap.get(uuid);
        final long competitiveDailyMsSnap = data.getCompetitiveDailyMs();
        final int questDailyStreakSnap = data.getQuestDailyStreak();
        final boolean questStreakFreezeAvailSnap = data.isQuestStreakFreezeAvailable();
        final int questStreakFreezeWeekKeySnap = data.getQuestStreakFreezeWeekKey();
        final List<Document> competitiveQuestsSnap = plugin.getCompetitiveQuestManager() != null
                ? new ArrayList<>(plugin.getCompetitiveQuestManager().exportPlayerQuests(uuid))
                : new ArrayList<Document>();

        // Tags
        final List<String> ownedTagsSnap = new ArrayList<>(data.getOwnedTags());
        String rawActiveTag = data.getActiveTag();
        if (rawActiveTag != null && (rawActiveTag.isEmpty()
                || rawActiveTag.equalsIgnoreCase("default")
                || rawActiveTag.equalsIgnoreCase("player"))) {
            rawActiveTag = null;
        }
        final String activeTagSnap = rawActiveTag;

        // Bounty / duels / cf
        final int duelWinsSnap   = data.getDuelWins();
        final int duelLossesSnap = data.getDuelLosses();
        final int cfWinsSnap     = data.getCfWins();
        final int cfLossesSnap   = data.getCfLosses();
        final double cfProfitSnap = data.getCfProfit();
        final double bountySnap   = data.getBounty();
        final double totalBountyEarnedSnap = data.getTotalBountyEarned();
        final int bountiesClaimedCountSnap = data.getBountiesClaimedCount();

        // Filter
        final boolean filterEnabledSnap = data.isFilterEnabled();
        final List<String> junkFilterSnap = new ArrayList<>(data.getJunkFilter());

        // Jail
        final boolean jailedSnap             = data.isJailed();
        final int     jailCreditsSnap        = data.getJailCredits();
        final boolean jailTaskFinishedSnap   = data.isJailTaskFinished();
        final String  jailInventoryBackupSnap = data.getJailInventoryBackup();
        final String  jailArmorBackupSnap     = data.getJailArmorBackup();
        final String  staffInventoryBackupSnap = data.getStaffInventoryBackup();
        final String  staffArmorBackupSnap     = data.getStaffArmorBackup();
        final boolean staffModePersistedSnap   = data.isStaffModePersisted();
        final List<String> jailFlagsSnap      = new ArrayList<>(data.getJailFlags());
        final List<Document> clanStintsSnap   = snapshotClanStints(data);
        final List<String> cheatRejoinLocksSnap = new ArrayList<String>(data.getCheatRejoinLockClanIds());
        final String lastCheatBanClanIdSnap = data.getLastCheatBanClanId();
        final boolean lastCheatBanIssuedStrikeSnap = data.isLastCheatBanIssuedStrike();
        final Map<String, Integer> virtualCrateKeysSnap = new LinkedHashMap<>(data.getVirtualCrateKeys());

        // Inventory / ender / vault
        final String enderChestDataSnap = data.getEnderChestData();
        final String inventoryDataSnap  = data.getInventoryData();
        final String armorDataSnap      = data.getArmorData();

        final Map<String, String> vaultContentsSnap = new HashMap<>();
        final Map<String, String> vaultHashesSnap = new HashMap<>();
        // vaultContents / vaultHashes are private; iterate safely via existing getters
        for (int i = 1; i <= 10; i++) {
            String vc = data.getVaultContents(i);
            if (vc != null) vaultContentsSnap.put(String.valueOf(i), vc);
            String vh = data.getVaultHash(i);
            if (vh != null) vaultHashesSnap.put(String.valueOf(i), vh);
        }

        // Flags
        final boolean apexPlusPersistedSnap = data.isApexPlus();

        Runnable saveTask = () -> {
            try {
                MongoCollection<Document> collection = getCollection();
                if (collection == null) return;

                Document kits = new Document();
                kitSnap.forEach(kits::append);

                Document vcDoc = new Document();
                vaultContentsSnap.forEach(vcDoc::append);

                Document vhDoc = new Document();
                vaultHashesSnap.forEach(vhDoc::append);

                Document virtualKeysDoc = new Document();
                for (Map.Entry<String, Integer> entry : virtualCrateKeysSnap.entrySet()) {
                    if (entry.getKey() != null && entry.getValue() != null && entry.getValue() > 0) {
                        virtualKeysDoc.append(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue());
                    }
                }

                Document reclaimPacksDoc = new Document();
                for (Map.Entry<String, String> entry : claimedReclaimPacksSnap.entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) continue;
                    String mapKey = entry.getKey().trim().toLowerCase(Locale.ROOT);
                    String packId = entry.getValue().trim().toLowerCase(Locale.ROOT);
                    if (!mapKey.isEmpty() && !packId.isEmpty()) {
                        reclaimPacksDoc.append(mapKey, packId);
                    }
                }

                Document setFields = new Document()
                        .append("name",            name)
                        .append("nameLower",       name != null ? name.toLowerCase(Locale.ROOT) : "")
                        .append("kills",           kills)
                        .append("deaths",          deaths)
                        .append("assists",         assists)
                        .append("streak",          streak)
                        .append("bestStreak",      bestStreak)
                        .append("profileXp",       profileXp)
                        .append("profileLevel",    profileLevel)
                        .append("profileXpIntoLevel", profileXpIntoLevel)
                        .append("profileXpForNextLevel", profileXpForNextLevel)
                        .append("firstJoinAt",     firstJoinAt)
                        .append("lastJoinAt",      lastJoinAt)
                        .append("lastSeenAt",      lastSeenAt)
                        .append("publicUpdatedAt", publicUpdatedAt)
                        .append("hasPlayed",       hasPlayed)
                        .append("onboardingComplete", onboardingComplete)
                        .append("balance",           balanceSnap)
                        .append("apexCoins",           apexCoinsSnap)
                        .append("awardedBalances",     awardedBalancesSnap)
                        .append("tebexGiftCards",      tebexGiftCardsSnap)
                        .append("afkPoolRewardDay",     afkPoolRewardDay)
                        .append("afkPoolRewardsToday",  afkPoolRewardsToday)
                        .append("afkPoolKeysToday",     afkPoolKeysTodaySnap)
                        .append("discordLinked",   discordLinked)
                        .append("discordLinkedAt", discordLinkedAt)
                        .append("discordVerifyRewardClaimed", discordVerifyRewardClaimed)
                        .append("discordId",       discordIdSnap)
                        .append("claimedNameMC",   claimedNameMC)
                        .append("lifetimeVotes",   lifetimeVotes)
                        .append("voteWarriorGiftClaimed", voteWarriorGiftClaimed)
                        .append("parkourClaims",   parkourClaimsSnap)
                        .append("tokens",          tokens)
                        .append("mobCoins",        mobCoins)
                        .append("chatColor",       chatColor)
                        .append("rankColor",       rankColor)
                        .append("nickname",        nickname)
                        .append("targetProgress",  targetProgress)
                        .append("targetKills",     targetKills)
                        .append("apexXp",          apexXp)
                        .append("apexPlus",        apexPlus)
                        .append("apexPlusPersisted", apexPlusPersistedSnap)
                        .append("playtimeSeconds", playtimeSeconds)
                        .append("dailyStreak",     dailyStreak)
                        .append("lastDailyClaim",  lastDailyClaim)
                        .append("claimedPlaytime", claimedPt)
                        .append("claimedReclaims", claimedReclaimsSnap)
                        .append("claimedReclaimPacks", reclaimPacksDoc)
                        .append("virtualCrateKeys", virtualKeysDoc)
                        .append("passRewards",     passSnap)
                        .append("premiumRewards",  premSnap)
                        .append("competitiveDailyMs", competitiveDailyMsSnap)
                        .append("questDailyStreak", questDailyStreakSnap)
                        .append("questStreakFreezeAvailable", questStreakFreezeAvailSnap)
                        .append("questStreakFreezeWeekKey", questStreakFreezeWeekKeySnap)
                        .append("competitiveQuests", competitiveQuestsSnap)
                        .append("kitCooldowns",    kits)
                        .append("ownedTags",       ownedTagsSnap)
                        .append("duelWins",        duelWinsSnap)
                        .append("duelLosses",      duelLossesSnap)
                        .append("cfWins",          cfWinsSnap)
                        .append("cfLosses",        cfLossesSnap)
                        .append("cfProfit",        cfProfitSnap)
                        .append("bounty",          bountySnap)
                        .append("totalBountyEarned", totalBountyEarnedSnap)
                        .append("bountiesClaimedCount", bountiesClaimedCountSnap)
                        .append("filterEnabled",   filterEnabledSnap)
                        .append("junkFilter",      junkFilterSnap)
                        .append("jailed",          jailedSnap)
                        .append("jailCredits",     jailCreditsSnap)
                        .append("jailTaskFinished", jailTaskFinishedSnap)
                        .append("jailFlags",       jailFlagsSnap)
                        .append("clanStints",      clanStintsSnap)
                        .append("cheatRejoinLockClanIds", cheatRejoinLocksSnap)
                        .append("lastCheatBanClanId", lastCheatBanClanIdSnap)
                        .append("lastCheatBanIssuedStrike", lastCheatBanIssuedStrikeSnap)
                        .append("vaultContents",   vcDoc)
                        .append("vaultHashes",     vhDoc);

                if (joinNumber > 0)                     setFields.append("joinNumber", joinNumber);
                if (activeTagSnap != null)              setFields.append("activeTag", activeTagSnap);
                if (enderChestDataSnap != null)         setFields.append("enderChestData", enderChestDataSnap);
                if (inventoryDataSnap != null)          setFields.append("inventoryDataPvp", inventoryDataSnap);
                if (armorDataSnap != null)              setFields.append("armorDataPvp", armorDataSnap);
                if (jailInventoryBackupSnap != null)    setFields.append("jailInventoryBackup", jailInventoryBackupSnap);
                if (jailArmorBackupSnap != null)        setFields.append("jailArmorBackup", jailArmorBackupSnap);
                if (staffInventoryBackupSnap != null)   setFields.append("staffInventoryBackup", staffInventoryBackupSnap);
                if (staffArmorBackupSnap != null)       setFields.append("staffArmorBackup", staffArmorBackupSnap);
                setFields.append("staffModePersisted", staffModePersistedSnap);
                if (inventory != null)                  setFields.append("inventory", inventory);

                Document unsetFields = new Document();
                if (activeTagSnap == null)              unsetFields.append("activeTag", "");
                if (jailInventoryBackupSnap == null)    unsetFields.append("jailInventoryBackup", "");
                if (jailArmorBackupSnap == null)        unsetFields.append("jailArmorBackup", "");
                if (staffInventoryBackupSnap == null)   unsetFields.append("staffInventoryBackup", "");
                if (staffArmorBackupSnap == null)       unsetFields.append("staffArmorBackup", "");

                Document update = new Document("$set", setFields);
                if (!unsetFields.isEmpty()) update.append("$unset", unsetFields);

                collection.updateOne(
                        Filters.eq("_id", uuid.toString()),
                        update,
                        new UpdateOptions().upsert(true)
                );
            } catch (Exception e) {
                // Don't poison future saves — report and move on. Retrying next tick will still work.
                plugin.getLogger().severe("[PlayerData] Save failed for " + name + ": " + e.getMessage());
            }
        };

        if (sync || !plugin.isEnabled()) saveTask.run();
        else runMongoIo(saveTask);
    }

    /** Prefer the dedicated Mongo IO pool; fall back to Bukkit async if Mongo is down. */
    private void runMongoIo(Runnable task) {
        MongoManager mongo = plugin.getMongoManager();
        if (mongo != null && mongo.isConnected()) {
            mongo.executeIo(task);
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
        }
    }

    /**
     * Removes jail inventory backup fields from Mongo. Used after a one-shot jail restore
     * so stale backups cannot be re-applied on every relog.
     */
    public void unsetJailBackups(UUID uuid, boolean sync) {
        if (plugin.isMongoWritesSuspended()) return;

        PlayerData data = playerDataMap.get(uuid);
        if (data != null) {
            data.setJailInventoryBackup(null);
            data.setJailArmorBackup(null);
        }

        Runnable unsetTask = () -> {
            try {
                MongoCollection<Document> collection = getCollection();
                if (collection == null) return;
                collection.updateOne(
                        Filters.eq("_id", uuid.toString()),
                        Updates.combine(
                                Updates.unset("jailInventoryBackup"),
                                Updates.unset("jailArmorBackup")
                        )
                );
            } catch (Exception e) {
                plugin.getLogger().severe("[PlayerData] Failed to unset jail backups for " + uuid + ": " + e.getMessage());
            }
        };

        if (sync || !plugin.isEnabled()) unsetTask.run();
        else runMongoIo(unsetTask);
    }

    /**
     * Startup cleanup: remove Mongo jail backups for players who are not jailed and have no active ban.
     */
    public void purgeStaleMongoJailBackups(Set<UUID> activelyJailed) {
        if (plugin.isMongoWritesSuspended()) return;

        runMongoIo(() -> {
            try {
                MongoCollection<Document> collection = getCollection();
                if (collection == null) return;

                for (Document doc : collection.find(Filters.exists("jailInventoryBackup"))) {
                    String id = doc.getString("_id");
                    if (id == null) continue;
                    try {
                        UUID u = UUID.fromString(id);
                        if (activelyJailed.contains(u)) continue;
                        if (plugin.getPunishmentManager().getActivePunishment(u, Punishment.Type.BAN) != null) continue;

                        collection.updateOne(
                                Filters.eq("_id", id),
                                Updates.combine(
                                Updates.unset("jailInventoryBackup"),
                                Updates.unset("jailArmorBackup")
                        )
                        );
                        PlayerData cached = playerDataMap.get(u);
                        if (cached != null) {
                            cached.setJailInventoryBackup(null);
                            cached.setJailArmorBackup(null);
                        }
                        plugin.getLogger().warning("[PlayerData] Purged stale Mongo jail backup for " + id);
                    } catch (IllegalArgumentException ignored) {}
                }
            } catch (Exception e) {
                plugin.getLogger().severe("[PlayerData] Stale jail backup purge failed: " + e.getMessage());
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    // flushAsync — targeted kit-cooldown-only $set (e.g. after /kit use)
    //
    // No upsert: if the player has no profile yet, skip — we don't want to
    // create a ghost document keyed by UUID only.
    // ─────────────────────────────────────────────────────────────────────────

    public void flushAsync(UUID uuid) {
        if (plugin.isMongoWritesSuspended()) return;
        Map<String, Long> snapshot = new HashMap<>(
                kitCooldownsMap.getOrDefault(uuid, Collections.emptyMap()));
        if (snapshot.isEmpty()) return;

        runMongoIo(() -> {
            try {
                MongoCollection<Document> collection = getCollection();
                if (collection == null) return;
                Document kitsDoc = new Document();
                snapshot.forEach(kitsDoc::append);
                collection.updateOne(
                        Filters.eq("_id", uuid.toString()),
                        Updates.set("kitCooldowns", kitsDoc)
                        // NOTE: no upsert — we only want to update an existing profile.
                );
            } catch (Exception e) {
                plugin.getLogger().warning("[PlayerData] flushAsync failed for " + uuid + ": " + e.getMessage());
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    // UNLOAD  (snapshot on main, Mongo write async — sync saves stall the tick)
    // ─────────────────────────────────────────────────────────────────────────

    public void unloadData(UUID uuid) {
        PlayerData data = playerDataMap.get(uuid);
        // Snapshot+async upsert. saveDataDirectly copies fields on this thread
        // before scheduling the write, so quit data is not lost. Force-sync only
        // via saveAll() on disable.
        if (data != null && !plugin.isMongoWritesSuspended()) saveDataDirectly(data, false);

        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().unloadPlayer(uuid);
        }

        playerDataMap.remove(uuid);
        returningPlayerCache.remove(uuid);
        pendingFirstJoinNumbers.remove(uuid);
        tokensMap.remove(uuid);
        mobCoinsMap.remove(uuid);
        chatColorMap.remove(uuid);
        rankColorMap.remove(uuid);
        nicknameMap.remove(uuid);
        targetProgressMap.remove(uuid);
        targetKillsMap.remove(uuid);
        apexXpMap.remove(uuid);
        apexPlusMap.remove(uuid);
        passRewardsMap.remove(uuid);
        premiumRewardsMap.remove(uuid);
        kitCooldownsMap.remove(uuid);
        storedInventoryMap.remove(uuid);
        lastLocationMap.remove(uuid);
    }

    /**
     * Drops all in-memory player profiles without saving. Used after a deliberate Mongo season wipe.
     */
    public void clearAllLocalCachesForSeasonReset() {
        for (UUID uuid : new HashSet<>(playerDataMap.keySet())) {
            if (plugin.getCompetitiveQuestManager() != null) {
                plugin.getCompetitiveQuestManager().unloadPlayer(uuid);
            }
        }
        playerDataMap.clear();
        returningPlayerCache.clear();
        freshPostWipeProfiles.clear();
        pendingFirstJoinNumbers.clear();
        tokensMap.clear();
        mobCoinsMap.clear();
        chatColorMap.clear();
        rankColorMap.clear();
        nicknameMap.clear();
        targetProgressMap.clear();
        targetKillsMap.clear();
        apexXpMap.clear();
        apexPlusMap.clear();
        passRewardsMap.clear();
        premiumRewardsMap.clear();
        kitCooldownsMap.clear();
        storedInventoryMap.clear();
        lastLocationMap.clear();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // GETTERS / SETTERS
    // ─────────────────────────────────────────────────────────────────────────

    public PlayerData getData(UUID uuid) { return playerDataMap.get(uuid); }
    public PlayerData getData(Player p)  { return getData(p.getUniqueId()); }

    /**
     * Resolves a profile UUID from an exact username match (case-insensitive) via Mongo.
     * Returns null if no matching player profile exists.
     */
    public UUID resolveStoredUuidByName(String rawName) {
        if (rawName == null) return null;
        String name = rawName.trim();
        if (name.isEmpty()) return null;

        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online.getUniqueId();

        MongoCollection<Document> collection = getCollection();
        if (collection == null) return null;

        Document doc = collection.find(
                Filters.regex("name", Pattern.compile("^" + Pattern.quote(name) + "$", Pattern.CASE_INSENSITIVE))
        ).projection(new Document("_id", 1).append("name", 1)).first();

        if (doc == null) return null;
        String id = doc.getString("_id");
        if (id == null || id.isEmpty()) return null;
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * Returns cached profile data when available; otherwise synchronously loads it once.
     * Use from command paths that must open offline data immediately.
     */
    public PlayerData getOrLoadData(UUID uuid, String fallbackName) {
        PlayerData cached = playerDataMap.get(uuid);
        if (cached != null) return cached;

        String loadName = fallbackName;
        if (loadName == null || loadName.trim().isEmpty()) {
            MongoCollection<Document> collection = getCollection();
            if (collection != null) {
                Document doc = collection.find(Filters.eq("_id", uuid.toString()))
                        .projection(new Document("name", 1))
                        .first();
                if (doc != null) loadName = doc.getString("name");
            }
        }
        if (loadName == null || loadName.trim().isEmpty()) {
            loadName = uuid.toString();
        }

        loadProfile(uuid, loadName);
        return playerDataMap.get(uuid);
    }

    /**
     * Returns true if this player has a Mongo document (has played before).
     * Returns false if this is their first join.
     */
    public boolean hasPlayedBefore(UUID uuid) {
        return returningPlayerCache.getOrDefault(uuid, false);
    }

    /** True once for veterans who rejoined after a deliberate Mongo season wipe. */
    public boolean consumeFreshPostWipeProfile(UUID uuid) {
        if (uuid == null) return false;
        return freshPostWipeProfiles.remove(uuid);
    }

    /** Join number allocated at pre-login for a brand-new player, or -1 if unavailable. */
    public int getPendingFirstJoinNumber(UUID uuid) {
        Integer n = pendingFirstJoinNumbers.get(uuid);
        return n != null ? n : -1;
    }

    public void clearPendingFirstJoinNumber(UUID uuid) {
        pendingFirstJoinNumbers.remove(uuid);
    }

    /**
     * Atomically increments the network-wide first-join counter in Mongo.
     * Seeds from existing player count on first use.
     */
    private int allocateFirstJoinNumber() {
        try {
            MongoManager mongo = plugin.getMongoManager();
            if (mongo == null || !mongo.isConnected()) return -1;

            MongoCollection<Document> meta = mongo.getServerMetaCollection();
            MongoCollection<Document> players = mongo.getPlayerCollection();
            if (meta == null || players == null) return -1;

            if (meta.find(Filters.eq("_id", COUNTERS_DOC_ID)).first() == null) {
                int offset = plugin.getConfig().getInt("messages.first-join-counter-offset", 0);
                long seed = players.countDocuments() + offset;
                try {
                    meta.insertOne(new Document("_id", COUNTERS_DOC_ID).append("firstJoinCounter", seed));
                } catch (MongoWriteException ex) {
                    if (ex.getError().getCode() != 11000) throw ex;
                }
            }

            Document updated = meta.findOneAndUpdate(
                    Filters.eq("_id", COUNTERS_DOC_ID),
                    Updates.inc("firstJoinCounter", 1),
                    new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER)
            );
            if (updated == null) return -1;
            Object val = updated.get("firstJoinCounter");
            return val instanceof Number ? ((Number) val).intValue() : -1;
        } catch (Exception e) {
            plugin.getLogger().warning("[PlayerData] Failed to allocate first-join number: " + e.getMessage());
            return -1;
        }
    }

    public void saveProfile(UUID uuid) { saveData(uuid); }
    public void savePlayer(UUID uuid)  { saveData(uuid); }

    public void loadPlayer(Player p) {
        if (!playerDataMap.containsKey(p.getUniqueId()))
            loadProfile(p.getUniqueId(), p.getName());
    }

    public void addKill(Player p)    { PlayerData d = getData(p); if (d != null) d.addKill(); }
    public void addDeath(Player p)   { PlayerData d = getData(p); if (d != null) d.addDeath(); }
    public void addAssist(Player p)  { PlayerData d = getData(p); if (d != null) d.addAssist(); }
    public int  getKills(UUID uuid)  { PlayerData d = getData(uuid); return d != null ? d.getKills()  : 0; }
    public int  getDeaths(UUID uuid) { PlayerData d = getData(uuid); return d != null ? d.getDeaths() : 0; }
    public int  getStreak(UUID uuid) { PlayerData d = getData(uuid); return d != null ? d.getCurrentStreak() : 0; }

    public int      getTokens(UUID uuid)                   { return tokensMap.getOrDefault(uuid, 0); }
    public void     setTokens(UUID uuid, int amount)       { tokensMap.put(uuid, amount); }
    public void     addTokens(UUID uuid, int amount)       { tokensMap.merge(uuid, amount, Integer::sum); }
    public boolean  removeTokens(UUID uuid, int amount) {
        int current = tokensMap.getOrDefault(uuid, 0);
        if (current < amount) return false;
        tokensMap.put(uuid, current - amount);
        return true;
    }

    public int      getMobCoins(UUID uuid)                   { return mobCoinsMap.getOrDefault(uuid, 0); }
    public void     setMobCoins(UUID uuid, int amount)       { mobCoinsMap.put(uuid, Math.max(0, amount)); }
    public void     addMobCoins(UUID uuid, int amount)       { if (amount > 0) mobCoinsMap.merge(uuid, amount, Integer::sum); }
    public boolean  removeMobCoins(UUID uuid, int amount) {
        int current = mobCoinsMap.getOrDefault(uuid, 0);
        if (current < amount) return false;
        mobCoinsMap.put(uuid, current - amount);
        return true;
    }

    public boolean hasClaimedReclaim(UUID uuid, String mapId) {
        PlayerData d = getData(uuid);
        return d != null && d.hasClaimedReclaim(mapId);
    }

    public String getClaimedReclaimPack(UUID uuid, String mapId) {
        PlayerData d = getData(uuid);
        return d != null ? d.getClaimedReclaimPack(mapId) : null;
    }

    public boolean markReclaimClaimed(UUID uuid, String mapId) {
        return markReclaimClaimed(uuid, mapId, null);
    }

    public boolean markReclaimClaimed(UUID uuid, String mapId, String packId) {
        PlayerData d = getData(uuid);
        if (d == null || mapId == null || mapId.trim().isEmpty()) return false;
        if (packId != null && !packId.trim().isEmpty()) {
            d.setClaimedReclaimPack(mapId, packId);
        } else {
            d.addClaimedReclaim(mapId);
        }
        saveData(uuid);
        return true;
    }

    public boolean clearReclaimClaim(UUID uuid, String mapId) {
        PlayerData d = getData(uuid);
        if (d == null || mapId == null || mapId.trim().isEmpty()) return false;
        boolean had = d.hasClaimedReclaim(mapId) || d.getClaimedReclaimPack(mapId) != null;
        d.removeClaimedReclaim(mapId);
        saveData(uuid);
        return had;
    }

    public int getVirtualCrateKeys(UUID uuid, String crateId) {
        PlayerData d = getData(uuid);
        return d != null ? d.getVirtualCrateKeys(crateId) : 0;
    }

    public void setVirtualCrateKeys(UUID uuid, String crateId, int amount) {
        if (uuid == null || crateId == null) return;
        int safe = Math.max(0, amount);
        PlayerData d = getData(uuid);
        String key = crateId.trim().toLowerCase(Locale.ROOT);
        if (d != null) {
            d.setVirtualCrateKeys(key, safe);
            saveData(uuid);
        } else {
            applyVirtualCrateKeysOffline(uuid, key, Updates.set("virtualCrateKeys." + key, safe));
        }
    }

    public void addVirtualCrateKeys(UUID uuid, String crateId, int amount) {
        if (uuid == null || crateId == null || amount == 0) return;
        String key = crateId.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) return;
        PlayerData d = getData(uuid);
        if (d != null) {
            d.addVirtualCrateKeys(key, amount);
            saveData(uuid);
        } else {
            applyVirtualCrateKeysOffline(uuid, key, Updates.inc("virtualCrateKeys." + key, amount));
        }
    }

    public boolean removeVirtualCrateKeys(UUID uuid, String crateId, int amount) {
        if (uuid == null || crateId == null) return false;
        if (amount <= 0) return true;
        String key = crateId.trim().toLowerCase(Locale.ROOT);
        PlayerData d = getData(uuid);
        if (d == null) return false;
        if (!d.removeVirtualCrateKeys(key, amount)) return false;
        saveData(uuid);
        return true;
    }

    private void applyVirtualCrateKeysOffline(UUID uuid, String crateId, org.bson.conversions.Bson update) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            MongoCollection<Document> collection = getCollection();
            if (collection == null) return;
            try {
                collection.updateOne(
                        Filters.eq("_id", uuid.toString()),
                        update,
                        new UpdateOptions().upsert(false));
            } catch (Exception e) {
                plugin.getLogger().warning("[VirtualKeys] Offline update failed for " + uuid + "/" + crateId + ": " + e.getMessage());
            }
        });
    }

    public int getJailCredits(UUID uuid) {
        PlayerData d = getData(uuid);
        return d != null ? d.getJailCredits() : 0;
    }

    public void setJailCredits(UUID uuid, int amount) {
        int safe = Math.max(0, amount);
        PlayerData d = getData(uuid);
        if (d != null) {
            d.setJailCredits(safe);
        } else {
            applyJailCreditsOffline(uuid, Updates.set("jailCredits", safe));
        }
    }

    public void addJailCredits(UUID uuid, int amount) {
        if (amount == 0) return;
        PlayerData d = getData(uuid);
        if (d != null) {
            d.setJailCredits(Math.max(0, d.getJailCredits() + amount));
        } else {
            applyJailCreditsOffline(uuid, Updates.inc("jailCredits", amount));
        }
    }

    public boolean removeJailCredits(UUID uuid, int amount) {
        if (amount <= 0) return true;
        PlayerData d = getData(uuid);
        if (d == null) return false;
        if (d.getJailCredits() < amount) return false;
        d.setJailCredits(d.getJailCredits() - amount);
        return true;
    }

    private void applyJailCreditsOffline(UUID uuid, org.bson.conversions.Bson update) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            MongoCollection<Document> collection = getCollection();
            if (collection == null) return;
            try {
                collection.updateOne(
                        Filters.eq("_id", uuid.toString()),
                        update,
                        new UpdateOptions().upsert(false));
            } catch (Exception e) {
                plugin.getLogger().warning("[JailCredits] Offline update failed for " + uuid + ": " + e.getMessage());
            }
        });
    }

    public void setBalanceOffline(UUID uuid, double balance, String name) {
        if (uuid == null) return;
        double safe = balance;
        if (!Double.isFinite(safe) || safe < 0D) safe = 0D;
        applyBalanceOffline(uuid, Updates.set("balance", safe), name, false);
    }

    /** Upserts balance for one-shot Essentials imports. */
    public void importBalance(UUID uuid, double balance, String name) {
        if (uuid == null) return;
        double safe = balance;
        if (!Double.isFinite(safe) || safe < 0D) safe = 0D;
        applyBalanceOffline(uuid, Updates.set("balance", safe), name, true);
    }

    private void applyBalanceOffline(UUID uuid, org.bson.conversions.Bson balanceUpdate, String name, boolean upsert) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            MongoCollection<Document> collection = getCollection();
            if (collection == null) return;
            try {
                org.bson.conversions.Bson update = balanceUpdate;
                if (name != null && !name.trim().isEmpty()) {
                    update = Updates.combine(balanceUpdate, Updates.set("name", name.trim()));
                }
                collection.updateOne(
                        Filters.eq("_id", uuid.toString()),
                        update,
                        new UpdateOptions().upsert(upsert));
            } catch (Exception e) {
                plugin.getLogger().warning("[Balance] Offline update failed for " + uuid + ": " + e.getMessage());
            }
        });
    }

    public String   getChatColor(UUID uuid)                  { return chatColorMap.getOrDefault(uuid, "&f"); }
    public void     setChatColor(UUID uuid, String color)    { chatColorMap.put(uuid, (color == null || color.isEmpty()) ? "&f" : color); }

    /** Empty string = use the rank's default name color. */
    public String   getRankColor(UUID uuid) {
        String c = rankColorMap.get(uuid);
        return c == null ? "" : c;
    }

    public void     setRankColor(UUID uuid, String color) {
        if (color == null || color.isEmpty()) {
            rankColorMap.put(uuid, "");
        } else {
            rankColorMap.put(uuid, color);
        }
    }

    public String   getNickname(UUID uuid) {
        String nick = nicknameMap.get(uuid);
        return (nick == null || nick.trim().isEmpty()) ? null : nick.trim();
    }

    public void     setNickname(UUID uuid, String nick) {
        if (nick == null || nick.trim().isEmpty()) {
            nicknameMap.remove(uuid);
        } else {
            nicknameMap.put(uuid, nick.trim());
        }
    }

    public int      getTargetProgress(UUID uuid)             { return targetProgressMap.getOrDefault(uuid, 0); }
    public void     setTargetProgress(UUID uuid, int amount) { targetProgressMap.put(uuid, Math.max(0, amount)); }
    public void     addTargetProgress(UUID uuid, int amount) {
        if (amount <= 0) return;
        targetProgressMap.merge(uuid, amount, Integer::sum);
    }

    public int      getTargetKills(UUID uuid) { return targetKillsMap.getOrDefault(uuid, 0); }
    public void     addTargetKill(UUID uuid) {
        targetKillsMap.merge(uuid, 1, Integer::sum);
        PlayerData d = playerDataMap.get(uuid);
        if (d != null) d.setTargetKills(targetKillsMap.get(uuid));
    }

    public void     setLastLocation(UUID uuid, Location l) { lastLocationMap.put(uuid, l); }
    public Location getLastLocation(UUID uuid)             { return lastLocationMap.get(uuid); }

    public void saveInventoryToData(Player p) {
        EventManager em = plugin.getEventManager();
        if (em != null && em.persistStashedInventoryToData(p)) {
            return;
        }
        saveInventoryToData(p, p.getInventory().getContents(), p.getInventory().getArmorContents());
    }

    /**
     * Writes the given contents/armor into the in-memory profile (and queues a Mongo save).
     * Used for live inventory and for minigame PvP stashes so autosave never persists an event kit.
     */
    public void saveInventoryToData(Player p, ItemStack[] contents, ItemStack[] armor) {
        if (p == null) return;
        UUID uuid = p.getUniqueId();
        storedInventoryMap.put(uuid, BukkitSerialization.toBase64(contents));

        // Keep the profile snapshots that offline admin tools read in sync
        // with the player's live inventory state. Custom ender chest uses
        // PlayerData.enderChestData (EnderChestCommand) — not vanilla getEnderChest().
        PlayerData data = playerDataMap.get(uuid);
        if (data != null) {
            data.setInventoryData(BukkitSerialization.toBase64(contents));
            data.setArmorData(BukkitSerialization.toBase64(armor != null ? armor : new ItemStack[0]));
        }

        saveData(uuid);
    }

    public long getKitCooldown(UUID uuid, String kitName) {
        Map<String, Long> map = kitCooldownsMap.get(uuid);
        return map != null ? map.getOrDefault(kitName, 0L) : 0L;
    }

    public void setKitCooldown(UUID uuid, String kitName, long time) {
        kitCooldownsMap.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(kitName, time);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // BATTLE PASS ENGINE
    //
    //  apexXp / apexLevel = Battle Pass tiers (separate from profileXp/level)
    //  Use these for /pass GUI, tier rewards, battle pass display
    //  Use PlayerData.getProfileLevel() for the global profile level on scoreboard
    // ─────────────────────────────────────────────────────────────────────────

    /** Total cumulative Battle Pass XP (never resets). */
    public int getTotalApexXP(UUID uuid) { return apexXpMap.getOrDefault(uuid, 0); }

    public int getMaxBattlePassLevel() {
        return Math.max(1, plugin.getConfig().getInt("battle-pass.max-level", 200));
    }

    public void invalidateBattlePassThresholdCache() {
        cachedBattlePassMaxLevel = -1;
        battlePassTierStarts = null;
    }

    private void ensureBattlePassThresholds() {
        int max = getMaxBattlePassLevel();
        if (battlePassTierStarts != null && cachedBattlePassMaxLevel == max) return;

        int[] starts = new int[max + 1];
        int cumulative = 0;
        starts[1] = 0;
        for (int lvl = 1; lvl < max; lvl++) {
            cumulative += getXPRequiredForTierUncached(lvl);
            starts[lvl + 1] = cumulative;
        }
        battlePassTierStarts = starts;
        cachedBattlePassMaxLevel = max;
    }

    private int getXPRequiredForTierUncached(int level) {
        if (level < 100) {
            return Math.max(1, plugin.getConfig().getInt("battle-pass.legacy-xp-per-tier", 1000));
        }
        int base = plugin.getConfig().getInt("battle-pass.xp-per-tier-base", 3500);
        int scale = plugin.getConfig().getInt("battle-pass.xp-per-tier-scale", 25);
        return base + (level - 100) * scale;
    }

    /** XP needed to advance from {@code level} to {@code level + 1}. */
    public int getXPRequiredForTier(int level) {
        if (level >= getMaxBattlePassLevel()) return 0;
        return getXPRequiredForTierUncached(level);
    }

    /** Current Battle Pass tier (1-indexed, caps at configured max). */
    public int getApexLevel(UUID uuid) {
        ensureBattlePassThresholds();
        int total = getTotalApexXP(uuid);
        int max = getMaxBattlePassLevel();
        for (int lvl = max; lvl >= 1; lvl--) {
            if (total >= battlePassTierStarts[lvl]) return lvl;
        }
        return 1;
    }

    /** XP earned within the current Battle Pass tier. */
    public int getApexXP(UUID uuid) {
        ensureBattlePassThresholds();
        int level = getApexLevel(uuid);
        return getTotalApexXP(uuid) - battlePassTierStarts[level];
    }

    /** XP needed to complete the current Battle Pass tier. */
    public int getXPToNextLevel(int currentLevel) {
        return getXPRequiredForTier(currentLevel);
    }

    /**
     * Adds Battle Pass XP and fires a level-up notification if a new tier is reached.
     * This does NOT affect profileXp — call data.addProfileXp() separately for that.
     */
    public void addApexXp(Player p, int amount) {
        if (amount <= 0) return;
        double mult = plugin.getConfig().getDouble("battle-pass.xp-grant-multiplier", 1.0D);
        mult = Math.max(0.0D, Math.min(1.0D, mult));
        int grant = Math.max(1, (int) Math.round(amount * mult));
        UUID u = p.getUniqueId();
        int oldLevel = getApexLevel(u);
        apexXpMap.merge(u, grant, Integer::sum);
        int newLevel = getApexLevel(u);
        if (newLevel > oldLevel && newLevel <= getMaxBattlePassLevel()) {
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 0.8f);
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8\n &6&lBATTLE PASS LEVEL UP\n &7You have reached &fTier " + newLevel + "&7!\n &eType &n/pass&r &eto claim your new rewards.\n&8"));
        }
    }

    /**
     * Sets Battle Pass tier. Progress within the tier resets to 0 unless {@code progressXp} is set.
     */
    public void setApexLevel(UUID uuid, int level) {
        setApexLevel(uuid, level, 0);
    }

    public void setApexLevel(UUID uuid, int level, int progressXp) {
        ensureBattlePassThresholds();
        int tier = Math.max(1, Math.min(level, getMaxBattlePassLevel()));
        int req = getXPRequiredForTierUncached(tier);
        int prog = req <= 0 ? 0 : Math.max(0, Math.min(progressXp, req - 1));
        apexXpMap.put(uuid, battlePassTierStarts[tier] + prog);
    }

    /**
     * Scales profile XP grants for players at level 100+ (battle pass XP is unaffected).
     */
    public int scaleProfileXpGrant(Player p, int amount) {
        if (p == null || amount <= 0) return 0;

        PlayerData data = getData(p);
        if (data == null || data.getProfileLevel() < 100) return amount;

        double scale = plugin.getConfig().getDouble("progression-xp.profile-xp-scale-at-100-plus", 0.25D);
        scale = Math.max(0.0D, Math.min(1.0D, scale));
        if (scale <= 0.0D) return 0;
        return Math.max(1, (int) Math.round(amount * scale));
    }

    /** Grants scaled profile XP and refreshes prestige attributes. */
    public void grantProfileXp(Player p, int amount) {
        if (p == null || amount <= 0) return;

        PlayerData data = getData(p);
        if (data == null) return;

        data.addProfileXp(scaleProfileXpGrant(p, amount));
        applyPrestigeAttributes(p);
    }

    /**
     * Grants both progression tracks at once:
     * - Profile XP (chat/profile level)
     * - Battle Pass XP (apexXp / pass tiers)
     */
    public void addProgressionXp(Player p, int amount) {
        if (p == null || amount <= 0) return;

        grantProfileXp(p, amount);
        addApexXp(p, amount);
    }

    /**
     * Playtime / AFK hourly grants. Battle pass XP always applies; profile XP is skipped at 100+
     * when {@code progression-xp.profile-xp-passive-disabled-at-100-plus} is true.
     */
    public void addPassiveProgressionXp(Player p, int amount) {
        if (p == null || amount <= 0) return;

        if (shouldGrantPassiveProfileXp(p)) {
            grantProfileXp(p, amount);
        }
        addApexXp(p, amount);
    }

    private boolean shouldGrantPassiveProfileXp(Player p) {
        if (!plugin.getConfig().getBoolean("progression-xp.profile-xp-passive-disabled-at-100-plus", true)) {
            return true;
        }
        PlayerData data = getData(p);
        return data == null || data.getProfileLevel() < 100;
    }

    public double getPrestigeDamageBonus(Player p) {
        if (p == null) return 0.0D;
        PlayerData data = getData(p);
        return data != null ? data.getPrestigeDamageBonus() : 0.0D;
    }

    public double getPrestigeHealthBonusHearts(Player p) {
        if (p == null) return 0.0D;
        PlayerData data = getData(p);
        return data != null ? data.getPrestigeHealthBonusHearts() : 0.0D;
    }

    /**
     * Applies prestige max-health scaling.
     * Bukkit 1.8 uses 20.0 as base max health (10 hearts).
     */
    public void applyPrestigeAttributes(Player p) {
        if (p == null || !p.isOnline()) return;

        double bonusHearts = getPrestigeHealthBonusHearts(p);
        double scaledMaxHealth = 20.0D + (bonusHearts * 2.0D);
        if (scaledMaxHealth < 20.0D) scaledMaxHealth = 20.0D;

        if (Math.abs(p.getMaxHealth() - scaledMaxHealth) > 0.001D) {
            p.setMaxHealth(scaledMaxHealth);
        }
        if (p.getHealth() > scaledMaxHealth) {
            p.setHealth(scaledMaxHealth);
        }
    }

    public boolean hasApexPlus(UUID uuid)           { return apexPlusMap.getOrDefault(uuid, false); }
    public void    setApexPlus(UUID uuid, boolean v) { apexPlusMap.put(uuid, v); saveData(uuid); }

    public boolean hasClaimedPassReward(UUID uuid, int level) {
        List<Integer> list = passRewardsMap.get(uuid);
        return list != null && list.contains(level);
    }

    public boolean hasClaimedPremiumReward(UUID uuid, int level) {
        List<Integer> list = premiumRewardsMap.get(uuid);
        return list != null && list.contains(level);
    }

    public void setPassRewardClaimed(UUID uuid, int level) {
        passRewardsMap.computeIfAbsent(uuid, k -> new CopyOnWriteArrayList<>()).add(level);
        // Persist immediately so claim state survives a crash / restart.
        saveData(uuid);
    }

    public void setPremiumRewardClaimed(UUID uuid, int level) {
        premiumRewardsMap.computeIfAbsent(uuid, k -> new CopyOnWriteArrayList<>()).add(level);
        saveData(uuid);
    }

    /** Clears Battle Pass reward claim tracking for a player. */
    public void clearPassRewardClaims(UUID uuid) {
        if (uuid == null) return;
        passRewardsMap.put(uuid, new CopyOnWriteArrayList<Integer>());
        premiumRewardsMap.put(uuid, new CopyOnWriteArrayList<Integer>());
    }

    /** Clears kit cooldown hot-map entries for admin wipe. */
    public void clearKitCooldowns(UUID uuid) {
        if (uuid == null) return;
        kitCooldownsMap.remove(uuid);
        PlayerData data = getData(uuid);
        if (data != null && data.getKitCooldowns() != null) {
            data.getKitCooldowns().clear();
        }
    }

    /** Clears legacy stored-inventory snapshot map entry. */
    public void clearStoredInventorySnapshot(UUID uuid) {
        if (uuid == null) return;
        storedInventoryMap.remove(uuid);
    }
}
