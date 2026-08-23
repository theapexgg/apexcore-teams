package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.AFKPoolManager;
import gg.theapex.core.managers.AFKPoolRewardTable;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class AfkCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public AfkCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;
        if (args.length > 0
                && (args[0].equalsIgnoreCase("rewards")
                || args[0].equalsIgnoreCase("reward"))) {
            sendRewardsInfo(player);
            return true;
        }

        Location afkWarp = plugin.getWarpManager().getWarp("afkpool");
        if (afkWarp == null) afkWarp = plugin.getWarpManager().getWarp("afk");
        if (afkWarp == null && plugin.getAfkPoolManager() != null) {
            afkWarp = plugin.getAfkPoolManager().getAfkSpawnLocation();
        }

        if (afkWarp == null) {
            player.sendMessage(ChatUtil.color(
                    "&c&lERROR &8» &7AFK warp is not configured."));
            return true;
        }

        plugin.getWarpManager().teleportWithWarmup(player, afkWarp, "afkpool");
        return true;
    }

    private void sendRewardsInfo(Player player) {
        AFKPoolManager manager = plugin.getAfkPoolManager();
        AFKPoolRewardTable table =
                manager == null ? null : manager.getRewardTable();

        int seconds = Math.max(
                1, plugin.getConfig().getInt("afk-pool.reward-seconds", 3540));
        int entries = table == null ? 0 : table.getEntries().size();

        player.sendMessage(ChatUtil.color("&b&lAFK POOL &8» &7Rewards info"));
        player.sendMessage(ChatUtil.color(
                " &8• &7Reward every: &f" + formatInterval(seconds)));
        player.sendMessage(ChatUtil.color(
                " &8• &7Each payout: &f1 item &7from the reward table"));
        player.sendMessage(ChatUtil.color(
                " &8• &7Configured rewards: &f" + entries));
        player.sendMessage(ChatUtil.color(
                " &8• &7Requirement: &fstand inside a claimed AFK Pool while in water"));
        player.sendMessage(ChatUtil.color(
                " &8• &7Leaving the water resets your current timer"));
        player.sendMessage(ChatUtil.color(" &8• &7Use &f/afk &7to warp to the pool."));
    }

    private static String formatInterval(int totalSeconds) {
        int safe = Math.max(0, totalSeconds);
        return String.format(Locale.ENGLISH, "%02d:%02d", safe / 60, safe % 60);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = Arrays.asList("rewards");
            String lower = args[0].toLowerCase();
            for (String opt : options) {
                if (opt.startsWith(lower)) return Collections.singletonList(opt);
            }
        }
        return Collections.emptyList();
    }
}
