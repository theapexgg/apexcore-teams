package gg.theapex.core.listeners;

import gg.theapex.core.utils.ChatUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

public class BanAliasListener implements Listener {

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String msg = event.getMessage();
        if (msg == null || msg.length() < 2) return;
        if (!msg.toLowerCase().startsWith("/ban")) return;
        if (msg.toLowerCase().startsWith("/apexcore:ban")) return;

        Player player = event.getPlayer();
        if (!player.hasPermission("apex.punish.use") && !player.hasPermission("apex.staff")) return;

        event.setCancelled(true);
        String args = msg.length() > 4 ? msg.substring(4).trim() : "";
        player.performCommand(args.isEmpty() ? "apexcore:ban" : "apexcore:ban " + args);
        player.sendMessage(ChatUtil.color("&8[&6APEX&8] &7Routed &f/ban &7to the jail-based punishment system."));
    }
}
