package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.gui.StatsGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public class StatsCommand implements CommandExecutor {

    private final ApexCore plugin;

    public StatsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        // Handle /stats top
        if (args.length > 0 && args[0].equalsIgnoreCase("top")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Only players can view GUI leaderboards.");
                return true;
            }
            plugin.getLeaderboardGUI().openMainMenu((Player) sender);
            return true;
        }

        // Handle /stats [player]
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Console must specify a player.");
            return true;
        }

        Player viewer = (Player) sender;
        UUID targetId;
        String targetName;

        if (args.length == 0) {
            targetId = viewer.getUniqueId();
            targetName = viewer.getName();
        } else {
            Player online = Bukkit.getPlayerExact(args[0]);
            if (online != null) {
                targetId = online.getUniqueId();
                targetName = online.getName();
            } else {
                UUID stored = plugin.getPlayerDataManager().resolveStoredUuidByName(args[0]);
                if (stored == null) {
                    viewer.sendMessage(ChatColor.RED + "Player never joined.");
                    return true;
                }
                OfflinePlayer offline = Bukkit.getOfflinePlayer(stored);
                targetId = stored;
                targetName = offline.getName() != null ? offline.getName() : args[0];
            }
        }

        PlayerData loaded = plugin.getPlayerDataManager().getOrLoadData(targetId, targetName);
        if (loaded == null) {
            viewer.sendMessage(ChatColor.RED + "Could not load stats for " + targetName + ".");
            return true;
        }

        new StatsGUI(plugin).open(viewer, targetId, targetName);
        return true;
    }
}
