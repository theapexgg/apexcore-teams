package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

public class ForceBloodbathCommand implements CommandExecutor {

    private final ApexCore plugin;

    public ForceBloodbathCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }
        if (plugin.getBloodbathManager() == null) {
            sender.sendMessage(ChatColor.RED + "Bloodbath is unavailable.");
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("stop")) {
            if (!plugin.getBloodbathManager().isActive()) {
                sender.sendMessage(ChatColor.RED + "No Bloodbath is currently active.");
                return true;
            }
            plugin.getBloodbathManager().stopEvent();
            sender.sendMessage(ChatColor.GREEN + "Bloodbath stopped (no payouts).");
            return true;
        }

        if (plugin.getBloodbathManager().isActive()) {
            sender.sendMessage(ChatColor.RED + "A Bloodbath is already running!");
            return true;
        }
        if (plugin.getTargetEventManager() != null && plugin.getTargetEventManager().isActive()) {
            sender.sendMessage(ChatColor.RED + "A Target event is running — stop it first.");
            return true;
        }

        plugin.getBloodbathManager().forceStart();
        sender.sendMessage(ChatColor.GREEN + "Bloodbath force started!");
        return true;
    }
}
