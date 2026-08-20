package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.WarpGUI;
import gg.theapex.core.managers.WarpManager;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class WarpCommand implements CommandExecutor {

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

        if (!player.hasPermission("apex.warp.use") && !player.hasPermission("apex.admin")) {
            player.sendMessage(ChatColor.RED + "You don't have permission to use warps.");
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
}
