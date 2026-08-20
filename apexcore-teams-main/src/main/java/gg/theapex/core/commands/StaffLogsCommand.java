package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.stafflogs.StaffLogType;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class StaffLogsCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public StaffLogsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        Player viewer = (Player) sender;
        if (!viewer.hasPermission("apex.staff")) {
            viewer.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length == 0) {
            plugin.getStaffLogHubGUI().open(viewer);
            return true;
        }

        String first = args[0].toLowerCase(Locale.ENGLISH);

        if (first.equals("help")) {
            sendHelp(viewer, label);
            return true;
        }

        if (first.equals("recent")) {
            int page = parsePage(args, 1);
            plugin.getStaffLogBrowseGUI().openGlobal(viewer, page);
            return true;
        }

        StaffLogType type = StaffLogType.fromAlias(first);
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        boolean looksLikePlayer = target.hasPlayedBefore() || target.isOnline();

        if (args.length == 1) {
            if (type != null && !looksLikePlayer) {
                plugin.getStaffLogBrowseGUI().openForType(viewer, type, 1);
                return true;
            }
            if (looksLikePlayer || type == null) {
                plugin.getStaffLogBrowseGUI().openForPlayer(viewer, target, null, 1);
                return true;
            }
        }

        if (args.length >= 2) {
            StaffLogType secondType = StaffLogType.fromAlias(args[1]);
            int page = parsePage(args, 2);

            if (looksLikePlayer && secondType != null) {
                plugin.getStaffLogBrowseGUI().openForPlayer(viewer, target, secondType, page);
                return true;
            }

            if (type != null) {
                plugin.getStaffLogBrowseGUI().openForType(viewer, type, page);
                return true;
            }

            plugin.getStaffLogBrowseGUI().openForPlayer(viewer, target, null, page);
            return true;
        }

        plugin.getStaffLogHubGUI().open(viewer);
        return true;
    }

    private int parsePage(String[] args, int index) {
        if (args.length <= index) return 1;
        try {
            int page = Integer.parseInt(args[index]);
            return Math.max(1, page);
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    private void sendHelp(Player viewer, String label) {
        viewer.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        viewer.sendMessage(ChatUtil.color("&6&lAPEX STAFF &8» &fAudit Logs"));
        viewer.sendMessage(ChatUtil.color(" &f/" + label + " &8- &7Open audit hub"));
        viewer.sendMessage(ChatUtil.color(" &f/" + label + " recent [page] &8- &7Global recent logs"));
        viewer.sendMessage(ChatUtil.color(" &f/" + label + " <player> [type] [page] &8- &7Player history"));
        viewer.sendMessage(ChatUtil.color(" &f/" + label + " <type> [page] &8- &7Filter by category"));
        viewer.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!sender.hasPermission("apex.staff")) return null;

        if (args.length == 1) {
            List<String> out = new ArrayList<String>();
            out.add("recent");
            out.add("help");
            for (StaffLogType type : StaffLogType.values()) {
                out.add(type.name().toLowerCase(Locale.ENGLISH));
            }
            for (Player online : Bukkit.getOnlinePlayers()) {
                out.add(online.getName());
            }
            return filter(out, args[0]);
        }

        if (args.length == 2) {
            List<String> out = new ArrayList<String>();
            for (StaffLogType type : StaffLogType.values()) {
                out.add(type.name().toLowerCase(Locale.ENGLISH));
            }
            out.add("1");
            out.add("2");
            return filter(out, args[1]);
        }

        if (args.length == 3) {
            return filter(Arrays.asList("1", "2", "3"), args[2]);
        }

        return null;
    }

    private List<String> filter(List<String> options, String prefix) {
        if (prefix == null || prefix.isEmpty()) return options;
        String lower = prefix.toLowerCase(Locale.ENGLISH);
        List<String> out = new ArrayList<String>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ENGLISH).startsWith(lower)) {
                out.add(option);
            }
        }
        return out;
    }
}
