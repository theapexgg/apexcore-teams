package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

public class ChatFilterCommand implements CommandExecutor {

    private final ApexCore plugin;

    public ChatFilterCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("apex.staff.chat") && !sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(ChatColor.RED + "Usage: /chat <clear|lock|unlock|slow>");
            return true;
        }

        String sub = args[0].toLowerCase();
        if (Bukkit.getPluginManager().isPluginEnabled("NetworkCore")) {
            return dispatchNetworkCore(sender, sub, args);
        }

        return handleLocal(sender, sub, args);
    }

    private boolean dispatchNetworkCore(CommandSender sender, String sub, String[] args) {
        switch (sub) {
            case "clear":
            case "cc":
                Bukkit.dispatchCommand(sender, "clearchat");
                return true;
            case "lock":
            case "pause":
                Bukkit.dispatchCommand(sender, "chatlock");
                return true;
            case "unlock":
                Bukkit.dispatchCommand(sender, "chatlock off");
                return true;
            case "slow":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /chat slow <seconds>");
                    return true;
                }
                Bukkit.dispatchCommand(sender, "slowchat " + args[1]);
                return true;
            default:
                sender.sendMessage(ChatColor.RED + "Unknown sub-command. Use: clear, lock, unlock, slow");
                return true;
        }
    }

    private boolean handleLocal(CommandSender sender, String sub, String[] args) {
        switch (sub) {
            case "clear":
            case "cc":
                plugin.getChatFilterManager().clearChat();
                break;

            case "lock":
            case "pause":
                boolean newLockedState = !plugin.getChatFilterManager().isChatLocked();
                plugin.getChatFilterManager().setChatLocked(newLockedState);
                break;

            case "unlock":
                plugin.getChatFilterManager().setChatLocked(false);
                break;

            case "slow":
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /chat slow <seconds>");
                    return true;
                }

                try {
                    int seconds = Integer.parseInt(args[1]);
                    plugin.getChatFilterManager().setSlowChat(seconds);
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Invalid number.");
                }
                break;

            default:
                sender.sendMessage(ChatColor.RED + "Unknown sub-command. Use: clear, lock, unlock, slow");
                break;
        }

        return true;
    }
}
