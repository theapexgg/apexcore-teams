package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class NdtCommand implements CommandExecutor {

    private final ApexCore plugin;

    public NdtCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }

        Player p = (Player) sender;

        int max = p.getMaximumNoDamageTicks();
        int current = p.getNoDamageTicks();

        p.sendMessage(ChatColor.GOLD + "NDT Debug:");
        p.sendMessage(ChatColor.YELLOW + "MaximumNoDamageTicks: " + ChatColor.WHITE + max);
        p.sendMessage(ChatColor.YELLOW + "NoDamageTicks (current): " + ChatColor.WHITE + current);
        return true;
    }
}
