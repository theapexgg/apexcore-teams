package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * /cooldownadmin - manage player cooldowns (pearl, godapple, combat, generic).
 * Usage:
 *   /cooldownadmin <player> <pearl|godapple|combat|generic> clear
 *   /cooldownadmin <player> <pearl|godapple|combat|generic> set <seconds>
 *   /cooldownadmin <player> generic clear <identifier>
 *   /cooldownadmin <player> generic set <identifier> <seconds>
 *   /cooldownadmin <player> view
 */
public class CooldownAdminCommand implements CommandExecutor, TabCompleter {

    private static final List<String> TYPES = Arrays.asList("pearl", "godapple", "combat", "generic");

    private final ApexCore plugin;

    public CooldownAdminCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin.cooldown")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length < 2) {
            sendUsage(sender);
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer not found: &e" + args[0]));
            return true;
        }

        String type = args[1].toLowerCase();

        if (type.equals("view")) {
            viewCooldowns(sender, target);
            return true;
        }

        if (args.length < 3) {
            sendUsage(sender);
            return true;
        }

        String action = args[2].toLowerCase();

        switch (type) {
            case "pearl":
                handlePearl(sender, target, action, args);
                break;
            case "godapple":
                handleGodApple(sender, target, action, args);
                break;
            case "combat":
                handleCombat(sender, target, action, args);
                break;
            case "generic":
                handleGeneric(sender, target, action, args);
                break;
            default:
                sender.sendMessage(ChatUtil.color("&cUnknown type: &e" + type + "&c. Use pearl, godapple, combat, or generic."));
                return true;
        }
        return true;
    }

    private void handlePearl(CommandSender sender, Player target, String action, String[] args) {
        if (action.equals("clear")) {
            plugin.getCooldownManager().clearPearlCooldown(target);
            sender.sendMessage(ChatUtil.color("&aCleared pearl cooldown for &e" + target.getName() + "&a."));
        } else if (action.equals("set")) {
            if (args.length < 4) {
                sender.sendMessage(ChatUtil.color("&cUsage: /cooldownadmin <player> pearl set <seconds>"));
                return;
            }
            int seconds = parseSeconds(args[3], sender);
            if (seconds < 0) return;
            plugin.getCooldownManager().setPearlCooldown(target, seconds);
            sender.sendMessage(ChatUtil.color("&aSet pearl cooldown to &e" + seconds + "s&a for &e" + target.getName() + "&a."));
        } else {
            sender.sendMessage(ChatUtil.color("&cUse clear or set."));
        }
    }

    private void handleGodApple(CommandSender sender, Player target, String action, String[] args) {
        if (action.equals("clear")) {
            plugin.getCooldownManager().clearGodAppleCooldown(target);
            sender.sendMessage(ChatUtil.color("&aCleared god apple cooldown for &e" + target.getName() + "&a."));
        } else if (action.equals("set")) {
            if (args.length < 4) {
                sender.sendMessage(ChatUtil.color("&cUsage: /cooldownadmin <player> godapple set <seconds>"));
                return;
            }
            int seconds = parseSeconds(args[3], sender);
            if (seconds < 0) return;
            plugin.getCooldownManager().setGodAppleCooldown(target, seconds);
            sender.sendMessage(ChatUtil.color("&aSet god apple cooldown to &e" + seconds + "s&a for &e" + target.getName() + "&a."));
        } else {
            sender.sendMessage(ChatUtil.color("&cUse clear or set."));
        }
    }

    private void handleCombat(CommandSender sender, Player target, String action, String[] args) {
        if (action.equals("clear")) {
            plugin.getCombatManager().clearTag(target);
            sender.sendMessage(ChatUtil.color("&aCleared combat tag for &e" + target.getName() + "&a."));
        } else if (action.equals("set")) {
            if (args.length < 4) {
                sender.sendMessage(ChatUtil.color("&cUsage: /cooldownadmin <player> combat set <seconds>"));
                return;
            }
            int seconds = parseSeconds(args[3], sender);
            if (seconds < 0) return;
            plugin.getCombatManager().tag(target, target, seconds * 1000L);
            sender.sendMessage(ChatUtil.color("&aSet combat tag to &e" + seconds + "s&a for &e" + target.getName() + "&a."));
        } else {
            sender.sendMessage(ChatUtil.color("&cUse clear or set."));
        }
    }

    private void handleGeneric(CommandSender sender, Player target, String action, String[] args) {
        if (action.equals("clear")) {
            if (args.length < 4) {
                sender.sendMessage(ChatUtil.color("&cUsage: /cooldownadmin <player> generic clear <identifier>"));
                return;
            }
            String id = args[3];
            plugin.getCooldownManager().clearCooldown(target, id);
            sender.sendMessage(ChatUtil.color("&aCleared generic cooldown '&e" + id + "&a' for &e" + target.getName() + "&a."));
        } else if (action.equals("set")) {
            if (args.length < 5) {
                sender.sendMessage(ChatUtil.color("&cUsage: /cooldownadmin <player> generic set <identifier> <seconds>"));
                return;
            }
            String id = args[3];
            int seconds = parseSeconds(args[4], sender);
            if (seconds < 0) return;
            plugin.getCooldownManager().applyCooldown(target, id, seconds);
            sender.sendMessage(ChatUtil.color("&aSet generic cooldown '&e" + id + "&a' to &e" + seconds + "s&a for &e" + target.getName() + "&a."));
        } else {
            sender.sendMessage(ChatUtil.color("&cUse clear or set."));
        }
    }

    private void viewCooldowns(CommandSender sender, Player target) {
        double pearl = plugin.getCooldownManager().getPearlCooldown(target);
        double godApple = plugin.getCooldownManager().getGodAppleCooldown(target);
        long combatMs = plugin.getCombatManager().getTagRemainingMillis(target);

        sender.sendMessage(ChatUtil.color("&6&lCOOLDOWNS &8» &e" + target.getName()));
        if (pearl > 0) {
            sender.sendMessage(ChatUtil.color(" &8- &7Enderpearl: &e" + format(pearl)));
        }
        if (godApple > 0) {
            sender.sendMessage(ChatUtil.color(" &8- &7God Apple: &c" + format(godApple)));
        }
        if (combatMs > 0) {
            sender.sendMessage(ChatUtil.color(" &8- &7Combat tag: &c" + format(combatMs / 1000.0)));
        }
        if (pearl <= 0 && godApple <= 0 && combatMs <= 0) {
            sender.sendMessage(ChatUtil.color(" &8- &aNo active cooldowns."));
        }
    }

    private int parseSeconds(String input, CommandSender sender) {
        try {
            int seconds = Integer.parseInt(input);
            if (seconds < 0) {
                sender.sendMessage(ChatUtil.color("&cSeconds must be 0 or positive."));
                return -1;
            }
            return seconds;
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number: &e" + input));
            return -1;
        }
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&6&lCOOLDOWN ADMIN"));
        sender.sendMessage(ChatUtil.color("&7Usage:"));
        sender.sendMessage(ChatUtil.color("&8- &e/cda <player> view"));
        sender.sendMessage(ChatUtil.color("&8- &e/cda <player> <pearl|godapple|combat> clear"));
        sender.sendMessage(ChatUtil.color("&8- &e/cda <player> <pearl|godapple|combat> set <seconds>"));
        sender.sendMessage(ChatUtil.color("&8- &e/cda <player> generic clear <identifier>"));
        sender.sendMessage(ChatUtil.color("&8- &e/cda <player> generic set <identifier> <seconds>"));
    }

    private static String format(double seconds) {
        int total = (int) Math.ceil(seconds);
        if (total >= 60) {
            int rem = total % 60;
            return (total / 60) + "m" + (rem > 0 ? " " + rem + "s" : "");
        }
        return total + "s";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Bukkit.getOnlinePlayers().stream()
                    .map(Player::getName)
                    .filter(n -> n.toLowerCase().startsWith(args[0].toLowerCase()))
                    .collect(Collectors.toList());
        }
        if (args.length == 2) {
            List<String> options = new ArrayList<>(TYPES);
            options.add("view");
            return options.stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase()))
                    .collect(Collectors.toList());
        }
        if (args.length == 3) {
            return Arrays.asList("clear", "set").stream()
                    .filter(s -> s.startsWith(args[2].toLowerCase()))
                    .collect(Collectors.toList());
        }
        return new ArrayList<>();
    }
}
