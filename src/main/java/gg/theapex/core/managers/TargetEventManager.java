package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.hooks.LunarTargetHook;
import gg.theapex.core.hooks.NametagHook;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import gg.theapex.core.utils.VanillaXpUtil;
import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class TargetEventManager implements Listener {

    private final ApexCore plugin;
    private final Random random = new Random();

    // Event State
    private UUID currentTarget;
    private int currentBounty;
    private int currentClanPoints;
    private int timeRemainingSeconds;
    private BukkitTask eventTimer;
    private long lastEventEndTime = 0;
    private final long createdAtMs;

    // Configuration (IDs come from config.yml `warzone.*`; these are fallbacks)
    private static final String DEFAULT_END_WORLD = "world_the_end";
    private static final List<String> DEFAULT_WARZONE_REGIONS = Arrays.asList(
            "arena", "end_area", "silvermite_spawn",
            "portal_to_end", "end_portal", "silverfish_portal",
            "koth1", "koth1_cap",
            "koth_colosseum", "koth_end_cap", "koth_dinosaur_cap", "mesa_koth_cap",
            "end_koth_zone", "conquest_zone",
            "thearsenal", "thearsenal_cap", "theforge_cap",
            "outpostshrine_cap", "outpost_mint", "outpost_drip", "outpost_well",
            "arena_envoy",
            "hp_castle", "hp_mini_castle", "hp_big_tree", "hp_ice", "hp_grass", "hp_stones"
    );
    private static final List<String> DEFAULT_SAFE_REGIONS = Arrays.asList(
            "spawn", "safezone", "lobby", "shop", "koth", "warp"
    );
    private static final List<String> DEFAULT_REGION_CONTAINS = Arrays.asList("silvermite");

    private Set<String> warzoneRegions = new HashSet<String>();
    private Set<String> protectedRegions = new HashSet<String>();
    private List<String> warzoneContains = new ArrayList<String>();
    private String endWorldName = DEFAULT_END_WORLD;
    private static final int EVENT_DURATION_SECONDS = 300; // 5 minutes
    private static final int MIN_PLAYERS = 3; // Minimum players required
    private static final long MIN_COOLDOWN_MS = 1_800_000L; // 30 mins
    private static final long RETRY_DELAY_TICKS = 200L; // 10 seconds retry

    // Caching
    private static final long CACHE_EXPIRE_MS = 2000L;
    private final Map<UUID, Boolean> regionCache = new ConcurrentHashMap<>();
    private final Map<UUID, Long> regionCacheTime = new ConcurrentHashMap<>();
    private final DecimalFormat moneyFormat = new DecimalFormat("#,##0");

    // Snapcraft-style progression tiers
    // Tier 1 (default): $400-600
    // Tier 2:           $750-900
    // Tier 3:           $1000-1250
    // Tier 4:           $1250-1500
    private static final int TARGET_TIER_1_MIN = 400;
    private static final int TARGET_TIER_1_MAX = 600;
    private static final int TARGET_TIER_2_MIN = 750;
    private static final int TARGET_TIER_2_MAX = 900;
    private static final int TARGET_TIER_3_MIN = 1000;
    private static final int TARGET_TIER_3_MAX = 1250;
    private static final int TARGET_TIER_4_MIN = 1250;
    private static final int TARGET_TIER_4_MAX = 1500;
    private static final int DEFAULT_CLAN_POINTS = 225;

    // Consecutive streaks (in-memory; restart resets them, which is fine for a
    // ~35-minute event cadence). Lifetime targetProgress still drives bounty tiers.
    private final Map<UUID, Integer> surviveStreaks = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> hunterStreaks = new ConcurrentHashMap<>();
    private UUID lastBountyWinner;

    public TargetEventManager(ApexCore plugin) {
        this.plugin = plugin;
        this.createdAtMs = System.currentTimeMillis();
        reloadWarzone();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        startScheduler();
    }

    /**
     * Reloads {@code warzone.regions} / {@code warzone.safe-regions} from config.
     * Shared by Target and Bloodbath.
     */
    public void reloadWarzone() {
        warzoneRegions = loadIdSet("warzone.regions", DEFAULT_WARZONE_REGIONS);
        protectedRegions = loadIdSet("warzone.safe-regions", DEFAULT_SAFE_REGIONS);
        warzoneContains = loadContains("warzone.region-contains", DEFAULT_REGION_CONTAINS);
        String world = plugin.getConfig().getString("warzone.end-world", DEFAULT_END_WORLD);
        endWorldName = world == null || world.trim().isEmpty() ? DEFAULT_END_WORLD : world.trim();
        regionCache.clear();
        regionCacheTime.clear();
    }

    private Set<String> loadIdSet(String path, List<String> fallback) {
        List<String> raw = plugin.getConfig().isSet(path)
                ? plugin.getConfig().getStringList(path)
                : fallback;
        Set<String> out = new HashSet<String>();
        if (raw != null) {
            for (String s : raw) {
                if (s == null) continue;
                String id = s.trim().toLowerCase(Locale.ROOT);
                if (!id.isEmpty()) out.add(id);
            }
        }
        return out;
    }

    private List<String> loadContains(String path, List<String> fallback) {
        List<String> raw = plugin.getConfig().isSet(path)
                ? plugin.getConfig().getStringList(path)
                : fallback;
        List<String> out = new ArrayList<String>();
        if (raw != null) {
            for (String s : raw) {
                if (s == null) continue;
                String needle = s.trim().toLowerCase(Locale.ROOT);
                if (!needle.isEmpty()) out.add(needle);
            }
        }
        return out;
    }

    private void startScheduler() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled()) {
                    cancel();
                    return;
                }
                if (isActive()) return;

                if (plugin.isBloodbathTurn()) return;

                // Strict Cooldown Check
                if (System.currentTimeMillis() - lastEventEndTime < MIN_COOLDOWN_MS) return;

                attemptStart(false);
            }
        }.runTaskTimer(plugin, 1200L, 1200L); // Check every 60s
    }

    /**
     * Attempts to start the event.
     * @param force If true, ignores cooldowns.
     * @return true if a Target was marked
     */
    private boolean attemptStart(boolean force) {
        if (isActive()) return false;

        if (!force && System.currentTimeMillis() - lastEventEndTime < MIN_COOLDOWN_MS) {
            return false;
        }

        // Strict alternation with Bloodbath — never both at once, take turns.
        if (!force && plugin.getBloodbathManager() != null
                && !plugin.getBloodbathManager().mayTargetStart()) {
            return false;
        }

        if (!force && !OnlinePopulation.allow(plugin, "TARGET")) return false;

        List<Player> eligible = getCachedWarzonePlayers();
        if (eligible.size() >= MIN_PLAYERS) {
            startEvent(eligible);
            return true;
        }
        return false;
    }

    public boolean isActive() {
        return currentTarget != null;
    }

    /**
     * Seconds until Target may start. {@code 0} if live or cooldown/boot grace is over.
     * Boot grace counts down from enable so TAB is not LIVE immediately, then 0 (Soon)
     * until a real start — never a fake 60s that never moves.
     */
    public long getSecondsUntilCanStart() {
        if (isActive()) return 0L;
        if (lastEventEndTime > 0L) {
            long remaining = MIN_COOLDOWN_MS - (System.currentTimeMillis() - lastEventEndTime);
            return remaining <= 0L ? 0L : remaining / 1000L;
        }
        long graceLeft = 60_000L - (System.currentTimeMillis() - createdAtMs);
        return graceLeft <= 0L ? 0L : graceLeft / 1000L;
    }

    public UUID getCurrentTarget() {
        return currentTarget;
    }

    public boolean isTarget(Player p) {
        return p != null && isActive() && p.getUniqueId().equals(currentTarget);
    }

    public int getCurrentBounty() {
        return currentBounty;
    }

    public int getTimeRemainingSeconds() {
        return timeRemainingSeconds;
    }

    // Manual start command (bypasses cooldown / population; still needs 3 in warzone)
    public boolean forceStart() {
        return attemptStart(true);
    }

    // Manual stop
    public void stopEvent() {
        stopEventInternal(true, false);
    }

    private void startEvent(List<Player> eligiblePlayers) {
        if (isActive() || eligiblePlayers.isEmpty()) return;

        Player target = eligiblePlayers.get(random.nextInt(eligiblePlayers.size()));
        currentTarget = target.getUniqueId();
        int tier = getTargetTier(target.getUniqueId());
        currentBounty = WeekendRewardBoost.scaleInt(plugin, WeekendRewardBoost.EVENT_CFG, rollBountyForTier(tier));
        // Flat team points, paid on survive AND claim — the action bar shows the real number.
        currentClanPoints = getRewardClanPoints();
        timeRemainingSeconds = EVENT_DURATION_SECONDS;

        broadcastStartMessage(target, currentBounty);
        target.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "SURVIVE! "
                + ChatColor.YELLOW + "Stay in warzone for 5 minutes.");
        applyTargetVisuals(target);

        startEventTimer();
    }

    private void startEventTimer() {
        if (eventTimer != null) eventTimer.cancel();

        eventTimer = new BukkitRunnable() {
            int tickCounter = 0;

            @Override
            public void run() {
                if (!isActive()) {
                    cancel();
                    return;
                }

                Player target = Bukkit.getPlayer(currentTarget);

                // 1. Fail-Fast Checks
                if (target == null || !target.isOnline()) {
                    handleDisconnect();
                    cancel();
                    return;
                }

                // 2. Heavy Logic (Every 20 ticks = 1 second)
                if (tickCounter % 20 == 0) {
                    if (!isInWarzone(target)) {
                        cancelEventDueToSafezone(target);
                        cancel();
                        return;
                    }

                    timeRemainingSeconds--;
                    if (timeRemainingSeconds <= 0) {
                        handleSurvivalWin();
                        cancel();
                        return;
                    }

                    if (timeRemainingSeconds == 60) {
                        target.sendMessage(ChatColor.RED + "60 SECONDS LEFT!");
                        target.playSound(target.getLocation(), Sound.NOTE_PLING, 1f, 2f);
                        ApexTheme.announceTargetOneMinute();
                    }
                }

                // 3. Visuals (Every Tick)
                updateActionBars(target);
                tickCounter++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void updateActionBars(Player target) {
        String timeColored = formatTargetTimeColored(timeRemainingSeconds);
        String bountyStr = moneyFormat.format(currentBounty);
        String markedBar = ApexTheme.barTargetMarked(timeColored, bountyStr, currentClanPoints);

        Location targetLoc = target.getLocation();
        String targetWorld = targetLoc.getWorld().getName();
        UUID targetUUID = target.getUniqueId();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getUniqueId().equals(targetUUID)) {
                TitleUtils.sendActionBar(p, markedBar);
                continue;
            }

            // Distance calculation (safe)
            if (p.getWorld().getName().equals(targetWorld)) {
                try {
                    int dist = (int) p.getLocation().distance(targetLoc);
                    p.setCompassTarget(targetLoc);
                    TitleUtils.sendActionBar(p, ApexTheme.barTargetTrack(target.getName(), dist, timeColored, bountyStr));
                } catch (Exception e) {
                    TitleUtils.sendActionBar(p, ApexTheme.barTargetRemote(target.getName(), timeColored, bountyStr));
                }
            } else {
                TitleUtils.sendActionBar(p, ApexTheme.barTargetRemote(target.getName(), timeColored, bountyStr));
            }
        }
    }

    /** Timer segment for action bars — turns red in the final minute. */
    private String formatTargetTimeColored(int seconds) {
        String time = formatMMSS(seconds);
        if (seconds <= 60) {
            return ChatUtil.color("&c&l" + time);
        }
        return ChatUtil.color("&f" + time);
    }

    // ==================== WORLDGUARD CHECK ====================

    /** Shared with BloodbathManager — both events use the same warzone rules. */
    public boolean isInWarzone(Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        if (regionCache.containsKey(uuid) && (now - regionCacheTime.getOrDefault(uuid, 0L) < CACHE_EXPIRE_MS)) {
            return regionCache.get(uuid);
        }

        boolean result = computeIsInWarzone(player.getLocation());
        regionCache.put(uuid, result);
        regionCacheTime.put(uuid, now);
        return result;
    }

    private boolean computeIsInWarzone(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;

        try {
            RegionManager rm = WGBukkit.getRegionManager(loc.getWorld());
            if (rm == null) return true; // Fallback: assume warzone if WG missing

            ApplicableRegionSet set = rm.getApplicableRegions(loc);
            boolean isSafe = false;
            boolean isWarzone = false;
            boolean endWorld = endWorldName.equalsIgnoreCase(loc.getWorld().getName());

            for (ProtectedRegion r : set) {
                String id = r.getId().toLowerCase(Locale.ROOT);
                if (protectedRegions.contains(id)) {
                    isSafe = true;
                    break;
                }
                if (isWarzoneRegion(id)) isWarzone = true;
            }

            if (endWorld && !isSafe) return true;
            return !isSafe && isWarzone;
        } catch (Exception e) {
            return true; // Fallback
        }
    }

    private boolean isWarzoneRegion(String id) {
        if (warzoneRegions.contains(id)) return true;
        for (int i = 0; i < warzoneContains.size(); i++) {
            if (id.contains(warzoneContains.get(i))) return true;
        }
        return false;
    }

    private List<Player> getCachedWarzonePlayers() {
        List<Player> eligible = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isInWarzone(p)) eligible.add(p);
        }
        return eligible;
    }

    // ==================== EVENT HANDLERS ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!isActive()) return;

        // Optimize: Ignore same-block moves
        if (e.getFrom().getBlockX() == e.getTo().getBlockX() &&
                e.getFrom().getBlockZ() == e.getTo().getBlockZ() &&
                e.getFrom().getBlockY() == e.getTo().getBlockY()) {
            return;
        }

        Player p = e.getPlayer();
        if (isTarget(p)) {
            // Force cache update for target (real-time accuracy)
            refreshWarzoneCache(p, e.getTo());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!isActive()) return;
        if (isTarget(e.getPlayer())) {
            refreshWarzoneCache(e.getPlayer(), e.getTo());
        }
    }

    private void refreshWarzoneCache(Player player, Location loc) {
        boolean inWarzone = computeIsInWarzone(loc);
        regionCache.put(player.getUniqueId(), inWarzone);
        regionCacheTime.put(player.getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (!isActive()) return;
        if (isTarget(event.getPlayer())) {
            handleDisconnect();
        }
    }

    // ==================== EVENT ENDING LOGIC ====================

    private void handleSurvivalWin() {
        if (!isActive()) return;

        Player target = Bukkit.getPlayer(currentTarget);
        if (target != null && target.isOnline()) {
            plugin.getEconomyManager().deposit(target, currentBounty);
            PlayerData pd = plugin.getPlayerDataManager().getData(target);
            if (pd != null) pd.addTargetSurvival();
            plugin.getPlayerDataManager().addTargetProgress(target.getUniqueId(), 1);
            plugin.getPlayerDataManager().saveData(target.getUniqueId());

            // Dying as the Target also breaks a hunter run — surviving keeps yours alive.
            int streak = surviveStreaks.merge(target.getUniqueId(), 1, Integer::sum);

            ApexTheme.announceTargetSurvived(target.getName(), "$" + moneyFormat.format(currentBounty));
            if (streak >= 2) {
                ApexTheme.broadcastTarget("&e" + streak + " in a row");
            }
            payTeamWin(target, "survived as the Target", streak);

            TitleUtils.sendTitle(target, ChatColor.GREEN + "SURVIVED!",
                    ChatColor.YELLOW + "You kept the bounty.", 10, 60, 10);
            target.playSound(target.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            VanillaXpUtil.giveBottles(plugin, target, "target-event-win");
            WeekendRewardBoost.notifyEventBoostIfActive(target, plugin);
        }

        stopEventInternal(true, false); // Normal end
        plugin.markTargetEventFinished();
    }

    public void handleTargetDeath(Player victim, Player killer) {
        if (victim == null || !isActive() || !victim.getUniqueId().equals(currentTarget)) return;

        // Dying as the Target breaks both of the victim's runs.
        surviveStreaks.remove(victim.getUniqueId());
        hunterStreaks.remove(victim.getUniqueId());

        if (killer != null && killer.isOnline()) {
            if (isFarmedClaim(killer, victim)) {
                ApexTheme.broadcastTarget("&c" + victim.getName()
                        + " &7was taken out by their own side — &cno bounty paid&7.");
                stopEventInternal(true, false);
                return;
            }

            plugin.getEconomyManager().deposit(killer, currentBounty);
            PlayerData kd = plugin.getPlayerDataManager().getData(killer);
            if (kd != null) kd.addTargetKill();
            plugin.getPlayerDataManager().addTargetProgress(killer.getUniqueId(), 1);
            plugin.getPlayerDataManager().saveData(killer.getUniqueId());

            // Hunter streak: broken as soon as somebody else claims a bounty.
            if (lastBountyWinner != null && !lastBountyWinner.equals(killer.getUniqueId())) {
                hunterStreaks.remove(lastBountyWinner);
            }
            int streak = hunterStreaks.merge(killer.getUniqueId(), 1, Integer::sum);
            lastBountyWinner = killer.getUniqueId();

            ApexTheme.announceTargetClaimed(victim.getName(), killer.getName(),
                    "$" + moneyFormat.format(currentBounty));
            if (streak >= 2) {
                ApexTheme.broadcastTarget("&ehunter streak " + streak);
            }
            payTeamWin(killer, "claimed the Target bounty", streak);

            killer.sendMessage(ChatColor.GREEN + "You claimed the $" + moneyFormat.format(currentBounty) + " bounty!");
            killer.playSound(killer.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
            VanillaXpUtil.giveBottles(plugin, killer, "target-event-win");
            WeekendRewardBoost.notifyEventBoostIfActive(killer, plugin);
        } else {
            ApexTheme.broadcastTarget("&eThe Target died to natural causes.");
        }

        stopEventInternal(true, false); // Normal end
        plugin.markTargetEventFinished();
    }

    /**
     * Pays the team side of a Target win — same on survive and claim:
     * flat team points + target-win tokens, plus the streak bonus at x2/x3/x4+.
     * Cancelled events never reach this.
     */
    private void payTeamWin(Player winner, String detail, int streak) {
        Clan clan = plugin.getClanManager().getClanByPlayer(winner);
        if (clan == null) return;

        int points = currentClanPoints > 0 ? currentClanPoints : getRewardClanPoints();
        int bonusPoints = streakBonusPoints(streak);
        if (points + bonusPoints > 0) {
            plugin.getClanManager().modifyCompetitivePoints(clan, points + bonusPoints, true,
                    "target-event", winner.getName(),
                    detail + (streak >= 2 ? " (streak " + streak + ")" : ""));
        }
        if (plugin.getTeamTokenManager() != null) {
            plugin.getTeamTokenManager().awardFromConfig(clan, "target-win", winner.getName(), detail);
            int bonusTokens = streakBonusTokens(streak);
            if (bonusTokens > 0) {
                plugin.getTeamTokenManager().award(clan, bonusTokens, "target-streak",
                        winner.getName(), "streak " + streak);
            }
        }
        if (bonusPoints > 0) {
            ApexTheme.broadcastTarget("&e" + winner.getName() + "&7's streak pays &6+" + bonusPoints
                    + " Team Points &7and &b+" + streakBonusTokens(streak) + " Tokens &7extra!");
        }
    }

    /** Extra team points on top of the base payout, keyed by consecutive wins. */
    private int streakBonusPoints(int streak) {
        if (streak >= 4) return 225;
        if (streak == 3) return 150;
        if (streak == 2) return 75;
        return 0;
    }

    /** Extra team tokens on top of the base payout, keyed by consecutive wins. */
    private int streakBonusTokens(int streak) {
        if (streak >= 4) return 45;
        if (streak == 3) return 30;
        if (streak == 2) return 15;
        return 0;
    }

    /**
     * Read-only farm check (never touches KillFarmGuard state): same team or same
     * IP as the Target means the claim pays nothing and breaks no records.
     */
    private boolean isFarmedClaim(Player killer, Player victim) {
        try {
            Clan kc = plugin.getClanManager().getClanByPlayer(killer);
            Clan vc = plugin.getClanManager().getClanByPlayer(victim);
            if (kc != null && kc.equals(vc)) return true;
        } catch (Exception ignored) {
        }
        try {
            if (killer.getAddress() != null && victim.getAddress() != null
                    && killer.getAddress().getAddress() != null && victim.getAddress().getAddress() != null
                    && killer.getAddress().getAddress().getHostAddress()
                            .equals(victim.getAddress().getAddress().getHostAddress())) {
                return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private void handleDisconnect() {
        // Dodging by logging out costs both runs.
        if (currentTarget != null) {
            surviveStreaks.remove(currentTarget);
            hunterStreaks.remove(currentTarget);
        }
        ApexTheme.broadcastTarget("&cThe Target disconnected! Event cancelled.");
        stopEventInternal(false, true); // Abnormal, retry
    }

    private void cancelEventDueToSafezone(Player target) {
        ApexTheme.broadcastTarget("&c" + target.getName() + " entered a safezone! Event cancelled.");
        stopEventInternal(true, true); // Abnormal, retry
    }

    /**
     * @param clearBars Whether to clear actionbars
     * @param retryShortly If true, retries in 10s. If false, enforces 30min cooldown.
     */
    private void stopEventInternal(boolean clearBars, boolean retryShortly) {
        if (eventTimer != null) {
            eventTimer.cancel();
            eventTimer = null;
        }

        if (currentTarget != null) {
            Player p = Bukkit.getPlayer(currentTarget);
            LunarTargetHook.clear(currentTarget);
            resetTargetTab(p);
        }

        if (clearBars) {
            for (Player p : Bukkit.getOnlinePlayers()) TitleUtils.sendActionBar(p, "");
        }

        currentTarget = null;
        currentBounty = 0;
        currentClanPoints = 0;
        timeRemainingSeconds = 0;
        regionCache.clear();
        regionCacheTime.clear();

        if (retryShortly) {
            scheduleRetry();
        } else {
            lastEventEndTime = System.currentTimeMillis(); // Start 30min cooldown
            if (plugin.getBloodbathManager() != null) {
                plugin.getBloodbathManager().notifyTargetEnded(); // Bloodbath's turn next
            }
        }
    }

    private void scheduleRetry() {
        new BukkitRunnable() {
            @Override
            public void run() {
                attemptStart(true); // Force = bypass cooldown
            }
        }.runTaskLater(plugin, RETRY_DELAY_TICKS);
    }

    private int getRewardClanPoints() {
        int base = (int) plugin.getConfig().getDouble("clan-points.target-event-win", DEFAULT_CLAN_POINTS);
        return WeekendRewardBoost.scaleInt(plugin, WeekendRewardBoost.EVENT_CFG, base);
    }

    private void awardTargetWinRewards(Player winner, boolean survived) {
        if (winner == null || !winner.isOnline()) return;
        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(winner) : null;
        int clanPoints = getRewardClanPoints();
        if (clan != null && clanPoints > 0) {
            plugin.getClanManager().modifyCompetitivePoints(clan, clanPoints, true,
                    "target-event-win", winner.getName(),
                    survived ? "target survive" : "target bounty claim");
        }
        if (clan != null && plugin.getTeamTokenManager() != null) {
            plugin.getTeamTokenManager().awardFromConfig(clan, "target-win", winner.getName(),
                    survived ? "Target survive" : "Target bounty claim");
        }
    }

    // ==================== VISUALS ====================

    private void broadcastStartMessage(Player target, double amount) {
        int minutes = EVENT_DURATION_SECONDS / 60;
        String duration = minutes + (minutes == 1 ? " minute" : " minutes");
        int tp = getRewardClanPoints();
        int tokens = plugin.getTeamTokenManager() != null
                ? plugin.getTeamTokenManager().getConfiguredTokens("target-win") : 0;
        String reward = "$" + moneyFormat.format(amount);
        if (tokens > 0) {
            reward = reward + " &7+ &b" + tokens + " Tokens";
        }

        ApexTheme.announceTargetStart(target.getName(), duration, reward, tp);

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 0.8f, 1.2f);
            p.playSound(p.getLocation(), Sound.ANVIL_LAND, 0.5f, 1.5f);
        }
    }

    // ==================== UTILS ====================

    private String formatMMSS(int seconds) {
        if (seconds < 0) seconds = 0;
        int m = seconds / 60;
        int s = seconds % 60;
        return (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s;
    }

    private void resetTargetTab(Player target) {
        if (target == null) return;

        try {
            TabPlayer tabPlayer = TabAPI.getInstance().getPlayer(target.getUniqueId());
            if (tabPlayer != null) {
                if (TabAPI.getInstance().getNameTagManager() != null)
                    TabAPI.getInstance().getNameTagManager().setPrefix(tabPlayer, null);
                if (TabAPI.getInstance().getTabListFormatManager() != null) {
                    TabAPI.getInstance().getTabListFormatManager().setPrefix(tabPlayer, null);
                    TabAPI.getInstance().getTabListFormatManager().setSuffix(tabPlayer, null);
                }
            }
        } catch (Throwable ignored) {}

        LunarTargetHook.clear(target);
        Clan clan = plugin.getClanManager().getClanByPlayer(target);
        NametagHook.update(target, clan);
    }

    private void applyTargetVisuals(Player target) {
        try {
            TabPlayer tabPlayer = TabAPI.getInstance().getPlayer(target.getUniqueId());
            if (tabPlayer != null) {
                String prefix = ChatColor.translateAlternateColorCodes('&', "&4&lTARGET &7");
                if (TabAPI.getInstance().getNameTagManager() != null)
                    TabAPI.getInstance().getNameTagManager().setPrefix(tabPlayer, prefix);
                if (TabAPI.getInstance().getTabListFormatManager() != null) {
                    TabAPI.getInstance().getTabListFormatManager().setPrefix(tabPlayer, prefix);
                    TabAPI.getInstance().getTabListFormatManager().setSuffix(tabPlayer, "");
                }
            }
        } catch (Throwable ignored) {}

        // Lunar: red glow + [TARGET] nametag line (Apollo). Non-Lunar keep TAB prefix.
        LunarTargetHook.apply(target);
        // Clear glow from every other player so only the Target glows.
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.getUniqueId().equals(target.getUniqueId())) continue;
            LunarTargetHook.clear(other);
        }
        NametagHook.update(target, plugin.getClanManager().getClanByPlayer(target));
        TitleUtils.sendTitle(target, ChatColor.RED + "YOU ARE THE TARGET",
                ChatColor.YELLOW + "Survive for rewards!", 10, 70, 20);
    }

    public String getCurrentTargetName() {
        if (currentTarget == null) return ChatColor.translateAlternateColorCodes('&', "&7Searching...");
        Player p = Bukkit.getPlayer(currentTarget);
        return (p != null) ? p.getName() : ChatColor.RED + "Offline";
    }

    private int getTargetTier(UUID uuid) {
        int progress = plugin.getPlayerDataManager().getTargetProgress(uuid);
        if (progress >= 20) return 4;
        if (progress >= 12) return 3;
        if (progress >= 5) return 2;
        return 1;
    }

    private int rollBountyForTier(int tier) {
        switch (tier) {
            case 2:
                return randomRange(TARGET_TIER_2_MIN, TARGET_TIER_2_MAX);
            case 3:
                return randomRange(TARGET_TIER_3_MIN, TARGET_TIER_3_MAX);
            case 4:
                return randomRange(TARGET_TIER_4_MIN, TARGET_TIER_4_MAX);
            default:
                return randomRange(TARGET_TIER_1_MIN, TARGET_TIER_1_MAX);
        }
    }

    private int randomRange(int min, int max) {
        if (max <= min) return min;
        return min + random.nextInt((max - min) + 1);
    }
}
