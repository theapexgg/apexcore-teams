package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /cooldown — shows the player's active item/combat cooldowns
 * (god apple, enderpearl, combat tag).
 */
public class CooldownCommand implements CommandExecutor {

    private final ApexCore plugin;

    public CooldownCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cOnly players can use this command."));
            return true;
        }
        Player p = (Player) sender;

        double godApple = plugin.getCooldownManager() != null
                ? plugin.getCooldownManager().getGodAppleCooldown(p) : 0;
        double pearl = plugin.getCooldownManager() != null
                ? plugin.getCooldownManager().getPearlCooldown(p) : 0;
        long combatMs = plugin.getCombatManager() != null
                ? plugin.getCombatManager().getTagRemainingMillis(p) : 0;

        boolean any = godApple > 0 || pearl > 0 || combatMs > 0;
        p.sendMessage(ChatUtil.color("&6&lCOOLDOWNS"));
        if (!any) {
            p.sendMessage(ChatUtil.color(" &8- &aNo active cooldowns."));
            return true;
        }
        if (godApple > 0) {
            p.sendMessage(ChatUtil.color(" &8- &7God Apple: &c" + format(godApple)));
        }
        if (pearl > 0) {
            p.sendMessage(ChatUtil.color(" &8- &7Enderpearl: &e" + format(pearl)));
        }
        if (combatMs > 0) {
            p.sendMessage(ChatUtil.color(" &8- &7Combat tag: &c" + format(combatMs / 1000.0)));
        }
        return true;
    }

    private static String format(double seconds) {
        int total = (int) Math.ceil(seconds);
        if (total >= 60) {
            int rem = total % 60;
            return (total / 60) + "m" + (rem > 0 ? " " + rem + "s" : "");
        }
        return total + "s";
    }
}
