package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.AltsGUI;
import gg.theapex.core.managers.AltManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class AltsCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;
    private final AltsGUI altsGUI;

    public AltsCommand(ApexCore plugin, AltsGUI altsGUI) {
        this.plugin = plugin;
        this.altsGUI = altsGUI;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /alts <player>"));
            sender.sendMessage(ChatUtil.color("&cUsage: /alts audit <player> &7— rollup storage across linked accounts"));
            return true;
        }

        if (args[0].equalsIgnoreCase("audit")) {
            return handleAudit(sender, args);
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage("Console cannot use /alts — use /alts audit <player> instead.");
            return true;
        }

        Player staff = (Player) sender;
        if (!staff.hasPermission("apex.staff")) {
            staff.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        String targetName = args[0];
        staff.sendMessage(ChatUtil.color("&7Looking up IP history for &f" + targetName + "&7..."));

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            ResolvedTarget target = resolveTarget(targetName);
            if (target == null) {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (staff.isOnline()) {
                        staff.sendMessage(ChatUtil.color("&cPlayer &f" + targetName + " &cwas not found."));
                    }
                });
                return;
            }
            AltManager.AltReport report = plugin.getAltManager().lookup(target.uuid, target.name);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!staff.isOnline()) return;
                altsGUI.open(staff, report, AltsGUI.ViewMode.IPS, 1);
            });
        });
        return true;
    }

    private boolean handleAudit(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(ChatUtil.color("&cUsage: /alts audit <player>"));
            return true;
        }

        String targetName = args[1];
        ResolvedTarget target = resolveTarget(targetName);
        if (target == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer &f" + targetName + " &cwas not found."));
            return true;
        }

        plugin.getAltAuditManager().runAudit(target.uuid, target.name, sender, report -> {
            if (sender instanceof Player) {
                Player player = (Player) sender;
                if (player.isOnline()) {
                    plugin.getAltAuditGUI().open(player, report);
                }
            }
        });
        return true;
    }

    private ResolvedTarget resolveTarget(String targetName) {
        UUID stored = plugin.getPlayerDataManager().resolveStoredUuidByName(targetName);
        if (stored != null) {
            OfflinePlayer offline = Bukkit.getOfflinePlayer(stored);
            String name = offline.getName() != null ? offline.getName() : targetName;
            return new ResolvedTarget(stored, name);
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayer(targetName);
        if (offline.getName() != null) {
            return new ResolvedTarget(offline.getUniqueId(), offline.getName());
        }

        return null;
    }

    private static final class ResolvedTarget {
        private final UUID uuid;
        private final String name;

        private ResolvedTarget(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<String>();
            String p = args[0].toLowerCase();
            if ("audit".startsWith(p)) out.add("audit");
            for (Player pl : Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
            }
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("audit")) {
            List<String> out = new ArrayList<String>();
            String p = args[1].toLowerCase();
            for (Player pl : Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
            }
            return out;
        }
        return Collections.emptyList();
    }
}
