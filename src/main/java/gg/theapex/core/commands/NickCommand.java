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

public class NickCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;
    private static final String PREFIX = ChatColor.translateAlternateColorCodes('&', "&6&lAPEX &8» &7");

    public NickCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player player = (Player) sender;
        if (!canUseNick(player)) {
            player.sendMessage(PREFIX + ChatColor.RED + "This command is available for Vanguard, Serpent, and APEX.");
            return true;
        }

        if (args.length == 0) {
            player.sendMessage(PREFIX + ChatColor.YELLOW + "Usage: /nick <name|off>");
            return true;
        }

        if (args[0].equalsIgnoreCase("off") || args[0].equalsIgnoreCase("reset") || args[0].equalsIgnoreCase("clear")) {
            plugin.getNicknameManager().clearNick(player);
            player.sendMessage(PREFIX + ChatColor.GRAY + "Nickname cleared.");
            return true;
        }

        String nick = ChatColor.stripColor(args[0]).trim();
        if (!nick.matches("^[A-Za-z0-9_]{3,16}$")) {
            player.sendMessage(PREFIX + ChatColor.RED + "Nickname must be 3-16 characters (letters, numbers, underscore).");
            return true;
        }

        plugin.getNicknameManager().setNick(player, nick);
        player.sendMessage(PREFIX + ChatColor.GRAY + "Nickname set to " + ChatColor.GOLD + nick + ChatColor.GRAY + ".");
        return true;
    }

    private boolean canUseNick(Player player) {
        return player.hasPermission("apex.rank.vanguard")
                || player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.apex");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<String>();
            String p = args[0].toLowerCase();
            for (String o : Arrays.asList("off", "reset", "clear")) {
                if (o.startsWith(p)) out.add(o);
            }
            return out;
        }
        return Collections.emptyList();
    }
}
