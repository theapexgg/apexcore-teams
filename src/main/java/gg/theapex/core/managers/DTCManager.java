package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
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

import java.util.ArrayList;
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

    private static final String PREFIX = "&5&lDTC &8� ";

    private final ApexCore plugin;
    private final Map<UUID, Integer> damageByPlayer = new HashMap<>();

    private Location coreLocation;
    private Location eventSpawn;
    private Material coreMaterial = Material.OBSIDIAN;
    private byte coreData;
    private int maxHealth;
    private int health;
    private boolean active;
    private BukkitTask statusTask;
    private BukkitTask restoreTask;

    public DTCManager(ApexCore plugin) {
        this.plugin = plugin;
        reload();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void reload() {
        FileConfiguration config = plugin.getConfig();
        this.maxHealth = Math.max(1,
                config.getInt("dtc.max-health", 250));
        this.coreLocation = loadLocation("dtc.core", false);
        this.eventSpawn = loadLocation("dtc.spawn", true);

        String materialName = config.getString(
                "dtc.core.material", Material.OBSIDIAN.name());
        Material configured = Material.matchMaterial(materialName);
        if (configured != null && configured.isBlock()
                && configured != Material.AIR) {
            this.coreMaterial = configured;
        }
        this.coreData = (byte) config.getInt("dtc.core.data", 0);
        if (!active) this.health = maxHealth;
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("dtc.enabled", true);
    }

    public boolean isActive() {
        return active;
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
                plugin.getConfig().getDouble("dtc.rewards.money", 5000D));
    }

    public double getClanPointsReward() {
        return Math.max(0D, plugin.getConfig().getDouble(
                "dtc.rewards.clan-points", 500D));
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

        cancelRestoreTask();
        restoreCoreBlock();
        this.health = maxHealth;
        this.active = true;
        this.damageByPlayer.clear();
        startStatusTask();

        String location = formatLocation(coreLocation);
        String hover = "&5&lDestroy The Core\n\n"
                + "&7Core: &f" + coreMaterial.name() + "\n"
                + "&7Health: &f" + maxHealth + "\n"
                + "&7Location: &f" + location + "\n\n"
                + "&7Winner: &a$" + formatNumber(getMoneyReward())
                + " &7+ &6" + formatNumber(getClanPointsReward())
                + " Team Points";
        BroadcastUtil.centeredStackHover(
                "&5&lDESTROY THE CORE",
                hover,
                "&7The core is now vulnerable at &f" + location + "&7.",
                "&7Fully break the core to remove each of its &d"
                        + maxHealth + " lives&7.",
                "&d&l/dtc join &7to enter the event");
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.playSound(player.getLocation(),
                    Sound.WITHER_SPAWN, 0.8F, 1.3F);
        }
        return null;
    }

    public void stop(boolean announce) {
        boolean wasActive = active;
        active = false;
        cancelStatusTask();
        cancelRestoreTask();
        health = maxHealth;
        damageByPlayer.clear();
        restoreCoreBlock();
        if (announce && wasActive) {
            BroadcastUtil.centeredStack(
                    "&5&lDESTROY THE CORE",
                    "&7The event was stopped by staff. No rewards were paid.");
        }
    }

    public void resetCore() {
        health = maxHealth;
        damageByPlayer.clear();
        restoreCoreBlock();
    }

    public void shutdown() {
        active = false;
        cancelStatusTask();
        cancelRestoreTask();
        restoreCoreBlock();
        damageByPlayer.clear();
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
                        ChatUtil.color(PREFIX
                                + "&7The core is not vulnerable."));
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
                    ChatUtil.color(PREFIX
                            + "&cSurvival mode is required."));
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

        TitleUtils.sendActionBar(player, ChatUtil.color(
                PREFIX + "&fCore Health: " + healthColor()
                        + health + "&7/&f" + maxHealth));

        FileConfiguration config = plugin.getConfig();
        int announceEvery = Math.max(0, config.contains(
                "dtc.announce-every-breaks")
                ? config.getInt("dtc.announce-every-breaks")
                : config.getInt("dtc.announce-every-hits", 25));
        if (health > 0 && announceEvery > 0
                && health % announceEvery == 0) {
            Bukkit.broadcastMessage(ChatUtil.color(
                    PREFIX + "&f" + player.getName()
                            + " &7damaged the core &8 "
                            + healthColor() + health + "&7/&f"
                            + maxHealth + " &7lives remain."));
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
            appliedClanPoints = plugin.getClanManager()
                    .modifyCompetitivePoints(clan, clanPoints, true,
                            "dtc-win", winner.getName(),
                            "Destroyed the DTC core");
        }

        runRewardCommands(winner, clan);

        int winnerDamage = damageByPlayer.getOrDefault(
                winner.getUniqueId(), 0);
        List<String> body = new ArrayList<>();
        body.add("&f" + winner.getName()
                + " &7completed the final break and destroyed the core.");
        if (clan != null) {
            body.add("&7Team: &a" + clan.getName());
        }
        body.add("&7Damage: &d" + winnerDamage + " breaks");
        body.add("&7Reward: &a$" + formatNumber(money)
                + (appliedClanPoints > 0D
                ? " &7+ &6" + formatNumber(appliedClanPoints)
                + " Team Points" : ""));
        BroadcastUtil.centeredStack(
                "&5&lDESTROY THE CORE &8| &aComplete",
                body.toArray(new String[0]));

        for (Player online : Bukkit.getOnlinePlayers()) {
            TitleUtils.sendTitle(online,
                    "&5&lCORE DESTROYED",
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
            String bar = ChatUtil.color(PREFIX + "&fCore Health: "
                    + healthColor() + health + "&7/&f" + maxHealth);
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getWorld().equals(coreLocation.getWorld())) {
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

    private boolean protectWhenInactive() {
        return plugin.getConfig().getBoolean(
                "dtc.protect-when-inactive", true);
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

    private String healthColor() {
        double ratio = maxHealth <= 0 ? 0D : (double) health / maxHealth;
        if (ratio <= 0.25D) return "&c";
        if (ratio <= 0.60D) return "&e";
        return "&a";
    }

    private static String formatLocation(Location location) {
        if (location == null || location.getWorld() == null) {
            return "Not set";
        }
        return location.getWorld().getName() + " "
                + location.getBlockX() + ", "
                + location.getBlockY() + ", "
                + location.getBlockZ();
    }

    private static String formatNumber(double number) {
        if (Math.abs(number - Math.rint(number)) < 0.001D) {
            return String.format(Locale.US, "%,.0f", number);
        }
        return String.format(Locale.US, "%,.1f", number);
    }
}
