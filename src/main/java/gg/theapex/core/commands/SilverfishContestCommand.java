package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.SilverfishContest;
import gg.theapex.core.managers.GrindingMobManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;

public class SilverfishContestCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = ChatUtil.color("&7&lSILVERFISH &8» ");
    private static final String NO_PERM = ChatUtil.color("&cYou don't have permission to do that.");

    private final ApexCore plugin;
    private final GrindingMobManager manager;

    public SilverfishContestCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getGrindingMobManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("start")) {
            if (!sender.hasPermission("apex.silverfishcontest.start")) {
                sender.sendMessage(NO_PERM);
                return true;
            }

            int duration = plugin.getConfig().getInt("events.silverfishcontest.duration", 300);
            if (args.length >= 2) {
                try {
                    duration = Integer.parseInt(args[1]);
                    if (duration < 60 || duration > 7200) {
                        sender.sendMessage(PREFIX + ChatUtil.color("&cDuration must be between 60 and 7200 seconds."));
                        return true;
                    }
                } catch (NumberFormatException e) {
                    sender.sendMessage(PREFIX + ChatUtil.color("&cInvalid number: &f" + args[1]));
                    return true;
                }
            }

            if (manager.getSilverfishContest() != null && manager.getSilverfishContest().isActive()) {
                sender.sendMessage(PREFIX + ChatUtil.color("&cA contest is already running!"));
                return true;
            }

            manager.startSilverfishContest(duration);
            sender.sendMessage(PREFIX + ChatUtil.color("&fContest started for &a"
                    + SilverfishContest.formatTime(duration) + "&f."));
            return true;
        }

        if (args.length >= 1 && args[0].equalsIgnoreCase("stop")) {
            if (!sender.hasPermission("apex.silverfishcontest.stop")) {
                sender.sendMessage(NO_PERM);
                return true;
            }

            SilverfishContest contest = manager.getSilverfishContest();
            if (contest == null || !contest.isActive()) {
                sender.sendMessage(PREFIX + ChatUtil.color("&cNo contest is currently running."));
                return true;
            }
            contest.stop();
            sender.sendMessage(PREFIX + ChatUtil.color("&fContest force-stopped."));
            return true;
        }

        SilverfishContest contest = manager.getSilverfishContest();
        if (contest == null || !contest.isActive()) {
            sender.sendMessage(PREFIX + ChatUtil.color("&cNo silverfish contest is currently running."));
            return true;
        }

        sender.sendMessage("");
        sender.sendMessage(PREFIX + ChatUtil.color("&7Time left &8· &f"
                + SilverfishContest.formatTime(contest.getTimer())));

        if (sender instanceof Player) {
            Player p = (Player) sender;
            int mine = contest.getPlayerKillCount(p);
            sender.sendMessage(PREFIX + ChatUtil.color("&7Your kills &8· &f" + mine));
        }

        sender.sendMessage(PREFIX + ChatUtil.color("&7Leaderboard"));

        String[] rankColors = {"&6&l#1", "&e&l#2", "&f&l#3", "&7#4", "&7#5"};
        List<SilverfishContest.PlayerScore> top = contest.getTop(5);

        if (top.isEmpty()) {
            sender.sendMessage(ChatUtil.color("  &7No kills yet."));
        } else {
            for (int i = 0; i < top.size(); i++) {
                SilverfishContest.PlayerScore score = top.get(i);
                String rank = rankColors[Math.min(i, rankColors.length - 1)];
                sender.sendMessage(ChatUtil.color(
                        "  " + rank + " &f" + score.getName()
                                + " &8· &e" + score.getScore() + " &7kills"));
            }
        }
        sender.sendMessage("");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("apex.silverfishcontest.start")
                && !sender.hasPermission("apex.silverfishcontest.stop")) {
            return java.util.Collections.emptyList();
        }
        if (args.length == 1) return Arrays.asList("start", "stop");
        return java.util.Collections.emptyList();
    }
}
