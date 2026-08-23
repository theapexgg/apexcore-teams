package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

public class ForceAirdropCommand implements CommandExecutor {

    private final ApexCore plugin;

    public ForceAirdropCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }
        if (plugin.getLockedAirdropManager() == null) {
            sender.sendMessage(ChatColor.RED + "Locked airdrops are unavailable.");
            return true;
        }
        if (plugin.getLockedAirdropManager().isActive()) {
            sender.sendMessage(ChatColor.RED + "An airdrop sequence is already running!");
            return true;
        }
        plugin.getLockedAirdropManager().forceStart();
        sender.sendMessage(ChatColor.GREEN + "Locked airdrop sequence started.");
        return true;
    }
}
