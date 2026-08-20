package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.gui.JailGUI;
import gg.theapex.core.managers.JailManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Set;

public class JailCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final JailManager manager;
    private final JailGUI gui;

    public JailCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getJailManager();
        this.gui = plugin.getJailGUI();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (label.equalsIgnoreCase("setjaillocation")) {
            if (!p.hasPermission("apex.jail.admin")) return true;
            manager.setJailLocation(p.getLocation());
            p.sendMessage(ChatUtil.color("&aJail spawn set."));
            return true;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("setpos1")) {
            if (!p.hasPermission("apex.jail.admin")) return true;
            Block target = p.getTargetBlock((Set<Material>) null, 50); // 50 range
            if (target == null || target.getType() == Material.AIR) {
                p.sendMessage(ChatUtil.color("&cLook at a block (max 50 blocks away)."));
                return true;
            }
            manager.setMinePos1(target.getLocation());
            p.sendMessage(ChatUtil.color("&aMine Pos1 set: &f" + target.getX() + ", " + target.getY() + ", " + target.getZ()));
            return true;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("setpos2")) {
            if (!p.hasPermission("apex.jail.admin")) return true;
            Block target = p.getTargetBlock((Set<Material>) null, 50);
            if (target == null || target.getType() == Material.AIR) {
                p.sendMessage(ChatUtil.color("&cLook at a block (max 50 blocks away)."));
                return true;
            }
            manager.setMinePos2(target.getLocation());
            p.sendMessage(ChatUtil.color("&aMine Pos2 set: &f" + target.getX() + ", " + target.getY() + ", " + target.getZ()));
            return true;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("resetmine")) {
            if (!p.hasPermission("apex.jail.admin")) return true;
            manager.regenerateMine();
            p.sendMessage(ChatUtil.color("&aMine has been fully regenerated."));
            return true;
        }

        if (label.equalsIgnoreCase("unjail")) {
            if (!p.hasPermission("apex.jail.unjail")) return true;
            if (args.length < 1) {
                p.sendMessage(ChatUtil.color("&cUsage: /unjail <player>"));
                return true;
            }

            OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
            if (target != null && (target.hasPlayedBefore() || target.isOnline())) {
                plugin.getPunishmentManager().revokePunishment(p, target.getName(), target.getUniqueId(), Punishment.Type.BAN);
                plugin.getJailManager().unjailPlayer(target.getUniqueId());
                p.sendMessage(ChatUtil.color("&aSuccessfully unjailed " + target.getName()));
            } else {
                p.sendMessage(ChatUtil.color("&cPlayer not found."));
            }
            return true;
        }

        if (args.length == 0) {
            if (p.hasPermission("apex.jail.admin")) {
                if (manager.getJailLocation() == null) gui.openSetLocation(p);
                else gui.openGlobalSettings(p);
            }
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            p.sendMessage(ChatUtil.color("&cPlayer not found."));
            return true;
        }

        if (args.length > 1) {
            StringBuilder reason = new StringBuilder();
            for (int i = 1; i < args.length; i++) reason.append(args[i]).append(" ");

            plugin.getPunishmentManager().issuePunishment(
                    target.getName(),
                    target.getUniqueId(),
                    p,
                    Punishment.Type.BAN,
                    reason.toString().trim(),
                    -1L
            );
        } else {
            gui.openPlayerJailMenu(p, target);
        }
        return true;
    }
}
