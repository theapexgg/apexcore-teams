package gg.theapex.core.events;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldedit.Vector;
import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.TeamChallengeType;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.KothHill;
import gg.theapex.core.managers.KothRewards;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.TitleUtils;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.*;

public class KothEvent extends GameEvent {

    private final String regionName;
    private final int maxTime;
    private final KothType type;
    private final KothHill hill;

    // --- STANDARD KoTH State ---
    private String cappingId = null;
    private String cappingName = "None";
    private Player dominantPlayer = null;
    private Clan cappingClan = null;
    /** Seconds held on the current uninterrupted cap (resets after empty-grace, or on a new capper; pauses when contested). */
    private int capStreakSeconds = 0;
    /** Seconds remaining until consecutive-hold capture; {@code maxTime - capStreakSeconds}. */
    private int timer;
    /** Consecutive empty-zone ticks while a cap is in progress (grace before streak reset). */
    private int emptyCapTicks = 0;
    /** Survives empty-grace reset so hop-on/off does not rebroadcast "is capturing". */
    private String lastCapAnnounceId = null;
    private long lastCapAnnounceMs = 0L;
    /** Set when a faction completes {@code maxTime} consecutive seconds on cap (natural win). */
    private String standardCaptureWinnerKey = null;
    /** Total seconds a standard KoTH has been running (uncaptured auto-cancel timer). */
    private int standardElapsedSeconds = 0;

    // Standard KoTH time leaderboard — tracks cumulative seconds per clan/player
    private final Map<String, Integer> kothTimeHeld = new LinkedHashMap<>();
    private final Map<String, String> kothClanNames = new LinkedHashMap<>();
    private final Map<String, UUID> kothRepresentatives = new LinkedHashMap<>();

    // --- CITADEL State (single WorldGuard hold zone, milestone floors) ---
    private final Map<String, Integer> citadelProgress      = new LinkedHashMap<>();
    private final Map<String, String>  citadelFactionNames  = new LinkedHashMap<>();
    private final Map<String, Long>    citadelLastOnMs      = new HashMap<>();
    private final Map<String, Integer> citadelFloors        = new HashMap<>();
    private Set<String> citadelPrevKeys = new HashSet<>();
    private int    citadelElapsedSeconds   = 0;
    private int    citadelWinSeconds       = 720;
    private int    citadelEventMaxSeconds  = 5400;
    private long   citadelBleedGraceMs     = 90_000L;
    private List<Integer> citadelMilestones = Arrays.asList(180, 420);
    private String citadelWinnerKey        = null;
    private String citadelControllerKey    = null;
    private Player citadelDominantPlayer   = null;
    private Clan   citadelCappingClan      = null;

    /** Seconds a unique player stood on the objective during this event. */
    private final Map<UUID, Integer> objectiveSeconds = new HashMap<>();
    public enum KothType { STANDARD, CITADEL, CLASH }
    public enum KothStatus { IDLE, ACTIVE, CONTESTED, GRACE }

    private KothStatus kothStatus = KothStatus.IDLE;
    private String prefix = "&6&lKoTH &8» &r";

    /** Human-readable name derived from the region key (underscores → spaces, title-cased). */
    private final String displayName;

    public KothEvent(ApexCore plugin, int maxTime, KothType type) {
        this(plugin, maxTime, type, KothHill.SNOW);
    }

    public KothEvent(ApexCore plugin, int maxTime, KothType type, KothHill hill) {
        super(plugin, plugin.getEventManager());
        this.type = type;
        this.hill = type == KothType.STANDARD ? (hill != null ? hill : KothHill.SNOW) : null;
        this.maxTime = maxTime;
        this.capStreakSeconds = 0;
        this.timer = maxTime;

        if (type == KothType.CITADEL) {
            this.regionName = plugin.getKothManager().getCitadelRegion();
            this.displayName = plugin.getKothManager().getCitadelDisplayName();
            this.prefix = "&6&lCITADEL &8» &r";
        } else if (type == KothType.CLASH) {
            this.regionName = plugin.getKothManager().getClashRegion();
            this.displayName = plugin.getKothManager().getClashDisplayName();
            this.prefix = "&6&lCLASH &8» &r";
        } else {
            this.regionName = plugin.getKothManager().getRegionForHill(this.hill);
            this.displayName = plugin.getKothManager().getDisplayNameForHill(this.hill);
        }
    }

    public KothHill getHill() {
        return hill;
    }

    /**
     * Converts a WorldGuard region key to a clean player-facing label.
     * <pre>
     *   koth_highlands_1  → "Highlands 1"
     *   koth1_cap         → "Hill 1" (unless overridden by {@code koth.display-name})
     *   conquest_cap      → "Capture Zone"
     * </pre>
     * Strips leading {@code koth}/{@code conquest} prefixes and trailing
     * {@code _cap}/{@code _zone}/{@code _arena} suffixes, then title-cases.
     */
    public static String buildDisplayName(String regionName) {
        if (regionName == null || regionName.trim().isEmpty()) return "Hill";
        String s = regionName.toLowerCase().trim()
                .replaceAll("^(koth|conquest)[_-]?", "")
                .replaceAll("[_-]?(cap|zone|capture|arena|region)$", "")
                .replace('_', ' ')
                .replace('-', ' ')
                .trim();
        if (s.isEmpty()) {
            return regionName.toLowerCase().startsWith("conquest") ? "Capture Zone" : "Hill";
        }
        // Numeric suffix only (e.g. "1" leftover from koth1_cap)
        if (s.matches("\\d+")) {
            return (regionName.toLowerCase().startsWith("conquest") ? "Zone " : "Hill ") + s;
        }
        StringBuilder sb = new StringBuilder();
        for (String word : s.split(" ")) {
            if (!word.isEmpty()) {
                sb.append(Character.toUpperCase(word.charAt(0)));
                if (word.length() > 1) sb.append(word.substring(1));
                sb.append(' ');
            }
        }
        return sb.toString().trim();
    }

    public void forceActiveState() {
        this.kothStatus = KothStatus.ACTIVE;
        this.state = GameState.RUNNING;
    }

    @Override
    public String getName() {
        if (type == KothType.CITADEL) return "Citadel";
        if (type == KothType.CLASH) return "Clash";
        return "KoTH";
    }

    @Override
    public void onStart() {
        this.state = GameState.RUNNING;
        resetCapData();

        if (type == KothType.CITADEL) {
            citadelElapsedSeconds  = 0;
            citadelWinnerKey       = null;
            citadelControllerKey   = null;
            citadelDominantPlayer  = null;
            citadelCappingClan     = null;
            citadelProgress.clear();
            citadelFactionNames.clear();
            citadelLastOnMs.clear();
            citadelFloors.clear();
            citadelPrevKeys = new HashSet<>();

            citadelWinSeconds = plugin.getKothManager().getCitadelWinSeconds();
            citadelEventMaxSeconds = plugin.getKothManager().getCitadelEventMaxSeconds();
            citadelBleedGraceMs = plugin.getKothManager().getCitadelBleedGraceSeconds() * 1000L;
            citadelMilestones = new ArrayList<>(plugin.getKothManager().getCitadelMilestones());
            timer = citadelWinSeconds;

            String floorLabel = citadelMilestones.isEmpty()
                    ? "&7none configured"
                    : "&e" + formatOgClock(citadelMilestones.get(0))
                    + (citadelMilestones.size() > 1
                    ? " &7and &e" + formatOgClock(citadelMilestones.get(1)) : "");
            ApexTheme.announceCitadelStart(displayName, citadelWinSeconds, floorLabel,
                    citadelEventMaxSeconds / 60,
                    plugin.getKothManager().getCitadelRewards().formatBroadcastLine());
            if (regionName == null || regionName.isEmpty()) {
                BroadcastUtil.inline("&cCitadel has no zone configured — admins: &f/koth setup");
            }
        } else {
            kothTimeHeld.clear();
            kothClanNames.clear();
            kothRepresentatives.clear();
            standardCaptureWinnerKey = null;
            objectiveSeconds.clear();

            if (type == KothType.CLASH) {
                announceClashStart();
            } else {
                announceStandardKothStart();
            }
        }
    }

    private void announceStandardKothStart() {
        gg.theapex.core.managers.KothManager km = plugin.getKothManager();
        Location center = resolveRegionCenter(regionName);
        int x = 0, y = 0, z = 0;
        boolean haveCoords = center != null;
        if (haveCoords) {
            x = center.getBlockX();
            y = center.getBlockY();
            z = center.getBlockZ();
        }

        String title = km.fillStartAnnounceTemplate(km.getStartAnnounceTitle(), displayName, x, y, z);
        String subtitle = km.fillStartAnnounceTemplate(km.getStartAnnounceSubtitle(), displayName, x, y, z);
        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p, cc(title), cc(subtitle), 10, 45, 15);
        }

        String coordsChat = null;
        if (km.isStartAnnounceChatCoords()) {
            boolean colosseum = hill == null || hill == KothHill.SNOW;
            if (colosseum) {
                coordsChat = "&7Coordinates: &f" + km.getColosseumStartCoords();
            } else if (haveCoords) {
                String template = km.getStartAnnounceCoordsLineTemplate();
                if (template == null || template.trim().isEmpty()) {
                    template = "&7Coordinates: &f{x} / {z}";
                }
                coordsChat = km.fillStartAnnounceTemplate(template, displayName, x, y, z);
            }
        }
        KothHill rewardHill = hill != null ? hill : KothHill.SNOW;
        KothRewards.Set rewards = plugin.getKothManager().getRewardsForHill(rewardHill);
        String rewardsLine = rewards != null ? rewards.formatBroadcastLine() : null;
        ApexTheme.announceKothStart(displayName, maxTime, coordsChat, rewardsLine);
    }

    private void announceClashStart() {
        gg.theapex.core.managers.KothManager km = plugin.getKothManager();
        Location center = resolveRegionCenter(regionName);
        int x = 0, y = 0, z = 0;
        boolean haveCoords = center != null;
        if (haveCoords) {
            x = center.getBlockX();
            y = center.getBlockY();
            z = center.getBlockZ();
        }
        String coordsChat = haveCoords
                ? "&7Coordinates: &f" + x + " / " + y + " / " + z
                : null;
        KothRewards.Set rewards = km.getClashRewards();
        String rewardsLine = rewards != null ? rewards.formatBroadcastLine() : null;
        ApexTheme.announceClashStart(displayName, maxTime, coordsChat, rewardsLine);
        for (Player p : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(p, cc("&6&lCLASH HAS BEGUN"),
                    cc("&f" + displayName + " &8| &7" + x + ", " + y + ", " + z), 10, 45, 15);
        }
    }

    /** First world that has this WG region, then its center. */
    private Location resolveRegionCenter(String wgRegion) {
        return gg.theapex.core.utils.KothRegionUtil.centerOf(wgRegion);
    }

    @Override
    public void onStop() {
        clearZoneActionBars();
        this.state = GameState.ENDING;
        this.kothStatus = KothStatus.IDLE;

        if (type == KothType.CITADEL) {
            handleCitadelEnd();
        } else {
            handleStandardEnd();
        }
    }

    // ── CITADEL END ──────────────────────────────────────────────────────────

    private void handleCitadelEnd() {
        if (citadelProgress.isEmpty() && citadelWinnerKey == null) {
            ApexTheme.announceCitadelNoProgress();
            return;
        }

        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(citadelProgress.entrySet());
        sorted.sort((a, b) -> b.getValue() - a.getValue());

        if (citadelWinnerKey != null) {
            List<Map.Entry<String, Integer>> reordered = new ArrayList<>();
            Map.Entry<String, Integer> winnerEntry = null;
            for (Map.Entry<String, Integer> e : sorted) {
                if (e.getKey().equals(citadelWinnerKey)) {
                    winnerEntry = e;
                } else {
                    reordered.add(e);
                }
            }
            if (winnerEntry == null) {
                int winProgress = citadelProgress.getOrDefault(citadelWinnerKey, citadelWinSeconds);
                winnerEntry = new AbstractMap.SimpleEntry<>(citadelWinnerKey, winProgress);
            }
            reordered.add(0, winnerEntry);
            sorted = reordered;
        }

        String winnerName = citadelFactionNames.getOrDefault(sorted.get(0).getKey(), "Unknown");
        int winnerHold = sorted.get(0).getValue();

        List<String> body = new ArrayList<>();
        if (citadelWinnerKey != null) {
            body.add("&f" + winnerName + " &7secured the Citadel after holding &f"
                    + ApexTheme.formatHumanDuration(winnerHold));
        } else {
            body.add("&f" + winnerName + " &7leads with &f"
                    + ApexTheme.formatHumanDuration(winnerHold) + " &7held &8· &7time expired");
        }
        body.add(null);
        body.add("&7Standings");

        KothRewards.Set rewards = plugin.getKothManager().getCitadelRewards();
        String[] placements = {"#1", "#2", "#3"};
        String[] medals = {"&6#1", "&e#2", "&f#3"};
        List<String> payoutLines = new ArrayList<>();

        for (int rank = 0; rank < Math.min(3, sorted.size()); rank++) {
            KothRewards.Tier tier = rewards.tier(rank);
            double deposit = scaleEventReward(tier.getMoney());
            double pts = scaleEventReward(tier.getClanPoints());
            String clanKey  = sorted.get(rank).getKey();
            String clanName = citadelFactionNames.getOrDefault(clanKey, "Unknown");
            int score = sorted.get(rank).getValue();

            if (rank == 0) {
                body.add(medals[rank] + " &f" + clanName + ApexTypography.SEP_META
                        + "&6&lWINNER" + " &8· &e" + formatOgClock(score));
            } else {
                body.add(medals[rank] + " &f" + clanName + ApexTypography.SEP_META + "&e" + formatOgClock(score));
            }

            Clan clan = null;
            if (clanKey.startsWith("CLAN_")) {
                clan = plugin.getClanManager().getClanById(clanKey.substring(5));
            }

            Player rep = (rank == 0 && citadelDominantPlayer != null && citadelDominantPlayer.isOnline())
                    ? citadelDominantPlayer : findClanRepresentative(clan);
            if (rep == null && clanKey.startsWith("SOLO_")) {
                try {
                    rep = Bukkit.getPlayer(UUID.fromString(clanKey.substring(5)));
                } catch (IllegalArgumentException ignored) { }
            }

            int keyAmount = 0;
            if (clan != null) {
                clan.deposit(deposit, "Citadel " + placements[rank]);
                if (pts > 0) {
                    int present = uniquePresent(clan);
                    pts = gg.theapex.core.utils.ContestPresence.scaleTeamPoints(plugin, pts, present);
                    plugin.getClanManager().modifyCompetitivePoints(clan, pts, true,
                            "citadel-" + placements[rank].toLowerCase().replace(' ', '-'),
                            rep != null ? rep.getName() : "system", "Citadel " + placements[rank]);
                }
                if (rank == 0) {
                    clan.addKothWin();
                    if (plugin.getTeamChallengeManager() != null) {
                        plugin.getTeamChallengeManager().onEventProgress(clan, TeamChallengeType.KOTH_WINS);
                    }
                }
                awardKothTokens(clan, rank, rep);
                keyAmount = depositCitadelKeysToVault(clan, null, tier);
                plugin.getClanManager().saveClan(clan);
            } else if (rep != null) {
                plugin.getEconomyManager().deposit(rep, deposit);
                keyAmount = depositCitadelKeysToVault(null, rep, tier);
            }

            payoutLines.add(medals[rank] + " &f" + clanName + ApexTypography.SEP_META + "&a$"
                    + String.format("%,.0f", deposit)
                    + (keyAmount > 0 ? " &8+ &e" + keyAmount + (keyAmount == 1 ? " Key" : " Keys") : "")
                    + (pts > 0 ? " &8+ &6" + (int) pts + " Team Points" : ""));
        }

        if (!payoutLines.isEmpty()) {
            body.add(null);
            body.add("&7Rewards:");
            body.addAll(payoutLines);
        }

        ApexTheme.announceCitadelResult(winnerName, citadelWinnerKey != null, body);

        if (plugin.getCompetitiveQuestManager() != null) {
            Set<UUID> countedParticipation = new HashSet<>();
            for (Map.Entry<String, Integer> e : citadelProgress.entrySet()) {
                if (e.getValue() <= 0) continue;
                Player part = null;
                String key = e.getKey();
                if (key.startsWith("CLAN_")) {
                    Clan c = plugin.getClanManager().getClanById(key.substring(5));
                    part = findClanRepresentative(c);
                } else if (key.startsWith("SOLO_")) {
                    try {
                        part = Bukkit.getPlayer(UUID.fromString(key.substring(5)));
                    } catch (IllegalArgumentException ignored) { }
                }
                if (part == null || !part.isOnline()) continue;
                if (!countedParticipation.add(part.getUniqueId())) continue;
                plugin.getCompetitiveQuestManager().addProgress(part, QuestType.PARTICIPATE_EVENTS, 1);
            }
        }

        List<String> topFactionKeys = new ArrayList<>();
        for (int i = 0; i < Math.min(3, sorted.size()); i++) {
            topFactionKeys.add(sorted.get(i).getKey());
        }
        creditKothPlacementQuests(topFactionKeys, citadelWinnerKey != null);

        if (plugin.getClanTopCache() != null) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> plugin.getClanTopCache().run());
        }
    }

    private String formatOgClock(int seconds) {
        int sec = Math.max(0, seconds);
        return (sec / 60) + ":" + String.format("%02d", sec % 60);
    }

    // ── STANDARD KOTH END — tiered #1 / #2 / #3 display, #1 capture payout ──

    private void handleStandardEnd() {
        if (kothTimeHeld.isEmpty() && standardCaptureWinnerKey == null) {
            ApexTheme.announceKothNoWinner(displayName);
            playStandardKothEndSound(false);
            return;
        }

        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(kothTimeHeld.entrySet());
        sorted.sort((a, b) -> b.getValue() - a.getValue());

        boolean captured = standardCaptureWinnerKey != null;
        List<String> rewardKeys = new ArrayList<>();
        if (captured) {
            rewardKeys.add(standardCaptureWinnerKey);
            for (Map.Entry<String, Integer> e : sorted) {
                if (rewardKeys.size() >= 3) break;
                if (e.getKey().equals(standardCaptureWinnerKey)) continue;
                rewardKeys.add(e.getKey());
            }
        } else {
            for (int i = 0; i < Math.min(3, sorted.size()); i++) {
                rewardKeys.add(sorted.get(i).getKey());
            }
        }

        String[] standingNames = new String[rewardKeys.size()];
        int[] standingSeconds = new int[rewardKeys.size()];
        for (int i = 0; i < rewardKeys.size(); i++) {
            String key = rewardKeys.get(i);
            standingNames[i] = kothClanNames.getOrDefault(key, "Unknown");
            standingSeconds[i] = kothTimeHeld.getOrDefault(key, captured && i == 0 ? maxTime : 0);
        }

        String winnerRewardLine = null;
        KothRewards.Set rewards = type == KothType.CLASH
                ? plugin.getKothManager().getClashRewards()
                : plugin.getKothManager().getRewardsForHill(hill != null ? hill : KothHill.SNOW);
        String[] places = {"#1", "#2", "#3"};

        // S3: every standard hill pays top 3 (#2/#3 by hold time, min 30s held).
        String[] standingRewards = new String[rewardKeys.size()];

        // Defer announce until after #1 payout so reward line can be included when captured
        String pendingWinnerName = null;
        int pendingWinnerHold = maxTime;

        for (int rank = 0; rank < Math.min(3, rewardKeys.size()); rank++) {
            // Placement payouts require real presence on the hill; the capture winner is exempt.
            if (rank > 0 && standingSeconds[rank] < 30) continue;

            KothRewards.Tier tier = rewards.tier(rank);
            String clanKey  = rewardKeys.get(rank);
            boolean captureWin = captured && rank == 0;
            String clanName = kothClanNames.getOrDefault(clanKey, "Unknown");
            UUID repUuid    = kothRepresentatives.get(clanKey);
            Player rep      = (repUuid != null) ? Bukkit.getPlayer(repUuid) : null;

            Clan clan = null;
            if (!clanKey.startsWith("SOLO_")) {
                clan = plugin.getClanManager().getClanById(clanKey);
            }
            if (rep == null || !rep.isOnline()) rep = findClanRepresentative(clan);

            List<Player> keyRecipients = resolvePresentRewardPlayers(clan, rep, regionName);
            double deposit = scaleEventReward(tier.getMoney());
            double pts = scaleEventReward(tier.getClanPoints());

            // #1 keeps the classic 1-key-per-present-member payout; #2/#3 use the
            // tier's rolled key count so light placements can pay 0-1 keys.
            int keysGiven;
            if (rank == 0) {
                keysGiven = keyRecipients.size();
                for (Player recipient : keyRecipients) {
                    plugin.getCrateManager().giveKey(recipient, tier.getKeyType(), 1);
                }
            } else {
                keysGiven = Math.max(0, tier.rollKeyCount());
                for (int k = 0; k < keysGiven && !keyRecipients.isEmpty(); k++) {
                    Player recipient = keyRecipients.get(k % keyRecipients.size());
                    plugin.getCrateManager().giveKey(recipient, tier.getKeyType(), 1);
                }
            }

            if (clan != null) {
                clan.deposit(deposit, (type == KothType.CLASH ? "Clash " : "KoTH ") + places[rank]);
                if (pts > 0) {
                    int present = uniquePresent(clan);
                    pts = gg.theapex.core.utils.ContestPresence.scaleTeamPoints(plugin, pts, present);
                    String source;
                    if (type == KothType.CLASH) {
                        source = captureWin ? "clash-win" : ("clash-" + places[rank].toLowerCase().replace(' ', '-'));
                    } else {
                        source = captureWin ? "koth-win" : ("koth-" + places[rank].toLowerCase().replace(' ', '-'));
                    }
                    plugin.getClanManager().modifyCompetitivePoints(clan, pts, true,
                            source,
                            rep != null ? rep.getName() : "system",
                            (type == KothType.CLASH ? "Clash " : "KoTH ") + places[rank]);
                }
                if (captureWin) {
                    clan.addKothWin();
                    if (plugin.getTeamChallengeManager() != null) {
                        plugin.getTeamChallengeManager().onEventProgress(clan, TeamChallengeType.KOTH_WINS);
                    }
                }
                awardKothTokens(clan, rank, rep);
                plugin.getClanManager().saveClan(clan);
            } else if (rep != null && rep.isOnline()) {
                plugin.getEconomyManager().deposit(rep, deposit);
            } else if (clanKey.startsWith("SOLO_")) {
                try {
                    UUID soloUuid = UUID.fromString(clanKey.substring(5));
                    plugin.getLogger().info("[KoTH] Offline solo " + places[rank] + " " + soloUuid
                            + " — queuing " + keysGiven + " keys + $" + String.format("%.0f", deposit));
                } catch (IllegalArgumentException ignored) {}
            }

            if (!keyRecipients.isEmpty()) {
                if (captureWin && rep != null && rep.isOnline()) {
                    int xp = scaleEventReward(plugin.getConfig().getInt("progression-xp.koth-capture", 180));
                    plugin.getPlayerDataManager().addProgressionXp(rep, xp);
                    awardScaledVanillaXp(rep, "vanilla-xp.koth-capture");
                    VanillaXpUtil.giveBottles(plugin, rep, "koth-capture");
                    TitleUtils.sendTitle(rep, cc("&6&lKOTH"), cc("&f" + displayName), 10, 70, 15);
                    WeekendRewardBoost.notifyEventBoostIfActive(rep, plugin);
                }
            } else if (clanKey.startsWith("SOLO_") && plugin.getEventManager() != null && keysGiven > 0) {
                try {
                    UUID soloUuid = UUID.fromString(clanKey.substring(5));
                    plugin.getEventManager().queuePendingKeys(soloUuid, keysGiven);
                } catch (IllegalArgumentException ignored) {}
            }

            standingRewards[rank] = ApexTheme.formatKothRewardShort(deposit, keysGiven, pts);

            if (rank == 0) {
                winnerRewardLine = ApexTheme.formatKothRewardLine(deposit, keysGiven, pts);
                if (captured) {
                    pendingWinnerName = clanName;
                    pendingWinnerHold = standingSeconds.length > 0 ? standingSeconds[0] : maxTime;
                }
            }
        }

        if (captured) {
            String winnerName = pendingWinnerName != null
                    ? pendingWinnerName
                    : kothClanNames.getOrDefault(standardCaptureWinnerKey, "Unknown");
            ApexTheme.announceKothCaptured(winnerName, displayName, pendingWinnerHold,
                    standingNames, standingSeconds, winnerRewardLine, standingRewards);
            playStandardKothEndSound(true);
        } else {
            ApexTheme.announceKothEndedRankings(displayName, standingNames, standingSeconds,
                    winnerRewardLine, standingRewards);
            playStandardKothEndSound(false);
        }

        if (plugin.getCompetitiveQuestManager() != null) {
            Set<UUID> countedParticipation = new HashSet<>();
            for (Map.Entry<String, Integer> e : kothTimeHeld.entrySet()) {
                if (e.getValue() < 30) continue;
                String clanKey = e.getKey();
                UUID ru = kothRepresentatives.get(clanKey);
                Player part = (ru != null) ? Bukkit.getPlayer(ru) : null;
                if (part == null || !part.isOnline()) {
                    Clan c = !clanKey.startsWith("SOLO_") ? plugin.getClanManager().getClanById(clanKey) : null;
                    part = findClanRepresentative(c);
                }
                if (part == null || !part.isOnline()) continue;
                if (!countedParticipation.add(part.getUniqueId())) continue;
                plugin.getCompetitiveQuestManager().addProgress(part, QuestType.PARTICIPATE_EVENTS, 1);
            }
        }

        creditKothPlacementQuests(rewardKeys, captured);

        if (plugin.getClanTopCache() != null) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> plugin.getClanTopCache().run());
        }
    }

    private void creditKothPlacementQuests(List<String> topFactionKeys, boolean rank0CountsAsWin) {
        if (plugin.getCompetitiveQuestManager() == null || topFactionKeys == null) return;
        for (int rank = 0; rank < Math.min(3, topFactionKeys.size()); rank++) {
            String key = topFactionKeys.get(rank);
            Player credit = resolveKothQuestPlayer(key, rank);
            boolean winKoth = rank == 0 && rank0CountsAsWin;

            if (credit != null && credit.isOnline()) {
                plugin.getCompetitiveQuestManager().addProgress(credit, QuestType.PLACE_TOP_3, 1);
                if (winKoth) {
                    plugin.getCompetitiveQuestManager().addProgress(credit, QuestType.WIN_KOTH, 1);
                }
            } else if (key.startsWith("SOLO_")) {
                try {
                    UUID soloUuid = UUID.fromString(key.substring(5));
                    plugin.getCompetitiveQuestManager().queuePendingKothQuestProgress(soloUuid, true, winKoth);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    private Player resolveKothQuestPlayer(String factionKey, int rank) {
        if (factionKey == null) return null;

        if (factionKey.startsWith("SOLO_")) {
            try {
                return Bukkit.getPlayer(UUID.fromString(factionKey.substring(5)));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }

        String clanId = factionKey.startsWith("CLAN_") ? factionKey.substring(5) : factionKey;
        UUID repUuid = kothRepresentatives.get(clanId);
        if (repUuid == null) {
            repUuid = kothRepresentatives.get(factionKey);
        }
        if (repUuid != null) {
            Player rep = Bukkit.getPlayer(repUuid);
            if (rep != null && rep.isOnline()) return rep;
        }

        if (rank == 0) {
            if (type == KothType.CITADEL && citadelDominantPlayer != null && citadelDominantPlayer.isOnline()) {
                return citadelDominantPlayer;
            }
            if ((type == KothType.STANDARD || type == KothType.CLASH)
                    && dominantPlayer != null && dominantPlayer.isOnline()) {
                return dominantPlayer;
            }
        }

        if (plugin.getClanManager() == null) return null;
        Clan clan = plugin.getClanManager().getClanById(clanId);
        return findClanRepresentative(clan);
    }

    private void playStandardKothEndSound(boolean captured) {
        Sound sound = captured ? Sound.LEVEL_UP : Sound.NOTE_PLING;
        float pitch = captured ? 1.35f : 0.85f;
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), sound, 0.9f, pitch);
        }
    }

    /**
     * Citadel keys go to the team leader as virtual keys (Mongo if they are offline).
     * Solo holders still receive keys on the player.
     */
    private int depositCitadelKeysToVault(Clan clan, Player solo, KothRewards.Tier tier) {
        if (tier == null || plugin.getCrateManager() == null) return 0;
        int keys = Math.max(0, tier.rollKeyCount());
        if (keys <= 0) return 0;
        gg.theapex.core.crates.Crate crate = plugin.getCrateManager().getCrate(tier.getKeyType());
        if (crate == null) return 0;

        UUID recipient = clan != null ? clan.getLeader() : null;
        if (clan != null && recipient == null) {
            List<Player> online = clan.getOnlineMembers();
            if (!online.isEmpty()) recipient = online.get(0).getUniqueId();
        }
        if (clan != null && recipient != null) {
            plugin.getCrateManager().giveKey(recipient, crate.getId(), keys, true);
            String leader = citadelLeaderName(clan);
            for (Player member : clan.getOnlineMembers()) {
                member.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        "&6&lCITADEL &8» &e" + keys + "x " + crate.getId().toUpperCase(Locale.ROOT)
                                + (keys == 1 ? " Key" : " Keys") + " &7sent to &f" + leader + "&7."));
            }
            return keys;
        }
        if (solo != null && solo.isOnline()) {
            plugin.getCrateManager().giveKey(solo, tier.getKeyType(), keys, true);
            return keys;
        }
        return 0;
    }

    private String citadelLeaderName(Clan clan) {
        if (clan == null || clan.getLeader() == null) return "the team leader";
        UUID id = clan.getLeader();
        Player online = Bukkit.getPlayer(id);
        if (online != null && online.isOnline()) return online.getName();
        String cached = clan.getCachedMemberName(id);
        if (cached != null && !cached.isEmpty()) return cached;
        org.bukkit.OfflinePlayer off = Bukkit.getOfflinePlayer(id);
        return off.getName() != null ? off.getName() : "the team leader";
    }

    /**
     * KoTH anti-abuse payout scaling: one virtual key per online team member physically present
     * at the cap when rewards resolve, capped by config. Solo players receive one key.
     */
    private List<Player> resolvePresentRewardPlayers(Clan clan, Player fallback, String wgRegion) {
        int max = Math.max(1, plugin.getConfig().getInt("koth.reward-key-scaling.max-online-present", 4));
        boolean enabled = plugin.getConfig().getBoolean("koth.reward-key-scaling.enabled", true);
        List<Player> result = new ArrayList<>();
        if (!enabled) {
            if (fallback != null && fallback.isOnline()) result.add(fallback);
            return result;
        }
        if (clan != null) {
            for (UUID member : clan.getMembers().keySet()) {
                Player p = Bukkit.getPlayer(member);
                if (p == null || !p.isOnline() || !isValid(p)) continue;
                if (wgRegion != null && !wgRegion.isEmpty() && !isInWgRegion(p, wgRegion)) continue;
                result.add(p);
                if (result.size() >= max) break;
            }
        }
        if (result.isEmpty() && fallback != null && fallback.isOnline()) result.add(fallback);
        return result;
    }

    /** Finds any online representative player for a given clan. */
    private Player findClanRepresentative(Clan clan) {
        if (clan == null) return null;
        for (UUID member : clan.getMembers().keySet()) {
            Player mp = Bukkit.getPlayer(member);
            if (mp != null && mp.isOnline()) return mp;
        }
        return null;
    }

    /** Team Tokens for a KoTH / Citadel placement (#1–#3). */
    private void awardKothTokens(Clan clan, int rank, Player rep) {
        if (clan == null || plugin.getTeamTokenManager() == null) return;

        String rewardKey;
        if (type == KothType.CITADEL) {
            switch (rank) {
                case 0:  rewardKey = "citadel-win";    break;
                case 1:  rewardKey = "citadel-second"; break;
                case 2:  rewardKey = "citadel-third";  break;
                default: return;
            }
            plugin.getTeamTokenManager().awardFromConfig(clan, rewardKey,
                    rep != null ? rep.getName() : "system", "Citadel placement #" + (rank + 1));
            return;
        }

        switch (rank) {
            case 0:  rewardKey = "koth-win";    break;
            case 1:  rewardKey = "koth-second"; break;
            case 2:  rewardKey = "koth-third";  break;
            default: return;
        }

        plugin.getTeamTokenManager().awardFromConfig(clan, rewardKey,
                rep != null ? rep.getName() : "system", "KoTH placement #" + (rank + 1));
    }

    @Override
    public void tick() {
        if (state != GameState.RUNNING) return;

        if (type == KothType.CITADEL) {
            tickCitadel();
        } else {
            tickStandard();
        }
    }

    // -----------------------------------------------------------------------
    // CITADEL TICK — single zone hold, milestone floors, soft bleed
    // -----------------------------------------------------------------------
    private void tickCitadel() {
        if (regionName == null || regionName.isEmpty()) return;

        citadelElapsedSeconds++;
        timer = getCitadelTimeRemaining();
        if (citadelElapsedSeconds >= citadelEventMaxSeconds) {
            plugin.getKothManager().stopKoth();
            return;
        }

        long now = System.currentTimeMillis();
        List<Player> playersInZone = getPlayersInZone(regionName);
        recordObjectivePresence(playersInZone);
        Set<String> keys = new HashSet<>();
        Map<String, String> resolvedNames = new HashMap<>();
        Map<String, Player> keyRep = new HashMap<>();

        for (Player p : playersInZone) {
            Clan clan = plugin.getClanManager().getClanByPlayer(p);
            String key  = clan != null ? "CLAN_" + clan.getId() : "SOLO_" + p.getUniqueId();
            String name = clan != null ? clan.getName() : p.getName();
            keys.add(key);
            resolvedNames.put(key, name);
            citadelFactionNames.put(key, name);
            citadelLastOnMs.put(key, now);
            if (!keyRep.containsKey(key)) keyRep.put(key, p);
        }

        for (String left : citadelPrevKeys) {
            if (!keys.contains(left)) {
                applyCitadelFloor(left);
            }
        }
        citadelPrevKeys = new HashSet<>(keys);

        if (keys.size() == 1) {
            String sole = keys.iterator().next();
            citadelControllerKey = sole;
            Player rep = keyRep.get(sole);
            citadelDominantPlayer = rep;
            citadelCappingClan = plugin.getClanManager().getClanByPlayer(rep);

            int floor = citadelFloors.getOrDefault(sole, 0);
            int oldProgress = citadelProgress.getOrDefault(sole, floor);
            int progress = Math.max(floor, oldProgress) + 1;
            citadelProgress.put(sole, progress);

            for (int i = 0; i < citadelMilestones.size(); i++) {
                int milestone = citadelMilestones.get(i);
                if (oldProgress < milestone && progress >= milestone) {
                    citadelFloors.put(sole, milestone);
                    String teamName = citadelFactionNames.getOrDefault(sole, "Unknown");
                    ApexTheme.announceCitadelMilestone(teamName, i + 1, milestone);
                }
            }

            if (progress >= citadelWinSeconds) {
                citadelWinnerKey = sole;
                plugin.getKothManager().stopKoth();
                return;
            }

            kothStatus = KothStatus.ACTIVE;
            sendCitadelActionBars(playersInZone, keys);
        } else if (keys.size() > 1) {
            citadelControllerKey = null;
            kothStatus = KothStatus.CONTESTED;
            sendCitadelActionBars(playersInZone, keys);
        } else {
            citadelControllerKey = null;
            kothStatus = KothStatus.IDLE;
            sendCitadelActionBars(playersInZone, keys);
        }

        for (String key : new HashSet<>(citadelProgress.keySet())) {
            if (keys.contains(key)) continue;
            long lastOn = citadelLastOnMs.getOrDefault(key, 0L);
            if (now - lastOn < citadelBleedGraceMs) continue;
            int floor = citadelFloors.getOrDefault(key, 0);
            int progress = citadelProgress.getOrDefault(key, 0);
            if (progress > floor) {
                citadelProgress.put(key, progress - 1);
            }
        }

        timer = getCitadelTimeRemaining();
    }

    /**
     * Snap a team's progress to the highest unlocked milestone floor
     * (0 if below Milestone I).
     */
    private void applyCitadelFloor(String key) {
        if (key == null) return;
        int progress = citadelProgress.getOrDefault(key, 0);
        int floor = 0;
        for (int milestone : citadelMilestones) {
            if (progress >= milestone) floor = milestone;
        }
        int locked = citadelFloors.getOrDefault(key, 0);
        floor = Math.max(floor, locked);
        citadelFloors.put(key, floor);
        citadelProgress.put(key, floor);
    }

    private void sendCitadelActionBars(List<Player> playersInZone, Set<String> zoneKeys) {
        List<Player> audience = getActionBarAudience(regionName, playersInZone);
        if (audience.isEmpty()) return;

        if (zoneKeys.size() > 1) {
            String[] names = resolveContestingNames(playersInZone, 2);
            sendActionBarToPlayers(audience, ApexTheme.barCitadelContested(names[0], names[1]));
            return;
        }

        if (zoneKeys.size() == 1) {
            String holder = zoneKeys.iterator().next();
            String holderName = citadelFactionNames.getOrDefault(holder, "Unknown");
            int progress = citadelProgress.getOrDefault(holder, 0);
            Set<UUID> inZone = new HashSet<>();
            for (Player p : playersInZone) inZone.add(p.getUniqueId());

            Map<Player, String> bars = new LinkedHashMap<>();
            for (Player viewer : audience) {
                String viewerKey = factionKey(viewer);
                if (!inZone.contains(viewer.getUniqueId())) {
                    bars.put(viewer, ApexTheme.barCitadelEnemyHolding(holderName, progress));
                } else if (viewerKey.equals(holder)) {
                    bars.put(viewer, ApexTheme.barCitadelHolding(holderName, progress));
                } else {
                    bars.put(viewer, ApexTheme.barCitadelEnemyHolding(holderName, progress));
                }
            }
            publishActionBars(bars);
            return;
        }

        sendActionBarToPlayers(audience, ApexTheme.barCitadelOpen());
    }

    // -----------------------------------------------------------------------
    // STANDARD KOTH TICK — capture = consecutive hold
    // -----------------------------------------------------------------------
    private void tickStandard() {
        // Auto-cancel if nobody completes a capture within the timeout (default 55m).
        standardElapsedSeconds++;
        int cancelMinutes = type == KothType.CLASH
                ? plugin.getConfig().getInt("koth.clash-auto-cancel-minutes", 15)
                : plugin.getConfig().getInt("koth.auto-cancel-minutes", 55);
        int cancelSeconds = cancelMinutes * 60;
        if (cancelSeconds > 0 && standardElapsedSeconds >= cancelSeconds && standardCaptureWinnerKey == null) {
            if (type == KothType.CLASH) {
                ApexTheme.announceClashCancelled(displayName, cancelMinutes);
            } else {
                ApexTheme.announceKothCancelled(displayName, cancelMinutes);
            }
            plugin.getKothManager().stopKoth();
            return;
        }

        // Safety: streak already met but a previous stopKoth failed to finish.
        if (capStreakSeconds >= maxTime) {
            completeStandardCapture(currentStandardTimeKey());
            return;
        }

        List<Player> playersInZone = getPlayersInZone();
        recordObjectivePresence(playersInZone);
        Set<String> entitiesInZone = buildEntitySet(playersInZone);

        if (entitiesInZone.isEmpty()) {
            if (cappingId != null) {
                int emptyGrace = Math.max(0, plugin.getConfig().getInt("koth.empty-grace-seconds", 3));
                emptyCapTicks++;
                kothStatus = emptyGrace > 0 ? KothStatus.GRACE : KothStatus.IDLE;
                if (emptyCapTicks >= emptyGrace) {
                    resetCapData();
                } else {
                    sendStandardGraceBars();
                }
            } else {
                kothStatus = KothStatus.IDLE;
            }
            return;
        }

        emptyCapTicks = 0;

        if (entitiesInZone.size() > 1) {
            kothStatus = KothStatus.CONTESTED;
            sendStandardContestedBars(playersInZone);
            return;
        }
        String currentEntityId = entitiesInZone.iterator().next();

        if (cappingId == null || !cappingId.equals(currentEntityId)) {
            cappingId = currentEntityId;
            dominantPlayer = playersInZone.get(0);
            cappingClan = plugin.getClanManager().getClanByPlayer(dominantPlayer);
            cappingName = (cappingClan != null) ? cappingClan.getName() : dominantPlayer.getName();
            capStreakSeconds = 0;
            timer = maxTime;
            kothStatus = KothStatus.ACTIVE;
            maybeAnnounceCapActive();
            sendStandardActiveBars(playersInZone);
            return;
        }

        kothStatus = KothStatus.ACTIVE;
        if (!playersInZone.contains(dominantPlayer)) dominantPlayer = playersInZone.get(0);

        // Accumulate time held for leaderboard rewards (whole event, all cap sessions)
        String timeKey  = currentStandardTimeKey();
        if (timeKey == null) timeKey = "UNKNOWN";
        String timeName = (cappingClan != null) ? cappingClan.getName() : (dominantPlayer != null ? dominantPlayer.getName() : "Unknown");
        kothTimeHeld.merge(timeKey, 1, Integer::sum);
        kothClanNames.put(timeKey, timeName);
        kothRepresentatives.putIfAbsent(timeKey, dominantPlayer != null ? dominantPlayer.getUniqueId() : null);

        capStreakSeconds++;
        timer = Math.max(0, maxTime - capStreakSeconds);
        maybeAnnounceCapActive();
        sendStandardActiveBars(playersInZone);

        if (capStreakSeconds >= maxTime) {
            completeStandardCapture(timeKey);
        }
    }

    private String currentStandardTimeKey() {
        if (cappingClan != null) return cappingClan.getId();
        if (dominantPlayer != null) return "SOLO_" + dominantPlayer.getUniqueId().toString();
        if (cappingId != null && cappingId.startsWith("CLAN_") && cappingId.length() > 5) {
            return cappingId.substring(5);
        }
        if (cappingId != null && cappingId.startsWith("SOLO_")) return cappingId;
        return null;
    }

    /**
     * First uncontested hold broadcasts after a short delay. Same team hopping
     * in and out does not, and a second team cannot flood chat on a short cooldown.
     * Mirrors {@code HardpointEvent#maybeAnnounceSecured}.
     */
    private void maybeAnnounceCapActive() {
        if (cappingId == null) return;
        int delay = Math.max(0, plugin.getConfig().getInt("koth.cap-announce-delay-seconds", 3));
        if (capStreakSeconds < delay) return;
        if (cappingId.equals(lastCapAnnounceId)) {
            return;
        }
        long now = System.currentTimeMillis();
        long cooldown = Math.max(0L, plugin.getConfig().getLong("koth.cap-broadcast-cooldown-ms", 15_000L));
        if (cooldown > 0L && lastCapAnnounceMs > 0L && now - lastCapAnnounceMs < cooldown) {
            lastCapAnnounceId = cappingId;
            return;
        }
        lastCapAnnounceId = cappingId;
        lastCapAnnounceMs = now;
        if (type == KothType.CLASH) {
            ApexTheme.announceClashCapActive(cappingName, displayName);
        } else {
            ApexTheme.announceKothCapActive(cappingName, displayName);
        }
    }

    private void completeStandardCapture(String timeKey) {
        if (standardCaptureWinnerKey == null) {
            standardCaptureWinnerKey = timeKey != null ? timeKey : "UNKNOWN";
        }
        plugin.getKothManager().stopKoth();
    }

    // -----------------------------------------------------------------------
    // SHARED UTILITIES
    // -----------------------------------------------------------------------

    private void recordObjectivePresence(List<Player> playersInZone) {
        if (playersInZone == null) return;
        for (Player p : playersInZone) {
            if (p == null || !isValid(p)) continue;
            gg.theapex.core.utils.ContestPresence.tick(objectiveSeconds, p.getUniqueId());
        }
    }

    private int uniquePresent(Clan clan) {
        return gg.theapex.core.utils.ContestPresence.countClanMembers(
                objectiveSeconds, clan, gg.theapex.core.utils.ContestPresence.minSeconds(plugin));
    }

    private List<Player> getPlayersInZone() {
        return getPlayersInZone(regionName);
    }

    private List<Player> getPlayersInZone(String wgRegion) {
        List<Player> result = new ArrayList<>();
        if (wgRegion == null || wgRegion.isEmpty()) return result;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isValid(p)) continue;
            if (isInWgRegion(p, wgRegion)) {
                result.add(p);
            }
        }
        return result;
    }

    /** Players in the cap zone plus anyone within {@code koth.actionbar-nearby-blocks} of them. */
    private List<Player> getActionBarAudience(String wgRegion, List<Player> playersInZone) {
        if (playersInZone == null || playersInZone.isEmpty()) return Collections.emptyList();

        int nearby = plugin.getConfig().getInt("koth.actionbar-nearby-blocks", 48);
        if (nearby < 0) nearby = 0;

        LinkedHashMap<UUID, Player> audience = new LinkedHashMap<>();
        for (Player p : playersInZone) {
            audience.put(p.getUniqueId(), p);
        }

        if (nearby <= 0) {
            return new ArrayList<>(audience.values());
        }

        double nearbySq = (double) nearby * nearby;
        org.bukkit.World world = playersInZone.get(0).getWorld();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isValid(p) || audience.containsKey(p.getUniqueId())) continue;
            if (!p.getWorld().equals(world)) continue;
            for (Player anchor : playersInZone) {
                if (p.getLocation().distanceSquared(anchor.getLocation()) <= nearbySq) {
                    audience.put(p.getUniqueId(), p);
                    break;
                }
            }
        }

        Location regionCenter = getRegionCenter(world, wgRegion);
        if (regionCenter != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!isValid(p) || audience.containsKey(p.getUniqueId())) continue;
                if (!p.getWorld().equals(world)) continue;
                if (p.getLocation().distanceSquared(regionCenter) <= nearbySq) {
                    audience.put(p.getUniqueId(), p);
                }
            }
        }

        return new ArrayList<>(audience.values());
    }

    private Location getRegionCenter(org.bukkit.World world, String wgRegion) {
        return gg.theapex.core.utils.KothRegionUtil.centerOf(world, wgRegion);
    }

    /**
     * True while this event is RUNNING and the player stands on a live capture
     * zone (standard KoTH or Citadel). Used by
     * CapKnockbackListener to stop Punch/KB from launching defenders off points.
     */
    public boolean isOnLiveCap(Player player) {
        if (player == null || getState() != GameState.RUNNING) return false;
        try {
            return isInWgRegion(player, regionName);
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean isInWgRegion(Player player, String wgRegion) {
        RegionManager rm = WGBukkit.getRegionManager(player.getWorld());
        if (rm == null) return false;

        int x = player.getLocation().getBlockX();
        int y = player.getLocation().getBlockY();
        int z = player.getLocation().getBlockZ();

        ProtectedRegion region = rm.getRegion(wgRegion);
        if (region != null && region.contains(x, y, z)) {
            return true;
        }

        ApplicableRegionSet set = rm.getApplicableRegions(new Vector(x, y, z));
        if (set == null) return false;
        for (ProtectedRegion r : set) {
            if (r != null && r.getId().equalsIgnoreCase(wgRegion)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> buildEntitySet(List<Player> playersInZone) {
        Set<String> entities = new HashSet<>();
        for (Player p : playersInZone) {
            Clan c = plugin.getClanManager().getClanByPlayer(p);
            if (c != null) {
                entities.add("CLAN_" + c.getId());
            } else {
                entities.add("SOLO_" + p.getUniqueId().toString());
            }
        }
        return entities;
    }

    private void resetCapData() {
        this.capStreakSeconds = 0;
        this.timer = maxTime;
        this.emptyCapTicks = 0;
        this.cappingId = null;
        this.cappingName = "None";
        this.dominantPlayer = null;
        this.cappingClan = null;
        this.kothStatus = KothStatus.IDLE;
    }

    private boolean isValid(Player p) {
        if (p.isDead()) return false;
        if (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE) return false;
        if (p.hasMetadata("vanished")) return false;
        return true;
    }

    private String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private String formatTime(int seconds) {
        int s = Math.max(0, seconds);
        if (s >= 3600) return (s / 3600) + "h " + ((s % 3600) / 60) + "m";
        if (s >= 60) return (s / 60) + "m " + (s % 60) + "s";
        return s + "s";
    }

    private void sendStandardContestedBars(List<Player> playersInZone) {
        String[] names = resolveContestingNames(playersInZone, 2);
        String bar = ApexTheme.barKothContested(names[0], names[1]);
        sendActionBarToPlayers(getActionBarAudience(regionName, playersInZone), bar);
    }

    private void sendStandardActiveBars(List<Player> playersInZone) {
        List<Player> audience = getActionBarAudience(regionName, playersInZone);
        Set<UUID> inZone = new HashSet<>();
        for (Player p : playersInZone) inZone.add(p.getUniqueId());

        Map<Player, String> bars = new LinkedHashMap<>();
        for (Player viewer : audience) {
            bars.put(viewer, inZone.contains(viewer.getUniqueId())
                    ? resolveStandardBarForViewer(viewer)
                    : ApexTheme.barKothNeutralCapping(cappingName, timer));
        }
        publishActionBars(bars);
    }

    /** Off-cap grace: keep the remaining timer visible to anyone still near the hill. */
    private void sendStandardGraceBars() {
        Location center = resolveRegionCenter(regionName);
        if (center == null || cappingName == null) return;
        int nearby = plugin.getConfig().getInt("koth.actionbar-nearby-blocks", 48);
        if (nearby <= 0) return;
        double nearbySq = (double) nearby * nearby;
        List<Player> audience = new ArrayList<>();
        org.bukkit.World world = center.getWorld();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isValid(p) || !p.getWorld().equals(world)) continue;
            if (p.getLocation().distanceSquared(center) <= nearbySq) {
                audience.add(p);
            }
        }
        if (audience.isEmpty()) return;
        sendActionBarToPlayers(audience, ApexTheme.barKothNeutralCapping(cappingName, timer));
    }

    private String resolveStandardBarForViewer(Player viewer) {
        if (dominantPlayer != null && viewer.getUniqueId().equals(dominantPlayer.getUniqueId())) {
            return ApexTheme.barKothYouCapping(timer);
        }
        Clan viewerClan = plugin.getClanManager().getClanByPlayer(viewer);
        if (cappingClan != null && viewerClan != null && cappingClan.getId().equals(viewerClan.getId())) {
            return ApexTheme.barKothClanCapping(cappingName, timer);
        }
        return ApexTheme.barKothEnemyCapping(cappingName, timer);
    }

    private String factionKey(Player player) {
        Clan clan = plugin.getClanManager().getClanByPlayer(player);
        return clan != null ? "CLAN_" + clan.getId() : "SOLO_" + player.getUniqueId();
    }

    /** Up to {@code limit} distinct faction/player names contesting the zone. */
    private String[] resolveContestingNames(List<Player> playersInZone, int limit) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (Player p : playersInZone) {
            Clan c = plugin.getClanManager().getClanByPlayer(p);
            names.add(c != null ? c.getName() : p.getName());
            if (names.size() >= limit) break;
        }
        String[] result = new String[limit];
        int i = 0;
        for (String name : names) {
            result[i++] = name;
            if (i >= limit) break;
        }
        while (i < limit) result[i++] = "?";
        return result;
    }

    private void clearZoneActionBars() {
        List<Player> zonePlayers = getPlayersInZone(regionName);
        List<Player> audience = getActionBarAudience(regionName, zonePlayers);
        for (Player p : audience) {
            ActionBar.send(p, "");
        }
    }

    private void sendActionBarToPlayers(List<Player> players, String message) {
        if (players == null || players.isEmpty()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Player p : players) {
                if (p.isOnline()) ActionBar.send(p, message);
            }
        }, 1L);
    }

    private void publishActionBars(Map<Player, String> bars) {
        if (bars == null || bars.isEmpty()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Map.Entry<Player, String> e : bars.entrySet()) {
                Player p = e.getKey();
                if (p.isOnline()) ActionBar.send(p, e.getValue());
            }
        }, 1L);
    }

    // -----------------------------------------------------------------------
    // GETTERS
    // -----------------------------------------------------------------------
    public Clan getCapper() {
        if (type == KothType.CITADEL) return citadelCappingClan;
        return cappingClan;
    }
    public String getCapperName() {
        if (type == KothType.CITADEL) {
            if (citadelControllerKey == null) return "None";
            return citadelFactionNames.getOrDefault(citadelControllerKey, "None");
        }
        return cappingName;
    }
    public Player getKing() {
        if (type == KothType.CITADEL) return citadelDominantPlayer;
        return dominantPlayer;
    }
    /** Seconds remaining for the active capper to reach total-hold victory (0 when idle). */
    public int getTimer() { return timer; }
    /** Seconds held on the current uninterrupted cap. */
    public int getCapStreakSeconds() { return capStreakSeconds; }
    /** Current capper cumulative held seconds (total across all uncontested sessions). */
    public int getCurrentCapperTotalSeconds() {
        if (type == KothType.CITADEL || cappingId == null) return 0;
        String key = cappingClan != null ? cappingClan.getId()
                : (dominantPlayer != null ? "SOLO_" + dominantPlayer.getUniqueId() : null);
        if (key == null) return 0;
        return kothTimeHeld.getOrDefault(key, 0);
    }
    /** Current leader cumulative held seconds (best total among all clans/players). */
    public int getLeadingHoldSeconds() {
        if (type == KothType.CITADEL || kothTimeHeld.isEmpty()) return 0;
        return kothTimeHeld.values().stream().mapToInt(Integer::intValue).max().orElse(0);
    }
    public int getMaxTime() { return maxTime; }
    public String getRegionName() { return regionName; }
    public String getDisplayName() { return displayName; }
    public KothStatus getKothStatus() { return kothStatus; }
    public KothType getType() { return type; }

    // Citadel-specific getters for GUI/scoreboard
    public Map<String, Integer> getCitadelProgress()       { return citadelProgress; }
    public Map<String, String>  getCitadelFactionNames()   { return citadelFactionNames; }
    public int  getCitadelWinSeconds()                     { return citadelWinSeconds; }
    public int  getCitadelElapsedSeconds()                 { return citadelElapsedSeconds; }
    public int  getCitadelEventMaxSeconds()                { return citadelEventMaxSeconds; }
    /** Controller remaining to win, or event remaining when nobody holds. */
    public int  getCitadelTimeRemaining() {
        if (citadelControllerKey != null) {
            int progress = citadelProgress.getOrDefault(citadelControllerKey, 0);
            return Math.max(0, citadelWinSeconds - progress);
        }
        return Math.max(0, citadelEventMaxSeconds - citadelElapsedSeconds);
    }
    public String getCitadelControllerName() {
        if (citadelControllerKey == null) return "None";
        return citadelFactionNames.getOrDefault(citadelControllerKey, "None");
    }
    public String getCitadelControllerKey() { return citadelControllerKey; }
    public List<Integer> getCitadelMilestones() { return citadelMilestones; }

    // Standard KoTH leaderboard getters
    public Map<String, Integer> getKothTimeHeld() { return kothTimeHeld; }
    public Map<String, String> getKothClanNames() { return kothClanNames; }

    private int scaleEventReward(int base) {
        return WeekendRewardBoost.scaleInt(plugin, WeekendRewardBoost.EVENT_CFG, base);
    }

    private double scaleEventReward(double base) {
        return WeekendRewardBoost.scaleDouble(plugin, WeekendRewardBoost.EVENT_CFG, base);
    }

    private void awardScaledVanillaXp(Player player, String configPath) {
        int amount = plugin.getConfig().getInt(configPath, 0);
        VanillaXpUtil.awardFlat(plugin, player, scaleEventReward(amount));
    }
}
