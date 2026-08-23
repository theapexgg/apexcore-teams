package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SetWarpCommand implements CommandExecutor, TabCompleter {
    private final ApexCore plugin;

    public SetWarpCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this!");
            return true;
        }

        Player player = (Player) sender;

        if (!player.hasPermission("apex.admin")) {
            player.sendMessage(ChatColor.RED + "No permission!");
            return true;
        }

        if (args.length == 1) {
            String warpName = args[0].toLowerCase();
            if (isWarpAction(warpName)) {
                player.sendMessage(ChatColor.RED + "Usage: /setwarp <name>  or  /setwarp <set|delete> <name>");
                return true;
            }
            plugin.getWarpManager().saveWarp(warpName, player.getLocation());
            player.sendMessage(ChatColor.GREEN + "Warp '" + warpName + "' created!");
            return true;
        }

        if (args.length < 2) {
            player.sendMessage(ChatColor.RED + "Usage: /setwarp <name>  or  /setwarp <set|delete> <name>");
            return true;
        }

        String action = args[0].toLowerCase();
        String warpName = args[1].toLowerCase();

        if (action.equals("set") || action.equals("create")) {
            plugin.getWarpManager().saveWarp(warpName, player.getLocation());
            player.sendMessage(ChatColor.GREEN + "Warp '" + warpName + "' created!");
        } else if (action.equals("delete") || action.equals("remove")) {
            plugin.getWarpManager().deleteWarp(warpName);
            player.sendMessage(ChatColor.GREEN + "Warp '" + warpName + "' deleted!");
        } else {
            player.sendMessage(ChatColor.RED + "Usage: /setwarp <name>  or  /setwarp <set|delete> <name>");
        }

        return true;
    }

    private static boolean isWarpAction(String token) {
        return token.equals("set") || token.equals("create")
                || token.equals("delete") || token.equals("remove");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(args[0], Arrays.asList("set", "create", "delete", "remove"));
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("delete") || args[0].equalsIgnoreCase("remove"))) {
            List<String> out = new ArrayList<String>();
            String lower = args[1].toLowerCase();
            for (String name : plugin.getWarpManager().getWarpNames()) {
                if (name.startsWith(lower)) out.add(name);
            }
            return out;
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
