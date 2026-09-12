package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.WarpGUI;
import gg.theapex.core.managers.WarpManager;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class WarpCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;
    private final WarpGUI warpGUI;
    private final WarpManager warpManager;

    public WarpCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.warpGUI = plugin.getWarpGUI();
        this.warpManager = plugin.getWarpManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command!");
            return true;
        }

        Player player = (Player) sender;

        if (!isStaff(player)) {
            player.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        // /warp -> Open GUI
        if (args.length == 0) {
            warpGUI.openWarpMenu(player);
            return true;
        }

        // /warp <name> -> Direct Teleport Logic
        String warpName = args[0].toLowerCase();

        if (!warpManager.hasWarp(warpName)) {
            player.sendMessage(ChatColor.RED + "Warp '" + warpName + "' not found.");
            return true;
        }

        Location target = warpManager.getWarp(warpName);

        // Use the centralized manager method we just created
        warpManager.teleportWithWarmup(player, target, warpName);

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!isStaff(sender)) return Collections.emptyList();
        if (args.length == 1) {
            List<String> out = new ArrayList<String>();
            String lower = args[0].toLowerCase();
            for (String name : warpManager.getWarpNames()) {
                if (name.startsWith(lower)) out.add(name);
            }
            return out;
        }
        return Collections.emptyList();
    }

    private static boolean isStaff(CommandSender sender) {
        return sender.hasPermission("apex.staff") || sender.hasPermission("apex.admin");
    }
}
