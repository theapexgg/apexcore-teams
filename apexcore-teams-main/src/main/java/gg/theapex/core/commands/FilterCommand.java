package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.FilterGUI;
import gg.theapex.core.managers.FilterManager;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public class FilterCommand implements CommandExecutor {

    private final ApexCore plugin;

    public FilterCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("§cOnly players!");
            return true;
        }

        Player player = (Player) sender;
        FilterManager filter = plugin.getFilterManager();

        if (args.length == 0) {
            // Open the GUI
            plugin.getFilterGUI().open(player);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "gui":
                plugin.getFilterGUI().open(player);
                break;

            case "toggle":
                filter.toggleFilter(player);
                break;

            case "list":
                filter.listFilter(player);
                break;

            case "add":
                if (args.length < 2) {
                    handleAddUsage(player);
                } else if (args[1].equalsIgnoreCase("hand")) {
                    handleAddHand(player, filter);
                } else {
                    filter.addJunkItem(player, args[1].toUpperCase());
                }
                break;

            case "remove":
                if (args.length < 2) {
                    player.sendMessage("§c/filter remove <ITEM>");
                } else {
                    filter.removeJunkItem(player, args[1].toUpperCase());
                }
                break;

            case "guide":
                sendGuide(player);
                break;

            default:
                player.sendMessage("§c/filter [gui|toggle|list|add|remove|guide]");
        }
        return true;
    }

    private void handleAddHand(Player player, FilterManager filter) {
        ItemStack hand = player.getItemInHand();
        if (hand == null || hand.getType() == org.bukkit.Material.AIR) {
            player.sendMessage("§cNothing in hand!");
            return;
        }

        String materialName = hand.getType().name();
        filter.addJunkItem(player, materialName);
    }

    private void handleAddUsage(Player player) {
        player.sendMessage("§cUsage: §f/itemfilter add <ITEM|hand>");
        player.sendMessage("§7• §f/itemfilter add hand §7- Adds held item");
        player.sendMessage("§7• §f/itemfilter add IRON_SWORD §7- Adds by name");
        player.sendMessage("§7• §e/itemfilter guide §7- Full tutorial");
    }

    private void sendGuide(Player player) {
        player.sendMessage(ChatColor.DARK_GRAY + "§m══════════════════════════════");
        player.sendMessage("§6     §lJUNK FILTER §6GUIDE");
        player.sendMessage(ChatColor.DARK_GRAY + "§m══════════════════════════════");
        player.sendMessage("");
        player.sendMessage("§7▸ §f/itemfilter toggle §7- §eEnable/disable filter");
        player.sendMessage("§7▸ §f/itemfilter list §7- §eView filtered items");
        player.sendMessage("");
        player.sendMessage("§a  §lADD ITEMS");
        player.sendMessage("§7▸ §f/itemfilter add hand §7- Hold item + run command");
        player.sendMessage("§7▸ §f/itemfilter add <ITEM> §7- Direct material name");
        player.sendMessage("§7  §eExamples: §fDIRT, STONE, IRON_INGOT");
        player.sendMessage("");
        player.sendMessage("§c  §lREMOVE ITEMS");
        player.sendMessage("§7▸ §f/itemfilter remove <ITEM>");
        player.sendMessage("");
        player.sendMessage(ChatColor.DARK_GRAY + "§m══════════════════════════════");
    }
}
