package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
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

public class ApexPassCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public ApexPassCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length == 0 || args[0].equalsIgnoreCase("gui")) {
            plugin.getApexPassMenu().open(p);
            return true;
        }

        // --- ADMIN: RELOAD YAML CONFIG ---
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            plugin.getApexPassManager().loadRewardsConfig();
            p.sendMessage(ChatColor.GREEN + "Successfully reloaded battlepass_rewards.yml!");
            return true;
        }

        if (args[0].equalsIgnoreCase("editor") || args[0].equalsIgnoreCase("edit")) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (plugin.getBattlePassEditorGUI() == null) {
                p.sendMessage(ChatColor.RED + "Pass editor is not loaded.");
                return true;
            }
            int start = 1;
            if (args.length > 1) {
                try {
                    start = Integer.parseInt(args[1]);
                } catch (NumberFormatException ignored) {
                    start = 1;
                }
            }
            plugin.getBattlePassEditorGUI().openTrack(p, start, false);
            return true;
        }

        // --- ADMIN: GRANT APEX+ ---
        if (args.length > 1 && args[0].equalsIgnoreCase("grant")) {
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                p.sendMessage(ChatColor.RED + "Player not found.");
                return true;
            }

            plugin.getPlayerDataManager().setApexPlus(target.getUniqueId(), true);

            target.sendMessage(color("&8&m----------------------------"));
            target.sendMessage(ChatColor.GOLD + "  CONGRATULATIONS!");
            target.sendMessage(ChatColor.YELLOW + "  You have unlocked " + ChatColor.BOLD + "APEX+ PASS");
            target.sendMessage(ChatColor.GRAY + "  Type /apexpass or /pass help to claim your premium rewards!");
            target.sendMessage(color("&8&m----------------------------"));

            p.sendMessage(ChatColor.GREEN + "Granted Apex+ to " + target.getName());
            return true;
        }

        // --- PLAYER: CLAIM ALL ---
        if (args.length > 0 && args[0].equalsIgnoreCase("claim")) {
            plugin.getApexPassManager().tryClaimReward(p);
            return true;
        }

        // --- FALLBACK INFO ---
        int level = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
        boolean hasPlus = plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId());

        p.sendMessage(color("&8&m----------------------------"));
        p.sendMessage(color("&6&lTHE APEX &8» &eBattle Pass"));
        p.sendMessage("");
        p.sendMessage(ChatColor.GRAY + " Level: " + ChatColor.WHITE + level);
        p.sendMessage(ChatColor.GRAY + " My Pass: " + (hasPlus ? ChatColor.GOLD + "" + ChatColor.BOLD + "APEX+ (Premium)" : ChatColor.YELLOW + "Regular"));
        p.sendMessage("");
        p.sendMessage(ChatColor.YELLOW + " /pass " + ChatColor.GRAY + "- Open Pass Menu");
        p.sendMessage(ChatColor.YELLOW + " /pass claim " + ChatColor.GRAY + "- Quick Claim All");
        if (p.hasPermission("apex.admin")) {
            p.sendMessage(ChatColor.RED + " /pass reload " + ChatColor.GRAY + "- Reload config");
            p.sendMessage(ChatColor.RED + " /pass editor " + ChatColor.GRAY + "- Edit live rewards");
        }
        p.sendMessage(color("&8&m----------------------------"));

        return true;
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<String>(Arrays.asList("gui", "claim"));
            if (sender.hasPermission("apex.admin")) {
                subs.add("reload");
                subs.add("grant");
                subs.add("editor");
                subs.add("edit");
            }
            return filter(args[0], subs);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("grant")) {
            List<String> out = new ArrayList<String>();
            String p = args[1].toLowerCase();
            for (Player pl : Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
            }
            return out;
        }
        return Collections.emptyList();
    }

    private List<String> filter(String prefix, List<String> options) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (String o : options) {
            if (o.toLowerCase().startsWith(p)) out.add(o);
        }
        return out;
    }
}
