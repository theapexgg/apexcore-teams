package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.KitManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class KitCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = ChatUtil.channel("KITS");

    private final ApexCore plugin;

    public KitCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // ── Staff sub-commands (runnable from console too) ────────────────────
        if (args.length >= 1) {
            String sub = args[0].toLowerCase();

            if (sub.equals("admin") || sub.equals("a") || sub.equals("editor")) {
                if (!sender.hasPermission("apex.admin")) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "No permission.");
                    return true;
                }
                if (!(sender instanceof Player)) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "Run in-game.");
                    return true;
                }
                plugin.getKitEditorGUIHandler().openList((Player) sender);
                return true;
            }

            if (sub.equals("reload")) {
                if (!sender.hasPermission("apex.admin")) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "No permission.");
                    return true;
                }
                plugin.getKitManager().reloadFromConfig();
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Reloaded kits from kits.yml.");
                return true;
            }

            if (sub.equals("give")) {
                if (!sender.hasPermission("apex.admin")) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "No permission.");
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /kit give <player> <kitId>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "Player not found: " + args[1]);
                    return true;
                }
                String kitId = args[2].toLowerCase();
                KitManager.Kit kit = plugin.getKitManager().getKit(kitId);
                if (kit == null) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "Unknown kit: " + kitId);
                    return true;
                }
                // claimVoucherKit bypasses cooldown/rank/level — admin override.
                plugin.getKitManager().claimVoucherKit(target, kitId);
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Gave " + kit.getDisplayName()
                        + ChatColor.GREEN + " to " + ChatColor.WHITE + target.getName() + ChatColor.GREEN + ".");
                return true;
            }
        }

        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
            p.sendMessage(ChatUtil.channel("KITS") + ChatUtil.color("&cYou cannot change kits while in combat."));
            return true;
        }

        // /kit <id> — direct equip shortcut
        if (args.length >= 1) {
            String id = args[0].toLowerCase();
            KitManager.Kit kit = plugin.getKitManager().getKit(id);
            if (kit == null) {
                p.sendMessage(ChatUtil.channel("KITS") + ChatUtil.color("&cKit &f" + id + " &cnot found. Use &f/kit &cto browse."));
                return true;
            }
            plugin.getKitManager().claimKitByExternal(p, id);
            return true;
        }

        plugin.getKitManager().openHubGUI(p);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(plugin.getKitManager().getEditableKitIds());
            subs.add("admin");
            subs.add("reload");
            if (sender.hasPermission("apex.admin")) subs.add("give");
            return filter(args[0], subs);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            return matchPlayers(args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            return filter(args[2], plugin.getKitManager().getEditableKitIds());
        }
        return Collections.emptyList();
    }

    private List<String> filter(String prefix, List<String> options) {
        List<String> out = new ArrayList<>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (String o : options) {
            if (o.toLowerCase().startsWith(p)) out.add(o);
        }
        return out;
    }

    private List<String> matchPlayers(String prefix) {
        List<String> out = new ArrayList<>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
        }
        return out;
    }
}
