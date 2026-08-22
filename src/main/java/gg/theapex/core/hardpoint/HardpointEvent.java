package gg.theapex.core.hardpoint;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.TeamChallengeType;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.HardpointManager;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * HardpointEvent — a single active Hardpoint event instance.
 *
 * Rotates through zones from the configured pool, tracks Clan scoring,
 * handles contested state, displays bossbar + scoreboard, and rewards winners.
 */
public class HardpointEvent implements Listener {

    private static final String PREFIX = HardpointManager.PREFIX;

    // ── State ─────────────────────────────────────────────────────────────────
    private final ApexCore  plugin;
    private final HardpointManager manager;

    private boolean active = false;
    private boolean ended  = false;

    // Zone rotation
    private List<String> zoneRotation;
    private int currentZoneIndex = 0;
    private String activeZoneName = null;
    private ProtectedRegion activeRegion = null;

    // Timers
    private int eventTimeRemaining;   // seconds remaining for entire event
    private int zoneTimeRemaining;    // seconds remaining for current zone

    // Scoring — clanId → totalPoints
    private final Map<String, Integer> clanScores = new ConcurrentHashMap<String, Integer>();
    // Solo scoring — UUID → totalPoints
    private final Map<UUID, Integer> soloScores = new ConcurrentHashMap<UUID, Integer>();
    // Current zone's points earned (resets per zone rotation)
    private int currentZonePointsAwarded = 0;

    // Clan holding state
    private String controllingClanId = null;  // null = no one, or contested
    private boolean contested = false;

    private BukkitTask mainTask;
    private BukkitTask timeoutTask;

    public HardpointEvent(ApexCore plugin, HardpointManager manager) {
        this.plugin  = plugin;
        this.manager = manager;
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    public void start() {
        active = true;
        ended  = false;

        eventTimeRemaining = manager.getEventDuration();
        zoneTimeRemaining  = manager.getZoneDuration();

        // Build zone rotation (shuffle to avoid predictability)
        zoneRotation = new ArrayList<String>(manager.getZonePool());
        Collections.shuffle(zoneRotation);

        // Register events
        Bukkit.getPluginManager().registerEvents(this, plugin);

        // ── Server announcement ───────────────────────────────────────────────
        broadcastStart();

        // Activate first zone
        rotateZone();

        // ── Main tick task (every second for timers + scoring) ────────────────
        mainTask = new BukkitRunnable() {
            @Override public void run() {
                if (!active) { cancel(); return; }
                tick();
            }
        }.runTaskTimer(plugin, 20L, 20L);

        // ── Hard timeout (fallback safety) ────────────────────────────────────
        timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                if (active) forceEnd("Event duration exceeded.");
            }
        }, 20L * (manager.getEventDuration() + 30));
    }

    /**
     * Main tick — runs every second.
     */
    private void tick() {
        eventTimeRemaining--;
        zoneTimeRemaining--;

        // Check if event time is up
        if (eventTimeRemaining <= 0) {
            endEvent();
            return;
        }

        // Check if zone should rotate
        if (zoneTimeRemaining <= 0) {
            rotateZone();
            return;
        }

        // ── Zone control logic ────────────────────────────────────────────────
        if (activeRegion == null) return;

        // Detect players in zone + their clans
        Map<String, List<Player>> clansInZone = new HashMap<String, List<Player>>();
        List<Player> soloPlayersInZone = new ArrayList<Player>();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isPlayerInActiveZone(p)) {
                Clan clan = plugin.getClanManager().getClanByPlayer(p);
                if (clan != null) {
                    clansInZone.computeIfAbsent(clan.getId(), k -> new ArrayList<Player>()).add(p);
                } else {
                    soloPlayersInZone.add(p);
                }
            }
        }

        // ── Determine contested / controlling state ──────────────────────────
        if (clansInZone.isEmpty() && soloPlayersInZone.isEmpty()) {
            // Zone empty
            controllingClanId = null;
            contested = false;
        } else if (clansInZone.size() > 1 || (clansInZone.size() == 1 && !soloPlayersInZone.isEmpty())) {
            // Multiple clans, or clan + solo players → contested
            contested = true;
            controllingClanId = null;
        } else if (clansInZone.size() == 1 && soloPlayersInZone.isEmpty()) {
            // Single clan holding
            String clanId = clansInZone.keySet().iterator().next();
            contested = false;
            if (!clanId.equals(controllingClanId)) {
                // New clan captured
                controllingClanId = clanId;
                Clan clan = plugin.getClanManager().getClanById(clanId);
                if (clan != null) {
                    String zone = buildDisplayName(activeZoneName);
                    ApexTheme.announceHardpointSecured(clan.getName(), zone);
                }
            }
        } else if (clansInZone.isEmpty() && !soloPlayersInZone.isEmpty()) {
            // Only solo players → they score individually
            contested = false;
            controllingClanId = null;
        }

        // ── Award points ──────────────────────────────────────────────────────
        boolean zoneCapped = currentZonePointsAwarded >= manager.getMaxPointsPerZone();
        if (!contested && !zoneCapped) {
            int pointsThisTick = manager.getPointsPerSecond();

            if (controllingClanId != null) {
                // Clan holding
                clanScores.merge(controllingClanId, pointsThisTick, Integer::sum);
                currentZonePointsAwarded += pointsThisTick;
            } else if (!soloPlayersInZone.isEmpty()) {
                // Solo players split points evenly
                int perPlayer = Math.max(1, pointsThisTick / soloPlayersInZone.size());
                for (Player p : soloPlayersInZone) {
                    soloScores.merge(p.getUniqueId(), perPlayer, Integer::sum);
                }
                currentZonePointsAwarded += pointsThisTick;
            }
        }

        sendZoneActionBars(clansInZone, soloPlayersInZone, zoneCapped);
    }

    /** Per-second status/info action bar for everyone standing in the active zone. */
    private void sendZoneActionBars(Map<String, List<Player>> clansInZone,
                                    List<Player> soloPlayersInZone, boolean zoneCapped) {
        String zone = buildDisplayName(activeZoneName);
        String status;
        if (contested) {
            status = "&cContested";
        } else if (zoneCapped) {
            status = "&7Zone capped";
        } else if (controllingClanId != null) {
            Clan holding = plugin.getClanManager().getClanById(controllingClanId);
            status = "&a" + (holding != null ? holding.getName() : "Unknown") + " holding";
        } else if (!soloPlayersInZone.isEmpty()) {
            status = "&aScoring solo";
        } else {
            status = "&7Open";
        }

        String bar = cc("&6&lHARDPOINT &8| &f" + zone + " &8| " + status
                + " &8| &7Rotates &e" + formatTime(zoneTimeRemaining));
        for (List<Player> members : clansInZone.values()) {
            for (Player p : members) {
                TitleUtils.sendActionBar(p, bar);
            }
        }
        for (Player p : soloPlayersInZone) {
            TitleUtils.sendActionBar(p, bar);
        }
    }

    // ── Zone rotation ─────────────────────────────────────────────────────────

    private void rotateZone() {
        if (zoneRotation.isEmpty()) {
            forceEnd("No zones available.");
            return;
        }

        currentZoneIndex = (currentZoneIndex + 1) % zoneRotation.size();
        activeZoneName = zoneRotation.get(currentZoneIndex);
        currentZonePointsAwarded = 0;
        zoneTimeRemaining = manager.getZoneDuration();

        // Load WorldGuard region
        World world = Bukkit.getWorld("world"); // Change if needed
        if (world == null) {
            forceEnd("World not found.");
            return;
        }
        RegionManager rm = WGBukkit.getPlugin().getRegionManager(world);
        if (rm == null) {
            forceEnd("WorldGuard RegionManager not found.");
            return;
        }
        activeRegion = rm.getRegion(activeZoneName);
        if (activeRegion == null) {
            plugin.getLogger().warning("[Hardpoint] Region '" + activeZoneName + "' not found! Skipping.");
            rotateZone(); // Skip to next
            return;
        }

        // Reset control state
        controllingClanId = null;
        contested = false;

        String displayName = buildDisplayName(activeZoneName);
        ApexTheme.announceHardpointZoneActive(
                displayName,
                "&7Rotates in &e" + formatTime(zoneTimeRemaining));
        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p, cc("&6&lHARDPOINT"), cc("&7Zone &8| &f" + displayName), 10, 45, 15);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.4f);
        }
    }

    // ── End conditions ────────────────────────────────────────────────────────

    private void endEvent() {
        if (ended) return;
        ended = true;
        active = false;
        cleanup();
        announceWinners();
        manager.onEventEnd();
    }

    public void forceEnd(String reason) {
        if (ended) return;
        ended = true;
        active = false;
        cleanup();
        ApexTheme.announceHardpointForceEnd(reason);
        manager.onEventEnd();
    }

    private void cleanup() {
        if (mainTask    != null) { mainTask.cancel(); mainTask = null; }
        if (timeoutTask != null) { timeoutTask.cancel(); timeoutTask = null; }

        // Clear action bars
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) TitleUtils.sendActionBar(p, "");
            }
        }, 5L);

        HandlerList.unregisterAll(this);
    }

    // ── Rewards ───────────────────────────────────────────────────────────────

    private void announceWinners() {
        List<Map.Entry<String, Integer>> sortedClans = new ArrayList<Map.Entry<String, Integer>>(clanScores.entrySet());
        Collections.sort(sortedClans, new Comparator<Map.Entry<String, Integer>>() {
            @Override public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return Integer.compare(b.getValue(), a.getValue());
            }
        });

        List<String> resultLines = new ArrayList<String>();
        StringBuilder rewardsHover = new StringBuilder("&6&lHardpoint Rewards");

        if (sortedClans.isEmpty()) {
            resultLines.add("&7No points scored");
        } else {
            int rank = 1;
            for (Map.Entry<String, Integer> entry : sortedClans) {
                if (rank > 3) break;
                Clan clan = plugin.getClanManager().getClanById(entry.getKey());
                String clanName = clan != null ? clan.getName() : entry.getKey();
                String tier = manager.tierKeyForRank(rank);
                String medal = manager.formatPlacementTag(rank);
                if (rank == 1) {
                    resultLines.add(medal + " &f" + clanName + " &7has won with &e" + entry.getValue() + " &7pts!");
                } else {
                    resultLines.add(medal + " &f" + clanName + " &8» &e" + entry.getValue() + " pts");
                }
                if (tier != null) {
                    rewardsHover.append("\n").append(medal).append(" &8» &f")
                            .append(manager.formatTierRewardSummary(tier));
                }

                if (clan != null && tier != null) {
                    rewardClan(clan, tier);
                    if (rank == 1 && plugin.getTeamChallengeManager() != null) {
                        plugin.getTeamChallengeManager().onEventProgress(clan, TeamChallengeType.HARDPOINT_WINS);
                    }
                    if (plugin.getCompetitiveQuestManager() != null) {
                        for (UUID uid : clan.getMembers().keySet()) {
                            Player member = Bukkit.getPlayer(uid);
                            if (member == null || !member.isOnline()) continue;
                            if (rank == 1) {
                                plugin.getCompetitiveQuestManager().addProgress(member, gg.theapex.core.quests.QuestType.WIN_HARDPOINT, 1);
                            }
                            if (rank <= 3) {
                                plugin.getCompetitiveQuestManager().addProgress(member, gg.theapex.core.quests.QuestType.PLACE_TOP_3, 1);
                            }
                        }
                    }
                }
                rank++;
            }
        }

        if (!soloScores.isEmpty()) {
            Map.Entry<UUID, Integer> mvp = null;
            for (Map.Entry<UUID, Integer> e : soloScores.entrySet()) {
                if (mvp == null || e.getValue() > mvp.getValue()) {
                    mvp = e;
                }
            }
            if (mvp != null) {
                Player mvpPlayer = Bukkit.getPlayer(mvp.getKey());
                String mvpName = mvpPlayer != null ? mvpPlayer.getName() : Bukkit.getOfflinePlayer(mvp.getKey()).getName();
                if (mvpName == null) mvpName = "Unknown";
                resultLines.add("&eMVP &8» &f" + mvpName + " &8| &e" + mvp.getValue() + " pts");
                rewardsHover.append("\n&eMVP &8» &f").append(manager.formatTierRewardSummary("mvp"));
                if (mvpPlayer != null && mvpPlayer.isOnline()) {
                    giveReward(mvpPlayer, "mvp");
                    TitleUtils.sendTitle(mvpPlayer, cc("&e&lMVP"), cc("&f" + mvp.getValue() + " pts"), 10, 70, 15);
                }
            }
        }

        String hover = rewardsHover.length() > "&6&lHardpoint Rewards".length()
                ? rewardsHover.toString()
                : null;
        ApexTheme.announceHardpointResults(hover, resultLines.toArray(new String[0]));

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        }
    }

    private double rewardClan(Clan clan, String tier) {
        int clanPointsCfg = manager.getRewardClanPoints(tier);
        double clanPointsAwarded = 0;
        if (clanPointsCfg > 0 && plugin.getClanManager() != null) {
            clanPointsAwarded = plugin.getClanManager().modifyCompetitivePoints(clan, clanPointsCfg, true,
                    "hardpoint-" + tier.toLowerCase(), "system", "Hardpoint " + tier);
        }

        awardHardpointTeamTokens(clan, tier);

        for (UUID uid : clan.getMembers().keySet()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline()) {
                giveReward(p, tier, clanPointsAwarded);
            }
        }
        return clanPointsAwarded;
    }

    /**
     * Team Tokens for Hardpoint placement. Config lives under
     * {@code team-tokens.rewards.hardpoint-*} — not {@code hardpoint.rewards.*.tokens}
     * (those are MobCoins).
     */
    private void awardHardpointTeamTokens(Clan clan, String tier) {
        if (clan == null || tier == null || plugin.getTeamTokenManager() == null) return;

        String rewardKey;
        if ("first".equalsIgnoreCase(tier)) {
            rewardKey = "hardpoint-first";
        } else if ("second".equalsIgnoreCase(tier)) {
            rewardKey = "hardpoint-second";
        } else if ("third".equalsIgnoreCase(tier)) {
            rewardKey = "hardpoint-third";
        } else {
            return; // mvp / participant — no team-token payout
        }

        plugin.getTeamTokenManager().awardFromConfig(clan, rewardKey, "system", "Hardpoint " + tier);
    }

    private void giveReward(Player player, String tier) {
        giveReward(player, tier, 0);
    }

    private void giveReward(Player player, String tier, double clanPointsAwarded) {
        double money = manager.getRewardMoney(tier);
        if (money > 0) {
            plugin.getEconomyManager().deposit(player, money);
        }

        String key   = manager.getRewardKey(tier);
        int keyCount = manager.getRewardKeyCount(tier);
        if (key != null && !key.isEmpty() && keyCount > 0) {
            plugin.getCrateManager().giveKey(player, key, keyCount);
        }

        int tokens = manager.getRewardTokens(tier);
        int mobCoinsEarned = 0;
        if (tokens > 0 && plugin.getMobCoinManager() != null) {
            int before = plugin.getPlayerDataManager().getMobCoins(player.getUniqueId());
            plugin.getMobCoinManager().addMobCoins(player, tokens);
            mobCoinsEarned = Math.max(0, plugin.getPlayerDataManager().getMobCoins(player.getUniqueId()) - before);
        }

        String tierLabel = tier.equals("first") ? "&6&l1st Place"
                : tier.equals("second") ? "&e&l2nd Place"
                : tier.equals("third") ? "&f&l3rd Place"
                : tier.equals("mvp") ? "&e&lSolo MVP"
                : "&7Participant";

        player.sendMessage(cc(PREFIX + "&aReward &8» " + tierLabel));
        if (money > 0) {
            player.sendMessage(cc("  &7Balance &8» &a+$" + String.format("%,.0f", money)));
        }
        if (key != null && !key.isEmpty() && keyCount > 0) {
            String keyLabel = key.substring(0, 1).toUpperCase() + key.substring(1).toLowerCase();
            player.sendMessage(cc("  &7Keys &8» &e+" + keyCount + "x " + keyLabel));
        }
        if (mobCoinsEarned > 0) {
            player.sendMessage(cc("  &7MobCoins &8» &6+" + mobCoinsEarned));
        }
        if (clanPointsAwarded > 0) {
            player.sendMessage(cc("  &7Team Points &8» &6+"
                    + (int) Math.round(clanPointsAwarded)));
        }
        String bottleKey = hardpointBottleKey(tier);
        if (bottleKey != null) {
            VanillaXpUtil.awardFromConfig(plugin, player, "vanilla-xp." + bottleKey);
            VanillaXpUtil.giveBottles(plugin, player, bottleKey);
        }
        WeekendRewardBoost.notifyEventBoostIfActive(player, plugin);
    }

    private String hardpointBottleKey(String tier) {
        if (tier == null) return null;
        if ("first".equals(tier) || "mvp".equals(tier)) return "hardpoint-first";
        if ("second".equals(tier)) return "hardpoint-second";
        if ("third".equals(tier)) return "hardpoint-third";
        if ("participant".equals(tier)) return "hardpoint-participant";
        return null;
    }

    // ── Player detection ──────────────────────────────────────────────────────

    /** Public for CapKnockbackListener — Punch/KB velocity is dampened on the live point. */
    public boolean isPlayerInActiveZone(Player p) {
        if (activeRegion == null) return false;
        if (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE) return false;
        
        WorldGuardPlugin wg = WGBukkit.getPlugin();
        if (wg == null) return false;
        RegionManager rm = wg.getRegionManager(p.getWorld());
        if (rm == null) return false;
        
        ApplicableRegionSet set = rm.getApplicableRegions(p.getLocation());
        for (ProtectedRegion region : set) {
            if (region.getId().equalsIgnoreCase(activeZoneName)) return true;
        }
        return false;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        // Player leaving is automatically removed from zone checks next tick
    }

    // ── Scoreboard integration ────────────────────────────────────────────────

    /**
     * Returns scoreboard display lines for BoardTask.
     * Format:
     *   Line 0: "HARDPOINT"
     *   Line 1: "Zone: Rooftop"
     *   Line 2: "Rotates: 0:38"
     *   Line 3: "Event: 3:42"
     *   Line 4: "#1 ClanName - 142pt"
     *   Line 5: "#2 ClanName - 98pt"
     *   Line 6: "#3 ClanName - 61pt"
     */
    public String[] getScoreboardLines() {
        List<String> lines = new ArrayList<String>();

        // State: contested / held / open
        String stateStr;
        if (contested) {
            stateStr = "&cContested";
        } else if (controllingClanId != null && !controllingClanId.isEmpty()) {
            Clan ctrl = plugin.getClanManager().getClanById(controllingClanId);
            stateStr = "&aHeld &8| &f" + (ctrl != null ? ctrl.getName() : "???");
        } else {
            stateStr = "&7Open";
        }

        lines.add("&6&lHARDPOINT &8| " + stateStr);
        lines.add("  &7Zone &8| &e" + buildDisplayName(activeZoneName));
        lines.add("  &7Event &8| &e" + formatTime(eventTimeRemaining) + " &8| &7Rot &e" + formatTime(zoneTimeRemaining));

        // Top 3 leaderboard — always 3 rows (padded) so layout stays stable
        List<Map.Entry<String, Integer>> sorted = new ArrayList<Map.Entry<String, Integer>>(clanScores.entrySet());
        Collections.sort(sorted, new Comparator<Map.Entry<String, Integer>>() {
            @Override public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return Integer.compare(b.getValue(), a.getValue());
            }
        });

        String[] medals = {"&6#1", "&e#2", "&7#3"};
        for (int i = 0; i < 3; i++) {
            if (i < sorted.size()) {
                Map.Entry<String, Integer> entry = sorted.get(i);
                Clan clan = plugin.getClanManager().getClanById(entry.getKey());
                String name = clan != null ? clan.getName() : entry.getKey();
                lines.add("  " + medals[i] + " &f" + name + " &8| &e" + entry.getValue());
            } else {
                lines.add("  " + medals[i] + " &8| &7no score");
            }
        }

        return lines.toArray(new String[0]);
    }

    public String getActiveZoneDisplayName() {
        return buildDisplayName(activeZoneName);
    }

    public boolean isContested() {
        return contested;
    }

    public String getControllingClanName() {
        if (controllingClanId == null || controllingClanId.isEmpty()) return "";
        Clan clan = plugin.getClanManager().getClanById(controllingClanId);
        return clan != null ? clan.getName() : "";
    }

    public int getEventTimeRemainingSeconds() {
        return eventTimeRemaining;
    }

    public int getZoneTimeRemainingSeconds() {
        return zoneTimeRemaining;
    }

    public String getActiveZoneId() {
        return activeZoneName != null ? activeZoneName : "";
    }

    public Map<String, Integer> getClanScoreSnapshot() {
        return new HashMap<String, Integer>(clanScores);
    }

    public Map<String, String> getClanNameSnapshot() {
        Map<String, String> out = new HashMap<String, String>();
        for (String clanId : clanScores.keySet()) {
            Clan clan = plugin.getClanManager().getClanById(clanId);
            out.put(clanId, clan != null ? clan.getName() : clanId);
        }
        return out;
    }

    public boolean isZoneActive(String zoneId) {
        return zoneId != null && activeZoneName != null && activeZoneName.equalsIgnoreCase(zoneId);
    }

    public boolean isActive() { return active && !ended; }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String formatTime(int seconds) {
        int min = seconds / 60;
        int sec = seconds % 60;
        return String.format("%d:%02d", min, sec);
    }

    /**
     * Human-readable zone label (same idea as {@code KothEvent} display names).
     * {@code hp_market_1} → {@code Market 1}
     */
    private static String buildDisplayName(String regionId) {
        if (regionId == null) return "Zone";
        String s = regionId.toLowerCase()
                .replaceAll("^hp_?", "")
                .replace('_', ' ')
                .trim();
        if (s.isEmpty()) return "Zone";
        StringBuilder sb = new StringBuilder();
        for (String word : s.split("\\s+")) {
            if (word.isEmpty()) continue;
            sb.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) sb.append(word.substring(1).toLowerCase());
            sb.append(' ');
        }
        return sb.toString().trim();
    }

    private static String cc(String s) { return ChatUtil.color(s); }

    private void broadcastStart() {
        manager.announceLive();

        String zone = buildDisplayName(activeZoneName);
        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p, cc("&6&lHARDPOINT"), cc("&7Zone &8| &f" + zone), 10, 55, 15);
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.55f, 1.15f);
        }
    }
}
