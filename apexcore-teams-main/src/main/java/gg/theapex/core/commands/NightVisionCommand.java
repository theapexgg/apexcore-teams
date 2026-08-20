package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class NightVisionCommand implements CommandExecutor {
    private final ApexCore plugin;

    public NightVisionCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("§cOnly players can use this command.");
            return true;
        }

        Player player = (Player) sender;
        gg.theapex.core.data.PlayerData data = plugin.getPlayerDataManager().getData(player);  // CORRECT


        boolean enabled = !data.isNightVisionEnabled();
        data.setNightVisionEnabled(enabled);

        String status = enabled ? "§aenabled" : "§cdisabled";
        player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&7Night vision: " + status + " &7(" + (enabled ? "ON" : "OFF") + ")"));

        // Apply immediately
        if (enabled) {
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(
                    org.bukkit.potion.PotionEffectType.NIGHT_VISION, 999999, 0, false, false));
        } else {
            player.removePotionEffect(org.bukkit.potion.PotionEffectType.NIGHT_VISION);
        }

        return true;
    }
}
