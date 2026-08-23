package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /help, /guide, /wiki, /info — opens the interactive guide hub or onboarding tour.
 */
public class GuideCommand implements CommandExecutor {

    /** @deprecated use {@link gg.theapex.core.gui.GuideGUI#HUB_TITLE} */
    public static final String GUI_MENU_TITLE = gg.theapex.core.gui.GuideGUI.HUB_TITLE;

    private final ApexCore plugin;

    public GuideCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        Player player = (Player) sender;

        if (args.length > 0) {
            String sub = args[0].toLowerCase();
            if (sub.equals("start") || sub.equals("onboarding") || sub.equals("tour")) {
                plugin.getOnboardingGUI().open(player, 0);
                return true;
            }
            if (sub.equals("skip")) {
                plugin.getOnboardingGUI().skip(player);
                return true;
            }
            if (sub.equals("help")) {
                sendUsage(player);
                return true;
            }
        }

        plugin.getGuideGUI().openHub(player);
        return true;
    }

    private void sendUsage(Player player) {
        player.sendMessage(ChatUtil.channel("GUIDE") + ChatUtil.color("&7Commands:"));
        player.sendMessage(ChatUtil.color("  &e/guide &8· &7full reference menu"));
        player.sendMessage(ChatUtil.color("  &e/guide start &8· &7interactive new-player tour"));
        player.sendMessage(ChatUtil.color("  &e/rules &8· &7network rules"));
        player.sendMessage(ChatUtil.color("  &e/ranks &8· &7rank perks"));
    }
}
