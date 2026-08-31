package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.boss.BossDefinition;
import gg.theapex.core.boss.BossEvent;
import gg.theapex.core.gui.BossGUI;
import gg.theapex.core.gui.BossModuleEditorGUI;
import gg.theapex.core.managers.BossManager;
import gg.theapex.core.utils.ApexTypography;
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

/**
 * /boss — player hub by default; admin subs require apex.boss.admin (or apex.admin).
 */
public class BossCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN_PERM = "apex.boss.admin";
    private static final String PREFIX = BossManager.PREFIX;

    private final ApexCore plugin;

    public BossCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        BossManager bm = plugin.getBossManager();
        if (bm == null) {
            sender.sendMessage(PREFIX + cc("&cBoss system unavailable."));
            return true;
        }

        if (args.length == 0) {
            if (!(sender instanceof Player)) {
                sendAdminHelp(sender);
                return true;
            }
            if (plugin.getBossGUI() != null) {
                plugin.getBossGUI().open((Player) sender);
            } else {
                sendStatus(sender, bm);
            }
            return true;
        }

        String sub = args[0].toLowerCase();

        // Player-safe
        if (sub.equals("status") || sub.equals("info")) {
            sendStatus(sender, bm);
            return true;
        }
        if (sub.equals("tp") || sub.equals("teleport") || sub.equals("join")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(PREFIX + cc("&cPlayers only."));
                return true;
            }
            bm.teleportToActiveBoss((Player) sender);
            return true;
        }

        if (!isAdmin(sender)) {
            sender.sendMessage(PREFIX + cc("&cNo permission. Try &e/boss &7or &e/boss tp&c."));
            return true;
        }

        switch (sub) {
            case "edit":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(PREFIX + cc("&cIn-game only."));
                    return true;
                }
                if (plugin.getBossModuleEditorGUI() != null) {
                    plugin.getBossModuleEditorGUI().openHub((Player) sender);
                }
                break;

            case "spawn": {
                String id = args.length > 1 ? args[1] : null;
                if (id == null) {
                    sender.sendMessage(PREFIX + cc("&cUsage: /boss spawn <id>"));
                    return true;
                }
                bm.spawnBoss(sender, id, "manual/" + sender.getName());
                break;
            }

            case "stop": {
                String reason = args.length > 1
                        ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                        : "Stopped by " + sender.getName();
                bm.stopBoss(sender, reason);
                break;
            }

            case "setlocation": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage(PREFIX + cc("&cIn-game only."));
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(PREFIX + cc("&cUsage: /boss setlocation <id>"));
                    return true;
                }
                bm.setSpawnLocation(((Player) sender).getLocation(), args[1], sender);
                break;
            }

            case "reload":
                bm.reload();
                sender.sendMessage(PREFIX + cc("&aBoss config reloaded."));
                break;

            case "list":
                sender.sendMessage(ApexTypography.channelLine("BOSS", "&7Modules"));
                for (BossDefinition def : bm.getDefinitions()) {
                    sender.sendMessage(ChatUtil.color("  &e" + def.getId()
                            + ApexTypography.SEP_META + def.getRarity().colorTag + def.getRarity().name()
                            + ApexTypography.SEP_META + (def.isEnabled() ? "&aON" : "&cOFF")
                            + ApexTypography.SEP_META + "&f" + (int) def.getHealth() + " HP"
                            + ApexTypography.SEP_META + "&7" + def.getSpawns().size() + " pads"));
                }
                break;

            default:
                sendAdminHelp(sender);
                break;
        }
        return true;
    }

    private void sendStatus(CommandSender sender, BossManager bm) {
        if (!bm.isActive()) {
            sender.sendMessage(ApexTypography.channelLine("BOSS", "&7No active boss"));
            sender.sendMessage("  " + ApexTypography.meta("Next", bm.getNextBossSummary()));
            sender.sendMessage("  " + ApexTypography.meta("Hub", "&f/boss"));
            return;
        }
        BossEvent ev = bm.getActiveEvent();
        BossDefinition def = bm.getActiveDefinition();
        sender.sendMessage(ApexTypography.channelLine("BOSS", "&aActive"));
        sender.sendMessage("  " + ApexTypography.meta("Boss",
                def.getRarity().colorTag + def.getPlainName()));
        sender.sendMessage("  " + ApexTypography.meta("Phase", ev.getPhase().name()));
        sender.sendMessage("  " + ApexTypography.meta("Health", ev.getBossHpPercentRounded() + "%"));
        if (sender instanceof Player) {
            sender.sendMessage("  " + ev.getPlayerStatusLine((Player) sender));
        }
    }

    private void sendAdminHelp(CommandSender s) {
        s.sendMessage(ApexTypography.channelLine("BOSS", "&7Admin commands"));
        s.sendMessage(cc("  &e/boss" + ApexTypography.SEP_META + "&7Player hub"));
        s.sendMessage(cc("  &e/boss tp" + ApexTypography.SEP_META + "&7Teleport when live"));
        s.sendMessage(cc("  &e/boss edit" + ApexTypography.SEP_META + "&7Module editor"));
        s.sendMessage(cc("  &e/boss spawn <id>" + ApexTypography.SEP_META + "&7Spawn module"));
        s.sendMessage(cc("  &e/boss stop [reason]" + ApexTypography.SEP_META + "&7Force end (no rewards)"));
        s.sendMessage(cc("  &e/boss setlocation <id>" + ApexTypography.SEP_META + "&7Set/replace boss pad #1"));
        s.sendMessage(cc("  &e/boss list" + ApexTypography.SEP_META + "&7List modules"));
        s.sendMessage(cc("  &e/boss reload" + ApexTypography.SEP_META + "&7Reload config"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (args.length == 1) {
            List<String> base = new ArrayList<String>(Arrays.asList("status", "info", "tp", "teleport", "join"));
            if (isAdmin(sender)) {
                base.addAll(Arrays.asList("edit", "spawn", "stop", "setlocation", "reload", "list"));
            }
            return filter(base, args[0]);
        }
        if (!isAdmin(sender)) return Collections.emptyList();
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("spawn") || sub.equals("setlocation")) {
                return filter(plugin.getBossManager().getDefinitionIds(), args[1]);
            }
        }
        return Collections.emptyList();
    }

    private boolean isAdmin(CommandSender sender) {
        return sender.hasPermission(ADMIN_PERM) || sender.hasPermission("apex.admin");
    }

    private static List<String> filter(List<String> opts, String prefix) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (String o : opts) {
            if (o.toLowerCase().startsWith(p)) out.add(o);
        }
        return out;
    }

    private static String cc(String s) { return ChatUtil.color(s); }
}
