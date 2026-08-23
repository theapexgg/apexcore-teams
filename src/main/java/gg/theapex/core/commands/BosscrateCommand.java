package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.gui.CratePreviewGUI;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /bosscrate — preview Boss Crate + show virtual key balance.
 */
public class BosscrateCommand implements CommandExecutor {

    private final ApexCore plugin;

    public BosscrateCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        Player p = (Player) sender;
        if (plugin.getCrateManager() == null) {
            p.sendMessage(ChatUtil.color("&cCrates unavailable."));
            return true;
        }

        String crateId = "boss";
        if (args.length > 0 && args[0].equalsIgnoreCase("premium")) {
            crateId = "boss-premium";
        }

        Crate crate = plugin.getCrateManager().getCrate(crateId);
        int keys = crate != null ? plugin.getCrateManager().getVirtualKeyBalance(p, crate) : 0;

        p.sendMessage(ApexTypography.channelLine("BOSS",
                "&7Virtual keys" + ApexTypography.SEP_META + "&e" + keys
                        + " &8(" + crateId + ")"));
        p.sendMessage(ApexTypography.channelLine("BOSS",
                "&7Open at a placed Boss Crate, or preview below."));
        if (crate != null) {
            CratePreviewGUI.open(p, crate);
        } else {
            p.sendMessage(ChatUtil.color("&cBoss crate not loaded yet — check crates.yml."));
        }
        return true;
    }
}
