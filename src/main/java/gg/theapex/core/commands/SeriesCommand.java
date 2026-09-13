package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.SeriesManager;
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

/**
 * /series — the team ladder. Player flow: queue / leave / ready / challenge /
 * accept / deny / slate / spec / top / forfeit. Staff (apex.series.admin):
 * pads, NPC, Sunday bracket, cooldowns, freeze, prize mode.
 */
public class SeriesCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN_PERM = "apex.series.admin";

    private final ApexCore plugin;

    public SeriesCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("In-game command.");
            return true;
        }
        Player p = (Player) sender;
        dispatch(plugin, p, args);
        return true;
    }

    /** Shared with /team series. */
    public static void dispatch(ApexCore plugin, Player p, String[] args) {
        SeriesManager sm = plugin.getSeriesManager();
        if (sm == null) {
            p.sendMessage(ChatUtil.channel("SERIES") + ChatUtil.color("&cSeries is not loaded."));
            return;
        }
        if (args.length == 0) {
            sm.openPanel(p);
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "queue":
                sm.queue(p);
                break;
            case "leave":
                sm.leaveQueue(p);
                break;
            case "ready":
                sm.ready(p);
                break;
            case "challenge":
                if (args.length < 2) {
                    sm.msg(p, "&cUsage: /series challenge <team>");
                    return;
                }
                sm.challenge(p, args[1]);
                break;
            case "accept":
                sm.accept(p);
                break;
            case "deny":
                sm.deny(p);
                break;
            case "slate":
                if (args.length < 2) {
                    sm.slateShow(p);
                } else if ("add".equalsIgnoreCase(args[1]) && args.length >= 3) {
                    sm.slateAdd(p, args[2]);
                } else if ("remove".equalsIgnoreCase(args[1]) && args.length >= 3) {
                    sm.slateRemove(p, args[2]);
                } else {
                    sm.msg(p, "&cUsage: /series slate [add|remove <player>]");
                }
                break;
            case "spec":
            case "spectate":
                if (sm.isOutsideSpec(p.getUniqueId())) {
                    sm.unspec(p);
                } else {
                    sm.spec(p);
                }
                break;
            case "top":
            case "board":
            case "standings":
                sm.sendTop(p);
                break;
            case "forfeit":
                sm.forfeitOwn(p);
                break;

            // ── Staff ───────────────────────────────────────────────────────
            case "setspawn":
                if (!checkAdmin(p, sm)) return;
                if (args.length < 2) {
                    sm.msg(p, "&cUsage: /series setspawn a|b|spec");
                    return;
                }
                sm.setSpawn(p, args[1].toLowerCase(Locale.ROOT));
                break;
            case "setarena":
                if (!checkAdmin(p, sm)) return;
                sm.setArenaRegion(p, args.length > 1 ? args[1] : null);
                break;
            case "setnpc":
                if (!checkAdmin(p, sm)) return;
                sm.setNpc(p);
                break;
            case "arenainfo":
                if (!checkAdmin(p, sm)) return;
                sm.sendArenaInfo(p);
                break;
            case "status":
                if (!checkAdmin(p, sm)) return;
                sm.sendStatus(p);
                break;
            case "seed":
                if (!checkAdmin(p, sm)) return;
                sm.seedSunday(p);
                break;
            case "start":
                if (!checkAdmin(p, sm)) return;
                if (args.length < 3) {
                    sm.msg(p, "&cUsage: /series start <teamA> <teamB> [final]");
                    return;
                }
                sm.startSundayMatch(p, args[1], args[2],
                        args.length > 3 && "final".equalsIgnoreCase(args[3]));
                break;
            case "win":
                if (!checkAdmin(p, sm)) return;
                if (args.length < 2) {
                    sm.msg(p, "&cUsage: /series win <team>");
                    return;
                }
                sm.staffWin(p, args[1]);
                break;
            case "cancel":
                if (!checkAdmin(p, sm)) return;
                sm.cancelLive(p);
                break;
            case "skip":
                if (!checkAdmin(p, sm)) return;
                sm.skipWeek(p);
                break;
            case "prize":
                if (!checkAdmin(p, sm)) return;
                if (args.length < 2) {
                    sm.msg(p, "&cUsage: /series prize auto|money|off");
                    return;
                }
                sm.setPrizeOverride(p, args[1]);
                break;
            case "resetcd":
                if (!checkAdmin(p, sm)) return;
                if (args.length < 2) {
                    sm.msg(p, "&cUsage: /series resetcd <team>");
                    return;
                }
                sm.resetCooldown(p, args[1]);
                break;
            case "freeze":
                if (!checkAdmin(p, sm)) return;
                sm.setFreeze(p, true);
                break;
            case "unfreeze":
                if (!checkAdmin(p, sm)) return;
                sm.setFreeze(p, false);
                break;
            case "forfeitteam":
                if (!checkAdmin(p, sm)) return;
                if (args.length < 2) {
                    sm.msg(p, "&cUsage: /series forfeitteam <team>");
                    return;
                }
                sm.staffForfeit(p, args[1]);
                break;
            case "pause":
                if (!checkAdmin(p, sm)) return;
                sm.pauseLive(p);
                break;
            case "resume":
                if (!checkAdmin(p, sm)) return;
                sm.resumeLive(p);
                break;
            case "next":
                if (!checkAdmin(p, sm)) return;
                sm.forceNextRound(p);
                break;
            case "restore":
                if (!checkAdmin(p, sm)) return;
                sm.restoreSnapshot(p, args.length > 1 ? args[1] : null);
                break;
            case "bracket":
                if (!checkAdmin(p, sm)) return;
                sm.sendBracket(p);
                break;
            case "advance":
                if (!checkAdmin(p, sm)) return;
                sm.advanceStandby(p, args.length > 1 ? args[1] : null);
                break;
            case "panel":
                if (!checkAdmin(p, sm)) return;
                sm.openHostPanel(p);
                break;
            default:
                sm.openPanel(p);
                break;
        }
    }

    private static boolean checkAdmin(Player p, SeriesManager sm) {
        if (p.hasPermission(ADMIN_PERM) || p.hasPermission("apex.admin")) return true;
        sm.msg(p, "&cNo permission.");
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            if (args.length == 2 && "slate".equalsIgnoreCase(args[0])) {
                return filter(Arrays.asList("add", "remove"), args[1]);
            }
            if (args.length == 2 && "prize".equalsIgnoreCase(args[0])) {
                return filter(Arrays.asList("auto", "money", "off"), args[1]);
            }
            if (args.length == 2 && "setspawn".equalsIgnoreCase(args[0])) {
                return filter(Arrays.asList("a", "b", "spec"), args[1]);
            }
            return Collections.emptyList();
        }
        List<String> subs = new ArrayList<String>(Arrays.asList(
                "queue", "leave", "ready", "challenge", "accept", "deny",
                "slate", "spec", "top", "forfeit"));
        if (sender.hasPermission(ADMIN_PERM) || sender.hasPermission("apex.admin")) {
            subs.addAll(Arrays.asList("setspawn", "setarena", "setnpc", "arenainfo", "status",
                    "seed", "start", "win", "cancel", "skip", "prize", "resetcd",
                    "freeze", "unfreeze", "forfeitteam",
                    "pause", "resume", "next", "restore", "bracket", "advance", "panel"));
        }
        return filter(subs, args[0]);
    }

    private static List<String> filter(List<String> options, String token) {
        List<String> out = new ArrayList<String>();
        String lower = token == null ? "" : token.toLowerCase(Locale.ROOT);
        for (String opt : options) {
            if (opt.startsWith(lower)) out.add(opt);
        }
        return out;
    }
}
