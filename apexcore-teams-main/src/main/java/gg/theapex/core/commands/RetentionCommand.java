package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class RetentionCommand implements CommandExecutor {
    private final ApexCore plugin;

    public RetentionCommand(ApexCore plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (label.equalsIgnoreCase("daily") || label.equalsIgnoreCase("rewards")) {
            plugin.getRetentionGUI().openDailyGUI(p);
        } else if (label.equalsIgnoreCase("playtime")) {
            plugin.getRetentionGUI().openPlaytimeGUI(p);
        }
        return true;
    }
}
