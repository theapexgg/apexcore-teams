package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.commands.GiveItemCommand;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.VanillaXpUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * AFK Pool Manager — hourly hybrid lottery while in a configured WorldGuard region.
 * Guaranteed base cash each hour plus one weighted jackpot roll (keys, sets, bonus cash).
 */
public class AFKPoolManager implements Listener {

    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final ApexCore plugin;

    /** Accumulated ms per player since they entered the region this session. */
    private final Map<UUID, Long> accumulatedMs = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> afkXpHoursAwarded = new ConcurrentHashMap<>();
    /** IP address -> claims made today (shared across accounts on same IP). */
    private final Map<String, IpClaimTracker> ipClaimsToday = new ConcurrentHashMap<>();
    private BukkitTask tickTask;

    public AFKPoolManager(ApexCore plugin) {
        this.plugin = plugin;
        startTicker();
    }

    public void shutdown() {
        if (tickTask != null) tickTask.cancel();
        accumulatedMs.clear();
        ipClaimsToday.clear();
    }

    private boolean isInAFKPool(Player player) {
        List<String> regions = plugin.getConfig().getStringList("afk-pool.regions");
        if (regions.isEmpty()) return false;
        try {
            RegionManager rm = WGBukkit.getRegionManager(player.getWorld());
            if (rm == null) return false;
            ApplicableRegionSet set = rm.getApplicableRegions(player.getLocation());
            for (ProtectedRegion region : set) {
                if (regions.contains(region.getId().toLowerCase())) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void startTicker() {
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long threshold = plugin.getConfig().getLong("afk-pool.reward-minutes", 60) * 60_000L;

            for (Player p : Bukkit.getOnlinePlayers()) {
                UUID uuid = p.getUniqueId();

                if (!isInAFKPool(p)) {
                    if (accumulatedMs.containsKey(uuid)) {
                        accumulatedMs.remove(uuid);
                    }
                    afkXpHoursAwarded.remove(uuid);
                    continue;
                }

                long newTotal = accumulatedMs.merge(uuid, 1000L, Long::sum);
                int hoursInside = (int) (newTotal / 3_600_000L);
                int alreadyAwarded = afkXpHoursAwarded.getOrDefault(uuid, 0);
                if (hoursInside > alreadyAwarded) {
                    int hourlyXp = plugin.getConfig().getInt("afk-pool.hourly-progression-xp", 12);
                    plugin.getPlayerDataManager().addPassiveProgressionXp(p, hourlyXp);
                    int vanillaHourly = plugin.getConfig().getInt("vanilla-xp.afk-pool-hour", 5);
                    VanillaXpUtil.awardFlat(plugin, p, vanillaHourly);
                    afkXpHoursAwarded.put(uuid, hoursInside);
                    if (hourlyXp > 0) {
                        p.sendMessage(color("&6&lAFK POOL &8» &7Hourly AFK XP: &a+" + hourlyXp));
                    }
                }

                long remaining = threshold - newTotal;
                if (remaining == 30 * 60_000L || remaining == 15 * 60_000L || remaining == 5 * 60_000L) {
                    p.sendMessage(color("&6&lAFK POOL &8» &7" + (remaining / 60_000L) + " minutes until your next reward!"));
                }

                if (newTotal >= threshold) {
                    accumulatedMs.remove(uuid);
                    afkXpHoursAwarded.remove(uuid);
                    attemptReward(p);
                }
            }
        }, 20L, 20L);
    }

    private void attemptReward(Player p) {
        if (!passesIpDailyCap(p)) {
            int max = plugin.getConfig().getInt("afk-pool.ip-daily-claim-cap.max-claims", 16);
            p.sendMessage(color("&6&lAFK POOL &8» &cYour IP has reached the daily AFK claim limit (&e" + max + "&c). Try again tomorrow!"));
            return;
        }

        recordClaim(p);
        giveReward(p);
    }

    private boolean passesIpDailyCap(Player p) {
        if (!plugin.getConfig().getBoolean("afk-pool.ip-daily-claim-cap.enabled", true)) {
            return true;
        }
        String ip = getPlayerIp(p);
        if (ip == null || ip.isEmpty()) return true;

        int max = Math.max(1, plugin.getConfig().getInt("afk-pool.ip-daily-claim-cap.max-claims", 16));
        String today = LocalDate.now().format(DAY_FMT);
        IpClaimTracker tracker = ipClaimsToday.get(ip);
        if (tracker == null || !today.equals(tracker.day)) {
            return true;
        }
        return tracker.count < max;
    }

    private void recordClaim(Player p) {
        String today = LocalDate.now().format(DAY_FMT);

        PlayerData data = plugin.getPlayerDataManager().getData(p);
        if (data != null) {
            if (!today.equals(data.getAfkPoolRewardDay())) {
                data.setAfkPoolRewardDay(today);
                data.setAfkPoolRewardsToday(0);
            }
            data.setAfkPoolRewardsToday(data.getAfkPoolRewardsToday() + 1);
            plugin.getPlayerDataManager().saveData(p.getUniqueId());
        }

        String ip = getPlayerIp(p);
        if (ip != null && !ip.isEmpty()) {
            ipClaimsToday.compute(ip, (key, tracker) -> {
                if (tracker == null || !today.equals(tracker.day)) {
                    return new IpClaimTracker(today, 1);
                }
                tracker.count++;
                return tracker;
            });
        }
    }

    private String getPlayerIp(Player p) {
        if (p.getAddress() == null || p.getAddress().getAddress() == null) return null;
        return p.getAddress().getAddress().getHostAddress();
    }

    private void giveReward(Player p) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        double baseMin = plugin.getConfig().getDouble("afk-pool.rewards.base-money-min", 50);
        double baseMax = plugin.getConfig().getDouble("afk-pool.rewards.base-money-max", 100);
        double baseMoney = baseMin + rng.nextDouble() * (baseMax - baseMin);

        p.sendMessage("");
        p.sendMessage(color("&6&lAFK POOL REWARD"));
        p.sendMessage("");

        plugin.getEconomyManager().deposit(p, baseMoney);
        p.sendMessage(color("  &7▪ &7Base stipend: &a$" + String.format("%,.0f", baseMoney)));

        JackpotResult jackpot = rollJackpot(p, rng);
        if (jackpot != null && jackpot.displayLine != null) {
            p.sendMessage(color("  &7▪ &7Jackpot roll: " + jackpot.displayLine));
            if (jackpot.rareFlair) {
                p.sendMessage(color("  &b&l✦ &9Rare drop! &b&l✦"));
            }
        } else {
            p.sendMessage(color("  &7▪ &7Jackpot roll: &7No extra prize"));
        }

        p.sendMessage("");
        p.sendMessage(color("&8One lottery roll every &6" +
                plugin.getConfig().getInt("afk-pool.reward-minutes", 60) + " minutes &8while in the pool."));
        p.sendMessage("");
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);

        if (jackpot != null && jackpot.broadcast) {
            broadcastJackpot(p, jackpot);
        }
    }

    private JackpotResult rollJackpot(Player p, ThreadLocalRandom rng) {
        List<Map<?, ?>> tiers = plugin.getConfig().getMapList("afk-pool.rewards.lottery");
        if (tiers.isEmpty()) return null;

        Map<?, ?> tier = pickWeighted(tiers, rng);
        if (tier == null) return null;

        String tierName = stringVal(tier.get("tier"), "");
        if ("nothing".equalsIgnoreCase(tierName)) {
            return null;
        }

        JackpotResult result = new JackpotResult();
        result.broadcast = boolVal(tier.get("broadcast"), false);
        result.rareFlair = boolVal(tier.get("rare-flair"), false);

        if ("bonus_cash".equalsIgnoreCase(tierName)) {
            double min = numVal(tier.get("money-min"), 100);
            double max = numVal(tier.get("money-max"), 200);
            double bonus = min + rng.nextDouble() * (max - min);
            plugin.getEconomyManager().deposit(p, bonus);
            result.displayLine = color(stringVal(tier.get("display"), "&aBonus Cash")
                    + " &8(+&a$" + String.format("%,.0f", bonus) + "&8)");
            return result;
        }

        if ("crate_key".equalsIgnoreCase(tierName)) {
            String crate = stringVal(tier.get("crate"), "vote");
            int amount = (int) numVal(tier.get("amount"), 1);
            plugin.getCrateManager().giveKey(p, crate, amount);
            result.displayLine = color(stringVal(tier.get("display"), capitalize(crate) + " Key"));
            return result;
        }

        if ("set_random".equalsIgnoreCase(tierName)) {
            String setId = pickRandomSetId(tier, rng);
            if (setId != null && giveSetPiece(p, setId)) {
                result.displayLine = color(stringVal(tier.get("display"), "&5Set Piece") + " &8(&f" + formatSetName(setId) + "&8)");
                return result;
            }
            return null;
        }

        if ("rare_pool".equalsIgnoreCase(tierName) || "legendary_pool".equalsIgnoreCase(tierName)) {
            List<Map<?, ?>> options = mapList(tier.get("options"));
            if (options.isEmpty()) return null;

            Map<?, ?> option = pickWeighted(options, rng);
            if (option == null) return null;

            result.broadcast = result.broadcast || boolVal(tier.get("broadcast"), false);
            result.rareFlair = result.rareFlair || boolVal(tier.get("rare-flair"), false);
            result.legendary = "legendary_pool".equalsIgnoreCase(tierName);

            String optionDisplay = grantLotteryOption(p, option, rng);
            if (optionDisplay == null) return null;

            String poolLabel = stringVal(tier.get("display"), tierName);
            result.displayLine = color(poolLabel + " &8— " + optionDisplay);
            return result;
        }

        return null;
    }

    private String grantLotteryOption(Player p, Map<?, ?> option, ThreadLocalRandom rng) {
        String type = stringVal(option.get("type"), "");
        if ("crate_key".equalsIgnoreCase(type)) {
            String crate = stringVal(option.get("crate"), "vote");
            int amount = (int) numVal(option.get("amount"), 1);
            plugin.getCrateManager().giveKey(p, crate, amount);
            return color(stringVal(option.get("display"), capitalize(crate) + " Key"));
        }
        if ("giveitem".equalsIgnoreCase(type)) {
            String itemId = stringVal(option.get("item-id"), "");
            GiveItemCommand giveItem = plugin.getGiveItemCommand();
            if (giveItem != null && giveItem.giveToPlayerSilent(p, itemId)) {
                return color(stringVal(option.get("display"), itemId));
            }
            return null;
        }
        if ("item".equalsIgnoreCase(type)) {
            String matName = stringVal(option.get("material"), "");
            int amount = (int) numVal(option.get("amount"), 1);
            try {
                Material mat = Material.valueOf(matName.toUpperCase());
                ItemStack stack = new ItemStack(mat, amount);
                if (p.getInventory().firstEmpty() != -1) {
                    p.getInventory().addItem(stack);
                } else {
                    p.getWorld().dropItemNaturally(p.getLocation(), stack);
                }
                return color(stringVal(option.get("display"), amount + "x " + matName));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        if ("set_random".equalsIgnoreCase(type)) {
            String setId = stringVal(option.get("set"), "");
            if (!setId.isEmpty() && giveSetPiece(p, setId)) {
                return color(stringVal(option.get("display"), formatSetName(setId) + " Set Piece"));
            }
        }
        return null;
    }

    private boolean giveSetPiece(Player p, String setId) {
        GiveItemCommand giveItem = plugin.getGiveItemCommand();
        if (giveItem == null) return false;
        return giveItem.giveToPlayerSilent(p, "set_" + setId.toLowerCase() + "_random");
    }

    private String pickRandomSetId(Map<?, ?> tier, ThreadLocalRandom rng) {
        Object setsObj = tier.get("sets");
        if (setsObj instanceof List) {
            List<?> list = (List<?>) setsObj;
            if (list.isEmpty()) return null;
            Object pick = list.get(rng.nextInt(list.size()));
            return pick != null ? pick.toString() : null;
        }
        return stringVal(tier.get("set"), null);
    }

    private Map<?, ?> pickWeighted(List<Map<?, ?>> entries, ThreadLocalRandom rng) {
        if (entries == null || entries.isEmpty()) return null;

        double total = 0;
        for (Map<?, ?> entry : entries) {
            total += numVal(entry.get("weight"), 0);
        }
        if (total <= 0) return entries.get(0);

        double roll = rng.nextDouble() * total;
        double cumulative = 0;
        for (Map<?, ?> entry : entries) {
            cumulative += numVal(entry.get("weight"), 0);
            if (roll < cumulative) return entry;
        }
        return entries.get(entries.size() - 1);
    }

    private void broadcastJackpot(Player p, JackpotResult jackpot) {
        if (jackpot.legendary) {
            Bukkit.broadcastMessage(color(""));
            Bukkit.broadcastMessage(color("&6&l✦ &d&lAFK POOL LEGENDARY &6&l✦"));
            Bukkit.broadcastMessage(color("&e" + p.getName() + " &7won &f" + stripColor(jackpot.displayLine) + "&7!"));
            Bukkit.broadcastMessage(color(""));
            for (Player online : Bukkit.getOnlinePlayers()) {
                online.playSound(online.getLocation(), Sound.ENDERDRAGON_GROWL, 0.4f, 1.2f);
            }
        } else {
            Bukkit.broadcastMessage(color("&6&lAFK POOL &8» &e" + p.getName()
                    + " &7hit the jackpot: &f" + stripColor(jackpot.displayLine) + "&7!"));
            p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 0.5f, 1.5f);
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<?, ?>> mapList(Object obj) {
        if (!(obj instanceof List)) return new ArrayList<>();
        List<Map<?, ?>> out = new ArrayList<>();
        for (Object o : (List<?>) obj) {
            if (o instanceof Map) out.add((Map<?, ?>) o);
        }
        return out;
    }

    private static double numVal(Object o, double def) {
        return o instanceof Number ? ((Number) o).doubleValue() : def;
    }

    private static boolean boolVal(Object o, boolean def) {
        return o instanceof Boolean ? (Boolean) o : def;
    }

    private static String stringVal(Object o, String def) {
        return o instanceof String ? (String) o : def;
    }

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }

    private static String formatSetName(String setId) {
        if (setId == null) return "";
        return capitalize(setId.replace('_', ' '));
    }

    private static String stripColor(String s) {
        if (s == null) return "";
        return ChatColor.stripColor(s);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        accumulatedMs.remove(e.getPlayer().getUniqueId());
        afkXpHoursAwarded.remove(e.getPlayer().getUniqueId());
    }

    private static final class IpClaimTracker {
        final String day;
        int count;

        IpClaimTracker(String day, int count) {
            this.day = day;
            this.count = count;
        }
    }

    private static final class JackpotResult {
        String displayLine;
        boolean broadcast;
        boolean rareFlair;
        boolean legendary;
    }
}
