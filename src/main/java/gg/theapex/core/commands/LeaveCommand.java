package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.DuelArena;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * One-word exit for minigame / duel / tournament spectators (and minigame players).
 */
public class LeaveCommand implements CommandExecutor {

    private final ApexCore plugin;

    public LeaveCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        EventManager em = plugin.getEventManager();
        if (em != null && (em.isSpectating(p) || em.isPlayerInEvent(p))) {
            if (em.leaveSpectatorOrEvent(p)) return true;
            if (em.isPlayerInEvent(p) || em.isSpectating(p)) return true;
        }

        TournamentManager tm = plugin.getTournamentManager();
        if (tm != null) {
            if (tm.isMatchSpectator(p)) {
                tm.leaveTournament(p);
                return true;
            }
            if (tm.isSpectator(p)) {
                tm.removeSpectator(p);
                return true;
            }
            if (tm.isInTournament(p)) {
                tm.leaveTournament(p);
                return true;
            }
        }

        DuelManager dm = plugin.getDuelManager();
        if (dm != null && dm.isSpectating(p)) {
            DuelArena arena = dm.getArenaForSpectator(p);
            if (arena != null) {
                dm.releasePlayerFromDuel(p, arena, null);
                p.sendMessage(ChatUtil.color("&6&lSPECTATE &8» &7Stopped watching."));
            }
            return true;
        }

        if (plugin.getSeriesManager() != null
                && plugin.getSeriesManager().isOutsideSpec(p.getUniqueId())) {
            plugin.getSeriesManager().unspec(p);
            return true;
        }

        p.sendMessage(ChatUtil.color("&c&l! &7You're not spectating a minigame."));
        return true;
    }
}
