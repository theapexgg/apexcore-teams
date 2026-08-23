package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class SocialSpyCommand implements CommandExecutor {

    private final ApexCore plugin;

    public SocialSpyCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (!p.hasPermission("apex.staff")) {
            p.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        boolean nowSpying = plugin.getMessageManager().toggleSpy(p.getUniqueId());
        if (nowSpying) {
            p.sendMessage(ChatUtil.color("&8[&dSPY&8] &aSocial spy &aenabled&7. All private messages are now visible to you."));
        } else {
            p.sendMessage(ChatUtil.color("&8[&dSPY&8] &cSocial spy &cdisabled&7."));
        }
        return true;
    }
}
