package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.util.ContestDailyScheduler;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ContestPresence;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Server-wide Destroy The Core event.
 *
 * The configured block is never removed normally. Each completed block break
 * removes exactly one life, so the player must mine it for the full vanilla
 * break duration before dealing damage.
 *
 * Two cores can be claimed. Each start (clock or {@code /dtc start}) picks one
 * at random and will not repeat the last site while both are set.
 */
public class DTCManager implements Listener {

    public static final int SITE_COUNT = 2;
    private static final double ACTION_BAR_RANGE = 80.0D;

    private final ApexCore plugin;
    private final Map<UUID, Integer> damageByPlayer = new HashMap<>();
    private final Map<UUID, Integer> corePresenceSeconds = new HashMap<>();
    private final DtcSite[] sites = new DtcSite[SITE_COUNT + 1];

    private Location coreLocation;
    private Location eventSpawn;
    private Material coreMaterial = Material.OBSIDIAN;
    private byte coreData;
    private int activeSiteId;
    private int lastSiteId;
    private int maxHealth;
    private int health;
    private int regenIdleSeconds;
    private long lastHitAtMs;
    private boolean active;
    private BukkitTask statusTask;
    private BukkitTask restoreTask;
    private BukkitTask pendingStartTask;
    private long pendingStartAtMs;
    private int warningSeconds;
    private List<String> weekdayTimes = new ArrayList<String>();
    private List<String> weekendTimes = new ArrayList<String>();
    private ZoneId scheduleZone = ZoneId.of("Europe/Berlin");
    private ContestDailyScheduler dailyScheduler;
    private boolean siteLockedForPending;

    public DTCManager(ApexCore plugin) {
        this.plugin = plugin;
        reload();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void reload() {
        cancelPendingStart();
        FileConfiguration config = plugin.getConfig();
        this.maxHealth = Math.max(1,
                config.getInt("dtc.max-health", 250));
        this.regenIdleSeconds = Math.max(0,
                config.getInt("dtc.regen-idle-seconds", 27));
        this.warningSeconds = Math.max(0,
                config.getInt("dtc.warning-seconds", 180));
        this.scheduleZone = ContestDailyScheduler.parseZone(
                config.getString("dtc.timezone", "Europe/Berlin"));
        this.weekdayTimes = copyTimes(config.getStringList("dtc.schedule-weekday"));
        if (this.weekdayTimes.isEmpty()) {
            this.weekdayTimes = copyTimes(config.getStringList("dtc.schedule"));
        }
        this.weekendTimes = copyTimes(config.getStringList("dtc.schedule-weekend"));
        if (this.weekendTimes.isEmpty()) {
            this.weekendTimes = new ArrayList<String>(this.weekdayTimes);
        }
        this.lastSiteId = clampSiteId(config.getInt("dtc.last-site-id", 0), 0);

        loadSites(config);
        DtcSite preview = siteOrNull(lastSiteId);
        if (preview == null || !preview.hasCore()) {
            preview = firstReadySite();
        }
        if (preview != null) {
            applySite(preview);
        } else {
            coreLocation = null;
            eventSpawn = null;
            activeSiteId = 0;
        }
        if (!active) {
            this.health = maxHealth;
            restoreAllSiteCores();
        }
        startScheduler();
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("dtc.enabled", true);
    }

    public boolean isActive() {
        return active;
    }

    /** True while DTC is live and the player is standing at the core (not the 80-block action-bar bubble). */
    public boolean isOnLiveCap(Player player) {
        if (!active || player == null || !hasCore()) return false;
        Location location = player.getLocation();
        if (location.getWorld() == null
                || coreLocation.getWorld() == null
                || !location.getWorld().equals(coreLocation.getWorld())) {
            return false;
        }
        return location.distanceSquared(coreLocation) <= 16.0D;
    }

    public boolean hasCore() {
        return coreLocation != null && coreLocation.getWorld() != null;
    }

    public boolean hasAnySite() {
        return firstReadySite() != null;
    }

    public int readySiteCount() {
        int count = 0;
        for (int i = 1; i <= SITE_COUNT; i++) {
            if (sites[i] != null && sites[i].hasCore()) count++;
        }
        return count;
    }

    public int getActiveSiteId() {
        return activeSiteId;
    }

    public int getLastSiteId() {
        return lastSiteId;
    }

    public DtcSite getSite(int siteId) {
        return siteOrNull(siteId);
    }

    public boolean hasSpawn() {
        return eventSpawn != null && eventSpawn.getWorld() != null;
    }

    public int getHealth() {
        return health;
    }

    public int getMaxHealth() {
        return maxHealth;
    }

    public Material getCoreMaterial() {
        return coreMaterial;
    }

    public Location getCoreLocation() {
        return coreLocation == null ? null : coreLocation.clone();
    }

    public Location getEventSpawn() {
        return eventSpawn == null ? null : eventSpawn.clone();
    }

    public double getMoneyReward() {
        return Math.max(0D,
                plugin.getConfig().getDouble("dtc.rewards.money", 4000D));
    }

    public double getClanPointsReward() {
        return Math.max(0D, plugin.getConfig().getDouble(
                "dtc.rewards.clan-points", 600D));
    }

    public List<String> getScheduledTimes() {
        return Collections.unmodifiableList(timesFor(LocalDate.now(scheduleZone)));
    }

    public boolean isWeekendScheduleToday() {
        return ContestDailyScheduler.isWeekend(LocalDate.now(scheduleZone));
    }

    /**
     * Seconds until the next walk-up or live start. {@code 0} while active,
     * {@link Long#MAX_VALUE} when nothing is scheduled.
     */
    public long getSecondsUntilNext() {
        if (active) return 0L;
        if (pendingStartTask != null && pendingStartAtMs > 0L) {
            long sec = (pendingStartAtMs - System.currentTimeMillis() + 999L) / 1000L;
            return Math.max(1L, sec);
        }
        if (dailyScheduler == null) return Long.MAX_VALUE;
        long ms = dailyScheduler.millisUntilNext();
        if (ms == Long.MAX_VALUE) return Long.MAX_VALUE;
        return Math.max(0L, ms / 1000L);
    }

    public void setCore(Block block, Integer healthOverride) {
        setCore(1, block, healthOverride);
    }

    public void setCore(int siteId, Block block, Integer healthOverride) {
        if (block == null || block.getType() == Material.AIR) return;
        int id = clampSiteId(siteId, 1);
        DtcSite site = sites[id];
        if (site == null) {
            site = new DtcSite(id);
            sites[id] = site;
        }
        site.core = block.getLocation();
        site.material = block.getType();
        site.data = block.getData();
        if (healthOverride != null) {
            this.maxHealth = Math.max(1, healthOverride);
        }
        if (!active) this.health = maxHealth;

        saveSite(site);
        plugin.getConfig().set("dtc.max-health", maxHealth);
        plugin.saveConfig();

        if (!active || activeSiteId == id) {
            applySite(site);
        }
        restoreSiteCore(site);
    }

    public void setEventSpawn(Location location) {
        setEventSpawn(1, location);
    }

    public void setEventSpawn(int siteId, Location location) {
        if (location == null || location.getWorld() == null) return;
        int id = clampSiteId(siteId, 1);
        DtcSite site = sites[id];
        if (site == null) {
            site = new DtcSite(id);
            sites[id] = site;
        }
        site.spawn = location.clone();
        saveSite(site);
        plugin.saveConfig();
        if (activeSiteId == id || activeSiteId == 0) {
            this.eventSpawn = site.spawn.clone();
        }
    }

    public void setMaxHealth(int maxHealth) {
        this.maxHealth = Math.max(1, maxHealth);
        if (!active) this.health = this.maxHealth;
        plugin.getConfig().set("dtc.max-health", this.maxHealth);
        plugin.saveConfig();
    }

    /**
     * Starts a fresh event at a random ready site (skips the last one when both exist).
     *
     * @return null on success, otherwise a user-facing reason
     */
    public String start() {
        return start(0);
    }

    /**
     * Starts a fresh event.
     *
     * @param siteId 1 or 2 to force a site, or {@code 0} to pick at random
     * @return null on success, otherwise a user-facing reason
     */
    public String start(int siteId) {
        if (!isEnabled()) return "DTC is disabled in config.yml.";
        if (active) return "A DTC event is already active.";
        if (!selectSiteForStart(siteId)) {
            if (siteId >= 1 && siteId <= SITE_COUNT) {
                return "Site " + siteId
                        + " has no loaded core. Look at a block and use /dtc setblock "
                        + siteId + ".";
            }
            return "No loaded core is configured. Look at a block and use /dtc setblock 1 and /dtc setblock 2.";
        }
        if (plugin.getTargetEventManager() != null
                && plugin.getTargetEventManager().isActive()) {
            return "A Target event is active. Stop it before starting DTC.";
        }
        if (plugin.getBloodbathManager() != null
                && plugin.getBloodbathManager().isActive()) {
            return "A Bloodbath is active. Stop it before starting DTC.";
        }
        if (plugin.getKothManager() != null
                && plugin.getKothManager().isRunning()) {
            return "A KoTH is active. Stop it before starting DTC.";
        }
        if (plugin.getHardpointManager() != null
                && plugin.getHardpointManager().isActive()) {
            return "A Hardpoint is active. Stop it before starting DTC.";
        }

        cancelPendingStart();
        cancelRestoreTask();
        restoreAllSiteCores();
        this.health = maxHealth;
        this.lastHitAtMs = 0L;
        this.active = true;
        this.damageByPlayer.clear();
        this.corePresenceSeconds.clear();
        startStatusTask();

        ApexTheme.announceDtcStart(maxHealth, coordinatesLine(), rewardsLine());
        persistLastSite(activeSiteId);
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.playSound(player.getLocation(),
                    Sound.WITHER_SPAWN, 0.8F, 1.3F);
        }
        return null;
    }

    public void stop(boolean announce) {
        boolean wasPending = pendingStartTask != null;
        cancelPendingStart();
        boolean wasActive = active;
        active = false;
        cancelStatusTask();
        cancelRestoreTask();
        health = maxHealth;
        damageByPlayer.clear();
        restoreAllSiteCores();
        if (announce && (wasActive || wasPending)) {
            ApexTheme.announceDtcCancelled();
        }
    }

    public void resetCore() {
        health = maxHealth;
        damageByPlayer.clear();
        restoreAllSiteCores();
    }

    public void shutdown() {
        active = false;
        cancelPendingStart();
        stopScheduler();
        cancelStatusTask();
        cancelRestoreTask();
        restoreAllSiteCores();
        damageByPlayer.clear();
    }

    public boolean teleportToEvent(Player player) {
        return teleportToEvent(player, 0);
    }

    public boolean teleportToEvent(Player player, int siteId) {
        DtcSite site = siteId >= 1 ? siteOrNull(siteId) : siteOrNull(activeSiteId);
        Location destination = null;
        if (site != null) {
            if (site.spawn != null && site.spawn.getWorld() != null) {
                destination = site.spawn.clone();
            } else if (site.hasCore()) {
                destination = site.core.clone().add(0.5D, 1D, 0.5D);
                destination.setYaw(0F);
                destination.setPitch(0F);
            }
        }
        if (destination == null) {
            destination = eventSpawn != null
                    && eventSpawn.getWorld() != null
                    ? eventSpawn.clone()
                    : safeCoreTeleport();
        }
        if (destination == null || destination.getWorld() == null) return false;
        player.teleport(destination);
        player.playSound(destination, Sound.ENDERMAN_TELEPORT, 1F, 1F);
        return true;
    }

    public boolean isPendingStart() {
        return pendingStartTask != null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onCoreBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        boolean activeCore = isActiveCore(block);
        boolean anyCore = activeCore || isConfiguredCore(block);
        if (!anyCore) return;

        if (!active) {
            if (protectWhenInactive()) {
                event.setCancelled(true);
                TitleUtils.sendActionBar(event.getPlayer(),
                        ChatUtil.channel("DTC")
                                + ChatUtil.color("&7The core is not vulnerable."));
            }
            return;
        }

        if (!activeCore) {
            event.setCancelled(true);
            TitleUtils.sendActionBar(event.getPlayer(),
                    ChatUtil.channel("DTC")
                            + ChatUtil.color("&7This core is dormant."));
            return;
        }

        // The BlockBreakEvent only fires after the client completes the normal
        // mining duration. Cancel the removal so the same core remains for the
        // next life, then count exactly one completed break.
        event.setCancelled(true);

        Player player = event.getPlayer();
        GameMode mode = player.getGameMode();
        if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) {
            TitleUtils.sendActionBar(player,
                    ChatUtil.channel("DTC")
                            + ChatUtil.color("&cSurvival mode is required."));
            return;
        }

        damageCore(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onCoreDamage(BlockDamageEvent event) {
        if (!active || !isActiveCore(event.getBlock())) return;
        if (!isLiveMiner(event.getPlayer())) return;
        markHit();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCoreSwing(PlayerAnimationEvent event) {
        if (!active || !hasCore()) return;
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player player = event.getPlayer();
        if (!isLiveMiner(player)) return;
        Block target = player.getTargetBlock((Set<Material>) null, 6);
        if (isActiveCore(target)) markHit();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onCorePlace(BlockPlaceEvent event) {
        if (isConfiguredCore(event.getBlock()) && (active || protectWhenInactive())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onCoreBurn(BlockBurnEvent event) {
        if (isConfiguredCore(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isConfiguredCore);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::isConfiguredCore);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            if (isConfiguredCore(block)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (event.isSticky() && isConfiguredCore(
                event.getBlock().getRelative(event.getDirection(), 2))) {
            event.setCancelled(true);
        }
    }

    private void damageCore(Player player) {
        if (!active || health <= 0) return;

        health--;
        damageByPlayer.merge(player.getUniqueId(), 1, Integer::sum);
        markHit();

        Block core = getCoreBlock();
        if (core != null) {
            core.getWorld().playEffect(core.getLocation(),
                    Effect.STEP_SOUND, coreMaterial);
            core.getWorld().playSound(core.getLocation(),
                    Sound.DIG_STONE, 1F,
                    Math.min(2F, 0.7F
                            + (1F - ((float) health / maxHealth))));
        }

        TitleUtils.sendActionBar(player, actionBarText());

        FileConfiguration config = plugin.getConfig();
        int announceEvery = Math.max(0, config.contains(
                "dtc.announce-every-breaks")
                ? config.getInt("dtc.announce-every-breaks")
                : config.getInt("dtc.announce-every-hits", 25));
        if (health > 0 && announceEvery > 0
                && health % announceEvery == 0) {
            ApexTheme.broadcastChannel("DTC",
                    "&f" + player.getName()
                            + " &7damaged the core "
                            + ApexTypography.SEP_META
                            + healthColor() + health + "&7/&f"
                            + maxHealth + " &7lives remain.");
        }

        if (health <= 0) finish(player);
    }

    private void markHit() {
        lastHitAtMs = System.currentTimeMillis();
    }

    private boolean isLiveMiner(Player player) {
        if (player == null) return false;
        GameMode mode = player.getGameMode();
        if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) return false;
        return isPickaxe(player.getItemInHand());
    }

    private static boolean isPickaxe(ItemStack item) {
        if (item == null) return false;
        switch (item.getType()) {
            case WOOD_PICKAXE:
            case STONE_PICKAXE:
            case IRON_PICKAXE:
            case GOLD_PICKAXE:
            case DIAMOND_PICKAXE:
                return true;
            default:
                return false;
        }
    }

    private void tickIdleRegen() {
        if (regenIdleSeconds <= 0 || health >= maxHealth || lastHitAtMs <= 0L) return;
        long idleMs = System.currentTimeMillis() - lastHitAtMs;
        if (idleMs < regenIdleSeconds * 1000L) return;
        regenerateCore();
    }

    private void regenerateCore() {
        if (!active || health >= maxHealth) return;
        health = maxHealth;
        DtcSite site = siteOrNull(activeSiteId);
        if (site != null) restoreSiteCore(site);
        Block core = getCoreBlock();
        if (core != null) {
            core.getWorld().playEffect(core.getLocation(),
                    Effect.STEP_SOUND, coreMaterial);
            core.getWorld().playSound(core.getLocation(),
                    Sound.DIG_STONE, 1F, 0.6F);
        }
        ApexTheme.broadcastChannel("DTC", "&7The core regenerated.");
    }

    private void finish(Player winner) {
        active = false;
        cancelStatusTask();
        Block core = getCoreBlock();
        if (core != null) core.setType(Material.AIR);

        double money = getMoneyReward();
        double clanPoints = getClanPointsReward();
        if (money > 0D && plugin.getEconomyManager() != null) {
            plugin.getEconomyManager().deposit(winner, money);
        }

        Clan clan = plugin.getClanManager() == null
                ? null : plugin.getClanManager().getClanByPlayer(winner);
        double appliedClanPoints = 0D;
        if (clan != null && clanPoints > 0D) {
            int present = ContestPresence.countClanMembers(
                    corePresenceSeconds, clan, ContestPresence.minSeconds(plugin));
            clanPoints = ContestPresence.scaleTeamPoints(plugin, clanPoints, present);
            appliedClanPoints = plugin.getClanManager()
                    .modifyCompetitivePoints(clan, clanPoints, true,
                            "dtc-win", winner.getName(),
                            "Destroyed the DTC core");
        }

        int awardedTokens = 0;
        if (clan != null && plugin.getTeamTokenManager() != null) {
            awardedTokens = plugin.getTeamTokenManager().awardFromConfig(
                    clan, "dtc-win", winner.getName(),
                    "Destroyed the DTC core");
        }

        runRewardCommands(winner, clan);

        int winnerDamage = damageByPlayer.getOrDefault(
                winner.getUniqueId(), 0);
        List<Map.Entry<UUID, Integer>> top = getTopDamage(3);

        String reward = "&a$" + formatNumber(money);
        if (appliedClanPoints > 0D) {
            reward += " &7+ &6" + formatNumber(appliedClanPoints)
                    + " Team Points";
        }
        if (awardedTokens > 0) {
            reward += " &7+ &b" + awardedTokens + " Tokens";
        }

        StringBuilder hover = new StringBuilder();
        hover.append("&7Top breaks");
        if (!top.isEmpty()) {
            int place = 1;
            String[] medals = {"&6#1", "&e#2", "&f#3"};
            for (Map.Entry<UUID, Integer> entry : top) {
                OfflinePlayer op = Bukkit.getOfflinePlayer(entry.getKey());
                String name = op.getName() == null ? "Unknown" : op.getName();
                String medal = place <= medals.length
                        ? medals[place - 1] : "&7#" + place;
                hover.append('\n').append(medal).append(" &f").append(name)
                        .append(ApexTypography.SEP_META).append("&d")
                        .append(entry.getValue()).append(" breaks");
                place++;
            }
        } else {
            hover.append('\n').append("&7Nobody mined the core");
        }
        if (clan != null) {
            hover.append("\n\n").append(ApexTheme.metaLine("Team", clan.getName()));
        }
        hover.append('\n').append(ApexTheme.metaLine("Finisher",
                winner.getName() + " &8- &d" + winnerDamage + " breaks"));
        hover.append("\n\n").append(ApexTheme.metaLine("Rewards", reward));

        ApexTheme.announceDtcComplete(winner.getName(), hover.toString());

        for (Player online : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(online,
                    "&a&lCORE DESTROYED",
                    "&f" + winner.getName() + " &7won the event",
                    10, 50, 10);
            online.playSound(online.getLocation(),
                    Sound.ENDERDRAGON_DEATH, 0.7F, 1.2F);
        }

        int delaySeconds = Math.max(0, plugin.getConfig().getInt(
                "dtc.restore-delay-seconds", 5));
        if (delaySeconds == 0) {
            resetCore();
        } else {
            restoreTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                restoreTask = null;
                resetCore();
            }, delaySeconds * 20L);
        }
    }

    private void runRewardCommands(Player winner, Clan clan) {
        for (String configured : plugin.getConfig().getStringList(
                "dtc.rewards.commands")) {
            if (configured == null || configured.trim().isEmpty()) continue;
            String command = configured
                    .replace("%player%", winner.getName())
                    .replace("%uuid%", winner.getUniqueId().toString())
                    .replace("%clan%", clan == null ? "None" : clan.getName());
            if (command.startsWith("/")) command = command.substring(1);
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        }
    }

    private void startStatusTask() {
        cancelStatusTask();
        statusTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!active || !hasCore()) return;
            tickIdleRegen();
            String bar = actionBarText();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (isOnLiveCap(player)) {
                    ContestPresence.tick(corePresenceSeconds, player.getUniqueId());
                }
                if (isNearCore(player)) {
                    TitleUtils.sendActionBar(player, bar);
                }
            }
        }, 0L, 20L);
    }

    private void cancelStatusTask() {
        if (statusTask != null) {
            statusTask.cancel();
            statusTask = null;
        }
    }

    private void cancelRestoreTask() {
        if (restoreTask != null) {
            restoreTask.cancel();
            restoreTask = null;
        }
    }

    private void startScheduler() {
        stopScheduler();
        if (!isEnabled() || (weekdayTimes.isEmpty() && weekendTimes.isEmpty())) return;
        dailyScheduler = new ContestDailyScheduler(
                plugin,
                scheduleZone,
                ContestDailyScheduler.weekdayWeekend(
                        ContestDailyScheduler.parseTimes(weekdayTimes),
                        ContestDailyScheduler.parseTimes(weekendTimes)),
                new ContestDailyScheduler.SlotAction() {
                    @Override
                    public boolean run() {
                        return onScheduleSlot();
                    }
                });
        dailyScheduler.start();
    }

    private List<String> timesFor(LocalDate date) {
        if (ContestDailyScheduler.isWeekend(date)) {
            return weekendTimes;
        }
        return weekdayTimes;
    }

    private static List<String> copyTimes(List<String> raw) {
        if (raw == null || raw.isEmpty()) return new ArrayList<String>();
        List<String> out = new ArrayList<String>();
        for (String time : raw) {
            if (time == null) continue;
            String trimmed = time.trim();
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
        return out;
    }

    private void stopScheduler() {
        if (dailyScheduler != null) {
            dailyScheduler.stop();
            dailyScheduler = null;
        }
    }

    private boolean onScheduleSlot() {
        if (active || pendingStartTask != null) return true;
        if (!OnlinePopulation.allow(plugin, "DTC")) return false;
        String conflict = scheduleConflict();
        if (conflict != null) {
            plugin.getLogger().info("[DTC] Skipped scheduled start — " + conflict);
            return false;
        }
        if (!hasAnySite() || !isEnabled()) {
            plugin.getLogger().info("[DTC] Skipped scheduled start — core is not set.");
            return true;
        }
        if (!selectSiteForEvent(0)) {
            plugin.getLogger().info("[DTC] Skipped scheduled start — core is not set.");
            return true;
        }
        siteLockedForPending = true;

        int warn = warningSeconds;
        if (warn <= 0) {
            startFromSchedule();
            return active;
        }
        ApexTheme.announceDtcUpcoming(
                Math.max(1, warn / 60),
                maxHealth,
                coordinatesLine(),
                rewardsLine());
        pendingStartAtMs = System.currentTimeMillis() + warn * 1000L;
        pendingStartTask = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                pendingStartTask = null;
                pendingStartAtMs = 0L;
                if (!OnlinePopulation.allow(plugin, "DTC")) {
                    siteLockedForPending = false;
                    return;
                }
                startFromSchedule();
            }
        }, 20L * warn);
        return true;
    }

    private void startFromSchedule() {
        String error = start();
        if (error != null) {
            plugin.getLogger().info("[DTC] Skipped scheduled start — " + error);
        }
    }

    private String scheduleConflict() {
        if (plugin.getTargetEventManager() != null
                && plugin.getTargetEventManager().isActive()) {
            return "Target is live.";
        }
        if (plugin.getBloodbathManager() != null
                && plugin.getBloodbathManager().isActive()) {
            return "Bloodbath is live.";
        }
        if (plugin.getKothManager() != null
                && plugin.getKothManager().isRunning()) {
            return "KoTH is live.";
        }
        if (plugin.getHardpointManager() != null
                && plugin.getHardpointManager().isActive()) {
            return "Hardpoint is live.";
        }
        return null;
    }

    private void cancelPendingStart() {
        if (pendingStartTask != null) {
            pendingStartTask.cancel();
            pendingStartTask = null;
        }
        pendingStartAtMs = 0L;
        siteLockedForPending = false;
    }

    private String coordinatesLine() {
        if (!hasCore()) return ApexTheme.coordinatesLine(0, 0, 0);
        return ApexTheme.coordinatesLine(
                coreLocation.getBlockX(),
                coreLocation.getBlockY(),
                coreLocation.getBlockZ());
    }

    private String rewardsLine() {
        String rewards = "&a$" + formatNumber(getMoneyReward())
                + " &7+ &6" + formatNumber(getClanPointsReward())
                + " Team Points";
        int tokens = plugin.getTeamTokenManager() == null ? 0
                : plugin.getTeamTokenManager().getConfiguredTokens("dtc-win");
        if (tokens > 0) {
            rewards += " &7+ &b" + tokens + " Tokens";
        }
        return rewards;
    }

    private boolean protectWhenInactive() {
        return plugin.getConfig().getBoolean(
                "dtc.protect-when-inactive", true);
    }

    private boolean isNearCore(Player player) {
        if (player == null || !hasCore()) return false;
        Location location = player.getLocation();
        if (location.getWorld() == null
                || !location.getWorld().equals(coreLocation.getWorld())) {
            return false;
        }
        return location.distanceSquared(coreLocation)
                <= ACTION_BAR_RANGE * ACTION_BAR_RANGE;
    }

    private boolean isActiveCore(Block block) {
        return matchesCore(block, coreLocation);
    }

    private boolean isConfiguredCore(Block block) {
        if (isActiveCore(block)) return true;
        for (int i = 1; i <= SITE_COUNT; i++) {
            DtcSite site = sites[i];
            if (site != null && matchesCore(block, site.core)) return true;
        }
        return false;
    }

    private static boolean matchesCore(Block block, Location core) {
        if (block == null || core == null || core.getWorld() == null) {
            return false;
        }
        return block.getWorld().equals(core.getWorld())
                && block.getX() == core.getBlockX()
                && block.getY() == core.getBlockY()
                && block.getZ() == core.getBlockZ();
    }

    private Block getCoreBlock() {
        if (!hasCore()) return null;
        return coreLocation.getWorld().getBlockAt(coreLocation);
    }

    private void restoreAllSiteCores() {
        for (int i = 1; i <= SITE_COUNT; i++) {
            restoreSiteCore(sites[i]);
        }
    }

    @SuppressWarnings("deprecation")
    private void restoreSiteCore(DtcSite site) {
        if (site == null || !site.hasCore()) return;
        Block core = site.core.getWorld().getBlockAt(site.core);
        core.setType(site.material);
        core.setData(site.data);
    }

    private Location safeCoreTeleport() {
        if (!hasCore()) return null;
        Location destination = coreLocation.clone().add(0.5D, 1D, 0.5D);
        destination.setYaw(0F);
        destination.setPitch(0F);
        return destination;
    }

    private boolean selectSiteForStart(int siteId) {
        if (siteId >= 1 && siteId <= SITE_COUNT) {
            return selectSiteForEvent(siteId);
        }
        if (siteLockedForPending && hasCore()) {
            return true;
        }
        return selectSiteForEvent(0);
    }

    /**
     * Picks a ready core. {@code siteId} 1–2 forces that site; {@code 0} picks
     * at random and skips the last site when both cores are set.
     */
    private boolean selectSiteForEvent(int siteId) {
        if (siteId >= 1 && siteId <= SITE_COUNT) {
            DtcSite forced = siteOrNull(siteId);
            if (forced == null || !forced.hasCore()) return false;
            applySite(forced);
            lastSiteId = forced.id;
            return true;
        }

        List<DtcSite> ready = new ArrayList<DtcSite>();
        for (int i = 1; i <= SITE_COUNT; i++) {
            if (sites[i] != null && sites[i].hasCore()) ready.add(sites[i]);
        }
        if (ready.isEmpty()) return false;

        DtcSite chosen;
        if (ready.size() == 1) {
            chosen = ready.get(0);
        } else {
            List<DtcSite> pool = new ArrayList<DtcSite>();
            for (int i = 0; i < ready.size(); i++) {
                DtcSite site = ready.get(i);
                if (site.id != lastSiteId) pool.add(site);
            }
            if (pool.isEmpty()) pool = ready;
            chosen = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        }
        applySite(chosen);
        lastSiteId = chosen.id;
        return true;
    }

    private void applySite(DtcSite site) {
        if (site == null) return;
        this.activeSiteId = site.id;
        this.coreLocation = site.core == null ? null : site.core.clone();
        this.eventSpawn = site.spawn == null ? null : site.spawn.clone();
        this.coreMaterial = site.material;
        this.coreData = site.data;
    }

    private void persistLastSite(int siteId) {
        this.lastSiteId = siteId;
        plugin.getConfig().set("dtc.last-site-id", siteId);
        plugin.saveConfig();
    }

    private void loadSites(FileConfiguration config) {
        for (int i = 1; i <= SITE_COUNT; i++) {
            DtcSite site = new DtcSite(i);
            String path = "dtc.sites." + i;
            site.core = loadLocation(path + ".core", false);
            site.spawn = loadLocation(path + ".spawn", true);
            site.material = parseMaterial(config.getString(
                    path + ".core.material", Material.OBSIDIAN.name()));
            site.data = (byte) config.getInt(path + ".core.data", 0);
            String name = config.getString(path + ".name", "");
            if (name != null && !name.trim().isEmpty()) {
                site.name = name.trim();
            }
            sites[i] = site;
        }

        if (!sites[1].hasCore()) {
            Location legacyCore = loadLocation("dtc.core", false);
            if (legacyCore != null) {
                sites[1].core = legacyCore;
                sites[1].material = parseMaterial(config.getString(
                        "dtc.core.material", Material.OBSIDIAN.name()));
                sites[1].data = (byte) config.getInt("dtc.core.data", 0);
                Location legacySpawn = loadLocation("dtc.spawn", true);
                if (legacySpawn != null) sites[1].spawn = legacySpawn;
            }
        }
    }

    private void saveSite(DtcSite site) {
        if (site == null) return;
        String path = "dtc.sites." + site.id;
        if (site.name != null && !site.name.isEmpty()) {
            plugin.getConfig().set(path + ".name", site.name);
        }
        if (site.core != null && site.core.getWorld() != null) {
            saveLocation(path + ".core", site.core, false);
            plugin.getConfig().set(path + ".core.material", site.material.name());
            plugin.getConfig().set(path + ".core.data", (int) site.data);
            if (site.id == 1) {
                saveLocation("dtc.core", site.core, false);
                plugin.getConfig().set("dtc.core.material", site.material.name());
                plugin.getConfig().set("dtc.core.data", (int) site.data);
            }
        }
        if (site.spawn != null && site.spawn.getWorld() != null) {
            saveLocation(path + ".spawn", site.spawn, true);
            if (site.id == 1) {
                saveLocation("dtc.spawn", site.spawn, true);
            }
        }
    }

    private DtcSite firstReadySite() {
        for (int i = 1; i <= SITE_COUNT; i++) {
            if (sites[i] != null && sites[i].hasCore()) return sites[i];
        }
        return null;
    }

    private DtcSite siteOrNull(int siteId) {
        if (siteId < 1 || siteId > SITE_COUNT) return null;
        return sites[siteId];
    }

    private static int clampSiteId(int siteId, int fallback) {
        if (siteId >= 1 && siteId <= SITE_COUNT) return siteId;
        return fallback;
    }

    private static Material parseMaterial(String materialName) {
        Material configured = Material.matchMaterial(
                materialName == null ? "" : materialName);
        if (configured != null && configured.isBlock()
                && configured != Material.AIR) {
            return configured;
        }
        return Material.OBSIDIAN;
    }

    private Location loadLocation(String path, boolean rotation) {
        String worldName = plugin.getConfig().getString(path + ".world");
        if (worldName == null || worldName.trim().isEmpty()) return null;
        World world = Bukkit.getWorld(worldName);
        if (world == null) return null;
        Location location = new Location(world,
                plugin.getConfig().getDouble(path + ".x"),
                plugin.getConfig().getDouble(path + ".y"),
                plugin.getConfig().getDouble(path + ".z"));
        if (rotation) {
            location.setYaw((float) plugin.getConfig().getDouble(
                    path + ".yaw"));
            location.setPitch((float) plugin.getConfig().getDouble(
                    path + ".pitch"));
        }
        return location;
    }

    private void saveLocation(String path, Location location,
                              boolean rotation) {
        plugin.getConfig().set(path + ".world",
                location.getWorld().getName());
        plugin.getConfig().set(path + ".x",
                rotation ? location.getX() : location.getBlockX());
        plugin.getConfig().set(path + ".y",
                rotation ? location.getY() : location.getBlockY());
        plugin.getConfig().set(path + ".z",
                rotation ? location.getZ() : location.getBlockZ());
        if (rotation) {
            plugin.getConfig().set(path + ".yaw", location.getYaw());
            plugin.getConfig().set(path + ".pitch", location.getPitch());
        }
    }

    public List<Map.Entry<UUID, Integer>> getTopDamage(int limit) {
        List<Map.Entry<UUID, Integer>> entries =
                new ArrayList<>(damageByPlayer.entrySet());
        entries.sort(Comparator.comparingInt(
                (Map.Entry<UUID, Integer> entry) -> entry.getValue())
                .reversed());
        if (entries.size() > limit) {
            return new ArrayList<>(entries.subList(0, limit));
        }
        return entries;
    }

    private String actionBarText() {
        String topName = null;
        List<Map.Entry<UUID, Integer>> top = getTopDamage(1);
        if (!top.isEmpty()) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(top.get(0).getKey());
            if (op.getName() != null && !op.getName().isEmpty()) {
                topName = op.getName();
            }
        }
        return ApexTheme.barDtc(health, maxHealth, healthColor(), topName, regenHudSeconds());
    }

    private int regenHudSeconds() {
        if (regenIdleSeconds <= 0 || health >= maxHealth || lastHitAtMs <= 0L) return 0;
        long elapsed = System.currentTimeMillis() - lastHitAtMs;
        if (elapsed < 3000L) return 0;
        long remainMs = regenIdleSeconds * 1000L - elapsed;
        if (remainMs <= 0L) return 0;
        return (int) ((remainMs + 999L) / 1000L);
    }

    private String healthColor() {
        double ratio = maxHealth <= 0 ? 0D : (double) health / maxHealth;
        if (ratio <= 0.25D) return "&c";
        if (ratio <= 0.60D) return "&e";
        return "&a";
    }

    private static String formatNumber(double number) {
        if (Math.abs(number - Math.rint(number)) < 0.001D) {
            return String.format(Locale.US, "%,.0f", number);
        }
        return String.format(Locale.US, "%,.1f", number);
    }

    public static final class DtcSite {
        private final int id;
        private String name;
        private Location core;
        private Location spawn;
        private Material material = Material.OBSIDIAN;
        private byte data;

        private DtcSite(int id) {
            this.id = id;
            this.name = String.valueOf(id);
        }

        public int getId() {
            return id;
        }

        public String getDisplayName() {
            return name == null || name.isEmpty() ? String.valueOf(id) : name;
        }

        public boolean hasCore() {
            return core != null && core.getWorld() != null;
        }

        public Location getCoreLocation() {
            return core == null ? null : core.clone();
        }

        public Location getSpawn() {
            return spawn == null ? null : spawn.clone();
        }

        public Material getMaterial() {
            return material;
        }
    }
}
