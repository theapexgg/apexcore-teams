package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class FixCommand implements CommandExecutor {

    private final ApexCore plugin;

    public FixCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player p = (Player) sender;

        if (args.length > 0 && (args[0].equalsIgnoreCase("all") || args[0].equalsIgnoreCase("*"))) {
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            p.sendMessage(ChatColor.RED + "You cannot repair all items.");
            p.sendMessage(ChatColor.GRAY + "Please use /fix while holding an item.");
            return true;
        }

        plugin.getRepairManager().handleFixRequest(p, false);
        return true;
    }
}
