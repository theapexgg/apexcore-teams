package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.CoinflipGUI;
import gg.theapex.core.gui.CoinflipRollGUI;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CoinflipCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public CoinflipCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command!");
            return true;
        }

        Player player = (Player) sender;

        if (args.length > 0 && args[0].equalsIgnoreCase("item")) {
            if (args.length == 1) {
                plugin.getItemCoinflipManager().openGui(player);
                return true;
            }
            if (args[1].equalsIgnoreCase("create")) {
                plugin.getItemCoinflipManager().createGame(player);
                return true;
            }
            if (args[1].equalsIgnoreCase("cancel")) {
                plugin.getItemCoinflipManager().cancelOwnGame(player);
                return true;
            }
            if (args[1].equalsIgnoreCase("join")) {
                if (args.length >= 3) {
                    try {
                        int id = Integer.parseInt(args[2]);
                        plugin.getItemCoinflipManager().joinById(player, id);
                    } catch (NumberFormatException ex) {
                        player.sendMessage(ChatColor.RED + "Use /cf item join <id>");
                    }
                } else {
                    plugin.getItemCoinflipManager().joinFirstAvailable(player);
                }
                return true;
            }
            player.sendMessage(ChatColor.YELLOW + "Item CF: /cf item, /cf item create, /cf item join [id], /cf item cancel");
            return true;
        }

        if (args.length == 0) {
            // OPEN GUI
            new CoinflipGUI(plugin).open(player);
            player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
            return true;
        }

        if (args.length != 2) {
            player.sendMessage(ChatColor.RED + "Usage: /cf <amount> <heads|tails>");
            return true;
        }

        // CREATE GAME
        try {
            double amount = Double.parseDouble(args[0]);
            if (!Double.isFinite(amount)) {
                player.sendMessage(ChatColor.RED + "Invalid amount.");
                return true;
            }
            if (amount < 100 || amount > 1000000) {
                player.sendMessage(ChatColor.RED + "Amount must be between $100 - $1,000,000!");
                return true;
            }

            boolean heads = args[1].equalsIgnoreCase("heads");
            if (!heads && !args[1].equalsIgnoreCase("tails")) {
                player.sendMessage(ChatColor.RED + "Side must be 'heads' or 'tails'!");
                return true;
            }

            plugin.getCoinflipManager().createGame(player, amount, heads);

        } catch (NumberFormatException e) {
            player.sendMessage(ChatColor.RED + "Invalid amount! Use numbers only.");
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(args[0], Arrays.asList("item"));
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("item")) {
            return filter(args[1], Arrays.asList("create", "cancel", "join"));
        }
        if (args.length == 2 && !args[0].equalsIgnoreCase("item")) {
            return filter(args[1], Arrays.asList("heads", "tails"));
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
