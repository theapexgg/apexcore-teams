package gg.theapex.core.listeners;

import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Server-wide restrictions during the mandatory LMS season finale (countdown + live warzone).
 * Unlike lobby minigames, LMS blocks economy/escape commands for everyone online.
 */
public class LmsListener implements Listener {

    private static final String BLOCK_MSG = "&6&lLMS &8» &cThat command is disabled during the Season Finale.";

    private static final Set<String> ALLOWED_COMMANDS = new HashSet<>(Arrays.asList(
            "msg", "tell", "w", "m", "r", "reply",
            "report", "help", "rules", "stats", "playtime",
            "afk", "discord", "store", "namemc", "vote"
    ));

    private static final Set<String> BLOCKED_EVENT_SUBCOMMANDS = new HashSet<>(Arrays.asList(
            "join", "leave", "spectate", "pick"
    ));

    private final EventManager manager;

    public LmsListener(EventManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!manager.isServerLmsEvent()) return;
        Player p = e.getPlayer();
        if (p.hasPermission("apex.admin")) return;

        String root = parseRootCommand(e.getMessage());
        if (root == null) return;

        if (root.equals("clan") || root.equals("team") || root.equals("c") || root.equals("f")) {
            if (isClanLmsExempt(e.getMessage())) return;
            e.setCancelled(true);
            p.sendMessage(ChatUtil.color(BLOCK_MSG));
            return;
        }

        if (root.equals("event")) {
            String sub = parseEventSubcommand(e.getMessage());
            if (sub != null && BLOCKED_EVENT_SUBCOMMANDS.contains(sub)) {
                e.setCancelled(true);
                p.sendMessage(ChatUtil.color("&6&lLMS &8» &cThat mini game command is disabled during the Season Finale."));
            }
            return;
        }

        if (ALLOWED_COMMANDS.contains(root)) return;

        e.setCancelled(true);
        p.sendMessage(ChatUtil.color(BLOCK_MSG));
    }

    private static String parseRootCommand(String raw) {
        if (raw == null || raw.length() < 2 || raw.charAt(0) != '/') return null;
        String root = raw.substring(1).trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        if (root.contains(":")) root = root.substring(root.indexOf(':') + 1);
        return root;
    }

    private static String parseEventSubcommand(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.length() < 2 || trimmed.charAt(0) != '/') return null;
        String[] parts = trimmed.substring(1).split("\\s+");
        return parts.length < 2 ? null : parts[1].toLowerCase(Locale.ROOT);
    }

    /** Clan chat / friendly-fire toggles stay available mid-finale. */
    private static boolean isClanLmsExempt(String message) {
        String[] parts = message.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (parts.length < 2) return false;
        String root = parts[0];
        if (!root.equals("/clan") && !root.equals("/team")
                && !root.equals("/c") && !root.equals("/f")) return false;
        String sub = parts[1];
        return sub.equals("ff") || sub.equals("friendlyfire")
                || sub.equals("chat") || sub.equals("c");
    }
}
