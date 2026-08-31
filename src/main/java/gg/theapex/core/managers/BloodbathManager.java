package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.utils.ApexTheme;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * BLOODBATH — 10-minute "most player damage in the warzone" race.
 *
 * <p>Warzone is any WorldGuard region in {@code warzone.regions} (shared with Target).
 *
 * <p>Rotates strictly with the Target event (never both at once): Target ends →
 * Bloodbath's turn, Bloodbath ends → Target's turn. If Bloodbath cannot start for
 * a while (not enough warzone players), it hands the turn back so Target is never
 * starved. Force starts bypass the rotation.
 *
 * <p>Anti-farm: same-team and same-IP hits never count, and a single hit can never
 * count for more than the victim's remaining health (no overkill inflation).
 */
public class BloodbathManager implements Listener {

    private static final long SHARED_COOLDOWN_MS = 1_800_000L; // 30 min between warzone events
    private static final int PASS_TURN_AFTER_FAILED_CHECKS = 5; // ~5 min of "can't start"

    private final ApexCore plugin;
    private final DecimalFormat moneyFormat = new DecimalFormat("#,##0");
    private final DecimalFormat heartsFormat = new DecimalFormat("0.#");

    // Rotation state (this manager owns the coin for both events).
    private boolean bloodbathTurn = false; // Target goes first after boot
    private long lastWarzoneEventEndMs = 0;
    private final long createdAtMs;
    private int failedStartChecks = 0;

    // Live event state
    private boolean active = false;
    private int secondsRemaining = 0;
    private BukkitTask eventTask;
    private final Map<UUID, Double> damageTotals = new ConcurrentHashMap<UUID, Double>();
    private final Map<UUID, String> nameCache = new ConcurrentHashMap<UUID, String>();

    public BloodbathManager(ApexCore plugin) {
        this.plugin = plugin;
        this.createdAtMs = System.currentTimeMillis();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        startScheduler();
    }

    // ─── Rotation API (consulted by TargetEventManager) ─────────────────────

    /** Whether the Target event is allowed to start right now. */
    public boolean mayTargetStart() {
        if (active) return false;
        if (!isEnabled()) return true;
        if (bloodbathTurn) return false;
        return System.currentTimeMillis() - lastWarzoneEventEndMs >= sharedCooldownMs();
    }

    /** Called by TargetEventManager when a Target event ends normally. */
    public void notifyTargetEnded() {
        lastWarzoneEventEndMs = System.currentTimeMillis();
        bloodbathTurn = true;
        failedStartChecks = 0;
    }

    // ─── Lifecycle ───────────────────────────────────────────────────────────

    private void startScheduler() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled()) {
                    cancel();
                    return;
                }
                if (!isEnabled() || active) return;
                if (plugin.getTargetEventManager() != null && plugin.getTargetEventManager().isActive()) return;
                if (!bloodbathTurn) return;
                if (System.currentTimeMillis() - lastWarzoneEventEndMs < sharedCooldownMs()) return;
                if (!OnlinePopulation.allow(plugin, "BLOODBATH")) return;

                if (countWarzonePlayers() >= minPlayers()) {
                    startEvent(false);
                } else if (++failedStartChecks >= PASS_TURN_AFTER_FAILED_CHECKS) {
                    // Not enough players for a while — give the turn back to Target.
                    bloodbathTurn = false;
                    failedStartChecks = 0;
                    plugin.markBloodbathEventFinished();
                }
            }
        }.runTaskTimer(plugin, 1200L, 1200L);
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("bloodbath.enabled", true);
    }

    public boolean isActive() {
        return active;
    }

    public boolean isBloodbathTurn() {
        return bloodbathTurn;
    }

    /**
     * Seconds until a warzone event (Target or Bloodbath) may start.
     * {@code 0} if this event is live or the shared cooldown/boot grace is over.
     */
    public long getSecondsUntilCanStart() {
        if (active) return 0L;
        if (lastWarzoneEventEndMs > 0L) {
            long remaining = sharedCooldownMs() - (System.currentTimeMillis() - lastWarzoneEventEndMs);
            return remaining <= 0L ? 0L : remaining / 1000L;
        }
        long graceLeft = 60_000L - (System.currentTimeMillis() - createdAtMs);
        return graceLeft <= 0L ? 0L : graceLeft / 1000L;
    }

    public int getSecondsRemaining() {
        return secondsRemaining;
    }

    public void forceStart() {
        if (!active) startEvent(true);
    }

    public void stopEvent() {
        if (!active) return;
        active = false;
        if (eventTask != null) {
            eventTask.cancel();
            eventTask = null;
        }
        damageTotals.clear();
        nameCache.clear();
        ApexTheme.announceBloodbathCancelled();
        endTurn();
    }

    private void startEvent(boolean forced) {
        if (active) return;
        if (!forced && plugin.getTargetEventManager() != null
                && plugin.getTargetEventManager().isActive()) {
            return;
        }

        active = true;
        secondsRemaining = durationSeconds();
        damageTotals.clear();
        nameCache.clear();
        failedStartChecks = 0;

        List<Integer> money = moneyPodium();
        int durationMin = durationSeconds() / 60;
        StringBuilder hover = new StringBuilder();
        hover.append("&4&lBloodbath\n\n");
        hover.append("&7Podium\n");
        hover.append("&6#1 &8» &a$").append(moneyFormat.format(money.get(0))).append("\n");
        hover.append("&e#2 &8» &a$").append(moneyFormat.format(money.get(1))).append("\n");
        hover.append("&f#3 &8» &a$").append(moneyFormat.format(money.get(2))).append("\n");
        hover.append("\n&7Bonus: Team Points + Tokens.\n");

        ApexTheme.announceBloodbathStart(durationMin, hover.toString());
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.6f, 1.4f);
        }

        eventTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) {
                    cancel();
                    return;
                }
                secondsRemaining--;
                if (secondsRemaining == 60) {
                    broadcastLeader();
                } else if (secondsRemaining <= 0) {
                    finishEvent();
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void broadcastLeader() {
        UUID leader = null;
        double best = 0;
        for (Map.Entry<UUID, Double> e : damageTotals.entrySet()) {
            if (e.getValue() > best) {
                best = e.getValue();
                leader = e.getKey();
            }
        }
        String body = leader == null
                ? "&eOne minute left&7 — nobody has drawn blood yet."
                : "&eOne minute left&7 — &c" + nameOf(leader)
                        + " &7leads with &c" + heartsFormat.format(best / 2.0) + " hearts&7.";
        ApexTheme.announceBloodbathWarn(body);
    }

    private void finishEvent() {
        active = false;
        if (eventTask != null) {
            eventTask.cancel();
            eventTask = null;
        }

        List<Map.Entry<UUID, Double>> podium = new ArrayList<Map.Entry<UUID, Double>>(damageTotals.entrySet());
        podium.sort(Comparator.comparingDouble((Map.Entry<UUID, Double> e) -> e.getValue()).reversed());

        double minDamage = minDamageToPlace();
        List<Integer> money = moneyPodium();
        List<Integer> points = pointsPodium();
        String[] tokenKeys = {"bloodbath-first", "bloodbath-second", "bloodbath-third"};
        String[] medals = {"&6&l1st", "&7&l2nd", "&c&l3rd"};

        List<String> lines = new ArrayList<String>();
        StringBuilder hover = new StringBuilder("&4&lBloodbath\n\n&7Payouts\n");
        int placed = 0;
        for (Map.Entry<UUID, Double> entry : podium) {
            if (placed >= 3) break;
            if (entry.getValue() < minDamage) break;

            Player winner = Bukkit.getPlayer(entry.getKey());
            String name = nameOf(entry.getKey());
            int cash = WeekendRewardBoost.scaleInt(plugin, WeekendRewardBoost.EVENT_CFG, money.get(placed));
            int tp = points.get(placed);

            if (winner != null && winner.isOnline()) {
                plugin.getEconomyManager().deposit(winner, cash);
                winner.playSound(winner.getLocation(), Sound.LEVEL_UP, 1f, 1f + placed * 0.2f);
                WeekendRewardBoost.notifyEventBoostIfActive(winner, plugin);

                Clan clan = plugin.getClanManager().getClanByPlayer(winner);
                if (clan != null) {
                    if (tp > 0) {
                        plugin.getClanManager().modifyCompetitivePoints(clan, tp, true,
                                "bloodbath", winner.getName(), "bloodbath podium #" + (placed + 1));
                    }
                    if (plugin.getTeamTokenManager() != null) {
                        plugin.getTeamTokenManager().awardFromConfig(clan, tokenKeys[placed],
                                winner.getName(), "bloodbath podium #" + (placed + 1));
                    }
                }
            }

            lines.add(medals[placed] + " &f" + name + " &8· &c"
                    + heartsFormat.format(entry.getValue() / 2.0) + " hearts");
            hover.append(medals[placed]).append(" &f").append(name)
                    .append(" &8» &a$").append(moneyFormat.format(cash))
                    .append(" &7+ &6").append(tp).append(" TP\n");
            placed++;
        }

        if (lines.isEmpty()) {
            ApexTheme.announceBloodbathEnd("&7Over — nobody spilled enough blood.");
        } else {
            ApexTheme.announceBloodbathResults(hover.toString(), lines.toArray(new String[0]));
        }

        damageTotals.clear();
        nameCache.clear();
        endTurn();
    }

    private void endTurn() {
        lastWarzoneEventEndMs = System.currentTimeMillis();
        bloodbathTurn = false; // Target's turn next
        failedStartChecks = 0;
        plugin.markBloodbathEventFinished();
    }

    // ─── Damage tracking ─────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!active) return;
        if (!(e.getEntity() instanceof Player)) return;

        Player victim = (Player) e.getEntity();
        Player attacker = resolveAttacker(e);
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) return;

        if (isFarmed(attacker, victim)) return;

        TargetEventManager tem = plugin.getTargetEventManager();
        if (tem != null && (!tem.isInWarzone(attacker) || !tem.isInWarzone(victim))) return;

        // Never count more than the victim actually had left (no overkill padding).
        double counted = Math.min(e.getFinalDamage(), Math.max(0, victim.getHealth()));
        if (counted <= 0) return;

        damageTotals.merge(attacker.getUniqueId(), counted, Double::sum);
        nameCache.put(attacker.getUniqueId(), attacker.getName());
    }

    private Player resolveAttacker(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player) return (Player) e.getDamager();
        if (e.getDamager() instanceof Projectile) {
            Projectile proj = (Projectile) e.getDamager();
            if (proj.getShooter() instanceof Player) return (Player) proj.getShooter();
        }
        return null;
    }

    private boolean isFarmed(Player attacker, Player victim) {
        try {
            Clan ac = plugin.getClanManager().getClanByPlayer(attacker);
            Clan vc = plugin.getClanManager().getClanByPlayer(victim);
            if (ac != null && ac.equals(vc)) return true;
        } catch (Exception ignored) {
        }
        try {
            if (attacker.getAddress() != null && victim.getAddress() != null
                    && attacker.getAddress().getAddress() != null && victim.getAddress().getAddress() != null
                    && attacker.getAddress().getAddress().getHostAddress()
                            .equals(victim.getAddress().getAddress().getHostAddress())) {
                return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    // ─── Config / helpers ────────────────────────────────────────────────────

    private int durationSeconds() {
        return Math.max(60, plugin.getConfig().getInt("bloodbath.duration-seconds", 600));
    }

    private int minPlayers() {
        return Math.max(2, plugin.getConfig().getInt("bloodbath.min-players", 3));
    }

    private double minDamageToPlace() {
        return Math.max(1, plugin.getConfig().getDouble("bloodbath.min-damage-to-place", 40));
    }

    private long sharedCooldownMs() {
        return SHARED_COOLDOWN_MS;
    }

    private List<Integer> moneyPodium() {
        return podiumList("bloodbath.rewards.money", 3750, 2250, 1200);
    }

    private List<Integer> pointsPodium() {
        return podiumList("bloodbath.rewards.clan-points", 150, 90, 55);
    }

    private List<Integer> podiumList(String path, int first, int second, int third) {
        List<Integer> raw = plugin.getConfig().getIntegerList(path);
        List<Integer> out = new ArrayList<Integer>();
        out.add(raw.size() > 0 ? raw.get(0) : first);
        out.add(raw.size() > 1 ? raw.get(1) : second);
        out.add(raw.size() > 2 ? raw.get(2) : third);
        return out;
    }

    private int countWarzonePlayers() {
        TargetEventManager tem = plugin.getTargetEventManager();
        if (tem == null) return 0;
        int count = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (tem.isInWarzone(p)) count++;
        }
        return count;
    }

    private String nameOf(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return online.getName();
        String cached = nameCache.get(uuid);
        return cached != null ? cached : "Unknown";
    }
}
