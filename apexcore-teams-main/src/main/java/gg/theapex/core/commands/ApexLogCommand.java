package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.CommandLogGUI;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class ApexLogCommand implements CommandExecutor {

    private final ApexCore plugin;

    public ApexLogCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (!p.hasPermission("apex.admin")) {
            p.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length < 1) {
            p.sendMessage(ChatUtil.color("&cUsage: /apexlog <player> [page]"));
            p.sendMessage(ChatUtil.color("&7Tip: Use &f/stafflogs <player> command &7for persisted command history."));
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        int page = 1;
        if (args.length >= 2) {
            try {
                page = Integer.parseInt(args[1]);
                if (page < 1) page = 1;
            } catch (NumberFormatException ex) {
                p.sendMessage(ChatUtil.color("&cPage must be a number."));
                return true;
            }
        }

        CommandLogGUI.open(p, target, plugin, page);
        return true;
    }
}