package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.FishingContest;
import gg.theapex.core.managers.FishingManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;

public class FishingContestCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = ChatUtil.color("&a&lFISHING &8| &r");
    private static final String NO_PERM = ChatUtil.color("&cYou don't have permission to do that.");

    private final FishingManager manager;

    public FishingContestCommand(ApexCore plugin) {
        this.manager = plugin.getFishingManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {

        // ── /fishing start [seconds] ──────────────────────────────────────────
        if (args.length >= 1 && args[0].equalsIgnoreCase("start")) {
            if (!sender.hasPermission("apex.fishing.start")) {
                sender.sendMessage(NO_PERM);
                return true;
            }

            int duration = 300;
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

            if (manager.getFishingContest() != null && manager.getFishingContest().isActive()) {
                sender.sendMessage(PREFIX + ChatUtil.color("&cA contest is already running!"));
                return true;
            }

            manager.startContest(duration);
            sender.sendMessage(PREFIX + ChatUtil.color("&fContest started for &a"
                    + FishingContest.formatTime(duration) + "&f."));
            return true;
        }

        // ── /fishing loot — rare loot table editor ────────────────────────────
        if (args.length >= 1 && args[0].equalsIgnoreCase("loot")) {
            if (!sender.hasPermission("apex.fishing.start")) {
                sender.sendMessage(NO_PERM);
                return true;
            }
            if (!(sender instanceof Player)) {
                sender.sendMessage(PREFIX + ChatUtil.color("&cOnly players can open the loot editor."));
                return true;
            }
            gg.theapex.core.gui.FishingLootAdminGUI.open((Player) sender);
            return true;
        }

        // ── /fishing stop ─────────────────────────────────────────────────────
        if (args.length >= 1 && args[0].equalsIgnoreCase("stop")) {
            if (!sender.hasPermission("apex.fishing.stop")) {
                sender.sendMessage(NO_PERM);
                return true;
            }

            FishingContest contest = manager.getFishingContest();
            if (contest == null || !contest.isActive()) {
                sender.sendMessage(PREFIX + ChatUtil.color("&cNo contest is currently running."));
                return true;
            }
            contest.stop();
            sender.sendMessage(PREFIX + ChatUtil.color("&fContest force-stopped."));
            return true;
        }

        // ── /fishing (no args / top / info) ──────────────────────────────────
        FishingContest contest = manager.getFishingContest();

        if (contest == null || !contest.isActive()) {
            sender.sendMessage(PREFIX + ChatUtil.color("&cNo fishing contest is currently running."));
            return true;
        }

        sender.sendMessage("");
        sender.sendMessage(PREFIX + ChatUtil.color("&7Time left &8· &f"
                + FishingContest.formatTime(contest.getTimer())));

        if (sender instanceof Player) {
            Player p = (Player) sender;
            int mine = contest.getPlayerFishCount(p);
            sender.sendMessage(PREFIX + ChatUtil.color("&7Your catch &8· &f" + mine + " fish"));
        }

        sender.sendMessage(PREFIX + ChatUtil.color("&7Leaderboard"));

        String[] rankColors = {"&6&l#1", "&e&l#2", "&f&l#3", "&7#4", "&7#5"};
        List<FishingContest.PlayerScore> top = contest.getTop(5);

        if (top.isEmpty()) {
            sender.sendMessage(ChatUtil.color("  &7No catches yet."));
        } else {
            for (int i = 0; i < top.size(); i++) {
                FishingContest.PlayerScore score = top.get(i);
                String rank = rankColors[Math.min(i, rankColors.length - 1)];
                sender.sendMessage(ChatUtil.color(
                        "  " + rank + " &f" + score.getName()
                                + " &8· &e" + score.getScore() + " &7fish"));
            }
        }
        sender.sendMessage("");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("apex.fishing.start") && !sender.hasPermission("apex.fishing.stop")) {
            return java.util.Collections.emptyList();
        }
        if (args.length == 1) return Arrays.asList("start", "stop", "loot");
        return java.util.Collections.emptyList();
    }
}
