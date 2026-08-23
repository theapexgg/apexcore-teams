package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.hardpoint.HardpointEvent;
import gg.theapex.core.managers.HardpointManager;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * /hardpoint — public live snapshot; admin start/stop/reload/info.
 *
 * Subcommands:
 *   start              — immediately start the event
 *   stop [reason]      — force-end active event
 *   status             — show active event state + leaderboard
 *   reload             — reload config values
 *   info               — print config summary (zones, schedule, durations)
 */
public class HardpointCommand implements CommandExecutor, TabCompleter {

    private static final String PERM = "apex.admin";

    private final ApexCore plugin;

    public HardpointCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        HardpointManager hm = plugin.getHardpointManager();

        // Public view: /hardpoint shows live top/leaderboard when active.
        if (args.length == 0) {
            sendLiveSnapshot(sender, hm, "Live standings");
            return true;
        }

        // Admin actions require permission.
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(ApexTypography.channelLine("HARDPOINT", "&cNo permission."));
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
                sendLiveSnapshot(sender, hm, "Live status");
                break;
            }

            case "reload": {
                hm.reload();
                sender.sendMessage(ApexTypography.channelLine("HARDPOINT", "&aConfig reloaded."));
                break;
            }

            case "info": {
                sendInfo(sender, hm);
                break;
            }

            case "setup":
            case "editor": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ApexTypography.channelLine("HARDPOINT", "&cPlayers only."));
                    return true;
                }
                plugin.getHardpointEditorGUI().open((Player) sender);
                break;
            }

            case "rewards": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ApexTypography.channelLine("HARDPOINT", "&cPlayers only."));
                    return true;
                }
                plugin.getHardpointRewardsGUI().open((Player) sender, false);
                break;
            }

            case "schedule": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ApexTypography.channelLine("HARDPOINT", "&cPlayers only."));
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
            return Arrays.asList("start", "stop", "status", "reload", "info",
                    "setup", "editor", "rewards", "schedule");
        }
        return Collections.emptyList();
    }

    private void sendLiveSnapshot(CommandSender sender, HardpointManager hm, String title) {
        if (!hm.isActive()) {
            sender.sendMessage(ApexTypography.channelLine("HARDPOINT", "&7No event is live right now."));
            return;
        }
        HardpointEvent ev = hm.getActiveEvent();
        if (ev == null || !ev.isActive()) {
            sender.sendMessage(ApexTypography.channelLine("HARDPOINT", "&7No event is live right now."));
            return;
        }
        sender.sendMessage(ApexTypography.channelLine("HARDPOINT", "&7" + title));
        for (String line : ev.getScoreboardLines()) {
            sender.sendMessage(cc("  " + line));
        }
    }

    private void sendInfo(CommandSender sender, HardpointManager hm) {
        sender.sendMessage(ApexTypography.channelLine("HARDPOINT", "&7Config overview"));
        sender.sendMessage("  " + ApexTypography.meta("Zones", String.valueOf(hm.getZonePool().size())));
        for (String zone : hm.getZonePool()) {
            sender.sendMessage(cc("    &8- &e" + hm.getZoneDisplayName(zone)
                    + ApexTypography.SEP_META + "&7" + zone));
        }
        sender.sendMessage("  " + ApexTypography.meta("Event", "&e" + hm.getEventDuration() + "s"));
        sender.sendMessage("  " + ApexTypography.meta("Zone", "&e" + hm.getZoneDuration() + "s"));
        sender.sendMessage("  " + ApexTypography.meta("Points per second", "&e" + hm.getPointsPerSecond()));
        sender.sendMessage("  " + ApexTypography.meta("Cap per zone", "&e" + hm.getMaxPointsPerZone()));
        sender.sendMessage("  " + ApexTypography.meta("Schedule",
                hm.getScheduledTimes().isEmpty()
                        ? "&7None"
                        : "&f" + String.join("&7, &f", hm.getScheduledTimes())));
        sender.sendMessage(cc("  &7Rewards" + ApexTypography.SEP_META + "&fonline members"));
        sender.sendMessage(cc("    &6#1" + ApexTypography.SEP_META + "&7" + hm.formatTierRewardSummary("first")));
        sender.sendMessage(cc("    &e#2" + ApexTypography.SEP_META + "&7" + hm.formatTierRewardSummary("second")));
        sender.sendMessage(cc("    &f#3" + ApexTypography.SEP_META + "&7" + hm.formatTierRewardSummary("third")));
        sender.sendMessage(cc("    &eMVP" + ApexTypography.SEP_META + "&7" + hm.formatTierRewardSummary("mvp")));
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage(ApexTypography.channelLine("HARDPOINT", "&7Admin commands"));
        s.sendMessage(cc("  &e/hardpoint" + ApexTypography.SEP_META + "&7Live standings"));
        s.sendMessage(cc("  &e/hardpoint start" + ApexTypography.SEP_META + "&7Start the event"));
        s.sendMessage(cc("  &e/hardpoint stop [reason]" + ApexTypography.SEP_META + "&7Force-end"));
        s.sendMessage(cc("  &e/hardpoint status" + ApexTypography.SEP_META + "&7Live board"));
        s.sendMessage(cc("  &e/hardpoint reload" + ApexTypography.SEP_META + "&7Reload &fconfig.yml"));
        s.sendMessage(cc("  &e/hardpoint info" + ApexTypography.SEP_META + "&7Zones and timings"));
        s.sendMessage(cc("  &e/hardpoint editor" + ApexTypography.SEP_META + "&7Interactive editor"));
        s.sendMessage(cc("  &e/hardpoint rewards" + ApexTypography.SEP_META + "&7Edit #1/#2/#3/MVP payouts"));
        s.sendMessage(cc("  &e/hardpoint schedule" + ApexTypography.SEP_META + "&7Edit daily start times"));
        s.sendMessage("  " + ApexTypography.meta("Path", "hardpoint.*"));
    }

    private static String cc(String s) { return ChatUtil.color(s); }
}
