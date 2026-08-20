package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.TournamentSpectateGUI;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentMessages;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class TournamentCommand implements CommandExecutor {

    private static final Set<String> MODES = new HashSet<>(Arrays.asList(
            "1v1", "2v2", "3v3", "4v4", "5v5", "10v10"));

    private final ApexCore plugin;

    public TournamentCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;
        TournamentManager tm = plugin.getTournamentManager();

        if (args.length == 0) {
            sendHelp(p, tm);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {

            case "host": {
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                int size = 1;
                int argIdx = 1;
                if (args.length > 1 && MODES.contains(args[1].toLowerCase(Locale.ROOT))) {
                    size = parseMode(args[1]);
                    argIdx = 2;
                }
                String kitName = "gapple";
                String prizeKey = "default";
                if (args.length > argIdx) {
                    if (isKitArg(args[argIdx])) {
                        kitName = plugin.getDuelKitManager().resolveTournamentKitId(args[argIdx]);
                        if (args.length > argIdx + 1) prizeKey = args[argIdx + 1].toLowerCase(Locale.ROOT);
                    } else {
                        prizeKey = args[argIdx].toLowerCase(Locale.ROOT);
                    }
                }
                tm.hostTournament(size, prizeKey, kitName);
                TournamentMessages.send(p, "&aHosted &e" + size + "v" + size + " &7kit &f" + kitName + " &7prize &f" + prizeKey);
                break;
            }


            case "champion": {
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (args.length == 1 || args[1].equalsIgnoreCase("gui") || args[1].equalsIgnoreCase("open")) {
                    plugin.getTournamentSpecialGUIHandler().open(p);
                    return true;
                }
                String sub = args[1].toLowerCase(Locale.ROOT);
                if (sub.equals("start") || sub.equals("begin")) {
                    tm.startSpecialTournament(p);
                    return true;
                }
                if (sub.equals("resume")) {
                    tm.resumeSpecialTournament(p);
                    return true;
                }
                if (sub.equals("continue") || sub.equals("retry") || sub.equals("next")) {
                    tm.retrySpecialTournament(p);
                    return true;
                }
                if (sub.equals("check") || sub.equals("online")) {
                    tm.checkSpecialOnline(p);
                    return true;
                }
                if (sub.equals("confirm") || sub.equals("yes")) {
                    tm.confirmSpecialRefill(p);
                    return true;
                }
                if (sub.equals("refill") || sub.equals("sub") || sub.equals("substitute")) {
                    if (args.length < 4) {
                        TournamentMessages.error(p, "Usage: /t champion refill <team> <username>");
                        return true;
                    }
                    int teamIndex = parseInt(args[2], -1);
                    tm.addSpecialTeamRefill(p, teamIndex, args[3], false);
                    return true;
                }
                if (sub.equals("removerefill") || sub.equals("delrefill") || sub.equals("unrefill")) {
                    if (args.length < 4) {
                        TournamentMessages.error(p, "Usage: /t champion removerefill <team> <username>");
                        return true;
                    }
                    int teamIndex = parseInt(args[2], -1);
                    tm.removeSpecialTeamRefill(p, teamIndex, args[3]);
                    return true;
                }
                if (sub.equals("status") || sub.equals("list")) {
                    sendSpecialStatus(p, tm);
                    return true;
                }
                if (sub.equals("clear")) {
                    if (args.length < 3) {
                        TournamentMessages.error(p, "Usage: /t champion clear <1-16>");
                        return true;
                    }
                    int teamIndex = parseInt(args[2], -1);
                    if (teamIndex < 1 || teamIndex > tm.getSpecialTeamCount()) {
                        TournamentMessages.error(p, "Team must be between 1 and " + tm.getSpecialTeamCount() + ".");
                        return true;
                    }
                    tm.clearSpecialTeam(teamIndex);
                    TournamentMessages.send(p, "&cCleared &fTeam " + teamIndex + "&c.");
                    return true;
                }
                if (sub.equals("team") || sub.equals("setteam")) {
                    if (args.length < 3 + tm.getSpecialTeamSize()) {
                        TournamentMessages.error(p, "Usage: /t champion team <1-16> <ign1> <ign2> <ign3>");
                        return true;
                    }
                    int teamIndex = parseInt(args[2], -1);
                    if (teamIndex < 1 || teamIndex > tm.getSpecialTeamCount()) {
                        TournamentMessages.error(p, "Team must be between 1 and " + tm.getSpecialTeamCount() + ".");
                        return true;
                    }
                    List<String> names = new ArrayList<>();
                    for (int i = 0; i < tm.getSpecialTeamSize(); i++) {
                        String ign = args[3 + i];
                        if (!TournamentManager.isValidSpecialIgn(ign)) {
                            TournamentMessages.error(p, "Invalid IGN: " + ign);
                            return true;
                        }
                        names.add(ign);
                    }
                    tm.setSpecialTeamMembers(teamIndex, names);
                    TournamentMessages.send(p, "&aUpdated &fTeam " + teamIndex + "&a: &f" + join(names));
                    return true;
                }
                TournamentMessages.error(p, "Usage: /t champion [gui|start|resume|continue|check|status|team|refill|removerefill|confirm|clear]");
                break;
            }

            case "start":
            case "begin":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                tm.startBrackets();
                break;

            case "stop":
            case "end":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                tm.cancelTournament();
                break;

            case "setarena": {
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (args.length < 3) {
                    TournamentMessages.error(p, "Usage: /t setarena <name> <pos1|pos2>");
                    return true;
                }
                String arenaName = args[1].toLowerCase(Locale.ROOT);
                String pointType = args[2].toLowerCase(Locale.ROOT);
                if (!pointType.equals("pos1") && !pointType.equals("pos2")) {
                    TournamentMessages.error(p, "Use pos1 or pos2.");
                    return true;
                }
                plugin.getConfig().set("tournament.arenas." + arenaName + "." + pointType, serializeLocation(p.getLocation()));
                plugin.saveConfig();
                tm.loadArenas();
                TournamentMessages.send(p, "&aSet &f" + pointType + " &afor &f" + arenaName);
                break;
            }

            case "delarena":
            case "removearena":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (args.length < 2) {
                    TournamentMessages.error(p, "Usage: /t delarena <name>");
                    return true;
                }
                tm.deleteArena(args[1], p);
                break;

            case "arenas":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                plugin.getTournamentArenaGUIHandler().open(p);
                break;

            case "yes":
            case "confirmarena":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (!plugin.getTournamentArenaGUIHandler().confirmPendingDelete(p)) {
                    if (!plugin.getTournamentKitEditorGUIHandler().confirmPendingDelete(p)) {
                        plugin.getTournamentPrizeEditorGUIHandler().confirmPendingDelete(p);
                    }
                }
                break;

            case "cancel":
            case "cancelarena":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (plugin.getTournamentKitEditorGUIHandler().cancelPendingAction(p)) {
                    break;
                }
                if (plugin.getTournamentPrizeEditorGUIHandler().cancelPendingAction(p)) {
                    break;
                }
                if (plugin.getTournamentArenaGUIHandler().hasPendingAction(p.getUniqueId())) {
                    plugin.getTournamentArenaGUIHandler().cancelPendingDelete(p);
                    break;
                }
                if (args[0].equalsIgnoreCase("cancel")) {
                    tm.cancelTournament();
                } else {
                    TournamentMessages.send(p, "&7Nothing to cancel.");
                }
                break;

            case "prizes":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                plugin.getTournamentPrizeEditorGUIHandler().openList(p);
                break;

            case "setlobby":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                tm.setLobby(p.getLocation());
                TournamentMessages.send(p, "&aTournament lobby set to your location.");
                break;

            case "invite": {
                if (args.length < 2) {
                    TournamentMessages.error(p, "Usage: /t invite <player>");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null) {
                    TournamentMessages.error(p, "Player not found.");
                    return true;
                }
                tm.inviteTeammate(p, target);
                break;
            }

            case "accept":
                tm.acceptInvite(p);
                break;

            case "deny":
                tm.denyInvite(p);
                break;

            case "kits":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                plugin.getTournamentKitEditorGUIHandler().openList(p);
                break;

            case "restore": {
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (args.length < 2) {
                    TournamentMessages.error(p, "Usage: /t restore <player>");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null) {
                    TournamentMessages.error(p, "Player not found.");
                    return true;
                }
                tm.restoreFromBackup(target, p);
                break;
            }

            case "join":
                if (args.length > 1 && !tm.is1v1Mode()) {
                    TournamentMessages.error(p, "You need an invite. Use &f/t accept &7after &f/t invite&7.");
                    break;
                }
                tm.requestTeam(p, null);
                break;

            case "leave":
            case "quit":
                if (tm.isMatchSpectator(p)) {
                    tm.leaveTournament(p);
                } else if (tm.isSpectator(p)) {
                    tm.removeSpectator(p);
                } else {
                    tm.leaveTournament(p);
                }
                break;

            case "status":
            case "info":
                tm.sendStatus(p);
                break;

            case "list":
            case "teams":
                tm.sendTeamList(p);
                break;

            case "spectate":
            case "spec": {
                if (args.length > 1 && args[1].equalsIgnoreCase("leave")) {
                    tm.removeSpectator(p);
                    break;
                }
                if (tm.isSpectator(p)) {
                    tm.removeSpectator(p);
                    break;
                }
                if (!tm.getActiveMatches().isEmpty()) {
                    new TournamentSpectateGUI(plugin).open(p);
                } else {
                    tm.setSpectator(p);
                }
                break;
            }

            default:
                sendHelp(p, tm);
                break;
        }
        return true;
    }

    private boolean isKitArg(String arg) {
        return plugin.getDuelKitManager().isValidTournamentKit(arg);
    }

    private static int parseMode(String mode) {
        switch (mode.toLowerCase(Locale.ROOT)) {
            case "2v2": return 2;
            case "3v3": return 3;
            case "4v4": return 4;
            case "5v5": return 5;
            case "10v10": return 10;
            default: return 1;
        }
    }

    private void sendHelp(Player p, TournamentManager tm) {
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        p.sendMessage(ChatUtil.color("  &6&lTOURNAMENT"));
        if (tm.isActive()) {
            p.sendMessage(ChatUtil.color("  &7Active: &e" + tm.getModeString()
                    + " &8| &7Kit: &f" + tm.getActiveKitName()
                    + " &8| &7Prize: &f" + tm.getActivePrizeKey()));
            p.sendMessage(ChatUtil.color(" "));
        }
        p.sendMessage(ChatUtil.color("  &e/t join &8— &71v1 register or create team (captain)"));
        p.sendMessage(ChatUtil.color("  &e/t invite <player> &8— &7Captain invites teammate"));
        p.sendMessage(ChatUtil.color("  &e/t accept &8| &e/t deny &8— &7Respond to invite"));
        p.sendMessage(ChatUtil.color("  &e/t leave &8— &7Leave registration or stop spectating"));
        p.sendMessage(ChatUtil.color("  &e/t spectate &8— &7Watch a match (&7run again or &f/t leave &7to exit&7)"));
        p.sendMessage(ChatUtil.color("  &e/t teams &8| &e/t status"));
        if (p.hasPermission("apex.admin")) {
            p.sendMessage(ChatUtil.color(" "));
            p.sendMessage(ChatUtil.color("  &c&lSTAFF"));
            p.sendMessage(ChatUtil.color("  &c/t host [mode] [kit] [prize]"));
            p.sendMessage(ChatUtil.color("  &c/t start &8| &c/t cancel"));
            p.sendMessage(ChatUtil.color("  &c/t champion &8— &7APEX x PURE Team Fight Championship"));
            p.sendMessage(ChatUtil.color("  &c/t champion start &8| &c/t champion check &8| &c/t champion continue"));
            p.sendMessage(ChatUtil.color("  &c/t champion team <#> <ign1> <ign2> <ign3>"));
            p.sendMessage(ChatUtil.color("  &c/t champion refill <#> <ign> &8| &c/t champion confirm"));
            p.sendMessage(ChatUtil.color("  &c/t arenas &8| &c/t delarena <name>"));
            p.sendMessage(ChatUtil.color("  &c/t yes &8| &c/t cancel &8— &7confirm GUI deletes"));
            p.sendMessage(ChatUtil.color("  &c/t kits &8— &7kit editor &8| &c/t prizes"));
            p.sendMessage(ChatUtil.color("  &c/t setlobby &8— &7set waiting lobby"));
            p.sendMessage(ChatUtil.color("  &c/t restore <player>"));
        }
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }


    private void sendSpecialStatus(Player p, TournamentManager tm) {
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        p.sendMessage(ChatUtil.color("  &6&l" + tm.getSpecialDisplayName()));
        p.sendMessage(ChatUtil.color("  &7Format: &f16 teams &8| &f3v3 &8| &eBO3 weeks &8| &6BO5 final"));
        p.sendMessage(ChatUtil.color("  &7Ready: &a" + tm.countCompleteSpecialTeams() + "&7/&f" + tm.getSpecialTeamCount()
                + " &8| &7Kit: &f" + tm.getSpecialKitId() + " &8| &7Prize: &f" + tm.getSpecialPrizeKey()));
        p.sendMessage(ChatUtil.color("  &7Refills: &fmax " + tm.getSpecialMaxRefillsPerTeam() + " per team"
                + " &8| &7Real priority: " + (tm.isSpecialRealMemberPriorityEnabled() ? "&aenabled" : "&cdisabled")));
        for (int i = 1; i <= tm.getSpecialTeamCount(); i++) {
            List<String> members = tm.getSpecialTeamMemberNames(i);
            p.sendMessage(ChatUtil.color("  " + (tm.isSpecialTeamComplete(i) ? "&a✔" : "&c✖")
                    + " &eTeam " + i + " &8» &f" + join(members)
                    + " &8| &7Refills: &f" + tm.getSpecialTeamRefillSummary(i)));
        }
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    private static int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String join(List<String> values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) sb.append(", ");
            String value = values.get(i);
            sb.append(value == null || value.trim().isEmpty() ? "Empty" : value);
        }
        return sb.toString();
    }

    private String serializeLocation(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getX() + ":" + loc.getY() + ":" + loc.getZ()
                + ":" + loc.getYaw() + ":" + loc.getPitch();
    }
}
