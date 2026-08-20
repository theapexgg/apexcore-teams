package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ReportManager;
import gg.theapex.core.managers.ReportManager.Report;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ReportCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    // Shared prefix for all command feedback — matches ReportManager.PREFIX style
    private static final String PREFIX = ReportManager.PREFIX;

    public ReportCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        ReportManager rm = plugin.getReportManager();

        // ── /reports — open staff queue GUI ─────────────────────────────────
        if (label.equalsIgnoreCase("reports")) {
            if (!(sender instanceof Player)) { sender.sendMessage("In-game only."); return true; }
            Player staff = (Player) sender;
            if (!staff.hasPermission("apex.staff")) {
                staff.sendMessage(PREFIX + "&cYou do not have access to the report panel.");
                return true;
            }
            plugin.getReportGUI().openStaffGUI(staff, 0);
            return true;
        }

        // ── /report ──────────────────────────────────────────────────────────
        if (label.equalsIgnoreCase("report")) {
            if (!(sender instanceof Player)) { sender.sendMessage("In-game only."); return true; }
            Player p = (Player) sender;

            // ── Staff sub-commands ────────────────────────────────────────────
            if (p.hasPermission("apex.staff") && args.length >= 1) {
                switch (args[0].toLowerCase()) {

                    case "resolve": {
                        if (args.length < 3) {
                            p.sendMessage(PREFIX + "&cUsage: &f/report resolve <id> <outcome>");
                            return true;
                        }
                        String outcome = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                        rm.resolveReport(p, args[1], outcome);
                        return true;
                    }

                    case "dismiss": {
                        if (args.length < 3) {
                            p.sendMessage(PREFIX + "&cUsage: &f/report dismiss <id> <reason>");
                            return true;
                        }
                        String reason = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                        rm.dismissReport(p, args[1], reason);
                        return true;
                    }

                    case "handle": {
                        if (args.length < 2) {
                            p.sendMessage(PREFIX + "&cUsage: &f/report handle <id>");
                            return true;
                        }
                        rm.handleReport(p, args[1]);
                        return true;
                    }

                    case "list": {
                        List<Report> open = rm.getOpenReports();
                        if (open.isEmpty()) {
                            sendBox(p, new String[]{
                                    "&6&lAPEX REPORTS &8• &a&lALL CLEAR",
                                    "",
                                    "  &7No open reports at this time.",
                                    "  &aGreat job keeping the realm clean!"
                            });
                            return true;
                        }
                        List<String> lines = new ArrayList<>();
                        lines.add("&6&lAPEX REPORTS &8• &c&l" + open.size() + " OPEN");
                        lines.add("");
                        for (Report r : open) {
                            boolean online = Bukkit.getPlayer(r.getTargetUUID()) != null;
                            lines.add("  &8#&c" + r.getId()
                                    + "  &c" + r.getTargetName()
                                    + " &8(" + (online ? "&a●" : "&8●") + "&8)"
                                    + "  &8» &e" + r.getType().getDisplay()
                                    + "  &8— &7" + r.getReporterName());
                        }
                        lines.add("");
                        lines.add("  &6&l➤ &7Use &f/reports &7to open the report panel");
                        sendBox(p, lines.toArray(new String[0]));
                        return true;
                    }
                }
            }

            // ── Player reporting flow ─────────────────────────────────────────
            if (args.length < 1) {
                p.sendMessage(PREFIX + "&cUsage: &f/report <player>");
                return true;
            }

            // Cooldown pre-check before opening GUI
            long remaining = rm.getRemainingCooldown(p.getUniqueId());
            if (remaining > 0) {
                p.sendMessage(PREFIX + "&cYou must wait &e" + remaining + "s &cbefore submitting another report.");
                return true;
            }

            Player target = Bukkit.getPlayer(args[0]);
            if (target == null || !target.isOnline()) {
                p.sendMessage(PREFIX + "&cPlayer &f" + args[0] + " &cis not online.");
                return true;
            }

            if (target.equals(p)) {
                p.sendMessage(PREFIX + "&cYou cannot report yourself. Nice try.");
                return true;
            }

            if (target.hasPermission("apex.staff")) {
                p.sendMessage(PREFIX + "&cStaff members cannot be reported through this system.");
                return true;
            }

            plugin.getReportGUI().openTypeSelect(p, target);
            return true;
        }

        return true;
    }

    /**
     * Prints a branded box message — consistent with APEX chat style.
     *
     * &8&m————————————————————————————
     *   [lines]
     * &8&m————————————————————————————
     */
    private void sendBox(Player p, String[] lines) {
        String bar = ChatUtil.color("&8&m————————————————————————————");
        p.sendMessage(bar);
        for (String line : lines) {
            p.sendMessage(ChatUtil.color(line));
        }
        p.sendMessage(bar);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd,
                                      String alias, String[] args) {
        List<String> completions = new ArrayList<>();
        if (!(sender instanceof Player)) return completions;
        Player p = (Player) sender;

        if (alias.equalsIgnoreCase("report")) {
            if (args.length == 1) {
                if (p.hasPermission("apex.staff")) {
                    completions.addAll(Arrays.asList("resolve", "dismiss", "handle", "list"));
                }
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (!online.equals(p)) completions.add(online.getName());
                }
            } else if (args.length == 2 && p.hasPermission("apex.staff")) {
                String sub = args[0].toLowerCase();
                if (sub.equals("resolve") || sub.equals("dismiss") || sub.equals("handle")) {
                    plugin.getReportManager().getActiveReports()
                            .forEach(r -> completions.add(r.getId()));
                }
            } else if (args.length >= 3 && p.hasPermission("apex.staff")) {
                if (args[0].equalsIgnoreCase("resolve")) {
                    completions.addAll(Arrays.asList(
                            "No action taken", "Player warned", "Player muted",
                            "Player banned", "Resolved — invalid report"
                    ));
                }
            }
        }

        return completions;
    }
}