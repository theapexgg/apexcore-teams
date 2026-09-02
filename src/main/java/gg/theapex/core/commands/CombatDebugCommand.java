package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.listeners.CombatEnchantListener;
import gg.theapex.core.listeners.CombatEnchantListener.ProfilerSession;
import gg.theapex.core.listeners.DeathDropDebugListener;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CombatDebugCommand implements CommandExecutor, TabCompleter {

    private static final String PROFILER_USAGE =
            "&7Use &f/combatdebug profiler <player>&7, &f<p1> <p2>&7, &fradius [blocks]&7, or &fglobal";

    private final ApexCore plugin;

    public CombatDebugCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only.");
            return true;
        }
        Player player = (Player) sender;
        if (!player.hasPermission("apex.admin")) {
            player.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("death")) {
            boolean enabled = DeathDropDebugListener.toggleDebug(player.getUniqueId());
            if (enabled) {
                player.sendMessage(ChatUtil.color("&aDeath drop debug &2ON&a — nearby deaths log inv/drops/ground counts."));
            } else {
                player.sendMessage(ChatUtil.color("&7Death drop debug &cOFF&7."));
            }
            return true;
        }

        CombatEnchantListener listener = plugin.getCombatEnchantListener();
        if (listener == null) {
            player.sendMessage(ChatUtil.color("&cCombat listener not loaded."));
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("profiler")) {
            return handleProfiler(player, listener, args);
        }

        boolean enabled = listener.toggleCombatDebug(player.getUniqueId());
        if (enabled) {
            player.sendMessage(ChatUtil.color("&aCombat debug &2ON&a — your next outgoing/incoming PvP hits will print breakdown."));
            player.sendMessage(ChatUtil.color("&7Use &f/combatdebug death &7or &f/combatdebug profiler &7for other diagnostics."));
        } else {
            player.sendMessage(ChatUtil.color("&7Combat debug &cOFF&7."));
        }
        return true;
    }

    private boolean handleProfiler(Player player, CombatEnchantListener listener, String[] args) {
        if (args.length < 2) {
            player.sendMessage(ChatUtil.color(PROFILER_USAGE));
            return true;
        }

        String scope = args[1];
        if (scope.equalsIgnoreCase("off")) {
            ProfilerSession stopped = listener.stopProfiler(player.getUniqueId());
            if (stopped == null) {
                player.sendMessage(ChatUtil.color("&7Combat profiler is already off."));
            } else {
                player.sendMessage(stopped.formatStopSummary());
            }
            return true;
        }

        if (scope.equalsIgnoreCase("global")) {
            ProfilerSession existing = listener.getProfilerSession(player.getUniqueId());
            if (existing != null && existing.isGlobal()) {
                listener.stopProfiler(player.getUniqueId());
                player.sendMessage(existing.formatStopSummary());
                return true;
            }
            sendReplaced(player, listener.startGlobalProfiler(player));
            player.sendMessage(ChatUtil.color("&aCombat profiler &2ON&a — global. &7Every PvP hit will print here."));
            return true;
        }

        if (scope.equalsIgnoreCase("radius")) {
            int radius = CombatEnchantListener.PROFILER_RADIUS_DEFAULT;
            if (args.length >= 3) {
                try {
                    radius = Integer.parseInt(args[2]);
                } catch (NumberFormatException ex) {
                    player.sendMessage(ChatUtil.color(PROFILER_USAGE));
                    return true;
                }
            }
            radius = Math.max(CombatEnchantListener.PROFILER_RADIUS_MIN,
                    Math.min(CombatEnchantListener.PROFILER_RADIUS_MAX, radius));
            ProfilerSession existing = listener.getProfilerSession(player.getUniqueId());
            if (existing != null && existing.isRadius(radius)) {
                listener.stopProfiler(player.getUniqueId());
                player.sendMessage(existing.formatStopSummary());
                return true;
            }
            sendReplaced(player, listener.startRadiusProfiler(player, radius));
            player.sendMessage(ChatUtil.color("&aCombat profiler &2ON&a — radius &f" + radius + "m&a."));
            return true;
        }

        Player first = Bukkit.getPlayer(scope);
        if (first == null) {
            player.sendMessage(ChatUtil.color("&cPlayer not found."));
            return true;
        }

        if (args.length >= 3) {
            Player second = Bukkit.getPlayer(args[2]);
            if (second == null) {
                player.sendMessage(ChatUtil.color("&cPlayer not found."));
                return true;
            }
            if (first.getUniqueId().equals(second.getUniqueId())) {
                player.sendMessage(ChatUtil.color("&cPick two different players."));
                return true;
            }
            ProfilerSession existing = listener.getProfilerSession(player.getUniqueId());
            if (existing != null && existing.isPair(first.getUniqueId(), second.getUniqueId())) {
                listener.stopProfiler(player.getUniqueId());
                player.sendMessage(existing.formatStopSummary());
                return true;
            }
            sendReplaced(player, listener.startPairProfiler(player, first, second));
            player.sendMessage(ChatUtil.color("&aCombat profiler &2ON&a — 1v1 &f" + first.getName()
                    + " &7vs &f" + second.getName() + "&a."));
            return true;
        }

        ProfilerSession existing = listener.getProfilerSession(player.getUniqueId());
        if (existing != null && existing.isPlayer(first.getUniqueId())) {
            listener.stopProfiler(player.getUniqueId());
            player.sendMessage(existing.formatStopSummary());
            return true;
        }
        sendReplaced(player, listener.startPlayerProfiler(player, first));
        player.sendMessage(ChatUtil.color("&aCombat profiler &2ON&a — watching &f" + first.getName() + "&a's PvP."));
        return true;
    }

    private static void sendReplaced(Player player, ProfilerSession previous) {
        if (previous != null) {
            player.sendMessage(previous.formatStopSummary());
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            return prefixMatch(args[0], Arrays.asList("death", "profiler"));
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("profiler")) {
            List<String> options = new ArrayList<String>();
            options.add("off");
            options.add("global");
            options.add("radius");
            for (Player online : Bukkit.getOnlinePlayers()) {
                options.add(online.getName());
            }
            return prefixMatch(args[1], options);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("profiler")
                && !args[1].equalsIgnoreCase("off")
                && !args[1].equalsIgnoreCase("global")
                && !args[1].equalsIgnoreCase("radius")) {
            List<String> names = new ArrayList<String>();
            for (Player online : Bukkit.getOnlinePlayers()) {
                names.add(online.getName());
            }
            return prefixMatch(args[2], names);
        }
        return Collections.emptyList();
    }

    private static List<String> prefixMatch(String prefix, List<String> options) {
        String p = prefix.toLowerCase();
        List<String> out = new ArrayList<String>();
        for (String o : options) {
            if (o.toLowerCase().startsWith(p)) out.add(o);
        }
        return out;
    }
}
