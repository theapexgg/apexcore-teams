package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.CooldownManager;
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

public class CooldownBypassCommand implements CommandExecutor, TabCompleter {

    private static final String PERMISSION = "apex.cooldownbypass.admin";

    private final ApexCore plugin;

    public CooldownBypassCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender, label);
            return true;
        }

        String mode = args[0].toLowerCase();
        if (!mode.equals("egap") && !mode.equals("egaps") && !mode.equals("gapple")
                && !mode.equals("godapple") && !mode.equals("pet") && !mode.equals("pets")
                && !mode.equals("all") && !mode.equals("status")) {
            sendHelp(sender, label);
            return true;
        }

        if (mode.equals("status")) {
            Player target = resolveTarget(sender, args.length >= 2 ? args[1] : null);
            if (target == null) return true;
            sendStatus(sender, target);
            return true;
        }

        Player target = resolveTarget(sender, args.length >= 2 ? args[1] : null);
        if (target == null) return true;

        Boolean enabled = args.length >= 3 ? parseToggle(args[2]) : null;
        CooldownManager cooldowns = plugin.getCooldownManager();

        boolean affectsEgap = mode.equals("all") || mode.equals("egap") || mode.equals("egaps")
                || mode.equals("gapple") || mode.equals("godapple");
        boolean affectsPets = mode.equals("all") || mode.equals("pet") || mode.equals("pets");

        if (enabled == null) {
            if (affectsEgap && affectsPets) {
                enabled = !(cooldowns.hasGodAppleCooldownBypass(target.getUniqueId())
                        && cooldowns.hasPetCooldownBypass(target.getUniqueId()));
            } else if (affectsEgap) {
                enabled = !cooldowns.hasGodAppleCooldownBypass(target.getUniqueId());
            } else {
                enabled = !cooldowns.hasPetCooldownBypass(target.getUniqueId());
            }
        }

        if (affectsEgap) cooldowns.setGodAppleCooldownBypass(target.getUniqueId(), enabled);
        if (affectsPets) cooldowns.setPetCooldownBypass(target.getUniqueId(), enabled);

        String scope = affectsEgap && affectsPets ? "pet + egap" : affectsEgap ? "egap" : "pet";
        sender.sendMessage(ChatUtil.color("&aCooldown bypass &f" + scope + " &ais now "
                + (enabled ? "&aenabled" : "&cdisabled") + " &afor &f" + target.getName() + "&a."));

        if (!sender.equals(target)) {
            target.sendMessage(ChatUtil.color("&6&lCOOLDOWN &8» &7Your &f" + scope
                    + " &7cooldown bypass is now " + (enabled ? "&aenabled" : "&cdisabled") + "&7."));
        }
        return true;
    }

    private Player resolveTarget(CommandSender sender, String name) {
        if (name == null || name.trim().isEmpty()) {
            if (sender instanceof Player) return (Player) sender;
            sender.sendMessage(ChatUtil.color("&cUsage from console: /cooldownbypass <egap|pets|all|status> <player> [on|off]"));
            return null;
        }

        Player target = Bukkit.getPlayer(name);
        if (target == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer not found."));
        }
        return target;
    }

    private Boolean parseToggle(String value) {
        String lower = value.toLowerCase();
        if (lower.equals("on") || lower.equals("enable") || lower.equals("enabled") || lower.equals("true")) return true;
        if (lower.equals("off") || lower.equals("disable") || lower.equals("disabled") || lower.equals("false")) return false;
        return null;
    }

    private void sendStatus(CommandSender sender, Player target) {
        CooldownManager cooldowns = plugin.getCooldownManager();
        sender.sendMessage(ChatUtil.color("&6&lCOOLDOWN BYPASS &8» &f" + target.getName()));
        sender.sendMessage(ChatUtil.color(" &7Egap: " + (cooldowns.hasGodAppleCooldownBypass(target) ? "&aEnabled" : "&cDisabled")));
        sender.sendMessage(ChatUtil.color(" &7Pets: " + (cooldowns.hasPetCooldownBypass(target) ? "&aEnabled" : "&cDisabled")));
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage(ChatUtil.color("&6&lCOOLDOWN BYPASS"));
        sender.sendMessage(ChatUtil.color(" &e/" + label + " egap [player] [on|off]"));
        sender.sendMessage(ChatUtil.color(" &e/" + label + " pets [player] [on|off]"));
        sender.sendMessage(ChatUtil.color(" &e/" + label + " all [player] [on|off]"));
        sender.sendMessage(ChatUtil.color(" &e/" + label + " status [player]"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION)) return Collections.emptyList();

        if (args.length == 1) {
            return filter(Arrays.asList("egap", "pets", "all", "status"), args[0]);
        }

        if (args.length == 2) {
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                names.add(player.getName());
            }
            return filter(names, args[1]);
        }

        if (args.length == 3 && !args[0].equalsIgnoreCase("status")) {
            return filter(Arrays.asList("on", "off"), args[2]);
        }

        return Collections.emptyList();
    }

    private List<String> filter(List<String> options, String token) {
        String lower = token == null ? "" : token.toLowerCase();
        List<String> out = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase().startsWith(lower)) out.add(option);
        }
        return out;
    }
}
