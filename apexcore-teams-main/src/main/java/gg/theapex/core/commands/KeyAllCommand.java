package gg.theapex.core.commands;

import gg.theapex.core.crates.Crate;
import gg.theapex.core.managers.CrateManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class KeyAllCommand implements CommandExecutor {

    private final CrateManager crateManager;

    public KeyAllCommand(CrateManager crateManager) {
        this.crateManager = crateManager;
    }

    private String color(String msg) {
        return ChatColor.translateAlternateColorCodes('&', msg);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin.keyall")) {
            sender.sendMessage(color("&cNo permission."));
            return true;
        }

        if (args.length < 1) {
            sender.sendMessage(color("&cUsage: /keyall <crate> [amount]"));
            return true;
        }

        String crateId = args[0];
        Crate crate = crateManager.getCrate(crateId);

        if (crate == null) {
            sender.sendMessage(color("&cCrate with ID '" + crateId + "' not found."));
            return true;
        }

        int amount = 1;
        if (args.length > 1) {
            try {
                amount = Integer.parseInt(args[1]);
                if (amount < 1) {
                    sender.sendMessage(color("&cAmount must be positive."));
                    return true;
                }
            } catch (NumberFormatException e) {
                sender.sendMessage(color("&cInvalid number format."));
                return true;
            }
        }

        int count = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            crateManager.giveKey(player, crate.getId(), amount);
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1.0f, 1.0f);
            count++;
        }

        String amountString = (amount > 1 ? " x" + amount : "");
        Bukkit.broadcastMessage(color(" "));
        Bukkit.broadcastMessage(color("&d&lKEY ALL EVENT!"));
        Bukkit.broadcastMessage(color("&7Everyone has received &f" + crate.getDisplayName() + "&7 virtual keys" + amountString + "!"));
        Bukkit.broadcastMessage(color(" "));

        sender.sendMessage(color("&aSuccessfully gave virtual keys to " + count + " players."));
        return true;
    }
}
