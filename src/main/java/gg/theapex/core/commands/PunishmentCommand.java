package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.gui.ActivePunishmentsGUI;
import gg.theapex.core.gui.HistoryGUI;
import gg.theapex.core.gui.PunishHubGUI;
import gg.theapex.core.gui.PunishmentGUI;
import gg.theapex.core.managers.PunishmentManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;

public class PunishmentCommand implements CommandExecutor {

    private final ApexCore              plugin;
    private final PunishmentManager     manager;
    private final HistoryGUI            historyGUI;
    private final PunishmentGUI         punishmentGUI;
    private final ActivePunishmentsGUI  activeGUI;
    private final PunishHubGUI          punishHubGUI;

    public PunishmentCommand(ApexCore plugin) {
        this.plugin        = plugin;
        this.manager       = plugin.getPunishmentManager();
        this.historyGUI    = new HistoryGUI(plugin);
        this.punishmentGUI = new PunishmentGUI(plugin);
        this.activeGUI     = new ActivePunishmentsGUI(plugin);
        this.punishHubGUI  = new PunishHubGUI(plugin, punishmentGUI, historyGUI);
    }

    public PunishmentGUI getPunishmentGUI() {
        return punishmentGUI;
    }

    public HistoryGUI getHistoryGUI() {
        return historyGUI;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();

        if (name.equals("history") || name.equals("staffhistory")) {
            return handleHistory(sender, args, name.equals("staffhistory"));
        }
        if (name.equals("punish")) {
            return handlePunishHub(sender, args);
        }
        if (name.equals("punishments") || name.equals("banlist") || name.equals("activelist")) {
            return handlePunishList(sender, args);
        }
        if (name.equals("blacklist")) {
            return handleBlacklist(sender, args);
        }
        if (name.equals("unblacklist")) {
            return handleUnblacklist(sender, args);
        }
        if (name.equals("ban")) {
            return handleBan(sender, args);
        }
        if (name.equals("mute")) {
            return handleMute(sender, args);
        }
        if (name.equals("kick")) {
            return handleKick(sender, args);
        }
        if (name.equals("warn")) {
            return handleWarn(sender, args);
        }
        if (name.equals("unban")) {
            return handleUnban(sender, args);
        }
        if (name.equals("unmute")) {
            return handleUnmute(sender, args);
        }
        return true;
    }

    private boolean handlePunishHub(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cConsole: use /ban, /mute, /kick, etc. directly."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /punish <player>"));
            return true;
        }
        Player staff = (Player) sender;
        String targetName = args[0];
        if (targetName.equalsIgnoreCase(staff.getName())) {
            staff.sendMessage(ChatUtil.color("&cYou cannot punish yourself."));
            return true;
        }
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
            String resolved = target.getName() != null ? target.getName() : targetName;
            plugin.getServer().getScheduler().runTask(plugin, () ->
                    punishHubGUI.open(staff, resolved, target.getUniqueId()));
        });
        return true;
    }

    private boolean handleHistory(CommandSender sender, String[] args, boolean staffView) {
        if (!sender.hasPermission("apex.punish.history") && !sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage("Console: use /punishments for active punishments.");
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /" + (staffView ? "staffhistory" : "history") + " <player>"));
            return true;
        }
        Player p = (Player) sender;
        String targetName = args[0];
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
            plugin.getServer().getScheduler().runTask(plugin, () ->
                    historyGUI.openMainMenu(p, target.getName(), target.getUniqueId(), staffView));
        });
        return true;
    }

    private boolean handlePunishList(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.history") && !sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        Punishment.Type filter = null;
        if (args.length >= 1) {
            try {
                filter = Punishment.Type.valueOf(args[0].toUpperCase());
            } catch (IllegalArgumentException e) {
                sender.sendMessage(ChatUtil.color("&cUnknown type. Use: BAN, MUTE, BLACKLIST"));
                return true;
            }
            if (filter != Punishment.Type.BAN
                    && filter != Punishment.Type.MUTE
                    && filter != Punishment.Type.BLACKLIST) {
                sender.sendMessage(ChatUtil.color("&cFilter must be BAN, MUTE, or BLACKLIST."));
                return true;
            }
        }

        if (!(sender instanceof Player)) {
            final Punishment.Type filterFinal = filter;
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, new Runnable() {
                @Override
                public void run() {
                    List<Punishment> active = manager.listNetworkAwareActives(filterFinal);
                    sender.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                    sender.sendMessage(ChatUtil.color("&6Active punishments &7("
                            + (filterFinal == null ? "ALL" : filterFinal.name()) + "&7): &f" + active.size()));
                    int shown = 0;
                    for (Punishment p : active) {
                        if (shown++ >= 50) {
                            sender.sendMessage(ChatUtil.color("&7... and &f" + (active.size() - 50) + " &7more"));
                            break;
                        }
                        String left = p.isPermanent() ? "perm"
                                : manager.formatDuration(manager.getRemainingMs(p));
                        sender.sendMessage(ChatUtil.color("&e" + p.getTargetName()
                                + " &8» &c" + p.getType().name()
                                + " &7" + left
                                + " &8— &f" + p.getReason()));
                    }
                    sender.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                }
            });
            return true;
        }

        activeGUI.open((Player) sender, filter, 1);
        return true;
    }

    private boolean handleBlacklist(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.use") && !sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /blacklist <player> [reason]"));
            return true;
        }
        String targetName = args[0];
        String reason = args.length > 1
                ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                : "Blacklisted by staff";
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
            String resolved = target.getName() != null ? target.getName() : targetName;
            plugin.getServer().getScheduler().runTask(plugin, () ->
                    manager.issuePunishment(resolved, target.getUniqueId(),
                            sender, Punishment.Type.BLACKLIST, reason));
        });
        return true;
    }

    private boolean handleUnblacklist(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.revoke")
                && !sender.hasPermission("apex.staff")
                && !sender.hasPermission("networkcore.punishment.unblacklist")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /unblacklist <player> [-f]"));
            return true;
        }
        boolean falseRevoke = args.length >= 2 && args[1].equalsIgnoreCase("-f");
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
            plugin.getServer().getScheduler().runTask(plugin, () ->
                    manager.revokePunishment(sender, args[0],
                            target.getUniqueId(), Punishment.Type.BLACKLIST, !falseRevoke));
        });
        return true;
    }

    private boolean handleBan(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.use") && !sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /ban <player>"));
            return true;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage("Use GUI in-game.");
            return true;
        }
        punishmentGUI.openBanMenu((Player) sender, args[0]);
        return true;
    }

    private boolean handleMute(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.use") && !sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /mute <player>"));
            return true;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage("Use GUI in-game.");
            return true;
        }
        punishmentGUI.openMuteMenu((Player) sender, args[0]);
        return true;
    }

    private boolean handleKick(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.kick")
                && !sender.hasPermission("apex.punish.use")
                && !sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /kick <player> [reason]"));
            return true;
        }
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer not online."));
            return true;
        }
        String reason = args.length > 1
                ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                : "Kicked by staff";
        manager.issuePunishment(target.getName(), target.getUniqueId(),
                sender, Punishment.Type.KICK, reason, 0L);
        return true;
    }

    private boolean handleWarn(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.warn") && !sender.hasPermission("apex.staff")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /warn <player> [reason]"));
            return true;
        }
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer not online."));
            return true;
        }
        String reason = args.length > 1
                ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                : "Warned by staff";
        manager.issuePunishment(target.getName(), target.getUniqueId(),
                sender, Punishment.Type.WARN, reason, 0L);
        return true;
    }

    private boolean handleUnban(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.revoke")
                && !sender.hasPermission("apex.staff")
                && !sender.hasPermission("networkcore.punishment.unban")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /unban <player> [-f]"));
            return true;
        }
        boolean falseBan = args.length >= 2 && args[1].equalsIgnoreCase("-f");
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
            plugin.getServer().getScheduler().runTask(plugin, () ->
                    manager.revokePunishment(sender, args[0],
                            target.getUniqueId(), Punishment.Type.BAN, !falseBan));
        });
        return true;
    }

    private boolean handleUnmute(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.revoke")
                && !sender.hasPermission("apex.staff")
                && !sender.hasPermission("networkcore.punishment.unmute")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /unmute <player> [-f]"));
            return true;
        }
        boolean falseMute = args.length >= 2 && args[1].equalsIgnoreCase("-f");
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
            plugin.getServer().getScheduler().runTask(plugin, () ->
                    manager.revokePunishment(sender, args[0],
                            target.getUniqueId(), Punishment.Type.MUTE, !falseMute));
        });
        return true;
    }
}
