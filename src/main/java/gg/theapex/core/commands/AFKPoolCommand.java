package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.AFKPoolRewardAdminGUI;
import gg.theapex.core.gui.AFKPoolRewardsGUI;
import gg.theapex.core.managers.AFKPoolManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AFKPoolCommand implements CommandExecutor, TabCompleter {

    private static final String PERMISSION = "apex.afkpool.admin";
    private static final String PREFIX = "&b&lAFK POOL &8» &r";
    private static final long MAX_TIMER_SECONDS = 30L * 86400L;
    private static final Pattern DURATION_PART =
            Pattern.compile("(\\d+)([smhd])");

    private final AFKPoolManager manager;

    public AFKPoolCommand(ApexCore plugin) {
        this.manager = plugin.getAfkPoolManager();
    }

    @Override
    public boolean onCommand(
            CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player && (args.length == 0
                || args[0].equalsIgnoreCase("loot")
                || args[0].equalsIgnoreCase("rewards")
                || args[0].equalsIgnoreCase("reward"))) {
            AFKPoolRewardsGUI.open((Player) sender);
            return true;
        }
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(color("&cYou do not have permission to use this command."));
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            help(sender, label);
            return true;
        }

        if (args[0].equalsIgnoreCase("edit")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(color(PREFIX + "&cOnly players can open the editor."));
                return true;
            }
            AFKPoolRewardAdminGUI.open((Player) sender);
            return true;
        }

        if (args[0].equalsIgnoreCase("settimer")) {
            if (args.length < 2) {
                sender.sendMessage(color(PREFIX + "&cUsage: /" + label
                        + " settimer <time> &8(&f10s, 1m, 1h&8)"));
                return true;
            }

            StringBuilder input = new StringBuilder();
            for (int i = 1; i < args.length; i++) input.append(args[i]);

            int seconds = parseDurationSeconds(input.toString());
            if (seconds < 1) {
                sender.sendMessage(color(PREFIX
                        + "&cInvalid time. &7Use &f10s&7, &f1m&7, &f1h&7, "
                        + "&f1h30m &7or plain seconds. &8(Max: 30d)"));
                return true;
            }

            manager.setRewardSeconds(seconds);
            sender.sendMessage(color(PREFIX + "&aReward timer set to &f"
                    + formatDuration(seconds) + "&a."));
            sender.sendMessage(color(PREFIX
                    + "&7Active AFK Pool countdowns were restarted."));
            return true;
        }

        if (args[0].equalsIgnoreCase("claim")
                || args[0].equalsIgnoreCase("set")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(color(PREFIX
                        + "&cOnly players can claim a WorldEdit selection."));
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage(color(PREFIX + "&cUsage: /" + label
                        + " claim <name>"));
                return true;
            }
            manager.claimSelection((Player) sender, args[1]);
            return true;
        }

        if (args[0].equalsIgnoreCase("remove")
                || args[0].equalsIgnoreCase("delete")) {
            if (args.length < 2) {
                sender.sendMessage(color(PREFIX + "&cUsage: /" + label
                        + " remove <name>"));
                return true;
            }
            if (manager.removePool(args[1])) {
                sender.sendMessage(color(PREFIX + "&aRemoved pool &f"
                        + args[1].toLowerCase() + "&a."));
            } else {
                sender.sendMessage(color(PREFIX + "&cUnknown pool: &f" + args[1]));
            }
            return true;
        }

        if (args[0].equalsIgnoreCase("list")) {
            sender.sendMessage(color(PREFIX + "&7Claimed pools &8(&f"
                    + manager.getPoolNames().size() + "&8):"));
            if (manager.getPoolNames().isEmpty()) {
                sender.sendMessage(color(" &8- &7None"));
            } else {
                for (String name : manager.getPoolNames()) {
                    sender.sendMessage(color(" &8- &f" + name));
                }
            }
            return true;
        }

        if (args[0].equalsIgnoreCase("setspawn")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(color(PREFIX + "&cOnly players can set the AFK spawn."));
                return true;
            }
            Player p = (Player) sender;
            manager.setAfkSpawnLocation(p.getLocation());
            sender.sendMessage(color(PREFIX + "&aAFK spawn set to your current location."));
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            manager.reload();
            sender.sendMessage(color(PREFIX
                    + "&aReloaded regions, settings and rewards."));
            return true;
        }

        help(sender, label);
        return true;
    }

    private void help(CommandSender sender, String label) {
        sender.sendMessage(color("&8&m--------------------------------"));
        sender.sendMessage(color("&b&lAFK Pool Setup"));
        sender.sendMessage(color("&f/" + label
                + " loot &8- &7preview all player rewards"));
        sender.sendMessage(color("&f/" + label
                + " claim <name> &8- &7claim your WorldEdit selection"));
        sender.sendMessage(color("&f/" + label
                + " remove <name> &8- &7remove a pool"));
        sender.sendMessage(color("&f/" + label
                + " list &8- &7list claimed pools"));
        sender.sendMessage(color("&f/" + label
                + " edit &8- &7edit interval rewards"));
        sender.sendMessage(color("&f/" + label
                + " settimer <time> &8- &7set the reward interval &8(&f10s, 1m, 1h&8)"));
        sender.sendMessage(color("&f/" + label
                + " setspawn &8- &7set the AFK teleport location"));
        sender.sendMessage(color("&f/" + label
                + " reload &8- &7reload the AFK Pool system"));
        sender.sendMessage(color("&8&m--------------------------------"));
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<String>(
                    Arrays.asList("loot", "rewards"));
            if (sender.hasPermission(PERMISSION)) {
                options.addAll(Arrays.asList("help", "claim", "remove", "list",
                        "edit", "settimer", "setspawn", "reload"));
            }
            return filter(options, args[0]);
        }
        if (!sender.hasPermission(PERMISSION)) return Collections.emptyList();
        if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            return filter(new ArrayList<String>(manager.getPoolNames()), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("settimer")) {
            return filter(Arrays.asList("10s", "30s", "1m", "5m", "15m", "1h"), args[1]);
        }
        return Collections.emptyList();
    }

    private List<String> filter(List<String> options, String input) {
        String lower = input == null ? "" : input.toLowerCase();
        List<String> matches = new ArrayList<String>();
        for (String option : options) {
            if (option.toLowerCase().startsWith(lower)) matches.add(option);
        }
        return matches;
    }

    private int parseDurationSeconds(String raw) {
        String input = raw == null ? "" : raw.trim().toLowerCase(Locale.ENGLISH);
        if (input.isEmpty()) return -1;

        if (input.matches("\\d+")) {
            try {
                long seconds = Long.parseLong(input);
                return seconds >= 1L && seconds <= MAX_TIMER_SECONDS
                        ? (int) seconds : -1;
            } catch (NumberFormatException ignored) {
                return -1;
            }
        }

        Matcher matcher = DURATION_PART.matcher(input);
        long total = 0L;
        int end = 0;
        while (matcher.find()) {
            if (matcher.start() != end) return -1;

            long amount;
            try {
                amount = Long.parseLong(matcher.group(1));
            } catch (NumberFormatException ignored) {
                return -1;
            }

            char unit = Character.toLowerCase(matcher.group(2).charAt(0));
            long multiplier = unit == 'd' ? 86400L
                    : unit == 'h' ? 3600L
                    : unit == 'm' ? 60L : 1L;
            if (amount > MAX_TIMER_SECONDS / multiplier) return -1;

            total += amount * multiplier;
            if (total > MAX_TIMER_SECONDS) return -1;
            end = matcher.end();
        }

        return end == input.length() && total >= 1L ? (int) total : -1;
    }

    private String formatDuration(int totalSeconds) {
        int remaining = totalSeconds;
        int days = remaining / 86400;
        remaining %= 86400;
        int hours = remaining / 3600;
        remaining %= 3600;
        int minutes = remaining / 60;
        int seconds = remaining % 60;

        List<String> parts = new ArrayList<String>();
        if (days > 0) parts.add(days + "d");
        if (hours > 0) parts.add(hours + "h");
        if (minutes > 0) parts.add(minutes + "m");
        if (seconds > 0) parts.add(seconds + "s");
        return String.join(" ", parts);
    }

    private static String color(String text) {
        return ChatUtil.color(text);
    }
}
