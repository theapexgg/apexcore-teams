package gg.theapex.core.commands;

import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Essentials-style gamemode shortcuts: /gm /gamemode /gmc /gms /gma /gmsp
 */
public class GamemodeCommand implements CommandExecutor, TabCompleter {

    private static final String PERM = "apex.admin";

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        String lower = label.toLowerCase(Locale.ROOT);
        GameMode forced = null;
        if (lower.equals("gmc") || lower.equals("creative")) forced = GameMode.CREATIVE;
        else if (lower.equals("gms") || lower.equals("survival")) forced = GameMode.SURVIVAL;
        else if (lower.equals("gma") || lower.equals("adventure")) forced = GameMode.ADVENTURE;
        else if (lower.equals("gmsp") || lower.equals("spectator") || lower.equals("gmspec")) {
            forced = GameMode.SPECTATOR;
        }

        if (forced != null) {
            Player target = resolveTarget(sender, args, 0);
            if (target == null) return true;
            apply(sender, target, forced);
            return true;
        }

        // /gm <mode> [player]  or  /gamemode <mode> [player]
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&eUsage: &f/gm <0|1|2|3|s|c|a|sp> [player]"));
            sender.sendMessage(ChatUtil.color("&7Shortcuts: &f/gmc /gms /gma /gmsp"));
            return true;
        }

        GameMode mode = parseMode(args[0]);
        if (mode == null) {
            sender.sendMessage(ChatUtil.color("&cUnknown gamemode: &f" + args[0]));
            return true;
        }

        Player target = resolveTarget(sender, args, 1);
        if (target == null) return true;
        apply(sender, target, mode);
        return true;
    }

    private Player resolveTarget(CommandSender sender, String[] args, int index) {
        if (args.length > index) {
            Player target = Bukkit.getPlayer(args[index]);
            if (target == null || !target.isOnline()) {
                sender.sendMessage(ChatUtil.color("&cPlayer not found: &f" + args[index]));
                return null;
            }
            return target;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cConsole must specify a player."));
            return null;
        }
        return (Player) sender;
    }

    private void apply(CommandSender sender, Player target, GameMode mode) {
        target.setGameMode(mode);
        String nice = mode.name().charAt(0) + mode.name().substring(1).toLowerCase(Locale.ROOT);
        target.sendMessage(ChatUtil.color("&8[&eGM&8] &7Gamemode set to &a" + nice + "&7."));
        if (!sender.equals(target)) {
            sender.sendMessage(ChatUtil.color("&8[&eGM&8] &7Set &f" + target.getName()
                    + "&7's gamemode to &a" + nice + "&7."));
        }
    }

    private GameMode parseMode(String raw) {
        if (raw == null) return null;
        String s = raw.toLowerCase(Locale.ROOT);
        if (s.equals("0") || s.equals("s") || s.equals("survival") || s.equals("surv")) return GameMode.SURVIVAL;
        if (s.equals("1") || s.equals("c") || s.equals("creative") || s.equals("crea")) return GameMode.CREATIVE;
        if (s.equals("2") || s.equals("a") || s.equals("adventure") || s.equals("adv")) return GameMode.ADVENTURE;
        if (s.equals("3") || s.equals("sp") || s.equals("spec") || s.equals("spectator")) return GameMode.SPECTATOR;
        try {
            return GameMode.valueOf(s.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERM)) return Collections.emptyList();
        String lower = alias.toLowerCase(Locale.ROOT);
        if (lower.equals("gmc") || lower.equals("gms") || lower.equals("gma") || lower.equals("gmsp")) {
            if (args.length == 1) return matchPlayers(args[0]);
            return Collections.emptyList();
        }
        if (args.length == 1) {
            return filter(args[0], Arrays.asList("0", "1", "2", "3", "survival", "creative", "adventure", "spectator"));
        }
        if (args.length == 2) return matchPlayers(args[1]);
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

    private static List<String> filter(String prefix, List<String> options) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        for (String o : options) {
            if (o.toLowerCase(Locale.ROOT).startsWith(p)) out.add(o);
        }
        return out;
    }
}
