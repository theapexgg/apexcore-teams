package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class SetSpawnCommand implements CommandExecutor {
    private final ApexCore plugin;

    public SetSpawnCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players!");
            return true;
        }

        Player player = (Player) sender;
        if (!player.hasPermission("apex.admin.setspawn")) {
            player.sendMessage(ChatColor.RED + "No permission!");
            return true;
        }

        plugin.getSpawnManager().onSetSpawnCommand(player);
        return true;
    }
}
