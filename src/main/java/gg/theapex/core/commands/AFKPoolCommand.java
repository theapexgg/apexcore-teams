package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.AFKPoolRewardAdminGUI;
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

public final class AFKPoolCommand implements CommandExecutor, TabCompleter {

    private static final String PERMISSION = "apex.afkpool.admin";
    private static final String PREFIX = "&b&lAFK POOL &8» &r";

    private final AFKPoolManager manager;

    public AFKPoolCommand(ApexCore plugin) {
        this.manager = plugin.getAfkPoolManager();
    }

    @Override
    public boolean onCommand(
            CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(color("&cYou do not have permission to use this command."));
            return true;
        }

        if (args.length == 0) {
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
                + " claim <name> &8- &7claim your WorldEdit selection"));
        sender.sendMessage(color("&f/" + label
                + " remove <name> &8- &7remove a pool"));
        sender.sendMessage(color("&f/" + label
                + " list &8- &7list claimed pools"));
        sender.sendMessage(color("&f/" + label
                + " edit &8- &7edit minute rewards"));
        sender.sendMessage(color("&f/" + label
                + " reload &8- &7reload the AFK Pool system"));
        sender.sendMessage(color("&8&m--------------------------------"));
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) return Collections.emptyList();

        if (args.length == 1) {
            return filter(
                    Arrays.asList("claim", "remove", "list", "edit", "reload"),
                    args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            return filter(new ArrayList<String>(manager.getPoolNames()), args[1]);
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

    private static String color(String text) {
        return ChatUtil.color(text);
    }
}