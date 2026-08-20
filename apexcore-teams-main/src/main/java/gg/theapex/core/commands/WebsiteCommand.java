package gg.theapex.core.commands;

import gg.theapex.core.websiteverify.WebsiteVerifyManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class WebsiteCommand implements CommandExecutor {

    private final WebsiteVerifyManager manager;

    public WebsiteCommand(WebsiteVerifyManager manager) {
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        manager.handleCommand((Player) sender, args);
        return true;
    }
}
