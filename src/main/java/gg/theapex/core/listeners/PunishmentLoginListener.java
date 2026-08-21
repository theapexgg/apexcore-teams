package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Blocks blacklisted players and known blacklisted IPs at login.
 * Bans (jail) are handled separately and allow rejoin to mine.
 * When NetworkCore is present, Apex /punish is still the staff UX.
 * Velocity owns deny-at-proxy for blacklists when proxy-owns-blacklist is true.
 */
public class PunishmentLoginListener implements Listener {

    private final ApexCore plugin;

    public PunishmentLoginListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        if (proxyOwnsBlacklist()) {
            return;
        }

        Punishment bl = plugin.getPunishmentManager()
                .getActivePunishment(e.getUniqueId(), Punishment.Type.BLACKLIST);
        if (bl != null) {
            e.disallow(
                    AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                    plugin.getPunishmentManager().getBlacklistDenyMessage(bl)
            );
            return;
        }

        if (e.getAddress() != null) {
            String ip = e.getAddress().getHostAddress();
            if (plugin.getPunishmentManager().isIpBlacklisted(ip)) {
                Punishment ipBl = plugin.getPunishmentManager().getBlacklistForIp(ip);
                e.disallow(
                        AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                        plugin.getPunishmentManager().getBlacklistDenyMessage(ipBl)
                );
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        if (proxyOwnsBlacklist()) {
            return;
        }
        Player p = e.getPlayer();
        if (!plugin.getPunishmentManager().isBlacklisted(p.getUniqueId())) return;

        Punishment bl = plugin.getPunishmentManager()
                .getActivePunishment(p.getUniqueId(), Punishment.Type.BLACKLIST);
        p.kickPlayer(plugin.getPunishmentManager().getBlacklistDenyMessage(bl));
    }

    private boolean proxyOwnsBlacklist() {
        return plugin.getConfig().getBoolean("punishments.networkcore.enabled", true)
                && plugin.getConfig().getBoolean("punishments.networkcore.proxy-owns-blacklist", true)
                && Bukkit.getPluginManager().isPluginEnabled("NetworkCore");
    }
}
