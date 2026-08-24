package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class ChatColorCommand implements CommandExecutor {

    private final ApexCore plugin;

    public ChatColorCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;
        if (!hasAccess(player)) {
            player.sendMessage(ChatColor.RED + "Only Serpent and APEX can customize chat color.");
            return true;
        }

        plugin.getRankChatColorGUI().open(player);
        return true;
    }

    private boolean hasAccess(Player player) {
        return player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.apex")
                || player.hasPermission("apex.chatcolor")
                || player.hasPermission("apex.staff")
                || player.hasPermission("apex.admin");
    }
}
