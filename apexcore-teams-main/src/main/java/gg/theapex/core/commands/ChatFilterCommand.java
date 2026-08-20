package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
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
        if (!sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(ChatColor.RED + "Usage: /chat <clear|lock|slow>");
            return true;
        }

        String sub = args[0].toLowerCase();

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

            case "mute":
            case "unmute":
                sender.sendMessage(ChatColor.RED + "Use LiteBans commands for punishments: /mute or /unmute");
                break;

            default:
                sender.sendMessage(ChatColor.RED + "Unknown sub-command. Use: clear, lock, slow");
                break;
        }

        return true;
    }
}
