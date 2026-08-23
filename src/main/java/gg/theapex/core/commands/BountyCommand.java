package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.BountyGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class BountyCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;
    private final BountyGUI gui;

    public BountyCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.gui = new BountyGUI(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        Player p = (Player) sender;

        // 1. Open GUI if no args
        if (args.length == 0) {
            gui.open(p);
            return true;
        }

        // 2. Set Bounty Logic: /bounty <player> <amount>
        if (args.length < 2) {
            p.sendMessage(ChatColor.RED + "Usage: /bounty <player> <amount>");
            return true;
        }

        String targetName = args[0];
        OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);

        // Allow setting on offline players if they have played before
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            p.sendMessage(ChatColor.RED + "Player '" + targetName + "' has never played before.");
            return true;
        }

        if (target.getUniqueId().equals(p.getUniqueId())) {
            p.sendMessage(ChatColor.RED + "You cannot put a bounty on yourself!");
            return true;
        }

        double amount;
        try {
            amount = Double.parseDouble(args[1]);
        } catch (NumberFormatException e) {
            p.sendMessage(ChatColor.RED + "Invalid amount.");
            return true;
        }

        if (!Double.isFinite(amount) || amount > 100_000_000D) {
            p.sendMessage(ChatColor.RED + "Invalid amount.");
            return true;
        }

        if (amount < 500) {
            p.sendMessage(ChatColor.RED + "Minimum bounty is $500.");
            return true;
        }

        if (!plugin.getEconomyManager().has(p, amount)) {
            p.sendMessage(ChatColor.RED + "Insufficient funds.");
            return true;
        }

        // Delegate to Manager
        plugin.getBountyManager().addBounty(p, target, amount);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<String>();
            String p = args[0].toLowerCase();
            for (Player pl : Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
            }
            return out;
        }
        return Collections.emptyList();
    }
}
