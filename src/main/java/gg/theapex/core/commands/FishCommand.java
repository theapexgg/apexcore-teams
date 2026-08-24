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
 * NPC click / {@code /sellfish} opens the Fish Merchant sell GUI.
 * Typed chat is rejected — sell is merchant-only.
 * Console {@code sellfish sell <player>} sells immediately (admin).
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
                            + "&f/npc add Fish_Merchant command sellfish"));
            return true;
        }

        if (!plugin.getNPCManager().isNpcPlayerDispatch(p.getUniqueId())) {
            p.sendMessage(ChatUtil.color("&e&lFISH MERCHANT &8» &7Visit the merchant to sell your catch."));
            return true;
        }

        plugin.getFishMerchantGUI().open(p);
        return true;
    }
}
