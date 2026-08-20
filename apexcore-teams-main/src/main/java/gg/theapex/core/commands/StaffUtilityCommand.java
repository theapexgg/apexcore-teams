package gg.theapex.core.commands;

import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Essentials-style staff utilities: /heal /feed /fly /speed /clear /ci /more
 */
public class StaffUtilityCommand implements CommandExecutor, TabCompleter {

    private static final String PERM = "apex.admin";

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        String cmd = label.toLowerCase(Locale.ROOT);
        if (cmd.equals("heal")) return heal(sender, args);
        if (cmd.equals("feed") || cmd.equals("eat")) return feed(sender, args);
        if (cmd.equals("fly")) return fly(sender, args);
        if (cmd.equals("speed") || cmd.equals("flyspeed") || cmd.equals("walkspeed")) {
            return speed(sender, args, cmd);
        }
        if (cmd.equals("clear") || cmd.equals("ci") || cmd.equals("clearinventory")) {
            return clear(sender, args);
        }
        if (cmd.equals("more")) return more(sender, args);
        sender.sendMessage(ChatUtil.color("&cUnknown utility command."));
        return true;
    }

    private boolean heal(CommandSender sender, String[] args) {
        Player target = resolveTarget(sender, args, 0);
        if (target == null) return true;
        target.setHealth(target.getMaxHealth());
        target.setFoodLevel(20);
        target.setSaturation(20f);
        target.setFireTicks(0);
        for (PotionEffect effect : new ArrayList<PotionEffect>(target.getActivePotionEffects())) {
            if (isNegative(effect.getType())) {
                target.removePotionEffect(effect.getType());
            }
        }
        target.sendMessage(ChatUtil.color("&8[&eHEAL&8] &7You have been healed."));
        if (!sender.equals(target)) {
            sender.sendMessage(ChatUtil.color("&8[&eHEAL&8] &7Healed &f" + target.getName() + "&7."));
        }
        return true;
    }

    private boolean feed(CommandSender sender, String[] args) {
        Player target = resolveTarget(sender, args, 0);
        if (target == null) return true;
        target.setFoodLevel(20);
        target.setSaturation(20f);
        target.sendMessage(ChatUtil.color("&8[&eFEED&8] &7Hunger restored."));
        if (!sender.equals(target)) {
            sender.sendMessage(ChatUtil.color("&8[&eFEED&8] &7Fed &f" + target.getName() + "&7."));
        }
        return true;
    }

    private boolean fly(CommandSender sender, String[] args) {
        Player target;
        Boolean force = null;

        if (args.length >= 1 && isToggleWord(args[0])) {
            force = Boolean.valueOf(args[0].equalsIgnoreCase("on")
                    || args[0].equalsIgnoreCase("true")
                    || args[0].equals("1"));
            if (args.length >= 2) {
                target = Bukkit.getPlayer(args[1]);
                if (target == null || !target.isOnline()) {
                    sender.sendMessage(ChatUtil.color("&cPlayer not found."));
                    return true;
                }
            } else if (sender instanceof Player) {
                target = (Player) sender;
            } else {
                sender.sendMessage(ChatUtil.color("&cConsole must specify a player."));
                return true;
            }
        } else if (args.length >= 1) {
            target = Bukkit.getPlayer(args[0]);
            if (target == null || !target.isOnline()) {
                sender.sendMessage(ChatUtil.color("&cPlayer not found."));
                return true;
            }
        } else if (sender instanceof Player) {
            target = (Player) sender;
        } else {
            sender.sendMessage(ChatUtil.color("&cConsole must specify a player."));
            return true;
        }

        boolean enable = force != null ? force.booleanValue() : !target.getAllowFlight();
        target.setAllowFlight(enable);
        if (!enable) target.setFlying(false);
        target.sendMessage(ChatUtil.color("&8[&eFLY&8] &7Flight " + (enable ? "&aenabled" : "&cdisabled") + "&7."));
        if (!sender.equals(target)) {
            sender.sendMessage(ChatUtil.color("&8[&eFLY&8] &7Flight for &f" + target.getName()
                    + " &7" + (enable ? "&aON" : "&cOFF") + "&7."));
        }
        return true;
    }

    private boolean speed(CommandSender sender, String[] args, String label) {
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&eUsage: &f/speed <1-10> [player]"));
            sender.sendMessage(ChatUtil.color("&7Or: &f/flyspeed <1-10> &7/ &f/walkspeed <1-10>"));
            return true;
        }
        float level;
        try {
            level = Float.parseFloat(args[0]);
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cSpeed must be a number 1-10."));
            return true;
        }
        if (level < 1f) level = 1f;
        if (level > 10f) level = 10f;
        float bukkit = level / 10f;

        Player target = resolveTarget(sender, args, 1);
        if (target == null) return true;

        boolean fly;
        if (label.equals("flyspeed")) fly = true;
        else if (label.equals("walkspeed")) fly = false;
        else fly = target.isFlying() || target.getAllowFlight();

        if (fly) {
            target.setFlySpeed(bukkit);
            target.sendMessage(ChatUtil.color("&8[&eSPEED&8] &7Fly speed set to &a" + (int) level + "&7."));
        } else {
            target.setWalkSpeed(bukkit);
            target.sendMessage(ChatUtil.color("&8[&eSPEED&8] &7Walk speed set to &a" + (int) level + "&7."));
        }
        if (!sender.equals(target)) {
            sender.sendMessage(ChatUtil.color("&8[&eSPEED&8] &7Updated speed for &f" + target.getName() + "&7."));
        }
        return true;
    }

    private boolean clear(CommandSender sender, String[] args) {
        Player target = resolveTarget(sender, args, 0);
        if (target == null) return true;
        PlayerInventory inv = target.getInventory();
        inv.clear();
        inv.setArmorContents(null);
        target.updateInventory();
        target.sendMessage(ChatUtil.color("&8[&eCLEAR&8] &7Inventory cleared."));
        if (!sender.equals(target)) {
            sender.sendMessage(ChatUtil.color("&8[&eCLEAR&8] &7Cleared &f" + target.getName() + "&7's inventory."));
        }
        return true;
    }

    private boolean more(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        Player p = (Player) sender;
        ItemStack hand = p.getItemInHand();
        if (hand == null || hand.getType() == org.bukkit.Material.AIR) {
            p.sendMessage(ChatUtil.color("&cHold an item first."));
            return true;
        }
        hand.setAmount(hand.getMaxStackSize());
        p.setItemInHand(hand);
        p.updateInventory();
        p.sendMessage(ChatUtil.color("&8[&eMORE&8] &7Stacked to &a" + hand.getMaxStackSize() + "&7."));
        return true;
    }

    private Player resolveTarget(CommandSender sender, String[] args, int index) {
        if (args.length > index && !isToggleWord(args[index])) {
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

    private static boolean isToggleWord(String s) {
        if (s == null) return false;
        String l = s.toLowerCase(Locale.ROOT);
        return l.equals("on") || l.equals("off") || l.equals("true") || l.equals("false")
                || l.equals("1") || l.equals("0");
    }

    private static boolean isNegative(PotionEffectType type) {
        if (type == null) return false;
        return type.equals(PotionEffectType.POISON)
                || type.equals(PotionEffectType.WITHER)
                || type.equals(PotionEffectType.SLOW)
                || type.equals(PotionEffectType.SLOW_DIGGING)
                || type.equals(PotionEffectType.HARM)
                || type.equals(PotionEffectType.CONFUSION)
                || type.equals(PotionEffectType.BLINDNESS)
                || type.equals(PotionEffectType.HUNGER)
                || type.equals(PotionEffectType.WEAKNESS);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERM)) return Collections.emptyList();
        if (args.length == 1) {
            String a = alias.toLowerCase(Locale.ROOT);
            if (a.equals("fly")) {
                List<String> out = new ArrayList<String>();
                out.add("on");
                out.add("off");
                out.addAll(matchPlayers(args[0]));
                return out;
            }
            if (a.equals("speed") || a.equals("flyspeed") || a.equals("walkspeed")) {
                List<String> nums = new ArrayList<String>();
                for (int i = 1; i <= 10; i++) {
                    String s = String.valueOf(i);
                    if (s.startsWith(args[0])) nums.add(s);
                }
                return nums;
            }
            if (a.equals("more")) return Collections.emptyList();
            return matchPlayers(args[0]);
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
}
