package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

public class PunishmentListener implements Listener {

    private final ApexCore plugin;

    public PunishmentListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();

        // Jail chat block (JailListener also handles this, but this is the authoritative block)
        if (plugin.getJailManager().isJailed(p)) {
            if (!plugin.getJailManager().getGlobalFlag("chatting")) {
                e.setCancelled(true);
                p.sendMessage(ChatUtil.color("&cYou cannot chat while jailed."));
                return;
            }
        }

        // Mute check — ChatListener handles delivery; this catches vanilla/async paths
        if (plugin.getPunishmentManager().isMuted(p)) {
            e.setCancelled(true);
            plugin.getPunishmentManager().tryBlockMutedChat(p);
        }
    }
}
