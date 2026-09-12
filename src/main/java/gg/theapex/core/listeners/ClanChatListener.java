package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.commands.ClanChatCommand;
import gg.theapex.core.data.Clan;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.projectiles.ProjectileSource;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Intercepts public chat for players who have /cc toggled ON
 * and routes it to team chat instead. Also enforces clan friendly-fire rules.
 */
public class ClanChatListener implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, Long> ffMessageCooldown = new ConcurrentHashMap<>();

    public ClanChatListener(ApexCore plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();

        // Resolve attacker (direct hit or projectile)
        Player attacker = null;
        if (e.getDamager() instanceof Player) {
            attacker = (Player) e.getDamager();
        } else if (e.getDamager() instanceof Projectile) {
            ProjectileSource src = ((Projectile) e.getDamager()).getShooter();
            if (src instanceof Player) attacker = (Player) src;
        }
        if (attacker == null || attacker.equals(victim)) return;

        // Check same clan
        if (plugin.getClanManager() == null) return;
        Clan attackerClan = plugin.getClanManager().getClanByPlayer(attacker);
        if (attackerClan == null) return;
        Clan victimClan   = plugin.getClanManager().getClanByPlayer(victim);
        if (victimClan == null || !attackerClan.getId().equals(victimClan.getId())) return;

        // If clan events/minigames are active, let the event world handle it
        if (plugin.getEventManager() != null && plugin.getEventManager().isEventRunning()
                && (plugin.getEventManager().getPlayers().contains(attacker.getUniqueId())
                    || plugin.getEventManager().getPlayers().contains(victim.getUniqueId()))) return;
        if (plugin.getWagerManager() != null
                && (plugin.getWagerManager().isInWager(attacker) || plugin.getWagerManager().isInWager(victim))) {
            return;
        }
        if (plugin.getSeriesManager() != null
                && (plugin.getSeriesManager().isInSeries(attacker) || plugin.getSeriesManager().isInSeries(victim))) {
            return;
        }
        if (plugin.getClanWarManager() != null && plugin.getClanWarManager().getFights() != null
                && (plugin.getClanWarManager().getFights().isInFight(attacker)
                || plugin.getClanWarManager().getFights().isInFight(victim))) {
            return;
        }

        if (!attackerClan.isFriendlyFire()) {
            e.setCancelled(true);
            long now = System.currentTimeMillis();
            if (now - ffMessageCooldown.getOrDefault(attacker.getUniqueId(), 0L) > 3000L) {
                ffMessageCooldown.put(attacker.getUniqueId(), now);
                attacker.sendMessage(ChatUtil.color("&6[Team] &cFriendly fire is disabled. Use &f/team ff &cto enable it."));
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent e) {
        if (plugin.getPunishmentManager().isMuted(e.getPlayer())) {
            e.setCancelled(true);
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () ->
                    plugin.getPunishmentManager().tryBlockMutedChat(e.getPlayer()));
            return;
        }

        Clan clan = plugin.getClanManager().getClanByPlayer(e.getPlayer());
        if (clan == null) return;
        if (!clan.isChatToggled(e.getPlayer().getUniqueId())) return;

        e.setCancelled(true);
        // Must run on main thread to use Bukkit API (broadcast uses sendMessage)
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () ->
                ClanChatCommand.sendClanChat(e.getPlayer(), clan, e.getMessage()));
    }
}
