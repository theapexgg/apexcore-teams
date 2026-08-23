package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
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

public class InventoryAdminCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public InventoryAdminCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }
        Player p = (Player) sender;

        if (cmd.getName().equalsIgnoreCase("invsee")) {
            if (!canUseInvSee(p)) {
                p.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 1) {
                p.sendMessage(ChatColor.RED + "Usage: /invsee <player>");
                return true;
            }
            handleInvsee(p, args[0]);
            return true;
        }

        if (cmd.getName().equalsIgnoreCase("endersee")) {
            if (!isStaff(p)) {
                p.sendMessage(ChatColor.RED + "Staff only.");
                return true;
            }
            if (!p.hasPermission("apex.admin.endersee")) {
                p.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 1) {
                p.sendMessage(ChatColor.RED + "Usage: /endersee <player>");
                return true;
            }
            handleEndersee(p, args[0]);
            return true;
        }
        return false;
    }

    private static boolean isStaff(Player player) {
        return player.hasPermission("apex.staff") || player.hasPermission("apex.admin");
    }

    private static boolean canUseInvSee(Player player) {
        return isStaff(player) || player.hasPermission("apex.admin.invsee");
    }

    private void handleInvsee(Player admin, String targetName) {
        Player target = Bukkit.getPlayer(targetName);

        // ONLINE — custom chest shows storage (0-35) + armor row (36-39)
        if (target != null) {
            plugin.getAdminInventoryListener().openOnlineInventory(admin, target);
            LogUtil.logAdminAction(admin.getName(), "InvSee (Online)", target.getName());
            return;
        }

        if (!isStaff(admin)) {
            admin.sendMessage(ChatColor.RED + "You can only view online inventories.");
            return;
        }

        // OFFLINE
        UUID targetId = plugin.getPlayerDataManager().resolveStoredUuidByName(targetName);
        if (targetId == null) {
            admin.sendMessage(ChatColor.RED + "Player never joined.");
            return;
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(targetId);
        String resolvedName = offline.getName() != null ? offline.getName() : targetName;

        PlayerData loaded = plugin.getPlayerDataManager().getOrLoadData(targetId, resolvedName);
        if (loaded == null) {
            admin.sendMessage(ChatColor.RED + "Could not load player data.");
            return;
        }

        plugin.getAdminInventoryListener().openOfflineInventory(admin, targetId, resolvedName);
        LogUtil.logAdminAction(admin.getName(), "InvSee (Offline)", resolvedName);
    }

    private void handleEndersee(Player admin, String targetName) {
        Player target = Bukkit.getPlayer(targetName);

        // ONLINE
        if (target != null) {
            int size = getEnderChestSize(target);
            plugin.getAdminInventoryListener().openOfflineEnderChest(admin, target.getUniqueId(), target.getName(), size);
            admin.sendMessage(ChatColor.GREEN + "Opened Ender Chest of " + target.getName() + " (" + size + " slots)");
            LogUtil.logAdminAction(admin.getName(), "EnderSee (Online)", target.getName());
            return;
        }

        // OFFLINE
        UUID targetId = plugin.getPlayerDataManager().resolveStoredUuidByName(targetName);
        if (targetId == null) {
            admin.sendMessage(ChatColor.RED + "Player never joined.");
            return;
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(targetId);
        String resolvedName = offline.getName() != null ? offline.getName() : targetName;

        PlayerData loaded = plugin.getPlayerDataManager().getOrLoadData(targetId, resolvedName);
        if (loaded == null) {
            admin.sendMessage(ChatColor.RED + "Could not load player data.");
            return;
        }

        plugin.getAdminInventoryListener().openOfflineEnderChest(admin, targetId, resolvedName, 54);
        LogUtil.logAdminAction(admin.getName(), "EnderSee (Offline)", resolvedName);
    }

    private int getEnderChestSize(Player player) {
        if (player.hasPermission("apex.rank.apex")
                || player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.vanguard")
                || player.hasPermission("apex.rank.warrior")) {
            return 54;
        }
        return 27;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<String>();
            String p = args[0].toLowerCase();
            for (Player pl : Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
            }
            return out;
        }
        return Collections.emptyList();
    }
}