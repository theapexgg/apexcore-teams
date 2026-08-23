package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.AuctionGUI;
import gg.theapex.core.managers.AuctionManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class AuctionCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public AuctionCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player p = (Player) sender;

        // Default: Open Main GUI
        if (args.length == 0) {
            AuctionGUI.open(p, 1);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "sell":
                handleSell(p, args);
                break;
            case "bin":
            case "collect":
            case "expired":
                openCollectionBin(p);
                break;
            default:
                sendHelp(p);
                break;
        }
        return true;
    }

    private void handleSell(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage(ChatColor.RED + "Usage: /ah sell <price>");
            return;
        }

        // Reject scientific-notation prices (e.g. "1e10") before parsing —
        // Double.parseDouble accepts them but they can bypass the MAX_PRICE cap
        // when the string looks small at first glance (e.g. "9e7" > MAX_PRICE).
        String rawPrice = args[1];
        if (rawPrice.toLowerCase().contains("e") || rawPrice.contains("E")) {
            p.sendMessage(ChatColor.RED + "Scientific notation is not allowed. Enter a plain number.");
            return;
        }

        double price;
        try {
            price = Double.parseDouble(rawPrice);
        } catch (NumberFormatException e) {
            p.sendMessage(ChatColor.RED + "Invalid price format.");
            return;
        }

        if (Double.isNaN(price) || Double.isInfinite(price)) {
            p.sendMessage(ChatColor.RED + "Invalid price value.");
            return;
        }

        if (price < 10) {
            p.sendMessage(ChatColor.RED + "Minimum price is $10.");
            return;
        }

        if (price > AuctionManager.MAX_PRICE) {
            p.sendMessage(ChatColor.RED + "Maximum listing price is $" + AuctionManager.formatCurrency(AuctionManager.MAX_PRICE) + ".");
            return;
        }

        ItemStack hand = p.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            p.sendMessage(ChatColor.RED + "You must hold an item to sell.");
            return;
        }

        // Only remove the item from the seller's hand if the listing was
        // actually accepted — otherwise we'd dupe/destroy the item.
        boolean listed = plugin.getAuctionManager().createAuction(p, hand, price);
        if (!listed) {
            p.sendMessage(ChatColor.RED + "Your listing was rejected (invalid price or item).");
            return;
        }
        p.setItemInHand(new ItemStack(Material.AIR));
        double feePct = plugin.getConfig().getDouble("economy.auction-listing-fee-percent", 2.0);
        p.sendMessage(ChatColor.GREEN + "Item listed for $" + AuctionManager.formatCurrency(price));
        if (feePct > 0) {
            p.sendMessage(ChatColor.GRAY + "Sale fee: " + feePct + "% deducted from your payout when this sells.");
        }
    }

    public static final class StaffCollectionBinHolder implements InventoryHolder {
        public final UUID targetUuid;
        public final String targetName;

        public StaffCollectionBinHolder(UUID targetUuid, String targetName) {
            this.targetUuid = targetUuid;
            this.targetName = targetName;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static String staffCollectionBinTitle(String targetName) {
        return ChatUtil.color("&8Collection Bin &7» &f" + targetName);
    }

    public static void openStaffCollectionBin(Player staff, ApexCore plugin, UUID targetUuid, String targetName) {
        List<ItemStack> items = plugin.getAuctionManager().getCollectionBin(targetUuid);

        Inventory inv = plugin.getServer().createInventory(
                new StaffCollectionBinHolder(targetUuid, targetName), 54, staffCollectionBinTitle(targetName));

        for (ItemStack item : items) {
            if (item != null && inv.firstEmpty() != -1) {
                inv.addItem(item.clone());
            }
        }

        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta meta = info.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lSTAFF VIEW"));
        meta.setLore(Arrays.asList(
                ChatUtil.color("&7Player: &f" + targetName),
                ChatUtil.color("&7Items in bin: &e" + items.size()),
                ChatUtil.color("&8Read-only — player claims via &e/ah bin")
        ));
        info.setItemMeta(meta);
        inv.setItem(49, info);

        staff.openInventory(inv);
    }

    private void openCollectionBin(Player p) {
        List<ItemStack> items = plugin.getAuctionManager().getCollectionBin(p.getUniqueId());

        if (items.isEmpty()) {
            p.sendMessage(ChatColor.YELLOW + "Your collection bin is empty.");
            return;
        }

        Inventory inv = plugin.getServer().createInventory(null, 54, ChatUtil.color("&8Collection Bin"));
        for (ItemStack item : items) {
            if (inv.firstEmpty() != -1) inv.addItem(item);
        }

        p.openInventory(inv);
    }

    private void sendHelp(Player p) {
        p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "Auction House Help:");
        p.sendMessage(ChatColor.YELLOW + "/ah" + ChatColor.GRAY + " - Open Market");
        p.sendMessage(ChatColor.YELLOW + "/ah sell <price>" + ChatColor.GRAY + " - Sell Item");
        p.sendMessage(ChatColor.YELLOW + "/ah bin" + ChatColor.GRAY + " - Collect Items");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<String>(Arrays.asList("sell", "bin", "collect", "expired"));
            String p = args[0].toLowerCase();
            List<String> out = new ArrayList<String>();
            for (String s : subs) {
                if (s.startsWith(p)) out.add(s);
            }
            return out;
        }
        return Collections.emptyList();
    }
}