package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.clans.TeamChallengeType;
import gg.theapex.core.clans.TeamUpgrade;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.Outpost.*;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ContestPresence;
import gg.theapex.core.utils.TitleUtils;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.Locale;

public class OutpostManager {

    /** Retired outpost config ids — never loaded or shown in /outpost menu. */
    private static final Set<String> DEPRECATED_OUTPOST_IDS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("vault", "drip")));

    private final ApexCore plugin;
    private static OutpostManager instance;

    private final Map<String, Outpost> outposts = new LinkedHashMap<>();
    private final Map<String, Outpost> outpostsByRegionIdLower = new HashMap<>();

    // Runtime caches
    private final Map<String, Clan> controllerCache = new ConcurrentHashMap<>();
    private final Map<String, Clan> capperCache = new ConcurrentHashMap<>();

    // Reward task tracking
    private final Map<String, Map<OutpostRewardType, BukkitRunnable>> rewardTasks = new ConcurrentHashMap<>();
    private final Map<String, Map<OutpostRewardType, Long>> nextRewardTimes = new ConcurrentHashMap<>();
    /** Random-interval rewards (Drip / Mint / etc.): self-rescheduling delayed tasks. */
    private final Map<String, Map<OutpostRewardType, VariableRewardJob>> variableRewardJobs = new ConcurrentHashMap<>();

    /** Outpost Keys upgrade: one Vote-key timer per held site. */
    private final Map<String, BukkitRunnable> outpostKeyTasks = new ConcurrentHashMap<>();
    private final Map<String, Long> nextOutpostKeyTimes = new ConcurrentHashMap<>();

    /**
     * Next clan-points drip amount already rolled for holo / UI (e.g. "12 Team Points in …").
     * Key = config outpost id (e.g. {@code shrine}, {@code drip}).
     */
    private final Map<String, Double> nextClanPointsDripPreview = new ConcurrentHashMap<>();

    /** One 5-minute warning per scheduled payout ({@code outpostId:rewardType:cycleAtMs}). */
    private final Map<String, Long> rewardUpcomingWarnSentForCycle = new ConcurrentHashMap<>();

    public static final String PREFIX = ChatUtil.channel("APEX");

    // Post-capture lock
    private final Map<String, Long> outpostLocks = new HashMap<>();

    // Contested decay: tracks last time players were present, and tick accumulator for -1% per 2 min
    private final Map<String, Long> lastContestTime = new ConcurrentHashMap<>();
    private final Map<String, Long> capturedAtTime = new ConcurrentHashMap<>();

    // Contested broadcast throttle: prevents spam — max once per 30s per outpost
    private final Map<String, Long> lastContestedBroadcastTime = new ConcurrentHashMap<>();

    /** Outpost Alarm throttle: per-site cooldown so step-in/out cannot spam alerts. */
    private final Map<String, Long> lastAlarmTime = new ConcurrentHashMap<>();

    /**
     * Entrenchment drain skip counter per site. Advances only on successful drain
     * advantage ticks; reset when the site is not draining so leftover ticks cannot
     * burst the next peel.
     */
    private final Map<String, Integer> entrenchmentDrainTick = new ConcurrentHashMap<>();

    /**
     * Last clan that held a now-neutral site — drives Outpost Recovery.
     * Runtime only; wiped with the process (map reset clears clan docs anyway).
     */
    private final Map<String, Clan> lastHolderCache = new ConcurrentHashMap<>();

    /** Solo players in an outpost WG region: occasional capture hint (no progress without a team). */
    private final Map<UUID, Long> soloOutpostHintThrottle = new ConcurrentHashMap<>();

    /** Throttle post-capture lock action bars: key {@code outpostId:playerUuid}. */
    private final Map<String, Long> lockActionbarThrottle = new ConcurrentHashMap<>();

    /** Per-player capture lock after finishing a take. Restart clears. */
    private final Map<UUID, Long> playerCaptureLockUntil = new ConcurrentHashMap<>();

    // Domination tracking: clans that have already received a domination broadcast this session
    private final Set<String> dominationAlerted = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private final Set<String> holdNeutralWarnSent = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    // Buff tracking
    private BukkitRunnable buffTask;
    private final Set<UUID> buffedPlayers = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private BukkitRunnable tickTask;
    private WorldGuardPlugin wg;

    private static final String STATE_FILE = "outposts_state.yml";
    private File outpostStateFile;
    private YamlConfiguration outpostState;

    public OutpostManager(ApexCore plugin) {
        this.plugin = plugin;
        instance = this;
        setupWorldGuard();
        loadOutpostStateFile();
        migrateWellSeed();
        loadOutpostsFromConfig();
        migrateOwnersToStateFile();
        rebuildRegionIndex();
        if (!capturedAtTime.isEmpty()) {
            saveOutposts();
        }
        startTickTask();
        startBuffTask();
    }

    private void setupWorldGuard() {
        Plugin wgPlugin = Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wgPlugin instanceof WorldGuardPlugin) this.wg = (WorldGuardPlugin) wgPlugin;
    }

    public static OutpostManager getInstance() { return instance; }

    public void shutdown() {
        if (tickTask != null) tickTask.cancel();
        if (buffTask != null) buffTask.cancel();
        cancelAllRewardTasks();
        saveOutposts();
    }

    /**
     * Reloads outposts from {@code config.yml} after {@link ApexCore#reloadConfig()} (or disk reload).
     * Clears runtime capture state, locks, and reward timers; reapplies owners from config.
     */
    public synchronized void reloadFromConfig() {
        cancelAllRewardTasks();
        outposts.clear();
        outpostsByRegionIdLower.clear();
        controllerCache.clear();
        capperCache.clear();
        lastContestTime.clear();
        lastContestedBroadcastTime.clear();
        outpostLocks.clear();
        dominationAlerted.clear();
        lockActionbarThrottle.clear();
        soloOutpostHintThrottle.clear();
        rewardUpcomingWarnSentForCycle.clear();
        lastAlarmTime.clear();
        entrenchmentDrainTick.clear();
        lastHolderCache.clear();
        capturedAtTime.clear();
        holdNeutralWarnSent.clear();
        playerCaptureLockUntil.clear();
        loadOutpostStateFile();
        migrateWellSeed();
        loadOutpostsFromConfig();
        rebuildRegionIndex();
        if (!capturedAtTime.isEmpty()) {
            saveOutposts();
        }
    }

    /**
     * Full ownership + capture wipe for map/season reset.
     * Keeps center coordinates in {@code outposts_state.yml}; clears all owners to None.
     */
    public synchronized void clearAllForSeasonReset() {
        cancelAllRewardTasks();

        for (Outpost outpost : outposts.values()) {
            outpost.setController(null);
            outpost.setCapper(null);
            outpost.resetCap();
            String path = outpost.getId().toLowerCase(Locale.ROOT);
            if (outpostState != null) {
                outpostState.set(path + ".owner", "None");
                outpostState.set(path + ".captured-at", null);
                outpostState.set(path + ".lock-until", null);
            }
        }

        controllerCache.clear();
        capperCache.clear();
        lastContestTime.clear();
        lastContestedBroadcastTime.clear();
        outpostLocks.clear();
        dominationAlerted.clear();
        lockActionbarThrottle.clear();
        soloOutpostHintThrottle.clear();
        rewardUpcomingWarnSentForCycle.clear();
        lastAlarmTime.clear();
        entrenchmentDrainTick.clear();
        lastHolderCache.clear();
        capturedAtTime.clear();
        holdNeutralWarnSent.clear();
        playerCaptureLockUntil.clear();

        saveOutpostStateFile();
        plugin.getLogger().info("[OutpostManager] Cleared all outpost owners for season reset.");
    }

    // =========================================================================
    // TICK ENGINE
    // =========================================================================

    private void startTickTask() {
        if (tickTask != null) tickTask.cancel();
        tickTask = new BukkitRunnable() {
            @Override public void run() { tickAllOutposts(); }
        };
        tickTask.runTaskTimer(plugin, 20L, 20L);
    }

    private void tickAllOutposts() {
        if (wg == null || outpostsByRegionIdLower.isEmpty()) return;

        Map<World, RegionManager> rmByWorld = new HashMap<>();
        final Map<UUID, Clan> clanLookup = new HashMap<>();
        final Map<Outpost, Map<UUID, List<Player>>> playersByClanByOutpost = new HashMap<>();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR
                    || p.getGameMode() == GameMode.CREATIVE) {
                continue;
            }
            Clan clan = plugin.getClanManager().getClanByPlayer(p);
            if (clan == null) continue;
            UUID clanId = safeClanUuid(clan);
            if (clanId == null) continue;

            clanLookup.put(clanId, clan);

            World w = p.getWorld();
            RegionManager rm = rmByWorld.computeIfAbsent(w, world -> {
                try { return wg.getRegionManager(world); } catch (Exception e) { return null; }
            });
            if (rm == null) continue;

            ApplicableRegionSet set;
            try {
                set = rm.getApplicableRegions(p.getLocation());
            } catch (Throwable t) {
                continue;
            }

            for (ProtectedRegion r : set) {
                if (r == null) continue;
                Outpost op = outpostsByRegionIdLower.get(r.getId().toLowerCase());
                if (op == null) continue;
                playersByClanByOutpost
                        .computeIfAbsent(op, k -> new HashMap<>())
                        .computeIfAbsent(clanId, k -> new ArrayList<>())
                        .add(p);
            }
        }

        for (Outpost outpost : outposts.values()) {
            tickOutpost(outpost, playersByClanByOutpost.get(outpost), clanLookup);
        }

        tickUpcomingRewardWarnings();
        tickSoloOutpostHints();
    }

    private void tickSoloOutpostHints() {
        if (wg == null || outpostsByRegionIdLower.isEmpty()) return;
        long now = System.currentTimeMillis();
        long interval = plugin.getConfig().getLong("outposts.solo-hint-interval-ms", 10_000L);
        if (interval < 2_000L) interval = 2_000L;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (plugin.getClanManager().getClanByPlayer(p) != null) continue;
            Outpost op = findOutpostCovering(p);
            if (op == null) continue;
            long last = soloOutpostHintThrottle.getOrDefault(p.getUniqueId(), 0L);
            if (now - last < interval) continue;
            soloOutpostHintThrottle.put(p.getUniqueId(), now);
            if (isPopulationClosed(op)) {
                TitleUtils.sendActionBar(p, ApexTheme.barOutpostClosed(
                        op.getDisplayName(), getPopulationMinOnline(op)));
                continue;
            }
            TitleUtils.sendActionBar(p, ChatUtil.color("&eJoin a team to capture &f" + op.getDisplayName()));
        }
    }

    private Outpost findOutpostCovering(Player p) {
        try {
            RegionManager rm = wg.getRegionManager(p.getWorld());
            if (rm == null) return null;
            ApplicableRegionSet set = rm.getApplicableRegions(p.getLocation());
            for (ProtectedRegion r : set) {
                if (r == null) continue;
                Outpost op = outpostsByRegionIdLower.get(r.getId().toLowerCase());
                if (op != null) return op;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /** Action bar for clans standing in a post-capture locked zone (defenders vs attackers). */
    private void tickPostCaptureLockFeedback(Outpost outpost, long lockUntil, Map<UUID, List<Player>> byClan) {
        if (byClan == null || byClan.isEmpty()) return;
        UUID ownerId = outpost.getController();
        long remainSec = Math.max(0L, (lockUntil - System.currentTimeMillis()) / 1000L);
        String timeStr = formatLockCountdown(remainSec);
        long now = System.currentTimeMillis();
        long throttleMs = plugin.getConfig().getLong("outposts.lock-actionbar-interval-ms", 4000L);
        if (throttleMs < 1500L) throttleMs = 1500L;

        for (Map.Entry<UUID, List<Player>> e : byClan.entrySet()) {
            boolean isOwner = ownerId != null && ownerId.equals(e.getKey());
            for (Player pl : e.getValue()) {
                String tKey = outpost.getId() + ":" + pl.getUniqueId();
                Long last = lockActionbarThrottle.get(tKey);
                if (last != null && now - last < throttleMs) continue;
                lockActionbarThrottle.put(tKey, now);
                TitleUtils.sendActionBar(pl, ApexTheme.barOutpostLock(outpost.getDisplayName(), isOwner, timeStr));
            }
        }
    }

    private static String formatLockCountdown(long totalSeconds) {
        if (totalSeconds <= 0L) return "0s";
        long h = totalSeconds / 3600L;
        long m = (totalSeconds % 3600L) / 60L;
        long s = totalSeconds % 60L;
        if (h > 0L) return h + "h " + m + "m";
        if (m > 0L) return m + "m " + s + "s";
        return s + "s";
    }

    private List<String> contestingClanNames(Map<UUID, List<Player>> byClan, Map<UUID, Clan> clanLookup) {
        List<String> names = new ArrayList<>();
        for (UUID clanId : byClan.keySet()) {
            Clan clan = clanLookup.get(clanId);
            if (clan == null) clan = plugin.getClanManager().getClanById(clanId);
            names.add(clan != null ? clan.getName() : "Unknown");
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    /** Short action-bar verb for the player's role at this site. */
    private static String resolveOutpostActionVerb(boolean owned, boolean friendly, boolean zoneContested) {
        if (zoneContested) {
            if (friendly) {
                return owned ? "Defending" : "Capturing";
            }
            return owned ? "Contesting" : "Fighting for";
        }
        if (friendly) {
            return owned ? "Securing" : "Capturing";
        }
        return owned ? "Attacking" : "Capturing";
    }

    /** Global contested broadcast body (KitPvP-style). */
    private String formatContestedBroadcast(Outpost outpost, Map<UUID, List<Player>> byClan, Map<UUID, Clan> clanLookup) {
        List<String> names = contestingClanNames(byClan, clanLookup);
        String site = outpost.getDisplayName();
        if (names.size() >= 2) {
            return "&6" + names.get(0) + " &7vs &6" + names.get(1)
                    + (names.size() > 2 ? " &7(+&f" + (names.size() - 2) + "&7)" : "")
                    + " &7at &f" + site + "&7.";
        }
        if (names.size() == 1) {
            return "&6" + names.get(0) + " &7is fighting at &f" + site + "&7.";
        }
        return "&f" + site + " &7is under attack.";
    }

    private void tickOutpost(Outpost outpost, Map<UUID, List<Player>> byClan, Map<UUID, Clan> clanLookup) {
        if (isPopulationClosed(outpost)) {
            tickPopulationClosed(outpost, byClan);
            return;
        }
        if (tickMaxHold(outpost)) return;

        Long lockUntil = outpostLocks.get(outpost.getId());
        long nowMs = System.currentTimeMillis();
        if (lockUntil != null && nowMs < lockUntil) {
            tickPostCaptureLockFeedback(outpost, lockUntil, byClan);
            return;
        }
        if (lockUntil != null) {
            outpostLocks.remove(outpost.getId());
            saveOutpostsDeferred();
        }

        if (byClan == null || byClan.isEmpty()) {
            tickPassive(outpost);
            return;
        }

        Map<UUID, List<Player>> contesting = contestingBodies(outpost, byClan);
        if (contesting == null || contesting.isEmpty()) {
            tickPassive(outpost);
            return;
        }

        // Unlocked bodies present: refresh contest timestamp to reset idle neutralize window.
        lastContestTime.put(outpost.getId(), System.currentTimeMillis());

        // Contested broadcast: 2+ different clans in zone — throttled to once per 30s
        if (contesting.size() >= 2) {
            long now = System.currentTimeMillis();
            long contestedCooldown = plugin.getConfig().getLong("outposts.contested-broadcast-cooldown-ms", 30_000L);
            if (contestedCooldown < 5_000L) contestedCooldown = 5_000L;
            long lastAlert = lastContestedBroadcastTime.getOrDefault(outpost.getId(), 0L);
            if (now - lastAlert > contestedCooldown) {
                lastContestedBroadcastTime.put(outpost.getId(), now);
                ApexTheme.announceOutpostContested(
                        formatContestedBroadcast(outpost, contesting, clanLookup));
            }
        }

        UUID controllerId = outpost.getController();

        // Backfill controller cache
        if (controllerId != null && !controllerCache.containsKey(outpost.getId())) {
            Clan onlineControllerMember = clanLookup.get(controllerId);
            if (onlineControllerMember != null) {
                controllerCache.put(outpost.getId(), onlineControllerMember);
            }
        }

        if (controllerId == null && outpost.getCapper() != null
                && !contesting.containsKey(outpost.getCapper())) {
            outpost.setCapper(null);
            capperCache.remove(outpost.getId());
        }

        // Elect capper from unlocked bodies only
        if (controllerId == null && outpost.getCapper() == null) {
            UUID leadingId = null;
            int leadingCount = 0;
            for (Map.Entry<UUID, List<Player>> e : contesting.entrySet()) {
                if (e.getValue().size() > leadingCount) {
                    leadingCount = e.getValue().size();
                    leadingId = e.getKey();
                }
            }
            if (leadingId != null) {
                Clan leadingClan = clanLookup.get(leadingId);
                if (leadingClan != null) {
                    outpost.setCapper(leadingId);
                    capperCache.put(outpost.getId(), leadingClan);
                }
            }
        }

        // Count strengths and push action bars
        int friendlyStrength = 0;
        int enemyStrength = 0;
        UUID capperId = outpost.getCapper();
        int pct = outpost.getPercentage();
        boolean zoneContested = contesting.size() >= 2;
        String siteName = outpost.getDisplayName();

        for (Map.Entry<UUID, List<Player>> entry : contesting.entrySet()) {
            UUID clanId = entry.getKey();
            List<Player> players = entry.getValue();

            boolean isFriendly = (controllerId != null)
                    ? clanId.equals(controllerId)
                    : clanId.equals(capperId);

            String verb = resolveOutpostActionVerb(controllerId != null, isFriendly, zoneContested);
            String bar = ApexTheme.barOutpost(siteName, verb, pct);

            int activeBodies = players.size();
            for (Player p : players) {
                TitleUtils.sendActionBar(p, bar);
            }

            if (isFriendly) {
                friendlyStrength += activeBodies;
            } else {
                enemyStrength += activeBodies;
            }
        }

        // Outpost Alarm: owning team is alerted when enemies begin pushing the bar.
        if (controllerId != null && enemyStrength > friendlyStrength) {
            Clan owning = controllerCache.get(outpost.getId());
            if (owning == null && plugin.getClanManager() != null) {
                owning = plugin.getClanManager().getClanById(controllerId);
            }
            maybeFireOutpostAlarm(outpost, owning);
        }

        // Apply cap logic
        if (controllerId != null) {
            Clan owning = controllerCache.get(outpost.getId());
            if (owning == null && plugin.getClanManager() != null) {
                owning = plugin.getClanManager().getClanById(controllerId);
            }
            // Default +1 body advantage. Entrenchment slows drain (does not raise the gate).
            int pushThreshold = 1;

            if (enemyStrength >= friendlyStrength + pushThreshold) {
                boolean shouldDrain = true;
                if (owning != null && owning.hasUpgrade(TeamUpgrade.ENTRENCHMENT)) {
                    int divisor = Math.max(1, plugin.getConfig().getInt(
                            "team-upgrades.entrenchment.drain-divisor", 2));
                    if (divisor > 1) {
                        int tick = entrenchmentDrainTick.getOrDefault(outpost.getId(), 0) + 1;
                        entrenchmentDrainTick.put(outpost.getId(), tick);
                        shouldDrain = (tick % divisor == 0);
                    }
                }
                if (shouldDrain) {
                    outpost.decrementCap();
                    if (outpost.getCapTimer() <= 0) {
                        neutralizeOutpost(outpost);
                    }
                }
            } else {
                entrenchmentDrainTick.remove(outpost.getId());
                if (friendlyStrength > enemyStrength) {
                    outpost.incrementCap();
                }
            }
        } else {
            if (friendlyStrength > enemyStrength && capperId != null) {
                outpost.incrementCap();
                if (outpost.isCaptured()) {
                    Clan winner = capperCache.get(outpost.getId());
                    if (winner == null) {
                        winner = clanLookup.get(capperId);
                    }
                    if (winner != null) {
                        handleCapture(outpost, winner, byClan.get(capperId));
                    } else {
                        plugin.getLogger().warning("[OutpostManager] Capture on '" + outpost.getId()
                                + "' aborted: capper clan " + capperId + " has no online members. Resetting.");
                        outpost.resetCap();
                        capperCache.remove(outpost.getId());
                    }
                }
            } else if (enemyStrength > friendlyStrength) {
                outpost.decrementCap();
                if (outpost.getCapTimer() <= 0) {
                    outpost.setCapTimer(0);
                    outpost.setCapper(null);
                    capperCache.remove(outpost.getId());
                }
            }
        }
    }

    /**
     * Sites with {@code min-online} stay dead until the server is busy enough.
     */
    private void tickPopulationClosed(Outpost outpost, Map<UUID, List<Player>> byClan) {
        if (outpost.getController() != null) {
            neutralizeOutpost(outpost, "&7Need &f" + getPopulationMinOnline(outpost) + " &7online.");
        } else if (outpost.getCapper() != null || outpost.getCapTimer() > 0) {
            outpost.resetCap();
            outpost.setCapper(null);
            capperCache.remove(outpost.getId());
        }
        if (byClan == null || byClan.isEmpty()) return;

        long now = System.currentTimeMillis();
        long throttleMs = plugin.getConfig().getLong("outposts.lock-actionbar-interval-ms", 4000L);
        if (throttleMs < 1500L) throttleMs = 1500L;
        String bar = ApexTheme.barOutpostClosed(outpost.getDisplayName(), getPopulationMinOnline(outpost));
        for (List<Player> players : byClan.values()) {
            for (Player pl : players) {
                String tKey = outpost.getId() + ":closed:" + pl.getUniqueId();
                Long last = lockActionbarThrottle.get(tKey);
                if (last != null && now - last < throttleMs) continue;
                lockActionbarThrottle.put(tKey, now);
                TitleUtils.sendActionBar(pl, bar);
            }
        }
    }

    /**
     * Wall-clock max hold: drops a captured site even if it is camped.
     * Runs every tick (lock, occupied, or empty) so sitting on the plate cannot freeze the timer.
     *
     * @return true if the outpost was neutralized this tick
     */
    private boolean tickMaxHold(Outpost outpost) {
        if (outpost.getController() == null) return false;
        int maxHoldMin = resolveMaxHoldMinutes(outpost);
        if (maxHoldMin < 1) return false;

        long now = System.currentTimeMillis();
        Long capturedAt = capturedAtTime.get(outpost.getId());
        if (capturedAt == null) {
            capturedAt = now;
            capturedAtTime.put(outpost.getId(), capturedAt);
        }
        long maxHoldMs = maxHoldMin * 60_000L;
        long heldFor = now - capturedAt;
        if (heldFor >= maxHoldMs) {
            neutralizeOutpost(outpost, "&7Max hold reached (&e" + maxHoldMin + "m&7).");
            return true;
        }
        if (maxHoldMs > 120_000L && heldFor >= maxHoldMs - 120_000L
                && holdNeutralWarnSent.add(outpost.getId())) {
            Clan holder = controllerCache.get(outpost.getId());
            ApexTheme.announceOutpostMaxHoldWarning(
                    outpost.getDisplayName(),
                    holder != null ? holder.getName() : null);
        }
        return false;
    }

    /** Per-site {@code max-hold-minutes}, else global {@code outposts.max-hold-minutes}. 0 = disabled. */
    private int resolveMaxHoldMinutes(Outpost outpost) {
        String perPath = "outposts." + outpost.getId().toLowerCase(Locale.ROOT) + ".max-hold-minutes";
        if (plugin.getConfig().contains(perPath)) {
            int per = plugin.getConfig().getInt(perPath);
            return per < 0 ? 0 : per;
        }
        int global = plugin.getConfig().getInt("outposts.max-hold-minutes", 60);
        return global < 0 ? 0 : global;
    }

    public int getMaxHoldMinutes(Outpost outpost) {
        return outpost == null ? 0 : resolveMaxHoldMinutes(outpost);
    }

    private void tickPassive(Outpost outpost) {
        if (outpost.getController() != null) {
            Long lastContest = lastContestTime.get(outpost.getId());
            long now = System.currentTimeMillis();

            // Full idle neutralize: if no player has been in the zone for idle-neutralize-ms, drop the site.
            // Garrison extends the idle window for the owning team (default 2h → 3h).
            long idleMs = plugin.getConfig().getLong("outposts.idle-neutralize-ms", 7200000L);
            Clan owning = controllerCache.get(outpost.getId());
            if (owning != null && owning.hasUpgrade(TeamUpgrade.GARRISON)) {
                idleMs = plugin.getConfig().getLong(
                        "team-upgrades.garrison.idle-neutralize-ms", 10_800_000L);
            }
            if (lastContest == null) {
                lastContest = capturedAtTime.get(outpost.getId());
            }
            if (lastContest != null && now - lastContest >= idleMs) {
                neutralizeOutpost(outpost, "&7Gone neutral due to inactivity.");
                return;
            }

            // Within the active window: restore cap toward 100% (no partial decay).
            // Untouched for teams with no upgrades — free ~2.2%/s restore stays as-is.
            outpost.incrementCap();
        } else {
            // Outpost Recovery: a neutral, unclaimed, uncontested site the team last
            // held recovers toward 50%, then stops. Cannot self-recapture via this path.
            Clan lastHolder = lastHolderCache.get(outpost.getId());
            if (lastHolder != null
                    && lastHolder.hasUpgrade(TeamUpgrade.OUTPOST_RECOVERY)
                    && outpost.getCapper() == null
                    && plugin.getClanManager() != null
                    && plugin.getClanManager().getClanById(lastHolder.getId()) != null) {
                int recoverPct = Math.max(1, Math.min(99, plugin.getConfig().getInt(
                        "team-upgrades.outpost-recovery.target-percent", 50)));
                int targetTimer = (int) Math.floor(outpost.getMaxCapTime() * (recoverPct / 100.0));
                if (outpost.getCapTimer() < targetTimer) {
                    outpost.incrementCap();
                    if (outpost.getCapTimer() > targetTimer) {
                        outpost.setCapTimer(targetTimer);
                    }
                }
                return;
            }

            // No controller: uncapped progress drains toward 0 when no one is present.
            if (outpost.getCapTimer() > 0) {
                outpost.decrementCap();
                if (outpost.getCapTimer() <= 0) {
                    outpost.setCapTimer(0);
                    outpost.setCapper(null);
                    capperCache.remove(outpost.getId());
                }
            }
        }
    }

    private void maybeFireOutpostAlarm(Outpost outpost, Clan owning) {
        if (outpost == null || owning == null) return;
        if (!owning.hasUpgrade(TeamUpgrade.OUTPOST_ALARM)) return;

        long cooldown = plugin.getConfig().getLong(
                "team-upgrades.outpost-alarm.cooldown-ms", 60_000L);
        if (cooldown < 5_000L) cooldown = 5_000L;
        long now = System.currentTimeMillis();
        long last = lastAlarmTime.getOrDefault(outpost.getId(), 0L);
        if (now - last < cooldown) return;
        lastAlarmTime.put(outpost.getId(), now);

        boolean officersOnly = plugin.getConfig().getBoolean(
                "team-upgrades.outpost-alarm.officers-only", false);
        String msg = ChatUtil.color("&c&l⚠ &7Outpost Alarm: &f" + outpost.getDisplayName()
                + " &7is under attack!");
        for (Player member : owning.getOnlineMembers()) {
            if (officersOnly) {
                ClanRole role = owning.getRole(member.getUniqueId());
                if (role == null || !role.isAtLeast(ClanRole.CAPTAIN)) continue;
            }
            member.sendMessage(msg);
            TitleUtils.sendActionBar(member, msg);
        }
    }

    // =========================================================================
    // CAPTURE / NEUTRALIZE
    // =========================================================================

    private void handleCapture(Outpost outpost, Clan clan, List<Player> onPlate) {
        UUID clanId = safeClanUuid(clan);
        if (clanId == null) {
            plugin.getLogger().warning("[OutpostManager] handleCapture: invalid clan UUID for '"
                    + outpost.getId() + "'. Resetting.");
            outpost.resetCap();
            capperCache.remove(outpost.getId());
            return;
        }

        outpost.setController(clanId);
        capturedAtTime.put(outpost.getId(), System.currentTimeMillis());
        outpost.setCapper(null);
        outpost.setCapTimer(outpost.getMaxCapTime());
        controllerCache.put(outpost.getId(), clan);
        lastHolderCache.put(outpost.getId(), clan);
        capperCache.remove(outpost.getId());
        holdNeutralWarnSent.remove(outpost.getId());

        if (plugin.getAccoladeManager() != null) {
            plugin.getAccoladeManager().onOutpostCaptured(clan);
        }
        if (plugin.getTeamChallengeManager() != null) {
            plugin.getTeamChallengeManager().onEventProgress(clan, TeamChallengeType.OUTPOST_CAPTURES);
        }

        // Schedule rewards first so REWARD_AWARE lock can read next payout times.
        startRewardTasks(outpost);

        long globalLock = plugin.getConfig().getLong("outposts.lock-duration-ms", 15L * 60L * 1000L);
        long intendedLockMs = outpost.resolvePostCaptureLockMs(globalLock);
        long appliedLockMs = resolveAppliedPostCaptureLockMs(outpost, intendedLockMs);
        if (appliedLockMs > 0L) {
            outpostLocks.put(outpost.getId(), System.currentTimeMillis() + appliedLockMs);
        } else {
            outpostLocks.remove(outpost.getId());
        }

        applyPlayerCaptureLocks(clan, onPlate);

        // Capture counts as activity — reset idle neutralize window.
        lastContestTime.put(outpost.getId(), System.currentTimeMillis());

        saveOutpostsDeferred();

        double captureBonus = plugin.getConfig().getDouble(
                "outposts." + outpost.getId().toLowerCase(Locale.ENGLISH) + ".capture-points", 0.0);
        if (captureBonus > 0) {
            plugin.getClanManager().modifyCompetitivePoints(clan, captureBonus, true,
                    "outpost-capture", "system", outpost.getId() + " capture bonus");
        }

        StringBuilder captureHover = new StringBuilder();
        if (captureBonus > 0) {
            captureHover.append("&6+").append((int) captureBonus).append(" team points &7for the capture.");
        }
        if (appliedLockMs > 0L) {
            if (captureHover.length() > 0) captureHover.append("\n");
            captureHover.append("&7Locked for &f").append(formatLockCountdown(appliedLockMs / 1000L)).append("&7.");
        } else {
            if (captureHover.length() > 0) captureHover.append("\n");
            captureHover.append("&7Open for immediate contest.");
        }
        ApexTheme.announceOutpostCaptured(
                clan.getName(),
                outpost.getDisplayName(),
                captureHover.toString());

        int progressionXp = plugin.getConfig().getInt("progression-xp.outpost-capture", 120);
        int vanillaXp = plugin.getConfig().getInt("vanilla-xp.outpost-capture", 12);
        for (Player member : clan.getOnlineMembers()) {
            plugin.getPlayerDataManager().addProgressionXp(member, progressionXp);
            VanillaXpUtil.awardFlat(plugin, member, vanillaXp);
        }

        // Domination check: clan now controls 3+ outposts simultaneously
        int ownedCount = 0;
        for (Outpost op : outposts.values()) {
            Clan owner = controllerCache.get(op.getId());
            if (owner != null && owner.getId().equals(clan.getId())) ownedCount++;
        }
        if (ownedCount >= 3 && !dominationAlerted.contains(clan.getId())) {
            dominationAlerted.add(clan.getId());
            ApexTheme.announceOutpostDominance(clan.getName(), ownedCount);
        }
    }

    /**
     * Unlocked bodies per clan. Locked players get the lock bar and do not fill, drain,
     * or elect capper. Defend-own-site still counts (lock exception).
     */
    private Map<UUID, List<Player>> contestingBodies(Outpost outpost, Map<UUID, List<Player>> byClan) {
        if (byClan == null || byClan.isEmpty()) return byClan;
        Map<UUID, List<Player>> active = new HashMap<UUID, List<Player>>();
        for (Map.Entry<UUID, List<Player>> entry : byClan.entrySet()) {
            List<Player> unlocked = new ArrayList<Player>();
            for (Player p : entry.getValue()) {
                if (isPlayerBlockedFromContesting(p, outpost)) {
                    sendPlayerCapLockBar(p, outpost);
                    continue;
                }
                unlocked.add(p);
            }
            if (!unlocked.isEmpty()) {
                active.put(entry.getKey(), unlocked);
            }
        }
        return active;
    }

    private void applyPlayerCaptureLocks(Clan clan, List<Player> onPlate) {
        long lockMs = plugin.getConfig().getLong("outposts.player-capture-lock-ms", 600000L);
        if (lockMs <= 0L || clan == null || onPlate == null || onPlate.isEmpty()) return;
        long until = System.currentTimeMillis() + lockMs;
        for (Player player : onPlate) {
            if (player == null || !player.isOnline()) continue;
            if (!clan.getMembers().containsKey(player.getUniqueId())) continue;
            playerCaptureLockUntil.put(player.getUniqueId(), until);
        }
    }

    private boolean isPlayerBlockedFromContesting(Player player, Outpost site) {
        if (player == null || site == null) return false;
        Long until = playerCaptureLockUntil.get(player.getUniqueId());
        if (until == null) return false;
        if (until <= System.currentTimeMillis()) {
            playerCaptureLockUntil.remove(player.getUniqueId());
            return false;
        }
        Clan clan = plugin.getClanManager().getClanByPlayer(player);
        if (clan != null && site.getController() != null && site.getController().equals(clan.getId())) {
            return false;
        }
        return true;
    }

    private void sendPlayerCapLockBar(Player player, Outpost site) {
        Long until = playerCaptureLockUntil.get(player.getUniqueId());
        if (until == null) return;
        long remain = Math.max(0L, (until - System.currentTimeMillis()) / 1000L);
        long now = System.currentTimeMillis();
        long throttleMs = plugin.getConfig().getLong("outposts.lock-actionbar-interval-ms", 4000L);
        if (throttleMs < 1500L) throttleMs = 1500L;
        String tKey = "pcap:" + site.getId() + ":" + player.getUniqueId();
        Long last = lockActionbarThrottle.get(tKey);
        if (last != null && now - last < throttleMs) return;
        lockActionbarThrottle.put(tKey, now);
        TitleUtils.sendActionBar(player, ApexTheme.barPlayerCapLock(site.getDisplayName(), formatLockCountdown(remain)));
    }

    private long resolveAppliedPostCaptureLockMs(Outpost outpost, long intendedLockMs) {
        switch (outpost.getPostCaptureLockMode()) {
            case NONE:
                return 0L;
            case REWARD_AWARE:
                long threshold = outpost.getLockSkipRewardWithinMs() >= 0L
                        ? outpost.getLockSkipRewardWithinMs()
                        : plugin.getConfig().getLong("outposts.reward-lock-skip-within-ms", 900000L);
                long minNext = getMinMillisUntilNextReward(outpost.getId());
                if (minNext == Long.MAX_VALUE) {
                    return intendedLockMs;
                }
                long delta = minNext - System.currentTimeMillis();
                if (delta < threshold) {
                    return 0L;
                }
                return intendedLockMs;
            default:
                return intendedLockMs;
        }
    }

    private long getMinMillisUntilNextReward(String outpostId) {
        Map<OutpostRewardType, Long> times = nextRewardTimes.get(outpostId);
        if (times == null || times.isEmpty()) {
            return Long.MAX_VALUE;
        }
        long min = Long.MAX_VALUE;
        for (Long t : times.values()) {
            if (t != null && t < min) {
                min = t;
            }
        }
        return min;
    }

    private void neutralizeOutpost(Outpost outpost) {
        neutralizeOutpost(outpost, null);
    }

    private void neutralizeOutpost(Outpost outpost, String extraLine) {
        Clan previousOwner = controllerCache.get(outpost.getId());
        if (previousOwner != null) {
            lastHolderCache.put(outpost.getId(), previousOwner);
        }

        holdNeutralWarnSent.remove(outpost.getId());
        entrenchmentDrainTick.remove(outpost.getId());
        outpostLocks.remove(outpost.getId());
        outpost.setController(null);
        outpost.resetCap();
        controllerCache.remove(outpost.getId());
        capturedAtTime.remove(outpost.getId());
        capperCache.remove(outpost.getId());

        // If previous owner no longer holds 3+ outposts, clear their domination alert
        if (previousOwner != null) {
            int remainingOwned = 0;
            for (Outpost op : outposts.values()) {
                Clan owner = controllerCache.get(op.getId());
                if (owner != null && owner.getId().equals(previousOwner.getId())) remainingOwned++;
            }
            if (remainingOwned < 3) dominationAlerted.remove(previousOwner.getId());
        }

        // Clear idle timer for this outpost.
        lastContestTime.remove(outpost.getId());

        saveOutpostsDeferred();

        String hover = (extraLine != null && !extraLine.isEmpty()) ? extraLine : null;
        ApexTheme.announceOutpostNeutralized(
                outpost.getDisplayName(),
                previousOwner != null ? previousOwner.getName() : null,
                hover);


        // Stop reward tasks
        stopRewardTasks(outpost.getId());
    }

    /** Whole numbers render without a decimal (8 not 8.0). */
    private static String formatPoints(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.001) {
            return String.valueOf((int) Math.rint(value));
        }
        return String.format(Locale.US, "%.1f", value);
    }

    private double rollClanPointsDripAmount(RewardConfig config) {
        if (config == null) return 0.0;
        double minAmt = config.getDouble("amount-min", -1.0);
        double maxAmt = config.getDouble("amount-max", -1.0);
        if (minAmt >= 0.0 && maxAmt >= minAmt) {
            int lo = (int) Math.floor(minAmt);
            int hi = (int) Math.ceil(maxAmt);
            if (hi < lo) {
                int t = lo;
                lo = hi;
                hi = t;
            }
            return ThreadLocalRandom.current().nextInt(lo, hi + 1);
        }
        return config.getDouble("amount", 1.0);
    }

    /** Pre-rolls the amount shown on holos until the payout fires (then {@link #triggerReward} advances it). */
    private void primeClanPointsDripPreviewIfNeeded(String outpostId, RewardConfig config) {
        if (config == null || outpostId == null) return;
        if (nextClanPointsDripPreview.containsKey(outpostId)) return;
        nextClanPointsDripPreview.put(outpostId, rollClanPointsDripAmount(config));
    }

    private static String rewardWarnCycleKey(String outpostId, OutpostRewardType type, long cycleAtMs) {
        return outpostId + ":" + type.name() + ":" + cycleAtMs;
    }

    private void tickUpcomingRewardWarnings() {
        long warnMs = plugin.getConfig().getLong("outposts.reward-upcoming-warn-ms", 300_000L);
        if (warnMs < 60_000L) warnMs = 60_000L;
        long now = System.currentTimeMillis();

        for (Map.Entry<String, Map<OutpostRewardType, Long>> entry : nextRewardTimes.entrySet()) {
            String outpostId = entry.getKey();
            Outpost op = getOutpost(outpostId);
            if (op == null || op.getController() == null) continue;

            Clan owner = controllerCache.get(outpostId);
            if (owner == null) continue;

            Map<OutpostRewardType, Long> times = entry.getValue();
            if (times == null) continue;

            for (Map.Entry<OutpostRewardType, Long> te : times.entrySet()) {
                Long at = te.getValue();
                if (at == null) continue;

                long diff = at - now;
                if (diff <= 0L) {
                    rewardUpcomingWarnSentForCycle.remove(rewardWarnCycleKey(outpostId, te.getKey(), at));
                    continue;
                }
                if (diff > warnMs) continue;

                String cycleKey = rewardWarnCycleKey(outpostId, te.getKey(), at);
                if (rewardUpcomingWarnSentForCycle.containsKey(cycleKey)) continue;
                rewardUpcomingWarnSentForCycle.put(cycleKey, now);

                String detail = formatUpcomingRewardDetail(op, te.getKey());
                long minsLeft = Math.max(1L, (diff + 59_999L) / 60_000L);
                broadcastToClan(owner,
                        ApexTheme.prefix("&eUpcoming reward"),
                        ChatUtil.color("&e" + detail + " &7@ &f" + op.getDisplayName()
                                + " &7in &e" + minsLeft + "m&7."));
            }
        }
    }

    private String formatUpcomingRewardDetail(Outpost outpost, OutpostRewardType type) {
        RewardConfig cfg = outpost.getReward(type);
        switch (type) {
            case CLAN_POINTS_DRIP: {
                if (cfg != null) {
                    primeClanPointsDripPreviewIfNeeded(outpost.getId(), cfg);
                }
                double pts = nextClanPointsDripPreview.getOrDefault(outpost.getId(),
                        cfg != null ? rollClanPointsDripAmount(cfg) : 0.0);
                String amt = Math.abs(pts - Math.rint(pts)) < 0.001
                        ? String.valueOf((int) Math.rint(pts))
                        : String.valueOf(pts);
                return "&f" + amt + " &7team points";
            }
            case MONEY_PERIODIC: {
                int amount = cfg != null ? cfg.getInt("amount", 0) : 0;
                return "&a$" + String.format("%,d", amount);
            }
            case LOOT_DROP:
                return "&7a loot bundle";
            case CRATE_KEYS:
                return "&7crate keys";
            default:
                return "&7a reward";
        }
    }

    // =========================================================================
    // REWARD SYSTEM
    // =========================================================================

    private void startRewardTasks(Outpost outpost) {
        stopRewardTasks(outpost.getId()); // Clear existing

        Map<OutpostRewardType, BukkitRunnable> tasks = new HashMap<>();
        Map<OutpostRewardType, Long> nextTimes = new HashMap<>();

        for (Map.Entry<OutpostRewardType, RewardConfig> entry : outpost.getRewards().entrySet()) {
            OutpostRewardType type = entry.getKey();
            RewardConfig config = entry.getValue();

            if (type == OutpostRewardType.MONEY_PERIODIC
                    && "mint".equalsIgnoreCase(outpost.getId())
                    && !mintPressAllows(outpost)) {
                continue;
            }

            if (usesVariableInterval(config)) {
                VariableRewardJob job = new VariableRewardJob(outpost.getId(), outpost, type, config);
                Map<OutpostRewardType, VariableRewardJob> vm = variableRewardJobs.computeIfAbsent(
                        outpost.getId(), k -> new ConcurrentHashMap<>());
                VariableRewardJob prev = vm.put(type, job);
                if (prev != null) prev.cancel();
                long firstTicks = computeFirstDelayTicks(config);
                nextTimes.put(type, System.currentTimeMillis() + firstTicks * 50L);
                job.start(firstTicks);
                if (type == OutpostRewardType.CLAN_POINTS_DRIP) {
                    primeClanPointsDripPreviewIfNeeded(outpost.getId(), config);
                }
                continue;
            }

            long intervalTicks = config.getIntervalTicks();

            // Support first-interval: separate initial delay before first reward
            Object firstIntervalRaw = config.get("first-interval");
            long firstIntervalTicks = (firstIntervalRaw instanceof Number)
                    ? ((Number) firstIntervalRaw).longValue() * 20L
                    : intervalTicks;

            nextTimes.put(type, System.currentTimeMillis() + (firstIntervalTicks * 50L));

            BukkitRunnable task = new BukkitRunnable() {
                @Override
                public void run() {
                    if (outpost.getController() == null) {
                        this.cancel();
                        return;
                    }
                    triggerReward(outpost, type, config);
                    nextTimes.put(type, System.currentTimeMillis() + (intervalTicks * 50L));
                }
            };
            task.runTaskTimer(plugin, firstIntervalTicks, intervalTicks);
            tasks.put(type, task);
            if (type == OutpostRewardType.CLAN_POINTS_DRIP) {
                primeClanPointsDripPreviewIfNeeded(outpost.getId(), config);
            }
        }

        if ("mint".equalsIgnoreCase(outpost.getId()) && mintPressAllows(outpost)
                && !nextTimes.containsKey(OutpostRewardType.MONEY_PERIODIC)) {
            RewardConfig injected = mintPressRewardFromUpgrades();
            scheduleFixedIntervalReward(outpost, OutpostRewardType.MONEY_PERIODIC, injected, tasks, nextTimes);
        }

        rewardTasks.put(outpost.getId(), tasks);
        nextRewardTimes.put(outpost.getId(), nextTimes);
        startOutpostKeysTask(outpost);
    }

    private void stopRewardTasks(String outpostId) {
        stopVariableRewardJobs(outpostId);
        Map<OutpostRewardType, BukkitRunnable> tasks = rewardTasks.remove(outpostId);
        if (tasks != null) {
            tasks.values().forEach(BukkitRunnable::cancel);
        }
        nextRewardTimes.remove(outpostId);
        nextClanPointsDripPreview.remove(outpostId);
        rewardUpcomingWarnSentForCycle.keySet().removeIf(k -> k.startsWith(outpostId + ":"));
        stopOutpostKeysTask(outpostId);
    }

    private void cancelAllRewardTasks() {
        cancelVariableRewardJobsAll();
        for (Map<OutpostRewardType, BukkitRunnable> tasks : rewardTasks.values()) {
            tasks.values().forEach(BukkitRunnable::cancel);
        }
        rewardTasks.clear();
        nextRewardTimes.clear();
        nextClanPointsDripPreview.clear();
        rewardUpcomingWarnSentForCycle.clear();
        for (BukkitRunnable task : outpostKeyTasks.values()) {
            task.cancel();
        }
        outpostKeyTasks.clear();
        nextOutpostKeyTimes.clear();
    }

    /**
     * Starts Mint Press / Outpost Keys timers if this team already holds sites
     * (buying the node mid-hold should not wait for a recapture).
     */
    public void onYieldUpgradePurchased(Clan clan, TeamUpgrade upgrade) {
        if (clan == null || upgrade == null) return;
        if (upgrade == TeamUpgrade.MINT_PRESS) {
            Outpost mint = getOutpost("mint");
            if (mint == null) return;
            Clan owner = controllerCache.get(mint.getId());
            if (owner != null && owner.getId().equals(clan.getId())) {
                startRewardTasks(mint);
            }
            return;
        }
        if (upgrade == TeamUpgrade.OUTPOST_KEYS) {
            for (Outpost op : outposts.values()) {
                Clan owner = controllerCache.get(op.getId());
                if (owner != null && owner.getId().equals(clan.getId())) {
                    startOutpostKeysTask(op);
                }
            }
        }
    }

    private boolean mintPressAllows(Outpost outpost) {
        if (outpost == null || !"mint".equalsIgnoreCase(outpost.getId())) return false;
        Clan owner = controllerCache.get(outpost.getId());
        return owner != null && owner.hasUpgrade(TeamUpgrade.MINT_PRESS);
    }

    private RewardConfig mintPressRewardFromUpgrades() {
        int interval = Math.max(1, plugin.getConfig().getInt("team-upgrades.mint-press.interval-seconds", 300));
        RewardConfig cfg = new RewardConfig(OutpostRewardType.MONEY_PERIODIC, interval);
        cfg.set("amount", plugin.getConfig().getInt("team-upgrades.mint-press.amount", 250));
        cfg.set("first-interval", plugin.getConfig().getInt("team-upgrades.mint-press.first-interval-seconds", 240));
        return cfg;
    }

    private void scheduleFixedIntervalReward(Outpost outpost, OutpostRewardType type, RewardConfig config,
                                             Map<OutpostRewardType, BukkitRunnable> tasks,
                                             Map<OutpostRewardType, Long> nextTimes) {
        long intervalTicks = Math.max(20L, config.getIntervalTicks());
        Object firstIntervalRaw = config.get("first-interval");
        long firstIntervalTicks = (firstIntervalRaw instanceof Number)
                ? ((Number) firstIntervalRaw).longValue() * 20L
                : intervalTicks;
        if (firstIntervalTicks < 1L) firstIntervalTicks = intervalTicks;

        nextTimes.put(type, System.currentTimeMillis() + (firstIntervalTicks * 50L));
        BukkitRunnable task = new BukkitRunnable() {
            @Override
            public void run() {
                if (outpost.getController() == null) {
                    this.cancel();
                    return;
                }
                triggerReward(outpost, type, config);
                nextTimes.put(type, System.currentTimeMillis() + (intervalTicks * 50L));
            }
        };
        task.runTaskTimer(plugin, firstIntervalTicks, intervalTicks);
        tasks.put(type, task);
    }

    private void startOutpostKeysTask(Outpost outpost) {
        if (outpost == null) return;
        stopOutpostKeysTask(outpost.getId());
        Clan owner = controllerCache.get(outpost.getId());
        if (owner == null || !owner.hasUpgrade(TeamUpgrade.OUTPOST_KEYS)) return;

        long firstSec = Math.max(1L, plugin.getConfig().getLong(
                "team-upgrades.outpost-keys.first-interval-seconds", 1800L));
        long intervalSec = Math.max(1L, plugin.getConfig().getLong(
                "team-upgrades.outpost-keys.interval-seconds", 3600L));

        nextOutpostKeyTimes.put(outpost.getId(), System.currentTimeMillis() + firstSec * 1000L);
        BukkitRunnable task = new BukkitRunnable() {
            @Override
            public void run() {
                if (outpost.getController() == null) {
                    this.cancel();
                    return;
                }
                Clan now = controllerCache.get(outpost.getId());
                if (now == null || !now.hasUpgrade(TeamUpgrade.OUTPOST_KEYS)) {
                    this.cancel();
                    return;
                }
                payoutOutpostKey(outpost, now);
                nextOutpostKeyTimes.put(outpost.getId(), System.currentTimeMillis() + intervalSec * 1000L);
            }
        };
        task.runTaskTimer(plugin, firstSec * 20L, intervalSec * 20L);
        outpostKeyTasks.put(outpost.getId(), task);
    }

    private void stopOutpostKeysTask(String outpostId) {
        BukkitRunnable task = outpostKeyTasks.remove(outpostId);
        if (task != null) task.cancel();
        nextOutpostKeyTimes.remove(outpostId);
    }

    private void payoutOutpostKey(Outpost outpost, Clan owner) {
        String crateId = plugin.getConfig().getString("team-upgrades.outpost-keys.crate", "vote");
        int amount = Math.max(1, plugin.getConfig().getInt("team-upgrades.outpost-keys.amount", 1));
        Crate crate = plugin.getCrateManager() != null ? plugin.getCrateManager().getCrate(crateId) : null;
        if (crate == null) {
            plugin.getLogger().warning("[Outpost] Outpost Keys crate not found: " + crateId);
            return;
        }
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        counts.put(crate.getId(), amount);
        creditCrateKeysToLeader(owner, counts);
        broadcastToClan(owner,
                ChatUtil.color("&eOutpost Keys"),
                ChatUtil.color("&e" + amount + "x " + crate.getId().toUpperCase(Locale.ROOT)
                        + " Key" + (amount > 1 ? "s" : "") + " &7to &f" + leaderName(owner)
                        + " &7for holding &f" + outpost.getDisplayName() + "&7."));
    }

    private void stopVariableRewardJobs(String outpostId) {
        Map<OutpostRewardType, VariableRewardJob> m = variableRewardJobs.remove(outpostId);
        if (m != null) {
            for (VariableRewardJob j : m.values()) j.cancel();
        }
    }

    private void cancelVariableRewardJobsAll() {
        for (Map<OutpostRewardType, VariableRewardJob> m : variableRewardJobs.values()) {
            for (VariableRewardJob j : m.values()) j.cancel();
        }
        variableRewardJobs.clear();
    }

    private boolean usesVariableInterval(RewardConfig c) {
        return c.get("interval-min-seconds") instanceof Number && c.get("interval-max-seconds") instanceof Number;
    }

    private int randomIntervalSeconds(RewardConfig c) {
        int lo = c.getInt("interval-min-seconds", 60);
        int hi = c.getInt("interval-max-seconds", 120);
        if (hi < lo) {
            int t = lo;
            lo = hi;
            hi = t;
        }
        return ThreadLocalRandom.current().nextInt(lo, hi + 1);
    }

    /** First run delay in ticks (20 = 1s). */
    private long computeFirstDelayTicks(RewardConfig config) {
        Object first = config.get("first-interval");
        if (first instanceof Number) {
            return Math.max(1L, ((Number) first).longValue() * 20L);
        }
        if (usesVariableInterval(config)) {
            return Math.max(20L, randomIntervalSeconds(config) * 20L);
        }
        return Math.max(20L, config.getIntervalTicks());
    }

    /**
     * Chained {@code runTaskLater} for rewards whose interval is random each cycle (e.g. Drip 9–18 min).
     */
    private final class VariableRewardJob {
        private final String outpostId;
        private final Outpost outpostRef;
        private final OutpostRewardType rewardType;
        private final RewardConfig rewardConfig;
        private volatile boolean cancelled;
        private BukkitTask pending;

        VariableRewardJob(String outpostId, Outpost outpostRef, OutpostRewardType rewardType, RewardConfig rewardConfig) {
            this.outpostId = outpostId;
            this.outpostRef = outpostRef;
            this.rewardType = rewardType;
            this.rewardConfig = rewardConfig;
        }

        void start(long firstDelayTicks) {
            cancelled = false;
            enqueue(Math.max(1L, firstDelayTicks));
        }

        private void enqueue(long delayTicks) {
            if (cancelled) return;
            if (pending != null) {
                pending.cancel();
                pending = null;
            }
            pending = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                pending = null;
                if (cancelled) return;
                if (outpostRef.getController() == null) return;
                triggerReward(outpostRef, rewardType, rewardConfig);
                int nextSec = randomIntervalSeconds(rewardConfig);
                Map<OutpostRewardType, Long> nt = nextRewardTimes.get(outpostId);
                if (nt != null) {
                    nt.put(rewardType, System.currentTimeMillis() + nextSec * 1000L);
                }
                enqueue(nextSec * 20L);
            }, delayTicks);
        }

        void cancel() {
            cancelled = true;
            if (pending != null) {
                pending.cancel();
                pending = null;
            }
        }
    }

    private void triggerReward(Outpost outpost, OutpostRewardType type, RewardConfig config) {
        Clan owner = controllerCache.get(outpost.getId());
        if (owner == null) return;

        // Defensive: if the team no longer exists (disbanded after outpost was captured),
        // neutralize now and abort so stale rewards are never paid out.
        if (plugin.getClanManager().getClanById(owner.getId()) == null) {
            neutralizeOutpost(outpost);
            return;
        }

        switch (type) {
            case MONEY_PERIODIC: {
                if ("mint".equalsIgnoreCase(outpost.getId()) && !mintPressAllows(outpost)) {
                    return;
                }
                int amount = config.getInt("amount", 250);
                ClanManager clans = plugin.getClanManager();
                double room = clans != null ? clans.getBankDepositRoom(owner) : amount;
                if (room < 1.0) {
                    broadcastToClan(owner,
                            ChatUtil.color("&eOutpost payout"),
                            ChatUtil.color("&7Team bank is full &8— &7Mint Press skipped. Buy Bank Storage."));
                    return;
                }
                int pay = (int) Math.min(amount, Math.floor(room));
                owner.deposit(pay, "Outpost [" + outpost.getDisplayName() + "]");
                plugin.getClanManager().saveClan(owner);
                broadcastToClan(owner,
                        ChatUtil.color("&eOutpost payout"),
                        ChatUtil.color("&a$" + String.format("%,d", pay) + " &7sent to your team bank from &f"
                                + outpost.getDisplayName() + "&7."));
                break;
            }

            case CRATE_KEYS:
                if (config.getBoolean("use-weighted-keys", false)) {
                    deliverWeightedCrateKeys(outpost, owner, config);
                } else {
                    int keyAmount = config.getInt("amount", 1);
                    if (owner.hasUpgrade(TeamUpgrade.FORGE_SURPLUS)
                            && "forge".equalsIgnoreCase(outpost.getId())) {
                        keyAmount += Math.max(0, plugin.getConfig().getInt(
                                "team-upgrades.forge-surplus.extra-keys", 1));
                    }
                    List<String> cratePool = config.getStringList("crates");
                    String selectedCrate;
                    if (!cratePool.isEmpty()) {
                        selectedCrate = cratePool.get(ThreadLocalRandom.current().nextInt(cratePool.size()));
                    } else {
                        selectedCrate = config.getString("crate", "vote");
                    }
                    Crate crate = plugin.getCrateManager() != null
                            ? plugin.getCrateManager().getCrate(selectedCrate) : null;
                    if (crate == null) {
                        plugin.getLogger().warning("[Outpost] Failed to get crate key: " + selectedCrate);
                        break;
                    }
                    Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
                    counts.put(crate.getId(), Math.max(1, keyAmount));
                    creditCrateKeysToLeader(owner, counts);
                    broadcastToClan(owner,
                            ChatUtil.color("&eOutpost reward"),
                            ChatUtil.color("&e" + Math.max(1, keyAmount) + "x " + crate.getId().toUpperCase(Locale.ROOT)
                                    + " Key" + (keyAmount > 1 ? "s" : "") + " &7sent to &f"
                                    + leaderName(owner) + "&7."));
                }
                break;


            case LOOT_DROP:
                List<ItemStack> loot = generateLoot(config);
                loot = creditPhysicalKeysInItems(owner, loot);
                if (!loot.isEmpty()) {
                    depositToVault(owner, loot);
                    broadcastToClan(owner,
                            ChatUtil.color("&eOutpost reward"),
                            ChatUtil.color("&7Loot from &f" + outpost.getDisplayName() + " &7sent to your team vault."));
                }
                break;

            case CLAN_POINTS_DRIP: {
                Double preview = nextClanPointsDripPreview.remove(outpost.getId());
                double points = preview != null ? preview : rollClanPointsDripAmount(config);
                if (isWellOutpost(outpost)) {
                    int present = countOwnerBodiesOnPlate(outpost, owner);
                    points = ContestPresence.scaleTeamPoints(plugin, points, present);
                }
                if (points > 0) {
                    String source = isWellOutpost(outpost) ? "well-hold" : "outpost-drip";
                    double applied = plugin.getClanManager().modifyCompetitivePoints(owner, points, true,
                            source, "system", outpost.getId());
                    if (applied > 0) {
                        broadcastToClan(owner,
                                ApexTheme.prefix("&eOutpost payout"),
                                ChatUtil.color("&6+" + formatPoints(applied) + " team points &7from &f"
                                        + outpost.getDisplayName() + "&7."));
                    }
                }
                nextClanPointsDripPreview.put(outpost.getId(), rollClanPointsDripAmount(config));
                break;
            }
        }
    }

    private void deliverWeightedCrateKeys(Outpost outpost, Clan owner, RewardConfig config) {
        int baseKeys = config.getInt("base-keys", 2);
        double bonusThird = config.getDouble("bonus-third-chance", 0.15);
        int surplus = 0;
        if (owner.hasUpgrade(TeamUpgrade.FORGE_SURPLUS)
                && "forge".equalsIgnoreCase(outpost.getId())) {
            surplus = Math.max(0, plugin.getConfig().getInt("team-upgrades.forge-surplus.extra-keys", 1));
        }
        int totalKeys = baseKeys + (ThreadLocalRandom.current().nextDouble() < bonusThird ? 1 : 0) + surplus;

        Object poolRaw = config.get("weighted-pool");
        List<?> poolList = poolRaw instanceof List ? (List<?>) poolRaw : Collections.emptyList();

        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        String fallbackCrate = config.getString("crate", "vote");
        Set<String> baseSelection = new HashSet<String>();

        for (int i = 0; i < totalKeys; i++) {
            String crateId = pickWeightedCrateFromPool(poolList);
            // For the guaranteed base keys, prefer distinct crate types when possible.
            if (i < baseKeys && crateId != null && !crateId.isEmpty()) {
                int guard = 0;
                while (baseSelection.contains(crateId.toLowerCase(Locale.ROOT)) && guard++ < 10) {
                    String reroll = pickWeightedCrateFromPool(poolList);
                    if (reroll == null || reroll.isEmpty()) break;
                    crateId = reroll;
                }
            }
            if (crateId == null || crateId.isEmpty()) {
                crateId = fallbackCrate;
            }
            if (i < baseKeys) {
                baseSelection.add(crateId.toLowerCase(Locale.ROOT));
            }
            Crate crate = plugin.getCrateManager() != null
                    ? plugin.getCrateManager().getCrate(crateId) : null;
            if (crate == null) {
                plugin.getLogger().warning("[Outpost] weighted key crate not found: " + crateId);
                continue;
            }
            counts.merge(crate.getId(), 1, Integer::sum);
        }

        if (counts.isEmpty()) {
            return;
        }
        creditCrateKeysToLeader(owner, counts);
        broadcastToClan(owner,
                ChatUtil.color("&eOutpost reward"),
                ChatUtil.color(crateKeySummary(counts) + " &7sent to &f" + leaderName(owner) + "&7."));
    }

    private String pickWeightedCrateFromPool(List<?> poolList) {
        if (poolList == null || poolList.isEmpty()) {
            return null;
        }
        List<String> crates = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        double totalW = 0.0;
        for (Object o : poolList) {
            if (!(o instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) o;
            Object c = m.get("crate");
            Object w = m.get("weight");
            if (c == null) continue;
            double wt = w instanceof Number ? ((Number) w).doubleValue() : 1.0;
            if (wt <= 0.0) continue;
            crates.add(String.valueOf(c).trim());
            weights.add(wt);
            totalW += wt;
        }
        if (crates.isEmpty()) return null;
        double r = ThreadLocalRandom.current().nextDouble() * totalW;
        double acc = 0.0;
        for (int i = 0; i < crates.size(); i++) {
            acc += weights.get(i);
            if (r <= acc) {
                return crates.get(i);
            }
        }
        return crates.get(crates.size() - 1);
    }

    private List<ItemStack> generateLoot(RewardConfig config) {
        List<ItemStack> items = new ArrayList<>();
        ThreadLocalRandom r = ThreadLocalRandom.current();

        String plate = config.getString("guaranteed-plate", "");
        if (plate != null && !plate.trim().isEmpty() && !"none".equalsIgnoreCase(plate.trim())) {
            ItemStack mix = mintGuaranteedPlate(
                    plate.trim().toLowerCase(Locale.ROOT),
                    config.getString("plate-bias", ""),
                    r);
            if (mix != null) items.add(mix);
        }

        List<String> lootTable = config.getStringList("items");
        if (lootTable.isEmpty()) {
            if (items.isEmpty()) {
                items.add(new ItemStack(Material.DIAMOND, 1 + r.nextInt(4)));
                items.add(new ItemStack(Material.GOLDEN_APPLE, r.nextInt(1, 3)));
            }
            return items;
        }

        int picks = Math.max(0, config.getInt("picks", 4));
        List<LootDropEntry> parsed = new ArrayList<LootDropEntry>();
        for (String raw : lootTable) {
            LootDropEntry entry = parseLootDropEntry(raw);
            if (entry != null) parsed.add(entry);
        }
        if (parsed.isEmpty() || picks <= 0) return items;

        for (int i = 0; i < picks; i++) {
            LootDropEntry picked = pickWeightedLoot(parsed, r);
            if (picked == null) continue;
            ItemStack stack = mintLootItem(picked, r);
            if (stack != null) items.add(stack);
        }
        return items;
    }

    private LootDropEntry pickWeightedLoot(List<LootDropEntry> table, ThreadLocalRandom r) {
        int roll = r.nextInt(100);
        String want;
        if (roll < 65) want = "COMMON";
        else if (roll < 93) want = "RARE";
        else want = "LEGENDARY";
        List<LootDropEntry> pool = entriesWithRarity(table, want);
        if (pool.isEmpty() && !"COMMON".equals(want)) {
            pool = entriesWithRarity(table, "COMMON");
        }
        if (pool.isEmpty()) pool = table;
        if (pool.isEmpty()) return null;
        return pool.get(r.nextInt(pool.size()));
    }

    private List<LootDropEntry> entriesWithRarity(List<LootDropEntry> table, String rarity) {
        List<LootDropEntry> out = new ArrayList<LootDropEntry>();
        for (LootDropEntry entry : table) {
            if (rarity.equals(entry.rarity)) out.add(entry);
        }
        return out;
    }

    private ItemStack mintGuaranteedPlate(String kind, ThreadLocalRandom r) {
        return mintGuaranteedPlate(kind, "", r);
    }

    private ItemStack mintGuaranteedPlate(String kind, String bias, ThreadLocalRandom r) {
        boolean p4;
        if ("mix".equals(kind) || "mix_plate".equals(kind)) {
            p4 = r.nextDouble() < 0.60D;
        } else if ("p4u3".equals(kind) || "p4".equals(kind)) {
            p4 = true;
        } else if ("p3u3".equals(kind) || "p3".equals(kind)) {
            p4 = false;
        } else {
            return null;
        }
        return mintNamedPlate(p4, plateSlotForBias(bias, r));
    }

    /** Weekly kits skip helm/boots — bias Arsenal plates toward those slots. */
    private String plateSlotForBias(String bias, ThreadLocalRandom r) {
        if (bias == null) return null;
        String b = bias.trim().toLowerCase(Locale.ROOT);
        if (!"gaps".equals(b) && !"helm-boots".equals(b)) return null;
        int roll = r.nextInt(100);
        if (roll < 40) return "helm";
        if (roll < 80) return "boots";
        if (roll < 90) return "chest";
        return "legs";
    }

    private ItemStack mintNamedPlate(boolean p4, String slot) {
        if (plugin.getItemManager() == null) return null;
        Material type = armorSlotMaterial(slot);
        ItemStack plate = p4
                ? plugin.getItemManager().createP4U3Armor(type)
                : plugin.getItemManager().createP3U3Armor(type);
        if (plate == null) return null;
        org.bukkit.inventory.meta.ItemMeta meta = plate.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                    "&cArsenal " + armorSlotLabel(type)));
            plate.setItemMeta(meta);
        }
        return plate;
    }

    private Material armorSlotMaterial(String slot) {
        if (slot != null) {
            String s = slot.toLowerCase(Locale.ROOT);
            if (s.startsWith("helm")) return Material.DIAMOND_HELMET;
            if (s.startsWith("chest")) return Material.DIAMOND_CHESTPLATE;
            if (s.startsWith("leg")) return Material.DIAMOND_LEGGINGS;
            if (s.startsWith("boot")) return Material.DIAMOND_BOOTS;
        }
        Material[] slots = {
                Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE,
                Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS
        };
        return slots[ThreadLocalRandom.current().nextInt(slots.length)];
    }

    private static String armorSlotLabel(Material type) {
        if (type == Material.DIAMOND_HELMET) return "Helmet";
        if (type == Material.DIAMOND_CHESTPLATE) return "Chestplate";
        if (type == Material.DIAMOND_LEGGINGS) return "Leggings";
        if (type == Material.DIAMOND_BOOTS) return "Boots";
        return "Plate";
    }

    private ItemStack mintLootItem(LootDropEntry entry, ThreadLocalRandom r) {
        int amount = entry.minAmount + r.nextInt(entry.maxAmount - entry.minAmount + 1);
        if ("web".equals(entry.token)) {
            if (plugin.getItemManager() == null) return new ItemStack(Material.WEB, amount);
            return plugin.getItemManager().getCombatWeb(amount);
        }
        if ("mix_plate".equals(entry.token)) {
            return mintGuaranteedPlate("mix", r);
        }
        if ("p3u3".equals(entry.token)) {
            return mintNamedPlate(false, entry.slot);
        }
        if ("p4u3".equals(entry.token)) {
            return mintNamedPlate(true, entry.slot);
        }
        if (entry.material == null || entry.material == Material.AIR) return null;
        return new ItemStack(entry.material, amount);
    }

    private LootDropEntry parseLootDropEntry(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String[] parts = raw.trim().split(":");
        int offset = 0;
        String rarity = "COMMON";
        if (parts.length >= 2 && isLootRarity(parts[0])) {
            rarity = parts[0].toUpperCase(Locale.ROOT);
            offset = 1;
        }
        if (offset < parts.length && "item".equalsIgnoreCase(parts[offset])) {
            if (parts.length <= offset + 1) return null;
            String token = parts[offset + 1].toLowerCase(Locale.ROOT);
            String slot = null;
            int min = 1;
            int max = 1;
            int numStart = offset + 2;
            if ("p3u3".equals(token) || "p4u3".equals(token) || "mix_plate".equals(token)) {
                if (parts.length > offset + 2 && !isInt(parts[offset + 2])) {
                    slot = parts[offset + 2];
                    numStart = offset + 3;
                }
            }
            if (parts.length > numStart) {
                min = Math.max(1, parseIntSafe(parts[numStart], 1));
                max = min;
            }
            if (parts.length > numStart + 1) {
                max = Math.max(min, parseIntSafe(parts[numStart + 1], min));
            }
            return LootDropEntry.token(rarity, token, slot, min, max);
        }
        try {
            Material material = Material.valueOf(parts[offset].toUpperCase(Locale.ROOT));
            int min = 1;
            int max = 1;
            if (parts.length > offset + 2) {
                min = Math.max(1, Integer.parseInt(parts[offset + 1]));
                max = Math.max(min, Integer.parseInt(parts[offset + 2]));
            } else if (parts.length > offset + 1) {
                min = Math.max(1, Integer.parseInt(parts[offset + 1]));
                max = min;
            }
            return LootDropEntry.vanilla(rarity, material, min, max);
        } catch (Exception ignored) {
            plugin.getLogger().warning("[Outpost] Invalid loot drop entry: " + raw);
            return null;
        }
    }

    private static boolean isInt(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        try {
            Integer.parseInt(raw);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static int parseIntSafe(String raw, int fallback) {
        try {
            return Integer.parseInt(raw);
        } catch (Exception e) {
            return fallback;
        }
    }

    private boolean isLootRarity(String value) {
        if (value == null) return false;
        String upper = value.toUpperCase(Locale.ROOT);
        return upper.equals("COMMON") || upper.equals("RARE") || upper.equals("LEGENDARY") || upper.equals("EPIC");
    }

    private static final class LootDropEntry {
        private final String rarity;
        private final Material material;
        private final String token;
        private final String slot;
        private final int minAmount;
        private final int maxAmount;

        private LootDropEntry(String rarity, Material material, String token, String slot, int minAmount, int maxAmount) {
            this.rarity = rarity == null ? "COMMON" : rarity;
            this.material = material;
            this.token = token;
            this.slot = slot;
            this.minAmount = minAmount;
            this.maxAmount = maxAmount;
        }

        static LootDropEntry vanilla(String rarity, Material material, int min, int max) {
            return new LootDropEntry(rarity, material, null, null, min, max);
        }

        static LootDropEntry token(String rarity, String token, String slot, int min, int max) {
            return new LootDropEntry(rarity, null, token, slot, min, max);
        }
    }


    // =========================================================================
    // BUFF SYSTEM
    // =========================================================================

    private void startBuffTask() {
        if (buffTask != null) buffTask.cancel();
        buffTask = new BukkitRunnable() {
            @Override
            public void run() {
                applyBuffsToAllPlayers();
            }
        };
        buffTask.runTaskTimer(plugin, 20L, 60L); // Every 3 seconds
    }

    private void applyBuffsToAllPlayers() {
        boolean anyConfiguredBuffs = false;
        for (Outpost outpost : outposts.values()) {
            if (!outpost.getBuffs().isEmpty()) {
                anyConfiguredBuffs = true;
                break;
            }
        }
        if (!anyConfiguredBuffs) {
            buffedPlayers.clear();
            return;
        }

        Set<UUID> currentlyBuffed = new HashSet<>();

        for (Player p : Bukkit.getOnlinePlayers()) {
            Clan clan = plugin.getClanManager().getClanByPlayer(p);
            if (clan == null) continue;

            boolean hasAnyBuff = false;

            for (Outpost outpost : outposts.values()) {
                if (outpost.getBuffs().isEmpty()) continue;

                Clan owner = getOutpostOwner(outpost.getId());
                if (owner == null || !owner.getId().equals(clan.getId())) continue;

                // Apply all buffs from this outpost
                for (BuffConfig buff : outpost.getBuffs().values()) {
                    applyBuff(p, buff);
                }
                hasAnyBuff = true;
            }

            if (hasAnyBuff) {
                currentlyBuffed.add(p.getUniqueId());
                if (!buffedPlayers.contains(p.getUniqueId())) {
                    // First time getting buff
                    buffedPlayers.add(p.getUniqueId());
                }
            }
        }

        // Remove players no longer buffed
        buffedPlayers.retainAll(currentlyBuffed);
    }

    private void applyBuff(Player p, BuffConfig buff) {
        switch (buff.getType()) {
            case SPEED:
            case STRENGTH:
            case RESISTANCE:
            case REGENERATION:
            case FIRE_RESISTANCE:
            case ABSORPTION:
                // APEX outpost design uses explicit stat modifiers only (no potion-effect buffs).
                break;
        }
    }

    // Public buff getters for combat integration
    public double getDamageBoost(Player p) {
        if (!gg.theapex.core.utils.LiveCaptureZones.isOnLiveCap(plugin, p)) return 0.0;
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) return 0.0;

        double boost = 0.0;
        for (Outpost outpost : outposts.values()) {
            Clan owner = getOutpostOwner(outpost.getId());
            if (owner != null && owner.getId().equals(clan.getId())) {
                BuffConfig buff = outpost.getBuff(OutpostBuffType.DAMAGE_BOOST);
                if (buff != null) {
                    boost += buff.getDouble("percent", 0.0);
                }
            }
        }
        double cap = plugin.getConfig().getDouble("combat-balance.outpost-max-damage-boost-percent", 5.0D);
        return Math.min(boost, Math.max(0.0D, cap));
    }

    /**
     * True while the player stands inside any loaded outpost WG region.
     */
    public boolean isInsideOutpostRegion(Player p) {
        if (p == null || wg == null || outpostsByRegionIdLower.isEmpty()) return false;
        try {
            RegionManager rm = wg.getRegionManager(p.getWorld());
            if (rm == null) return false;
            ApplicableRegionSet set = rm.getApplicableRegions(p.getLocation());
            for (ProtectedRegion r : set) {
                if (r != null && outpostsByRegionIdLower.containsKey(r.getId().toLowerCase())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public double getDamageReduction(Player p) {
        if (!gg.theapex.core.utils.LiveCaptureZones.isOnLiveCap(plugin, p)) return 0.0;
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) return 0.0;

        double reduction = 0.0;
        for (Outpost outpost : outposts.values()) {
            Clan owner = getOutpostOwner(outpost.getId());
            if (owner != null && owner.getId().equals(clan.getId())) {
                BuffConfig buff = outpost.getBuff(OutpostBuffType.DAMAGE_REDUCTION);
                if (buff != null) {
                    reduction += buff.getDouble("percent", 0.0);
                }
            }
        }
        double cap = plugin.getConfig().getDouble("combat-balance.outpost-max-damage-reduction-percent", 8.0D);
        return Math.min(reduction, Math.max(0.0D, cap));
    }

    /**
     * Outpost {@code DAMAGE_BOOST} / {@code DAMAGE_REDUCTION} must not apply during
     * scheduled minigames ({@link gg.theapex.core.managers.EventManager}) or tournament matches.
     */
    public boolean shouldApplyCombatBuffs(Player attacker, Player victim) {
        if (isInNeutralizedCombatContext(attacker)) return false;
        if (victim != null && isInNeutralizedCombatContext(victim)) return false;
        return true;
    }

    private boolean isInNeutralizedCombatContext(Player p) {
        if (p == null) return false;
        if (plugin.getEventManager() != null
                && plugin.getEventManager().isEventRunning()
                && plugin.getEventManager().isPlayerInEvent(p)) {
            return true;
        }
        return plugin.getTournamentManager() != null
                && plugin.getTournamentManager().shouldNeutralizeCombat(p);
    }

    public double getCoinBoost(Player p) {
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) return 0.0;

        double boost = 0.0;
        for (Outpost outpost : outposts.values()) {
            Clan owner = getOutpostOwner(outpost.getId());
            if (owner != null && owner.getId().equals(clan.getId())) {
                BuffConfig buff = outpost.getBuff(OutpostBuffType.COIN_BOOST);
                if (buff != null) {
                    boost += buff.getDouble("percent", 0.0);
                }
            }
        }
        return boost;
    }

    public double getPointsBoost(Clan clan) {
        if (clan == null) return 0.0;

        double boost = 0.0;
        for (Outpost outpost : outposts.values()) {
            Clan owner = getOutpostOwner(outpost.getId());
            if (owner != null && owner.getId().equals(clan.getId())) {
                BuffConfig buff = outpost.getBuff(OutpostBuffType.POINTS_BOOST);
                if (buff != null) boost += buff.getDouble("percent", 0.0);
            }
        }
        return boost;
    }

    /**
     * Called by {@link ClanManager#disbandClan} before the team is removed from caches.
     * Neutralizes every outpost the team currently controls so rewards stop immediately.
     */
    public void handleClanDisband(Clan clan) {
        if (clan == null) return;
        for (Outpost outpost : new ArrayList<>(outposts.values())) {
            Clan owner = controllerCache.get(outpost.getId());
            if (owner != null && owner.getId().equals(clan.getId())) {
                neutralizeOutpost(outpost);
            }
        }
    }

    /** Returns true if this clan currently holds 3 or more outposts. */
    public boolean isDominating(Clan clan) {
        if (clan == null) return false;
        int count = 0;
        for (Outpost outpost : outposts.values()) {
            Clan owner = getOutpostOwner(outpost.getId());
            if (owner != null && owner.getId().equals(clan.getId())) count++;
        }
        return count >= 3;
    }

    // =========================================================================
    // CONFIG LOADING
    // =========================================================================

    private void loadOutpostsFromConfig() {
        purgeDeprecatedOutpostConfig();
        migrateArsenalLootSeed();

        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("outposts");
        if (sec == null) {
            plugin.getLogger().warning("[OutpostManager] No outposts configuration found!");
            createDefaultConfig();
            return;
        }

        for (String key : sec.getKeys(false)) {
            ConfigurationSection opSec = sec.getConfigurationSection(key);
            if (opSec == null) continue;
            if (isDeprecatedOutpostId(key)) continue;

            String displayName = opSec.getString("name", key);
            int capTime = opSec.getInt("capture-time", 20);

            Outpost outpost = new Outpost(key, displayName, capTime);
            outpost.setRegionName(opSec.getString("region"));
            Location center = resolveCenterLocation(key, opSec);
            if (center != null) {
                outpost.setCenterEffectLocation(center);
            }
            outpost.setHidden(opSec.getBoolean("hidden", false));
            if (opSec.contains("lock-duration-ms")) {
                outpost.setLockDurationMsOverride(opSec.getLong("lock-duration-ms"));
            } else {
                outpost.setLockDurationMsOverride(-1L);
            }
            outpost.setPostCaptureLockMode(Outpost.PostCaptureLockMode.fromConfig(opSec.getString("post-capture-lock-mode")));
            if (opSec.contains("lock-skip-if-reward-within-ms")) {
                outpost.setLockSkipRewardWithinMs(opSec.getLong("lock-skip-if-reward-within-ms"));
            } else {
                outpost.setLockSkipRewardWithinMs(-1L);
            }

            // Load rewards
            ConfigurationSection rewardsSec = opSec.getConfigurationSection("rewards");
            if (rewardsSec != null) {
                for (String rewardKey : rewardsSec.getKeys(false)) {
                    try {
                        OutpostRewardType type = OutpostRewardType.valueOf(rewardKey.toUpperCase());
                        ConfigurationSection rewardCfg = rewardsSec.getConfigurationSection(rewardKey);
                        if (rewardCfg != null) {
                            long interval = rewardCfg.getLong("interval", 60);
                            if (rewardCfg.contains("interval-min-seconds") && rewardCfg.contains("interval-max-seconds")) {
                                long lo = rewardCfg.getLong("interval-min-seconds");
                                long hi = rewardCfg.getLong("interval-max-seconds");
                                interval = Math.max(1L, Math.round((lo + hi) / 2.0));
                            }
                            RewardConfig config = new RewardConfig(type, interval);

                            // Load all properties
                            for (String prop : rewardCfg.getKeys(false)) {
                                if (!prop.equals("interval")) {
                                    config.set(prop, rewardCfg.get(prop));
                                }
                            }
                            outpost.addReward(type, config);
                        }
                    } catch (IllegalArgumentException e) {
                        plugin.getLogger().warning("[OutpostManager] Invalid reward type: " + rewardKey);
                    }
                }
            }

            // Load buffs
            ConfigurationSection buffsSec = opSec.getConfigurationSection("buffs");
            if (buffsSec != null) {
                for (String buffKey : buffsSec.getKeys(false)) {
                    try {
                        OutpostBuffType type = OutpostBuffType.valueOf(buffKey.toUpperCase());
                        if (isPotionStyleOutpostBuff(type)) {
                            plugin.getLogger().warning("[OutpostManager] Ignoring potion-style outpost buff '"
                                    + buffKey + "' on '" + key + "'. Use stat buffs only.");
                            continue;
                        }
                        ConfigurationSection buffCfg = buffsSec.getConfigurationSection(buffKey);
                        if (buffCfg != null) {
                            BuffConfig config = new BuffConfig(type);

                            // Load all properties
                            for (String prop : buffCfg.getKeys(false)) {
                                config.set(prop, buffCfg.get(prop));
                            }
                            outpost.addBuff(type, config);
                        }
                    } catch (IllegalArgumentException e) {
                        plugin.getLogger().warning("[OutpostManager] Invalid buff type: " + buffKey);
                    }
                }
            }

            // Load controller — state file first, then config.yml fallback
            String ownerStr = resolveOwnerString(key, opSec.getString("owner"));
            applyOwnerToOutpost(outpost, ownerStr);

            outposts.put(key, outpost);
        }

        refreshRegionCoordinates();

        plugin.getLogger().info("[OutpostManager] Loaded " + outposts.size() + " outposts");
    }

    /**
     * Uses each configured WorldGuard region as the source of truth for the
     * outpost location. Changes are reflected in memory and persisted so the
     * GUI never depends on manually maintained coords.x/y/z values.
     */
    public synchronized void refreshRegionCoordinates() {
        if (wg == null || outposts.isEmpty()) return;

        boolean configDirty = false;
        boolean stateDirty = false;
        int updated = 0;

        for (Outpost outpost : outposts.values()) {
            Location center = resolveWorldGuardRegionCenter(outpost.getRegionName());
            if (center == null || center.getWorld() == null) continue;

            Location previous = outpost.getCenterEffectLocation();
            if (!sameBlock(previous, center)) updated++;
            outpost.setCenterEffectLocation(center);
            configDirty |= syncConfigCoordinates(outpost.getId(), center);
            stateDirty |= syncStateCenter(outpost.getId(), center);
        }

        if (configDirty) plugin.saveConfig();
        if (stateDirty) saveOutpostStateFile();
        if (updated > 0) {
            plugin.getLogger().info("[OutpostManager] Auto-updated "
                    + updated + " outpost location(s) from WorldGuard regions.");
        }
    }

    private Location resolveWorldGuardRegionCenter(String regionName) {
        if (wg == null || regionName == null
                || regionName.trim().isEmpty()) return null;

        String id = regionName.trim();
        for (World world : Bukkit.getWorlds()) {
            try {
                RegionManager manager = wg.getRegionManager(world);
                if (manager == null) continue;
                ProtectedRegion region = manager.getRegion(id);
                if (region == null) {
                    region = manager.getRegion(id.toLowerCase(Locale.ROOT));
                }
                if (region == null) continue;

                int minX = region.getMinimumPoint().getBlockX();
                int minY = region.getMinimumPoint().getBlockY();
                int minZ = region.getMinimumPoint().getBlockZ();
                int maxX = region.getMaximumPoint().getBlockX();
                int maxY = region.getMaximumPoint().getBlockY();
                int maxZ = region.getMaximumPoint().getBlockZ();
                return new Location(world,
                        (minX + maxX + 1) / 2.0D,
                        (minY + maxY + 1) / 2.0D,
                        (minZ + maxZ + 1) / 2.0D);
            } catch (Throwable ignored) {
                // Try the next loaded world.
            }
        }
        return null;
    }

    private boolean syncConfigCoordinates(String outpostId, Location center) {
        String path = "outposts." + outpostId + ".coords";
        int x = center.getBlockX();
        int y = center.getBlockY();
        int z = center.getBlockZ();
        boolean changed = !Objects.equals(plugin.getConfig().get(path + ".x"), x)
                || !Objects.equals(plugin.getConfig().get(path + ".y"), y)
                || !Objects.equals(plugin.getConfig().get(path + ".z"), z);
        if (changed) {
            plugin.getConfig().set(path + ".x", x);
            plugin.getConfig().set(path + ".y", y);
            plugin.getConfig().set(path + ".z", z);
        }
        return changed;
    }

    private boolean syncStateCenter(String outpostId, Location center) {
        if (outpostState == null || center.getWorld() == null) return false;
        String path = outpostId.toLowerCase(Locale.ROOT) + ".center";
        boolean changed = !center.getWorld().getName().equals(
                outpostState.getString(path + ".world"))
                || Math.abs(outpostState.getDouble(path + ".x") - center.getX()) > 0.0001D
                || Math.abs(outpostState.getDouble(path + ".y") - center.getY()) > 0.0001D
                || Math.abs(outpostState.getDouble(path + ".z") - center.getZ()) > 0.0001D;
        if (changed) {
            outpostState.set(path + ".world", center.getWorld().getName());
            outpostState.set(path + ".x", center.getX());
            outpostState.set(path + ".y", center.getY());
            outpostState.set(path + ".z", center.getZ());
        }
        return changed;
    }

    private boolean sameBlock(Location first, Location second) {
        return first != null && second != null
                && first.getWorld() != null && second.getWorld() != null
                && first.getWorld().equals(second.getWorld())
                && first.getBlockX() == second.getBlockX()
                && first.getBlockY() == second.getBlockY()
                && first.getBlockZ() == second.getBlockZ();
    }

    private void loadOutpostStateFile() {
        outpostStateFile = new File(plugin.getDataFolder(), STATE_FILE);
        if (!outpostStateFile.exists()) {
            try {
                outpostStateFile.getParentFile().mkdirs();
                outpostStateFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().warning("[OutpostManager] Could not create " + STATE_FILE + ": " + e.getMessage());
            }
        }
        outpostState = YamlConfiguration.loadConfiguration(outpostStateFile);
    }

    /**
     * One-time migration: copy legacy {@code outposts.*.owner} from config.yml into {@link #STATE_FILE}.
     */
    private void migrateOwnersToStateFile() {
        boolean dirty = false;
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("outposts");
        if (sec == null) return;

        for (String key : sec.getKeys(false)) {
            if (isDeprecatedOutpostId(key)) continue;
            String statePath = key.toLowerCase(Locale.ROOT);
            if (outpostState.contains(statePath + ".owner")) continue;

            String configOwner = sec.getConfigurationSection(key) != null
                    ? sec.getConfigurationSection(key).getString("owner") : null;
            if (configOwner == null || configOwner.isEmpty()) continue;

            outpostState.set(statePath + ".owner", configOwner);
            dirty = true;
        }

        if (dirty) {
            saveOutpostStateFile();
            plugin.getLogger().info("[OutpostManager] Migrated outpost owner(s) from config.yml to " + STATE_FILE + ".");
        }
    }

    private String resolveOwnerString(String outpostId, String configOwner) {
        String id = outpostId.toLowerCase(Locale.ROOT);
        if (outpostState.contains(id + ".owner")) {
            return outpostState.getString(id + ".owner");
        }
        return configOwner;
    }

    /**
     * Restores wall-clock capture time from {@code outposts_state.yml}.
     * Missing timestamps start now so a restart does not instantly expire a hold.
     */
    private void restoreCapturedAt(Outpost outpost) {
        String path = outpost.getId().toLowerCase(Locale.ROOT) + ".captured-at";
        long stored = outpostState != null ? outpostState.getLong(path, 0L) : 0L;
        long now = System.currentTimeMillis();
        long capturedAt = (stored > 0L && stored <= now) ? stored : now;
        capturedAtTime.put(outpost.getId(), capturedAt);
        if (!lastContestTime.containsKey(outpost.getId())) {
            lastContestTime.put(outpost.getId(), capturedAt);
        }
    }

    /** Restores post-capture lock if {@code lock-until} is still in the future. */
    private void restoreLockUntil(Outpost outpost) {
        if (outpost == null || outpost.getController() == null || outpostState == null) return;
        String path = outpost.getId().toLowerCase(Locale.ROOT) + ".lock-until";
        long stored = outpostState.getLong(path, 0L);
        if (stored > System.currentTimeMillis()) {
            outpostLocks.put(outpost.getId(), stored);
        }
    }

    private Location resolveCenterLocation(String outpostId, ConfigurationSection opSec) {
        String id = outpostId.toLowerCase(Locale.ROOT);
        if (outpostState.contains(id + ".center.world")) {
            World world = Bukkit.getWorld(outpostState.getString(id + ".center.world"));
            if (world != null) {
                return new Location(
                        world,
                        outpostState.getDouble(id + ".center.x"),
                        outpostState.getDouble(id + ".center.y"),
                        outpostState.getDouble(id + ".center.z"));
            }
        }
        if (opSec != null && opSec.contains("center.world")) {
            World world = Bukkit.getWorld(opSec.getString("center.world"));
            if (world != null) {
                return new Location(
                        world,
                        opSec.getDouble("center.x"),
                        opSec.getDouble("center.y"),
                        opSec.getDouble("center.z"));
            }
        }
        return null;
    }

    private void applyOwnerToOutpost(Outpost outpost, String ownerStr) {
        if (ownerStr == null || ownerStr.equalsIgnoreCase("None") || ownerStr.isEmpty()) {
            outpost.setController(null);
            outpost.setCapTimer(0);
            return;
        }

        try {
            UUID ownerId = UUID.fromString(ownerStr);
            Clan owner = plugin.getClanManager().getClanById(ownerId);
            if (owner != null) {
                String clanIdStr = owner.getId();
                UUID resolvedId;
                try {
                    resolvedId = UUID.fromString(clanIdStr);
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().severe("[OutpostManager] Clan " + ownerId
                            + " has CORRUPTED ID. Clearing owner.");
                    outpost.setController(null);
                    outpost.setCapTimer(0);
                    return;
                }

                if (!resolvedId.equals(ownerId)) {
                    plugin.getLogger().severe("[OutpostManager] Clan UUID mismatch! Clearing owner.");
                    outpost.setController(null);
                    outpost.setCapTimer(0);
                } else {
                    outpost.setController(ownerId);
                    outpost.setCapTimer(outpost.getMaxCapTime());
                    controllerCache.put(outpost.getId(), owner);
                    restoreCapturedAt(outpost);
                    restoreLockUntil(outpost);
                    startRewardTasks(outpost);
                }
            } else {
                plugin.getLogger().warning("[OutpostManager] Clan " + ownerId
                        + " owns '" + outpost.getId() + "' but no longer exists! Clearing owner.");
                outpost.setController(null);
                outpost.setCapTimer(0);
            }
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("[OutpostManager] Invalid owner UUID for '"
                    + outpost.getId() + "': " + ownerStr);
        }
    }

    private void createDefaultConfig() {
        // This will be filled by config template
        plugin.getLogger().info("[OutpostManager] Creating default outpost configuration...");
    }

    private static boolean isWellOutpost(Outpost outpost) {
        return outpost != null && "well".equalsIgnoreCase(outpost.getId());
    }

    /** Bodies on the plate at tick time — empty Well pays 0. */
    private int countOwnerBodiesOnPlate(Outpost outpost, Clan owner) {
        if (outpost == null || owner == null) return 0;
        int present = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p == null || !p.isOnline() || p.isDead()) continue;
            if (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE) continue;
            Clan clan = plugin.getClanManager() != null ? plugin.getClanManager().getClanByPlayer(p) : null;
            if (clan == null || !clan.getId().equals(owner.getId())) continue;
            if (findOutpostCovering(p) == outpost) present++;
        }
        return present;
    }

    /**
     * Adds The Well if live config still has four sites. Does not overwrite a staff region.
     */
    private void migrateWellSeed() {
        int current = plugin.getConfig().getInt("outposts.well.seed-version", 0);
        boolean missing = !plugin.getConfig().isConfigurationSection("outposts.well");
        if (current >= 1 && !missing) return;
        String path = "outposts.well";
        if (missing || current < 1) {
            if (!plugin.getConfig().isSet(path + ".name")) {
                plugin.getConfig().set(path + ".name", "The Well");
            }
            if (!plugin.getConfig().isSet(path + ".region")) {
                plugin.getConfig().set(path + ".region", "outpost_well");
            }
            plugin.getConfig().set(path + ".capture-time", 20);
            plugin.getConfig().set(path + ".max-hold-minutes", 30);
            plugin.getConfig().set(path + ".min-online", 5);
            plugin.getConfig().set(path + ".hidden", false);
            plugin.getConfig().set(path + ".post-capture-lock-mode", "none");
            plugin.getConfig().set(path + ".capture-points", 0);
            plugin.getConfig().set(path + ".owner", "None");
            plugin.getConfig().set(path + ".rewards.clan_points_drip.interval", 120);
            plugin.getConfig().set(path + ".rewards.clan_points_drip.amount", 12);
            plugin.getConfig().set(path + ".rewards.clan_points_drip.first-interval", 120);
            plugin.getConfig().set(path + ".seed-version", 1);
            ensureRegionOnList("combat.no-knockback-regions", "outpost_well");
            ensureRegionOnList("warzone.regions", "outpost_well");
            plugin.saveConfig();
            plugin.getLogger().info("[OutpostManager] Seeded The Well (30m hold, +12 Team Points / 2m). Bind WG with /outpost admin setregion well <region>.");
        }
    }

    private void ensureRegionOnList(String path, String region) {
        List<String> list = new ArrayList<String>(plugin.getConfig().getStringList(path));
        for (String existing : list) {
            if (existing != null && existing.equalsIgnoreCase(region)) return;
        }
        list.add(region);
        plugin.getConfig().set(path, list);
    }

    /**
     * Live configs still on the gapple/pearl/XP bundle (or whole-building WG region)
     * get mix plate biased to helm/boots plus shop-scale util.
     */
    private void migrateArsenalLootSeed() {
        int current = plugin.getConfig().getInt("outposts.arsenal.rewards.loot_drop.loot-seed", 0);
        String region = plugin.getConfig().getString("outposts.arsenal.region", "thearsenal");
        boolean regionGap = region == null || "thearsenal".equalsIgnoreCase(region.trim());
        if (current >= 2 && !regionGap) return;
        String path = "outposts.arsenal.rewards.loot_drop";
        plugin.getConfig().set("outposts.arsenal.region", "thearsenal_cap");
        plugin.getConfig().set(path + ".picks", 1);
        plugin.getConfig().set(path + ".guaranteed-plate", "mix");
        plugin.getConfig().set(path + ".plate-bias", "gaps");
        plugin.getConfig().set(path + ".loot-seed", 2);
        List<String> items = new ArrayList<String>();
        items.add("COMMON:GOLDEN_APPLE:8:12");
        items.add("COMMON:EXP_BOTTLE:16:24");
        items.add("RARE:ENDER_PEARL:4:8");
        items.add("RARE:item:web:2:3");
        items.add("LEGENDARY:ENDER_PEARL:8:12");
        plugin.getConfig().set(path + ".items", items);
        plugin.saveConfig();
        plugin.getLogger().info("[OutpostManager] Arsenal loot-seed -> 2 (helm/boots mix plate + fight util, cap region).");
    }

    /** Removes legacy {@code outposts.vault} / {@code outposts.drip} from disk config and saved owners. */
    private void purgeDeprecatedOutpostConfig() {
        boolean dirty = false;
        for (String id : DEPRECATED_OUTPOST_IDS) {
            if (plugin.getConfig().isConfigurationSection("outposts." + id)) {
                plugin.getConfig().set("outposts." + id, null);
                dirty = true;
            }
            if (outpostState != null && outpostState.contains(id)) {
                outpostState.set(id, null);
                saveOutpostStateFile();
            }
        }
        if (dirty) {
            plugin.saveConfig();
            plugin.getLogger().info("[OutpostManager] Removed deprecated outpost section(s) from config.yml.");
        }
    }

    public static boolean isDeprecatedOutpostId(String id) {
        return id != null && DEPRECATED_OUTPOST_IDS.contains(id.trim().toLowerCase(Locale.ROOT));
    }

    /** Player-facing GUI / list — excludes hidden and retired sites. */
    public boolean isMenuVisibleOutpost(Outpost op) {
        return op != null && !op.isHidden() && !isDeprecatedOutpostId(op.getId());
    }

    public List<Outpost> getMenuOutposts() {
        List<Outpost> list = new ArrayList<>();
        for (Outpost op : outposts.values()) {
            if (isMenuVisibleOutpost(op)) list.add(op);
        }
        return list;
    }

    // =========================================================================
    // SAVE
    // =========================================================================

    public void saveOutposts() {
        for (Outpost op : outposts.values()) {
            String path = op.getId().toLowerCase(Locale.ROOT);
            outpostState.set(path + ".owner",
                    op.getController() != null ? op.getController().toString() : "None");
            Long capturedAt = capturedAtTime.get(op.getId());
            if (op.getController() != null && capturedAt != null) {
                outpostState.set(path + ".captured-at", capturedAt.longValue());
            } else {
                outpostState.set(path + ".captured-at", null);
            }
            Long lockUntil = outpostLocks.get(op.getId());
            if (op.getController() != null && lockUntil != null && lockUntil > System.currentTimeMillis()) {
                outpostState.set(path + ".lock-until", lockUntil.longValue());
            } else {
                outpostState.set(path + ".lock-until", null);
            }
            Location center = op.getCenterEffectLocation();
            if (center != null && center.getWorld() != null) {
                outpostState.set(path + ".center.world", center.getWorld().getName());
                outpostState.set(path + ".center.x", center.getX());
                outpostState.set(path + ".center.y", center.getY());
                outpostState.set(path + ".center.z", center.getZ());
            } else {
                outpostState.set(path + ".center", null);
            }
        }
        saveOutpostStateFile();
    }

    private void saveOutpostStateFile() {
        if (outpostState == null || outpostStateFile == null) return;
        try {
            outpostState.save(outpostStateFile);
        } catch (IOException e) {
            plugin.getLogger().severe("[OutpostManager] Failed to save " + STATE_FILE + ": " + e.getMessage());
        }
    }

    private void saveOutpostsDeferred() {
        Bukkit.getScheduler().runTaskLater(plugin, this::saveOutposts, 1L);
    }

    private void rebuildRegionIndex() {
        outpostsByRegionIdLower.clear();
        for (Outpost op : outposts.values()) {
            String rn = op.getRegionName();
            if (rn != null && !rn.isEmpty()) outpostsByRegionIdLower.put(rn.toLowerCase(), op);
        }
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    // ── DecentHolograms / spawn boards (short, no duplicate outpost names) ─────

    /** %apex_outpost_holo_status_<id>% — e.g. {@code &8┃ &7Held by &6Clan} */
    public String getHoloStatusLine(String rawId) {
        String id = resolveOutpostIdKey(rawId);
        Outpost op = getOutpost(id);
        if (op == null) return holoRow(ChatColor.GRAY + "Unknown");
        if (isPopulationClosed(op)) {
            return holoRow(ChatColor.RED + "Closed " + ChatColor.DARK_GRAY + "· "
                    + ChatColor.GRAY + "need " + getPopulationMinOnline(op) + " online");
        }

        Clan owner = getOutpostOwner(id);
        if (owner != null) {
            return holoRow(ChatColor.GRAY + "Held by " + ChatColor.GOLD + owner.getName());
        }
        int pct = op.getPercentage();
        if (pct > 0) {
            return holoRow(ChatColor.YELLOW + "Contested " + ChatColor.GRAY + "· " + ChatColor.WHITE + pct + "%");
        }
        return holoRow(ChatColor.GRAY + "Neutral " + ChatColor.DARK_GRAY + "· " + ChatColor.GRAY + "Open");
    }

    /** Remaining post-capture lock in seconds, or {@code 0} if unlocked / unknown. */
    public long getLockRemainingSeconds(String rawId) {
        Long lockUntil = lookupLockUntil(rawId);
        if (lockUntil == null) return 0L;
        return Math.max(0L, (lockUntil - System.currentTimeMillis()) / 1000L);
    }

    /** %apex_outpost_locked_<id>% — {@code Locked} while sealed, else a single space. */
    public String getHoloLockedLabel(String rawId) {
        if (getLockRemainingSeconds(rawId) <= 0L) return " ";
        return ChatColor.RED.toString() + ChatColor.BOLD + "Locked";
    }

    /** %apex_outpost_lock_time_<id>% — {@code 12m 4s} while sealed, else a single space. */
    public String getHoloLockTimer(String rawId) {
        long remainSec = getLockRemainingSeconds(rawId);
        if (remainSec <= 0L) return " ";
        return ChatColor.YELLOW + formatLockCountdown(remainSec);
    }

    /**
     * %apex_outpost_lock_line_<id>% — in-world control-point boards (Status / Capture style).
     * {@code Locked » 12m 4s} while sealed, else a single space.
     */
    public String getControlPointLockLine(String rawId) {
        Outpost op = getOutpost(resolveOutpostIdKey(rawId));
        if (isPopulationClosed(op)) {
            return ChatColor.RED.toString() + ChatColor.BOLD + "Closed"
                    + ChatColor.DARK_GRAY + " » "
                    + ChatColor.GRAY + "need " + getPopulationMinOnline(op) + " online";
        }
        long remainSec = getLockRemainingSeconds(rawId);
        if (remainSec <= 0L) return " ";
        return ChatColor.RED.toString() + ChatColor.BOLD + "Locked"
                + ChatColor.DARK_GRAY + " » "
                + ChatColor.YELLOW + formatLockCountdown(remainSec);
    }

    /** %apex_outpost_holo_lock_<id>% — post-capture lock, else remaining max-hold, else blank. */
    public String getHoloLockLine(String rawId) {
        String id = resolveOutpostIdKey(rawId);
        Outpost op = getOutpost(id);
        if (isPopulationClosed(op)) {
            return " ";
        }
        long remainSec = getLockRemainingSeconds(id);
        if (remainSec > 0L) {
            return holoRow(ChatColor.RED.toString() + ChatColor.BOLD + "Locked"
                    + ChatColor.DARK_GRAY + " » "
                    + ChatColor.YELLOW + formatLockCountdown(remainSec));
        }
        String holdLeft = getMaxHoldRemainingCompact(id);
        if (holdLeft != null) {
            return holoRow(ChatColor.YELLOW + "Drops in"
                    + ChatColor.DARK_GRAY + " » "
                    + ChatColor.WHITE + holdLeft);
        }
        return " ";
    }

    private Long lookupLockUntil(String rawId) {
        String id = resolveOutpostIdKey(rawId);
        Long until = outpostLocks.get(id);
        if (until != null) return until;
        Outpost op = getOutpost(id);
        return op != null ? outpostLocks.get(op.getId()) : null;
    }

    /**
     * Remaining max-hold as {@code 48m} / {@code 1h 2m}, or {@code null} if not held or no timer.
     */
    public String getMaxHoldRemainingCompact(String outpostId) {
        if (outpostId == null) return null;
        Outpost op = getOutpost(resolveOutpostIdKey(outpostId));
        if (op == null || op.getController() == null) return null;
        int maxHoldMin = resolveMaxHoldMinutes(op);
        if (maxHoldMin < 1) return null;
        Long capturedAt = capturedAtTime.get(op.getId());
        if (capturedAt == null) return formatLockCountdown(maxHoldMin * 60L);
        long remainMs = capturedAt + (maxHoldMin * 60_000L) - System.currentTimeMillis();
        if (remainMs <= 0L) return "0s";
        return formatLockCountdown(remainMs / 1000L);
    }

    /** %apex_outpost_holo_perks_<id>% — static passive buffs from config (all configured buffs). */
    public String getHoloPerksLine(String rawId) {
        String id = resolveOutpostIdKey(rawId);
        Outpost op = getOutpost(id);
        if (op == null) return " ";

        Map<OutpostBuffType, BuffConfig> buffs = op.getBuffs();
        if (buffs.isEmpty()) return " ";

        List<String> parts = new ArrayList<>();
        for (Map.Entry<OutpostBuffType, BuffConfig> entry : buffs.entrySet()) {
            parts.add(formatBuffHoloShort(entry.getKey(), entry.getValue()));
        }
        return holoRow(String.join(ChatColor.DARK_GRAY + " · " + ChatColor.GRAY, parts));
    }

    /** %apex_outpost_holo_reward_<id>_<type>% — e.g. {@code &8┃ &6Combat Supplies &7drops in &e34m 2s} */
    public String getHoloRewardLine(String rawId, OutpostRewardType type) {
        String id = resolveOutpostIdKey(rawId);
        Outpost op = getOutpost(id);
        if (op == null) return holoRow(ChatColor.GRAY + "—");

        if (type == null) {
            type = findEarliestRewardType(id);
            if (type == null) return holoRow(ChatColor.GRAY + "—");
        }

        RewardConfig cfg = op.getReward(type);
        String subject = formatHoloRewardSubject(type, cfg);
        String time = getNextRewardTimeCompact(id, type);

        if (type == OutpostRewardType.MONEY_PERIODIC && "N/A".equals(time)) {
            return holoRow(subject);
        }
        return holoRow(subject + holoDropsInSuffix(time));
    }

    /** %apex_outpost_holo_points_<id>% — e.g. {@code &8┃ &f12 &7team points drops in &e34m 2s} */
    public String getHoloClanPointsLine(String rawId) {
        String id = resolveOutpostIdKey(rawId);
        Outpost op = getOutpost(id);
        if (op == null || op.getReward(OutpostRewardType.CLAN_POINTS_DRIP) == null) {
            return holoRow(ChatColor.GRAY + "—");
        }
        if (isPopulationClosed(op)) {
            return holoRow(ChatColor.GRAY + "Need " + getPopulationMinOnline(op) + " online");
        }

        String amt = getClanPointsDripNextAmountColored(id);
        String time = getNextRewardTimeCompact(id, OutpostRewardType.CLAN_POINTS_DRIP);
        return holoRow(amt + ChatColor.GRAY + " team points" + holoDropsInSuffix(time));
    }

    /** %apex_outpost_holo_buff_<id>% — buff-only or hybrid outposts (e.g. Shrine) */
    public String getHoloBuffLine(String rawId) {
        String id = resolveOutpostIdKey(rawId);
        Outpost op = getOutpost(id);
        if (op == null) return holoRow(ChatColor.GRAY + "—");

        Clan owner = getOutpostOwner(id);
        if (owner == null) {
            int pct = op.getPercentage();
            if (pct > 0) {
                return holoRow(ChatColor.YELLOW + "Capturing… " + ChatColor.WHITE + pct + "%");
            }
            return holoRow(ChatColor.GRAY + "Capture for team buffs");
        }

        List<String> parts = new ArrayList<>();
        for (Map.Entry<OutpostBuffType, BuffConfig> entry : op.getBuffs().entrySet()) {
            parts.add(formatBuffHoloShort(entry.getKey(), entry.getValue()));
            if (parts.size() >= 2) break;
        }
        if (parts.isEmpty()) {
            return holoRow(ChatColor.GRAY + "Team buffs active");
        }
        return holoRow(String.join(ChatColor.DARK_GRAY + " · " + ChatColor.GRAY, parts));
    }

    private OutpostRewardType findEarliestRewardType(String id) {
        Map<OutpostRewardType, Long> times = nextRewardTimes.get(resolveOutpostIdKey(id));
        if (times == null || times.isEmpty()) return null;
        OutpostRewardType best = null;
        long minAt = Long.MAX_VALUE;
        for (Map.Entry<OutpostRewardType, Long> e : times.entrySet()) {
            if (e.getValue() != null && e.getValue() < minAt) {
                minAt = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    private static String holoRow(String body) {
        return ChatColor.DARK_GRAY + "┃ " + body;
    }

    private static String holoDropsInSuffix(String time) {
        return ChatColor.GRAY + " drops in " + holoCountdownColored(time);
    }

    private static String holoCountdownColored(String time) {
        if (time == null || time.isEmpty() || "N/A".equals(time)) {
            return ChatColor.GRAY + "—";
        }
        return ChatColor.YELLOW + time;
    }

    private String formatHoloRewardSubject(OutpostRewardType type, RewardConfig cfg) {
        switch (type) {
            case LOOT_DROP:
                return ChatColor.GOLD + "Combat Supplies";
            case MONEY_PERIODIC: {
                int amount = cfg != null ? cfg.getInt("amount", 1000) : 1000;
                return ChatColor.GREEN + "$" + String.format(Locale.US, "%,d", amount);
            }
            case CRATE_KEYS:
                return ChatColor.YELLOW + formatCrateKeyHoloLabel(cfg);
            default:
                return ChatColor.GRAY + "Reward";
        }
    }

    private String formatCrateKeyHoloLabel(RewardConfig cfg) {
        if (cfg == null) return "Keys";
        if (cfg.getBoolean("use-weighted-keys", false)) {
            return formatCrateDisplayName(resolvePrimaryWeightedCrateId(cfg)) + " Keys";
        }
        List<String> cratePool = cfg.getStringList("crates");
        String crate = !cratePool.isEmpty()
                ? cratePool.get(0)
                : cfg.getString("crate", "vote");
        int amount = cfg.getInt("amount", 1);
        String name = formatCrateDisplayName(crate);
        if (amount > 1) {
            return amount + "x " + name + " Keys";
        }
        return name + " Keys";
    }

    private String resolvePrimaryWeightedCrateId(RewardConfig cfg) {
        Object poolRaw = cfg.get("weighted-pool");
        if (!(poolRaw instanceof List)) {
            return cfg.getString("crate", "vote");
        }
        List<?> pool = (List<?>) poolRaw;
        String best = null;
        int bestWeight = -1;
        for (Object entry : pool) {
            if (!(entry instanceof Map)) continue;
            Map<?, ?> map = (Map<?, ?>) entry;
            Object crateObj = map.get("crate");
            Object weightObj = map.get("weight");
            if (!(crateObj instanceof String)) continue;
            int weight = weightObj instanceof Number ? ((Number) weightObj).intValue() : 0;
            if (weight > bestWeight) {
                bestWeight = weight;
                best = (String) crateObj;
            }
        }
        return best != null ? best : cfg.getString("crate", "vote");
    }

    private String formatCrateDisplayName(String crateId) {
        if (crateId == null || crateId.isEmpty()) return "Crate";
        try {
            String display = plugin.getCrateManager().getCrate(crateId.toLowerCase(Locale.ROOT)).getDisplayName();
            return ChatColor.stripColor(ChatUtil.color(display));
        } catch (Exception ignored) {
            return crateId.substring(0, 1).toUpperCase(Locale.ROOT) + crateId.substring(1).toLowerCase(Locale.ROOT);
        }
    }

    private static String formatBuffHoloShort(OutpostBuffType type, BuffConfig buff) {
        switch (type) {
            case SPEED:
                return ChatColor.AQUA + "Speed " + toRoman(buff.getInt("level", 1));
            case STRENGTH:
                return ChatColor.RED + "Strength " + toRoman(buff.getInt("level", 1));
            case RESISTANCE:
                return ChatColor.BLUE + "Res " + toRoman(buff.getInt("level", 1));
            case REGENERATION:
                return ChatColor.LIGHT_PURPLE + "Regen " + toRoman(buff.getInt("level", 1));
            case COIN_BOOST:
                return ChatColor.GOLD + "+" + (int) buff.getDouble("percent", 0) + "% Coins";
            case POINTS_BOOST:
                return ChatColor.YELLOW + "+" + (int) buff.getDouble("percent", 0) + "% Team Pts";
            case XP_BOOST:
                return ChatColor.AQUA + "+" + (int) buff.getDouble("percent", 0) + "% XP";
            case NO_HUNGER:
                return ChatColor.GREEN + "No Hunger";
            case DAMAGE_BOOST:
                return ChatColor.RED + "+" + (int) buff.getDouble("percent", 0) + "% Dmg on points";
            case DAMAGE_REDUCTION:
                return ChatColor.BLUE + "+" + (int) buff.getDouble("percent", 0) + "% DR on points";
            default:
                return ChatColor.GRAY + type.name();
        }
    }

    // For %outpost_line_<id>% (tab / sidebar — includes outpost name)
    public String getOutpostLine(String id) {
        return getOutpostLine(id, null);
    }

    /**
     * TAB line: name stays readable; color tracks state (yours / held / contest / open).
     */
    public String getOutpostLine(String id, Player viewer) {
        Outpost op = getOutpost(id);
        if (op == null) return ChatColor.GRAY + "·";

        String name = op.getDisplayName();
        if (isPopulationClosed(op)) {
            return ChatColor.GRAY + name + ChatColor.DARK_GRAY + " » " + ChatColor.RED + "Closed";
        }

        Clan owner = getOutpostOwner(id);
        ChatColor nameColor = ChatColor.WHITE;
        String status;

        if (owner != null) {
            boolean yours = false;
            if (viewer != null && plugin.getClanManager() != null) {
                Clan viewerClan = plugin.getClanManager().getClanByPlayer(viewer);
                yours = viewerClan != null && viewerClan.getId() != null
                        && viewerClan.getId().equals(owner.getId());
            }
            nameColor = yours ? ChatColor.GREEN : ChatColor.WHITE;
            status = ChatColor.GOLD + owner.getName();
        } else if (op.getPercentage() > 0) {
            nameColor = ChatColor.YELLOW;
            status = ChatColor.YELLOW.toString() + op.getPercentage() + "%";
        } else {
            status = ChatColor.GRAY + "Neutral";
        }

        return nameColor + name + ChatColor.DARK_GRAY + " » " + status;
    }

    // For %outpost_status_<id>%
    public String getStatus(String id) {
        Outpost op = getOutpost(id);
        if (op == null) return "Unknown";
        if (isPopulationClosed(op)) return ChatColor.RED + "Closed";

        Clan owner = getOutpostOwner(id);
        if (owner != null) return ChatColor.GREEN + "Secured";

        int pct = op.getPercentage();
        if (pct > 0) return ChatColor.YELLOW + "Contested " + pct + "%";
        return ChatColor.GRAY + "Neutral";
    }

    // For %outpost_progress_<id>%
    public int getPercentage(Outpost op) {
        return op == null ? 0 : op.getPercentage();
    }

    // For %arsenal_next%, %mint_next%, %forge_next%
    public String getTimeUntilDrop() {
        return getNextRewardTimeCompact("arsenal", OutpostRewardType.LOOT_DROP);
    }

    public String getTimeUntilMintDrop() {
        return getNextRewardTimeCompact("mint", OutpostRewardType.MONEY_PERIODIC);
    }

    public String getTimeUntilForgeDrop() {
        return getNextRewardTimeCompact("forge", OutpostRewardType.CRATE_KEYS);
    }

    /**
     * Outpost shown on sidebar while capping / defending — only when the player is
     * physically inside that outpost's WG capture region (not merely because their clan
     * holds global capper state after they teleported away).
     */
    public Outpost getPlayerCappingOutpost(Player p) {
        Outpost standingIn = findOutpostCovering(p);
        if (standingIn == null) return null;
        if (isPopulationClosed(standingIn)) return null;

        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) return null;
        UUID clanId = safeClanUuid(clan);
        if (clanId == null) return null;

        if (standingIn.getController() == null && clanId.equals(standingIn.getCapper())) {
            return standingIn;
        }
        if (clanId.equals(standingIn.getController()) && standingIn.getPercentage() < 100) {
            return standingIn;
        }
        return null;
    }

    private UUID safeClanUuid(Clan clan) {
        if (clan == null) return null;
        String id = clan.getId();
        if (id == null) return null;
        try { return UUID.fromString(id); } catch (IllegalArgumentException ignored) { return null; }
    }

    private void depositToVault(Clan clan, List<ItemStack> items) {
        if (items.isEmpty()) return;
        List<ItemStack> leftovers = clan.depositItems(items);
        for (ItemStack item : leftovers) clan.addPendingReward(item);
        plugin.getClanManager().saveClan(clan);
    }

    /**
     * Virtual keys go to the team leader (Mongo if they are offline). Physical key
     * items never enter the team vault — crates only accept virtual balances.
     */
    private void creditCrateKeysToLeader(Clan clan, Map<String, Integer> counts) {
        if (clan == null || counts == null || counts.isEmpty()) return;
        UUID recipient = clan.getLeader();
        if (recipient == null) {
            List<Player> online = clan.getOnlineMembers();
            if (!online.isEmpty()) recipient = online.get(0).getUniqueId();
        }
        if (recipient == null) return;
        CrateManager crates = plugin.getCrateManager();
        if (crates == null) return;
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) continue;
            crates.giveKey(recipient, entry.getKey(), entry.getValue(), true);
        }
    }

    /** Pulls crate-key items out of a loot list and credits them to the leader. */
    private List<ItemStack> creditPhysicalKeysInItems(Clan clan, List<ItemStack> items) {
        if (clan == null || items == null || items.isEmpty()) {
            return items != null ? items : Collections.<ItemStack>emptyList();
        }
        CrateManager crates = plugin.getCrateManager();
        if (crates == null || !crates.useVirtualKeys()) return items;
        List<ItemStack> kept = new ArrayList<ItemStack>();
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        for (ItemStack stack : items) {
            if (stack == null || stack.getType() == Material.AIR) continue;
            Crate crate = crates.getCrateByKey(stack);
            if (crate != null) {
                counts.merge(crate.getId(), Math.max(1, stack.getAmount()), Integer::sum);
                continue;
            }
            kept.add(stack);
        }
        if (!counts.isEmpty()) {
            creditCrateKeysToLeader(clan, counts);
            broadcastToClan(clan,
                    ChatUtil.color("&eOutpost reward"),
                    ChatUtil.color(crateKeySummary(counts) + " &7sent to &f" + leaderName(clan) + "&7."));
        }
        return kept;
    }

    private String crateKeySummary(Map<String, Integer> counts) {
        StringBuilder summary = new StringBuilder();
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (summary.length() > 0) summary.append(ChatColor.GRAY).append(", ");
            summary.append(ChatColor.YELLOW).append(e.getValue()).append("x ")
                    .append(ChatColor.GOLD).append(e.getKey().toUpperCase(Locale.ROOT));
        }
        return summary.toString();
    }

    private String leaderName(Clan clan) {
        if (clan == null || clan.getLeader() == null) return "the team leader";
        UUID id = clan.getLeader();
        Player online = Bukkit.getPlayer(id);
        if (online != null && online.isOnline()) return online.getName();
        String cached = clan.getCachedMemberName(id);
        if (cached != null && !cached.isEmpty()) return cached;
        OfflinePlayer off = Bukkit.getOfflinePlayer(id);
        return off.getName() != null ? off.getName() : "the team leader";
    }

    private void broadcastToClan(Clan clan, String line1, String line2) {
        for (Player p : clan.getOnlineMembers()) {
            p.sendMessage("");
            p.sendMessage(line1);
            p.sendMessage(line2);
            p.sendMessage("");
        }
    }

    private String formatBuff(BuffConfig buff) {
        switch (buff.getType()) {
            case DAMAGE_BOOST:
                return ChatColor.RED + "+" + buff.getDouble("percent", 0) + "% Damage";
            case DAMAGE_REDUCTION:
                return ChatColor.BLUE + "-" + buff.getDouble("percent", 0) + "% Damage Taken";
            case SPEED:
                return ChatColor.AQUA + "Speed " + toRoman(buff.getInt("level", 1));
            case STRENGTH:
                return ChatColor.RED + "Strength " + toRoman(buff.getInt("level", 1));
            case RESISTANCE:
                return ChatColor.BLUE + "Resistance " + toRoman(buff.getInt("level", 1));
            case REGENERATION:
                return ChatColor.LIGHT_PURPLE + "Regeneration " + toRoman(buff.getInt("level", 1));
            case COIN_BOOST:
                return ChatColor.GOLD + "+" + buff.getDouble("percent", 0) + "% Coin Drops";
            case POINTS_BOOST:
                return ChatColor.YELLOW + "+" + buff.getDouble("percent", 0) + "% Team Points";
            case XP_BOOST:
                return ChatColor.AQUA + "+" + buff.getDouble("percent", 0) + "% Vanilla XP";
            case NO_HUNGER:
                return ChatColor.GREEN + "No Hunger Loss";
            default:
                return ChatColor.GRAY + buff.getType().name();
        }
    }

    private String formatReward(RewardConfig reward) {
        switch (reward.getType()) {
            case MONEY_PERIODIC:
                return ChatColor.GREEN + "$" + reward.getInt("amount", 1000) + " every " + reward.getIntervalSeconds() + "s";
            case CRATE_KEYS:
                if (reward.getBoolean("use-weighted-keys", false)) {
                    return ChatColor.YELLOW + "Weighted keys (" + reward.getInt("base-keys", 2) + "+"
                            + String.format("%.0f", reward.getDouble("bonus-third-chance", 0) * 100.0)
                            + "%) / " + reward.getIntervalSeconds() + "s";
                }
                return ChatColor.YELLOW + "" + reward.getInt("amount", 1) + "x " + reward.getString("crate", "vote").toUpperCase() + " Keys every " + reward.getIntervalSeconds() + "s";
            case LOOT_DROP:
                return ChatColor.GOLD + "Supply Drops every " + reward.getIntervalSeconds() + "s";
            case CLAN_POINTS_DRIP:
                return ChatColor.AQUA + "+" + reward.getDouble("amount", 1.0) + " Points every " + reward.getIntervalSeconds() + "s";
            default:
                return ChatColor.GRAY + reward.getType().name();
        }
    }

    private static String toRoman(int num) {
        switch (num) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            case 4: return "IV";
            case 5: return "V";
            default: return String.valueOf(num);
        }
    }

    // =========================================================================
    // PUBLIC API
    // =========================================================================

    /**
     * Multiplier applied to vanilla XP gains ({@link org.bukkit.event.player.PlayerExpChangeEvent}).
     * {@code 1.0} = unchanged; {@code percent: 50} on XP_BOOST buff → {@code 1.5}.
     */
    public double getVanillaXpMultiplier(Player p) {
        if (p == null) return 1.0;
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) return 1.0;
        double pct = 0.0;
        for (Outpost outpost : outposts.values()) {
            Clan owner = getOutpostOwner(outpost.getId());
            if (owner != null && owner.getId().equals(clan.getId())) {
                BuffConfig buff = outpost.getBuff(OutpostBuffType.XP_BOOST);
                if (buff != null) {
                    pct += buff.getDouble("percent", 0.0);
                }
            }
        }
        return Math.max(1.0, 1.0 + (pct / 100.0));
    }

    /** True when the player's clan holds an outpost with the {@link OutpostBuffType#NO_HUNGER} buff. */
    public boolean hasNoHungerBuff(Player p) {
        if (p == null) return false;
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) return false;
        for (Outpost outpost : outposts.values()) {
            Clan owner = getOutpostOwner(outpost.getId());
            if (owner != null && owner.getId().equals(clan.getId()) && outpost.hasBuff(OutpostBuffType.NO_HUNGER)) {
                return true;
            }
        }
        return false;
    }

    public Outpost getOutpost(String id) {
        return id == null ? null : outposts.get(id.toLowerCase());
    }

    /**
     * Resolves by id first, then by display name (color/spacing-insensitive).
     */
    public Outpost resolveOutpost(String input) {
        if (input == null || input.trim().isEmpty()) return null;
        Outpost byId = getOutpost(input);
        if (byId != null) return byId;

        String normalizedInput = normalizeOutpostLookupInput(input);
        for (Outpost outpost : outposts.values()) {
            String normalizedName = normalizeOutpostLookupInput(ChatColor.stripColor(outpost.getDisplayName()));
            if (normalizedInput.equals(normalizedName)) return outpost;
        }
        for (Outpost outpost : outposts.values()) {
            String normalizedName = normalizeOutpostLookupInput(ChatColor.stripColor(outpost.getDisplayName()));
            if (normalizedName.contains(normalizedInput)) return outpost;
        }
        return null;
    }

    public Collection<Outpost> getAllOutposts() {
        return new ArrayList<>(outposts.values());
    }

    public Clan getOutpostOwner(String outpostId) {
        return controllerCache.get(outpostId.toLowerCase());
    }

    /**
     * Sites with {@code min-online} (Drip) stay closed until that many players are on.
     * {@code 0} in config disables the gate.
     */
    public boolean isPopulationClosed(String rawId) {
        return isPopulationClosed(getOutpost(resolveOutpostIdKey(rawId)));
    }

    public boolean isPopulationClosed(Outpost op) {
        int min = getPopulationMinOnline(op);
        if (min < 1) return false;
        return OnlinePopulation.online() < min;
    }

    public int getPopulationMinOnline(Outpost op) {
        if (op == null) return 0;
        return Math.max(0, plugin.getConfig().getInt(
                "outposts." + op.getId().toLowerCase(Locale.ROOT) + ".min-online", 0));
    }

    public void setOutpostRegion(String id, String regionName, Location center) {
        Outpost op = outposts.get(id.toLowerCase());
        if (op != null) {
            op.setRegionName(regionName);
            op.setCenterEffectLocation(center);
            String configPath = "outposts." + op.getId().toLowerCase(Locale.ROOT);
            plugin.getConfig().set(configPath + ".region", regionName);
            plugin.saveConfig();
            saveOutposts();
            rebuildRegionIndex();
        }
    }

    public void forceNeutralize(String id) {
        Outpost op = outposts.get(id.toLowerCase());
        if (op != null && op.getController() != null) {
            neutralizeOutpost(op);
        }
    }

    /** GUI / item lore: random interval range like {@code 9m–18m (random)}. */
    public String describeRewardCadence(RewardConfig r) {
        if (r == null) return "";
        if (usesVariableInterval(r)) {
            int lo = r.getInt("interval-min-seconds", 0);
            int hi = r.getInt("interval-max-seconds", 0);
            return "&7every &f" + formatSecRangeShort(lo, hi) + " &8(&7random&8)";
        }
        return "&7every &f" + formatSecondsShort((int) r.getIntervalSeconds());
    }

    /** Post-capture lock rules for the territory GUI (matches config behaviour). */
    public List<String> describePostCaptureLockForGui(Outpost op) {
        List<String> lines = new ArrayList<>();
        if (op == null) return lines;
        long skipMs = op.getLockSkipRewardWithinMs() >= 0L
                ? op.getLockSkipRewardWithinMs()
                : plugin.getConfig().getLong("outposts.reward-lock-skip-within-ms", 900000L);
        int skipMin = (int) Math.max(1L, skipMs / 60000L);
        switch (op.getPostCaptureLockMode()) {
            case NONE:
                lines.add("&7Lock: &aNone &8· &7Always contestable");
                break;
            case REWARD_AWARE:
                lines.add("&7Lock: &eSkipped &7if next payout is within");
                lines.add("&f" + skipMin + " minutes &7— otherwise timed lock applies");
                break;
            case NORMAL:
            default:
                long lockMs = op.resolvePostCaptureLockMs(
                        plugin.getConfig().getLong("outposts.lock-duration-ms", 900000L));
                int lockMin = (int) Math.max(1L, lockMs / 60000L);
                lines.add("&7Lock: &f~" + lockMin + "m &7after capture, then &aopen");
                lines.add("&7         &8· &7Anyone can flip the cap again");
                break;
        }
        lines.add("&7Capture: &fTeams only &8· &7Solo players cannot progress");
        return lines;
    }

    private static String formatSecondsShort(int sec) {
        if (sec <= 0) return "0s";
        if (sec % 3600 == 0 && sec >= 3600) return (sec / 3600) + "h";
        if (sec % 60 == 0 && sec >= 60) return (sec / 60) + "m";
        if (sec >= 3600) return (sec / 3600) + "h " + ((sec % 3600) / 60) + "m";
        if (sec >= 60) return (sec / 60) + "m " + (sec % 60) + "s";
        return sec + "s";
    }

    private static String formatSecRangeShort(int loSec, int hiSec) {
        if (hiSec < loSec) {
            int t = loSec;
            loSec = hiSec;
            hiSec = t;
        }
        return formatSecondsShort(loSec) + "–" + formatSecondsShort(hiSec);
    }

    private boolean isPotionStyleOutpostBuff(OutpostBuffType type) {
        if (type == null) return false;
        switch (type) {
            case SPEED:
            case STRENGTH:
            case RESISTANCE:
            case REGENERATION:
            case FIRE_RESISTANCE:
            case ABSORPTION:
                return true;
            default:
                return false;
        }
    }

    /** Stat/economy buffs editable in the admin GUI (excludes legacy potion-style buffs). */
    public boolean isEditableBuffType(OutpostBuffType type) {
        return type != null && !isPotionStyleOutpostBuff(type);
    }

    /**
     * Writes {@code outposts.<id>.buffs} from the in-memory outpost, replacing the whole section.
     */
    public void saveOutpostBuffs(String outpostId) {
        Outpost op = getOutpost(outpostId);
        if (op == null) return;

        String id = op.getId().toLowerCase(Locale.ROOT);
        String path = "outposts." + id + ".buffs";
        plugin.getConfig().set(path, null);

        Map<OutpostBuffType, BuffConfig> buffs = op.getBuffs();
        for (Map.Entry<OutpostBuffType, BuffConfig> entry : buffs.entrySet()) {
            if (isPotionStyleOutpostBuff(entry.getKey())) continue;
            String buffKey = entry.getKey().name().toLowerCase(Locale.ROOT);
            BuffConfig buff = entry.getValue();
            String buffPath = path + "." + buffKey;
            for (String prop : buff.getPropertyKeys()) {
                plugin.getConfig().set(buffPath + "." + prop, buff.get(prop));
            }
        }

        plugin.saveConfig();
    }

    public void removeOutpostBuff(String outpostId, OutpostBuffType type, boolean persist) {
        Outpost op = getOutpost(outpostId);
        if (op == null || type == null) return;
        op.removeBuff(type);
        if (persist) {
            saveOutpostBuffs(outpostId);
        }
    }

    public static Map<OutpostBuffType, BuffConfig> copyBuffMap(Map<OutpostBuffType, BuffConfig> source) {
        Map<OutpostBuffType, BuffConfig> copy = new LinkedHashMap<>();
        if (source == null) return copy;
        for (Map.Entry<OutpostBuffType, BuffConfig> entry : source.entrySet()) {
            if (entry.getValue() != null) {
                copy.put(entry.getKey(), entry.getValue().copy());
            }
        }
        return copy;
    }

    public void applyBuffDraft(String outpostId, Map<OutpostBuffType, BuffConfig> draft) {
        Outpost op = getOutpost(outpostId);
        if (op == null) return;
        for (OutpostBuffType type : new ArrayList<>(op.getBuffs().keySet())) {
            op.removeBuff(type);
        }
        if (draft != null) {
            for (Map.Entry<OutpostBuffType, BuffConfig> entry : draft.entrySet()) {
                if (entry.getValue() != null) {
                    op.addBuff(entry.getKey(), entry.getValue().copy());
                }
            }
        }
    }

    // For scoreboard/GUI
    public String getNextRewardTime(String outpostId, OutpostRewardType type) {
        String id = resolveOutpostIdKey(outpostId);
        Map<OutpostRewardType, Long> times = nextRewardTimes.get(id);
        if (times == null) return "N/A";
        Long time = times.get(type);
        if (time == null) return "N/A";

        long diff = time - System.currentTimeMillis();
        if (diff <= 0) return "Imminent";

        long seconds = diff / 1000;
        if (seconds >= 60) {
            return (seconds / 60) + "m " + (seconds % 60) + "s";
        }
        return seconds + "s";
    }

    /** Next Outpost Keys Vote-key drop for a held site, same format as {@link #getNextRewardTime}. */
    public String getNextOutpostKeyTime(String outpostId) {
        String id = resolveOutpostIdKey(outpostId);
        Long time = nextOutpostKeyTimes.get(id);
        if (time == null) return "N/A";
        long diff = time - System.currentTimeMillis();
        if (diff <= 0) return "Imminent";
        long seconds = diff / 1000;
        if (seconds >= 60) {
            return (seconds / 60) + "m " + (seconds % 60) + "s";
        }
        return seconds + "s";
    }

    /**
     * Normalizes hologram / PlaceholderAPI outpost id fragments (lowercase trim).
     * Config keys under {@code outposts:} are the source of truth (e.g. {@code shrine}, {@code drip}).
     */
    public String resolveOutpostIdKey(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    /** Earliest upcoming reward for this site — compact (e.g. {@code 2m 59s}). */
    public String getShortestNextRewardCompact(String rawId) {
        String id = resolveOutpostIdKey(rawId);
        Map<OutpostRewardType, Long> times = nextRewardTimes.get(id);
        if (times == null || times.isEmpty()) return "N/A";
        long minAt = Long.MAX_VALUE;
        for (Long t : times.values()) {
            if (t != null && t < minAt) minAt = t;
        }
        if (minAt == Long.MAX_VALUE) return "N/A";
        return formatMillisUntilRewardCompact(minAt);
    }

    /** Next payout for one reward type — compact (e.g. {@code 2h 15m}). */
    public String getNextRewardTimeCompact(String rawId, OutpostRewardType type) {
        String id = resolveOutpostIdKey(rawId);
        Map<OutpostRewardType, Long> times = nextRewardTimes.get(id);
        if (times == null) return "N/A";
        Long at = times.get(type);
        if (at == null) return "N/A";
        return formatMillisUntilRewardCompact(at);
    }

    /**
     * Parses {@code mint_money}, {@code arsenal_loot}, etc. for typed holo placeholders.
     * Returns {@code null} when {@code rest} has no recognized reward suffix.
     */
    public TypedOutpostNextRequest parseTypedOutpostNextRequest(String rest) {
        if (rest == null || rest.isEmpty()) return null;

        String[][] suffixes = {
                {"money_periodic", "MONEY_PERIODIC"},
                {"clan_points_drip", "CLAN_POINTS_DRIP"},
                {"crate_keys", "CRATE_KEYS"},
                {"loot_drop", "LOOT_DROP"},
                {"money", "MONEY_PERIODIC"},
                {"points", "CLAN_POINTS_DRIP"},
                {"keys", "CRATE_KEYS"},
                {"loot", "LOOT_DROP"},
        };

        String lower = rest.toLowerCase(Locale.ROOT);
        for (String[] entry : suffixes) {
            String suffix = entry[0];
            String needle = "_" + suffix;
            if (!lower.endsWith(needle) || rest.length() <= needle.length()) continue;

            OutpostRewardType type;
            try {
                type = OutpostRewardType.valueOf(entry[1]);
            } catch (IllegalArgumentException ignored) {
                continue;
            }

            String id = rest.substring(0, rest.length() - needle.length());
            if (id.isEmpty()) continue;
            return new TypedOutpostNextRequest(resolveOutpostIdKey(id), type);
        }
        return null;
    }

    public static final class TypedOutpostNextRequest {
        public final String outpostId;
        public final OutpostRewardType rewardType;

        public TypedOutpostNextRequest(String outpostId, OutpostRewardType rewardType) {
            this.outpostId = outpostId;
            this.rewardType = rewardType;
        }
    }

    private String formatMillisUntilRewardCompact(long atMillis) {
        long diff = atMillis - System.currentTimeMillis();
        if (diff <= 0) return "Soon";
        long seconds = diff / 1000;
        if (seconds >= 3600) return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
        if (seconds >= 60) return (seconds / 60) + "m " + (seconds % 60) + "s";
        return seconds + "s";
    }

    /**
     * DecentHolograms-style countdown with split colors, e.g.
     * {@code &f2 &7minutes and &f59 &7seconds}.
     */
    public String getNextRewardCountdownVerboseColored(String rawId) {
        return getNextRewardCountdownVerboseColored(rawId, null);
    }

  /** Verbose countdown; when {@code type} is set, only that reward timer is used. */
    public String getNextRewardCountdownVerboseColored(String rawId, OutpostRewardType type) {
        String id = resolveOutpostIdKey(rawId);
        Map<OutpostRewardType, Long> times = nextRewardTimes.get(id);
        if (times == null || times.isEmpty()) return "&7starting…";

        long minAt;
        if (type != null) {
            Long at = times.get(type);
            if (at == null) return "&7starting…";
            minAt = at;
        } else {
            minAt = Long.MAX_VALUE;
            for (Long t : times.values()) {
                if (t != null && t < minAt) minAt = t;
            }
            if (minAt == Long.MAX_VALUE) return "&7starting…";
        }

        long diff = minAt - System.currentTimeMillis();
        if (diff <= 0) return "&f0 &7seconds";
        long sec = diff / 1000;
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        long s = sec % 60;
        if (h > 0) {
            String hm = "&f" + h + " &7hour" + (h == 1 ? "" : "s");
            if (m > 0) hm += " &f" + m + " &7minute" + (m == 1 ? "" : "s");
            return hm + " &7and &f" + s + " &7second" + (s == 1 ? "" : "s");
        }
        if (m > 0) {
            return "&f" + m + " &7minute" + (m == 1 ? "" : "s") + " and &f" + s + " &7second" + (s == 1 ? "" : "s");
        }
        return "&f" + s + " &7second" + (s == 1 ? "" : "s");
    }

    /**
     * Next clan-points drip amount already rolled for this cycle (holo line: "12 Team Points in …").
     * Example return: {@code &f12} — no leading plus. When no clan holds the site yet (no payout timer),
     * returns the configured min–max range instead of a fake roll.
     */
    public String getClanPointsDripNextAmountColored(String rawId) {
        String id = resolveOutpostIdKey(rawId);
        Outpost op = getOutpost(id);
        if (op == null) return "&7?";
        if (isPopulationClosed(op)) return "&7—";
        RewardConfig cfg = op.getReward(OutpostRewardType.CLAN_POINTS_DRIP);
        if (cfg == null) return "&7—";
        Map<OutpostRewardType, Long> times = nextRewardTimes.get(id);
        if (times == null || times.isEmpty()) {
            double minAmt = cfg.getDouble("amount-min", -1.0);
            double maxAmt = cfg.getDouble("amount-max", -1.0);
            if (minAmt >= 0.0 && maxAmt >= minAmt) {
                int lo = (int) Math.floor(minAmt);
                int hi = (int) Math.ceil(maxAmt);
                return "&7" + lo + "–" + hi;
            }
            return "&7—";
        }
        primeClanPointsDripPreviewIfNeeded(id, cfg);
        double v = nextClanPointsDripPreview.getOrDefault(id, rollClanPointsDripAmount(cfg));
        if (Math.abs(v - Math.rint(v)) < 0.001) return "&f" + (int) Math.rint(v);
        return "&f" + v;
    }

    /** Legacy PAPI id {@code outpost_points_range_*}; now returns the next rolled value, not the config range. */
    public String getClanPointsDripRangeColored(String rawId) {
        return getClanPointsDripNextAmountColored(rawId);
    }

    /** Legacy one-liner — same wording as {@link #getHoloClanPointsLine(String)}. */
    public String getClanPointsDripHologramLine(String rawId) {
        return getHoloClanPointsLine(rawId);
    }

    /**
     * Generic non-reward holo line for buff-only outposts (e.g. Fountain).
     */
    public String getBuffControlHologramLine(String rawId) {
        String id = resolveOutpostIdKey(rawId);
        Outpost op = getOutpost(id);
        if (op == null) return "&7—";
        Clan owner = getOutpostOwner(id);
        if (owner == null) return "&7Capture to activate team buffs";
        return "&f" + owner.getName() + " &7has active team buffs";
    }

    private String normalizeOutpostLookupInput(String raw) {
        if (raw == null) return "";
        return raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
