package gg.theapex.core.managers;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.BroadcastUtil;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Team-wide timed boosters — the "clutch item" consumables.
 *
 * <p>Two kinds, both one-active-per-team (no stacking, no extending):
 * <ul>
 *   <li><b>Team Point Booster</b> — +X% on every positive team point gain while active.
 *       Pop it right before a Hardpoint / KoTH window.</li>
 *   <li><b>Team Token Booster</b> — multiplies every token award while active.</li>
 * </ul>
 *
 * <p>In-memory only: boosters are short (15m) so a restart eating one is acceptable.
 */
public class ClanBoosterManager {

    private static final class ActiveBooster {
        final long untilMs;
        final double value; // percent for points, multiplier for tokens

        ActiveBooster(long untilMs, double value) {
            this.untilMs = untilMs;
            this.value = value;
        }

        boolean expired() {
            return untilMs <= System.currentTimeMillis();
        }
    }

    private final ApexCore plugin;
    private final Map<String, ActiveBooster> pointBoosters = new ConcurrentHashMap<String, ActiveBooster>();
    private final Map<String, ActiveBooster> tokenBoosters = new ConcurrentHashMap<String, ActiveBooster>();

    public ClanBoosterManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ─── Activation (from ItemManager right-click) ──────────────────────────

    /** @return true if the booster was consumed and activated. */
    public boolean activateTeamPointBooster(Player player, ItemStack item) {
        Clan clan = requireClan(player);
        if (clan == null) return false;

        ActiveBooster current = get(pointBoosters, clan);
        if (current != null) {
            alreadyRunning(player, "point", current);
            return false;
        }

        int percent = readInt(item, "apex_team_booster_percent",
                plugin.getConfig().getInt("boosters.team-points.percent", 25));
        int minutes = readInt(item, "apex_team_booster_minutes",
                plugin.getConfig().getInt("boosters.team-points.minutes", 15));

        pointBoosters.put(clan.getId(), new ActiveBooster(
                System.currentTimeMillis() + minutes * 60_000L, percent));
        announce(player, clan, "&bTeam Point Booster", "&6+" + percent + "% team points", minutes);
        return true;
    }

    /** @return true if the booster was consumed and activated. */
    public boolean activateTeamTokenBooster(Player player, ItemStack item) {
        Clan clan = requireClan(player);
        if (clan == null) return false;

        ActiveBooster current = get(tokenBoosters, clan);
        if (current != null) {
            alreadyRunning(player, "token", current);
            return false;
        }

        double mult = readDouble(item, "apex_team_booster_multiplier",
                plugin.getConfig().getDouble("boosters.team-tokens.multiplier", 2.0));
        if (mult < 1.1) mult = 2.0;
        int minutes = readInt(item, "apex_team_booster_minutes",
                plugin.getConfig().getInt("boosters.team-tokens.minutes", 15));

        tokenBoosters.put(clan.getId(), new ActiveBooster(
                System.currentTimeMillis() + minutes * 60_000L, mult));
        announce(player, clan, "&bTeam Token Booster",
                "&b" + formatMult(mult) + "x team tokens", minutes);
        return true;
    }

    // ─── Queried from ClanManager / TeamTokenManager ────────────────────────

    /** Multiplier for positive team point gains, e.g. 1.25 while a +25% booster runs. */
    public double getPointsMultiplier(Clan clan) {
        ActiveBooster b = get(pointBoosters, clan);
        return b == null ? 1.0 : 1.0 + b.value / 100.0;
    }

    /** Multiplier for token awards, e.g. 2.0 while a 2x booster runs. */
    public double getTokenMultiplier(Clan clan) {
        ActiveBooster b = get(tokenBoosters, clan);
        return b == null ? 1.0 : b.value;
    }

    /**
     * Compact face suffix for {@code /team show} Points line, e.g. {@code +25% 12m}.
     * Null when no point booster is running.
     */
    public String describeActivePointBooster(Clan clan) {
        ActiveBooster b = get(pointBoosters, clan);
        if (b == null) return null;
        int pct = (int) Math.round(b.value);
        return "+" + pct + "% " + remaining(b);
    }

    // ─── Internals ───────────────────────────────────────────────────────────

    private ActiveBooster get(Map<String, ActiveBooster> map, Clan clan) {
        if (clan == null) return null;
        ActiveBooster b = map.get(clan.getId());
        if (b == null) return null;
        if (b.expired()) {
            map.remove(clan.getId());
            return null;
        }
        return b;
    }

    private static void announce(Player player, Clan clan, String itemName, String effectAmpersand, int minutes) {
        BroadcastUtil.inlineChannel("TEAM BOOSTER",
                "&f" + player.getName() + " &7used a " + itemName + " &7for &f" + clan.getName()
                        + "&7! " + effectAmpersand + " &7for &e" + minutes + "m");
    }

    private static void alreadyRunning(Player player, String kind, ActiveBooster current) {
        player.sendMessage(ApexTypography.channelLine("TEAM BOOSTER",
                "&7Your team already has a " + kind + " booster running"
                        + ApexTypography.SEP_META + "&f" + remaining(current) + " left"));
    }

    private Clan requireClan(Player player) {
        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(player.getUniqueId()) : null;
        if (clan == null) {
            player.sendMessage(ChatColor.RED + "You need a team to use this booster.");
        }
        return clan;
    }

    private static String remaining(ActiveBooster b) {
        long secs = Math.max(0, (b.untilMs - System.currentTimeMillis()) / 1000L);
        return secs >= 60 ? (secs / 60) + "m" : secs + "s";
    }

    private static String formatMult(double mult) {
        return mult == Math.rint(mult) ? String.valueOf((int) mult) : String.valueOf(mult);
    }

    private static int readInt(ItemStack item, String key, int def) {
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey(key)) return Math.max(1, nbt.getInteger(key));
        } catch (Exception ignored) {
        }
        return Math.max(1, def);
    }

    private static double readDouble(ItemStack item, String key, double def) {
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey(key)) return nbt.getDouble(key);
        } catch (Exception ignored) {
        }
        return def;
    }
}
