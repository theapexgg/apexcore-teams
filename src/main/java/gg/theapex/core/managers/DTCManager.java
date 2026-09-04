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
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.scheduler.BukkitTask;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Server-wide Destroy The Core event.
 *
 * The configured block is never removed normally. Each completed block break
 * removes exactly one life, so the player must mine it for the full vanilla
 * break duration before dealing damage.
 */
public class DTCManager implements Listener {

    private static final double ACTION_BAR_RANGE = 80.0D;

    private final ApexCore plugin;
    private final Map<UUID, Integer> damageByPlayer = new HashMap<>();
    private final Map<UUID, Integer> corePresenceSeconds = new HashMap<>();

    private Location coreLocation;
    private Location eventSpawn;
    private Material coreMaterial = Material.OBSIDIAN;
    private byte coreData;
    private int maxHealth;
    private int health;
    private boolean active;
    private BukkitTask statusTask;
    private BukkitTask restoreTask;
    private BukkitTask pendingStartTask;
    private long pendingStartAtMs;
    private int warningSeconds;
    private List<String> scheduledTimes = new ArrayList<String>();
    private ContestDailyScheduler dailyScheduler;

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
        this.coreLocation = loadLocation("dtc.core", false);
        this.eventSpawn = loadLocation("dtc.spawn", true);
        this.warningSeconds = Math.max(0,
                config.getInt("dtc.warning-seconds", 180));
        this.scheduledTimes = config.getStringList("dtc.schedule");
        if (this.scheduledTimes == null) {
            this.scheduledTimes = new ArrayList<String>();
        }

        String materialName = config.getString(
                "dtc.core.material", Material.OBSIDIAN.name());
        Material configured = Material.matchMaterial(materialName);
        if (configured != null && configured.isBlock()
                && configured != Material.AIR) {
            this.coreMaterial = configured;
        }
        this.coreData = (byte) config.getInt("dtc.core.data", 0);
        if (!active) this.health = maxHealth;
        startScheduler();
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("dtc.enabled", true);
    }

    public boolean isActive() {
        return active;
    }

    /** DTC is a single core; site holos treat the live core as site 1. */
    public int getActiveSiteId() {
        if (active || isPendingStart()) return 1;
        return 0;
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
        return Collections.unmodifiableList(scheduledTimes);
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
        if (block == null || block.getType() == Material.AIR) return;

        this.coreLocation = block.getLocation();
        this.coreMaterial = block.getType();
        this.coreData = block.getData();
        if (healthOverride != null) {
            this.maxHealth = Math.max(1, healthOverride);
        }
        this.health = maxHealth;

        saveLocation("dtc.core", coreLocation, false);
        plugin.getConfig().set("dtc.core.material", coreMaterial.name());
        plugin.getConfig().set("dtc.core.data", (int) coreData);
        plugin.getConfig().set("dtc.max-health", maxHealth);
        plugin.saveConfig();
    }

    public void setEventSpawn(Location location) {
        if (location == null || location.getWorld() == null) return;
        this.eventSpawn = location.clone();
        saveLocation("dtc.spawn", eventSpawn, true);
        plugin.saveConfig();
    }

    public void setMaxHealth(int maxHealth) {
        this.maxHealth = Math.max(1, maxHealth);
        if (!active) this.health = this.maxHealth;
        plugin.getConfig().set("dtc.max-health", this.maxHealth);
        plugin.saveConfig();
    }

    /**
     * Starts a fresh event.
     *
     * @return null on success, otherwise a user-facing reason
     */
    public String start() {
        if (!isEnabled()) return "DTC is disabled in config.yml.";
        if (active) return "A DTC event is already active.";
        if (!hasCore()) {
            return "No loaded core is configured. Look at a block and use /dtc setblock.";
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
        restoreCoreBlock();
        this.health = maxHealth;
        this.active = true;
        this.damageByPlayer.clear();
        this.corePresenceSeconds.clear();
        startStatusTask();

        ApexTheme.announceDtcStart(maxHealth, coordinatesLine(), rewardsLine());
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
        restoreCoreBlock();
        if (announce && (wasActive || wasPending)) {
            ApexTheme.announceDtcCancelled();
        }
    }

    public void resetCore() {
        health = maxHealth;
        damageByPlayer.clear();
        restoreCoreBlock();
    }

    public void shutdown() {
        active = false;
        cancelPendingStart();
        stopScheduler();
        cancelStatusTask();
        cancelRestoreTask();
        restoreCoreBlock();
        damageByPlayer.clear();
    }

    public boolean isPendingStart() {
        return pendingStartTask != null;
    }

    public boolean teleportToEvent(Player player) {
        Location destination = eventSpawn != null
                && eventSpawn.getWorld() != null
                ? eventSpawn.clone()
                : safeCoreTeleport();
        if (destination == null || destination.getWorld() == null) return false;
        player.teleport(destination);
        player.playSound(destination, Sound.ENDERMAN_TELEPORT, 1F, 1F);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onCoreBreak(BlockBreakEvent event) {
        if (!isCore(event.getBlock())) return;

        if (!active) {
            if (protectWhenInactive()) {
                event.setCancelled(true);
                TitleUtils.sendActionBar(event.getPlayer(),
                        ChatUtil.channel("DTC")
                                + ChatUtil.color("&7The core is not vulnerable."));
            }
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

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onCorePlace(BlockPlaceEvent event) {
        if (isCore(event.getBlock()) && (active || protectWhenInactive())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onCoreBurn(BlockBurnEvent event) {
        if (isCore(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isCore);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::isCore);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            if (isCore(block)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (event.isSticky() && isCore(
                event.getBlock().getRelative(event.getDirection(), 2))) {
            event.setCancelled(true);
        }
    }

    private void damageCore(Player player) {
        if (!active || health <= 0) return;

        health--;
        damageByPlayer.merge(player.getUniqueId(), 1, Integer::sum);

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
        if (!isEnabled() || scheduledTimes.isEmpty()) return;
        ZoneId zone = ContestDailyScheduler.parseZone(
                plugin.getConfig().getString("dtc.timezone", "Europe/Berlin"));
        dailyScheduler = new ContestDailyScheduler(
                plugin,
                zone,
                ContestDailyScheduler.parseTimes(scheduledTimes),
                new Runnable() {
                    @Override
                    public void run() {
                        onScheduleSlot();
                    }
                });
        dailyScheduler.start();
    }

    private void stopScheduler() {
        if (dailyScheduler != null) {
            dailyScheduler.stop();
            dailyScheduler = null;
        }
    }

    private void onScheduleSlot() {
        if (active || pendingStartTask != null) return;
        if (!OnlinePopulation.allow(plugin, "DTC")) return;
        String conflict = scheduleConflict();
        if (conflict != null) {
            plugin.getLogger().info("[DTC] Skipped scheduled start — " + conflict);
            return;
        }
        if (!hasCore() || !isEnabled()) {
            plugin.getLogger().info("[DTC] Skipped scheduled start — core is not set.");
            return;
        }

        int warn = warningSeconds;
        if (warn <= 0) {
            startFromSchedule();
            return;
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
                if (!OnlinePopulation.allow(plugin, "DTC")) return;
                startFromSchedule();
            }
        }, 20L * warn);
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

    private boolean isCore(Block block) {
        if (block == null || coreLocation == null
                || coreLocation.getWorld() == null) {
            return false;
        }
        return block.getWorld().equals(coreLocation.getWorld())
                && block.getX() == coreLocation.getBlockX()
                && block.getY() == coreLocation.getBlockY()
                && block.getZ() == coreLocation.getBlockZ();
    }

    private Block getCoreBlock() {
        if (!hasCore()) return null;
        return coreLocation.getWorld().getBlockAt(coreLocation);
    }

    @SuppressWarnings("deprecation")
    private void restoreCoreBlock() {
        Block core = getCoreBlock();
        if (core == null) return;
        core.setType(coreMaterial);
        core.setData(coreData);
    }

    private Location safeCoreTeleport() {
        if (!hasCore()) return null;
        Location destination = coreLocation.clone().add(0.5D, 1D, 0.5D);
        destination.setYaw(0F);
        destination.setPitch(0F);
        return destination;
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
        return ApexTheme.barDtc(health, maxHealth, healthColor(), topName);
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
}
