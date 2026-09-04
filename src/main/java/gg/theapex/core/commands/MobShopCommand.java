package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.MobShopAdminGUI;
import gg.theapex.core.utils.ApexTheme;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MobShopCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN_PERM = "apex.admin";

    private final ApexCore plugin;

    public MobShopCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0) {
            String sub = args[0].toLowerCase();
            if (sub.equals("editor") || sub.equals("edit") || sub.equals("admin")) {
                if (!sender.hasPermission(ADMIN_PERM)) {
                    sender.sendMessage(ApexTheme.prefix("&cNo permission."));
                    return true;
                }
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Only players can open the editor.");
                    return true;
                }
                MobShopAdminGUI.open((Player) sender);
                return true;
            }
            if (sub.equals("reload")) {
                if (!sender.hasPermission(ADMIN_PERM)) {
                    sender.sendMessage(ApexTheme.prefix("&cNo permission."));
                    return true;
                }
                if (plugin.getMobCoinManager().reloadCatalog()) {
                    sender.sendMessage(ApexTheme.prefix("&amobshop.yml reloaded."));
                } else {
                    sender.sendMessage(ApexTheme.prefix("&cCould not load mobshop.yml."));
                }
                return true;
            }
            if (sub.equals("rotate")) {
                if (!sender.hasPermission(ADMIN_PERM)) {
                    sender.sendMessage(ApexTheme.prefix("&cNo permission."));
                    return true;
                }
                plugin.getMobCoinManager().forceRotateUtil();
                sender.sendMessage(ApexTheme.prefix("&eUtil stock rotated."));
                return true;
            }
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }
        plugin.getMobCoinManager().openShop((Player) sender);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1 || !sender.hasPermission(ADMIN_PERM)) {
            return Collections.emptyList();
        }
        List<String> options = Arrays.asList("editor", "reload", "rotate");
        String prefix = args[0].toLowerCase();
        List<String> out = new ArrayList<>();
        for (String opt : options) {
            if (opt.startsWith(prefix)) out.add(opt);
        }
        return out;
    }
}
