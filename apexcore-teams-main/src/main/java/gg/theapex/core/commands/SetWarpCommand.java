package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class SetWarpCommand implements CommandExecutor {
    private final ApexCore plugin;

    public SetWarpCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this!");
            return true;
        }

        Player player = (Player) sender;

        if (!player.hasPermission("apex.admin")) {
            player.sendMessage(ChatColor.RED + "No permission!");
            return true;
        }

        if (args.length < 2) {
            player.sendMessage(ChatColor.RED + "Usage: /setwarp <set|delete> <name>");
            return true;
        }

        String action = args[0].toLowerCase();
        String warpName = args[1].toLowerCase();

        if (action.equals("set") || action.equals("create")) {
            plugin.getWarpManager().saveWarp(warpName, player.getLocation());
            player.sendMessage(ChatColor.GREEN + "Warp '" + warpName + "' created!");
        } else if (action.equals("delete") || action.equals("remove")) {
            plugin.getWarpManager().deleteWarp(warpName);
            player.sendMessage(ChatColor.GREEN + "Warp '" + warpName + "' deleted!");
        } else {
            player.sendMessage(ChatColor.RED + "Usage: /setwarp <set|delete> <name>");
        }

        return true;
    }
}
