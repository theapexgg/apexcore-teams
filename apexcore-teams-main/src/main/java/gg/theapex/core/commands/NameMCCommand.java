package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class NameMCCommand implements CommandExecutor {

    private final ApexCore plugin;

    public NameMCCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }

        Player p = (Player) sender;
        plugin.getNameMCManager().verifyLike(p);
        return true;
    }
}