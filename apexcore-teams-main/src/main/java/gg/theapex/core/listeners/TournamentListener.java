package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentMatch;
import gg.theapex.core.tournament.TournamentMessages;
import gg.theapex.core.tournament.TournamentTeam;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TournamentListener implements Listener {

    private final ApexCore plugin;
    /** Keep auto-respawn for tournament flow, but long enough for the vanilla death-fall pose. */
    private static final long TOURNAMENT_FORCE_RESPAWN_DELAY_TICKS = 20L;

    private static final Set<String> BLOCKED_LOBBY_COMMANDS = new HashSet<>(Arrays.asList(
            "ec", "echest", "enderchest",
            "pv", "playervault", "vault",
            "shop", "kit", "kits",
            "tinker", "auction", "ah", "trade", "coinflip",
            "fix", "enchant", "enchantlist", "xpbottle",
            "crate", "crates", "envoy"
    ));
    private static final Set<String> ALLOWED_LOBBY_COMMANDS = new HashSet<>(Arrays.asList(
            "t", "tournament", "tourney",
            "msg", "tell", "w", "r", "reply", "report", "help"
    ));

    private static final class PendingTournamentDeath {
        final TournamentTeam winnerTeam;
        final TournamentTeam loserTeam;
        final TournamentMatch match;
        final Location deathLoc;

        PendingTournamentDeath(TournamentTeam winnerTeam, TournamentTeam loserTeam,
                               TournamentMatch match, Location deathLoc) {
            this.winnerTeam = winnerTeam;
            this.loserTeam = loserTeam;
            this.match = match;
            this.deathLoc = deathLoc;
        }
    }

    private final Map<UUID, PendingTournamentDeath> pendingDeaths = new ConcurrentHashMap<>();

    public TournamentListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void clearPendingDeath(UUID uuid) {
        pendingDeaths.remove(uuid);
    }

    public void clearAllPendingDeaths() {
        pendingDeaths.clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player p = event.getPlayer();
        TournamentManager tm = plugin.getTournamentManager();
        if (tm.isInActiveMatch(p)) {
            String cmd = normalizeCommand(event.getMessage());
            if (tm.isCommandBlocked(cmd)) {
                event.setCancelled(true);
                TournamentMessages.send(p, "&cThat command is blocked during a match.");
            }
            return;
        }
        if (!tm.isInWaitingLobby(p)) return;

        String cmd = normalizeCommand(event.getMessage());
        if (cmd.length() < 2 || cmd.charAt(0) != '/') return;
        String root = cmd.substring(1).split(" ")[0].toLowerCase();
        if (root.contains(":")) root = root.substring(root.indexOf(':') + 1);

        if (BLOCKED_LOBBY_COMMANDS.contains(root) || !ALLOWED_LOBBY_COMMANDS.contains(root)) {
            event.setCancelled(true);
            p.sendMessage(ChatUtil.color("&c&l! &7You cannot use &f/" + root + " &7while in the tournament lobby."));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInterRoundDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player victim = (Player) event.getEntity();
        TournamentManager tm = plugin.getTournamentManager();
        if (!tm.isInterRoundProtected(victim) && !tm.isMatchSpectator(victim) && !tm.isSpectator(victim)) return;
        event.setCancelled(true);
        victim.setFireTicks(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpectatorDealDamage(EntityDamageByEntityEvent event) {
        Player attacker = null;
        if (event.getDamager() instanceof Player) {
            attacker = (Player) event.getDamager();
        } else if (event.getDamager() instanceof Projectile) {
            Projectile projectile = (Projectile) event.getDamager();
            if (projectile.getShooter() instanceof Player) {
                attacker = (Player) projectile.getShooter();
            }
        }
        if (attacker == null) return;
        TournamentManager tm = plugin.getTournamentManager();
        if (!tm.isMatchSpectator(attacker) && !tm.isSpectator(attacker)) return;
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFriendlyFire(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        if (!(event.getDamager() instanceof Player)) return;

        Player victim = (Player) event.getEntity();
        Player attacker = (Player) event.getDamager();
        TournamentManager tm = plugin.getTournamentManager();
        if (!tm.isInActiveMatch(victim) || !tm.isInActiveMatch(attacker)) return;

        TournamentMatch match = tm.getMatch(victim);
        if (match == null || match != tm.getMatch(attacker)) return;

        TournamentTeam victimTeam = match.getTeam(victim);
        TournamentTeam attackerTeam = match.getTeam(attacker);
        if (victimTeam != null && victimTeam.equals(attackerTeam)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLobbyDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player victim = (Player) event.getEntity();
        TournamentManager tm = plugin.getTournamentManager();
        if (!tm.isInWaitingLobby(victim)) return;
        event.setCancelled(true);
        victim.setFireTicks(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLobbyPvp(EntityDamageByEntityEvent event) {
        Player attacker = null;
        if (event.getDamager() instanceof Player) {
            attacker = (Player) event.getDamager();
        } else if (event.getDamager() instanceof Projectile) {
            Projectile projectile = (Projectile) event.getDamager();
            if (projectile.getShooter() instanceof Player) {
                attacker = (Player) projectile.getShooter();
            }
        }

        Player victim = null;
        if (event.getEntity() instanceof Player) {
            victim = (Player) event.getEntity();
        }

        TournamentManager tm = plugin.getTournamentManager();
        if (attacker != null && tm.isInWaitingLobby(attacker)) {
            event.setCancelled(true);
            return;
        }
        if (victim != null && tm.isInWaitingLobby(victim)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        TournamentManager tm = plugin.getTournamentManager();

        if (!tm.isInActiveMatch(p)) return;

        event.getDrops().clear();
        event.setDroppedExp(0);
        event.setDeathMessage(null);
        p.setFireTicks(0);

        TournamentMatch match = tm.getMatch(p);
        if (match == null) return;

        TournamentTeam loserTeam = match.getTeam(p);
        TournamentTeam winnerTeam = match.getOpponent(p);
        if (loserTeam == null || winnerTeam == null) return;

        Location deathLoc = p.getLocation().clone();
        pendingDeaths.put(p.getUniqueId(), new PendingTournamentDeath(winnerTeam, loserTeam, match, deathLoc));

        new BukkitRunnable() {
            @Override
            public void run() {
                if (p.isOnline() && p.isDead()) {
                    p.spigot().respawn();
                }
            }
        }.runTaskLater(plugin, TOURNAMENT_FORCE_RESPAWN_DELAY_TICKS);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        PendingTournamentDeath pending = pendingDeaths.remove(p.getUniqueId());
        if (pending == null) {
            p.setFireTicks(0);
            return;
        }

        TournamentManager tm = plugin.getTournamentManager();
        Location respawnLoc = null;
        if (pending.match.isSeries()) {
            respawnLoc = tm.getArenaRespawnLocation(p, pending.match);
        }
        if (respawnLoc == null && pending.deathLoc != null && pending.deathLoc.getWorld() != null) {
            respawnLoc = pending.deathLoc;
        }
        if (respawnLoc != null) {
            event.setRespawnLocation(respawnLoc);
        }

        final Location deathLoc = pending.deathLoc;
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!p.isOnline()) return;
                p.setFireTicks(0);

                TournamentManager tm = plugin.getTournamentManager();
                if (!tm.getActiveMatches().containsValue(pending.match)) return;
                if (tm.isMatchInInterRoundReset(pending.match)) {
                    tm.protectInterRoundRespawn(p, pending.match);
                    return;
                }

                tm.onPlayerEliminatedInMatch(p, pending.match, deathLoc);
            }
        }.runTaskLater(plugin, 1L);
    }

    @EventHandler
    public void onItemDrop(PlayerDropItemEvent event) {
        TournamentManager tm = plugin.getTournamentManager();
        Player p = event.getPlayer();
        if (tm.isInActiveMatch(p)) {
            event.setCancelled(true);
            TournamentMessages.send(p, "&cYou cannot drop items during a match.");
            return;
        }
        if (tm.isInWaitingLobby(p)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockBreak(BlockBreakEvent event) {
        TournamentManager tm = plugin.getTournamentManager();
        Player p = event.getPlayer();
        if (tm.isInActiveMatch(p) || tm.isInWaitingLobby(p)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockPlace(BlockPlaceEvent event) {
        TournamentManager tm = plugin.getTournamentManager();
        Player p = event.getPlayer();
        if (tm.isInActiveMatch(p) || tm.isInWaitingLobby(p)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPhysicalInteract(PlayerInteractEvent event) {
        if (plugin.getTournamentManager().isSpectator(event.getPlayer())) {
            event.setCancelled(true);
            return;
        }
        Player p = event.getPlayer();
        TournamentManager tm = plugin.getTournamentManager();
        if (event.getAction() == Action.PHYSICAL
                && (tm.isInActiveMatch(p) || tm.isInWaitingLobby(p))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        handleDisconnect(event.getPlayer());
    }

    @EventHandler
    public void onKick(PlayerKickEvent event) {
        handleDisconnect(event.getPlayer());
    }

    private void handleDisconnect(Player p) {
        pendingDeaths.remove(p.getUniqueId());
        plugin.getTournamentManager().onPlayerQuit(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.getTournamentManager().onPlayerJoin(event.getPlayer());
    }

    private static String normalizeCommand(String message) {
        if (message == null || message.isEmpty()) return "";
        String cmd = message.split(" ")[0].toLowerCase();
        if (cmd.contains(":")) {
            cmd = "/" + cmd.split(":")[1];
        }
        return cmd;
    }
}
