package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class BackCommand implements CommandExecutor {

    private final ApexCore plugin;

    public BackCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (!p.hasPermission("apex.admin")) {
            p.sendMessage(ChatUtil.color("&8[&eBACK&8] &cYou don't have permission to use /back."));
            return true;
        }

        if (plugin.getCombatManager().isTagged(p)) {
            p.sendMessage(ChatUtil.color("&8[&eBACK&8] &cYou cannot use &f/back &cduring combat."));
            return true;
        }

        if (plugin.getStaffManager().isFrozen(p)) {
            p.sendMessage(ChatUtil.color("&8[&eBACK&8] &cYou are frozen and cannot teleport."));
            return true;
        }

        if (plugin.getJailManager().isJailed(p)) {
            p.sendMessage(ChatUtil.color("&8[&eBACK&8] &cYou cannot use &f/back &cwhile jailed."));
            return true;
        }

        // Block /back while inside any PvP activity — otherwise a player could
        // warp out of an ongoing fight, duel, or tournament via a stale save.
        if (plugin.getDuelManager() != null
                && (plugin.getDuelManager().isInDuel(p) || plugin.getDuelManager().isSpectating(p))) {
            p.sendMessage(ChatUtil.color("&8[&eBACK&8] &cYou cannot use &f/back &cduring a duel."));
            return true;
        }
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(p)) {
            p.sendMessage(ChatUtil.color("&8[&eBACK&8] &cYou cannot use &f/back &cduring a tournament match."));
            return true;
        }
        if (plugin.getEventManager() != null
                && plugin.getEventManager().getPlayers().contains(p.getUniqueId())) {
            p.sendMessage(ChatUtil.color("&8[&eBACK&8] &cYou cannot use &f/back &cduring an event."));
            return true;
        }

        Location last = plugin.getBackManager().getLastLocation(p.getUniqueId());
        if (last == null) {
            p.sendMessage(ChatUtil.color("&8[&eBACK&8] &7No previous location saved."));
            return true;
        }

        // Save current location so players can chain /back both ways
        plugin.getBackManager().setLastLocation(p.getUniqueId(), p.getLocation());

        p.teleport(last);
        p.playSound(p.getLocation(), Sound.ENDERMAN_TELEPORT, 0.7f, 1.3f);
        p.sendMessage(ChatUtil.color("&8[&eBACK&8] &7Teleported to your previous location."));
        return true;
    }
}
