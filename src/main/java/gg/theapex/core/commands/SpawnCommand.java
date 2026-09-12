package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SpawnCommand implements CommandExecutor {

    private static final int WARMUP_SECONDS = 5;

    private final ApexCore plugin;
    private final Map<UUID, BukkitTask> pendingTasks = new HashMap<>();
    private final Map<UUID, Location> startLocations = new HashMap<>();

    public SpawnCommand(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(new Listener() {
            @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
            public void onDamageDuringSpawnWarmup(EntityDamageEvent e) {
                if (!(e.getEntity() instanceof Player)) return;
                Player pl = (Player) e.getEntity();
                if (!pendingTasks.containsKey(pl.getUniqueId())) return;
                cancelWarmup(pl.getUniqueId());
                pl.sendMessage(ChatUtil.channel("SPAWN") + ChatUtil.color("&cTeleport cancelled &7— you took damage."));
                TitleUtils.sendActionBar(pl, ChatUtil.color("&6&lSPAWN &8» &cWarmup cancelled &8| &7damage"));
            }

            /**
             * NetworkCore (and similar) still answer {@code /networkcore:spawn}.
             * Route those through ApexCore so FFA/TDM leaveEvent always runs.
             */
            @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
            public void onNamespacedSpawn(PlayerCommandPreprocessEvent e) {
                String raw = e.getMessage();
                if (raw == null) return;
                String token = raw.trim().split("\\s+")[0];
                if (token.isEmpty() || token.charAt(0) != '/') return;
                int colon = token.indexOf(':');
                if (colon < 0) return;
                String root = token.substring(colon + 1).toLowerCase();
                if (!root.equals("spawn") && !root.equals("home")) return;
                e.setCancelled(true);
                onCommand(e.getPlayer(), null, root, new String[0]);
            }
        }, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cOnly players can use this command."));
            return true;
        }

        Player player = (Player) sender;
        UUID uuid = player.getUniqueId();

        if (plugin.getClanWarManager() != null && plugin.getClanWarManager().getFights() != null
                && plugin.getClanWarManager().getFights().isInFight(player)) {
            player.sendMessage(ChatUtil.color("&6&l⚔ TEAM WAR &8» &cFinish the fight."));
            return true;
        }
        if (plugin.getWagerManager() != null && plugin.getWagerManager().isInWager(player)) {
            player.sendMessage(ChatUtil.color("&6&lRANKED &8» &cFinish the fight."));
            return true;
        }
        if (plugin.getSeriesManager() != null && plugin.getSeriesManager().isInSeries(player)) {
            player.sendMessage(ChatUtil.color("&6&lSERIES &8» &cFinish the series."));
            return true;
        }

        // Cancel pending warmup
        if (pendingTasks.containsKey(uuid)) {
            cancelWarmup(uuid);
            player.sendMessage(ChatUtil.channel("SPAWN") + ChatUtil.color("&cWarmup cancelled."));
            return true;
        }

        // Spectator (minigame / duel / tournament): flying cancels warmup, and
        // combat tag often lingers after a death — let them out immediately.
        if (shouldSkipSpawnWarmup(player)) {
            doTeleport(player);
            return true;
        }

        // Combat check
        if (plugin.getCombatManager().isTagged(player)) {
            player.sendMessage(ChatUtil.channel("SPAWN") + ChatUtil.color("&cYou cannot teleport while in combat."));
            return true;
        }

        // Staff bypass — instant teleport
        if (player.hasPermission("apex.staff")) {
            doTeleport(player);
            return true;
        }

        final Location origin = player.getLocation().clone();
        startLocations.put(uuid, origin);

        player.sendMessage(ChatUtil.channel("SPAWN") + ChatUtil.color("&7Teleporting in &e" + WARMUP_SECONDS + "s&7. Don't move or take damage."));
        TitleUtils.sendActionBar(player, ChatUtil.color("&7Teleporting in &6" + WARMUP_SECONDS + "&7s..."));

        BukkitTask task = new BukkitRunnable() {
            int remaining = WARMUP_SECONDS;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancelWarmup(uuid);
                    return;
                }

                // Movement check
                Location current = player.getLocation();
                Location start = startLocations.get(uuid);
                if (start != null && (Math.abs(current.getX() - start.getX()) > 0.5
                        || Math.abs(current.getZ() - start.getZ()) > 0.5)) {
                    cancelWarmup(uuid);
                    player.sendMessage(ChatUtil.channel("SPAWN") + ChatUtil.color("&cTeleport cancelled &7— you moved."));
                    TitleUtils.sendActionBar(player, ChatUtil.color("&6&lSPAWN &8» &cWarmup cancelled &8| &7moved"));
                    return;
                }

                // Combat check mid-warmup
                if (plugin.getCombatManager().isTagged(player)) {
                    cancelWarmup(uuid);
                    player.sendMessage(ChatUtil.channel("SPAWN") + ChatUtil.color("&cTeleport cancelled &7— you entered combat."));
                    TitleUtils.sendActionBar(player, ChatUtil.color("&6&lSPAWN &8» &cWarmup cancelled &8| &7combat"));
                    return;
                }

                remaining--;

                if (remaining <= 0) {
                    cancelWarmup(uuid);
                    doTeleport(player);
                } else {
                    TitleUtils.sendActionBar(player, ChatUtil.color("&7Teleporting in &6" + remaining + "&7s..."));
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);

        pendingTasks.put(uuid, task);
        return true;
    }

    private boolean shouldSkipSpawnWarmup(Player player) {
        EventManager em = plugin.getEventManager();
        if (em != null && em.isPassiveSpectator(player)) return true;
        TournamentManager tm = plugin.getTournamentManager();
        if (tm != null && (tm.isSpectator(player) || tm.isMatchSpectator(player))) return true;
        DuelManager dm = plugin.getDuelManager();
        return dm != null && dm.isSpectating(player);
    }

    private void doTeleport(Player player) {
        try {
            plugin.getSpawnManager().teleportToSpawn(player);
            player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1.2f);
            player.sendMessage(ChatUtil.channel("SPAWN") + ChatUtil.color("&7Teleported to Spawn"));
            TitleUtils.sendActionBar(player, ChatUtil.color("&6&lSPAWN"));
        } catch (Exception e) {
            player.sendMessage(ChatUtil.channel("SPAWN") + ChatUtil.color("&cTeleport failed. Please contact staff."));
            plugin.getLogger().warning("Spawn teleport failed for " + player.getName() + ": " + e.getMessage());
        }
    }

    private void cancelWarmup(UUID uuid) {
        BukkitTask task = pendingTasks.remove(uuid);
        if (task != null) task.cancel();
        startLocations.remove(uuid);
    }
}
