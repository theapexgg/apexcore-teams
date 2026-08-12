package gg.theapex.core.boss;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks per-player boss damage + active time for eligibility gates.
 */
public class BossDamageTracker {

    public static final class PlayerDamage {
        public final UUID uuid;
        public double damage;
        public long firstHitAtMs;
        public long lastHitAtMs;
        public int activeSeconds;

        PlayerDamage(UUID uuid) {
            this.uuid = uuid;
        }
    }

    private final Map<UUID, PlayerDamage> players = new ConcurrentHashMap<UUID, PlayerDamage>();
    private final double maxHealth;
    private final double minHealthPercent;
    private final int minActiveSeconds;

    public BossDamageTracker(double maxHealth, double minHealthPercent, int minActiveSeconds) {
        this.maxHealth = Math.max(1.0, maxHealth);
        this.minHealthPercent = Math.max(0.0, minHealthPercent);
        this.minActiveSeconds = Math.max(0, minActiveSeconds);
    }

    public void addDamage(UUID uuid, double amount) {
        if (uuid == null || amount <= 0) return;
        long now = System.currentTimeMillis();
        PlayerDamage pd = players.get(uuid);
        if (pd == null) {
            pd = new PlayerDamage(uuid);
            pd.firstHitAtMs = now;
            players.put(uuid, pd);
        }
        pd.damage += amount;
        pd.lastHitAtMs = now;
    }

    /** Tick once per second for players who hit recently (within 8s) or are in-zone callers. */
    public void tickActive(UUID uuid) {
        PlayerDamage pd = players.get(uuid);
        if (pd == null) return;
        long now = System.currentTimeMillis();
        if (now - pd.lastHitAtMs <= 8000L) {
            pd.activeSeconds++;
        }
    }

    public void tickActiveNear(Iterable<Player> near) {
        if (near == null) return;
        for (Player p : near) {
            if (p != null) tickActive(p.getUniqueId());
        }
    }

    public double getDamage(UUID uuid) {
        PlayerDamage pd = players.get(uuid);
        return pd == null ? 0.0 : pd.damage;
    }

    public double getMinEligibleDamage() {
        return maxHealth * (minHealthPercent / 100.0);
    }

    public boolean isEligible(UUID uuid) {
        PlayerDamage pd = players.get(uuid);
        if (pd == null) return false;
        return pd.damage >= getMinEligibleDamage() && pd.activeSeconds >= minActiveSeconds;
    }

    public String eligibilityHint(UUID uuid) {
        PlayerDamage pd = players.get(uuid);
        if (pd == null) return "No damage yet";
        double needDmg = getMinEligibleDamage();
        List<String> missing = new ArrayList<String>();
        if (pd.damage < needDmg) {
            missing.add(String.format("%.0f/%.0f dmg", pd.damage, needDmg));
        }
        if (pd.activeSeconds < minActiveSeconds) {
            missing.add(pd.activeSeconds + "/" + minActiveSeconds + "s active");
        }
        if (missing.isEmpty()) return "Eligible";
        return "Need " + join(missing, ", ");
    }

    public List<PlayerDamage> sortedEligibleByDamage() {
        List<PlayerDamage> list = new ArrayList<PlayerDamage>();
        for (PlayerDamage pd : players.values()) {
            if (isEligible(pd.uuid)) list.add(pd);
        }
        Collections.sort(list, new Comparator<PlayerDamage>() {
            @Override public int compare(PlayerDamage a, PlayerDamage b) {
                return Double.compare(b.damage, a.damage);
            }
        });
        return list;
    }

    public List<PlayerDamage> sortedAllByDamage() {
        List<PlayerDamage> list = new ArrayList<PlayerDamage>(players.values());
        Collections.sort(list, new Comparator<PlayerDamage>() {
            @Override public int compare(PlayerDamage a, PlayerDamage b) {
                return Double.compare(b.damage, a.damage);
            }
        });
        return list;
    }

    /** Team damage = sum of eligible members only. Key = clan id string. */
    public Map<String, Double> eligibleTeamDamage(ClanResolver resolver) {
        Map<String, Double> out = new LinkedHashMap<String, Double>();
        for (PlayerDamage pd : players.values()) {
            if (!isEligible(pd.uuid)) continue;
            String clanId = resolver != null ? resolver.resolveClanId(pd.uuid) : null;
            if (clanId == null) continue;
            Double cur = out.get(clanId);
            out.put(clanId, (cur == null ? 0.0 : cur) + pd.damage);
        }
        return out;
    }

    public double totalEligibleDamage() {
        double sum = 0;
        for (PlayerDamage pd : players.values()) {
            if (isEligible(pd.uuid)) sum += pd.damage;
        }
        return sum;
    }

    public Map<UUID, PlayerDamage> raw() {
        return players;
    }

    public interface ClanResolver {
        String resolveClanId(UUID playerId);
    }

    private static String join(List<String> parts, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    public static String playerName(UUID uuid) {
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) return p.getName();
        org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        return op != null && op.getName() != null ? op.getName() : uuid.toString().substring(0, 8);
    }
}
