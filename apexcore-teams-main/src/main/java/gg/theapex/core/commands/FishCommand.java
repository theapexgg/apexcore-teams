package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;

/**
 * Selling is NPC/console only ({@code [CONSOLE] sellfish sell %player%}).
 */
public class FishCommand implements CommandExecutor {

    private final ApexCore plugin;

    public FishCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (sender instanceof ConsoleCommandSender) {
            if (args.length >= 2 && args[0].equalsIgnoreCase("sell")) {
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t != null && t.isOnline()) {
                    plugin.getFishingManager().sellFish(t);
                }
                return true;
            }
            return true;
        }

        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length > 0 && (args[0].equalsIgnoreCase("spawn") || args[0].equalsIgnoreCase("remove"))) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            p.sendMessage(ChatUtil.color(
                    "&b&lFISHING &8» &7Merchants use the packet NPC system: &f/npc create \"Fish Merchant\"&7, then "
                            + "&f/npc add Fish_Merchant command [CONSOLE] sellfish sell %player%"));
            return true;
        }

        if (args.length > 0) {
            p.sendMessage(ChatUtil.color(
                    "&b&lFISHING &8» &7Fish are sold only at the &3Fish Merchant &7NPC &8(&7interact to sell&8)&7."));
            return true;
        }

        p.sendMessage(ChatUtil.color(
                "&b&lFISHING &8» &7Sell your catch at the &3Fish Merchant &7NPC &8(&7right-click&8)&7."));
        return true;
    }
}
