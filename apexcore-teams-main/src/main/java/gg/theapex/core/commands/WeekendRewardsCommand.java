package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.util.WeekendRewardBoost;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import java.util.Locale;

public class WeekendRewardsCommand implements CommandExecutor {

    private final ApexCore plugin;

    public WeekendRewardsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            sender.sendMessage(ChatUtil.color("&6&lWEEKEND REWARDS &8— &7Status"));
            sender.sendMessage(WeekendRewardBoost.formatStatus(plugin, WeekendRewardBoost.VOTE_CFG, "Vote boost"));
            sender.sendMessage(WeekendRewardBoost.formatStatus(plugin, WeekendRewardBoost.EVENT_CFG, "Event boost"));
            return true;
        }

        String type = args[0].toLowerCase(Locale.ROOT);
        String basePath;
        String labelName;
        if (type.equals("vote") || type.equals("votes")) {
            basePath = WeekendRewardBoost.VOTE_CFG;
            labelName = "Double vote rewards";
        } else if (type.equals("event") || type.equals("events")) {
            basePath = WeekendRewardBoost.EVENT_CFG;
            labelName = "Double event rewards";
        } else {
            sendUsage(sender, label);
            return true;
        }

        if (args.length < 2) {
            sendUsage(sender, label);
            return true;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        boolean newState;
        if (action.equals("on") || action.equals("enable") || action.equals("true")) {
            newState = true;
        } else if (action.equals("off") || action.equals("disable") || action.equals("false")) {
            newState = false;
        } else if (action.equals("toggle")) {
            newState = !WeekendRewardBoost.isEnabled(plugin, basePath);
        } else {
            sendUsage(sender, label);
            return true;
        }

        WeekendRewardBoost.setEnabled(plugin, basePath, newState);
        String state = newState ? "&aenabled" : "&cdisabled";
        sender.sendMessage(ChatUtil.color("&6&lWEEKEND &8» &f" + labelName + " weekend boost is now " + state + "&f."));
        sender.sendMessage(WeekendRewardBoost.formatStatus(plugin, basePath,
                type.equals("vote") || type.equals("votes") ? "Vote boost" : "Event boost"));

        if (newState) {
            Bukkit.broadcastMessage(ChatUtil.color(
                    "&e&lWEEKEND &8» &a" + labelName + " &7are now &aenabled &7for weekends!"));
        }
        return true;
    }

    private void sendUsage(CommandSender sender, String label) {
        sender.sendMessage(ChatUtil.color("&6/" + label + " status &8— &7Show vote + event boost state"));
        sender.sendMessage(ChatUtil.color("&6/" + label + " vote <on|off|toggle>"));
        sender.sendMessage(ChatUtil.color("&6/" + label + " event <on|off|toggle>"));
    }
}
