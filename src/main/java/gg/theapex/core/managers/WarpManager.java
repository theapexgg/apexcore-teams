package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class WarpManager {

    private static final int WARMUP_SECONDS = 5;

    private final ApexCore plugin;
    private final Map<String, Location> warps = new HashMap<>();
    private final Map<UUID, BukkitTask> pendingTeleports = new ConcurrentHashMap<>();
    private final Map<UUID, Location> startLocations = new ConcurrentHashMap<>();

    public WarpManager(ApexCore plugin) {
        this.plugin = plugin;
        loadWarps();
    }

    // ── Persistence ──────────────────────────────────────────────────────────

    public void loadWarps() {
        warps.clear();
        FileConfiguration config = plugin.getWarpsConfig();
        if (config == null || !config.contains("warps")) return;
        ConfigurationSection section = config.getConfigurationSection("warps");
        if (section == null) return;
        for (String name : section.getKeys(false)) {
            String worldName = section.getString(name + ".world");
            if (worldName == null) continue;
            World world = Bukkit.getWorld(worldName);
            if (world == null) continue;
            Location loc = new Location(world,
                    section.getDouble(name + ".x"),
                    section.getDouble(name + ".y"),
                    section.getDouble(name + ".z"),
                    (float) section.getDouble(name + ".yaw"),
                    (float) section.getDouble(name + ".pitch"));
            warps.put(name.toLowerCase(), loc);
        }
    }

    public void saveWarp(String name, Location loc) {
        name = name.toLowerCase();
        FileConfiguration config = plugin.getWarpsConfig();
        config.set("warps." + name + ".world", loc.getWorld().getName());
        config.set("warps." + name + ".x", loc.getX());
        config.set("warps." + name + ".y", loc.getY());
        config.set("warps." + name + ".z", loc.getZ());
        config.set("warps." + name + ".yaw", (double) loc.getYaw());
        config.set("warps." + name + ".pitch", (double) loc.getPitch());
        plugin.saveWarpsConfig();
        warps.put(name, loc.clone());
    }

    public void deleteWarp(String name) {
        name = name.toLowerCase();
        warps.remove(name);
        FileConfiguration config = plugin.getWarpsConfig();
        config.set("warps." + name, null);
        plugin.saveWarpsConfig();
    }

    // ── Teleport ─────────────────────────────────────────────────────────────

    public void teleportWithWarmup(Player player, Location target, String warpName) {
        UUID uuid = player.getUniqueId();

        // Already pending
        if (pendingTeleports.containsKey(uuid)) {
            player.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&7A teleport is already in progress."));
            return;
        }

        // Event block — event players never get combat-tagged, so warps would
        // otherwise carry the event kit out of the arena.
        if (isInMinigame(player)) {
            player.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&cYou cannot warp during a minigame &7— use &f/leave &7first."));
            return;
        }

        if (isSpectatingOrSpectatorMode(player)) {
            player.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&cLeave spectate first. &7(/leave)"));
            return;
        }

        // Combat block
        if (plugin.getCombatManager().isTagged(player)) {
            player.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&cYou cannot warp while in combat."));
            return;
        }

        // Staff bypass — instant warp
        if (player.hasPermission("apex.warp.bypass")) {
            doTeleport(player, target, warpName);
            return;
        }

        startLocations.put(uuid, player.getLocation().clone());
        String displayName = warpName.substring(0, 1).toUpperCase() + warpName.substring(1);

        player.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&7Warping to &f" + displayName + " &7in &e"
                + WARMUP_SECONDS + "s&7. Don't move."));
        TitleUtils.sendActionBar(player, ChatUtil.color("&6&lWARP &8» &e" + displayName + " &8| &f" + WARMUP_SECONDS + "s"));

        BukkitTask task = new BukkitRunnable() {
            int remaining = WARMUP_SECONDS;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancelTeleport(uuid);
                    return;
                }

                Location start = startLocations.get(uuid);
                if (start != null && player.getLocation().distanceSquared(start) > 1.0) {
                    cancelTeleport(uuid);
                    player.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&cWarp cancelled &7— you moved."));
                    TitleUtils.sendActionBar(player, ChatUtil.color("&6&lWARP &8» &cWarmup cancelled &8| &7moved"));
                    return;
                }

                if (plugin.getCombatManager().isTagged(player)) {
                    cancelTeleport(uuid);
                    player.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&cWarp cancelled &7— you entered combat."));
                    TitleUtils.sendActionBar(player, ChatUtil.color("&6&lWARP &8» &cWarmup cancelled &8| &7combat"));
                    return;
                }

                // Joined a minigame mid-warmup — firing now would teleport the
                // event kit out of the arena right after handout.
                if (isInMinigame(player)) {
                    cancelTeleport(uuid);
                    player.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&cWarp cancelled &7— you joined a minigame."));
                    return;
                }

                if (isSpectatingOrSpectatorMode(player)) {
                    cancelTeleport(uuid);
                    player.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&cWarp cancelled &7— leave spectate first. &8(/leave)"));
                    return;
                }

                remaining--;

                if (remaining <= 0) {
                    cancelTeleport(uuid);
                    doTeleport(player, target, warpName);
                } else {
                    TitleUtils.sendActionBar(player, ChatUtil.color("&6&lWARP &8» &e" + displayName + " &8| &f" + remaining + "s"));
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);

        pendingTeleports.put(uuid, task);
    }

    private void doTeleport(Player player, Location target, String warpName) {
        player.teleport(target);
        player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1.2f);
        String displayName = warpName.substring(0, 1).toUpperCase() + warpName.substring(1);
        player.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&aWarped to &f" + displayName + "&7."));
        TitleUtils.sendActionBar(player, ChatUtil.color("&6&lWARP &8» &aAt &f" + displayName));
    }

    public void cancelTeleport(UUID uuid) {
        BukkitTask task = pendingTeleports.remove(uuid);
        if (task != null) task.cancel();
        startLocations.remove(uuid);
    }

    private boolean isInMinigame(Player player) {
        EventManager em = plugin.getEventManager();
        return em != null && em.isPlayerInEvent(player);
    }

    private boolean isSpectatingOrSpectatorMode(Player player) {
        if (player == null) return false;
        if (player.getGameMode() == GameMode.SPECTATOR) return true;
        DuelManager dm = plugin.getDuelManager();
        if (dm != null && dm.isSpectating(player)) return true;
        EventManager em = plugin.getEventManager();
        if (em != null && (em.isSpectating(player) || em.isPassiveSpectator(player))) return true;
        TournamentManager tm = plugin.getTournamentManager();
        return tm != null && (tm.isSpectator(player) || tm.isMatchSpectator(player));
    }

    // ── Accessors ────────────────────────────────────────────────────────────

    public Location getWarp(String name) { return warps.get(name.toLowerCase()); }
    public Set<String> getWarpNames() { return warps.keySet(); }
    public boolean hasWarp(String name) { return warps.containsKey(name.toLowerCase()); }
    public boolean isPending(UUID uuid) { return pendingTeleports.containsKey(uuid); }
}
