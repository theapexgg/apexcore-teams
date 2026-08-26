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

import java.util.ArrayList;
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

        if (args[0].equalsIgnoreCase("schedule")
                || args[0].equalsIgnoreCase("times")) {
            return handleSchedule(sender, manager, label, args);
        }

        if (args[0].equalsIgnoreCase("info")
                || args[0].equalsIgnoreCase("status")) {
            sendInfo(sender, manager);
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
            sender.sendMessage(color(PREFIX + "&aReloaded loot and schedule from config."));
            return true;
        }

        help(sender, label);
        return true;
    }

    private boolean handleSchedule(
            CommandSender sender, LockedAirdropManager manager, String label, String[] args) {
        if (args.length == 1) {
            if (sender instanceof Player) {
                LockedAirdropLootAdminGUI.openSchedule((Player) sender);
            } else {
                listTimes(sender, manager);
            }
            return true;
        }

        String sub = args[1];
        if (sub.equalsIgnoreCase("list")) {
            listTimes(sender, manager);
            return true;
        }
        if (sub.equalsIgnoreCase("gui") || sub.equalsIgnoreCase("edit")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(color(PREFIX + "&cOnly players can open the schedule GUI."));
                return true;
            }
            LockedAirdropLootAdminGUI.openSchedule((Player) sender);
            return true;
        }
        if (sub.equalsIgnoreCase("add") && args.length >= 3) {
            if (manager.addTime(args[2])) {
                sender.sendMessage(color(PREFIX + "&aAdded &f"
                        + LockedAirdropManager.normalizeTime(args[2]) + "&a."));
            } else {
                sender.sendMessage(color(PREFIX + "&cCould not add that time. Use HH:mm, no duplicates."));
            }
            return true;
        }
        if ((sub.equalsIgnoreCase("remove") || sub.equalsIgnoreCase("del"))
                && args.length >= 3) {
            if (manager.removeTime(args[2])) {
                sender.sendMessage(color(PREFIX + "&cRemoved &f"
                        + LockedAirdropManager.normalizeTime(args[2]) + "&c."));
            } else {
                sender.sendMessage(color(PREFIX + "&cThat time is not on the schedule."));
            }
            return true;
        }

        sender.sendMessage(color(PREFIX + "&7/" + label
                + " schedule &8- &7GUI"));
        sender.sendMessage(color(PREFIX + "&7/" + label
                + " schedule list &8- &7print times"));
        sender.sendMessage(color(PREFIX + "&7/" + label
                + " schedule add &fHH:mm"));
        sender.sendMessage(color(PREFIX + "&7/" + label
                + " schedule remove &fHH:mm"));
        return true;
    }

    private void listTimes(CommandSender sender, LockedAirdropManager manager) {
        List<String> times = manager.getTimes();
        sender.sendMessage(color("&8&m--------------------------------"));
        sender.sendMessage(color("&5&lAirdrop schedule &8(" + manager.getTimezone() + ")"));
        if (times.isEmpty()) {
            sender.sendMessage(color(" &7No times set."));
        } else {
            for (int i = 0; i < times.size(); i++) {
                sender.sendMessage(color(" &f" + times.get(i)));
            }
        }
        sender.sendMessage(color(" &7Next &8» &f" + manager.formatNextDrop()));
        sender.sendMessage(color("&8&m--------------------------------"));
    }

    private void sendInfo(CommandSender sender, LockedAirdropManager manager) {
        int loot = manager.getLootTable() == null ? 0 : manager.getLootTable().getEntries().size();
        int rolls = manager.getLootTable() == null ? 0 : manager.getLootTable().getRolls();
        sender.sendMessage(color("&8&m--------------------------------"));
        sender.sendMessage(color("&5&lLocked Airdrop"));
        sender.sendMessage(color(" &7Enabled &8» &f" + manager.isEnabled()));
        sender.sendMessage(color(" &7Live &8» &f" + manager.isActive()));
        sender.sendMessage(color(" &7Next &8» &f" + manager.formatNextDrop()));
        sender.sendMessage(color(" &7Times &8» &f"
                + (manager.getTimes().isEmpty()
                ? "none"
                : joinTimes(manager.getTimes()))));
        sender.sendMessage(color(" &7Timezone &8» &f" + manager.getTimezone()));
        sender.sendMessage(color(" &7Warn / seal / despawn &8» &f"
                + manager.getWarnSeconds() + "s &8/ &f"
                + manager.getLockSeconds() + "s &8/ &f"
                + manager.getDespawnSeconds() + "s"));
        sender.sendMessage(color(" &7Loot &8» &f" + loot + " items &8· &d" + rolls + " rolls"));
        sender.sendMessage(color(" &7Empty editor table falls back to envoy jackpot."));
        sender.sendMessage(color("&8&m--------------------------------"));
    }

    private static String joinTimes(List<String> times) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < times.size(); i++) {
            if (i > 0) out.append("&7, &f");
            out.append(times.get(i));
        }
        return out.toString();
    }

    private void help(CommandSender sender, String label) {
        sender.sendMessage(color("&8&m--------------------------------"));
        sender.sendMessage(color("&5&lLocked Airdrop"));
        sender.sendMessage(color("&f/" + label
                + " edit &8- &7edit drop loot"));
        sender.sendMessage(color("&f/" + label
                + " schedule &8- &7daily times, warn, seal"));
        sender.sendMessage(color("&f/" + label
                + " info &8- &7next drop and settings"));
        sender.sendMessage(color("&f/" + label
                + " start &8- &7force start a drop"));
        sender.sendMessage(color("&f/" + label
                + " stop &8- &7clear the active drop"));
        sender.sendMessage(color("&f/" + label
                + " reload &8- &7reload loot and schedule"));
        sender.sendMessage(color("&8&m--------------------------------"));
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION) && !sender.hasPermission("apex.admin")) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            return filter(Arrays.asList(
                    "edit", "editor", "loot", "schedule", "times",
                    "info", "status", "start", "stop", "reload"), args[0]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("schedule")
                || args[0].equalsIgnoreCase("times"))) {
            return filter(Arrays.asList("list", "add", "remove", "gui", "edit"), args[1]);
        }
        if (args.length == 3
                && (args[0].equalsIgnoreCase("schedule") || args[0].equalsIgnoreCase("times"))
                && (args[1].equalsIgnoreCase("remove") || args[1].equalsIgnoreCase("del"))) {
            LockedAirdropManager manager = plugin.getLockedAirdropManager();
            if (manager == null) return Collections.emptyList();
            return filter(new ArrayList<String>(manager.getTimes()), args[2]);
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
