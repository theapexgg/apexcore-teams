package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.listeners.CombatEnchantListener;
import gg.theapex.core.listeners.DeathDropDebugListener;
import gg.theapex.core.listeners.PearlSafetyListener;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class CombatDebugCommand implements CommandExecutor {

    private final ApexCore plugin;

    public CombatDebugCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        Player player = (Player) sender;
        if (!player.hasPermission("apex.admin")) {
            player.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("death")) {
            boolean enabled = DeathDropDebugListener.toggleDebug(player.getUniqueId());
            if (enabled) {
                player.sendMessage(ChatUtil.color("&aDeath drop debug &2ON&a — nearby deaths log inv/drops/ground counts."));
            } else {
                player.sendMessage(ChatUtil.color("&7Death drop debug &cOFF&7."));
            }
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("pearl")) {
            boolean enabled = PearlSafetyListener.toggleDebug(player.getUniqueId());
            if (enabled) {
                player.sendMessage(ChatUtil.color("&aPearl debug &2ON&a — pearl teleports log adjust/cancel reasons."));
            } else {
                player.sendMessage(ChatUtil.color("&7Pearl debug &cOFF&7."));
            }
            return true;
        }

        CombatEnchantListener listener = plugin.getCombatEnchantListener();
        if (listener == null) {
            player.sendMessage(ChatUtil.color("&cCombat listener not loaded."));
            return true;
        }

        boolean enabled = listener.toggleCombatDebug(player.getUniqueId());
        if (enabled) {
            player.sendMessage(ChatUtil.color("&aCombat debug &2ON&a — your next outgoing/incoming PvP hits will print breakdown."));
            player.sendMessage(ChatUtil.color("&7Use &f/combatdebug death &7or &f/combatdebug pearl &7for other diagnostics."));
        } else {
            player.sendMessage(ChatUtil.color("&7Combat debug &cOFF&7."));
        }
        return true;
    }
}
