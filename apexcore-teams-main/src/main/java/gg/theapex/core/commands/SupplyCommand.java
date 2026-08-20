package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.SupplyCacheAdminGUI;
import gg.theapex.core.managers.SupplyCacheManager;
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

public class SupplyCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public SupplyCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(color("&6&lSUPPLY ADMIN &8»"));
            sender.sendMessage(color("  &e/supply admin &7- Open supply cache editor"));
            sender.sendMessage(color("  &e/supply reload &7- Reload supply.yml"));
            sender.sendMessage(color("  &e/supply preview <envoy|signal> &7- Preview loot rolls"));
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "admin":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Players only.");
                    return true;
                }
                SupplyCacheAdminGUI.openMain((Player) sender);
                break;

            case "reload":
                if (plugin.getSupplyCacheManager() != null) {
                    plugin.getSupplyCacheManager().reload();
                    sender.sendMessage(color("&aReloaded supply.yml"));
                } else {
                    sender.sendMessage(color("&cSupply cache manager not loaded."));
                }
                break;

            case "preview":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Players only.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(color("&cUsage: /supply preview <envoy|signal>"));
                    return true;
                }
                SupplyCacheManager.Profile profile = SupplyCacheManager.Profile.fromKey(args[1]);
                SupplyCacheAdminGUI.openPreview((Player) sender, profile);
                break;

            default:
                sender.sendMessage(color("&cUnknown subcommand. Use /supply"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("apex.admin")) return Collections.emptyList();
        if (args.length == 1) {
            List<String> out = new ArrayList<>();
            for (String s : Arrays.asList("admin", "reload", "preview")) {
                if (s.startsWith(args[0].toLowerCase())) out.add(s);
            }
            return out;
        }
        if (args.length == 2 && "preview".equalsIgnoreCase(args[0])) {
            List<String> out = new ArrayList<>();
            for (String s : Arrays.asList("envoy", "signal")) {
                if (s.startsWith(args[1].toLowerCase())) out.add(s);
            }
            return out;
        }
        return Collections.emptyList();
    }

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
