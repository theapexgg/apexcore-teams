package gg.theapex.core.commands;

import com.sk89q.worldguard.bukkit.WGBukkit;
import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.EventAdminGUI;
import gg.theapex.core.gui.EventManageGUI;
import gg.theapex.core.gui.EventStatsGUI;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.UUID;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class EventCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    private EventAdminGUI adminGUI;
    private EventManageGUI manageGUI;

    public EventCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;
        EventManager manager = plugin.getEventManager();

        if (args.length == 0) {
            sendHelp(p);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "join": manager.joinEvent(p); break;
            case "leave":
            case "quit":
            case "exit":
                if (manager.leaveSpectatorOrEvent(p)) break;
                if (manager.isPlayerInEvent(p) || manager.isSpectating(p)) break;
                p.sendMessage(ChatUtil.color("&c&l! &7You're not in a minigame."));
                break;
            case "pick": {
                // Used during Red Rover draft phase
                gg.theapex.core.events.GameEvent current = manager.getCurrentEvent();
                if (!(current instanceof gg.theapex.core.events.RedRoverEvent)) {
                    p.sendMessage(ChatUtil.color("&cNo Red Rover draft is in progress."));
                    return true;
                }
                gg.theapex.core.events.RedRoverEvent rr = (gg.theapex.core.events.RedRoverEvent) current;
                if (rr.getPhase() != gg.theapex.core.events.RedRoverEvent.RRPhase.DRAFT) {
                    p.sendMessage(ChatUtil.color("&cThe draft phase is not active."));
                    return true;
                }
                UUID currentCaptain = rr.isRedPicksTurn() ? rr.getCaptainRed() : rr.getCaptainBlue();
                if (!p.getUniqueId().equals(currentCaptain)) {
                    p.sendMessage(ChatUtil.color("&cIt is not your turn to pick!"));
                    return true;
                }
                if (args.length < 2) { p.sendMessage(ChatUtil.color("&cUsage: /event pick <player>")); return true; }
                org.bukkit.entity.Player target = Bukkit.getPlayer(args[1]);
                if (target == null || !manager.isPlayerInEvent(target)) {
                    p.sendMessage(ChatUtil.color("&c" + args[1] + " is not in the event."));
                    return true;
                }
                boolean drafted = rr.draftPlayer(p.getUniqueId(), target.getUniqueId());
                if (!drafted) p.sendMessage(ChatUtil.color("&cCould not draft that player. They may already be on a team."));
                return true;
            }
            case "stats": new EventStatsGUI(plugin).open(p); break;
            case "spectate":
            case "spec": {
                if (args.length < 2 || isSpectateLeaveArg(args[1])) {
                    if (manager.isPassiveSpectator(p)) {
                        if (!manager.leaveSpectatorOrEvent(p)) {
                            p.sendMessage(ChatUtil.color("&c&l! &7You're not spectating."));
                        }
                        return true;
                    }
                    if (args.length >= 2) {
                        p.sendMessage(ChatUtil.color("&c&l! &7You're not spectating."));
                        return true;
                    }
                    p.sendMessage(ChatUtil.color("&cUsage: /event spectate <player>"));
                    p.sendMessage(ChatUtil.color("&7Or &f/event spectate leave &7to stop watching."));
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null || !manager.isPlayerInEvent(target)) { p.sendMessage(ChatUtil.color("&cPlayer not in match.")); return true; }
                manager.startSpectating(p, target);
                break;
            }
            case "admin":
                if (!p.hasPermission("apex.admin")) return true;
                if (adminGUI == null) adminGUI = new EventAdminGUI(plugin);
                adminGUI.open(p);
                break;
            case "manage":
                if (!p.hasPermission("apex.admin")) return true;
                if (manageGUI == null) manageGUI = new EventManageGUI(plugin);
                manageGUI.open(p);
                break;
            case "setlocation":
                if (!p.hasPermission("apex.admin")) return true;

                if (args.length < 2) {
                    sendSetLocationHelp(p);
                    return true;
                }

                String mode = args[1].toUpperCase();

                if (mode.equals("SUMO") || mode.equals("SPLEEF") || mode.equals("BLOCKPARTY") || mode.equals("REDROVER") || mode.equals("HUNGERGAMES")) {
                    if (args.length < 5) {
                        p.sendMessage(ChatUtil.color("&8&m+-------------&6&l REGION EVENT SETUP &8&m-------------+"));
                        p.sendMessage(ChatUtil.color(" &eUsage: /event setlocation " + mode + " <Map> <Region> <Type>"));
                        p.sendMessage(ChatUtil.color(""));
                        p.sendMessage(ChatUtil.color(" &71. Define the WorldGuard region first."));
                        p.sendMessage(ChatUtil.color(" &72. Stand at the spawn location."));
                        p.sendMessage(ChatUtil.color(" &73. Run this command to link both."));
                        p.sendMessage(ChatUtil.color("&8&m+-----------------------------------------------+"));
                        return true;
                    }

                    String map = args[2].toLowerCase();
                    String region = args[3];
                    String type = args[4].toLowerCase();

                    plugin.getConfig().set("events." + mode.toLowerCase() + ".regions." + map, region);
                    if (mode.equals("SPLEEF") && type.equalsIgnoreCase("floor")) {
                        plugin.getConfig().set("events.spleef.floor-y." + map, p.getLocation().getBlockY());
                    }
                    plugin.saveConfig();

                    manager.setLocation(mode, map, type, p.getLocation());

                    p.sendMessage(ChatUtil.color("&8&m+-------------------------------------------+"));
                    p.sendMessage(ChatUtil.color("  &a&l" + mode + " ARENA SAVED"));
                    p.sendMessage(ChatUtil.color("  &7Map: &f" + map));
                    p.sendMessage(ChatUtil.color("  &7Linked Region: &e" + region));
                    p.sendMessage(ChatUtil.color("  &7Spawn Point: &a" + type));
                    if (mode.equals("SPLEEF") && type.equalsIgnoreCase("floor")) {
                        p.sendMessage(ChatUtil.color("  &7Floor Y: &b" + p.getLocation().getBlockY()));
                    }
                    p.sendMessage(ChatUtil.color("&8&m+-------------------------------------------+"));
                    return true;
                }

                if (args.length < 4) {
                    sendSetLocationHelp(p);
                    return true;
                }

                String map = args[2].toLowerCase();
                String type = args[3].toLowerCase();

                manager.setLocation(mode, map, type, p.getLocation());

                p.sendMessage(ChatUtil.color("&8&m+-------------------------------------------+"));
                p.sendMessage(ChatUtil.color("  &a&lLOCATION SAVED"));
                p.sendMessage(ChatUtil.color("  &7Mode: &f" + mode));
                p.sendMessage(ChatUtil.color("  &7Map: &f" + map));
                p.sendMessage(ChatUtil.color("  &7Type: &e" + type));
                p.sendMessage(ChatUtil.color("&8&m+-------------------------------------------+"));
                break;
            case "setspawn":
                if (!p.hasPermission("apex.admin")) return true;
                manager.setGlobalSpawn(p.getLocation());
                p.sendMessage(ChatUtil.color("&6&lAPEX &8» &aGlobal exit spawn set!"));
                break;
            case "review":
                if (!p.hasPermission("apex.admin")) return true;
                if (args.length < 3) {
                    p.sendMessage(ChatUtil.color("&cUsage: /event review <mode> <map>"));
                    return true;
                }
                reviewSetup(p, args[1].toUpperCase(), args[2].toLowerCase(), manager);
                break;
            case "lms":
                if (!p.hasPermission("apex.admin")) return true;
                if (args.length < 2 || !args[1].equalsIgnoreCase("start")) {
                    p.sendMessage(ChatUtil.color("&cUsage: /event lms start [map]"));
                    p.sendMessage(ChatUtil.color("&7No map = centered on you (season finale style)."));
                    return true;
                }
                String lmsErr;
                if (args.length < 3) {
                    lmsErr = manager.startServerLmsAtHost(p);
                    if (lmsErr != null) {
                        p.sendMessage(ChatUtil.color("&c&l! &7" + lmsErr));
                    } else {
                        p.sendMessage(ChatUtil.color("&6&lAPEX &8» &fLMS countdown started &7(centered on you)."));
                    }
                } else {
                    lmsErr = manager.startServerLms(args[2]);
                    if (lmsErr != null) {
                        p.sendMessage(ChatUtil.color("&c&l! &7" + lmsErr));
                    } else {
                        p.sendMessage(ChatUtil.color("&6&lAPEX &8» &fServer LMS countdown started on map &e" + args[2] + "&f."));
                    }
                }
                break;
            default: sendHelp(p); break;
        }
        return true;
    }

    private void sendHelp(Player p) {
        p.sendMessage(ChatUtil.color("&8&m--------&6&l EVENT COMMANDS &8&m--------"));
        p.sendMessage(ChatUtil.color(" &6/event join &8- &7Join mini game lobby"));
        p.sendMessage(ChatUtil.color(" &6/event leave &8- &7Quit, or stop spectating after a death"));
        p.sendMessage(ChatUtil.color(" &6/event spectate <player> &8- &7Watch a live match"));
        p.sendMessage(ChatUtil.color(" &6/leave &8- &7Same as leave / stop spectating"));
        p.sendMessage(ChatUtil.color(" &6/event stats &8- &7View records"));
        if (p.hasPermission("apex.admin")) {
            p.sendMessage(ChatUtil.color(""));
            p.sendMessage(ChatUtil.color(" &c&lSEASON FINALE"));
            p.sendMessage(ChatUtil.color(" &c/apexcore seasonend &8- &7Finale GUI (LMS → archive → wipe)"));
            p.sendMessage(ChatUtil.color(" &c/apexcore manage &8- &7Edit config without YAML"));
            p.sendMessage(ChatUtil.color(""));
            p.sendMessage(ChatUtil.color(" &c&lMINIGAME HOST"));
            p.sendMessage(ChatUtil.color(" &c/event admin &8- &7Host Menu"));
            p.sendMessage(ChatUtil.color(" &c/event manage &8- &7Edit Maps"));
            p.sendMessage(ChatUtil.color(" &c/event setlocation &8- &7Setup"));
            p.sendMessage(ChatUtil.color(" &c/event review <mode> <map> &8- &7Check setup"));
        }
        p.sendMessage(ChatUtil.color("&8&m------------------------------------"));
    }

    private void reviewSetup(Player p, String mode, String map, EventManager manager) {
        List<String> required = new ArrayList<>();
        if (mode.equals("TDM")) required.addAll(Arrays.asList("team1", "team2", "lobby", "spectator"));
        else if (mode.equals("FFA") || mode.equals("OITC")) required.addAll(Arrays.asList("l1", "l2", "l3", "l4", "lobby", "spectator"));
        else if (mode.equals("RELIC")) required.addAll(Arrays.asList("l1", "l2", "l3", "l4", "relic", "lobby", "spectator"));
        else if (mode.equals("HUNGERGAMES")) required.addAll(Arrays.asList("l1", "l2", "l3", "l4", "center", "lobby", "spectator"));
        else if (mode.equals("LMS")) required.addAll(Arrays.asList("l1", "l2", "l3", "l4", "center", "lobby", "spectator"));
        else if (mode.equals("SUMO")) required.addAll(Arrays.asList("team1", "team2", "lobby", "spectator"));
        else if (mode.equals("SPLEEF") || mode.equals("BLOCKPARTY")) required.addAll(Arrays.asList("l1", "l2", "l3", "l4", "lobby", "spectator"));
        else if (mode.equals("REDROVER")) required.addAll(Arrays.asList("team1", "team2", "lobby", "spectator"));
        else {
            p.sendMessage(ChatUtil.color("&cUnknown mode: " + mode));
            return;
        }

        p.sendMessage(ChatUtil.color("&8&m+---------------- &6&lEVENT REVIEW &8&m----------------+"));
        p.sendMessage(ChatUtil.color("&7Mode: &f" + mode + " &8| &7Map: &f" + map));

        if (mode.equals("SUMO") || mode.equals("SPLEEF") || mode.equals("BLOCKPARTY") || mode.equals("HUNGERGAMES") || mode.equals("REDROVER")) {
            String region = plugin.getConfig().getString("events." + mode.toLowerCase() + ".regions." + map);
            p.sendMessage(ChatUtil.color("&7Region link: " + (region == null ? "&cMissing" : "&a" + region)));
            if (mode.equals("SPLEEF")) {
                String floorPath = "events.spleef.floor-y." + map;
                p.sendMessage(ChatUtil.color("&7Floor Y: "
                        + (plugin.getConfig().contains(floorPath) ? "&a" + plugin.getConfig().getInt(floorPath) : "&eRegion minimum Y")));
            }
        }

        int missing = 0;
        for (String node : required) {
            boolean ok = manager.getLocation(mode, map, node) != null;
            if (!ok) missing++;
            p.sendMessage(ChatUtil.color(" " + (ok ? "&a✔ " : "&c✘ ") + "&7" + node));
        }
        p.sendMessage(ChatUtil.color(missing == 0
                ? "&aSetup looks complete."
                : "&cMissing " + missing + " required setup node(s)."));
        p.sendMessage(ChatUtil.color("&8&m+--------------------------------------------------+"));
    }

    private static boolean isSpectateLeaveArg(String arg) {
        if (arg == null) return false;
        String s = arg.toLowerCase();
        return s.equals("leave") || s.equals("exit") || s.equals("stop") || s.equals("quit");
    }

    private void sendSetLocationHelp(Player p) {
        p.sendMessage(ChatUtil.color("&8&m----------&6&l MAP SETUP &8&m----------"));
        p.sendMessage(ChatUtil.color(" &6Standard (TDM/FFA/OITC/Relic/LMS):"));
        p.sendMessage(ChatUtil.color(" &e/event setlocation <Mode> <Map> <Type>"));
        p.sendMessage(ChatUtil.color(""));
        p.sendMessage(ChatUtil.color(" &6Region Events (Sumo/Spleef/BlockParty/RedRover/HungerGames):"));
        p.sendMessage(ChatUtil.color(" &e/event setlocation <Mode> <Map> <Region> <Type>"));
        p.sendMessage(ChatUtil.color("&8&m----------------------------------"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player)) return Collections.emptyList();
        Player p = (Player) sender;
        EventManager manager = plugin.getEventManager();

        if (args.length == 2 && (args[0].equalsIgnoreCase("spectate") || args[0].equalsIgnoreCase("spec"))) {
            List<String> spec = new ArrayList<>(Arrays.asList("leave", "exit", "stop"));
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (manager.isPlayerInEvent(online)) spec.add(online.getName());
            }
            return StringUtil.copyPartialMatches(args[1], spec, new ArrayList<>());
        }

        if (args.length == 1) {
            List<String> list = new ArrayList<>(Arrays.asList("join", "leave", "stats", "spectate"));
            if (sender.hasPermission("apex.admin")) {
                list.addAll(Arrays.asList("admin", "manage", "setlocation", "setspawn", "review", "lms"));
            }
            return StringUtil.copyPartialMatches(args[0], list, new ArrayList<>());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("lms") && sender.hasPermission("apex.admin")) {
            return StringUtil.copyPartialMatches(args[1], Collections.singletonList("start"), new ArrayList<>());
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("lms") && args[1].equalsIgnoreCase("start") && sender.hasPermission("apex.admin")) {
            return StringUtil.copyPartialMatches(args[2], new ArrayList<>(manager.getMaps("LMS")), new ArrayList<>());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("review")) {
            return StringUtil.copyPartialMatches(args[1], Arrays.asList("TDM", "FFA", "SUMO", "SPLEEF", "BLOCKPARTY", "OITC", "REDROVER", "RELIC", "HUNGERGAMES", "LMS"), new ArrayList<>());
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("review")) {
            List<String> maps = new ArrayList<>(manager.getMaps(args[1]));
            if (!maps.contains("default")) maps.add("default");
            return StringUtil.copyPartialMatches(args[2], maps, new ArrayList<>());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("setlocation")) {
            return StringUtil.copyPartialMatches(args[1], Arrays.asList("TDM", "FFA", "SUMO", "SPLEEF", "BLOCKPARTY", "OITC", "REDROVER", "RELIC", "HUNGERGAMES", "LMS"), new ArrayList<>());
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("setlocation")) {
            List<String> maps = new ArrayList<>(manager.getMaps(args[1]));
            if (!maps.contains("default")) maps.add("default");
            return StringUtil.copyPartialMatches(args[2], maps, new ArrayList<>());
        }

        if (args.length == 4 && args[0].equalsIgnoreCase("setlocation")) {
            String mode = args[1].toUpperCase();

            if (mode.equals("SUMO") || mode.equals("SPLEEF") || mode.equals("BLOCKPARTY") || mode.equals("HUNGERGAMES") || mode.equals("REDROVER")) {
                if (Bukkit.getPluginManager().getPlugin("WorldGuard") != null) {
                    try {
                        return StringUtil.copyPartialMatches(args[3],
                                new ArrayList<>(WGBukkit.getRegionManager(p.getWorld()).getRegions().keySet()),
                                new ArrayList<>());
                    } catch (Throwable ignored) {}
                }
                return Collections.emptyList();
            }

            List<String> nodes = new ArrayList<>();
            if (mode.equals("TDM")) nodes.addAll(Arrays.asList("team1", "team2", "lobby", "spectator"));
            else if (mode.equals("FFA") || mode.equals("OITC")) nodes.addAll(Arrays.asList("L1", "L2", "L3", "L4", "lobby", "spectator"));
            else if (mode.equals("RELIC")) nodes.addAll(Arrays.asList("L1", "L2", "L3", "L4", "relic", "lobby", "spectator"));
            else if (mode.equals("LMS")) nodes.addAll(Arrays.asList("L1", "L2", "L3", "L4", "center", "lobby", "spectator"));
            return StringUtil.copyPartialMatches(args[3], nodes, new ArrayList<>());
        }

        if (args.length == 5 && args[0].equalsIgnoreCase("setlocation")) {
            String mode = args[1].toUpperCase();
            if (mode.equals("SUMO") || mode.equals("REDROVER")) {
                return StringUtil.copyPartialMatches(args[4], Arrays.asList("team1", "team2", "lobby", "spectator"), new ArrayList<>());
            } else if (mode.equals("SPLEEF")) {
                return StringUtil.copyPartialMatches(args[4], Arrays.asList("L1", "L2", "L3", "L4", "lobby", "spectator", "floor"), new ArrayList<>());
            } else if (mode.equals("BLOCKPARTY")) {
                return StringUtil.copyPartialMatches(args[4], Arrays.asList("L1", "L2", "L3", "L4", "lobby", "spectator"), new ArrayList<>());
            } else if (mode.equals("HUNGERGAMES")) {
                List<String> pads = new ArrayList<String>();
                for (int i = 1; i <= 24; i++) {
                    pads.add("L" + i);
                }
                pads.add("center");
                pads.add("lobby");
                pads.add("spectator");
                return StringUtil.copyPartialMatches(args[4], pads, new ArrayList<String>());
            }
        }

        return Collections.emptyList();
    }
}