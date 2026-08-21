package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class RefundCommand implements CommandExecutor {

    private final ApexCore plugin;

    public RefundCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean onCommand(CommandSender sender, Command command,
                             String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }

        Player staff = (Player) sender;
        if (!staff.hasPermission("core.command.refund")
                && !staff.hasPermission("apex.staff.refund")) {
            staff.sendMessage(ChatUtil.color("&8[&6Refund&8] &cNo permission."));
            return true;
        }
        if (args.length != 1) {
            staff.sendMessage(ChatUtil.color(
                    "&8[&6Refund&8] &7Usage: &f/" + label + " <player>"));
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        if (!target.isOnline() && !target.hasPlayedBefore()) {
            staff.sendMessage(ChatUtil.color("&8[&6Refund&8] &cPlayer not found."));
            return true;
        }
        if (staff.getUniqueId().equals(target.getUniqueId())
                && !staff.isOp()) {
            staff.sendMessage(ChatUtil.color(
                    "&8[&6Refund&8] &cYou can't refund yourself."));
            return true;
        }

        plugin.getRefundManager().openRefundMenu(staff, target);
        return true;
    }
}