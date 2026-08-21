package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.LockedAirdropLootAdminGUI;
import gg.theapex.core.managers.LockedAirdropManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class AirdropCommand implements CommandExecutor, TabCompleter {

    private static final String PERMISSION = "apex.airdrop.admin";
    private static final String PREFIX = "&5&lAIRDROP &8» &r";

    private final ApexCore plugin;

    public AirdropCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION) && !sender.hasPermission("apex.admin")) {
            sender.sendMessage(color("&cYou do not have permission to use this command."));
            return true;
        }

        LockedAirdropManager manager = plugin.getLockedAirdropManager();
        if (manager == null) {
            sender.sendMessage(color(PREFIX + "&cLocked airdrops are unavailable."));
            return true;
        }

        if (args.length == 0) {
            help(sender, label);
            return true;
        }

        if (args[0].equalsIgnoreCase("edit")
                || args[0].equalsIgnoreCase("editor")
                || args[0].equalsIgnoreCase("loot")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(color(PREFIX + "&cOnly players can open the editor."));
                return true;
            }
            LockedAirdropLootAdminGUI.open((Player) sender);
            return true;
        }

        if (args[0].equalsIgnoreCase("start")
                || args[0].equalsIgnoreCase("force")) {
            if (manager.isActive()) {
                sender.sendMessage(color(PREFIX + "&cAn airdrop sequence is already running!"));
                return true;
            }
            manager.forceStart();
            sender.sendMessage(color(PREFIX + "&aLocked airdrop sequence started."));
            return true;
        }

        if (args[0].equalsIgnoreCase("stop")
                || args[0].equalsIgnoreCase("cancel")) {
            if (!manager.isActive()) {
                sender.sendMessage(color(PREFIX + "&cNo airdrop is running."));
                return true;
            }
            manager.forceStop();
            sender.sendMessage(color(PREFIX + "&aAirdrop cleared."));
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            manager.reloadLoot();
            sender.sendMessage(color(PREFIX + "&aReloaded airdrop loot from config."));
            return true;
        }

        help(sender, label);
        return true;
    }

    private void help(CommandSender sender, String label) {
        sender.sendMessage(color("&8&m--------------------------------"));
        sender.sendMessage(color("&5&lLocked Airdrop"));
        sender.sendMessage(color("&f/" + label
                + " edit &8- &7edit drop loot"));
        sender.sendMessage(color("&f/" + label
                + " start &8- &7force start a drop"));
        sender.sendMessage(color("&f/" + label
                + " stop &8- &7clear the active drop"));
        sender.sendMessage(color("&f/" + label
                + " reload &8- &7reload loot from config"));
        sender.sendMessage(color("&8&m--------------------------------"));
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION) && !sender.hasPermission("apex.admin")) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            return filter(Arrays.asList("edit", "editor", "loot", "start", "stop", "reload"), args[0]);
        }
        return Collections.emptyList();
    }

    private List<String> filter(List<String> options, String input) {
        String lower = input == null ? "" : input.toLowerCase();
        List<String> matches = new java.util.ArrayList<String>();
        for (String option : options) {
            if (option.toLowerCase().startsWith(lower)) matches.add(option);
        }
        return matches;
    }

    private static String color(String text) {
        return ChatUtil.color(text);
    }
}
