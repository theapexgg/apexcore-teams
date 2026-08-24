package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;

/**
 * NPC click / {@code /emeraldmerchant} opens the Emerald Merchant sell GUI.
 * Typed chat is rejected — sell is merchant-only.
 * Console {@code emeraldmerchant sell <player>} sells immediately (admin).
 */
public class EmeraldMerchantCommand implements CommandExecutor {

    private final ApexCore plugin;

    public EmeraldMerchantCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (sender instanceof ConsoleCommandSender) {
            if (args.length >= 2 && args[0].equalsIgnoreCase("sell")) {
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t != null && t.isOnline()) {
                    plugin.getGrindingMobManager().sellGrindingEmeralds(t);
                }
                return true;
            }
            return true;
        }

        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length > 0 && (args[0].equalsIgnoreCase("spawn") || args[0].equalsIgnoreCase("remove"))) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatUtil.color("&cNo permission."));
                return true;
            }
            p.sendMessage(ChatUtil.color(
                    "&a&lEMERALD MERCHANT &8» &7Packet NPC: &f/npc create \"Emerald Merchant\" &8— &f/npc add Emerald_Merchant command emeraldmerchant"));
            return true;
        }

        if (!plugin.getNPCManager().isNpcPlayerDispatch(p.getUniqueId())) {
            p.sendMessage(ChatUtil.color("&a&lEMERALD MERCHANT &8» &7Visit the merchant to sell your emeralds."));
            return true;
        }

        plugin.getEmeraldMerchantGUI().open(p);
        return true;
    }
}
