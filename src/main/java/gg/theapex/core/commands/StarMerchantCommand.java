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
 * NPC click / {@code /starmerchant} opens the Star Merchant sell GUI.
 * Typed chat is rejected — sell is merchant-only.
 * Console {@code starmerchant sell <player>} sells immediately (admin).
 */
public class StarMerchantCommand implements CommandExecutor {

    private final ApexCore plugin;

    public StarMerchantCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (sender instanceof ConsoleCommandSender) {
            if (args.length >= 2 && args[0].equalsIgnoreCase("sell")) {
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t != null && t.isOnline()) {
                    plugin.getGrindingMobManager().sellGrindingNetherStars(t);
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
                    "&6&lSTAR MERCHANT &8» &7Packet NPC: &f/npc create \"Star Merchant\" &8— &f/npc add Star_Merchant command starmerchant"));
            return true;
        }

        if (!plugin.getNPCManager().isNpcPlayerDispatch(p.getUniqueId())) {
            p.sendMessage(ChatUtil.color("&6&lSTAR MERCHANT &8» &7Visit the merchant to sell your stars."));
            return true;
        }

        plugin.getStarMerchantGUI().open(p);
        return true;
    }
}
