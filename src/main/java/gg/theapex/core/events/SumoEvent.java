package gg.theapex.core.events;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class SumoEvent extends GameEvent implements Listener {

    // ── State ─────────────────────────────────────────────────────────────────
    private final List<UUID> queue = new ArrayList<>();
    private UUID fighter1          = null;
    private UUID fighter2          = null;

    private final Location spawn1;
    private final Location spawn2;
    private final Location specSpawn;
    private final String   regionName;

    private boolean    fightActive  = false;
    private boolean    countingDown = false;
    private BukkitTask heartbeat;

    // ─────────────────────────────────────────────────────────────────────────

    public SumoEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName    = mapName;
        this.spawn1     = manager.getLocation("sumo", mapName, "team1");
        this.spawn2     = manager.getLocation("sumo", mapName, "team2");
        this.specSpawn  = manager.getLocation("sumo", mapName, "spectator");
        this.regionName = plugin.getConfig().getString(
                "events.sumo.regions." + mapName.toLowerCase(), "sumo_" + mapName.toLowerCase());
    }

    @Override public String getName() { return "Sumo"; }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Override
    public void onStart() {
        Set<UUID> lobby = manager.getPlayers();
        if (lobby.size() < 2 || spawn1 == null || spawn2 == null) {
            manager.endEvent("Setup error: not enough players or spawns missing.");
            return;
        }

        Bukkit.getPluginManager().registerEvents(this, plugin);
        queue.clear();
        fighter1 = null;
        fighter2 = null;
        fightActive = false;
        countingDown = false;
        queue.addAll(lobby);
        Collections.shuffle(queue);

        for (UUID uuid : queue) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.setGameMode(GameMode.SPECTATOR);
            p.setLevel(0);
            p.setExp(0f);
            if (specSpawn != null) p.teleport(specSpawn);
        }

        manager.broadcast("&6&lSUMO &8» &eTournament starting! &7"
                + queue.size() + " players in queue.");

        heartbeat = Bukkit.getScheduler().runTaskTimer(plugin, () ->
                queue.removeIf(uuid -> Bukkit.getPlayer(uuid) == null), 20L, 20L);

        nextRound();
    }

    @Override
    public void onStop() {
        HandlerList.unregisterAll(this);
        if (heartbeat != null) { heartbeat.cancel(); heartbeat = null; }
        queue.clear();
        fighter1     = null;
        fighter2     = null;
        fightActive  = false;
        countingDown = false;
    }

    // ── Round Logic ───────────────────────────────────────────────────────────

    private void nextRound() {
        if (!manager.isEventRunning()) return;
        queue.removeIf(uuid -> Bukkit.getPlayer(uuid) == null);

        if (queue.size() < 2) {
            if (queue.size() == 1) {
                Player winner = Bukkit.getPlayer(queue.get(0));
                if (winner != null) {
                    plugin.getStatsManager().addStat(winner.getUniqueId(), "wins", 1);
                    plugin.getStatsManager().addStat(winner.getUniqueId(), "sumo_wins", 1);
                    EventManager.MinigameWinReward reward = manager.giveToken(winner, 1);
                    manager.announceMinigameWinner(
                            "&6&lSUMO &8» &e" + winner.getName() + " &7wins the tournament!",
                            "&7Knocked out every opponent. &6&lGG",
                            1, reward);
                }
            } else {
                manager.broadcast("&6&lSUMO &8» &cNo players remaining. Draw.");
            }
            Bukkit.getScheduler().runTask(plugin, () -> manager.endEvent("Tournament Over"));
            return;
        }

        fighter1 = queue.remove(0);
        fighter2 = queue.remove(0);

        Player p1 = Bukkit.getPlayer(fighter1);
        Player p2 = Bukkit.getPlayer(fighter2);

        if (p1 == null) { if (p2 != null) queue.add(fighter2); fighter1 = null; fighter2 = null; nextRound(); return; }
        if (p2 == null) { queue.add(fighter1); fighter1 = null; fighter2 = null; nextRound(); return; }

        fightActive  = false;
        countingDown = true;

        p1.setGameMode(GameMode.SURVIVAL); clearKit(p1); p1.teleport(spawn1);
        p2.setGameMode(GameMode.SURVIVAL); clearKit(p2); p2.teleport(spawn2);

        manager.broadcast("&6&lSUMO &8» &e" + p1.getName()
                + " &7vs &e" + p2.getName()
                + " &8· &7Queue: &e" + queue.size());

        new BukkitRunnable() {
            int count = 3;
            @Override public void run() {
                if (!manager.isEventRunning()) { cancel(); return; }
                if (count <= 0) {
                    fightActive  = true;
                    countingDown = false;
                    // FIX: use TitleUtils instead of broken inline reflection
                    sendTitleToFighters("&a&lFIGHT!", "");
                    playSound(Sound.ENDERDRAGON_GROWL, 1f);
                    cancel();
                    return;
                }
                String col = count == 1 ? "&c" : count == 2 ? "&6" : "&e";
                sendTitleToFighters(col + "&l" + count, "&7Get Ready...");
                playSound(Sound.NOTE_PLING, 2f);
                count--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void eliminate(UUID loser, UUID winner) {
        if (!fightActive && !countingDown) return;
        fightActive  = false;
        countingDown = false;

        Player loserP  = Bukkit.getPlayer(loser);
        Player winnerP = Bukkit.getPlayer(winner);

        if (loserP != null) {
            loserP.setGameMode(GameMode.SPECTATOR);
            loserP.setHealth(20.0);
            if (specSpawn != null) loserP.teleport(specSpawn);
            manager.offerSpectatorExit(loserP, true);
        }

        if (winnerP != null) {
            manager.broadcast("&6&lSUMO &8» &e" + winnerP.getName()
                    + " &7wins the round! &8Back to queue.");
            winnerP.setGameMode(GameMode.SPECTATOR);
            winnerP.setHealth(20.0);
            if (specSpawn != null) winnerP.teleport(specSpawn);
            queue.add(winner);
        }

        fighter1 = null;
        fighter2 = null;

        new BukkitRunnable() {
            @Override public void run() { nextRound(); }
        }.runTaskLater(plugin, 40L);
    }

    // ── Listeners ─────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        if (!isFighter(victim.getUniqueId())) return;

        Player attacker = null;
        if (e.getDamager() instanceof Player) {
            attacker = (Player) e.getDamager();
        }

        // Keep countdown and non-fighter griefing protected.
        if (!fightActive || attacker == null || !isFighter(attacker.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        // Active fighter-vs-fighter hits should apply knockback but never HP damage.
        e.setDamage(0.0D);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEnvironmentalDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (e instanceof EntityDamageByEntityEvent) return; // handled above
        UUID uuid = ((Player) e.getEntity()).getUniqueId();
        if (!isFighter(uuid)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.VOID) {
            // Cancel everything except void (void is handled by onVoid below)
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onVoid(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        UUID uuid = ((Player) e.getEntity()).getUniqueId();
        if (!isFighter(uuid)) return;

        if (e.getCause() == EntityDamageEvent.DamageCause.VOID) {
            e.setCancelled(true);
            UUID other = uuid.equals(fighter1) ? fighter2 : fighter1;
            if (other != null) eliminate(uuid, other);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        if (!isFighter(uuid)) return;

        if (countingDown) {
            if (e.getFrom().getBlockX() != e.getTo().getBlockX()
                    || e.getFrom().getBlockZ() != e.getTo().getBlockZ()) {
                Location freeze = e.getFrom().clone();
                freeze.setPitch(e.getTo().getPitch());
                freeze.setYaw(e.getTo().getYaw());
                e.setTo(freeze);
            }
            return;
        }

        if (!fightActive) return;

        Location to = e.getTo();
        ProtectedRegion reg = getRegion();

        boolean outOfRegion = reg != null
                && !reg.contains(to.getBlockX(), to.getBlockY(), to.getBlockZ());
        boolean fellOff = to.getY() < (spawn1.getY() - 3);

        if (outOfRegion || fellOff) {
            UUID other = uuid.equals(fighter1) ? fighter2 : fighter1;
            if (other != null) eliminate(uuid, other);
        }
    }

    @EventHandler
    public void onFoodChange(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (isFighter(((Player) e.getEntity()).getUniqueId()))
            e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        queue.remove(uuid);
        if (isFighter(uuid)) {
            UUID other = uuid.equals(fighter1) ? fighter2 : fighter1;
            if (other != null) eliminate(uuid, other);
        }
    }

    // ── GameEvent Overrides ───────────────────────────────────────────────────

    @Override
    public void onPlayerJoin(Player p) {
        p.setGameMode(GameMode.SPECTATOR);
        if (specSpawn != null) p.teleport(specSpawn);
        p.sendMessage(ChatUtil.color("&6&lSUMO &8» &7Tournament in progress. You are spectating."));
        manager.offerSpectatorExit(p, false);
    }

    @Override
    public void onPlayerQuit(Player p) {
        // Called by EventManager.leaveEvent() — directly clean internal state.
        // Do NOT call onQuit() here — that would create a re-entry loop since
        // EventListener.onQuit already fired the quit path before this.
        UUID uuid = p.getUniqueId();
        queue.remove(uuid);
        if (isFighter(uuid)) {
            UUID other = uuid.equals(fighter1) ? fighter2 : fighter1;
            if (other != null) eliminate(uuid, other);
        }
    }

    @Override public void onPlayerDeath(Player p) { /* no deaths in sumo — ring-out only */ }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private boolean isFighter(UUID uuid) {
        return uuid != null && (uuid.equals(fighter1) || uuid.equals(fighter2));
    }

    private void clearKit(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.setHealth(20.0);
        p.setFoodLevel(20);
        p.setFireTicks(0);
        p.setLevel(0);
        p.setExp(0f);
        p.getActivePotionEffects().forEach(ef -> p.removePotionEffect(ef.getType()));
        p.updateInventory();
    }

    private ProtectedRegion getRegion() {
        if (regionName == null || spawn1 == null) return null;
        try {
            return WGBukkit.getRegionManager(spawn1.getWorld()).getRegion(regionName);
        } catch (Exception e) { return null; }
    }

    /**
     * Sends a title to both fighters and all spectators in the event.
     * Uses TitleUtils — the shared, tested utility — instead of per-class reflection.
     */
    private void sendTitleToFighters(String title, String subtitle) {
        for (UUID uuid : manager.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            TitleUtils.sendTitle(p, title, subtitle.isEmpty() ? null : subtitle, 10, 40, 10);
        }
    }

    private void playSound(Sound s, float pitch) {
        for (UUID uuid : manager.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.playSound(p.getLocation(), s, 1f, pitch);
        }
    }

    // ── Accessors for BoardTask sidebar ──────────────────────────────────────

    public String getFighterName(int slot) {
        UUID id = slot == 1 ? fighter1 : fighter2;
        if (id == null) return null;
        Player p = Bukkit.getPlayer(id);
        return p != null ? p.getName() : "?";
    }

    public int getQueueSize() {
        return queue.size();
    }

    public List<String> getQueueNames() {
        List<String> names = new ArrayList<String>();
        for (UUID id : queue) {
            Player p = Bukkit.getPlayer(id);
            names.add(p != null ? p.getName() : "?");
        }
        return names;
    }

    public boolean isFightActive() {
        return fightActive;
    }

    public boolean isCountingDown() {
        return countingDown;
    }

    public boolean isCurrentFighter(UUID uuid) {
        return isFighter(uuid);
    }
}
