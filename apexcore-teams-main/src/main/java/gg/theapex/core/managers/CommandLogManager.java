package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class CommandLogManager implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, LinkedList<CommandLogEntry>> commandHistory = new ConcurrentHashMap<>();
    private static final int MAX_HISTORY = 120;
    private static final Set<String> SENSITIVE_COMMANDS = new HashSet<>(Arrays.asList(
            "login", "l",
            "register", "reg",
            "changepassword", "changepass", "passwd", "password",
            "auth", "premium",
            "pin", "2fa", "totp"
    ));

    public CommandLogManager(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        String rawCommand = e.getMessage();

        if (rawCommand == null || rawCommand.isEmpty()) return;
        String lower = rawCommand.toLowerCase();
        if (lower.startsWith("/apexlog") || lower.startsWith("/stafflogs") || lower.startsWith("/logs")) return;

        LinkedList<CommandLogEntry> history = commandHistory.computeIfAbsent(p.getUniqueId(), k -> new LinkedList<>());
        String sanitized = sanitize(rawCommand);
        long now = System.currentTimeMillis();
        boolean cancelled = e.isCancelled();

        history.addFirst(new CommandLogEntry(now, sanitized, cancelled));

        if (history.size() > MAX_HISTORY) {
            history.removeLast();
        }

        if (plugin.getStaffLogManager() != null) {
            plugin.getStaffLogManager().appendCommand(p.getUniqueId(), p.getName(), sanitized, cancelled);
        }
    }

    /**
     * Appends a synthetic (server-generated) log entry for economy events
     * like star-merchant sells and fish sells, so staff can see them in /apexlog.
     * The entry uses a distinctive pseudo-command format: /[economy] &lt;action&gt;
     */
    public void appendSynthetic(Player p, String action) {
        LinkedList<CommandLogEntry> history = commandHistory.computeIfAbsent(p.getUniqueId(), k -> new LinkedList<>());
        String command = "/[economy] " + action;
        history.addFirst(new CommandLogEntry(System.currentTimeMillis(), command, false));
        if (history.size() > MAX_HISTORY) history.removeLast();
        if (plugin.getStaffLogManager() != null) {
            plugin.getStaffLogManager().appendCommand(p.getUniqueId(), p.getName(), command, false);
        }
    }

    public List<CommandLogEntry> getHistory(UUID uuid) {
        LinkedList<CommandLogEntry> history = commandHistory.get(uuid);
        if (history == null || history.isEmpty()) return Collections.emptyList();
        return new ArrayList<>(history);
    }

    public String formatAbsoluteTime(long epochMs) {
        return new SimpleDateFormat("HH:mm:ss").format(new Date(epochMs));
    }

    private String sanitize(String rawCommand) {
        String command = rawCommand.startsWith("/") ? rawCommand.substring(1) : rawCommand;
        if (command.isEmpty()) return rawCommand;

        String[] split = command.split("\\s+");
        if (split.length == 0) return rawCommand;
        String label = split[0].toLowerCase(Locale.ROOT);
        if (!SENSITIVE_COMMANDS.contains(label)) return rawCommand;

        return "/" + split[0] + " ********";
    }

    public static final class CommandLogEntry {
        private final long timestamp;
        private final String command;
        private final boolean cancelled;

        public CommandLogEntry(long timestamp, String command, boolean cancelled) {
            this.timestamp = timestamp;
            this.command = command;
            this.cancelled = cancelled;
        }

        public long getTimestamp() { return timestamp; }
        public String getCommand() { return command; }
        public boolean isCancelled() { return cancelled; }
    }
}