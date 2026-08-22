package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bson.Document;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * /apexcore reload                    — re-read config.yml (nobody is kicked)
 * /apexcore manage                    — config GUI
 * /apexcore seasonarchive confirm     — write season_archives only (safe dry-run)
 * /apexcore seasonwebpreview on|off   — label live as S+1 so site can show archive + live
 * /apexcore seasonend                 — season finale GUI (or confirm for archive+wipe)
 * /apexcore seasonreset               — preview wipe
 * /apexcore seasonreset confirm       — wipe + leader re-seed (no archive — prefer seasonend)
 */
public class SeasonResetCommand implements CommandExecutor, TabCompleter {

    private static final String PERM = "apex.admin";

    private final ApexCore plugin;

    public SeasonResetCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length < 1) {
            sendUsage(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if ("reload".equals(sub)) {
            plugin.reloadConfig();
            sender.sendMessage(ChatUtil.color("&6&lAPEX &8» &aReloaded &fconfig.yml &afrom disk. Nobody was kicked."));
            sender.sendMessage(ChatUtil.color("&7Mongo, Discord bind, and worlds still need a restart."));
            return true;
        }

        if ("manage".equals(sub) || "config".equals(sub)) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatUtil.color("&cPlayers only — use the GUI in-game."));
                return true;
            }
            if (plugin.getApexManageGUI() == null) {
                sender.sendMessage(ChatUtil.color("&cManage GUI unavailable."));
                return true;
            }
            plugin.getApexManageGUI().openMain((Player) sender);
            return true;
        }

        if ("seasonarchive".equals(sub) || "archive".equals(sub)) {
            if (args.length >= 2 && "confirm".equalsIgnoreCase(args[1])) {
                if (plugin.getSeasonArchiveManager() != null) {
                    plugin.getSeasonArchiveManager().executeArchiveOnly(sender);
                } else {
                    sender.sendMessage(ChatUtil.color("&cSeason archive manager unavailable."));
                }
                return true;
            }
            sender.sendMessage(ChatUtil.color("&e/apexcore seasonarchive confirm &8— &7Write &fseason_archives &7only (no wipe)"));
            sender.sendMessage(ChatUtil.color("&7Safe dry-run before Season 3. Live players/clans stay."));
            return true;
        }

        if ("seasonwebpreview".equals(sub) || "webpreview".equals(sub)) {
            if (plugin.getSeasonArchiveManager() == null) {
                sender.sendMessage(ChatUtil.color("&cSeason archive manager unavailable."));
                return true;
            }
            if (args.length >= 2 && "on".equalsIgnoreCase(args[1])) {
                plugin.getSeasonArchiveManager().enableWebPreview(sender);
                return true;
            }
            if (args.length >= 2 && "off".equalsIgnoreCase(args[1])) {
                plugin.getSeasonArchiveManager().disableWebPreview(sender);
                return true;
            }
            sender.sendMessage(ChatUtil.color("&e/apexcore seasonwebpreview on &8— &7API shows archive S{N} + live as S{N+1} (no wipe)"));
            sender.sendMessage(ChatUtil.color("&e/apexcore seasonwebpreview off &8— &7Restore API current season to config"));
            return true;
        }

        if ("seasonend".equals(sub) || "finale".equals(sub)) {
            if (args.length >= 2 && "confirm".equalsIgnoreCase(args[1])) {
                if (plugin.getSeasonArchiveManager() != null) {
                    plugin.getSeasonArchiveManager().executeArchiveAndReset(sender);
                } else {
                    sender.sendMessage(ChatUtil.color("&cSeason archive manager unavailable."));
                }
                return true;
            }
            if (sender instanceof Player && plugin.getSeasonFinaleGUI() != null) {
                plugin.getSeasonFinaleGUI().open((Player) sender);
                return true;
            }
            sender.sendMessage(ChatUtil.color("&e/apexcore seasonend confirm &8— &7Archive + wipe + leader re-seed"));
            sender.sendMessage(ChatUtil.color("&7This seals the current season to &fseason_archives&7, then starts Season N+1."));
            return true;
        }

        if (!"seasonreset".equals(sub)) {
            sendUsage(sender);
            return true;
        }

        if (args.length < 2 || !"confirm".equalsIgnoreCase(args[1])) {
            if (plugin.getSeasonResetManager() != null) {
                plugin.getSeasonResetManager().preview(sender);
            }
            return true;
        }

        if (plugin.getSeasonResetManager() == null) {
            sender.sendMessage(ChatUtil.color("&cSeason reset manager is unavailable."));
            return true;
        }

        List<Document> seeds = plugin.getClanManager() != null
                ? plugin.getClanManager().snapshotLeaderOnlyClanDocuments()
                : Collections.<Document>emptyList();
        sender.sendMessage(ChatUtil.color("&eNote: &7Prefer &f/apexcore seasonend confirm &7so the season is archived first."));
        plugin.getSeasonResetManager().execute(sender, seeds);
        return true;
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&e/apexcore reload &8— &7Re-read config.yml (players stay)"));
        sender.sendMessage(ChatUtil.color("&e/apexcore manage &8— &7Config GUI"));
        sender.sendMessage(ChatUtil.color("&e/apexcore seasonarchive confirm &8— &aArchive only (safe test)"));
        sender.sendMessage(ChatUtil.color("&e/apexcore seasonwebpreview on|off &8— &7Site S2+S3 preview without wipe"));
        sender.sendMessage(ChatUtil.color("&e/apexcore seasonend &8— &7Finale GUI &8/ &econfirm &8— &aArchive + wipe"));
        sender.sendMessage(ChatUtil.color("&e/apexcore seasonreset &8— &7Preview map/season wipe"));
        sender.sendMessage(ChatUtil.color("&e/apexcore seasonreset confirm &8— &cWipe + leader re-seed (no archive)"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERM)) return Collections.emptyList();

        List<String> out = new ArrayList<String>();
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            if ("reload".startsWith(p)) out.add("reload");
            if ("manage".startsWith(p)) out.add("manage");
            if ("config".startsWith(p)) out.add("config");
            if ("seasonarchive".startsWith(p)) out.add("seasonarchive");
            if ("archive".startsWith(p)) out.add("archive");
            if ("seasonwebpreview".startsWith(p)) out.add("seasonwebpreview");
            if ("webpreview".startsWith(p)) out.add("webpreview");
            if ("seasonend".startsWith(p)) out.add("seasonend");
            if ("finale".startsWith(p)) out.add("finale");
            if ("seasonreset".startsWith(p)) out.add("seasonreset");
            return out;
        }
        if (args.length == 2) {
            String head = args[0].toLowerCase(Locale.ROOT);
            String p = args[1].toLowerCase(Locale.ROOT);
            if ("seasonarchive".equals(head) || "archive".equals(head)
                    || "seasonend".equals(head) || "finale".equals(head)
                    || "seasonreset".equals(head)) {
                if ("confirm".startsWith(p)) out.add("confirm");
                return out;
            }
            if ("seasonwebpreview".equals(head) || "webpreview".equals(head)) {
                if ("on".startsWith(p)) out.add("on");
                if ("off".startsWith(p)) out.add("off");
                return out;
            }
        }
        return Collections.emptyList();
    }
}
