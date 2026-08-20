package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.managers.PunishmentManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Console-safe anticheat entry point. Karhu should run: {@code acban %PLAYER% Cheating}
 * Must stay synchronous — jail/kick/broadcast require the main thread.
 */
public class AcBanCommand implements CommandExecutor {

    private final PunishmentManager manager;

    public AcBanCommand(ApexCore plugin) {
        this.manager = plugin.getPunishmentManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (sender instanceof Player && !sender.hasPermission("apex.punish.ac")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /acban <player> [category]"));
            return true;
        }

        String targetName = args[0];
        String category = args.length >= 2 ? args[1] : "Cheating";

        OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
        String resolvedName = target.getName() != null ? target.getName() : targetName;

        manager.issueLadderPunishment(
                resolvedName,
                target.getUniqueId(),
                manager.getAnticheatIssuer(),
                Punishment.Type.BAN,
                category
        );
        return true;
    }
}
