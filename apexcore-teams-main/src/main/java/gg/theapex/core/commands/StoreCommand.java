package gg.theapex.core.commands;

import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

/**
 * Web store pointer; {@code /store} and {@code /buy} are equivalent.
 */
public class StoreCommand implements CommandExecutor {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        sender.sendMessage("");
        sender.sendMessage(ChatUtil.color(" &e&l store.theapex.gg"));
        sender.sendMessage("");
        return true;
    }
}
