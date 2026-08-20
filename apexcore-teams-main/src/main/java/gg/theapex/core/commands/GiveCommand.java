package gg.theapex.core.commands;

import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Essentials-style /give and /i (vanilla materials — not Apex giveitem specials).
 */
public class GiveCommand implements CommandExecutor, TabCompleter {

    private static final String PERM = "apex.admin";

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        boolean selfGive = label.equalsIgnoreCase("i") || label.equalsIgnoreCase("item");
        if (selfGive) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatUtil.color("&cPlayers only. Use /give <player> <item>."));
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatUtil.color("&eUsage: &f/i <item> [amount] [data]"));
                return true;
            }
            return give(sender, (Player) sender, args[0],
                    args.length >= 2 ? args[1] : "1",
                    args.length >= 3 ? args[2] : "0");
        }

        // /give <player> <item> [amount] [data]
        if (args.length < 2) {
            sender.sendMessage(ChatUtil.color("&eUsage: &f/give <player> <item> [amount] [data]"));
            sender.sendMessage(ChatUtil.color("&7Self shortcut: &f/i <item> [amount] [data]"));
            return true;
        }
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null || !target.isOnline()) {
            sender.sendMessage(ChatUtil.color("&cPlayer not found."));
            return true;
        }
        return give(sender, target, args[1],
                args.length >= 3 ? args[2] : "1",
                args.length >= 4 ? args[3] : "0");
    }

    private boolean give(CommandSender sender, Player target, String itemToken, String amountToken, String dataToken) {
        ParsedItem parsed = parseItem(itemToken, amountToken, dataToken);
        if (parsed == null) {
            sender.sendMessage(ChatUtil.color("&cUnknown item: &f" + itemToken));
            return true;
        }

        ItemStack stack = new ItemStack(parsed.material, parsed.amount, parsed.data);
        StackableItemUtil.giveToPlayer(target, stack);

        String nice = parsed.material.name().toLowerCase(Locale.ROOT) + (parsed.data != 0 ? ":" + parsed.data : "");
        target.sendMessage(ChatUtil.color("&8[&eGIVE&8] &7Received &a" + parsed.amount + "x &f" + nice + "&7."));
        if (!sender.equals(target)) {
            sender.sendMessage(ChatUtil.color("&8[&eGIVE&8] &7Gave &a" + parsed.amount + "x &f" + nice
                    + " &7to &f" + target.getName() + "&7."));
        }
        return true;
    }

    private static ParsedItem parseItem(String itemToken, String amountToken, String dataToken) {
        if (itemToken == null) return null;
        String raw = itemToken.trim();
        short data = 0;
        String matPart = raw;

        if (raw.contains(":")) {
            String[] split = raw.split(":", 2);
            matPart = split[0];
            try {
                data = Short.parseShort(split[1]);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }

        Material material = matchMaterial(matPart);
        if (material == null || material == Material.AIR) return null;

        int amount = 1;
        try {
            amount = Integer.parseInt(amountToken);
        } catch (NumberFormatException ignored) {
            amount = 1;
        }
        if (amount < 1) amount = 1;
        if (amount > 2304) amount = 2304; // 36*64

        if (!raw.contains(":")) {
            try {
                data = Short.parseShort(dataToken);
            } catch (NumberFormatException ignored) {
                data = 0;
            }
        }
        if (data < 0) data = 0;

        return new ParsedItem(material, amount, data);
    }

    @SuppressWarnings("deprecation")
    private static Material matchMaterial(String token) {
        if (token == null) return null;
        String t = token.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        Material byName = Material.matchMaterial(t);
        if (byName != null) return byName;
        try {
            int id = Integer.parseInt(t);
            return Material.getMaterial(id);
        } catch (Exception ignored) {
            return null;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERM)) return Collections.emptyList();
        boolean self = alias.equalsIgnoreCase("i") || alias.equalsIgnoreCase("item");
        if (!self && args.length == 1) return matchPlayers(args[0]);
        int itemIndex = self ? 0 : 1;
        if (args.length == itemIndex + 1) return matchMaterials(args[itemIndex]);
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

    private static List<String> matchMaterials(String prefix) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toUpperCase(Locale.ROOT);
        for (Material m : Material.values()) {
            if (m.name().startsWith(p) && out.size() < 40) out.add(m.name());
        }
        return out;
    }

    private static final class ParsedItem {
        final Material material;
        final int amount;
        final short data;

        ParsedItem(Material material, int amount, short data) {
            this.material = material;
            this.amount = amount;
            this.data = data;
        }
    }
}
