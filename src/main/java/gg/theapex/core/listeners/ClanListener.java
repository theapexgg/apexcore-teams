package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Handles:
 *  - Victim clan death tracking (clan stats + point penalty)
 *  - Clan join announcement (MOTD / announcement shown to logging-in player)
 *  - Clan member join/leave broadcast to online members
 */
public class ClanListener implements Listener {

    private final ApexCore plugin;

    private static final String CLAN_PREFIX =
            ChatColor.GOLD + "" + ChatColor.BOLD + "CLAN " + ChatColor.DARK_GRAY + "» " + ChatColor.RESET;

    public ClanListener(ApexCore plugin) { this.plugin = plugin; }

    // ─── Kill / Death tracking ────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        Player killer = victim.getKiller();

        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(victim)) return;
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isActiveFightDeath(victim, killer)) return;
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(victim)) return;

        // Credit death to victim's clan
        Clan victimClan = plugin.getClanManager().getClanByPlayer(victim);
        if (victimClan != null) {
            victimClan.addDeath();
            // Deduct points (skip if killer is a team mate) — logged in KillListener for PvP kills
            if (killer == null || plugin.getClanManager().getClanByPlayer(killer) != victimClan) {
                double deathPts = plugin.getConfig().getDouble("clan-points.pvp-death", -3.0);
                if (deathPts > 0) deathPts = -deathPts;
                if (deathPts != 0) {
                    plugin.getClanManager().modifyCompetitivePoints(victimClan, deathPts, false,
                            "pvp-death", victim.getName(), "clan death penalty");
                }
            }
            plugin.getClanManager().saveClan(victimClan);
        }

        // Killer clan kill credit is handled in KillListener.handleImmediateRewards (with farm guard).
    }

    // ─── Join: show MOTD + notify members ────────────────────────────────

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) return;

        // Show MOTD to the joining player
        p.sendMessage("");
        p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "  ✦ " + clan.getName().toUpperCase()
                + ChatColor.GOLD + " ✦");
        if (!clan.getAnnouncement().isEmpty()) {
            p.sendMessage(ChatColor.YELLOW + "  » " + ChatColor.WHITE + clan.getAnnouncement());
        }
        p.sendMessage(ChatColor.GRAY + "  Members online: " + ChatColor.WHITE
                + clan.getOnlineMembers().size() + "/" + clan.getMaxMembers());
        if (clan.getStrikes() > 0) {
            p.sendMessage(ChatColor.RED + "  ⚠ Your team has " + clan.getStrikes() + "/3 strikes!");
        }
        p.sendMessage("");

        // Notify other online members
        for (Player member : clan.getOnlineMembers()) {
            if (member.equals(p)) continue;
            member.sendMessage(CLAN_PREFIX + ChatColor.GREEN + p.getName()
                    + ChatColor.GRAY + " has come online.");
        }
    }

    // ─── Quit: notify members ─────────────────────────────────────────────

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        Clan clan = plugin.getClanManager().getClanByPlayer(p);

        // Clean up pending invites via the manager
        plugin.getClanManager().clearInvites(p.getUniqueId());

        if (clan == null) return;

        for (Player member : clan.getOnlineMembers()) {
            if (member.equals(p)) continue;
            member.sendMessage(CLAN_PREFIX + ChatColor.RED + p.getName()
                    + ChatColor.GRAY + " has gone offline.");
        }
    }
}
