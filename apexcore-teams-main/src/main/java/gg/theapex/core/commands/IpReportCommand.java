package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.AltManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import java.util.List;

public class IpReportCommand implements CommandExecutor {

    private final ApexCore plugin;

    public IpReportCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (plugin.getMongoManager() == null || !plugin.getMongoManager().isConnected()) {
            sender.sendMessage(ChatUtil.color("&cAlt tracking requires MongoDB — not connected."));
            return true;
        }

        sender.sendMessage(ChatUtil.color("&7Scanning online players for known alts..."));

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<AltManager.OnlineAltHit> hits = plugin.getAltManager().scanOnlineForAlts();
            plugin.getServer().getScheduler().runTask(plugin, () -> printReport(sender, hits));
        });
        return true;
    }

    private void printReport(CommandSender sender, List<AltManager.OnlineAltHit> hits) {
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
        sender.sendMessage(ChatUtil.color("&c&lIP Report &8(&f" + hits.size() + " match" + (hits.size() == 1 ? "" : "es") + "&8)"));

        if (hits.isEmpty()) {
            sender.sendMessage(ChatUtil.color("&7No online players share an IP with known linked accounts."));
            sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
            return;
        }

        AltManager altManager = plugin.getAltManager();
        for (AltManager.OnlineAltHit hit : hits) {
            StringBuilder alts = new StringBuilder();
            int shown = 0;
            for (AltManager.LinkedAccount linked : hit.linkedAccounts) {
                if (shown >= 5) {
                    alts.append("&7, +").append(hit.linkedAccounts.size() - 5).append(" more");
                    break;
                }
                if (shown > 0) alts.append("&7, ");
                alts.append(linked.online ? "&a" : "&7").append(linked.name);
                shown++;
            }

            sender.sendMessage(ChatUtil.color(
                    "&f" + hit.name + " &8(&7" + hit.ip + "&8) &7— "
                            + hit.linkedAccounts.size() + " alt" + (hit.linkedAccounts.size() == 1 ? "" : "s")
                            + ": " + alts));
        }

        sender.sendMessage(ChatUtil.color("&7Use &f/alts <player> &7for full IP history."));
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------------"));
    }
}
