package gg.theapex.core.commands;

import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Staff inventory transfer commands:
 * /copyinv <player> copies the target's inventory to the sender.
 * /setinv <player> copies the sender's inventory to the target.
 */
public final class InventoryTransferCommand implements CommandExecutor, TabCompleter {

    private static final String PERMISSION = "apex.admin";

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }

        Player staff = (Player) sender;
        if (args.length != 1) {
            staff.sendMessage(ChatUtil.color("&eUsage: &f/" + label + " <player>"));
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || !target.isOnline()) {
            staff.sendMessage(ChatUtil.color("&cPlayer not found: &f" + args[0]));
            return true;
        }

        if (staff.getUniqueId().equals(target.getUniqueId())) {
            staff.sendMessage(ChatUtil.color("&cChoose another player."));
            return true;
        }

        if (command.getName().equalsIgnoreCase("copyinv")) {
            copyInventory(target, staff);
            staff.sendMessage(ChatUtil.color("&8[&eINVENTORY&8] &7Copied &f"
                    + target.getName() + "&7's inventory to you."));
            LogUtil.logAdminAction(staff.getName(), "Copy Inventory", target.getName());
            return true;
        }

        if (command.getName().equalsIgnoreCase("setinv")) {
            copyInventory(staff, target);
            staff.sendMessage(ChatUtil.color("&8[&eINVENTORY&8] &7Applied your inventory to &f"
                    + target.getName() + "&7."));
            target.sendMessage(ChatUtil.color("&8[&eINVENTORY&8] &7Your inventory was updated by &f"
                    + staff.getName() + "&7."));
            LogUtil.logAdminAction(staff.getName(), "Set Inventory", target.getName());
            return true;
        }

        return false;
    }

    private static void copyInventory(Player source, Player destination) {
        PlayerInventory sourceInventory = source.getInventory();
        PlayerInventory destinationInventory = destination.getInventory();

        destinationInventory.setContents(cloneItems(sourceInventory.getContents()));
        destinationInventory.setArmorContents(cloneItems(sourceInventory.getArmorContents()));
        destinationInventory.setHeldItemSlot(sourceInventory.getHeldItemSlot());
        destination.updateInventory();
    }

    private static ItemStack[] cloneItems(ItemStack[] contents) {
        ItemStack[] copy = new ItemStack[contents.length];
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            copy[slot] = item == null ? null : item.clone();
        }
        return copy;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION) || args.length != 1) {
            return Collections.emptyList();
        }

        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<String>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (sender instanceof Player
                    && player.getUniqueId().equals(((Player) sender).getUniqueId())) {
                continue;
            }
            if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                matches.add(player.getName());
            }
        }
        Collections.sort(matches, String.CASE_INSENSITIVE_ORDER);
        return matches;
    }
}