package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.RPSGameGUI;
import gg.theapex.core.gui.RPSMenuGUI;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class RPSCommand implements CommandExecutor, TabCompleter {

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
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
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
                p.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cFinish your current game first."));
                return true;
            }
            plugin.getRPSManager().cancelGame(p);
            return true;
        }

        if (plugin.getRPSManager().getRunningGameFor(p) != null) {
            p.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cFinish your current game first."));
            return true;
        }
        try {
            double amount = Double.parseDouble(args[0].replace(",", "").replace("$", ""));

            if (amount < 100) {
                p.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cMinimum bet is &f$100&c."));
                return true;
            }

            if (amount > 1_000_000) {
                p.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cMaximum bet is &f$1,000,000&c."));
                return true;
            }

            plugin.getRPSManager().createGame(p, amount);

        } catch (NumberFormatException e) {
            p.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cInvalid amount. Usage: &f/rps <amount>"));
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(args[0], Arrays.asList("cancel"));
        }
        return Collections.emptyList();
    }

    private List<String> filter(String prefix, List<String> options) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (String o : options) {
            if (o.toLowerCase().startsWith(p)) out.add(o);
        }
        return out;
    }
}
