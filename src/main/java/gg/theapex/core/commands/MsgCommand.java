package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.MessageManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MsgCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public MsgCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length < 2) {
            p.sendMessage(ChatUtil.color("&cUsage: /msg <player> <message>"));
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&c" + args[0] + " &7is not online."));
            return true;
        }

        if (target.equals(p)) {
            p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&7You cannot message yourself."));
            return true;
        }

        String message = String.join(" ", Arrays.copyOfRange(args, 1, args.length));

        switch (plugin.getMessageManager().send(p, target, message)) {
            case IGNORED:
                p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&7That player has you &eignored&7."));
                break;
            case BLOCKED_STATE:
                p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&cYou cannot send messages while frozen."));
                break;
            case TARGET_OFFLINE:
                p.sendMessage(ChatUtil.channel("PM") + ChatUtil.color("&cPlayer not found."));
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

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<>();
            String p = args[0].toLowerCase();
            for (Player pl : Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
            }
            return out;
        }
        return Collections.emptyList();
    }
}
