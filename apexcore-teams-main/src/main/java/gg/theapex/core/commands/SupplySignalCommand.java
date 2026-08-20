package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public class SupplySignalCommand implements CommandExecutor {

    private final ApexCore plugin;

    public SupplySignalCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "Usage: /giveflare <player> <amount>");
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Player not found.");
            return true;
        }

        int amount = 1;
        try {
            amount = Integer.parseInt(args[1]);
        } catch (NumberFormatException ignored) {}

        ItemStack flare = plugin.getItemManager().getSupplySignal();
        flare.setAmount(amount);

        if (target.getInventory().firstEmpty() != -1) {
            target.getInventory().addItem(flare);
        } else {
            target.getWorld().dropItemNaturally(target.getLocation(), flare);
        }

        sender.sendMessage(ChatColor.GREEN + "Gave " + amount + " Flares to " + target.getName());
        return true;
    }
}
