package gg.theapex.core.commands;

import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class UpgradeCommand implements CommandExecutor {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player player = (Player) sender;
        player.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Set and weapon upgrades are gone."));
        player.sendMessage(ChatUtil.color("&7Pets still upgrade with &e/pet upgrade&7."));
        return true;
    }
}
