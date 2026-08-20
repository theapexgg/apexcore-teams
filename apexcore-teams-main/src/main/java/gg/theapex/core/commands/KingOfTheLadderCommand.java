package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.KingOfTheLadderManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class KingOfTheLadderCommand implements CommandExecutor {

    private final ApexCore plugin;

    public KingOfTheLadderCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        KingOfTheLadderManager manager = plugin.getKingOfTheLadderManager();
        if (args.length == 0) {
            sender.sendMessage(ChatUtil.color("&6/kotl start &7- Start now"));
            sender.sendMessage(ChatUtil.color("&6/kotl stop &7- Stop active event"));
            sender.sendMessage(ChatUtil.color("&6/kotl setspawn &7- Fallback floor when &fevents.kotl.random-region &7is unset or has no spots"));
            sender.sendMessage(ChatUtil.color("&6/kotl schedule &7- Show today's random schedule"));
            sender.sendMessage(ChatUtil.color("&8Configure &fevents.kotl.random-region &8(WG id) for envoy-style random ladder spawns."));
            return true;
        }

        String sub = args[0].toLowerCase();
        if ("start".equals(sub)) {
            manager.startNow();
            sender.sendMessage(ChatUtil.color("&aStarted King of the Ladder."));
            return true;
        }
        if ("stop".equals(sub)) {
            manager.stopNow("Stopped by staff");
            sender.sendMessage(ChatUtil.color("&cStopped King of the Ladder."));
            return true;
        }
        if ("setspawn".equals(sub)) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatUtil.color("&cOnly players can set spawn."));
                return true;
            }
            Location loc = ((Player) sender).getLocation();
            manager.setSpawn(loc);
            sender.sendMessage(ChatUtil.color("&aKing of the Ladder spawn set."));
            return true;
        }
        if ("schedule".equals(sub)) {
            sender.sendMessage(ChatUtil.color("&6KOTL schedule today: &f" + manager.getDailySchedule().toString()));
            return true;
        }
        return true;
    }
}
