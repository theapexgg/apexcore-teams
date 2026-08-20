package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.QuestGUI;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class QuestCommand implements CommandExecutor {

    private final ApexCore plugin;

    public QuestCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        Player p = (Player) sender;
        QuestGUI gui = plugin.getQuestGUI();
        if (gui == null) {
            p.sendMessage(ChatUtil.color("&cQuests are unavailable."));
            return true;
        }
        gui.open(p);
        return true;
    }
}
