package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class TradeCommand implements CommandExecutor {

    private final ApexCore plugin;

    public TradeCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player p = (Player) sender;

        if (args.length == 0) {
            p.sendMessage(ChatColor.RED + "Usage: /trade <player> or /trade accept");
            return true;
        }

        if (args[0].equalsIgnoreCase("accept")) {
            plugin.getTradeManager().acceptInvite(p);
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null || !target.isOnline()) {
            p.sendMessage(ChatColor.RED + "Player not found.");
            return true;
        }

        if (target.equals(p)) {
            p.sendMessage(ChatColor.RED + "You cannot trade with yourself.");
            return true;
        }

        // Distance check (15 blocks)
        if (!p.getWorld().equals(target.getWorld()) || p.getLocation().distance(target.getLocation()) > 15) {
            p.sendMessage(ChatColor.RED + "That player is too far away to trade.");
            return true;
        }

        plugin.getTradeManager().sendInvite(p, target);
        return true;
    }
}
