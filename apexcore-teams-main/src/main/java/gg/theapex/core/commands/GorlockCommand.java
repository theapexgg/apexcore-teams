package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.boss.BossDefinition;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class GorlockCommand implements CommandExecutor {
    private final ApexCore plugin;

    public GorlockCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("§cOnly players.");
            return true;
        }

        Player p = (Player) sender;

        if (plugin.getBossManager() != null && plugin.getBossManager().isActive()) {
            BossDefinition def = plugin.getBossManager().getActiveDefinition();
            String name = def != null ? def.getPlainName() : "Boss";
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&lAPEX &8» &6&l" + name + " &8» &aACTIVE"));
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8» &7Open &f/boss &7for damage, teams, and eligibility."));
        } else {
            String next = plugin.getBossManager() != null
                    ? plugin.getBossManager().getNextBossSummary() : "?";
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&lAPEX &8» &6&lBoss &8» &7Inactive"));
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8» &7Next window: &e" + next + " &7— &f/boss"));
        }

        return true;
    }
}
