package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.GiftGUI;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public class GiftCommand implements CommandExecutor {

    private final ApexCore plugin;

    public GiftCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
            p.sendMessage(ChatUtil.color("&6&lGIFT &8» &cYou cannot send gifts while in combat."));
            return true;
        }

        if (label.equalsIgnoreCase("gifts")) {
            GiftGUI.openInbox(p, plugin);
            return true;
        }

        if (args.length < 1) {
            p.sendMessage(ChatUtil.color("&6&lGIFT &8» &7/gift &f<player> &8- &7place items in the menu, then confirm"));
            p.sendMessage(ChatUtil.color("&6&lGIFT &8» &7/gifts &8- &7open your inbox"));
            return true;
        }

        String query = args[0];
        Player onlineTarget = Bukkit.getPlayer(query);
        UUID targetId = onlineTarget != null
                ? onlineTarget.getUniqueId()
                : plugin.getPlayerDataManager().resolveStoredUuidByName(query);
        if (targetId == null) {
            p.sendMessage(ChatUtil.color("&cPlayer not found."));
            return true;
        }
        if (targetId.equals(p.getUniqueId())) {
            p.sendMessage(ChatUtil.color("&cYou cannot gift yourself."));
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(targetId);
        String displayName = target.getName() != null ? target.getName() : query;
        GiftGUI.openCompose(p, plugin, targetId, displayName);
        return true;
    }
}
