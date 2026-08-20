package gg.theapex.core.commands;

import gg.theapex.core.discordlink.DiscordLinkManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class LinkCommand implements CommandExecutor {

    private final DiscordLinkManager discordLinkManager;
    private final String label;
    private final String url;
    /** When true, {@code /discord <code>} completes Discord verification (see discord-link-api). */
    private final boolean acceptVerificationCodes;

    public LinkCommand(DiscordLinkManager discordLinkManager, String label, String url, boolean acceptVerificationCodes) {
        this.discordLinkManager = discordLinkManager;
        this.label = label;
        this.url = url;
        this.acceptVerificationCodes = acceptVerificationCodes;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        Player player = (Player) sender;

        if (acceptVerificationCodes && args.length > 0) {
            String code = String.join("", args).trim();
            discordLinkManager.tryConfirmPlayerCode(player, code);
            return true;
        }

        player.sendMessage(ChatUtil.color("&6&lAPEX &8» &7" + label + ": &f" + url));
        if (acceptVerificationCodes) {
            player.sendMessage(ChatUtil.color("&8(&7Discord verify: &f/verify start &7on Discord, then &f/discord <code> &7here&8)"));
        }
        return true;
    }
}
