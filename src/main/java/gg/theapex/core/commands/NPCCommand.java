package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.StatsTopNPCManager;
import gg.theapex.core.npc.CustomNPC;
import gg.theapex.core.npc.NPCManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

import java.util.*;

public class NPCCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public NPCCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    // -----------------------------------------------------------------------
    // QUOTED ARG PARSER
    // Splits: create "Battle Pass" → ["create", "Battle Pass"]
    // Also supports unquoted single words: create BattlePass → ["create", "BattlePass"]
    // -----------------------------------------------------------------------
    private List<String> parseArgs(String[] rawArgs) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (String arg : rawArgs) {
            if (inQuotes) {
                if (arg.endsWith("\"")) {
                    current.append(" ").append(arg, 0, arg.length() - 1);
                    result.add(current.toString());
                    current = new StringBuilder();
                    inQuotes = false;
                } else {
                    current.append(" ").append(arg);
                }
            } else {
                if (arg.startsWith("\"")) {
                    if (arg.endsWith("\"") && arg.length() > 1) {
                        // Quoted and closed on same token: "BattlePass"
                        result.add(arg.substring(1, arg.length() - 1));
                    } else {
                        inQuotes = true;
                        current = new StringBuilder(arg.substring(1));
                    }
                } else {
                    result.add(arg);
                }
            }
        }

        // Unclosed quote — just flush as-is
        if (inQuotes && current.length() > 0) {
            result.add(current.toString());
        }

        return result;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] rawArgs) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (!p.hasPermission("apex.admin")) {
            p.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        List<String> args = parseArgs(rawArgs);

        if (args.isEmpty()) {
            sendHelp(p);
            return true;
        }

        String sub = args.get(0).toLowerCase();
        NPCManager manager = plugin.getNPCManager();

        // /npc top <spawn|move|remove|refresh> <kills|ks|fishing>
        if (sub.equals("top")) {
            handleStatsTop(p, args);
            return true;
        }

        // /npc clantop <spawn|move|remove|refresh> [1|2|3]
        if (sub.equals("clantop")) {
            if (args.size() < 2) {
                p.sendMessage(ChatUtil.color("&cUsage: /npc clantop <spawn|move|remove|refresh> [1|2|3]"));
                p.sendMessage(ChatUtil.color("  &8» &7spawn/move require a rank (1-3) — places the NPC where you stand."));
                p.sendMessage(ChatUtil.color("  &8» &7remove [1-3] removes that rank, or all if no rank given."));
                return true;
            }
            String action = args.get(1).toLowerCase();
            if (action.equals("refresh")) {
                plugin.getClanTopNPCManager().refreshNow();
                p.sendMessage(ChatUtil.color("&6&lNPC &8» &aRefreshed Team Top labels."));
                return true;
            }
            if (action.equals("spawn") || action.equals("move")) {
                if (args.size() < 3) {
                    p.sendMessage(ChatUtil.color("&cUsage: /npc clantop " + action + " <1|2|3>"));
                    return true;
                }
                int rank;
                try { rank = Integer.parseInt(args.get(2)); }
                catch (NumberFormatException e) {
                    p.sendMessage(ChatUtil.color("&cRank must be 1, 2, or 3."));
                    return true;
                }
                if (action.equals("spawn")) plugin.getClanTopNPCManager().spawnOne(p, rank);
                else plugin.getClanTopNPCManager().moveOne(p, rank);
                return true;
            }
            if (action.equals("remove")) {
                int rank = 0;
                if (args.size() >= 3) {
                    try { rank = Integer.parseInt(args.get(2)); }
                    catch (NumberFormatException e) {
                        p.sendMessage(ChatUtil.color("&cRank must be 1, 2, or 3 (or omit to remove all)."));
                        return true;
                    }
                }
                plugin.getClanTopNPCManager().removeOne(p, rank);
                return true;
            }
            p.sendMessage(ChatUtil.color("&cUsage: /npc clantop <spawn|move|remove|refresh> [1|2|3]"));
            return true;
        }

        // /npc list
        if (sub.equals("list")) {
            p.sendMessage(ChatUtil.color("&8&m----------&6&l ACTIVE NPCS &8&m----------"));
            Collection<CustomNPC> all = manager.getAllNPCs();
            if (all.isEmpty()) {
                p.sendMessage(ChatUtil.color(" &8» &7No NPCs created yet."));
                return true;
            }
            for (CustomNPC npc : all) {
                String world = npc.getLocation() != null && npc.getLocation().getWorld() != null
                        ? npc.getLocation().getWorld().getName() : "unknown";
                p.sendMessage(ChatUtil.color(" &8» &e" + npc.getId() + " &7(" + npc.getCommands().size()
                        + " cmds, " + world + ")"));
            }
            return true;
        }

        if (args.size() < 2) {
            sendHelp(p);
            return true;
        }

        String npcName = args.get(1);

        // /npc create <name>
// /npc create <name>
        if (sub.equals("create")) {
            String sanitized = NPCManager.sanitizeId(npcName);
            if (sanitized.isEmpty()) {
                p.sendMessage(ChatUtil.color("&6&lNPC &8» &cName cannot be empty after sanitization."));
                return true;
            }
            if (manager.getNPC(sanitized) != null) {
                p.sendMessage(ChatUtil.color("&6&lNPC &8» &cA NPC with this name already exists."));
                return true;
            }
            // Pass the raw display name — NPCManager handles sanitization internally
            manager.createNPC(npcName, p.getLocation());
            p.sendMessage(ChatUtil.color("&6&lNPC &8» &aCreated NPC '&f" + npcName + "&a' at your location."));
            return true;
        }

        CustomNPC npc = manager.getNPC(npcName);
        if (npc == null) {
            p.sendMessage(ChatUtil.color("&6&lNPC &8» &cCould not find NPC '&f" + npcName + "&c'."));
            return true;
        }

        // /npc delete <name>
        if (sub.equals("remove") || sub.equals("delete")) {
            manager.removeNPC(npcName);
            p.sendMessage(ChatUtil.color("&6&lNPC &8» &cSuccessfully deleted NPC '&f" + npcName + "&c'."));
            return true;
        }

        // /npc move <name>
        if (sub.equals("move")) {
            if (manager.moveNPC(npcName, p.getLocation())) {
                p.sendMessage(ChatUtil.color("&6&lNPC &8» &aMoved '&f" + npcName + "&a' to your location."));
            } else {
                p.sendMessage(ChatUtil.color("&6&lNPC &8» &cFailed to move NPC."));
            }
            return true;
        }

        // /npc setskin <name> <username>
        if (sub.equals("setskin")) {
            if (args.size() < 3) {
                p.sendMessage(ChatUtil.color("&cUsage: /npc setskin <name> <username>"));
                return true;
            }
            p.sendMessage(ChatUtil.color("&6&lNPC &8» &7Fetching skin for &f" + args.get(2) + "&7..."));
            plugin.getNPCManager().updateSkinAsync(npc, args.get(2), p);
            return true;
        }

        // /npc setsubtitle <name> <text>
        if (sub.equals("setsubtitle")) {
            if (args.size() < 3) {
                p.sendMessage(ChatUtil.color("&cUsage: /npc setsubtitle <name> <text> | Use 'none' to remove."));
                return true;
            }
            // Everything from index 2 onward joined (supports multi-word subtitles too)
            String subtitle = String.join(" ", args.subList(2, args.size())).trim();

            if (subtitle.equalsIgnoreCase("none")) {
                npc.setSubtitle(null);
                manager.saveData();
                manager.refreshSubtitle(npc);
                manager.refreshNameTag(npc); // keep vertical spacing correct after removing subtitle
                p.sendMessage(ChatUtil.color("&6&lNPC &8» &aSubtitle removed."));
            } else {
                npc.setSubtitle(subtitle);
                manager.saveData();
                manager.refreshSubtitle(npc);
                manager.refreshNameTag(npc); // keep vertical spacing correct after adding subtitle
                p.sendMessage(ChatUtil.color("&6&lNPC &8» &aSubtitle set to: &f" + ChatUtil.color(subtitle)));
            }
            return true;
        }

        // /npc add <name> command <cmd>
        // /npc add <name> cooldown <sec>
        if (sub.equals("add")) {
            if (args.size() < 4) {
                sendHelp(p);
                return true;
            }
            String type = args.get(2).toLowerCase();

            if (type.equals("command")) {
                String command = String.join(" ", args.subList(3, args.size()));
                npc.addCommand(command.trim());
                manager.saveData();
                p.sendMessage(ChatUtil.color("&6&lNPC &8» &aAdded command to NPC."));
            } else if (type.equals("cooldown")) {
                try {
                    int cd = Integer.parseInt(args.get(3));
                    npc.setCooldown(cd);
                    manager.saveData();
                    p.sendMessage(ChatUtil.color("&6&lNPC &8» &aSet interaction cooldown to &f" + cd + " &aseconds."));
                } catch (NumberFormatException e) {
                    p.sendMessage(ChatUtil.color("&cInvalid number."));
                }
            } else {
                p.sendMessage(ChatUtil.color("&cUsage: /npc add <npcId> command <cmd> | /npc add <npcId> cooldown <sec>"));
            }
            return true;
        }

        // /npc commands <name>
        if (sub.equals("commands")) {
            List<String> commands = npc.getCommands();
            p.sendMessage(ChatUtil.color("&8&m----------&6&l NPC COMMANDS &8&m----------"));
            if (commands.isEmpty()) {
                p.sendMessage(ChatUtil.color(" &8» &7No commands set for &f" + npc.getId() + "&7."));
                return true;
            }
            for (int i = 0; i < commands.size(); i++) {
                p.sendMessage(ChatUtil.color(" &8" + (i + 1) + ". &f" + commands.get(i)));
            }
            return true;
        }

        // /npc delcmd <name> <index>
        if (sub.equals("delcmd")) {
            if (args.size() < 3) {
                p.sendMessage(ChatUtil.color("&cUsage: /npc delcmd <npcId> <index>"));
                return true;
            }
            int index;
            try {
                index = Integer.parseInt(args.get(2));
            } catch (NumberFormatException ex) {
                p.sendMessage(ChatUtil.color("&cIndex must be a number."));
                return true;
            }
            if (index < 1 || index > npc.getCommands().size()) {
                p.sendMessage(ChatUtil.color("&cInvalid index. Use /npc commands " + npc.getId()));
                return true;
            }
            String removed = npc.getCommands().remove(index - 1);
            manager.saveData();
            p.sendMessage(ChatUtil.color("&6&lNPC &8» &aRemoved command &f" + removed));
            return true;
        }

        sendHelp(p);
        return true;
    }

    private void sendHelp(Player p) {
        p.sendMessage(ChatUtil.color("&8&m----------&6&l NPC MANAGEMENT &8&m----------"));
        p.sendMessage(ChatUtil.color(" &6/npc list &8- &7View all active NPCs"));
        p.sendMessage(ChatUtil.color(" &6/npc create \"<name>\" &8- &7Spawn an NPC (use quotes for spaces)"));
        p.sendMessage(ChatUtil.color(" &6/npc delete \"<name>\" &8- &7Delete an NPC permanently"));
        p.sendMessage(ChatUtil.color(" &6/npc move \"<name>\" &8- &7Move an NPC to your position"));
        p.sendMessage(ChatUtil.color(" &6/npc setskin \"<name>\" <username> &8- &7Apply a player's skin"));
        p.sendMessage(ChatUtil.color(" &6/npc setsubtitle \"<name>\" <text> &8- &7Set subtitle under NPC name"));
        p.sendMessage(ChatUtil.color(" &6/npc add \"<name>\" command <cmd> &8- &7Add a command on click"));
        p.sendMessage(ChatUtil.color(" &6/npc commands \"<name>\" &8- &7List click commands for this NPC"));
        p.sendMessage(ChatUtil.color(" &6/npc delcmd \"<name>\" <index> &8- &7Delete one command by index"));
        p.sendMessage(ChatUtil.color(" &6/npc add \"<name>\" cooldown <sec> &8- &7Set click cooldown"));
        p.sendMessage(ChatUtil.color(" &6/npc clantop <spawn|move|remove|refresh> &8- &7Manage top-3 team podium NPCs"));
        p.sendMessage(ChatUtil.color(" &6/npc top <spawn|move|remove|refresh> <" + StatsTopNPCManager.boardList() + "> &8- &7Place #1 stat NPCs"));
        p.sendMessage(ChatUtil.color("&8&m---------------------------------------"));
    }

    private void handleStatsTop(Player p, List<String> args) {
        if (args.size() < 2) {
            sendStatsTopUsage(p);
            return;
        }
        String action = args.get(1).toLowerCase();
        if (action.equals("refresh")) {
            plugin.getStatsTopNPCManager().refreshNow();
            p.sendMessage(ChatUtil.color("&6&lNPC &8» &aRefreshed #1 stat NPCs."));
            return;
        }
        if (action.equals("spawn") || action.equals("move")) {
            if (args.size() < 3) {
                p.sendMessage(ChatUtil.color("&cUsage: /npc top " + action + " <" + StatsTopNPCManager.boardList() + ">"));
                return;
            }
            StatsTopNPCManager.Board board = StatsTopNPCManager.parseBoard(args.get(2));
            if (board == null) {
                p.sendMessage(ChatUtil.color("&cBoard must be " + StatsTopNPCManager.boardList().replace("|", ", ") + "."));
                return;
            }
            if (action.equals("spawn")) plugin.getStatsTopNPCManager().spawnOne(p, board);
            else plugin.getStatsTopNPCManager().moveOne(p, board);
            return;
        }
        if (action.equals("remove")) {
            StatsTopNPCManager.Board board = null;
            if (args.size() >= 3) {
                board = StatsTopNPCManager.parseBoard(args.get(2));
                if (board == null) {
                    p.sendMessage(ChatUtil.color("&cBoard must be " + StatsTopNPCManager.boardList().replace("|", ", ")
                            + " (or omit to remove all)."));
                    return;
                }
            }
            plugin.getStatsTopNPCManager().removeOne(p, board);
            return;
        }
        sendStatsTopUsage(p);
    }

    private void sendStatsTopUsage(Player p) {
        p.sendMessage(ChatUtil.color("&cUsage: /npc top <spawn|move|remove|refresh> [" + StatsTopNPCManager.boardList() + "]"));
        p.sendMessage(ChatUtil.color("  &8» &7Stand where you want the NPC, then &f/npc top spawn kills&7."));
        p.sendMessage(ChatUtil.color("  &8» &7Also &fks&7, &ffishing&7, &fplaytime&7, &fkdr&7, &ftarget&7, &fsilvermite&7."));
        p.sendMessage(ChatUtil.color("  &8» &7Looks at whoever is #1. remove [board] removes that NPC, or all if omitted."));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!(sender instanceof Player) || !sender.hasPermission("apex.admin")) return Collections.emptyList();

        if (args.length == 1) {
            return StringUtil.copyPartialMatches(args[0],
                    Arrays.asList("list", "create", "delete", "remove", "move", "setskin", "setsubtitle", "add", "commands", "delcmd", "clantop", "top"),
                    new ArrayList<>());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("top")) {
            return StringUtil.copyPartialMatches(args[1],
                    Arrays.asList("spawn", "move", "remove", "refresh"),
                    new ArrayList<>());
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("top")
                && (args[1].equalsIgnoreCase("spawn") || args[1].equalsIgnoreCase("move") || args[1].equalsIgnoreCase("remove"))) {
            return StringUtil.copyPartialMatches(args[2],
                    Arrays.asList("kills", "ks", "fishing", "playtime", "kdr", "target", "silvermite"),
                    new ArrayList<>());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("clantop")) {
            return StringUtil.copyPartialMatches(args[1],
                    Arrays.asList("spawn", "move", "remove", "refresh"),
                    new ArrayList<>());
        }

        // Tab complete NPC names — wrap with quotes if they contain spaces
        if (args.length == 2 && !args[0].equalsIgnoreCase("list") && !args[0].equalsIgnoreCase("create")
                && !args[0].equalsIgnoreCase("top") && !args[0].equalsIgnoreCase("clantop")) {
            List<String> names = new ArrayList<>();
            for (CustomNPC npc : plugin.getNPCManager().getAllNPCs()) {
                String id = npc.getId();
                names.add(id.contains(" ") ? "\"" + id + "\"" : id);
            }
            return StringUtil.copyPartialMatches(args[1], names, new ArrayList<>());
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("add")) {
            return StringUtil.copyPartialMatches(args[2],
                    Arrays.asList("command", "cooldown"),
                    new ArrayList<>());
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("delcmd")) {
            CustomNPC npc = plugin.getNPCManager().getNPC(args[1]);
            if (npc == null) return Collections.emptyList();
            List<String> indexes = new ArrayList<>();
            for (int i = 1; i <= npc.getCommands().size(); i++) indexes.add(String.valueOf(i));
            return StringUtil.copyPartialMatches(args[2], indexes, new ArrayList<>());
        }

        return Collections.emptyList();
    }
}