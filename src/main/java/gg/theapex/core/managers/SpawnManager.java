package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.DuelArena;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;

public class SpawnManager {

    private final ApexCore plugin;
    private Location spawnLocation;
    private final File spawnFile;

    public SpawnManager(ApexCore plugin) {
        this.plugin = plugin;
        this.spawnFile = new File(plugin.getDataFolder(), "spawn.yml");
        loadSpawn();
    }

    public Location getSpawnLocation() {
        return spawnLocation != null ? spawnLocation.clone() : Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    // Alias method to fix "cannot find symbol .getSpawn()" error
    public Location getSpawn() {
        return getSpawnLocation();
    }

    public void setSpawnLocation(Location loc) {
        this.spawnLocation = loc.clone(); // ← already updates in-memory cache
        saveSpawn();
        syncWorldSpawn();
        // Sync EventManager's spawn.yml write too so both paths stay consistent
        plugin.getEventManager().setGlobalSpawn(loc);
    }

    public void teleportToSpawn(Player player) {
        EventManager em = plugin.getEventManager();
        if (em != null && em.isServerLmsEvent() && em.isEventRunning()) {
            if (!player.hasPermission("apex.admin")) {
                player.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                        "&6&lLMS &8» &cYou cannot return to spawn during the Season Finale."));
                return;
            }
        }

        // Exit event cleanly if applicable
        if (em != null) {
            if (em.isSpectating(player)) {
                em.stopSpectating(player); // handles teleport + restore internally
                return;
            }
            if (em.isPlayerInEvent(player)) {
                em.leaveEvent(player); // handles teleport + restore internally
                return;
            }
        }

        TournamentManager tournamentManager = plugin.getTournamentManager();
        if (tournamentManager != null && tournamentManager.isSpectator(player)) {
            tournamentManager.removeSpectator(player);
            return;
        }

        if (em != null) {
            em.clearMinigameSpectator(player);
        } else if (player.getGameMode() == GameMode.SPECTATOR) {
            player.setGameMode(GameMode.SURVIVAL);
            player.setAllowFlight(false);
            player.setFlying(false);
        }

        DuelManager duelManager = plugin.getDuelManager();
        if (duelManager != null && !duelManager.isReleasingFromDuel(player.getUniqueId())
                && duelManager.isSpectating(player)) {
            DuelArena arena = duelManager.getArenaForSpectator(player);
            if (arena != null) {
                duelManager.releasePlayerFromDuel(player, arena, null);
                return;
            }
        }

        teleportToSpawnDirect(player);
    }

    /** Spawn teleport only — no event/duel leave branches (used during duel release to avoid recursion). */
    public void teleportToSpawnDirect(Player player) {
        EventManager em = plugin.getEventManager();
        if (em != null) {
            em.clearMinigameSpectator(player);
        } else if (player.getGameMode() == GameMode.SPECTATOR) {
            player.setGameMode(GameMode.SURVIVAL);
            player.setAllowFlight(false);
            player.setFlying(false);
        }
        Location spawn = getSpawnLocation();
        if (spawn != null) player.teleport(spawn);
    }


    private void loadSpawn() {
        if (spawnFile.exists()) {
            FileConfiguration config = YamlConfiguration.loadConfiguration(spawnFile);
            try {
                String world = config.getString("world");
                double x = config.getDouble("x");
                double y = config.getDouble("y");
                double z = config.getDouble("z");
                float yaw = (float) config.getDouble("yaw");
                float pitch = (float) config.getDouble("pitch");

                if (world == null || world.isEmpty()) {
                    world = config.getString("spawn.world");
                    x = config.getDouble("spawn.x", x);
                    y = config.getDouble("spawn.y", y);
                    z = config.getDouble("spawn.z", z);
                    yaw = (float) config.getDouble("spawn.yaw", yaw);
                    pitch = (float) config.getDouble("spawn.pitch", pitch);
                }

                if (world != null && !world.isEmpty()) {
                    spawnLocation = new Location(Bukkit.getWorld(world), x, y, z, yaw, pitch);
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to load spawn: " + e.getMessage());
            }
        }

        // Fallback to config.yml
        if (spawnLocation == null && plugin.getConfig().contains("spawn.world")) {
            String world = plugin.getConfig().getString("spawn.world");
            double x = plugin.getConfig().getDouble("spawn.x");
            double y = plugin.getConfig().getDouble("spawn.y");
            double z = plugin.getConfig().getDouble("spawn.z");
            float yaw = (float) plugin.getConfig().getDouble("spawn.yaw");
            float pitch = (float) plugin.getConfig().getDouble("spawn.pitch");
            spawnLocation = new Location(Bukkit.getWorld(world), x, y, z, yaw, pitch);
        }

        syncWorldSpawn();
    }

    /** Keeps vanilla first-spawn spread anchored on the plugin spawn, not a stale world marker. */
    private void syncWorldSpawn() {
        if (spawnLocation == null || spawnLocation.getWorld() == null) return;
        spawnLocation.getWorld().setSpawnLocation(
                (int) Math.floor(spawnLocation.getX()),
                (int) Math.floor(spawnLocation.getY()),
                (int) Math.floor(spawnLocation.getZ()));
    }

    private void saveSpawn() {
        if (spawnLocation == null) return;

        FileConfiguration config = new YamlConfiguration();
        config.set("world", spawnLocation.getWorld().getName());
        config.set("x", spawnLocation.getX());
        config.set("y", spawnLocation.getY());
        config.set("z", spawnLocation.getZ());
        config.set("yaw", spawnLocation.getYaw());
        config.set("pitch", spawnLocation.getPitch());

        try {
            config.save(spawnFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save spawn.yml: " + e.getMessage());
        }
    }

    // ✅ COMMAND: /setspawn
    public void onSetSpawnCommand(Player player) {
        setSpawnLocation(player.getLocation());
        player.sendMessage(ChatColor.GREEN + "§aSpawn set!");
        Bukkit.broadcastMessage(ChatColor.GRAY + player.getName() + " §7set spawn location");
    }
}
