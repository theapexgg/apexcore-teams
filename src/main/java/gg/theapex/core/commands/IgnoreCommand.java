package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class IgnoreCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public IgnoreCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length < 1) {
            p.sendMessage(ChatUtil.color("&cUsage: /ignore <player>"));
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            p.sendMessage(ChatUtil.color("&8[&eIGNORE&8] &cPlayer &f" + args[0] + " &cis not online."));
            return true;
        }

        if (target.equals(p)) {
            p.sendMessage(ChatUtil.color("&8[&eIGNORE&8] &7You cannot ignore yourself."));
            return true;
        }

        // Staff cannot be ignored
        if (target.hasPermission("apex.staff")) {
            p.sendMessage(ChatUtil.color("&8[&eIGNORE&8] &7You cannot ignore staff members."));
            return true;
        }

        boolean nowIgnoring = plugin.getMessageManager().toggleIgnore(p.getUniqueId(), target.getUniqueId());
        if (nowIgnoring) {
            p.sendMessage(ChatUtil.color("&8[&eIGNORE&8] &7Now ignoring &f" + target.getName() + "&7. They can no longer message you."));
        } else {
            p.sendMessage(ChatUtil.color("&8[&eIGNORE&8] &7No longer ignoring &f" + target.getName() + "&7."));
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
