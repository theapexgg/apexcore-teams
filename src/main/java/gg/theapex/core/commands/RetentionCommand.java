package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.RetentionAdminGUI;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class RetentionCommand implements CommandExecutor, TabCompleter {
    private final ApexCore plugin;

    public RetentionCommand(ApexCore plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (label.equalsIgnoreCase("retention")) {
            return handleAdmin(sender, label, args);
        }

        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (label.equalsIgnoreCase("daily") || label.equalsIgnoreCase("rewards")) {
            plugin.getRetentionGUI().openDailyGUI(p);
        } else if (label.equalsIgnoreCase("playtime")) {
            plugin.getRetentionGUI().openPlaytimeGUI(p);
        }
        return true;
    }

    private boolean handleAdmin(CommandSender sender, String label, String[] args) {
        if (!sender.hasPermission(RetentionAdminGUI.PERMISSION) && !sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatUtil.color("&cYou do not have permission to use this command."));
            return true;
        }

        String sub = args.length == 0 ? "editor" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("editor") || sub.equals("edit") || sub.equals("gui")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ApexTheme.prefix("&cOnly players can open the editor."));
                return true;
            }
            plugin.getRetentionAdminGUI().openHub((Player) sender);
            return true;
        }
        if (sub.equals("reload")) {
            plugin.getRetentionManager().reloadRetention();
            sender.sendMessage(ApexTheme.prefix("&aReloaded &fretention.yml&a."));
            return true;
        }
        if (sub.equals("reset")) {
            plugin.getRetentionManager().resetRetentionDefaults();
            sender.sendMessage(ApexTheme.prefix("&aRestored built-in daily and playtime rewards."));
            return true;
        }

        sender.sendMessage(ChatUtil.color("&8&m--------------------------------"));
        sender.sendMessage(ChatUtil.color("&6&lRetention Editor"));
        sender.sendMessage(ChatUtil.color("&f/" + label + " editor &8- &7edit daily / playtime rewards"));
        sender.sendMessage(ChatUtil.color("&f/" + label + " reload &8- &7reload retention.yml"));
        sender.sendMessage(ChatUtil.color("&f/" + label + " reset &8- &7restore built-in rewards"));
        sender.sendMessage(ChatUtil.color("&8&m--------------------------------"));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!alias.equalsIgnoreCase("retention")) return Collections.emptyList();
        if (!sender.hasPermission(RetentionAdminGUI.PERMISSION) && !sender.hasPermission("apex.admin")) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            return filter(Arrays.asList("editor", "edit", "reload", "reset"), args[0]);
        }
        return Collections.emptyList();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<String>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower)) out.add(option);
        }
        return out;
    }
}
