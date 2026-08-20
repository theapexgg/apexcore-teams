package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.ShopAdminGUI;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ShopCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public ShopCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;

        Player p = (Player) sender;

        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!p.hasPermission("apex.staff")) {
                p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cNo permission."));
                return true;
            }
            plugin.getShopManager().reloadShopFromFile();
            p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&ashop.yml reloaded. Re-open the GUI to see changes."));
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("editor")) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatUtil.channel("SHOP") + ChatUtil.color("&cNo permission."));
                return true;
            }
            ShopAdminGUI.openMain(p);
            return true;
        }

        plugin.getShopManager().openShop(p, 1);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>();
            if (sender.hasPermission("apex.staff")) options.add("reload");
            if (sender.hasPermission("apex.admin")) options.add("editor");
            return filterPrefix(options, args[0]);
        }
        return Collections.emptyList();
    }

    private static List<String> filterPrefix(List<String> options, String prefix) {
        if (prefix == null || prefix.isEmpty()) return options;
        String lower = prefix.toLowerCase();
        List<String> out = new ArrayList<>();
        for (String opt : options) {
            if (opt.toLowerCase().startsWith(lower)) out.add(opt);
        }
        return out;
    }
}
