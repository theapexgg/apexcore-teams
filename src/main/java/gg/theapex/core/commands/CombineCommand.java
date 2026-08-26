package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class CombineCommand implements CommandExecutor {

    private final ApexCore plugin;

    public CombineCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cOnly players can use the custom-enchant combiner."));
            return true;
        }
        if (plugin.getEnchantCombineGUI() == null) {
            sender.sendMessage(ChatUtil.color("&cThe custom-enchant combiner is not available right now."));
            return true;
        }
        plugin.getEnchantCombineGUI().open((Player) sender);
        return true;
    }
}
