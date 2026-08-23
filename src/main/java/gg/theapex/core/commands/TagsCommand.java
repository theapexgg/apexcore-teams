package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.ChatTag;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * APEX Tags Command - Player tag management & admin tools
 *
 * Player Commands:
 *   /tags              - Open tag selection GUI
 *   /tags clear        - Clear active tag
 *
 * Admin Commands:
 *   /tags edit                         - Open tags editor GUI
 *   /tags give <player> <tagId>        - Give tag to player directly
 *   /tags voucher <tagId> [player]     - Give tag voucher item
 *   /tags reload                       - Reload tags.yml
 *   /tags list                         - List all tag IDs
 *   /tags info <tagId>                 - Show tag details
 */
public class TagsCommand implements CommandExecutor, TabCompleter {
    private final ApexCore plugin;
    private static final String PREFIX = ChatColor.translateAlternateColorCodes('&', "&6&lAPEX &8\u00BB &7");

    public TagsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // ─── No arguments: Open GUI ──────────────────────────────────────────
        if (args.length == 0) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Players only.");
                return true;
            }
            Player player = (Player) sender;
            plugin.getChatTagManager().openTagsGUI(player);
            return true;
        }

        String sub = args[0].toLowerCase();

        // ─── Player: clear active tag ────────────────────────────────────────
        if (sub.equals("clear")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Players only.");
                return true;
            }
            Player player = (Player) sender;
            plugin.getChatTagManager().setActiveTag(player, "default");
            player.sendMessage(PREFIX + ChatColor.GRAY + "Cleared active tag.");
            return true;
        }

        // ═════════════════════════════════════════════════════════════════════
        //  ADMIN COMMANDS
        // ═════════════════════════════════════════════════════════════════════

        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Unknown subcommand. Use /tags to open the menu.");
            return true;
        }

        // ─── Admin: edit / editor / admin ────────────────────────────────────
        if (sub.equals("edit") || sub.equals("editor") || sub.equals("admin")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Players only.");
                return true;
            }
            if (plugin.getTagsAdminGUI() == null) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Tags editor is not loaded.");
                return true;
            }
            plugin.getTagsAdminGUI().openMain((Player) sender);
            return true;
        }

        // ─── Admin: give <player> <tagId> ────────────────────────────────────
        if (sub.equals("give")) {
            if (args.length < 3) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /tags give <player> <tagId>");
                return true;
            }
            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Player not found.");
                return true;
            }
            String tagId = args[2].toLowerCase();
            ChatTag tag = plugin.getChatTagManager().getTag(tagId);
            if (tag == null) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Tag '" + tagId + "' does not exist.");
                return true;
            }
            boolean success = plugin.getChatTagManager().unlockTagViaVoucher(target, tagId);
            if (success) {
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Gave tag '" + ChatColor.stripColor(tag.displayName)
                        + "' to " + target.getName() + ".");
            }
            return true;
        }

        // ─── Admin: voucher <tagId> [player] ─────────────────────────────────
        if (sub.equals("voucher")) {
            if (args.length < 2) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /tags voucher <tagId> [player]");
                return true;
            }
            String tagId = args[1].toLowerCase();
            ChatTag tag = plugin.getChatTagManager().getTag(tagId);
            if (tag == null) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Tag '" + tagId + "' does not exist.");
                return true;
            }

            Player target = (args.length >= 3)
                    ? Bukkit.getPlayer(args[2])
                    : (sender instanceof Player ? (Player) sender : null);

            if (target == null) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Player not found or not specified.");
                return true;
            }

            ItemStack voucher = plugin.getItemManager().createTagVoucher(tagId, ChatColor.stripColor(tag.displayName));
            target.getInventory().addItem(voucher);
            sender.sendMessage(PREFIX + ChatColor.GREEN + "Gave " + ChatColor.stripColor(tag.displayName)
                    + " voucher to " + target.getName() + ".");
            if (!sender.equals(target)) {
                target.sendMessage(PREFIX + ChatColor.GRAY + "You received a "
                        + ChatColor.stripColor(tag.displayName) + " tag voucher!");
            }
            return true;
        }

        // ─── Admin: reload ───────────────────────────────────────────────────
        if (sub.equals("reload")) {
            plugin.getChatTagManager().loadTags();
            sender.sendMessage(PREFIX + ChatColor.GREEN + "Reloaded tags.yml successfully.");
            return true;
        }

        // ─── Admin: list ─────────────────────────────────────────────────────
        if (sub.equals("list")) {
            List<String> ids = Arrays.asList(plugin.getChatTagManager().getAllTags().stream()
                    .map(t -> t.id)
                    .toArray(String[]::new));
            sender.sendMessage(PREFIX + ChatColor.YELLOW + "All Tag IDs (" + ids.size() + "):");
            sender.sendMessage(ChatColor.GRAY + String.join(", ", ids));
            return true;
        }

        // ─── Admin: info <tagId> ─────────────────────────────────────────────
        if (sub.equals("info")) {
            if (args.length < 2) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /tags info <tagId>");
                return true;
            }
            String tagId = args[1].toLowerCase();
            ChatTag tag = plugin.getChatTagManager().getTag(tagId);
            if (tag == null) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Tag '" + tagId + "' not found.");
                return true;
            }

            sender.sendMessage("");
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m-----------------------------"));
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "  &6&lTag Info &8• &f" + tag.id));
            sender.sendMessage("");
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "  &7Display:     " + tag.displayName));
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "  &7Formatted:   " + tag.formattedTag));
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "  &7Description: " + tag.description));
            sender.sendMessage("");
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "  &7Purchaseable:  " + (tag.purchaseable ? "&aYes" : "&cNo")));
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "  &7Voucher Req:   " + (tag.voucherRequired ? "&aYes" : "&cNo")));
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "  &7Cost:         " + (tag.costDollars > 0 ? "&a$" + tag.costDollars : "&7N/A")));
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "  &7Free:         " + (tag.free ? "&aYes" : "&cNo")));
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m-----------------------------"));
            sender.sendMessage("");
            return true;
        }

        // ─── Unknown subcommand ──────────────────────────────────────────────
        sender.sendMessage(PREFIX + ChatColor.RED + "Unknown subcommand.");
        sender.sendMessage(ChatColor.GRAY + "Admin: /tags [edit|give|voucher|reload|list|info]");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<String>(Arrays.asList("clear"));
            if (sender.hasPermission("apex.admin")) {
                subs.addAll(Arrays.asList("give", "voucher", "reload", "list", "info"));
            }
            return filter(args[0], subs);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("give")) {
                return matchPlayers(args[1]);
            }
            if (sub.equals("voucher") || sub.equals("info")) {
                List<String> out = new ArrayList<String>();
                String p = args[1].toLowerCase();
                for (ChatTag t : plugin.getChatTagManager().getAllTags()) {
                    if (t.id.startsWith(p)) out.add(t.id);
                }
                return out;
            }
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            List<String> out = new ArrayList<String>();
            String p = args[2].toLowerCase();
            for (ChatTag t : plugin.getChatTagManager().getAllTags()) {
                if (t.id.startsWith(p)) out.add(t.id);
            }
            return out;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("voucher")) {
            return matchPlayers(args[2]);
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

    private List<String> matchPlayers(String prefix) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
        }
        return out;
    }
}

