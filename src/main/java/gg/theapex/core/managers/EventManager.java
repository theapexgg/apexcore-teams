package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.util.EventBonusLoot;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.events.*;
import gg.theapex.core.listeners.EventListener;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.utils.AbsorptionUtil;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ExperienceManager;
import gg.theapex.core.utils.TitleUtils;
import gg.theapex.core.utils.VanillaXpUtil;
import gg.theapex.core.utils.SpawnRegionUtil;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.potion.PotionEffect;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class EventManager {

    private static final int DEFAULT_WIN_MOBCOINS = 125;
    private static final double DEFAULT_MINIGAME_WIN_CLAN_POINTS = 25;
    /** Countdown marks that re-broadcast the join call (easy to miss the initial host message). */
    private static final int[] COUNTDOWN_JOIN_REMINDER_SECONDS = {60, 30};


    public static final class MinigameWinReward {
        public final double clanPoints;
        public final int mobCoins;

        public MinigameWinReward(double clanPoints, int mobCoins) {
            this.clanPoints = clanPoints;
            this.mobCoins = mobCoins;
        }

        public static final MinigameWinReward NONE = new MinigameWinReward(0, 0);
    }

    private final ApexCore plugin;
    private final File file;
    private FileConfiguration eventConfig;

    private GameEvent currentEvent;
    private boolean isRunning = false;
    private final Set<UUID> players = new HashSet<>();
    private final Set<UUID> spectators = new HashSet<>();

    private final Map<UUID, GameMode> previousGamemodes = new HashMap<>();
    private final Map<UUID, ItemStack[]> previousInventory = new HashMap<>();
    private final Map<UUID, ItemStack[]> previousArmor = new HashMap<>();
    /** Vanilla XP bar snapshot (total points). Restored on leave so events cannot wipe levels. */
    private final Map<UUID, Integer> previousExp = new HashMap<>();
    private final Map<UUID, Integer> pendingEventKeys = new HashMap<>();
    /** Death-screen leave: restore is deferred 1 tick while online. Cancelled on quit/disable. */
    private final Map<UUID, BukkitTask> pendingLeaveFinalizations = new HashMap<>();

    /**
     * Teams already credited Team Tokens / Team Points for the current event.
     * {@link #giveToken} runs once per winning player, so team minigames
     * (TDM, RedRover) would otherwise pay a team once per winner.
     * Cleared in {@link #hostEvent} and LMS start.
     */
    private final Set<String> eventTokenAwardedClans = new HashSet<>();
    private final Set<String> eventPointsAwardedClans = new HashSet<>();
    private final Set<UUID> skipNextRespawnKit = new HashSet<>();
    /**
     * After restoring a minigame stash, ignore the delayed spawn-kit apply
     * so a death-screen respawn cannot wipe PvP gear with a 247/default kit.
     */
    private final Map<UUID, Long> suppressRespawnKitUntilMs = new HashMap<>();
    private final Map<UUID, BukkitTask> spectatorExitHints = new HashMap<>();

    private long lastBroadcast = 0;

    private boolean autoScheduleEnabled = false;
    private int autoScheduleInterval = 60;
    private BukkitTask autoScheduleTask;
    private BukkitTask idleCancelTask;
    private BukkitTask lmsCountdownTask;

    /** LMS participants: gamemode snapshot only — inventory is never restored after LMS. */
    private final Set<UUID> lmsParticipants = new HashSet<>();

    /** Jail/ban: restorePlayer must not clear or profile-save after the stash was handed to jail. */
    private final Set<UUID> skipInventoryOnRestore = new HashSet<UUID>();

    /**
     * Same-tick minigame death sandbox. Event classes may {@code endEvent}/{@code leaveEvent}
     * at NORMAL before KillListener (HIGHEST). Stamp at LOWEST so KitPvP stats / KS stay out.
     */
    private final Set<UUID> sandboxedMinigameDeaths = ConcurrentHashMap.newKeySet();

    /** Wall-clock estimate for the next auto-scheduler tick (mini game queue). */
    private volatile long nextAutoScheduleEpochMs = 0L;

    /** Pre-picked mode for the next auto-scheduled minigame (exposed to placeholders). */
    private volatile String nextScheduledMinigameMode = null;

    private static final String[] ALL_MINIGAME_MODES = {
            "TDM", "FFA", "SUMO", "SPLEEF", "OITC", "BLOCKPARTY", "REDROVER", "RELIC", "HUNGERGAMES"
    };

    private static final int[] LMS_COUNTDOWN_MARKS = {60, 30, 15, 10, 5, 4, 3, 2, 1};

    public EventManager(ApexCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "events.yml");
        load();
    }

    public void load() {
        registerListener();
        loadLocations();
        loadScheduleSettings();
    }

    public void registerListener() {
        PluginManager pluginManager = plugin.getServer().getPluginManager();
        EventListener listener = new EventListener();
        pluginManager.registerEvents(listener, plugin);
    }

    private void loadScheduleSettings() {
        autoScheduleEnabled = eventConfig.getBoolean("auto-schedule.enabled", false);
        autoScheduleInterval = eventConfig.getInt("auto-schedule.interval", 60);
        startAutoScheduler();
    }

    public void saveScheduleSettings() {
        eventConfig.set("auto-schedule.enabled", autoScheduleEnabled);
        eventConfig.set("auto-schedule.interval", autoScheduleInterval);
        save();
    }

    public void toggleAutoScheduler() {
        autoScheduleEnabled = !autoScheduleEnabled;
        saveScheduleSettings();
        startAutoScheduler();
    }

    public void cycleScheduleInterval() {
        if (autoScheduleInterval == 15) autoScheduleInterval = 30;
        else if (autoScheduleInterval == 30) autoScheduleInterval = 60;
        else if (autoScheduleInterval == 60) autoScheduleInterval = 120;
        else autoScheduleInterval = 15;
        saveScheduleSettings();
        startAutoScheduler();
    }

    public boolean isAutoScheduleEnabled() { return autoScheduleEnabled; }
    public int getAutoScheduleInterval() { return autoScheduleInterval; }

    /**
     * Millis until the next {@link #hostRandomEvent()} attempt from the auto scheduler,
     * or {@link Long#MAX_VALUE} if auto scheduling is off.
     * {@code 0} when a lobby or match is already active ({@link #getCurrentEvent()} non-null).
     */
    public long getMillisUntilNextAutoMiniGame() {
        if (!autoScheduleEnabled) return Long.MAX_VALUE;
        if (currentEvent != null) return 0L;
        if (nextAutoScheduleEpochMs <= 0L) return Long.MAX_VALUE;
        return Math.max(0L, nextAutoScheduleEpochMs - System.currentTimeMillis());
    }

    /**
     * Label for the minigame row in {@code %apex_events_upcoming_*%} placeholders.
     * Uses the live event name when a lobby/match is active; otherwise the pre-picked next mode.
     */
    public String getScheduledMinigameDisplayName() {
        if (currentEvent != null) return currentEvent.getName();
        if (nextScheduledMinigameMode != null) return minigameModeDisplayName(nextScheduledMinigameMode);
        return "Minigame";
    }

    private void pickNextScheduledMinigame() {
        nextScheduledMinigameMode = pickRandomValidMode();
    }

    private String pickRandomValidMode() {
        List<String> validModes = new ArrayList<>();
        for (String mode : ALL_MINIGAME_MODES) {
            if (!getMaps(mode).isEmpty()) validModes.add(mode);
        }
        if (validModes.isEmpty()) return null;
        return validModes.get(ThreadLocalRandom.current().nextInt(validModes.size()));
    }

    private static String minigameModeDisplayName(String mode) {
        if (mode == null) return "Minigame";
        switch (mode.toUpperCase(Locale.ROOT)) {
            case "TDM": return "Team Deathmatch";
            case "FFA": return "Free For All";
            case "SUMO": return "Sumo";
            case "SPLEEF": return "Spleef";
            case "OITC": return "One In The Chamber";
            case "BLOCKPARTY": return "Block Party";
            case "REDROVER": return "Red Rover";
            case "RELIC": return "Relic";
            case "HUNGERGAMES": return "Hunger Games";
            case "LMS": return "Last Man Standing";
            default: return "Minigame";
        }
    }

    private GameEvent createMinigameEvent(String selectedMode, String selectedMap) {
        if (selectedMode == null || selectedMap == null) return null;
        switch (selectedMode.toUpperCase(Locale.ROOT)) {
            case "TDM": return new TDMEvent(plugin, this, selectedMap);
            case "FFA": return new FFAEvent(plugin, this, selectedMap);
            case "SUMO": return new SumoEvent(plugin, this, selectedMap);
            case "SPLEEF": return new SpleefEvent(plugin, this, selectedMap);
            case "OITC":
                return new OITCEvent(plugin, this, selectedMap,
                        plugin.getConfig().getInt("events.oitc.target_kills", 20));
            case "BLOCKPARTY": return new BlockPartyEvent(plugin, this, selectedMap);
            case "REDROVER": return new RedRoverEvent(plugin, this, selectedMap);
            case "RELIC": return new RelicEvent(plugin, this, selectedMap);
            case "HUNGERGAMES": return new HungerGamesEvent(plugin, this, selectedMap);
            default: return null;
        }
    }

    private void startAutoScheduler() {
        if (autoScheduleTask != null) {
            autoScheduleTask.cancel();
            autoScheduleTask = null;
        }
        nextAutoScheduleEpochMs = 0L;
        nextScheduledMinigameMode = null;
        if (!autoScheduleEnabled) return;

        final long periodTicks = autoScheduleInterval * 1200L;
        nextAutoScheduleEpochMs = System.currentTimeMillis() + periodTicks * 50L;
        pickNextScheduledMinigame();
        autoScheduleTask = new BukkitRunnable() {
            @Override
            public void run() {
                nextAutoScheduleEpochMs = System.currentTimeMillis() + periodTicks * 50L;
                hostRandomEvent();
            }
        }.runTaskTimer(plugin, periodTicks, periodTicks);
    }

    public void hostRandomEvent() {
        if (currentEvent != null || isRunning) return;
        if (!OnlinePopulation.allow(plugin, "MINIGAME")) return;

        String selectedMode = nextScheduledMinigameMode;
        if (selectedMode == null || getMaps(selectedMode).isEmpty()) {
            selectedMode = pickRandomValidMode();
        }

        if (selectedMode == null) {
            plugin.getLogger().warning("[EventManager] Auto-schedule could not host event: no maps configured.");
            return;
        }

        List<String> maps = getMaps(selectedMode);
        String selectedMap = maps.get(ThreadLocalRandom.current().nextInt(maps.size()));
        GameEvent event = createMinigameEvent(selectedMode, selectedMap);

        if (event != null) {
            String key = "events." + selectedMode.toLowerCase();
            event.setMinPlayers(plugin.getConfig().getInt(key + ".min_players", 2));
            event.setMaxPlayers(plugin.getConfig().getInt(key + ".max_players", 50));
            hostEvent(event);
            pickNextScheduledMinigame();
        }
    }

    public void startEvent(GameEvent event) {
        hostEvent(event);
        startEvent();
    }

    public void hostEvent(GameEvent event) {
        if (currentEvent != null) endEvent("Overridden");
        this.currentEvent = event;
        this.isRunning = false;
        this.players.clear();
        this.eventTokenAwardedClans.clear();
        this.eventPointsAwardedClans.clear();
        cancelIdleTask();

        // Auto-cancel after 3 minutes if nobody has joined
        idleCancelTask = new BukkitRunnable() {
            @Override public void run() {
                if (!isRunning && players.isEmpty() && currentEvent != null) {
                    endEvent("No players joined in time.");
                }
            }
        }.runTaskLater(plugin, 20L * 180);

        if (System.currentTimeMillis() - lastBroadcast < 1000) return;
        lastBroadcast = System.currentTimeMillis();

        String mapName = event.getMapName() == null ? "Global" : event.getMapName();
        int minP = event.getMinPlayers();
        int maxP = event.getMaxPlayers();

        // Centered stack — rewards teased in chat; exact amounts live in the hover. Click joins.
        StringBuilder hover = new StringBuilder();
        hover.append("&6&l").append(event.getName()).append("\n\n");
        hover.append("&7Event Details\n");
        hover.append("&8- &7Map: &f").append(mapName).append("\n");
        hover.append("&8- &7Players: &f").append(minP).append("&7-&f").append(maxP).append("\n");
        if (event instanceof RelicEvent) {
            hover.append("&8- &7Hold the Relic to score\n");
            hover.append("&8- &7Kill the holder to steal it\n");
        }
        hover.append("\n");
        hover.append(isTeamMinigame(event) ? "&7Team Rewards" : "&7Winner Rewards").append("\n");
        for (String bullet : formatHostRewardBullets(event)) {
            hover.append(bullet).append("\n");
        }
        hover.append("\n&aClick to join &8· &7Must be at spawn");

        BroadcastUtil.centeredStackInteractive(
                "&6&lMINIGAMES",
                hover.toString(),
                joinClickEvent(),
                "&7A minigame of &f" + event.getName() + " &7is starting soon.",
                formatHostRewardTease(event),
                "&a&nClick here to participate"
        );

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 2f, 2f);
        }
    }

    public boolean isServerLmsEvent() {
        return currentEvent instanceof LMSEvent;
    }

    public boolean isLmsCountdownActive() {
        return lmsCountdownTask != null;
    }

    /**
     * Starts the server-wide Last Man Standing event: warning countdown, then all online players
     * are enrolled with their own gear. Not part of the random minigame scheduler.
     *
     * @return null on success, or an error message if the start was blocked
     */
    public String startServerLms(String mapName) {
        if (mapName == null || mapName.isEmpty()) {
            return "No LMS map selected.";
        }
        List<String> maps = getMaps("LMS");
        String resolvedMap = null;
        for (String m : maps) {
            if (m.equalsIgnoreCase(mapName)) {
                resolvedMap = m;
                break;
            }
        }
        if (resolvedMap == null) {
            return "LMS map '" + mapName + "' is not configured.";
        }
        if (currentEvent != null) {
            return "An event is already active.";
        }

        String blockReason = validateLmsStart();
        if (blockReason != null) return blockReason;

        if (Bukkit.getOnlinePlayers().size() < 2) {
            return "At least 2 players must be online to start LMS.";
        }

        LMSEvent event = new LMSEvent(plugin, this, resolvedMap);
        return beginLmsCountdown(event,
                "&7Map &f" + resolvedMap,
                "&7All online players teleport with &ftheir own gear",
                "&cDeath drops your inventory &8— &7last alive wins");
    }

    /**
     * Season-finale LMS centered on the host. Everyone teleports to the host after countdown.
     * No map name / events.yml setup required.
     *
     * @return null on success, or an error message if the start was blocked
     */
    public String startServerLmsAtHost(Player host) {
        if (host == null || !host.isOnline()) {
            return "Host player is required (stand in the LMS arena center).";
        }
        if (currentEvent != null) {
            return "An event is already active.";
        }

        String blockReason = validateLmsStart();
        if (blockReason != null) return blockReason;

        if (Bukkit.getOnlinePlayers().size() < 2) {
            return "At least 2 players must be online to start LMS.";
        }

        Location center = host.getLocation().clone();
        LMSEvent event = new LMSEvent(plugin, this, center);
        return beginLmsCountdown(event,
                "&7Centered on &f" + host.getName(),
                "&7Everyone teleports to the arena with &ftheir own gear",
                "&cDeath drops your inventory &8— &7last alive wins");
    }

    private String beginLmsCountdown(LMSEvent event, String... announceBody) {
        this.currentEvent = event;
        this.isRunning = false;
        this.players.clear();
        this.lmsParticipants.clear();
        this.eventTokenAwardedClans.clear();
        this.eventPointsAwardedClans.clear();
        cancelIdleTask();
        cancelLmsCountdown();

        int warningSeconds = plugin.getConfig().getInt("events.lms.warning-seconds", 60);
        StringBuilder hover = new StringBuilder("&6&lLast Man Standing\n\n");
        if (announceBody != null) {
            for (String line : announceBody) {
                if (line != null && !line.isEmpty()) {
                    hover.append(line).append("\n");
                }
            }
        }
        hover.append("\n&7Starting in &f").append(warningSeconds).append(" &7seconds.\n");
        hover.append("&8Prepare your loadout — death drops your inventory.");

        BroadcastUtil.centeredStackHover(
                "&6&lLast Man Standing",
                hover.toString(),
                "&eHas Begun",
                "&7Starting in &f" + warningSeconds + " &7seconds"
        );

        final int[] secondsLeft = {warningSeconds};
        lmsCountdownTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (currentEvent == null || !(currentEvent instanceof LMSEvent) || isRunning) {
                    cancelLmsCountdown();
                    return;
                }

                if (secondsLeft[0] <= 0) {
                    cancelLmsCountdown();
                    enrollAllOnlineForLms();
                    if (players.size() < 2) {
                        endEvent("Not enough players online.");
                        return;
                    }
                    startEvent();
                    return;
                }

                if (shouldAnnounceLmsCountdown(secondsLeft[0])) {
                    Bukkit.broadcastMessage(ChatUtil.color(
                            "&6&lLMS &8» &eStarting in &f" + formatCountdownTime(secondsLeft[0])
                                    + " &8— &7you will be teleported with your gear."));
                    playMinigameCountdownSound(secondsLeft[0]);
                }
                secondsLeft[0]--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        return null;
    }

    private static boolean shouldAnnounceLmsCountdown(int seconds) {
        for (int mark : LMS_COUNTDOWN_MARKS) {
            if (seconds == mark) return true;
        }
        return false;
    }

    private String validateLmsStart() {
        if (plugin.getDuelManager() != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (plugin.getDuelManager().isInDuel(p)) {
                    return "Cannot start LMS while duels are active.";
                }
            }
        }
        if (plugin.getTournamentManager() != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (plugin.getTournamentManager().isInTournament(p)) {
                    return "Cannot start LMS while tournaments are active.";
                }
            }
        }
        return null;
    }

    private void enrollAllOnlineForLms() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID uuid = p.getUniqueId();
            if (players.contains(uuid)) continue;

            lmsParticipants.add(uuid);
            savePreviousGamemodeOnly(p);
            players.add(uuid);

            if (plugin.getCombatManager() != null) {
                plugin.getCombatManager().clearTag(p);
            }
            if (plugin.getCompetitiveQuestManager() != null) {
                plugin.getCompetitiveQuestManager().addProgress(p, QuestType.PARTICIPATE_EVENTS, 1);
            }
        }
    }

    private void cancelLmsCountdown() {
        if (lmsCountdownTask != null) {
            lmsCountdownTask.cancel();
            lmsCountdownTask = null;
        }
    }

    public void startEvent() {
        if (currentEvent == null || isRunning) return;
        cancelIdleTask();
        cancelLmsCountdown();
        this.isRunning = true;
        if (currentEvent instanceof LMSEvent) {
            announceLmsStarting();
        } else {
            announceMinigameStarting();
        }
        plugin.getLogger().info("[EventManager] Starting event " + currentEvent.getName() + " on map " + currentEvent.getMapName());
        // LMS is own-gear — leave Strength / Speed / gapple hearts on. Minigames still strip.
        if (!(currentEvent instanceof LMSEvent)) {
            for (UUID uuid : new HashSet<UUID>(players)) {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null) stripEffectsForEventEntry(p);
            }
        }
        currentEvent.onStart();
        if (plugin.getAnalyticsManager() != null) {
            plugin.getAnalyticsManager().recordEventStart();
        }

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!isRunning || currentEvent == null) {
                    this.cancel();
                    return;
                }
                try {
                    currentEvent.tick();
                } catch (Exception e) {
                    plugin.getLogger().severe("[EventManager] Event tick failed for " + currentEvent.getName() + ": " + e.getMessage());
                    e.printStackTrace();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void cancelIdleTask() {
        if (idleCancelTask != null) {
            idleCancelTask.cancel();
            idleCancelTask = null;
        }
    }

    public void endEvent(String reason) {
        endEvent(reason, false);
    }

    public void endEvent(String reason, boolean shuttingDown) {
        cancelIdleTask();
        cancelLmsCountdown();
        if (currentEvent == null) {
            if (shuttingDown) flushStashesOnShutdown();
            return;
        }
        String name = currentEvent.getName();
        boolean restoreAnonymousIdentity = currentEvent.hideClanIdentity();

        try { currentEvent.onStop(); } catch (Exception ignored) {}
        this.currentEvent = null;
        this.isRunning = false;

        // Restore HCF nametags / clan GPS after solo anonymous matches.
        // Must run after isRunning is cleared so hidesClanIdentity is false.
        if (restoreAnonymousIdentity) {
            gg.theapex.core.hooks.LunarNametagHook.refreshAll();
            gg.theapex.core.hooks.LunarNametagHook.refreshAllClanTeams();
        }

        boolean cancelled = isMinigameCancellationReason(reason);
        if (!cancelled && plugin.getMobCoinManager() != null) {
            int participationReward = plugin.getConfig().getInt("mobcoins.event-participation-reward", 5);
            if (participationReward > 0) {
                for (UUID uuid : new HashSet<>(players)) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null && p.isOnline()) {
                        plugin.getMobCoinManager().awardEventParticipationMobCoins(p);
                    }
                }
            }
        }

        for (UUID uuid : new HashSet<>(players)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) leaveEvent(p, shuttingDown);
        }
        for (UUID uuid : new HashSet<>(spectators)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) stopSpectating(p);
        }
        cancelAllSpectatorExitHints();

        players.clear();
        spectators.clear();
        lmsParticipants.clear();
        if (shuttingDown) flushStashesOnShutdown();
        stopScheduler();

        if (cancelled) {
            announceMinigameCancelled(name, reason);
            return;
        }

        BroadcastUtil.inline("&e" + name + " &7has ended. &8(" + reason + "&8)");
    }

    /** Server-wide countdown tick — e.g. {@code STARTS IN 1 MINUTE}. */
    public void announceMinigameCountdown(int secondsLeft) {
        if (isCountdownJoinReminder(secondsLeft)) {
            int current = players.size();
            int max = currentEvent != null ? currentEvent.getMaxPlayers() : 100;
            Bukkit.broadcastMessage("");
            Bukkit.broadcastMessage(ChatUtil.color("  &6&lMINIGAME &8» &eStarts in " + formatCountdownTime(secondsLeft)));
            Bukkit.broadcastMessage(ChatUtil.color("  &7Lobby &f" + current + "&7/&f" + max + " &7players"));
            sendJoinCtaLine();
            Bukkit.broadcastMessage("");
        } else {
            ApexTheme.line("&6&lMINIGAME &8» &e&lSTARTS IN " + formatCountdownTime(secondsLeft));
        }
        playMinigameCountdownSound(secondsLeft);
    }

    private static ClickEvent joinClickEvent() {
        return new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/event join");
    }

    private static void sendJoinCtaLine() {
        TextComponent line = new TextComponent(ChatUtil.color("  &a&nClick here to participate"));
        line.setClickEvent(joinClickEvent());
        line.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color("&aJoin the lobby\n&8* &7Must be at &fspawn")).create()));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.spigot().sendMessage(line);
        }
        Bukkit.getConsoleSender().sendMessage(line.toLegacyText());
    }

    /** Server-wide when lobby countdown stops but the mini game stays open. */
    public void announceMinigameCountdownCancelled(String detail) {
        BroadcastUtil.centeredStack("&c&lMINIGAME", "&7" + detail);
    }

    /** Server-wide cancellation block when the lobby expires or is fully cancelled. */
    public void announceMinigameCancelled(String eventName, String detail) {
        BroadcastUtil.centeredStack(
                "&c&lMINIGAME",
                "&f" + eventName + " &7was cancelled.",
                "&7" + formatCancellationDetail(detail)
        );
    }

    /** Server-wide message when the match actually begins. */
    public void announceMinigameStarting() {
        if (currentEvent == null) return;
        String mapName = currentEvent.getMapName() == null ? "Global" : currentEvent.getMapName();
        BroadcastUtil.centeredStack(
                "&6&lMINIGAME",
                "&f" + currentEvent.getName() + " &7is starting on &f" + mapName + "&7."
        );
    }

    /** Server-wide message when the LMS warzone begins. */
    public void announceLmsStarting() {
        BroadcastUtil.inlineChannel("LMS", "&aStarting &8· &7own loadout, real drops");
    }

    /** Lobby-only chat for players already in the queue. */
    public void broadcastToLobby(String msg) {
        for (UUID uuid : players) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.sendMessage(ChatUtil.color(msg));
        }
    }

    /** @deprecated Use {@link #broadcastToLobby(String)} — name was misleading (not server-wide). */
    public void broadcast(String msg) {
        broadcastToLobby(msg);
    }

    private static String formatCountdownTime(int seconds) {
        if (seconds >= 60 && seconds % 60 == 0) {
            int minutes = seconds / 60;
            return minutes + (minutes == 1 ? " MINUTE" : " MINUTES");
        }
        return seconds + (seconds == 1 ? " SECOND" : " SECONDS");
    }

    private static String formatCancellationDetail(String reason) {
        if (reason == null) return "The mini game was cancelled.";
        if ("No players joined in time.".equals(reason)) {
            return "Not enough players joined — the mini game was cancelled.";
        }
        return reason;
    }

    private static boolean isMinigameCancellationReason(String reason) {
        return "No players joined in time.".equals(reason);
    }

    private static boolean isCountdownJoinReminder(int seconds) {
        for (int mark : COUNTDOWN_JOIN_REMINDER_SECONDS) {
            if (seconds == mark) return true;
        }
        return false;
    }

    private void playMinigameCountdownSound(int secondsLeft) {
        Sound sound = secondsLeft <= 5 ? Sound.NOTE_PLING : Sound.NOTE_STICKS;
        float pitch = secondsLeft <= 5 ? 1.2f : 0.8f + (0.4f * Math.min(1f, secondsLeft / 60f));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), sound, 0.6f, pitch);
        }
    }

    public void joinEvent(Player p) {
        if (currentEvent == null) { p.sendMessage(ChatUtil.color("&c&l! &7No mini game running.")); return; }
        if (currentEvent instanceof LMSEvent) {
            if (isLmsCountdownActive()) {
                p.sendMessage(ChatUtil.color("&6&lLMS &8» &7You will be teleported automatically when the countdown ends."));
            } else {
                p.sendMessage(ChatUtil.color("&6&lLMS &8» &7This is a server-wide event — manual join is disabled."));
            }
            return;
        }
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isInTournament(p)) {
            p.sendMessage(ChatUtil.color("&c&l! &7You cannot join a mini game while in a tournament."));
            return;
        }
        if (plugin.getWagerManager() != null && plugin.getWagerManager().isInWager(p)) {
            p.sendMessage(ChatUtil.color("&c&l! &7You cannot join a mini game during Ranked."));
            return;
        }
        if (plugin.getSeriesManager() != null && plugin.getSeriesManager().isInSeries(p)) {
            p.sendMessage(ChatUtil.color("&c&l! &7You cannot join a mini game mid-series."));
            return;
        }
        if (players.contains(p.getUniqueId())) { p.sendMessage(ChatUtil.color("&c&l! &7Already joined.")); return; }
        if (players.size() >= currentEvent.getMaxPlayers()) { p.sendMessage(ChatUtil.color("&c&l! &7This mini game lobby is full.")); return; }
        if (isRunning) { p.sendMessage(ChatUtil.color("&c&l! &7Match in progress.")); return; }
        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
            p.sendMessage(ChatUtil.color("&6&lMINIGAME &8» &cYou cannot join while in combat."));
            return;
        }
        if (!SpawnRegionUtil.isInSpawn(p)) {
            p.sendMessage(ChatUtil.color("&6&lMINIGAME &8» &cYou must be at spawn to join a mini game."));
            return;
        }

        if (players.isEmpty()) cancelIdleTask();
        savePreviousState(p);
        players.add(p.getUniqueId());

        p.setGameMode(GameMode.SURVIVAL);
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.setHealth(20);
        p.setFoodLevel(20);
        stripEffectsForEventEntry(p);

        String map = currentEvent.getMapName();
        if (map != null) {
            String modeKey = "tdm";
            String name = currentEvent.getName().toLowerCase();

            if (name.contains("sumo")) modeKey = "sumo";
            else if (name.contains("free")) modeKey = "ffa";
            else if (name.contains("spleef")) modeKey = "spleef";
            else if (name.contains("party")) modeKey = "blockparty";
            else if (name.contains("chamber") || name.contains("oitc")) modeKey = "oitc";
            else if (name.contains("parkour")) modeKey = "parkour";
            else if (name.contains("rover")) modeKey = "redrover";
            else if (name.contains("hunger")) modeKey = "hungergames";
            else if (name.contains("relic")) modeKey = "relic";
            else if (name.contains("last man") || name.contains("standing")) modeKey = "lms";

            Location dest = null;
            if (currentEvent instanceof HungerGamesEvent) {
                dest = ((HungerGamesEvent) currentEvent).seatOnJoinPad(p);
            }
            if (dest == null) {
                dest = getLocation(modeKey, map, "lobby");
                if (dest == null) dest = getLocation("lobby", "main", "spawn");
                if (dest != null) dest = dest.clone().add(0, 1, 0);
            }
            if (dest != null) p.teleport(dest);
        }

        if (currentEvent instanceof HungerGamesEvent) {
            p.sendMessage(ChatUtil.color("&6&lHUNGER GAMES &8» &aYou joined. &7Hold your pad."));
        } else if (currentEvent instanceof RelicEvent) {
            RelicEvent relic = (RelicEvent) currentEvent;
            p.sendMessage(ChatUtil.color("&6&lRELIC &8» &aYou joined. &7Hold the nether star to score. First to &e"
                    + relic.getTargetSeconds() + "s&7."));
        } else {
            p.sendMessage(ChatUtil.color("&6&lMINIGAME &8» &aYou joined the lobby!"));
        }
        plugin.getQueueManager().onPlayerJoin(p);
        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(p, QuestType.PARTICIPATE_EVENTS, 1);
        }
    }

    public void leaveEvent(Player p) {
        leaveEvent(p, false);
    }

    /**
     * Quit / disable must restore the PvP stash on this tick so {@code player.dat}
     * and {@code saveInventoryToData} persist real gear, not the empty event kit.
     * Online death-screen leaves still defer 1 tick so respawn cannot wipe the restore.
     */
    public void leaveEvent(Player p, boolean disconnecting) {
        if (!players.contains(p.getUniqueId())) return;

        if (!disconnecting && isServerLmsEvent() && isRunning && !p.hasPermission("apex.admin")) {
            p.sendMessage(ChatUtil.color("&6&lLMS &8» &cYou cannot leave the Season Finale."));
            return;
        }

        stopSpectatorExitHint(p.getUniqueId());

        if (currentEvent instanceof HungerGamesEvent) {
            ((HungerGamesEvent) currentEvent).vacateJoinPad(p);
        }
        boolean wasAnonymous = hidesClanIdentity(p);
        if (currentEvent != null && isRunning) currentEvent.onPlayerQuit(p);

        players.remove(p.getUniqueId());
        cancelPendingLeaveFinalization(p.getUniqueId());

        // Clan GPS / nametags restore only after the player leaves the roster.
        if (wasAnonymous) {
            gg.theapex.core.hooks.LunarNametagHook.refreshAllClanTeams();
            if (p.isOnline()) refreshIdentity(p);
        }

        // If event ends while the player is on a death screen, restoring right now can be lost
        // on the actual respawn tick. Defer finalization by 1 tick and skip respawn auto-kit once.
        // Never delay across disconnect/disable — the player (and player.dat save) is already leaving.
        if (p.isDead() && !disconnecting) {
            skipNextRespawnKit.add(p.getUniqueId());
            p.spigot().respawn();
            BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override
                public void run() {
                    pendingLeaveFinalizations.remove(p.getUniqueId());
                    if (!p.isOnline()) return;
                    finalizeLeaveEvent(p, false);
                }
            }, 1L);
            pendingLeaveFinalizations.put(p.getUniqueId(), task);
            return;
        }

        finalizeLeaveEvent(p, disconnecting);
    }

    /**
     * Called from {@code PlayerQuitEvent} at LOWEST so the stash is on the live
     * inventory before {@link gg.theapex.core.listeners.JoinListener} saves to Mongo.
     */
    public void onPlayerDisconnect(Player p) {
        if (p == null) return;
        cancelPendingLeaveFinalization(p.getUniqueId());
        if (isPlayerInEvent(p)) {
            leaveEvent(p, true);
            return;
        }
        if (isSpectating(p)) {
            stopSpectating(p);
            return;
        }
        if (hasStashedInventory(p.getUniqueId())) {
            restorePlayer(p);
        }
    }

    private void finalizeLeaveEvent(Player p, boolean disconnecting) {
        if (plugin.getCombatManager() != null) {
            plugin.getCombatManager().clearTag(p);
            plugin.getCombatManager().allowNextTeleport(p);
        }
        restorePlayer(p);
        if (plugin.getQueueManager() != null) {
            plugin.getQueueManager().onPlayerLeave(p);
        }
        if (disconnecting) return;

        // Guarantee we never restore a SPECTATOR gamemode back to the world
        if (p.getGameMode() == GameMode.SPECTATOR) {
            p.setGameMode(GameMode.SURVIVAL);
        }
        clearMinigameSpectator(p);
        groundAfterMinigame(p);

        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.setFireTicks(0);

        Location spawn = getSpawn();
        if (spawn != null) p.teleport(spawn);
        else p.teleport(p.getWorld().getSpawnLocation());

        givePendingEventKeys(p);
        reassertSurvivalAfterLeave(p);
        refreshIdentity(p);
    }

    private void cancelPendingLeaveFinalization(UUID uuid) {
        BukkitTask task = pendingLeaveFinalizations.remove(uuid);
        if (task != null) task.cancel();
    }

    /** Restore leftover RAM stashes before plugin unload so autosave cannot persist an event kit. */
    private void flushStashesOnShutdown() {
        for (BukkitTask task : new ArrayList<BukkitTask>(pendingLeaveFinalizations.values())) {
            if (task != null) task.cancel();
        }
        pendingLeaveFinalizations.clear();
        Set<UUID> leftover = new HashSet<UUID>();
        leftover.addAll(previousInventory.keySet());
        leftover.addAll(previousArmor.keySet());
        leftover.addAll(previousGamemodes.keySet());
        leftover.addAll(previousExp.keySet());
        for (UUID uuid : leftover) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                restorePlayer(p);
            } else {
                previousInventory.remove(uuid);
                previousArmor.remove(uuid);
                previousGamemodes.remove(uuid);
                previousExp.remove(uuid);
            }
        }
    }


    public void startSpectating(Player p, Player target) {
        if (currentEvent == null || !isRunning) { p.sendMessage(ChatUtil.color("&c&l! &7No match active.")); return; }
        if (isPlayerInEvent(p)) { p.sendMessage(ChatUtil.color("&c&l! &7You are playing!")); return; }

        // Only allow spectating from spawn so players cannot use spectate to bypass world restrictions.
        Location spawn = getSpawn();
        if (spawn != null) {
            double dist = p.getLocation().distanceSquared(spawn);
            if (dist > 2500) { // 50 block radius
                p.sendMessage(ChatUtil.color("&c&l! &7You must be at spawn to spectate."));
                return;
            }
        }

        savePreviousState(p);
        spectators.add(p.getUniqueId());
        stripEffectsForEventEntry(p);
        p.setGameMode(GameMode.SPECTATOR);
        p.teleport(target.getLocation());
        if (currentEvent instanceof HungerGamesEvent) {
            ((HungerGamesEvent) currentEvent).attachWorldBorder(p);
        }
        p.sendMessage(ChatUtil.color("&6&lSPECTATE &8» &7Watching &f" + target.getName() + "&7."));
        offerSpectatorExit(p, false);
    }

    public void stopSpectating(Player p) {
        stopSpectating(p, true);
    }

    private void stopSpectating(Player p, boolean teleportToSpawn) {
        if (!spectators.contains(p.getUniqueId())) return;
        spectators.remove(p.getUniqueId());
        stopSpectatorExitHint(p.getUniqueId());
        if (plugin.getCombatManager() != null) {
            plugin.getCombatManager().clearTag(p);
            plugin.getCombatManager().allowNextTeleport(p);
        }
        restorePlayer(p);
        clearMinigameSpectator(p);
        groundAfterMinigame(p);
        if (teleportToSpawn) {
            Location spawn = getSpawn();
            if (spawn != null) p.teleport(spawn);
            p.sendMessage(ChatUtil.color("&6&lSPECTATE &8» &7Stopped watching."));
        }
        if (currentEvent instanceof HungerGamesEvent) {
            ((HungerGamesEvent) currentEvent).detachWorldBorder(p);
        }
        reassertSurvivalAfterLeave(p);
    }

    /**
     * True while this player should stay in match spectate. Delayed FFA/TDM
     * respawn tasks must check this so {@code /spawn} cannot be overwritten
     * a tick later.
     */
    public boolean shouldKeepEventSpectator(Player p) {
        return p != null && p.isOnline() && isRunning && isPlayerInEvent(p);
    }

    /** Teleport + spectator + exit hint, or no-op if they already left. */
    public void applyEliminatedSpectator(Player p, Location spec) {
        if (!shouldKeepEventSpectator(p)) return;
        if (spec != null && spec.getWorld() != null) p.teleport(spec);
        p.setGameMode(GameMode.SPECTATOR);
        offerSpectatorExit(p, true);
    }

    /**
     * Strip leftover 1.8 spectator (fly + noclip). No-op if not spectating.
     */
    public void clearMinigameSpectator(Player p) {
        if (p == null || !p.isOnline()) return;
        if (p.getGameMode() != GameMode.SPECTATOR) return;
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        p.setFlying(false);
    }

    private void groundAfterMinigame(Player p) {
        if (p == null || !p.isOnline()) return;
        if (p.getGameMode() == GameMode.CREATIVE) return;
        p.setAllowFlight(false);
        p.setFlying(false);
    }

    /**
     * FFA/TDM schedule spectator 1 tick after respawn. If {@code /spawn} ran
     * on the respawn tick, that task would put them back — re-assert here.
     */
    private void reassertSurvivalAfterLeave(final Player p) {
        if (p == null) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            if (isPlayerInEvent(p) || isSpectating(p)) return;
            DuelManager dm = plugin.getDuelManager();
            if (dm != null && dm.isSpectating(p)) return;
            TournamentManager tm = plugin.getTournamentManager();
            if (tm != null && (tm.isSpectator(p) || tm.isMatchSpectator(p))) return;
            if (p.getGameMode() == GameMode.SPECTATOR) {
                clearMinigameSpectator(p);
            }
        }, 1L);
    }

    /**
     * External {@code /event spectate} watchers, plus anyone still in the match
     * as {@link GameMode#SPECTATOR} after being eliminated.
     */
    public boolean isPassiveSpectator(Player p) {
        if (p == null) return false;
        if (spectators.contains(p.getUniqueId())) return true;
        return isRunning && players.contains(p.getUniqueId()) && p.getGameMode() == GameMode.SPECTATOR;
    }

    /**
     * Leave spectator mode or the mini game. Returns {@code true} if the player left.
     */
    public boolean leaveSpectatorOrEvent(Player p) {
        if (p == null) return false;
        if (isSpectating(p)) {
            stopSpectating(p);
            return true;
        }
        if (!isPlayerInEvent(p)) return false;

        boolean wasSpectator = p.getGameMode() == GameMode.SPECTATOR;
        boolean matchLive = isRunning;
        leaveEvent(p);
        boolean left = !players.contains(p.getUniqueId());
        if (left && wasSpectator && matchLive) {
            p.sendMessage(ChatUtil.color("&6&lMINIGAME &8» &7Returned to spawn."));
        }
        return left;
    }

    /**
     * Chat buttons, title, and repeating action bar so eliminated players are not stuck
     * watching with no way out. Season Finale LMS stays locked in.
     */
    public void offerSpectatorExit(Player p, boolean eliminated) {
        if (p == null || !p.isOnline()) return;
        startSpectatorExitHint(p);
        if (!canLeaveSpectator(p)) {
            if (eliminated) {
                p.sendMessage(ChatUtil.color("&c&lELIMINATED &8» &7Watch the rest of the Season Finale."));
                TitleUtils.sendTitle(p, "&c&lELIMINATED", "&7Spectating until LMS ends", 5, 50, 10);
            }
            return;
        }

        if (eliminated) {
            p.sendMessage(ChatUtil.color("&c&lELIMINATED &8» &7You're spectating. Leave whenever:"));
            TitleUtils.sendTitle(p, "&c&lELIMINATED", "&7/leave  or  click below", 5, 50, 10);
        } else {
            p.sendMessage(ChatUtil.color("&7Leave anytime:"));
        }
        sendSpectatorExitButtons(p);
    }

    private boolean canLeaveSpectator(Player p) {
        return !(isServerLmsEvent() && isRunning && !p.hasPermission("apex.admin"));
    }

    private void sendSpectatorExitButtons(Player p) {
        TextComponent line = new TextComponent(ChatUtil.color("  "));

        TextComponent leave = new TextComponent(ChatUtil.color("&c&l[Leave]"));
        leave.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/leave"));
        leave.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color("&cReturn to spawn\n&7/event leave &8| &7/spawn &8| &7/leave")).create()));

        TextComponent stay = new TextComponent(ChatUtil.color("&a&l[Stay]"));
        stay.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color("&aKeep watching until the match ends")).create()));

        line.addExtra(leave);
        line.addExtra(new TextComponent(ChatUtil.color("  ")));
        line.addExtra(stay);
        p.spigot().sendMessage(line);
    }

    private void startSpectatorExitHint(final Player p) {
        final UUID uuid = p.getUniqueId();
        stopSpectatorExitHint(uuid);
        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                Player online = Bukkit.getPlayer(uuid);
                if (online == null || !online.isOnline() || !isPassiveSpectator(online)) {
                    spectatorExitHints.remove(uuid);
                    cancel();
                    return;
                }
                if (!canLeaveSpectator(online)) {
                    ActionBar.send(online, "&7Spectating &8| &cSeason Finale");
                    return;
                }
                ActionBar.send(online, "&7Spectating &8| &f/leave &7or &f/spawn &7to exit");
            }
        }.runTaskTimer(plugin, 20L, 80L);
        spectatorExitHints.put(uuid, task);
    }

    private void stopSpectatorExitHint(UUID uuid) {
        BukkitTask task = spectatorExitHints.remove(uuid);
        if (task != null) task.cancel();
    }

    private void cancelAllSpectatorExitHints() {
        for (BukkitTask task : spectatorExitHints.values()) {
            if (task != null) task.cancel();
        }
        spectatorExitHints.clear();
    }

    public void sendEventMessage(Player p, GameEvent e) {
        if (e != null) p.sendMessage(ChatUtil.color("&6&lMINIGAME &8» &7Current mini game: &e" + e.getName()));
    }

    private void savePreviousState(Player p) {
        // Guard: never overwrite a snapshot that hasn't been restored yet.
        // If the player somehow re-joins without leaving (e.g. rapid reconnect), keep the original snapshot.
        if (previousInventory.containsKey(p.getUniqueId())) return;

        previousGamemodes.put(p.getUniqueId(), p.getGameMode());
        previousExp.put(p.getUniqueId(), ExperienceManager.getTotalExperience(p));

        // Deep-clone every slot so lobby inventory.clear() cannot corrupt the snapshot.
        previousInventory.put(p.getUniqueId(), cloneItems(p.getInventory().getContents()));
        previousArmor.put(p.getUniqueId(), cloneItems(p.getInventory().getArmorContents()));
    }

    public void stopScheduler() { if (plugin.getQueueManager() != null) plugin.getQueueManager().resetQueue(); }

    public void setGlobalSpawn(Location loc) {
        File spawnFile = new File(plugin.getDataFolder(), "spawn.yml");
        YamlConfiguration c = YamlConfiguration.loadConfiguration(spawnFile);
        c.set("spawn.world", loc.getWorld().getName());
        c.set("spawn.x", loc.getX());
        c.set("spawn.y", loc.getY());
        c.set("spawn.z", loc.getZ());
        c.set("spawn.yaw", loc.getYaw());
        c.set("spawn.pitch", loc.getPitch());
        try { c.save(spawnFile); } catch (IOException e) { e.printStackTrace(); }
    }

    public Location getSpawn() {
        File spawnFile = new File(plugin.getDataFolder(), "spawn.yml");
        if (spawnFile.exists()) {
            YamlConfiguration c = YamlConfiguration.loadConfiguration(spawnFile);
            if (c.contains("spawn.world")) {
                org.bukkit.World world = Bukkit.getWorld(c.getString("spawn.world"));
                if (world != null) {
                    return new Location(world,
                            c.getDouble("spawn.x"), c.getDouble("spawn.y"), c.getDouble("spawn.z"),
                            (float) c.getDouble("spawn.yaw"), (float) c.getDouble("spawn.pitch"));
                }
            }
        }
        return (Bukkit.getWorld("world") != null) ? Bukkit.getWorld("world").getSpawnLocation() : null;
    }

    /**
     * Strip PvP buffs when entering a minigame lobby or spectator.
     * LMS keeps pots — that is a bring-your-own-gear fight.
     */
    public void stripEffectsForEventEntry(Player p) {
        if (p == null || !p.isOnline()) return;
        removeAllPotionEffects(p);
        p.setFireTicks(0);
        AbsorptionUtil.clearAbsorptionHearts(p);
        if (plugin.getItemManager() != null) {
            plugin.getItemManager().clearStimulantState(p.getUniqueId());
        }
        if (plugin.getCombatEnchantListener() != null) {
            plugin.getCombatEnchantListener().updatePassives(p);
        }
    }

    private void removeAllPotionEffects(Player p) {
        if (p == null) return;
        for (PotionEffect effect : new ArrayList<PotionEffect>(p.getActivePotionEffects())) {
            p.removePotionEffect(effect.getType());
        }
    }

    public void restorePlayer(Player p) {
        // Clear any active potion effects gained during the event (e.g. Strength from FFA/TDM kit)
        removeAllPotionEffects(p);
        if (plugin.getItemManager() != null) {
            plugin.getItemManager().clearStimulantState(p.getUniqueId());
        }
        if (previousGamemodes.containsKey(p.getUniqueId())) p.setGameMode(previousGamemodes.remove(p.getUniqueId()));

        Integer savedExp = previousExp.remove(p.getUniqueId());
        if (savedExp != null) {
            ExperienceManager.setTotalExperience(p, savedExp);
        }

        boolean jailSkipInv = skipInventoryOnRestore.remove(p.getUniqueId());
        boolean skipInventory = jailSkipInv || lmsParticipants.remove(p.getUniqueId());
        if (skipInventory) {
            previousInventory.remove(p.getUniqueId());
            previousArmor.remove(p.getUniqueId());
        } else {
            // Always strip the live (event) kit first. A missing stash used to
            // leave diamond FFA/TDM loot on the player after /spawn.
            p.closeInventory();
            p.setItemOnCursor(null);
            p.getInventory().clear();
            p.getInventory().setArmorContents(null);

            if (previousInventory.containsKey(p.getUniqueId())) {
                ItemStack[] saved = previousInventory.remove(p.getUniqueId());
                ItemStack[] restore = new ItemStack[saved.length];
                for (int i = 0; i < saved.length; i++) restore[i] = saved[i] != null ? saved[i].clone() : null;
                p.getInventory().setContents(restore);
            }
            if (previousArmor.containsKey(p.getUniqueId())) {
                ItemStack[] savedArmor = previousArmor.remove(p.getUniqueId());
                ItemStack[] restoreArmor = new ItemStack[savedArmor.length];
                for (int i = 0; i < savedArmor.length; i++) {
                    restoreArmor[i] = savedArmor[i] != null ? savedArmor[i].clone() : null;
                }
                p.getInventory().setArmorContents(restoreArmor);
            }
            // RespawnListener auto-kits 1 tick after PlayerRespawnEvent. If the match
            // ended on the death screen (or a client respawn packet raced endEvent),
            // that kit would clear this restore and leave a starter/247 loadout.
            suppressRespawnKit(p.getUniqueId(), 10);
        }
        p.updateInventory();
        if (!jailSkipInv && plugin.getPlayerDataManager() != null) {
            plugin.getPlayerDataManager().saveInventoryToData(p);
        }
    }

    public boolean hasStashedInventory(UUID uuid) {
        return uuid != null && previousInventory.containsKey(uuid);
    }

    /**
     * Persists the RAM PvP stash into player data instead of the live event kit.
     * LMS is excluded — live inventory is their real gear. Does not consume the stash.
     *
     * @return true if a stash was written (caller should skip live inventory)
     */
    public boolean persistStashedInventoryToData(Player p) {
        if (p == null) return false;
        UUID uuid = p.getUniqueId();
        if (lmsParticipants.contains(uuid)) return false;
        ItemStack[] inv = previousInventory.get(uuid);
        if (inv == null) return false;
        plugin.getPlayerDataManager().saveInventoryToData(p, inv, previousArmor.get(uuid));
        return true;
    }

    public ItemStack[] cloneStashedInventory(UUID uuid) {
        return cloneItems(previousInventory.get(uuid));
    }

    public ItemStack[] cloneStashedArmor(UUID uuid) {
        return cloneItems(previousArmor.get(uuid));
    }

    /**
     * Before jail: persist the pre-event PvP stash and force-leave.
     *
     * @return true if a stash was transferred (caller should skip the live-inventory snapshot)
     */
    public boolean preparePlayerForPunishment(UUID uuid, Player online) {
        if (uuid == null) return false;

        boolean transferred = persistEventStashToJail(uuid);

        Player p = online != null && online.isOnline() ? online : Bukkit.getPlayer(uuid);
        if (p == null || !p.isOnline()) {
            previousInventory.remove(uuid);
            previousArmor.remove(uuid);
            previousGamemodes.remove(uuid);
            previousExp.remove(uuid);
            lmsParticipants.remove(uuid);
            players.remove(uuid);
            spectators.remove(uuid);
            skipInventoryOnRestore.remove(uuid);
            return transferred;
        }

        cancelPendingLeaveFinalization(uuid);

        if (transferred) {
            skipInventoryOnRestore.add(uuid);
        }

        if (isPlayerInEvent(p)) {
            leaveEvent(p, true);
        } else if (isSpectating(p)) {
            stopSpectating(p, false);
        } else if (hasStashedInventory(uuid)
                || previousGamemodes.containsKey(uuid)
                || previousExp.containsKey(uuid)
                || skipInventoryOnRestore.contains(uuid)) {
            restorePlayer(p);
        } else {
            skipInventoryOnRestore.remove(uuid);
        }

        return transferred;
    }

    private boolean persistEventStashToJail(UUID uuid) {
        if (lmsParticipants.contains(uuid)) return false;
        ItemStack[] inv = previousInventory.get(uuid);
        ItemStack[] armor = previousArmor.get(uuid);
        if (inv == null && armor == null) return false;
        JailManager jail = plugin.getJailManager();
        if (jail == null) return false;
        jail.persistPreJailItems(uuid, inv, armor);
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            persistStashedInventoryToData(online);
        }
        previousInventory.remove(uuid);
        previousArmor.remove(uuid);
        return true;
    }

    private static ItemStack[] cloneItems(ItemStack[] original) {
        if (original == null) return null;
        ItemStack[] copy = new ItemStack[original.length];
        for (int i = 0; i < original.length; i++) {
            copy[i] = original[i] != null ? original[i].clone() : null;
        }
        return copy;
    }

    private void savePreviousGamemodeOnly(Player p) {
        if (!previousGamemodes.containsKey(p.getUniqueId())) {
            previousGamemodes.put(p.getUniqueId(), p.getGameMode());
        }
        if (!previousExp.containsKey(p.getUniqueId())) {
            previousExp.put(p.getUniqueId(), ExperienceManager.getTotalExperience(p));
        }
    }

    public void setLocation(String mode, String mapName, String type, Location loc) {
        String path = "locations." + mode.toLowerCase() + "." + mapName.toLowerCase() + "." + type.toLowerCase();
        eventConfig.set(path + ".world", loc.getWorld().getName());
        eventConfig.set(path + ".x", loc.getX());
        eventConfig.set(path + ".y", loc.getY());
        eventConfig.set(path + ".z", loc.getZ());
        eventConfig.set(path + ".yaw", loc.getYaw());
        eventConfig.set(path + ".pitch", loc.getPitch());
        save();
    }

    public Location getLocation(String mode, String mapName, String type) {
        String path = "locations." + mode.toLowerCase() + "." + mapName.toLowerCase() + "." + type.toLowerCase();
        if (!eventConfig.contains(path)) return null;
        String w = eventConfig.getString(path + ".world");
        if (w == null || Bukkit.getWorld(w) == null) return null;
        return new Location(Bukkit.getWorld(w),
                eventConfig.getDouble(path + ".x"), eventConfig.getDouble(path + ".y"), eventConfig.getDouble(path + ".z"),
                (float) eventConfig.getDouble(path + ".yaw"), (float) eventConfig.getDouble(path + ".pitch"));
    }

    public void removeMap(String mode, String mapName) {
        String path = "locations." + mode.toLowerCase() + "." + mapName.toLowerCase();
        eventConfig.set(path, null);
        save();
        loadLocations();
    }

    public void removeLocation(String mode, String mapName, String type) {
        String path = "locations." + mode.toLowerCase() + "." + mapName.toLowerCase() + "." + type.toLowerCase();
        eventConfig.set(path, null);
        save();
        loadLocations();
    }

    public List<String> getMaps(String mode) {
        List<String> maps = new ArrayList<>();
        if (eventConfig.contains("locations." + mode.toLowerCase())) {
            ConfigurationSection sec = eventConfig.getConfigurationSection("locations." + mode.toLowerCase());
            maps.addAll(sec.getKeys(false));
        }
        return maps;
    }

    /**
     * Gives the winner an Events Crate Key via CrateManager.
     * Falls back to a Nether Star if the crate system is unavailable.
     * Team Points are a once-per-team sprinkle on real minigames; contests
     * should call {@link #giveToken(Player, int, boolean)} with false.
     */
    public MinigameWinReward giveToken(Player p, int amount) {
        return giveToken(p, amount, true);
    }

    public MinigameWinReward giveToken(Player p, int amount, boolean awardTeamPoints) {
        if (amount <= 0 || p == null) return MinigameWinReward.NONE;
        plugin.getStatsManager().addStat(p.getUniqueId(), "tokens", amount);

        int scaledKeys = displayEventKeys(amount);
        double clanPointsDisplay = awardTeamPoints ? displayMinigameWinClanPoints() : 0;
        if (awardTeamPoints) {
            awardEventWinClanPoints(p);
        }

        int mobCoinsApplied = grantWinMobCoins(p, scaledKeys);

        awardEventWinTokens(p);

        VanillaXpUtil.awardFromConfig(plugin, p, "vanilla-xp.minigame-win");
        VanillaXpUtil.giveBottles(plugin, p, "minigame-win");

        if (players.contains(p.getUniqueId())) {
            pendingEventKeys.merge(p.getUniqueId(), scaledKeys, Integer::sum);
            return new MinigameWinReward(clanPointsDisplay, mobCoinsApplied);
        }

        giveEventKeysNow(p, scaledKeys);
        return new MinigameWinReward(clanPointsDisplay, mobCoinsApplied);
    }

    /**
     * Credits the winner's team with Team Tokens, at most once per team per event.
     * Solo winners with no team award nothing — tokens are a team currency.
     */
    private void awardEventWinTokens(Player winner) {
        if (winner == null || plugin.getTeamTokenManager() == null || plugin.getClanManager() == null) return;

        Clan clan = plugin.getClanManager().getClanByPlayer(winner);
        if (clan == null) return;
        if (!eventTokenAwardedClans.add(clan.getId())) return;

        String eventName = currentEvent != null ? currentEvent.getName() : "Event";
        plugin.getTeamTokenManager().awardFromConfig(clan, "event-win", winner.getName(), eventName + " win");
    }

    /** Once per team per match, same gate as Team Tokens. */
    private double awardEventWinClanPoints(Player winner) {
        if (winner == null || plugin.getClanManager() == null) return 0;
        Clan clan = plugin.getClanManager().getClanByPlayer(winner);
        if (clan == null) return 0;
        if (!eventPointsAwardedClans.add(clan.getId())) return 0;

        double base = displayMinigameWinClanPoints();
        if (base <= 0) return 0;
        return plugin.getClanManager().awardClanPoints(winner, base, true, false, "minigame-win");
    }

    private double displayMinigameWinClanPoints() {
        double base = plugin.getConfig().getDouble("clan-points.minigame-win", DEFAULT_MINIGAME_WIN_CLAN_POINTS);
        if (base <= 0) return 0;
        return WeekendRewardBoost.scaleDouble(plugin, WeekendRewardBoost.EVENT_CFG, base);
    }

    private int displayEventKeys(int baseKeys) {
        return WeekendRewardBoost.scaleInt(plugin, WeekendRewardBoost.EVENT_CFG, baseKeys);
    }

    private boolean isTeamMinigame(GameEvent event) {
        return event instanceof TDMEvent || event instanceof RedRoverEvent;
    }

    private List<String> formatHostRewardBullets(GameEvent event) {
        int keys = displayEventKeys(1);
        int mobCoins = plugin.getConfig().getInt("events.settings.win-mobcoins", DEFAULT_WIN_MOBCOINS) * keys;
        List<String> lines = formatWinRewardBullets(keys, displayMinigameWinClanPoints(), mobCoins);
        if (minigameBonusLootChancePercent() > 0) {
            lines.add("&8- &eRare shot at bonus loot");
        }
        return lines;
    }

    /** Short visible hook under the host punchline — exact amounts stay in the hover. */
    private String formatHostRewardTease(GameEvent event) {
        String who = isTeamMinigame(event) ? "&7Each winner takes " : "&7Winner takes ";
        int keys = displayEventKeys(1);
        String keyBit = keys > 1
                ? "&6×" + keys + " Event Keys"
                : "&6Event Keys";
        String tease = who + keyBit + "&7, &6MobCoins";
        double pts = displayMinigameWinClanPoints();
        if (pts > 0) {
            if (isTeamMinigame(event)) {
                tease = tease + "&7. Team &6+" + ClanManager.formatClanPoints(pts) + " Team Points";
            } else {
                tease = tease + "&7, &6" + ClanManager.formatClanPoints(pts) + " Team Points";
            }
        }
        return tease;
    }

    private double minigameBonusLootChancePercent() {
        return plugin.getConfig().getDouble("events.bonus-loot.minigame.p5u5-piece-chance-percent", 0)
                + plugin.getConfig().getDouble("events.bonus-loot.minigame.special-set-piece-chance-percent", 0);
    }

    private List<String> formatWinRewardBullets(int keys, MinigameWinReward reward, String... extraParts) {
        return formatWinRewardBullets(keys,
                reward != null ? reward.clanPoints : 0,
                reward != null ? reward.mobCoins : 0,
                extraParts);
    }

    private List<String> formatWinRewardBullets(int keys, double clanPointsApplied, int mobCoinsApplied, String... extraParts) {
        List<String> lines = new ArrayList<>();
        for (String part : extraParts) {
            if (part != null && !part.isEmpty()) {
                lines.add("&8- " + part);
            }
        }
        if (keys > 0) {
            lines.add("&8- &6×" + keys + (keys == 1 ? " Event Key" : " Event Keys"));
        }
        if (mobCoinsApplied > 0) {
            lines.add("&8- &6" + mobCoinsApplied + (mobCoinsApplied == 1 ? " MobCoin" : " MobCoins"));
        }
        if (clanPointsApplied > 0) {
            lines.add("&8- &6" + ClanManager.formatClanPoints(clanPointsApplied) + " Team Points");
        }
        return lines;
    }

    private int grantWinMobCoins(Player player, int keyAmount) {
        int base = plugin.getConfig().getInt("events.settings.win-mobcoins", DEFAULT_WIN_MOBCOINS);
        int payout = base * Math.max(1, keyAmount);
        if (payout <= 0 || plugin.getMobCoinManager() == null) return 0;

        int before = plugin.getPlayerDataManager().getMobCoins(player.getUniqueId());
        plugin.getMobCoinManager().addMobCoins(player, payout);
        int after = plugin.getPlayerDataManager().getMobCoins(player.getUniqueId());
        return Math.max(0, after - before);
    }

    /** Formats {@code ×N Event Key(s) + mobcoins} for win broadcasts. */
    public String formatWinRewardLine(int keys, MinigameWinReward reward, String... extraParts) {
        return formatWinRewardLine(keys,
                reward != null ? reward.clanPoints : 0,
                reward != null ? reward.mobCoins : 0,
                extraParts);
    }

    public String formatWinRewardLine(int keys, double clanPointsApplied, int mobCoinsApplied, String... extraParts) {
        int displayKeys = displayEventKeys(keys);
        StringBuilder sb = new StringBuilder("&7Reward: ");
        boolean first = true;
        for (String part : extraParts) {
            if (part == null || part.isEmpty()) continue;
            if (!first) sb.append(" &8+ ");
            sb.append(part);
            first = false;
        }
        if (displayKeys > 0) {
            if (!first) sb.append(" &8+ ");
            sb.append("&6×").append(displayKeys).append(displayKeys == 1 ? " Event Key" : " Event Keys");
            first = false;
        }
        if (mobCoinsApplied > 0) {
            if (!first) sb.append(" &8+ ");
            sb.append("&6").append(mobCoinsApplied).append(mobCoinsApplied == 1 ? " MobCoin" : " MobCoins");
            first = false;
        }
        if (clanPointsApplied > 0) {
            if (!first) sb.append(" &8+ ");
            sb.append("&6").append(ClanManager.formatClanPoints(clanPointsApplied)).append(" Team Points");
        }
        return sb.toString();
    }

    public String formatPerPlayerWinRewardLine(int keys, MinigameWinReward rewardPerPlayer) {
        return formatWinRewardLine(keys, rewardPerPlayer).replace("&7Reward:", "&7Each winner:");
    }

    /** Server-wide win announcement for solo minigame winners. */
    public void announceMinigameWinner(String headline, String detailLine, int keys, MinigameWinReward reward, String... extraRewardParts) {
        List<String> body = new ArrayList<>();
        if (detailLine != null && !detailLine.isEmpty()) body.add(detailLine);
        body.add(null);
        body.add("&7Reward");
        body.addAll(formatWinRewardBullets(displayEventKeys(keys), reward, extraRewardParts));
        ApexTheme.announce(headline, body.toArray(new String[0]));
    }

    /** Server-wide win announcement for team minigames (TDM, Red Rover, etc.). */
    public void announceTeamMinigameWin(String headline, String detailLine, int keysPerPlayer, MinigameWinReward rewardPerPlayer, String... extraBodyLines) {
        List<String> body = new ArrayList<>();
        if (detailLine != null && !detailLine.isEmpty()) body.add(detailLine);
        body.add(null);
        body.add("&7Each winner");
        body.addAll(formatWinRewardBullets(displayEventKeys(keysPerPlayer),
                0,
                rewardPerPlayer != null ? rewardPerPlayer.mobCoins : 0));
        if (rewardPerPlayer != null && rewardPerPlayer.clanPoints > 0) {
            body.add("&7Team");
            body.add("&8- &6" + ClanManager.formatClanPoints(rewardPerPlayer.clanPoints) + " Team Points");
        }
        boolean hasExtra = false;
        for (String line : extraBodyLines) {
            if (line != null && !line.isEmpty()) hasExtra = true;
        }
        if (hasExtra) {
            body.add(null);
            for (String line : extraBodyLines) {
                if (line != null && !line.isEmpty()) body.add(line);
            }
        }
        ApexTheme.announce(headline, body.toArray(new String[0]));
    }

    /** Queue event keys for an offline player; delivered when they next log in. */
    public void queuePendingKeys(UUID uuid, int amount) {
        if (amount <= 0) return;
        pendingEventKeys.merge(uuid, amount, Integer::sum);
    }

    /** Returns queued event keys without delivering them. */
    public int peekPendingEventKeys(UUID uuid) {
        if (uuid == null) return 0;
        Integer amount = pendingEventKeys.get(uuid);
        return amount != null ? amount : 0;
    }

    /** Discards queued event keys without delivering. Returns keys removed. */
    public int clearPendingEventKeys(UUID uuid) {
        if (uuid == null) return 0;
        Integer amount = pendingEventKeys.remove(uuid);
        return amount != null ? amount : 0;
    }

    /** Discards all queued event keys (map season reset). Returns total keys removed. */
    public int clearAllPendingEventKeys() {
        int total = 0;
        for (Integer amount : pendingEventKeys.values()) {
            if (amount != null) total += amount;
        }
        pendingEventKeys.clear();
        return total;
    }

    public void givePendingEventKeys(Player p) {
        Integer amount = pendingEventKeys.remove(p.getUniqueId());
        if (amount == null || amount <= 0) return;
        giveEventKeysNow(p, amount);
    }

    private void giveEventKeysNow(Player p, int amount) {
        if (plugin.getCrateManager() != null && plugin.getCrateManager().getCrate("event") != null) {
            plugin.getCrateManager().giveKey(p, "event", amount);
        } else {
            plugin.getLogger().warning("[EventManager] Missing event crate; using fallback token reward for " + p.getName());
            ItemStack token = new ItemStack(Material.NETHER_STAR, amount);
            ItemMeta meta = token.getItemMeta();
            meta.setDisplayName(ChatUtil.color("&6&lEvent Crate Key &8(Fallback)"));
            token.setItemMeta(meta);
            p.getInventory().addItem(token);
            p.sendMessage(ChatUtil.color("&6&lEVENT &8» &eReceived x" + amount + " Event Crate Key fallback."));
        }
        EventBonusLoot.rollMinigameWinBonus(plugin, p);
        WeekendRewardBoost.notifyEventBoostIfActive(p, plugin);
    }

    public void loadLocations() {
        if (!file.exists()) { try { file.createNewFile(); } catch (IOException ignored) {} }
        eventConfig = YamlConfiguration.loadConfiguration(file);
    }

    private void save() { try { eventConfig.save(file); } catch (IOException e) { e.printStackTrace(); } }
    public void broadcastJoinMessage() { if (currentEvent != null) hostEvent(currentEvent); }
    public boolean isEventRunning() { return isRunning; }

    /** Live Hunger Games match (not lobby). Switch snowballs / HG toys are allowed here. */
    public boolean isLiveHungerGames() {
        return isRunning && currentEvent instanceof HungerGamesEvent;
    }
    public GameEvent getCurrentEvent() { return currentEvent; }
    public Set<UUID> getPlayers() { return players; }
    public boolean isPlayerInEvent(Player p) { return players.contains(p.getUniqueId()); }
    public boolean isSpectating(Player p) { return spectators.contains(p.getUniqueId()); }

    /**
     * Stamp a death while the victim is still on the minigame roster so later listeners
     * (and a same-tick leave) still treat it as event-sandboxed.
     */
    public void markMinigameDeath(Player p) {
        if (p == null) return;
        final UUID uuid = p.getUniqueId();
        sandboxedMinigameDeaths.add(uuid);
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                sandboxedMinigameDeaths.remove(uuid);
            }
        }, 5L);
    }

    /** True for KitPvP sandbox: still in the roster, or this death was stamped as minigame. */
    public boolean isMinigameDeath(Player p) {
        return p != null && (isPlayerInEvent(p) || sandboxedMinigameDeaths.contains(p.getUniqueId()));
    }

    /**
     * True while a solo anonymous match (FFA / Hunger Games) is running and
     * {@code p} is still on the roster (alive or eliminated spectator).
     */
    public boolean hidesClanIdentity(Player p) {
        if (p == null || !isRunning || currentEvent == null) return false;
        if (!currentEvent.hideClanIdentity()) return false;
        return isPlayerInEvent(p);
    }

    /**
     * Pushes TAB + Lunar identity for one player after join/leave/end of an
     * anonymous match so clan tags restore without waiting for the Apollo timer.
     */
    public void refreshIdentity(Player p) {
        if (p == null || !p.isOnline()) return;
        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(p) : null;
        gg.theapex.core.hooks.NametagHook.update(p, clan);
        gg.theapex.core.hooks.LunarNametagHook.updateClanTeam(p);
    }

    /** Full Apollo + TAB refresh for every participant (and clan GPS for all). */
    public void refreshAnonymousIdentity() {
        gg.theapex.core.hooks.LunarNametagHook.refreshAll();
        gg.theapex.core.hooks.LunarNametagHook.refreshAllClanTeams();
        for (UUID uuid : new HashSet<UUID>(players)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) refreshIdentity(p);
        }
    }

    public boolean consumeSkipNextRespawnKit(UUID uuid) { return skipNextRespawnKit.remove(uuid); }

    public void markSkipNextRespawnKit(UUID uuid) { skipNextRespawnKit.add(uuid); }

    /**
     * Block {@code autoEquipRespawnKit} for {@code ticks} (50ms each).
     * Used after stash restore so a queued respawn kit cannot wipe PvP gear.
     */
    public void suppressRespawnKit(UUID uuid, int ticks) {
        if (uuid == null) return;
        long until = System.currentTimeMillis() + (long) Math.max(1, ticks) * 50L;
        Long existing = suppressRespawnKitUntilMs.get(uuid);
        if (existing != null && existing > until) return;
        suppressRespawnKitUntilMs.put(uuid, until);
    }

    public boolean shouldSuppressRespawnKit(UUID uuid) {
        if (uuid == null) return false;
        Long until = suppressRespawnKitUntilMs.get(uuid);
        if (until == null) return false;
        if (System.currentTimeMillis() >= until) {
            suppressRespawnKitUntilMs.remove(uuid);
            return false;
        }
        return true;
    }
}