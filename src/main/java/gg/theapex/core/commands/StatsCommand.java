package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * {@code /stats [player]} — compact Apex chat card.
 * {@code /stats top} still opens the leaderboard GUI.
 */
public class StatsCommand implements CommandExecutor, TabCompleter {

    private static final DecimalFormat INT = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US));
    private static final DecimalFormat KD = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.US));
    private static final boolean HAS_PAPI = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;

    private final ApexCore plugin;

    public StatsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("top")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ApexTypography.channelLine("STATS", "&cOnly players can open leaderboards."));
                return true;
            }
            plugin.getLeaderboardGUI().openMainMenu((Player) sender);
            return true;
        }

        UUID targetId;
        String targetName;

        if (args.length == 0) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ApexTypography.channelLine("STATS", "&cUsage: /stats <player>"));
                return true;
            }
            Player viewer = (Player) sender;
            targetId = viewer.getUniqueId();
            targetName = viewer.getName();
        } else {
            Player online = Bukkit.getPlayerExact(args[0]);
            if (online != null) {
                targetId = online.getUniqueId();
                targetName = online.getName();
            } else {
                UUID stored = plugin.getPlayerDataManager().resolveStoredUuidByName(args[0]);
                if (stored == null) {
                    sender.sendMessage(ApexTypography.channelLine("STATS", "&cPlayer never joined."));
                    return true;
                }
                OfflinePlayer offline = Bukkit.getOfflinePlayer(stored);
                targetId = stored;
                targetName = offline.getName() != null ? offline.getName() : args[0];
            }
        }

        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(targetId, targetName);
        if (data == null) {
            sender.sendMessage(ApexTypography.channelLine("STATS", "&cCould not load stats for &f" + targetName + "&c."));
            return true;
        }

        sendCard(sender, targetId, targetName, data);
        return true;
    }

    private void sendCard(CommandSender sender, UUID targetId, String targetName, PlayerData data) {
        String rank = getRankDisplay(targetId);
        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(targetId) : null;
        String team = clan != null ? "&f" + clan.getName() : "&8None";
        String playtime = plugin.getRetentionManager() != null
                ? plugin.getRetentionManager().formatTime(data.getPlaytimeSeconds()) : "0m";

        double balance = plugin.getEconomyManager().getBalance(Bukkit.getOfflinePlayer(targetId));

        sender.sendMessage("");
        sender.sendMessage(ApexTypography.channelLine("STATS", "&f" + targetName));
        sender.sendMessage(ChatUtil.color("  &7Rank" + ApexTypography.SEP_META + rank
                + ApexTypography.SEP_META + "&7Team" + ApexTypography.SEP_META + team
                + ApexTypography.SEP_META + "&7Playtime" + ApexTypography.SEP_META + "&f" + playtime));
        sender.sendMessage(ChatUtil.color("  &7Combat" + ApexTypography.SEP_META + "&f" + INT.format(data.getKills())
                + " kills" + ApexTypography.SEP_META + "&c" + INT.format(data.getDeaths()) + " deaths"
                + ApexTypography.SEP_META + "&6" + KD.format(data.getKDR()) + " K/D"));
        sender.sendMessage(ChatUtil.color("  &7Streak" + ApexTypography.SEP_META + "&e" + INT.format(data.getCurrentStreak())
                + ApexTypography.SEP_META + "&7Best" + ApexTypography.SEP_META + "&f" + INT.format(data.getBestStreak())));
        sender.sendMessage(ChatUtil.color("  &7Level" + ApexTypography.SEP_META + "&f" + data.getProfileLevel()
                + ApexTypography.SEP_META + "&7Balance" + ApexTypography.SEP_META + ApexTypography.money(balance)));
        sender.sendMessage("");
    }

    private String getRankDisplay(UUID targetId) {
        Player online = Bukkit.getPlayer(targetId);
        if (online != null && HAS_PAPI) {
            String highest = PlaceholderAPI.setPlaceholders(online, "%luckperms_highest_group_by_weight%");
            if (highest != null && !highest.isEmpty()) return formatRank(highest);
        }

        String primary = getPrimaryGroup(Bukkit.getOfflinePlayer(targetId));
        if (primary != null && !primary.isEmpty()) return formatRank(primary);
        return ChatColor.GRAY + "Player";
    }

    private String getPrimaryGroup(OfflinePlayer target) {
        Object perm = permissionProvider();
        if (perm == null) return null;
        try {
            return (String) perm.getClass().getMethod("getPrimaryGroup", String.class, OfflinePlayer.class)
                    .invoke(perm, null, target);
        } catch (Throwable ignored) {
        }
        Player p = target.getPlayer();
        if (p != null) {
            try {
                return (String) perm.getClass().getMethod("getPrimaryGroup", Player.class).invoke(perm, p);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private Object permissionProvider() {
        try {
            Class<?> permClass = Class.forName("net.milkbowl.vault.permission.Permission");
            Object rsp = Bukkit.getServicesManager().getRegistration(permClass);
            if (rsp == null) return null;
            return rsp.getClass().getMethod("getProvider").invoke(rsp);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String formatRank(String raw) {
        switch (raw.toLowerCase(Locale.ROOT)) {
            case "warrior":
                return ChatColor.GREEN + "Warrior";
            case "vanguard":
                return ChatColor.AQUA + "Vanguard";
            case "serpent":
                return ChatColor.LIGHT_PURPLE + "Serpent";
            case "apex":
                return ChatColor.GOLD + "APEX";
            case "owner":
                return ChatColor.DARK_RED + "Manager";
            case "admin":
                return ChatColor.RED + "Admin";
            case "mod":
                return ChatColor.DARK_GREEN + "Moderator";
            default:
                if (raw.isEmpty()) return ChatColor.GRAY + "Player";
                return ChatColor.GRAY + raw.substring(0, 1).toUpperCase(Locale.ROOT)
                        + raw.substring(1).toLowerCase(Locale.ROOT);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<String>();
        if (args.length != 1) return out;
        String partial = args[0].toLowerCase(Locale.ROOT);
        if ("top".startsWith(partial)) out.add("top");
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(partial)) {
                out.add(p.getName());
            }
        }
        return out;
    }
}
