package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class CombatTagCommand implements CommandExecutor {

    private final ApexCore plugin;

    public CombatTagCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (!plugin.getCombatManager().isTagged(p)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&a&lCOMBAT TAG &8» &cYou are not in combat"));
            return true;
        }

        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&c&lCOMBAT TAG &8» &cYou are still in combat"));
        return true;
    }
}
