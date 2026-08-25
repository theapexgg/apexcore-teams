package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.AFKPoolRewardsGUI;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class AfkCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public AfkCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;
        if (args.length > 0
                && (args[0].equalsIgnoreCase("rewards")
                || args[0].equalsIgnoreCase("reward"))) {
            AFKPoolRewardsGUI.open(player);
            return true;
        }

        Location afkWarp = plugin.getWarpManager().getWarp("afkpool");
        if (afkWarp == null) afkWarp = plugin.getWarpManager().getWarp("afk");
        if (afkWarp == null && plugin.getAfkPoolManager() != null) {
            afkWarp = plugin.getAfkPoolManager().getAfkSpawnLocation();
        }

        if (afkWarp == null) {
            player.sendMessage(ChatUtil.color(
                    "&c&lERROR &8» &7AFK warp is not configured."));
            return true;
        }

        plugin.getWarpManager().teleportWithWarmup(player, afkWarp, "afkpool");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = Arrays.asList("rewards");
            String lower = args[0].toLowerCase();
            for (String opt : options) {
                if (opt.startsWith(lower)) return Collections.singletonList(opt);
            }
        }
        return Collections.emptyList();
    }
}
