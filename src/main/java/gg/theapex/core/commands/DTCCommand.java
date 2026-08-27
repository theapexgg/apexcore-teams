package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.DTCManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.SpawnRegionUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class DTCCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = "&5&lDTC &8� ";
    private static final String ADMIN_PERMISSION = "apex.dtc.admin";

    private final ApexCore plugin;
    private final DTCManager manager;

    public DTCCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getDTCManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command,
                             String label, String[] args) {
        if (manager == null) {
            message(sender, "&cDestroy The Core is unavailable.");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("status")
                || args[0].equalsIgnoreCase("info")) {
            sendStatus(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("join")) {
            if (!(sender instanceof Player)) {
                message(sender, "&cOnly players can join the event.");
                return true;
            }
            Player player = (Player) sender;
            if (!manager.isActive()) {
                message(sender, "&cThere is no active DTC event.");
                return true;
            }
            if (!manager.hasSpawn()) {
                message(sender, "&cThe DTC join spawn has not been configured.");
                return true;
            }
            if (plugin.getCombatManager() != null
                    && plugin.getCombatManager().isTagged(player)) {
                message(sender, "&cYou cannot join while in combat.");
                return true;
            }
            if (!SpawnRegionUtil.isInSpawn(player)) {
                message(sender, "&cYou must be at spawn to use /dtc join.");
                return true;
            }
            if (!manager.teleportToEvent(player)) {
                message(sender, "&cThe DTC spawn world is not loaded.");
            } else {
                message(sender, "&7Teleported to &fDestroy The Core&7.");
            }
            return true;
        }

        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            message(sender, "&cYou do not have permission.");
            return true;
        }

        switch (sub) {
            case "help":
                sendAdminHelp(sender);
                return true;
            case "setblock":
            case "setcore":
                setCore(sender, args);
                return true;
            case "setspawn":
                setSpawn(sender);
                return true;
            case "sethealth":
            case "setlives":
                setHealth(sender, args);
                return true;
            case "start":
                start(sender);
                return true;
            case "stop":
                if (!manager.isActive()) {
                    message(sender, "&cThere is no active DTC event.");
                } else {
                    manager.stop(true);
                    message(sender, "&7DTC stopped and the core was restored.");
                }
                return true;
            case "reset":
                manager.resetCore();
                message(sender, "&7The core was restored with &f"
                        + manager.getMaxHealth() + " lives&7.");
                return true;
            case "tp":
            case "teleport":
                if (!(sender instanceof Player)) {
                    message(sender, "&cOnly players can teleport.");
                } else if (!manager.teleportToEvent((Player) sender)) {
                    message(sender, "&cNo loaded DTC core/spawn is configured.");
                } else {
                    message(sender, "&7Teleported to the DTC arena.");
                }
                return true;
            case "reload":
                if (manager.isActive()) {
                    message(sender, "&cStop the active DTC event before reloading.");
                    return true;
                }
                plugin.reloadConfig();
                manager.reload();
                message(sender, "&aDTC settings reloaded.");
                return true;
            default:
                sendAdminHelp(sender);
                return true;
        }
    }

    @SuppressWarnings("deprecation")
    private void setCore(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            message(sender, "&cOnly players can claim a core block.");
            return;
        }
        if (manager.isActive()) {
            message(sender, "&cStop the active DTC event before changing its core.");
            return;
        }

        Integer lives = null;
        if (args.length >= 2) {
            lives = parseLives(sender, args[1]);
            if (lives == null) return;
        }

        Player player = (Player) sender;
        HashSet<Byte> transparent = new HashSet<>();
        transparent.add((byte) Material.AIR.getId());
        Block block = player.getTargetBlock(transparent, 10);
        if (block == null || block.getType() == Material.AIR) {
            message(sender, "&cLook directly at the block you want to claim.");
            return;
        }

        manager.setCore(block, lives);
        Location location = block.getLocation();
        message(sender, "&aClaimed the &f" + block.getType().name()
                + " &acore at &f" + location.getWorld().getName()
                + " " + location.getBlockX() + ", "
                + location.getBlockY() + ", "
                + location.getBlockZ() + "&a.");
        message(sender, "&7Core lives: &f" + manager.getMaxHealth());
    }

    private void setSpawn(CommandSender sender) {
        if (!(sender instanceof Player)) {
            message(sender, "&cOnly players can set the event spawn.");
            return;
        }
        Player player = (Player) sender;
        manager.setEventSpawn(player.getLocation());
        message(sender, "&aDTC join spawn set to your current location.");
    }

    private void setHealth(CommandSender sender, String[] args) {
        if (args.length < 2) {
            message(sender, "&cUsage: /dtc sethealth <lives>");
            return;
        }
        Integer lives = parseLives(sender, args[1]);
        if (lives == null) return;
        if (manager.isActive()) {
            message(sender, "&cStop DTC before changing its maximum lives.");
            return;
        }
        manager.setMaxHealth(lives);
        message(sender, "&aCore lives set to &f" + lives + "&a.");
    }

    private void start(CommandSender sender) {
        String error = manager.start();
        if (error != null) {
            message(sender, "&c" + error);
        } else {
            message(sender, "&aDestroy The Core started with &f"
                    + manager.getMaxHealth() + " lives&a.");
        }
    }

    private Integer parseLives(CommandSender sender, String raw) {
        try {
            int lives = Integer.parseInt(raw);
            if (lives < 1 || lives > 1_000_000) {
                message(sender, "&cLives must be between 1 and 1,000,000.");
                return null;
            }
            return lives;
        } catch (NumberFormatException ex) {
            message(sender, "&c'" + raw + "' is not a valid number of lives.");
            return null;
        }
    }

    private void sendStatus(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
        sender.sendMessage(ChatUtil.color("&5&lDESTROY THE CORE"));
        sender.sendMessage(ChatUtil.color("&7Status: "
                + (manager.isActive() ? "&a&lACTIVE" : "&c&lINACTIVE")));
        sender.sendMessage(ChatUtil.color("&7Core: "
                + formatCore()));
        sender.sendMessage(ChatUtil.color("&7Lives: &f"
                + manager.getHealth() + "&7/&f" + manager.getMaxHealth()));
        sender.sendMessage(ChatUtil.color("&7Reward: &a$"
                + formatNumber(manager.getMoneyReward())
                + " &7+ &6" + formatNumber(manager.getClanPointsReward())
                + " Team Points"));

        if (manager.isActive()) {
            List<Map.Entry<UUID, Integer>> top = manager.getTopDamage(3);
            if (!top.isEmpty()) {
                sender.sendMessage(ChatUtil.color("&7Top Damage:"));
                int place = 1;
                for (Map.Entry<UUID, Integer> entry : top) {
                    OfflinePlayer player =
                            Bukkit.getOfflinePlayer(entry.getKey());
                    String name = player.getName() == null
                            ? entry.getKey().toString() : player.getName();
                    sender.sendMessage(ChatUtil.color("&8  #" + place++
                            + " &f" + name + " &8- &d"
                            + entry.getValue() + " breaks"));
                }
            }
            sender.sendMessage(ChatUtil.color(
                    "&d/dtc join &7to enter the event."));
        }

        if (sender.hasPermission(ADMIN_PERMISSION)) {
            sender.sendMessage(ChatUtil.color(
                    "&8Admin: &f/dtc help"));
        }
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
    }

    private String formatCore() {
        Location location = manager.getCoreLocation();
        if (location == null || location.getWorld() == null) {
            return ChatUtil.color("&cNot set");
        }
        return ChatUtil.color("&f" + manager.getCoreMaterial().name()
                + " &8- &f" + location.getWorld().getName() + " "
                + location.getBlockX() + ", "
                + location.getBlockY() + ", "
                + location.getBlockZ());
    }

    private void sendAdminHelp(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
        sender.sendMessage(ChatUtil.color("&5&lDTC ADMIN SETUP"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc setblock [lives] &8- &7Claim the block you look at"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc setspawn &8- &7Set the /dtc join location"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc sethealth <lives> &8- &7Change core durability"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc start &8- &7Start a fresh event"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc stop &8- &7Stop without rewards"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc reset &8- &7Restore the block and all lives"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc tp &8- &7Teleport to the arena"));
        sender.sendMessage(ChatUtil.color(
                "&d/dtc reload &8- &7Reload DTC settings"));
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
    }

    private static String formatNumber(double number) {
        if (Math.abs(number - Math.rint(number)) < 0.001D) {
            return String.format(Locale.US, "%,.0f", number);
        }
        return String.format(Locale.US, "%,.1f", number);
    }

    private void message(CommandSender sender, String message) {
        sender.sendMessage(ChatUtil.color(PREFIX + message));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command,
                                      String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>(
                    Arrays.asList("status", "join"));
            if (sender.hasPermission(ADMIN_PERMISSION)) {
                options.addAll(Arrays.asList("help", "setblock", "setcore", "setspawn",
                        "sethealth", "start", "stop", "reset", "tp",
                        "reload"));
            }
            return startsWith(options, args[0]);
        }
        if (args.length == 2 && sender.hasPermission(ADMIN_PERMISSION)
                && (args[0].equalsIgnoreCase("sethealth")
                || args[0].equalsIgnoreCase("setlives")
                || args[0].equalsIgnoreCase("setblock")
                || args[0].equalsIgnoreCase("setcore"))) {
            return startsWith(Arrays.asList("100", "250", "500", "1000"),
                    args[1]);
        }
        return Collections.emptyList();
    }

    private List<String> startsWith(List<String> options, String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower)) {
                matches.add(option);
            }
        }
        return matches;
    }
}
