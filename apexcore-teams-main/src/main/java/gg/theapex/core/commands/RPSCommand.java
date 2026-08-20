package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.RPSGameGUI;
import gg.theapex.core.gui.RPSMenuGUI;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class RPSCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final RPSMenuGUI menu;

    public RPSCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.menu = new RPSMenuGUI(plugin);
        plugin.getServer().getPluginManager().registerEvents(menu, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player p = (Player) sender;

        if (args.length == 0) {
            RPSGameGUI running = plugin.getRPSManager().getRunningGameFor(p);
            if (running != null) {
                running.reopen(p);
                return true;
            }
            menu.open(p);
            return true;
        }

        if (args[0].equalsIgnoreCase("cancel")) {
            if (plugin.getRPSManager().getRunningGameFor(p) != null) {
                p.sendMessage(ChatColor.RED + "Finish your current RPS game first.");
                return true;
            }
            plugin.getRPSManager().cancelGame(p);
            return true;
        }

        // /rps <amount>
        if (plugin.getRPSManager().getRunningGameFor(p) != null) {
            p.sendMessage(ChatColor.RED + "Finish your current RPS game first.");
            return true;
        }
        try {
            double amount = Double.parseDouble(args[0]);

            if (amount < 100) {
                p.sendMessage(ChatColor.RED + "Minimum bet is $100.");
                return true;
            }

            // Limit max bet if needed
            if (amount > 1000000) {
                p.sendMessage(ChatColor.RED + "Maximum bet is $1,000,000.");
                return true;
            }

            plugin.getRPSManager().createGame(p, amount);

        } catch (NumberFormatException e) {
            p.sendMessage(ChatColor.RED + "Invalid amount. Usage: /rps <amount>");
        }

        return true;
    }
}
