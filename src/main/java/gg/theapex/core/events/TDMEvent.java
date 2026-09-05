package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import gg.theapex.core.hooks.LunarNametagHook;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.*;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Fish;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.stream.Collectors;

public class TDMEvent extends GameEvent implements Listener {

    // ── Config ────────────────────────────────────────────────────────────────
    private static final int DEFAULT_TIME_LIMIT = 600;

    // ── State ─────────────────────────────────────────────────────────────────
    private final List<UUID> redTeam  = new ArrayList<>();
    private final List<UUID> blueTeam = new ArrayList<>();
    private final Map<UUID, Integer> kills   = new HashMap<>();
    private final Map<UUID, String>  teamMap = new HashMap<>();
    // Tracks players who have been eliminated this round (no respawn in TDM elimination mode)
    private final Set<UUID> eliminated = new HashSet<>();

    private final Location redSpawn;
    private final Location blueSpawn;
    private final Location specSpawn;

    private BukkitTask timerTask;
    private int timeLimit;

    private boolean ended = false;

    // ─────────────────────────────────────────────────────────────────────────

    public TDMEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName   = mapName;
        this.redSpawn  = manager.getLocation("tdm", mapName, "team1");
        this.blueSpawn = manager.getLocation("tdm", mapName, "team2");
        this.specSpawn = manager.getLocation("tdm", mapName, "spectator");
    }

    @Override public String getName() { return "Team Deathmatch"; }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Override
    public void onStart() {
        Set<UUID> players = manager.getPlayers();
        if (players.size() < 2) { manager.endEvent("Not enough players."); return; }
        if (redSpawn == null || blueSpawn == null) { manager.endEvent("Spawns not set."); return; }

        ended     = false;
        timeLimit = DEFAULT_TIME_LIMIT;
        eliminated.clear();

        Bukkit.getPluginManager().registerEvents(this, plugin);

        List<UUID> all = new ArrayList<>(players);
        Collections.shuffle(all);
        int mid = all.size() / 2;
        for (int i = 0; i < mid; i++)          addToTeam(all.get(i), "red");
        for (int i = mid; i < all.size(); i++) addToTeam(all.get(i), "blue");

        for (UUID uuid : players) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(20);
            p.setFoodLevel(20);
            p.setFireTicks(0);
            giveKit(p);
            p.teleport(redTeam.contains(uuid) ? redSpawn : blueSpawn);
        }

        LunarNametagHook.refreshAll();
        LunarNametagHook.refreshAllClanTeams();

        manager.broadcast("&c&lRED &8(" + redTeam.size() + ") &7vs &9&lBLUE &8(" + blueTeam.size() + ")");
        manager.broadcast("&7Wipe the enemy team to win! &810 min time limit.");

        timerTask = new BukkitRunnable() {
            @Override public void run() {
                if (ended || !manager.isEventRunning()) { cancel(); return; }
                if (timeLimit <= 0) {
                    endGame(resolveTimeLimitWinner(), resolveTimeLimitTeam());
                    cancel();
                    return;
                }
                if (timeLimit == 300 || timeLimit == 120 || timeLimit == 60
                        || timeLimit == 30 || timeLimit == 10) {
                    manager.broadcast("&6&lTDM &8» &7" + formatTime(timeLimit) + " remaining!");
                }
                timeLimit--;
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    @Override
    public void onStop() {
        ended = true;
        HandlerList.unregisterAll(this);
        if (timerTask != null) { timerTask.cancel(); timerTask = null; }
        redTeam.clear();
        blueTeam.clear();
        kills.clear();
        teamMap.clear();
        eliminated.clear();
        LunarNametagHook.refreshAll();
        LunarNametagHook.refreshAllClanTeams();
    }

    // ── Listeners ─────────────────────────────────────────────────────────────

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        if (!manager.isPlayerInEvent(victim)) return;

        Player damager = resolveAttacker(e.getDamager());
        if (damager != null && !manager.isPlayerInEvent(damager)) {
            e.setCancelled(true);
            return;
        }
        if (damager == null) return;

        String vTeam = teamMap.get(victim.getUniqueId());
        String dTeam = teamMap.get(damager.getUniqueId());
        if (vTeam != null && vTeam.equals(dTeam)) {
            e.setCancelled(true);
            damager.sendMessage(ChatUtil.color("&c✗ Friendly fire is disabled!"));
        }
    }

    /** Resolves the player attacker from a direct hit or Arrow/FishHook projectile. */
    private Player resolveAttacker(Object damager) {
        if (damager instanceof Player) return (Player) damager;
        if (damager instanceof Projectile) {
            ProjectileSource src = ((Projectile) damager).getShooter();
            if (src instanceof Player) return (Player) src;
        }
        return null;
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        if (!manager.isPlayerInEvent(victim)) return;

        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setDeathMessage(null);

        plugin.getStatsManager().addStat(victim.getUniqueId(), "tdm_deaths", 1);

        Player killer = victim.getKiller();
        if (killer != null && manager.isPlayerInEvent(killer) && !killer.equals(victim)) {
            String vTeam = teamMap.get(victim.getUniqueId());
            String kTeam = teamMap.get(killer.getUniqueId());

            if (vTeam != null && !vTeam.equals(kTeam)) {
                kills.merge(killer.getUniqueId(), 1, Integer::sum);
                plugin.getStatsManager().addStat(killer.getUniqueId(), "tdm_kills", 1);

                String teamColor = "red".equals(kTeam) ? "&c" : "&9";
                manager.broadcast(teamColor + killer.getName() + " &7eliminated &c" + victim.getName()
                        + " &8[&7Red &c" + getTeamScore("red") + " &8| &7Blue &9" + getTeamScore("blue") + "&8]");
            }
        } else {
            manager.broadcast("&c" + victim.getName() + " &7died.");
        }

        // Mark eliminated — spectator after the player clicks respawn on the death screen.
        eliminated.add(victim.getUniqueId());

        // Check for team wipe on the next tick after elimination is recorded.
        new BukkitRunnable() {
            @Override public void run() { checkTeamWipe(); }
        }.runTaskLater(plugin, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        if (!eliminated.contains(p.getUniqueId())) return;
        if (ended || !manager.isEventRunning()) return;
        if (specSpawn == null) return;

        Location spec = specSpawn.clone();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (ended) return;
            manager.applyEliminatedSpectator(p, spec);
        }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        if (!teamMap.containsKey(uuid)) return;
        removeFromTeams(uuid);
        checkForfeit();
        // NOTE: do NOT call manager.leaveEvent() here.
        // EventListener.onQuit() already handles that, which then calls onPlayerQuit().
    }

    // ── GameEvent Overrides ───────────────────────────────────────────────────

    @Override
    public void onPlayerJoin(Player p) {
        p.setGameMode(GameMode.SPECTATOR);
        if (specSpawn != null) p.teleport(specSpawn);
        p.sendMessage(ChatUtil.color("&6&lTDM &8» &7Match in progress. You are spectating."));
        manager.offerSpectatorExit(p, false);
    }

    @Override
    public void onPlayerQuit(Player p) {
        UUID uuid = p.getUniqueId();
        removeFromTeams(uuid);
        checkForfeit();
        LunarNametagHook.refreshAllClanTeams();
        if (plugin.getClanManager() != null) {
            LunarNametagHook.updateTeamTag(p, plugin.getClanManager().getClanByPlayer(p));
        }
    }

    @Override public void onPlayerDeath(Player p) { /* handled entirely by @EventHandler onDeath — no action needed here */ }

    // ── Win Conditions ────────────────────────────────────────────────────────

    /**
     * Called every time a player is eliminated. Checks whether all alive (non-eliminated,
     * non-quit) players on one team are gone — if so, the other team wins immediately.
     */
    private void checkTeamWipe() {
        if (ended || !manager.isEventRunning()) return;

        boolean redAllGone  = redTeam.stream().allMatch(u -> eliminated.contains(u));
        boolean blueAllGone = blueTeam.stream().allMatch(u -> eliminated.contains(u));

        // Need at least one actual team member (size > 0) to declare a wipe
        boolean redHas  = !redTeam.isEmpty();
        boolean blueHas = !blueTeam.isEmpty();

        if (redHas && blueHas) {
            if (redAllGone && blueAllGone) {
                endGame("&7Draw — both teams wiped!", null);
            } else if (redAllGone) {
                endGame("&9&lBLUE TEAM WINS! &7(Red team eliminated!)", "blue");
            } else if (blueAllGone) {
                endGame("&c&lRED TEAM WINS! &7(Blue team eliminated!)", "red");
            }
        }
    }

    private void checkForfeit() {
        if (ended || !manager.isEventRunning()) return;

        boolean redHasActivePlayers  = redTeam.stream().anyMatch(u -> !eliminated.contains(u));
        boolean blueHasActivePlayers = blueTeam.stream().anyMatch(u -> !eliminated.contains(u));

        if (!redHasActivePlayers && !blueHasActivePlayers) {
            endGame("&7Draw — all players left.", null);
        } else if (!redHasActivePlayers && !redTeam.isEmpty()) {
            endGame("&9&lBLUE TEAM WINS! &7(Red team forfeited)", "blue");
        } else if (!blueHasActivePlayers && !blueTeam.isEmpty()) {
            endGame("&c&lRED TEAM WINS! &7(Blue team forfeited)", "red");
        }
    }

    private String resolveTimeLimitWinner() {
        int redKills  = redTeam.stream().mapToInt(u  -> kills.getOrDefault(u, 0)).sum();
        int blueKills = blueTeam.stream().mapToInt(u -> kills.getOrDefault(u, 0)).sum();

        if (redKills > blueKills)  return "&c&lRED TEAM WINS! &7(" + redKills + " vs " + blueKills + " kills)";
        if (blueKills > redKills)  return "&9&lBLUE TEAM WINS! &7(" + blueKills + " vs " + redKills + " kills)";
        return "&7It's a &e&lDRAW! &8(" + redKills + " kills each)";
    }

    /**
     * Resolves the winning team string for time-limit outcomes.
     * Returns "red", "blue", or null for a draw.
     */
    private String resolveTimeLimitTeam() {
        int redKills  = redTeam.stream().mapToInt(u  -> kills.getOrDefault(u, 0)).sum();
        int blueKills = blueTeam.stream().mapToInt(u -> kills.getOrDefault(u, 0)).sum();
        if (redKills > blueKills)  return "red";
        if (blueKills > redKills)  return "blue";
        return null;
    }

    /**
     * FIX: endGame now takes an explicit winningTeam parameter ("red" | "blue" | null).
     * Previously used msg.contains("RED") / msg.contains("BLUE") which broke when
     * both team names appeared in the same message string.
     *
     * @param msg         Display message broadcast to all players.
     * @param winningTeam "red", "blue", or null for draw.
     */
    private void endGame(String msg, String winningTeam) {
        if (ended) return;
        ended = true;
        if (timerTask != null) { timerTask.cancel(); timerTask = null; }

        // Determine winner list from explicit team parameter — no string parsing
        List<UUID> winners = null;
        if ("red".equals(winningTeam))       winners = new ArrayList<>(redTeam);
        else if ("blue".equals(winningTeam)) winners = new ArrayList<>(blueTeam);

        EventManager.MinigameWinReward rewardPerWinner = EventManager.MinigameWinReward.NONE;
        if (winners != null) {
            for (UUID uuid : winners) {
                plugin.getStatsManager().addStat(uuid, "wins", 1);
                plugin.getStatsManager().addStat(uuid, "tdm_wins", 1);
                Player winner = Bukkit.getPlayer(uuid);
                if (winner != null) rewardPerWinner = manager.giveToken(winner, 1);
            }
        }

        if (winners != null && !winners.isEmpty()) {
            manager.announceTeamMinigameWin(
                    msg,
                    "&8» &cRed &7kills: &c" + getTeamScore("red")
                            + " &8| &9Blue &7kills: &9" + getTeamScore("blue"),
                    1, rewardPerWinner);
        } else {
            manager.broadcast("");
            manager.broadcast(msg);
            manager.broadcast("&8» &cRed &7kills: &c" + getTeamScore("red")
                    + " &8| &9Blue &7kills: &9" + getTeamScore("blue"));
            manager.broadcast("");
        }

        Bukkit.getScheduler().runTask(plugin,
                () -> manager.endEvent(ChatColor.stripColor(ChatUtil.color(msg))));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void addToTeam(UUID uuid, String team) {
        teamMap.put(uuid, team);
        if ("red".equals(team)) redTeam.add(uuid);
        else blueTeam.add(uuid);
    }

    private void removeFromTeams(UUID uuid) {
        teamMap.remove(uuid);
        redTeam.remove(uuid);
        blueTeam.remove(uuid);
        kills.remove(uuid);
        eliminated.remove(uuid);
    }

    public int getTeamScore(String team) {
        List<UUID> t = "red".equals(team) ? redTeam : blueTeam;
        return t.stream().mapToInt(u -> kills.getOrDefault(u, 0)).sum();
    }

    /** {@code "red"}, {@code "blue"}, or {@code null} if the player is not on a TDM side. */
    public String getTeam(UUID uuid) {
        return uuid == null ? null : teamMap.get(uuid);
    }

    public int getTimeRemaining() {
        return Math.max(0, timeLimit);
    }

    public int getPlayerKills(UUID uuid) {
        return uuid == null ? 0 : kills.getOrDefault(uuid, 0);
    }

    public int getAliveCount(String team) {
        List<UUID> t = "red".equals(team) ? redTeam : blueTeam;
        int n = 0;
        for (UUID u : t) {
            if (!eliminated.contains(u)) n++;
        }
        return n;
    }

    public List<String> getAliveNames(String team) {
        List<UUID> t = "red".equals(team) ? redTeam : blueTeam;
        List<String> names = new ArrayList<String>();
        for (UUID u : t) {
            if (eliminated.contains(u)) continue;
            Player p = Bukkit.getPlayer(u);
            names.add(p != null ? p.getName() : "?");
        }
        return names;
    }

    public boolean isEliminated(UUID uuid) {
        return uuid != null && eliminated.contains(uuid);
    }

    public boolean isEnded() {
        return ended;
    }

    /**
     * Online players on {@code viewerId}'s TDM side, excluding the viewer.
     * Eliminated spectators stay on the roster so they can still track teammates.
     */
    public List<Player> getOnlineTeammates(UUID viewerId) {
        String team = getTeam(viewerId);
        if (team == null) return Collections.emptyList();
        List<UUID> roster = "red".equals(team) ? redTeam : blueTeam;
        List<Player> out = new ArrayList<Player>();
        for (UUID u : roster) {
            if (u.equals(viewerId)) continue;
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) out.add(p);
        }
        return out;
    }

    /** Running TDM, or {@code null} if none. */
    public static TDMEvent activeOf(ApexCore plugin) {
        if (plugin == null || plugin.getEventManager() == null) return null;
        if (!plugin.getEventManager().isEventRunning()) return null;
        GameEvent current = plugin.getEventManager().getCurrentEvent();
        if (!(current instanceof TDMEvent)) return null;
        TDMEvent tdm = (TDMEvent) current;
        return tdm.ended ? null : tdm;
    }

    public static String formatTimeDisplay(int seconds) {
        return seconds >= 60
                ? (seconds / 60) + "m " + (seconds % 60) + "s"
                : seconds + "s";
    }

    private String formatTime(int seconds) {
        return formatTimeDisplay(seconds);
    }

    private void giveKit(Player p) {
        EventKits.applyStandardPvpKit(p);
    }
}
