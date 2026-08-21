package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.hardpoint.HardpointEvent;
import gg.theapex.core.managers.HardpointManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * /hardpoint — admin-only command for the Hardpoint event system.
 *
 * Subcommands:
 *   start              — immediately start the event
 *   stop [reason]      — force-end active event
 *   status             — show active event state + leaderboard
 *   reload             — reload config values
 *   info               — print config summary (zones, schedule, durations)
 */
public class HardpointCommand implements CommandExecutor, TabCompleter {

    private static final String PERM   = "apex.admin";
    private static final String PREFIX = HardpointManager.PREFIX;

    private final ApexCore plugin;

    public HardpointCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        HardpointManager hm = plugin.getHardpointManager();

        // Public view: /hardpoint shows live top/leaderboard when active.
        if (args.length == 0) {
            if (!hm.isActive()) {
                sender.sendMessage(cc(PREFIX + "&7No event is live right now."));
                return true;
            }
            HardpointEvent ev = hm.getActiveEvent();
            if (ev == null || !ev.isActive()) {
                sender.sendMessage(cc(PREFIX + "&7No event is live right now."));
                return true;
            }
            String[] lines = ev.getScoreboardLines();
            sender.sendMessage(cc(PREFIX + "&7Live standings"));
            for (String line : lines) sender.sendMessage(cc(" " + line));
            return true;
        }

        // Admin actions require permission.
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(cc(PREFIX + "&cNo permission."));
            return true;
        }

        switch (args[0].toLowerCase()) {

            case "start": {
                hm.startEvent(sender);
                break;
            }

            case "stop": {
                String reason = args.length > 1
                        ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                        : "Stopped by " + sender.getName();
                hm.stopEvent(sender, reason);
                break;
            }

            case "status": {
                if (!hm.isActive()) {
                    sender.sendMessage(cc(PREFIX + "&7No event is live right now."));
                    return true;
                }
                HardpointEvent ev = hm.getActiveEvent();
                String[] lines = ev.getScoreboardLines();
                sender.sendMessage(cc(PREFIX + "&7Live status"));
                for (String line : lines) sender.sendMessage(cc(" " + line));
                break;
            }

            case "reload": {
                hm.reload();
                sender.sendMessage(cc(PREFIX + "&aHardpoint config reloaded."));
                break;
            }

            case "info": {
                sender.sendMessage(cc(PREFIX + "&7Config overview"));
                sender.sendMessage(cc(" &8» &7Zones &8(&f" + hm.getZonePool().size() + "&8)"));
                for (String zone : hm.getZonePool()) {
                    sender.sendMessage(cc("   &8• &e" + zone));
                }
                sender.sendMessage(cc(" &8» &7Event: &e" + hm.getEventDuration() + "s &8| &7Zone: &e" + hm.getZoneDuration()
                        + "s &8| &7Pts/s: &e" + hm.getPointsPerSecond() + " &8| &7Cap/zone: &e" + hm.getMaxPointsPerZone()));
                sender.sendMessage(cc(" &8» &7Schedule: &f" + String.join("&7, &f", hm.getScheduledTimes())));
                sender.sendMessage(cc(" &8» &7Rewards (&fonline members&7):"));
                sender.sendMessage(cc("   &6#1 &7" + hm.formatTierRewardSummary("first")));
                sender.sendMessage(cc("   &e#2 &7" + hm.formatTierRewardSummary("second")));
                sender.sendMessage(cc("   &f#3 &7" + hm.formatTierRewardSummary("third")));
                sender.sendMessage(cc("   &eMVP &7" + hm.formatTierRewardSummary("mvp")));
                break;
            }

            case "setup":
            case "editor": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage(cc(PREFIX + "&cPlayers only."));
                    return true;
                }
                plugin.getHardpointEditorGUI().open((Player) sender);
                break;
            }

            case "rewards": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage(cc(PREFIX + "&cPlayers only."));
                    return true;
                }
                plugin.getHardpointRewardsGUI().open((Player) sender, false);
                break;
            }

            case "schedule": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage(cc(PREFIX + "&cPlayers only."));
                    return true;
                }
                plugin.getHardpointEditorGUI().openSchedule((Player) sender);
                break;
            }

            default:
                sendHelp(sender);
                break;
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!sender.hasPermission(PERM)) return Collections.emptyList();
        if (args.length == 1) {
            return Arrays.asList("start", "stop", "status", "reload", "info", "editor", "rewards", "schedule");
        }
        return Collections.emptyList();
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage(cc(PREFIX + "&7Admin commands"));
        s.sendMessage(cc(" &e/hardpoint &8» &7Live leaderboard snapshot"));
        s.sendMessage(cc(" &e/hardpoint start &8» &7Start the live event"));
        s.sendMessage(cc(" &e/hardpoint stop [reason] &8» &7Force-end"));
        s.sendMessage(cc(" &e/hardpoint status &8» &7Live board snapshot"));
        s.sendMessage(cc(" &e/hardpoint reload &8» &7Reload &fconfig.yml"));
        s.sendMessage(cc(" &e/hardpoint info &8» &7Zone list + timings"));
        s.sendMessage(cc(" &e/hardpoint editor &8» &7Interactive editor"));
        s.sendMessage(cc(" &e/hardpoint rewards &8» &7Edit #1/#2/#3/MVP payouts"));
        s.sendMessage(cc(" &e/hardpoint schedule &8» &7Edit daily start times"));
        s.sendMessage(cc(" &8» &7Path: &fhardpoint.*"));
    }

    private static String cc(String s) { return ChatUtil.color(s); }
}

