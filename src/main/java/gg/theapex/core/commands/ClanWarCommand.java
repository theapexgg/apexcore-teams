package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.ClanWarAdminGUI;
import gg.theapex.core.managers.ClanWarFightManager;
import gg.theapex.core.managers.ClanWarManager;
import gg.theapex.core.managers.DuelKitManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * /clanwar  (aliases: /cw, /clanwars)
 *
 * Player commands:
 *   register <clanTag>   — submit clan for current season
 *   bracket              — view current round's bracket
 *   standings [limit]    — season leaderboard
 *   status               — full season snapshot
 *   ready [players...]   — leader locks fight slate
 *
 * Admin commands (apex.admin):
 *   open / seed / win / advance / pause / resume / forfeit / setprize / end / panel / reset
 *   kit / start / cancel / setspawn / setarena / arenainfo
 */
public class ClanWarCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = "§6§l⚔ TEAM WAR §8»";
    private static final String PERM   = "apex.admin";

    private final ApexCore plugin;

    public ClanWarCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        ClanWarManager cwm = plugin.getClanWarManager();
        ClanWarFightManager fights = cwm.getFights();

        if (args.length == 0) { sendHelp(sender, cwm); return true; }

        switch (args[0].toLowerCase()) {

            // ── PLAYER ────────────────────────────────────────────────────────

            case "register": {
                if (!(sender instanceof Player)) { sender.sendMessage("§cPlayers only."); return true; }
                Player p = (Player) sender;
                if (args.length < 2) { p.sendMessage(PREFIX + " §cUsage: /clanwar register <clanTag>"); return true; }
                String tag = args[1];
                gg.theapex.core.data.Clan clan = plugin.getClanManager().getClanByName(tag);
                if (clan == null) { p.sendMessage(PREFIX + " §cClan '§e" + tag + "§c' not found."); return true; }
                List<UUID> roster = new ArrayList<UUID>(clan.getMembers().keySet());
                cwm.registerClan(tag, roster, p);
                break;
            }

            case "standings":
            case "leaderboard":
            case "top": {
                int limit = 10;
                if (args.length > 1) { try { limit = Integer.parseInt(args[1]); } catch (NumberFormatException ignored) {} }
                cwm.sendLeaderboard(sender, limit);
                break;
            }

            case "bracket": {
                List<String[]> bracket = cwm.getBracket();
                if (bracket.isEmpty()) { sender.sendMessage(PREFIX + " §cNo bracket generated yet."); return true; }
                sender.sendMessage("§8§m                                          ");
                sender.sendMessage("  §6§l⚔  " + cwm.getSeasonName() + " §8— §eRound " + cwm.getCurrentRound() + " Bracket");
                sender.sendMessage("");
                for (int i = 0; i < bracket.size(); i++) {
                    String[] m = bracket.get(i);
                    sender.sendMessage("  §7Match " + (i + 1) + ":  §e§l" + m[0].toUpperCase() + "  §7vs  §6§l" + m[1].toUpperCase());
                }
                sender.sendMessage("");
                sender.sendMessage("  §7Prize: §f§l" + cwm.getPrizeInfo());
                sender.sendMessage("  §7Kit:    §f" + cwm.kitDisplayName());
                sender.sendMessage("  §7State:  §f" + cwm.getState().name() + "  §8|  §7Remaining: §f" + cwm.getRegisteredClans().size());
                sender.sendMessage("§8§m                                          ");
                break;
            }

            case "status": {
                sender.sendMessage("§8§m                                          ");
                sender.sendMessage("  §6§l⚔  Team War Status §8— §e" + cwm.getSeasonName());
                sender.sendMessage("  §7State:  §f" + cwm.getState().name()
                        + "  §8|  §7Format: §f" + cwm.getTeamSize() + "v" + cwm.getTeamSize()
                        + "  §8|  §7Round: §f" + cwm.getCurrentRound());
                sender.sendMessage("  §7Prize:  §f§l" + cwm.getPrizeInfo());
                sender.sendMessage("  §7Kit:    §f" + cwm.kitDisplayName());
                sender.sendMessage("  §7Registered §8(" + cwm.getRegisteredClans().size() + ")§7:");
                cwm.getRegisteredClans().keySet().forEach(t -> sender.sendMessage("    §8» §e" + t.toUpperCase()));
                if (!cwm.getBracket().isEmpty()) {
                    sender.sendMessage("  §7Pending Matches §8(" + cwm.getBracket().size() + ")§7:");
                    cwm.getBracket().forEach(m -> sender.sendMessage("    §8» §e" + m[0].toUpperCase() + " §7vs §e" + m[1].toUpperCase()));
                }
                sender.sendMessage("§8§m                                          ");
                break;
            }

            case "ready": {
                if (!(sender instanceof Player)) { sender.sendMessage("§cPlayers only."); return true; }
                String[] names = args.length > 1
                        ? Arrays.copyOfRange(args, 1, args.length)
                        : new String[0];
                cwm.setFightReady((Player) sender, names);
                break;
            }

            // ── ADMIN ─────────────────────────────────────────────────────────

            case "open": {
                if (!admin(sender)) return true;
                int size = 5;
                String name = "Season 1";
                String prize = "$100 PayPal Prize + 500 Team Points";
                if (args.length > 1) { try { size = Integer.parseInt(args[1]); } catch (NumberFormatException ignored) {} }
                if (args.length > 2) name  = args[2].replace("_", " ");
                if (args.length > 3) prize = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                cwm.openRegistration(size, name, prize, sender);
                break;
            }

            case "seed": {
                if (!admin(sender)) return true;
                cwm.seedBracket(sender);
                break;
            }

            case "win": {
                if (!admin(sender)) return true;
                if (args.length < 3) { sender.sendMessage(PREFIX + " §cUsage: /clanwar win <winner> <loser>"); return true; }
                cwm.reportMatchWin(args[1], args[2], sender);
                break;
            }

            case "start": {
                if (!admin(sender)) return true;
                if (args.length < 3) { sender.sendMessage(PREFIX + " §cUsage: /clanwar start <tagA> <tagB>"); return true; }
                fights.startMatch(sender, args[1], args[2]);
                break;
            }

            case "cancel": {
                if (!admin(sender)) return true;
                if (args.length >= 3) {
                    fights.cancelLive(sender, args[1], args[2]);
                } else {
                    fights.cancelLive(sender, null, null);
                }
                break;
            }

            case "kit": {
                if (!admin(sender)) return true;
                if (args.length < 2) {
                    sender.sendMessage(PREFIX + " §7Current kit: §f" + cwm.kitDisplayName());
                    sender.sendMessage(PREFIX + " §cUsage: /cw kit <own_items|kitId>");
                    return true;
                }
                cwm.setKit(args[1], sender);
                break;
            }

            case "setspawn": {
                if (!admin(sender)) return true;
                if (!(sender instanceof Player)) { sender.sendMessage(PREFIX + " §cIn-game only."); return true; }
                if (args.length < 3) {
                    sender.sendMessage(PREFIX + " §cUsage: /cw setspawn <arena> a|b|spec");
                    return true;
                }
                fights.setSpawn((Player) sender, args[1], args[2].toLowerCase());
                break;
            }

            case "setarena": {
                if (!admin(sender)) return true;
                if (!(sender instanceof Player)) { sender.sendMessage(PREFIX + " §cIn-game only."); return true; }
                if (args.length < 2) {
                    sender.sendMessage(PREFIX + " §cUsage: /cw setarena <arena> [region]");
                    return true;
                }
                String region = args.length > 2 ? args[2] : null;
                fights.setArenaRegion((Player) sender, args[1], region);
                break;
            }

            case "arenainfo": {
                if (!admin(sender)) return true;
                fights.sendArenaInfo(sender);
                break;
            }

            case "advance": {
                if (!admin(sender)) return true;
                cwm.advanceRound(sender);
                break;
            }

            case "pause": {
                if (!admin(sender)) return true;
                cwm.pause(sender);
                break;
            }

            case "resume": {
                if (!admin(sender)) return true;
                cwm.resume(sender);
                break;
            }

            case "forfeit": {
                if (!admin(sender)) return true;
                if (args.length < 2) { sender.sendMessage(PREFIX + " §cUsage: /clanwar forfeit <clanTag>"); return true; }
                cwm.forfeitClan(args[1], sender);
                break;
            }

            case "setprize": {
                if (!admin(sender)) return true;
                if (args.length < 2) { sender.sendMessage(PREFIX + " §cUsage: /clanwar setprize <text...>"); return true; }
                String newPrize = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                cwm.setPrizeInfo(newPrize);
                sender.sendMessage(PREFIX + " §7Prize updated to: §f§l" + newPrize);
                break;
            }

            case "end": {
                if (!admin(sender)) return true;
                String champ = args.length > 1 ? args[1] : null;
                cwm.endSeason(champ, sender);
                break;
            }

            case "panel": {
                if (!admin(sender)) return true;
                if (!(sender instanceof Player)) { sender.sendMessage(PREFIX + " §cIn-game only."); return true; }
                new ClanWarAdminGUI(plugin).open((Player) sender);
                break;
            }

            case "reset": {
                if (!admin(sender)) return true;
                cwm.openRegistration(5, "Season 1", "$100 PayPal Prize + 500 Team Points", sender);
                sender.sendMessage(PREFIX + " §7Season data wiped — fresh registration opened.");
                break;
            }

            default:
                sendHelp(sender, cwm);
                break;
        }
        return true;
    }

    private boolean admin(CommandSender s) {
        if (!s.hasPermission(PERM)) {
            s.sendMessage(PREFIX + " §cYou do not have permission.");
            return false;
        }
        return true;
    }

    private void sendHelp(CommandSender s, ClanWarManager cwm) {
        s.sendMessage("§8§m                                               ");
        s.sendMessage("  §6§l⚔  APEX TEAM WAR SERIES §8— §7Help");
        s.sendMessage("  §8» §7Season: §e" + cwm.getSeasonName() + "  §8| §7State: §f" + cwm.getState().name());
        s.sendMessage("  §8» §7Kit: §f" + cwm.kitDisplayName());
        s.sendMessage("");
        s.sendMessage("  §e/cw register <tag>       §8— §7Enter your team");
        s.sendMessage("  §e/cw ready [players...]   §8— §7Lock fight slate");
        s.sendMessage("  §e/cw bracket              §8— §7Current round matches");
        s.sendMessage("  §e/cw standings            §8— §7Season leaderboard");
        s.sendMessage("  §e/cw status               §8— §7Full info snapshot");
        if (s.hasPermission(PERM)) {
            s.sendMessage("");
            s.sendMessage("  §c§lSTAFF COMMANDS:");
            s.sendMessage("  §c/cw open [5|10] [name] [prize]  §8— §7Open registration");
            s.sendMessage("  §c/cw seed                         §8— §7Generate bracket");
            s.sendMessage("  §c/cw start <a> <b>                §8— §7Start arena fight");
            s.sendMessage("  §c/cw cancel [a] [b]               §8— §7Cancel live fight");
            s.sendMessage("  §c/cw kit <own_items|id>           §8— §7Season fight kit");
            s.sendMessage("  §c/cw setspawn <arena> a|b|spec    §8— §7Pad positions");
            s.sendMessage("  §c/cw setarena <arena> [region]    §8— §7Arena fence");
            s.sendMessage("  §c/cw arenainfo                    §8— §7List arenas");
            s.sendMessage("  §c/cw win <w> <l>                  §8— §7Staff override result");
            s.sendMessage("  §c/cw advance                      §8— §7Move to next round");
            s.sendMessage("  §c/cw pause / resume               §8— §7Pause / unpause");
            s.sendMessage("  §c/cw forfeit <clan>               §8— §7Remove / forfeit clan");
            s.sendMessage("  §c/cw setprize <text>              §8— §7Update prize line");
            s.sendMessage("  §c/cw end [champion]               §8— §7End season");
            s.sendMessage("  §c/cw panel                        §8— §7Open admin GUI panel");
        }
        s.sendMessage("§8§m                                               ");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        ClanWarManager cwm = plugin.getClanWarManager();
        if (args.length == 1) {
            List<String> subs = new ArrayList<String>(Arrays.asList(
                    "register", "ready", "bracket", "standings", "leaderboard", "top", "status"));
            if (sender.hasPermission(PERM)) {
                subs.addAll(Arrays.asList(
                        "open", "seed", "start", "cancel", "kit", "setspawn", "setarena", "arenainfo",
                        "win", "advance", "pause", "resume",
                        "forfeit", "setprize", "end", "panel", "reset"));
            }
            return filter(args[0], subs);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("register") || sub.equals("forfeit")) {
                List<String> out = new ArrayList<String>();
                String p = args[1].toLowerCase();
                for (gg.theapex.core.data.Clan c : plugin.getClanManager().getAllClans()) {
                    if (c.getName().toLowerCase().startsWith(p)) out.add(c.getName());
                }
                return out;
            }
            if (sub.equals("open")) {
                return filter(args[1], Arrays.asList("5", "10"));
            }
            if (sub.equals("kit")) {
                List<String> kits = new ArrayList<String>();
                kits.add(DuelKitManager.OWN_ITEMS_ID);
                if (plugin.getDuelKitManager() != null) {
                    kits.addAll(plugin.getDuelKitManager().getSelectableKitIds());
                }
                return filter(args[1], kits);
            }
            if (sub.equals("setspawn") || sub.equals("setarena")) {
                return filter(args[1], cwm.getFights().getArenaNames());
            }
            if (sub.equals("start") || sub.equals("cancel") || sub.equals("win")) {
                return filter(args[1], new ArrayList<String>(cwm.getRegisteredClans().keySet()));
            }
        }
        if (args.length == 3) {
            String sub = args[0].toLowerCase();
            if (sub.equals("setspawn")) {
                return filter(args[2], Arrays.asList("a", "b", "spec"));
            }
            if (sub.equals("start") || sub.equals("cancel") || sub.equals("win")) {
                return filter(args[2], new ArrayList<String>(cwm.getRegisteredClans().keySet()));
            }
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("ready") && sender instanceof Player) {
            List<String> out = new ArrayList<String>();
            String pfx = args[args.length - 1].toLowerCase();
            for (Player online : plugin.getServer().getOnlinePlayers()) {
                if (online.getName().toLowerCase().startsWith(pfx)) out.add(online.getName());
            }
            return out;
        }
        return Collections.emptyList();
    }

    private List<String> filter(String prefix, List<String> options) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (String o : options) {
            if (o.toLowerCase().startsWith(p)) out.add(o);
        }
        return out;
    }
}
