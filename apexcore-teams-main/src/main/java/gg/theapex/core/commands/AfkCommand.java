package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

public class AfkCommand implements CommandExecutor {

    private final ApexCore plugin;
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    public AfkCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;

        if (args.length > 0 && (args[0].equalsIgnoreCase("rewards") || args[0].equalsIgnoreCase("reward"))) {
            sendRewardsInfo(player);
            return true;
        }

        Location afkWarp = plugin.getWarpManager().getWarp("afkpool");
        if (afkWarp == null) afkWarp = plugin.getWarpManager().getWarp("afk");

        if (afkWarp == null) {
            player.sendMessage(ChatUtil.color("&c&lERROR &8» &7AFK warp is not configured."));
            return true;
        }

        plugin.getWarpManager().teleportWithWarmup(player, afkWarp, "afkpool");
        return true;
    }

    private void sendRewardsInfo(Player player) {
        int rewardMinutes = Math.max(1, plugin.getConfig().getInt("afk-pool.reward-minutes", 60));
        int hourlyXp = Math.max(0, plugin.getConfig().getInt("afk-pool.hourly-progression-xp", 12));

        double baseMin = plugin.getConfig().getDouble("afk-pool.rewards.base-money-min", 50);
        double baseMax = plugin.getConfig().getDouble("afk-pool.rewards.base-money-max", 100);

        int claimsToday = 0;
        PlayerData data = plugin.getPlayerDataManager() != null ? plugin.getPlayerDataManager().getData(player) : null;
        if (data != null) {
            String today = LocalDate.now().format(DAY_FMT);
            if (today.equals(data.getAfkPoolRewardDay())) {
                claimsToday = Math.max(0, data.getAfkPoolRewardsToday());
            }
        }

        player.sendMessage(ChatUtil.color("&6&lAFK POOL &8» &7Rewards info"));
        player.sendMessage(ChatUtil.color(" &8• &7Reward every: &e" + rewardMinutes + "m &7while in the pool"));
        player.sendMessage(ChatUtil.color(" &8• &7Your claims today: &e" + claimsToday));
        player.sendMessage(ChatUtil.color(" &8• &7Guaranteed base: &a$" + String.format("%,.0f", baseMin)
                + " &7to &a$" + String.format("%,.0f", baseMax) + " &7per claim"));
        player.sendMessage(ChatUtil.color(" &8• &7Plus &fone jackpot roll &7per claim"));
        if (hourlyXp > 0) {
            player.sendMessage(ChatUtil.color(" &8• &7Hourly AFK XP (while in pool): &a+" + hourlyXp));
        }

        if (plugin.getConfig().getBoolean("afk-pool.ip-daily-claim-cap.enabled", true)) {
            int ipMax = plugin.getConfig().getInt("afk-pool.ip-daily-claim-cap.max-claims", 16);
            player.sendMessage(ChatUtil.color(" &8• &7Shared IP daily cap: &e" + ipMax + " &7claims across all accounts"));
        }

        List<Map<?, ?>> lottery = plugin.getConfig().getMapList("afk-pool.rewards.lottery");
        double totalWeight = sumWeights(lottery);
        if (!lottery.isEmpty() && totalWeight > 0) {
            player.sendMessage(ChatUtil.color(" &8• &7Jackpot tiers &8(per roll)&7:"));
            for (Map<?, ?> tier : lottery) {
                String tierName = tier.get("tier") instanceof String ? (String) tier.get("tier") : "";
                if ("nothing".equalsIgnoreCase(tierName)) {
                    double pct = weightPct(tier, totalWeight);
                    player.sendMessage(ChatUtil.color("   &8- &7No extra prize &8(&f" + formatPct(pct) + "&8)"));
                    continue;
                }

                double pct = weightPct(tier, totalWeight);
                String label = tier.get("display") instanceof String ? (String) tier.get("display") : tierName;
                player.sendMessage(ChatUtil.color("   &8- " + label + " &8(&f" + formatPct(pct) + "&8)"));

                if ("rare_pool".equalsIgnoreCase(tierName) || "legendary_pool".equalsIgnoreCase(tierName)) {
                    appendSubPoolOdds(player, tier, pct);
                }
            }
        }

        player.sendMessage(ChatUtil.color(" &8• &7Use &e/afk &7to warp to the pool."));
    }

    @SuppressWarnings("unchecked")
    private void appendSubPoolOdds(Player player, Map<?, ?> poolTier, double poolPct) {
        if (!(poolTier.get("options") instanceof List)) return;
        List<Map<?, ?>> options = (List<Map<?, ?>>) (List<?>) poolTier.get("options");
        double subTotal = sumWeights(options);
        if (subTotal <= 0) return;

        for (Map<?, ?> option : options) {
            double subWeight = option.get("weight") instanceof Number ? ((Number) option.get("weight")).doubleValue() : 0;
            double effectivePct = poolPct * (subWeight / subTotal);
            String label = option.get("display") instanceof String ? (String) option.get("display") : "Prize";
            player.sendMessage(ChatUtil.color("      &8↳ " + label + " &8(&f" + formatPct(effectivePct) + "&8)"));
        }
    }

    private double sumWeights(List<Map<?, ?>> entries) {
        double total = 0;
        if (entries == null) return 0;
        for (Map<?, ?> entry : entries) {
            if (entry.get("weight") instanceof Number) {
                total += ((Number) entry.get("weight")).doubleValue();
            }
        }
        return total;
    }

    private double weightPct(Map<?, ?> tier, double totalWeight) {
        if (totalWeight <= 0) return 0;
        double w = tier.get("weight") instanceof Number ? ((Number) tier.get("weight")).doubleValue() : 0;
        return (w / totalWeight) * 100.0;
    }

    private String formatPct(double pct) {
        if (pct >= 1.0) return String.format("%.2f%%", pct);
        if (pct >= 0.01) return String.format("%.3f%%", pct);
        return String.format("%.4f%%", pct);
    }
}
