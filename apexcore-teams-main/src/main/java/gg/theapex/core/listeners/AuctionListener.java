package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.auction.AuctionItem;
import gg.theapex.core.commands.AuctionCommand;
import gg.theapex.core.gui.AuctionGUI;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class AuctionListener implements Listener {

    private final ApexCore plugin;

    public AuctionListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // High priority to override other plugins interfering
    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        String title = ChatColor.stripColor(e.getView().getTitle());
        if (title.contains("Auctions - Page") || title.contains("Collection Bin")) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();

        // Strip colors to ensure clean matching
        String title = ChatColor.stripColor(e.getView().getTitle());

        // --- MATCH EITHER MAIN GUI OR BIN ---
        if (e.getView().getTopInventory().getHolder() instanceof AuctionCommand.StaffCollectionBinHolder) {
            e.setCancelled(true);
            return;
        }

        if (title.contains("Auctions - Page") || title.contains("Collection Bin")) {

            // 1. SECURITY: CANCEL EVERYTHING IMMEDIATELY
            e.setCancelled(true);

            // 2. Prevent Hotbar Swapping (Number keys)
            if (e.getClick() == ClickType.NUMBER_KEY || e.getClick() == ClickType.UNKNOWN) {
                return;
            }

            // 3. Prevent clicking outside or null items
            if (e.getClickedInventory() == null) return;
            // Only allow logic if clicking the Top Inventory (The GUI), not player inventory
            if (!e.getClickedInventory().equals(e.getView().getTopInventory())) return;

            ItemStack clicked = e.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR || clicked.getType() == Material.STAINED_GLASS_PANE) return;

            // --- LOGIC FOR COLLECTION BIN ---
            if (title.contains("Collection Bin")) {
                // Claim Logic
                if (plugin.getAuctionManager().claimItem(p, clicked)) {
                    p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1f);

                    // Refresh view
                    List<ItemStack> items = plugin.getAuctionManager().getCollectionBin(p.getUniqueId());
                    e.getInventory().clear();
                    for (ItemStack item : items) {
                        if (e.getInventory().firstEmpty() != -1) e.getInventory().addItem(item);
                    }
                }
                return;
            }

            // --- LOGIC FOR MAIN AUCTION PAGE ---
            int slot = e.getSlot();
            int page = getPageFromTitle(title);

            // Navigation: Previous Page
            if (slot == 45 && clicked.getType() == Material.PAPER) {
                AuctionGUI.open(p, page - 1);
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                return;
            }

            // Navigation: Next Page
            if (slot == 53 && clicked.getType() == Material.PAPER) {
                AuctionGUI.open(p, page + 1);
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                return;
            }

            // Button: Collection Bin
            if (slot == 52 && clicked.getType() == Material.CHEST) {
                p.closeInventory();
                p.performCommand("ah bin"); // Trigger the command logic for bin
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                return;
            }

            // Button: Refresh (Skull or middle button)
            if (slot == 49) {
                AuctionGUI.open(p, page);
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                return;
            }

            // Item Interaction (Slots 0-44)
            if (slot < 45) {
                List<AuctionItem> allItems = new ArrayList<>(plugin.getAuctionManager().getActiveAuctions());
                Collections.reverse(allItems); // Sync sort with GUI

                int startIndex = (page - 1) * 45;
                int itemIndex = startIndex + slot;

                if (itemIndex < allItems.size()) {
                    AuctionItem target = allItems.get(itemIndex);

                    // Seller Cancel Logic
                    if (target.getSeller().equals(p.getUniqueId())) {
                        plugin.getAuctionManager().expireAuction(target);
                        p.sendMessage(ChatUtil.color("&aAuction cancelled. Item moved to &f/ah bin"));
                        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 2f);
                        AuctionGUI.open(p, page);
                    }
                    // Buyer Purchase Logic
                    else {
                        plugin.getAuctionManager().purchase(p, target);
                        // Sound and msg handled in manager
                        AuctionGUI.open(p, page);
                    }
                }
            }
        }
    }

    private int getPageFromTitle(String title) {
        try {
            // Title is already stripped of color: "Auctions - Page 1"
            return Integer.parseInt(title.replace("Auctions - Page ", ""));
        } catch (Exception e) {
            return 1;
        }
    }
}