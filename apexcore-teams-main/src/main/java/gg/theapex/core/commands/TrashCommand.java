package gg.theapex.core.commands;

import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;

public class TrashCommand implements CommandExecutor, Listener {

    private static final String TITLE = "§4§lTrash §8— §7Drop items to delete";

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        Player p = (Player) sender;
        Inventory trash = Bukkit.createInventory(null, 27, TITLE);
        p.openInventory(trash);
        return true;
    }

    @EventHandler
    public void onClose(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player)) return;
        if (!e.getInventory().getTitle().equals(TITLE)) return;
        e.getInventory().clear();
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTitle().equals(TITLE)) {
            // Allow placing / removing from trash freely; items are cleared on close
            if (e.getClickedInventory() == null) return;
            if (!e.getClickedInventory().getTitle().equals(TITLE)) {
                // Clicks on the player inventory side are allowed (place items into trash)
            }
        }
    }
}
