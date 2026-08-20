package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.RollbackGUI;
import gg.theapex.core.managers.RollbackManager;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class RollbackCommand implements CommandExecutor, TabCompleter {

    private static final List<String> PLAYER_HOUR_SUGGESTIONS = Arrays.asList(
            "1h", "2h", "3h", "4h", "5h", "6h", "12h");
    private static final List<String> SERVER_HOUR_SUGGESTIONS = Arrays.asList(
            "1h", "2h", "3h", "4h", "6h", "8h", "12h", "18h", "24h");

    private final ApexCore plugin;
    private final RollbackGUI gui;
    private final SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    public RollbackCommand(ApexCore plugin, RollbackGUI gui) {
        this.plugin = plugin;
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!hasBasePermission(sender)) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        if (args.length == 0) {
            if (sender instanceof Player) {
                gui.openSettings((Player) sender);
            } else {
                sendHelp(sender, label);
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ENGLISH);

        if (sub.equals("help")) {
            sendHelp(sender, label);
            return true;
        }

        if (sub.equals("snapshot")) {
            if (!has(sender, "apex.rollback.snapshot")) return no(sender);
            if (args.length < 2) {
                sender.sendMessage(ChatColor.RED + "Usage: /" + label + " snapshot <player|all>");
                return true;
            }
            if (args[1].equalsIgnoreCase("all")) {
                plugin.getRollbackManager().createServerSnapshot("MANUAL", sender.getName()).thenAccept(count ->
                        Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(ChatColor.GREEN + "Created server snapshot for " + count + " profiles.")));
                return true;
            }
            OfflinePlayer target = resolve(args[1]);
            if (target == null) return notFound(sender);
            plugin.getRollbackManager().createPlayerSnapshot(target, "MANUAL", sender.getName()).thenAccept(id ->
                    Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(ChatColor.GREEN + "Created snapshot #" + id + " for " + targetName(target) + ".")));
            return true;
        }

        if (sub.equals("restore")) {
            if (!has(sender, "apex.rollback.restore")) return no(sender);
            if (args.length < 3) {
                sender.sendMessage(ChatColor.RED + "Usage: /" + label + " restore <player> <backupId>");
                return true;
            }
            OfflinePlayer target = resolve(args[1]);
            if (target == null) return notFound(sender);
            plugin.getRollbackManager().restoreBackupAdvanced(sender, target, args[2], true, true, true, true);
            return true;
        }

        if (sub.equals("restoretime") || sub.equals("player")) {
            if (!has(sender, "apex.rollback.player")) return no(sender);
            if (args.length < 3) {
                sender.sendMessage(ChatColor.RED + "Usage: /" + label + " restoretime <player> <1h-12h>");
                return true;
            }
            OfflinePlayer target = resolve(args[1]);
            if (target == null) return notFound(sender);
            int hours = parseHours(args[2]);
            if (hours < 1 || hours > 12) {
                sender.sendMessage(ChatColor.RED + "Hours must be between 1h and 12h.");
                return true;
            }
            sender.sendMessage(ChatColor.YELLOW + "Searching snapshot for " + targetName(target) + " from " + hours + "h ago...");
            plugin.getRollbackManager().restorePlayerToHours(sender, target, hours).thenAccept(snap -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (snap == null) {
                    sender.sendMessage(ChatColor.RED + "No snapshot found for " + targetName(target) + " at/before " + hours + "h ago.");
                } else {
                    sender.sendMessage(ChatColor.GREEN + "Rolled back " + targetName(target) + " to " + hours + "h ago using snapshot #" + snap.getString("_id") + ".");
                }
            }));
            return true;
        }

        if (sub.equals("server")) {
            if (!has(sender, "apex.rollback.server")) return no(sender);
            if (args.length < 3 || !args[2].equalsIgnoreCase("confirm")) {
                sender.sendMessage(ChatColor.RED + "Usage: /" + label + " server <1h-24h> confirm");
                sender.sendMessage(ChatColor.GRAY + "This restores ApexCore player profiles, inventories, ender chests, balances and ranks from snapshots. It does not rewrite world region files.");
                return true;
            }
            int hours = parseHours(args[1]);
            if (hours < 1 || hours > RollbackManager.MAX_SERVER_ROLLBACK_HOURS) {
                sender.sendMessage(ChatColor.RED + "Hours must be between 1h and 24h.");
                return true;
            }
            sender.sendMessage(ChatColor.YELLOW + "Starting confirmed server data rollback to " + hours + "h ago. Current state is snapshotted first.");
            plugin.getRollbackManager().rollbackServerToHours(sender, hours).thenAccept(count -> Bukkit.getScheduler().runTask(plugin, () ->
                    sender.sendMessage(ChatColor.GREEN + "Server data rollback complete. Restored " + count + " player profiles.")));
            return true;
        }

        if (sub.equals("logs")) {
            if (!has(sender, "apex.rollback.logs")) return no(sender);
            plugin.getRollbackManager().getRecentLogs(10).thenAccept(logs -> Bukkit.getScheduler().runTask(plugin, () -> {
                sender.sendMessage(ChatColor.DARK_RED + "Rollback Logs:");
                if (logs.isEmpty()) {
                    sender.sendMessage(ChatColor.GRAY + "No rollback logs found.");
                    return;
                }
                for (Document d : logs) {
                    long time = d.get("timestamp") instanceof Number ? ((Number) d.get("timestamp")).longValue() : 0L;
                    sender.sendMessage(ChatColor.GRAY + sdf.format(new Date(time)) + " " + ChatColor.RED + d.getString("staff") + ChatColor.GRAY + " - " + d.getString("action"));
                }
            }));
            return true;
        }

        // Legacy behavior: /rollback <player> opens the existing backup GUI.
        if (!(sender instanceof Player)) {
            sendHelp(sender, label);
            return true;
        }
        OfflinePlayer target = resolve(args[0]);
        if (target == null) return notFound(sender);
        gui.openPlayerBackups((Player) sender, target, 1);
        return true;
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage(ChatColor.DARK_RED + "Rollback Commands:");
        sender.sendMessage(ChatColor.RED + "/" + label + " <player>" + ChatColor.GRAY + " - Open player backups GUI");
        sender.sendMessage(ChatColor.RED + "/" + label + " snapshot <player|all>" + ChatColor.GRAY + " - Create manual snapshot");
        sender.sendMessage(ChatColor.RED + "/" + label + " restore <player> <backupId>" + ChatColor.GRAY + " - Restore exact snapshot");
        sender.sendMessage(ChatColor.RED + "/" + label + " restoretime <player> <1h-12h>" + ChatColor.GRAY + " - Single player rollback");
        sender.sendMessage(ChatColor.RED + "/" + label + " server <1h-24h> confirm" + ChatColor.GRAY + " - Server data rollback");
        sender.sendMessage(ChatColor.RED + "/" + label + " logs" + ChatColor.GRAY + " - Show latest rollback logs");
    }

    private boolean hasBasePermission(CommandSender sender) {
        return has(sender, "apex.admin.rollback") || has(sender, "apex.rollback.admin") || has(sender, "apex.staff");
    }

    private boolean has(CommandSender sender, String permission) {
        return sender.hasPermission(permission) || sender.hasPermission("apex.rollback.admin") || sender.hasPermission("apex.admin.rollback") || sender.isOp();
    }

    private boolean no(CommandSender sender) {
        sender.sendMessage(ChatColor.RED + "No permission.");
        return true;
    }

    private boolean notFound(CommandSender sender) {
        sender.sendMessage(ChatColor.RED + "Player not found or never joined.");
        return true;
    }

    private OfflinePlayer resolve(String raw) {
        Player online = Bukkit.getPlayerExact(raw);
        if (online != null) return online;
        UUID uuid = plugin.getPlayerDataManager().resolveStoredUuidByName(raw);
        if (uuid != null) return Bukkit.getOfflinePlayer(uuid);
        OfflinePlayer fallback = Bukkit.getOfflinePlayer(raw);
        if (fallback != null && (fallback.hasPlayedBefore() || fallback.isOnline())) return fallback;
        return null;
    }

    private String targetName(OfflinePlayer target) {
        String name = target.getName();
        return name == null || name.trim().isEmpty() ? target.getUniqueId().toString() : name;
    }

    private int parseHours(String input) {
        if (input == null) return -1;
        String s = input.toLowerCase(Locale.ENGLISH).replace("hours", "").replace("hour", "").replace("h", "").trim();
        try { return Integer.parseInt(s); } catch (NumberFormatException ignored) { return -1; }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!hasBasePermission(sender)) return new ArrayList<>();
        if (args.length == 1) {
            return filter(Arrays.asList("help", "snapshot", "restore", "restoretime", "server", "logs"), args[0]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("snapshot") || args[0].equalsIgnoreCase("restore") || args[0].equalsIgnoreCase("restoretime"))) {
            List<String> out = new ArrayList<>();
            if (args[0].equalsIgnoreCase("snapshot")) out.add("all");
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
            return filter(out, args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("server")) {
            return filter(SERVER_HOUR_SUGGESTIONS, args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("server")) {
            return filter(Arrays.asList("confirm"), args[2]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("restoretime")) {
            return filter(PLAYER_HOUR_SUGGESTIONS, args[2]);
        }
        return new ArrayList<>();
    }

    private List<String> filter(List<String> values, String token) {
        List<String> out = new ArrayList<>();
        String lower = token == null ? "" : token.toLowerCase(Locale.ENGLISH);
        for (String value : values) {
            if (value.toLowerCase(Locale.ENGLISH).startsWith(lower)) out.add(value);
        }
        return out;
    }
}
