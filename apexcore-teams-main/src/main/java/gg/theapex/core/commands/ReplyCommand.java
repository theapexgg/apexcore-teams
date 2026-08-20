package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.MessageManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class ReplyCommand implements CommandExecutor {

    private final ApexCore plugin;

    public ReplyCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length < 1) {
            p.sendMessage(ChatUtil.color("&cUsage: /r <message>"));
            return true;
        }

        Player target = plugin.getMessageManager().getLastContact(p.getUniqueId());
        if (target == null) {
            p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&7You have no recent conversation to reply to."));
            return true;
        }

        String message = String.join(" ", args);

        switch (plugin.getMessageManager().send(p, target, message)) {
            case IGNORED:
                p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&7That player has you &eignored&7."));
                break;
            case BLOCKED_STATE:
                p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&cYou cannot send messages while frozen."));
                break;
            case TARGET_OFFLINE:
                p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&7That player is no longer online."));
                break;
            case MUTED:
                p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&cYou cannot send private messages while muted."));
                break;
            case RATE_LIMITED:
                p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&cYou are messaging too fast — slow down."));
                break;
            default:
                break;
        }
        return true;
    }
}
