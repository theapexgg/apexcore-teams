package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /balance (aliases: /bal, /money)
 *
 * /balance          — view your own balance
 * /balance <player> — view another player's balance (online or ever-joined offline)
 */
public class BalanceCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public BalanceCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (plugin.getEconomyManager().getEconomy() == null) {
            sender.sendMessage(ChatUtil.channel("BALANCE") + ChatUtil.color("&cEconomy is unavailable right now. &7Contact staff if this persists."));
            return true;
        }

        if (args.length == 0) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatUtil.color("&cUsage: /balance <player>"));
                return true;
            }
            Player p = (Player) sender;
            double bal = plugin.getEconomyManager().getBalance(p);
            sender.sendMessage(ChatUtil.channel("BALANCE") + ChatUtil.color("&7Your balance: &a$" + format(bal)));
            return true;
        }

        String targetName = args[0];
        Player online = Bukkit.getPlayerExact(targetName);
        OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayer(targetName);

        if (target == null || (online == null && !target.hasPlayedBefore())) {
            sender.sendMessage(ChatUtil.channel("BALANCE") + ChatUtil.color("&cThat player has never played on this server."));
            return true;
        }

        double bal = plugin.getEconomyManager().getBalance(target);
        String displayName = target.getName() != null ? target.getName() : targetName;

        boolean self = sender instanceof Player && ((Player) sender).getUniqueId().equals(target.getUniqueId());
        if (self) {
            sender.sendMessage(ChatUtil.channel("BALANCE") + ChatUtil.color("&7Your balance: &a$" + format(bal)));
        } else {
            sender.sendMessage(ChatUtil.channel("BALANCE") + ChatUtil.color("&f" + displayName + "&7's balance: &a$" + format(bal)));
        }
        return true;
    }

    private String format(double amount) {
        return String.format("%,.2f", amount);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return new ArrayList<String>();
        String partial = args[0].toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<String>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(partial)) {
                names.add(p.getName());
            }
        }
        return names;
    }
}
