package gg.theapex.core.listeners;

import gg.theapex.core.utils.ChatUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.Locale;

public class CommandBypassBlockListener implements Listener {

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage();
        if (raw == null || raw.isEmpty()) return;

        String cmd = raw.trim().toLowerCase(Locale.ROOT);
        if (!cmd.startsWith("/")) return;

        Player player = event.getPlayer();

        // Vanilla /me (and namespaced forms) — no LP group, including * / staff.
        if (isMeCommand(cmd)) {
            event.setCancelled(true);
            player.sendMessage(ChatUtil.color("&c&lERROR &8» &7That command is disabled."));
            return;
        }

        if (player.hasPermission("apex.commandbypass.bypass")) return;

        if (isBlockedProbeCommand(cmd)) {
            event.setCancelled(true);
            player.sendMessage(ChatUtil.color("&c&lERROR &8» &7That command is disabled."));
        }
    }

    /** `/me`, `/minecraft:me`, `/bukkit:me`, `/essentials:me`. */
    private static boolean isMeCommand(String cmd) {
        return "me".equals(commandName(cmd));
    }

    private static String commandName(String cmd) {
        String s = cmd.startsWith("/") ? cmd.substring(1) : cmd;
        int space = s.indexOf(' ');
        if (space >= 0) s = s.substring(0, space);
        int colon = s.lastIndexOf(':');
        if (colon >= 0) s = s.substring(colon + 1);
        return s;
    }

    /** Block server/plugin probe commands only — not /playtime (starts with "pl"). */
    private static boolean isBlockedProbeCommand(String cmd) {
        if (cmd.startsWith("/?")) return true;
        if (cmd.startsWith("/bukkit:")) return true;
        if (cmd.startsWith("/minecraft:")) return true;
        return cmd.equals("/plugins") || cmd.startsWith("/plugins ")
                || cmd.equals("/pl") || cmd.startsWith("/pl ");
    }
}
