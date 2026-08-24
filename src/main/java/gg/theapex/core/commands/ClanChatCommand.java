package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /cc [message]
 *
 * - /cc           → toggles team chat lock ON/OFF
 * - /cc <message> → sends a one-off team chat message without toggling
 *
 * When chat is locked ON, ALL regular chat is routed to team chat via
 * AsyncPlayerChatEvent in ClanChatListener.
 */
public class ClanChatCommand implements CommandExecutor {

    private final ApexCore plugin;
    private static final String PREFIX =
            ChatColor.GOLD + "[" + ChatColor.YELLOW + "CC" + ChatColor.GOLD + "] ";

    public ClanChatCommand(ApexCore plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) {
            p.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "You are not in a team.");
            return true;
        }

        // No args → toggle
        if (args.length == 0) {
            clan.toggleChat(p.getUniqueId());
            boolean now = clan.isChatToggled(p.getUniqueId());
            p.sendMessage(ChatColor.GRAY + "Clan chat " +
                    (now ? ChatColor.GREEN + "ENABLED" : ChatColor.RED + "DISABLED") +
                    ChatColor.GRAY + ".");
            return true;
        }

        // Args → send one-off message
        String message = String.join(" ", args);
        if (plugin.getPunishmentManager().tryBlockMutedChat(p)) return true;
        sendClanChat(p, clan, message);
        return true;
    }

    public static void sendClanChat(Player sender, Clan clan, String message) {
        ApexCore core = ApexCore.getInstance();
        if (core != null && core.getPunishmentManager().tryBlockMutedChat(sender)) return;
        if (core != null && core.getChatFilterManager() != null) {
            String filtered = core.getChatFilterManager().processOrDeny(sender, message);
            if (filtered == null) return;
            message = filtered;
        }
        ChatColor nameColor = clan.getNametagColorCode() != null
                ? ChatColor.getByChar(clan.getNametagColorCode().charAt(0))
                : ChatColor.YELLOW;
        if (nameColor == null) nameColor = ChatColor.YELLOW;
        String formatted = ChatColor.DARK_GRAY + "[" + nameColor + clan.getName()
                + ChatColor.DARK_GRAY + "] "
                + ChatColor.GOLD + sender.getName()
                + ChatColor.DARK_GRAY + ": "
                + ChatColor.WHITE + message;
        clan.broadcast(formatted);

        // Log to console
        org.bukkit.Bukkit.getLogger().info("[ClanChat] [" + clan.getName() + "] "
                + sender.getName() + ": " + message);
    }
}
