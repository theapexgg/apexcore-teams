package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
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
 * Essentials-style admin teleports: /tp /tphere /tpall /tppos
 */
public class TeleportAdminCommand implements CommandExecutor, TabCompleter {

    private static final String PERM = "apex.admin";
    private final ApexCore plugin;

    public TeleportAdminCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        String cmd = label.toLowerCase(Locale.ROOT);
        if (cmd.equals("tphere") || cmd.equals("s") || cmd.equals("tpohere")) {
            return handleTphere(sender, args);
        }
        if (cmd.equals("tpall")) {
            return handleTpall(sender, args);
        }
        if (cmd.equals("tppos")) {
            return handleTppos(sender, args);
        }
        // /tp /teleport
        return handleTp(sender, args);
    }

    private boolean handleTphere(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&eUsage: &f/tphere <player>"));
            return true;
        }
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null || !target.isOnline()) {
            sender.sendMessage(ChatUtil.color("&cPlayer not found."));
            return true;
        }
        Player self = (Player) sender;
        rememberBack(target);
        target.teleport(self.getLocation());
        target.sendMessage(ChatUtil.color("&8[&eTP&8] &7Teleported to &f" + self.getName() + "&7."));
        self.sendMessage(ChatUtil.color("&8[&eTP&8] &7Teleported &f" + target.getName() + " &7to you."));
        return true;
    }

    private boolean handleTpall(CommandSender sender, String[] args) {
        Location dest;
        if (args.length >= 1) {
            Player to = Bukkit.getPlayer(args[0]);
            if (to == null || !to.isOnline()) {
                sender.sendMessage(ChatUtil.color("&cPlayer not found."));
                return true;
            }
            dest = to.getLocation();
        } else if (sender instanceof Player) {
            dest = ((Player) sender).getLocation();
        } else {
            sender.sendMessage(ChatUtil.color("&eUsage: &f/tpall [player]"));
            return true;
        }

        int count = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (sender instanceof Player && p.equals(sender)) continue;
            rememberBack(p);
            p.teleport(dest);
            p.sendMessage(ChatUtil.color("&8[&eTP&8] &7You were teleported by staff."));
            count++;
        }
        sender.sendMessage(ChatUtil.color("&8[&eTP&8] &7Teleported &a" + count + " &7players."));
        return true;
    }

    private boolean handleTppos(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&eUsage: &f/tppos <x> <y> <z> [player] [world]"));
            return true;
        }
        Double x = parseCoord(args[0], sender instanceof Player ? ((Player) sender).getLocation().getX() : 0);
        Double y = parseCoord(args[1], sender instanceof Player ? ((Player) sender).getLocation().getY() : 64);
        Double z = parseCoord(args[2], sender instanceof Player ? ((Player) sender).getLocation().getZ() : 0);
        if (x == null || y == null || z == null) {
            sender.sendMessage(ChatUtil.color("&cInvalid coordinates."));
            return true;
        }

        Player target;
        World world;
        if (args.length >= 4) {
            Player maybe = Bukkit.getPlayer(args[3]);
            if (maybe != null && maybe.isOnline()) {
                target = maybe;
                world = args.length >= 5 ? Bukkit.getWorld(args[4]) : target.getWorld();
            } else {
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatUtil.color("&cPlayer not found: &f" + args[3]));
                    return true;
                }
                target = (Player) sender;
                world = Bukkit.getWorld(args[3]);
            }
        } else {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatUtil.color("&cConsole must specify a player."));
                return true;
            }
            target = (Player) sender;
            world = target.getWorld();
        }
        if (world == null) {
            sender.sendMessage(ChatUtil.color("&cWorld not found."));
            return true;
        }

        Location loc = new Location(world, x.doubleValue(), y.doubleValue(), z.doubleValue(),
                target.getLocation().getYaw(), target.getLocation().getPitch());
        rememberBack(target);
        target.teleport(loc);
        target.sendMessage(ChatUtil.color("&8[&eTP&8] &7Teleported to &f"
                + format(x) + "&7, &f" + format(y) + "&7, &f" + format(z) + "&7."));
        if (!sender.equals(target)) {
            sender.sendMessage(ChatUtil.color("&8[&eTP&8] &7Teleported &f" + target.getName() + "&7."));
        }
        return true;
    }

    private boolean handleTp(CommandSender sender, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(ChatUtil.color("&eUsage:"));
            sender.sendMessage(ChatUtil.color("&f/tp <player> &7— teleport to player"));
            sender.sendMessage(ChatUtil.color("&f/tp <player> <player> &7— teleport A to B"));
            sender.sendMessage(ChatUtil.color("&f/tp <x> <y> <z> &7— teleport to coords"));
            sender.sendMessage(ChatUtil.color("&f/tphere <player> &7— pull player to you"));
            sender.sendMessage(ChatUtil.color("&f/tpall [player] &7— all players to you/target"));
            sender.sendMessage(ChatUtil.color("&f/tppos <x> <y> <z> [player]"));
            return true;
        }

        // /tp <x> <y> <z> [player]
        if (args.length >= 3 && looksLikeCoord(args[0]) && looksLikeCoord(args[1]) && looksLikeCoord(args[2])) {
            return handleTppos(sender, args);
        }

        if (args.length == 1) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatUtil.color("&cConsole: use /tp <player> <player>"));
                return true;
            }
            Player target = Bukkit.getPlayer(args[0]);
            if (target == null || !target.isOnline()) {
                sender.sendMessage(ChatUtil.color("&cPlayer not found."));
                return true;
            }
            Player self = (Player) sender;
            rememberBack(self);
            self.teleport(target.getLocation());
            self.sendMessage(ChatUtil.color("&8[&eTP&8] &7Teleported to &f" + target.getName() + "&7."));
            return true;
        }

        // /tp <a> <b>
        Player from = Bukkit.getPlayer(args[0]);
        Player to = Bukkit.getPlayer(args[1]);
        if (from == null || !from.isOnline()) {
            sender.sendMessage(ChatUtil.color("&cPlayer not found: &f" + args[0]));
            return true;
        }
        if (to == null || !to.isOnline()) {
            sender.sendMessage(ChatUtil.color("&cPlayer not found: &f" + args[1]));
            return true;
        }
        rememberBack(from);
        from.teleport(to.getLocation());
        from.sendMessage(ChatUtil.color("&8[&eTP&8] &7Teleported to &f" + to.getName() + "&7."));
        sender.sendMessage(ChatUtil.color("&8[&eTP&8] &7Teleported &f" + from.getName()
                + " &7to &f" + to.getName() + "&7."));
        return true;
    }

    private void rememberBack(Player p) {
        if (plugin.getBackManager() != null) {
            plugin.getBackManager().setLastLocation(p.getUniqueId(), p.getLocation());
        }
    }

    private static boolean looksLikeCoord(String s) {
        if (s == null || s.isEmpty()) return false;
        if (s.equals("~") || s.startsWith("~")) return true;
        try {
            Double.parseDouble(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static Double parseCoord(String raw, double relativeBase) {
        if (raw == null) return null;
        if (raw.equals("~")) return relativeBase;
        if (raw.startsWith("~")) {
            try {
                return relativeBase + Double.parseDouble(raw.substring(1));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String format(double v) {
        if (Math.rint(v) == v) return String.valueOf((long) v);
        return String.format(Locale.US, "%.2f", v);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERM)) return Collections.emptyList();
        if (args.length == 1 || args.length == 2) return matchPlayers(args[args.length - 1]);
        return Collections.emptyList();
    }

    private static List<String> matchPlayers(String prefix) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (pl.getName().toLowerCase(Locale.ROOT).startsWith(p)) out.add(pl.getName());
        }
        return out;
    }
}
