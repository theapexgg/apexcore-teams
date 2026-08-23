package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class StaffModeCommand implements CommandExecutor {

    private final ApexCore plugin;

    public StaffModeCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        String name = cmd.getName().toLowerCase();

        if (name.equals("staffmode") || name.equals("sm")) {
            if (!p.hasPermission("apex.staff.mode") && !p.hasPermission("core.command.staffmode")) {
                p.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (args.length == 0) {
                plugin.getStaffManager().toggleStaffMode(p);
                return true;
            }

            String sub = args[0].toLowerCase();
            switch (sub) {
                case "status":
                    int online = org.bukkit.Bukkit.getOnlinePlayers().size();
                    p.sendMessage(ChatUtil.color("&8&m------------------------------"));
                    p.sendMessage(ChatUtil.color("&6&lAPEX STAFF STATUS"));
                    p.sendMessage(ChatUtil.color("&7Mode: " + (plugin.getStaffManager().isInStaffMode(p) ? "&aENABLED" : "&cDISABLED")));
                    p.sendMessage(ChatUtil.color("&7Vanish: " + (plugin.getStaffManager().isVanished(p) ? "&aON" : "&cOFF")));
                    p.sendMessage(ChatUtil.color("&7Online Players: &f" + online));
                    p.sendMessage(ChatUtil.color("&7Use &f/staffmode menu &7for quick actions."));
                    p.sendMessage(ChatUtil.color("&8&m------------------------------"));
                    return true;
                case "menu":
                    if (!plugin.getStaffManager().isInStaffMode(p)) {
                        p.sendMessage(ChatUtil.color("&cEnable staff mode first with /staffmode."));
                        return true;
                    }
                    plugin.getStaffListener().openStaffMenuDirect(p);
                    return true;
                case "tools":
                    if (!plugin.getStaffManager().isInStaffMode(p)) {
                        p.sendMessage(ChatUtil.color("&cEnable staff mode first with /staffmode."));
                        return true;
                    }
                    plugin.getStaffManager().refreshStaffTools(p);
                    return true;
                case "randomtp":
                    if (!plugin.getStaffManager().isInStaffMode(p)) {
                        p.sendMessage(ChatUtil.color("&cEnable staff mode first with /staffmode."));
                        return true;
                    }
                    if (!plugin.getStaffManager().teleportToRandomPlayer(p)) {
                        p.sendMessage(ChatUtil.color("&cNo valid players online."));
                    }
                    return true;
                case "tp":
                    if (args.length < 2) {
                        p.sendMessage(ChatUtil.color("&cUsage: /staffmode tp <player>"));
                        return true;
                    }
                    org.bukkit.entity.Player tpTarget = org.bukkit.Bukkit.getPlayer(args[1]);
                    if (tpTarget == null) {
                        p.sendMessage(ChatUtil.color("&cPlayer not found."));
                        return true;
                    }
                    p.teleport(tpTarget.getLocation());
                    p.sendMessage(ChatUtil.color("&aTeleported to &f" + tpTarget.getName() + "&a."));
                    return true;
                case "speed":
                    if (args.length < 2) {
                        p.sendMessage(ChatUtil.color("&cUsage: /staffmode speed <0.2-0.8>"));
                        return true;
                    }
                    try {
                        float speed = Float.parseFloat(args[1]);
                        if (speed < 0.2f || speed > 0.8f) {
                            p.sendMessage(ChatUtil.color("&cSpeed must be between 0.2 and 0.8"));
                            return true;
                        }
                        p.setWalkSpeed(speed);
                        p.sendMessage(ChatUtil.color("&aSet staff movement speed to &f" + speed));
                    } catch (NumberFormatException ex) {
                        p.sendMessage(ChatUtil.color("&cInvalid speed value."));
                    }
                    return true;
                case "inspect":
                    if (args.length < 2) {
                        p.sendMessage(ChatUtil.color("&cUsage: /staffmode inspect <player>"));
                        return true;
                    }
                    org.bukkit.entity.Player invTarget = org.bukkit.Bukkit.getPlayer(args[1]);
                    if (invTarget == null) {
                        p.sendMessage(ChatUtil.color("&cPlayer not found."));
                        return true;
                    }
                    p.performCommand("invsee " + invTarget.getName());
                    return true;
                case "snapshot":
                    if (args.length < 2) {
                        p.sendMessage(ChatUtil.color("&cUsage: /staffmode snapshot <player>"));
                        return true;
                    }
                    org.bukkit.entity.Player snapTarget = org.bukkit.Bukkit.getPlayer(args[1]);
                    if (snapTarget == null) {
                        p.sendMessage(ChatUtil.color("&cPlayer not found."));
                        return true;
                    }
                    plugin.getStaffListener().sendCombatSnapshotDirect(p, snapTarget);
                    return true;
                case "jail":
                    if (args.length < 2) {
                        p.sendMessage(ChatUtil.color("&cUsage: /staffmode jail <player>"));
                        return true;
                    }
                    org.bukkit.entity.Player jailTarget = org.bukkit.Bukkit.getPlayer(args[1]);
                    if (jailTarget == null) {
                        p.sendMessage(ChatUtil.color("&cPlayer not found."));
                        return true;
                    }
                    plugin.getJailManager().jailPlayer(jailTarget.getUniqueId());
                    p.sendMessage(ChatUtil.color("&aJailed &f" + jailTarget.getName() + "&a."));
                    return true;
                default:
                    p.sendMessage(ChatUtil.color("&7/staffmode &f- toggle"));
                    p.sendMessage(ChatUtil.color("&7/staffmode status &f- live staff status"));
                    p.sendMessage(ChatUtil.color("&7/staffmode menu &f- open staff panel"));
                    p.sendMessage(ChatUtil.color("&7/staffmode tools &f- refresh staff tools"));
                    p.sendMessage(ChatUtil.color("&7/staffmode speed <0.2-0.8>"));
                    p.sendMessage(ChatUtil.color("&7/staffmode randomtp &f- random player teleport"));
                    p.sendMessage(ChatUtil.color("&7/staffmode tp <player>"));
                    p.sendMessage(ChatUtil.color("&7/staffmode inspect <player>"));
                    p.sendMessage(ChatUtil.color("&7/staffmode snapshot <player>"));
                    p.sendMessage(ChatUtil.color("&7/staffmode jail <player>"));
                    return true;
            }
        }

        if (name.equals("freeze")) {
            if (!p.hasPermission("apex.staff.freeze") && !p.hasPermission("core.command.freeze")) {
                p.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (args.length < 1) {
                p.sendMessage(ChatUtil.color("&cUsage: /freeze <player>")); return true;
            }
            org.bukkit.entity.Player target = org.bukkit.Bukkit.getPlayer(args[0]);
            if (target == null) {
                p.sendMessage(ChatUtil.color("&cPlayer not found.")); return true;
            }
            if (plugin.getStaffManager().isFrozen(target)) {
                plugin.getStaffManager().unfreezePlayer(target, p);
            } else {
                plugin.getStaffManager().freezePlayer(target, p);
            }
            return true;
        }

        if (name.equals("vanish") || name.equals("v")) {
            if (!p.hasPermission("apex.staff.vanish") && !p.hasPermission("core.command.vanish")) {
                p.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            plugin.getStaffManager().toggleVanish(p);
            return true;
        }

        if (name.equals("unfreeze")) {
            if (!p.hasPermission("apex.staff.freeze") && !p.hasPermission("core.command.freeze")) {
                p.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (args.length < 1) {
                p.sendMessage(ChatUtil.color("&cUsage: /unfreeze <player>")); return true;
            }
            org.bukkit.entity.Player target = org.bukkit.Bukkit.getPlayer(args[0]);
            if (target == null) {
                p.sendMessage(ChatUtil.color("&cPlayer not found.")); return true;
            }
            plugin.getStaffManager().unfreezePlayer(target, p);
            return true;
        }

        if (name.equals("chat")) {
            if (!p.hasPermission("apex.staff.chat")) {
                p.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (args.length < 1) {
                p.sendMessage(ChatUtil.color("&cUsage: /chat <lock|unlock|clear|slow <seconds>>")); return true;
            }
            switch (args[0].toLowerCase()) {
                case "lock":
                    plugin.getChatFilterManager().setChatLocked(true);
                    broadcastStaff(ChatUtil.color(
                            "&8[&c&lCHAT&8] &cChat locked by &f" + p.getName()));
                    break;
                case "unlock":
                    plugin.getChatFilterManager().setChatLocked(false);
                    broadcastStaff(ChatUtil.color(
                            "&8[&a&lCHAT&8] &aChat unlocked by &f" + p.getName()));
                    break;
                case "clear":
                    plugin.getChatFilterManager().clearChat(p);
                    break;
                case "slow":
                    if (args.length < 2) {
                        p.sendMessage(ChatUtil.color("&cUsage: /chat slow <seconds> (0 to disable)"));
                        break;
                    }
                    try {
                        int seconds = Integer.parseInt(args[1]);
                        plugin.getChatFilterManager().setSlowChat(seconds);
                    } catch (NumberFormatException ex) {
                        p.sendMessage(ChatUtil.color("&cInvalid number."));
                    }
                    break;
                default:
                    p.sendMessage(ChatUtil.color("&cUsage: /chat <lock|unlock|clear|slow <seconds>>"));
            }
            return true;
        }


        return true;
    }

    private void broadcastStaff(String message) {
        for (org.bukkit.entity.Player online : org.bukkit.Bukkit.getOnlinePlayers()) {
            online.sendMessage(message);
        }
    }
}
