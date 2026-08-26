package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class ForceTargetCommand implements CommandExecutor {

    private final ApexCore plugin;

    public ForceTargetCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        // Stop Subcommand
        if (args.length > 0 && args[0].equalsIgnoreCase("stop")) {
            if (!plugin.getTargetEventManager().isActive()) {
                sender.sendMessage(ChatColor.RED + "No target event is currently active.");
                return true;
            }
            plugin.getTargetEventManager().stopEvent();
            sender.sendMessage(ChatColor.GREEN + "Target event stopped.");
            return true;
        }

        // Check if event is already active
        if (plugin.getTargetEventManager().isActive()) {
            sender.sendMessage(ChatColor.RED + "An event is already active!");
            return true;
        }

        // Player Count Safety Check (unless bypass is used)
        boolean bypass = args.length > 0 && args[0].equalsIgnoreCase("bypass");
        if (!bypass) {
            int onlineCount = Bukkit.getOnlinePlayers().size();
            if (onlineCount < 3) {
                sender.sendMessage(ChatColor.RED + "Cannot start Target Event: Not enough players.");
                sender.sendMessage(ChatColor.RED + "Current: " + onlineCount + "/3 required.");
                sender.sendMessage(ChatColor.GRAY + "Use '/forcetarget bypass' to force start anyway.");
                return true;
            }
        }

        if (!plugin.getTargetEventManager().forceStart()) {
            sender.sendMessage(ChatColor.RED + "Need 3 players in warzone to pick a Target.");
            return true;
        }
        sender.sendMessage(ChatColor.GREEN + "Target event force started!");
        return true;
    }
}
