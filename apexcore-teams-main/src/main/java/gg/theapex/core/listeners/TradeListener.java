package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TradeManager;
import gg.theapex.core.managers.TradeManager.TradeSession;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public class TradeListener implements Listener {

    private final ApexCore plugin;

    public TradeListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    /**
     * Handles all interactions within the Trade GUI to ensure
     * competitive integrity and prevent item exploits.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onTradeClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        // 1. Validate Session
        TradeSession session = plugin.getTradeManager().getTrade(player);
        if (session == null) return;

        // Ensure we are strictly dealing with the trade view
        Inventory topInv = event.getView().getTopInventory();
        if (!topInv.equals(session.getGUI())) return;

        // 2. Lockout Check: If trade is counting down, strictly deny ALL interactions
        if (session.isCountingDown()) {
            event.setCancelled(true);
            return;
        }

        // Block click styles that commonly bypass slot guards in 1.8 menus.
        if (event.getClick() == ClickType.NUMBER_KEY
                || event.getClick() == ClickType.DOUBLE_CLICK
                || event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                || event.getAction() == InventoryAction.HOTBAR_SWAP
                || event.getAction() == InventoryAction.HOTBAR_MOVE_AND_READD) {
            event.setCancelled(true);
            player.updateInventory();
            return;
        }

        Inventory clickedInv = event.getClickedInventory();
        if (clickedInv == null) return;

        // --- SCENARIO A: Clicking INSIDE the Trade GUI ---
        if (clickedInv.equals(topInv)) {
            event.setCancelled(true); // Default to protected

            int slot = event.getSlot();

            // Status Button Logic
            if (slot == session.getStatusSlot(player)) {
                session.toggleReady(player);
                return;
            }

            // Partner Slots / Glass / Status -> Deny
            if (!session.isMySlot(player, slot)) {
                return;
            }

            // Own Slots -> Allow modification ONLY if not ready
            if (isPlayerReady(session, player)) {
                player.sendMessage(ChatColor.RED + "You cannot modify items while ready.");
                player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }

            // Allow interaction with own slots (pickup/place)
            event.setCancelled(false);
        }
        // --- SCENARIO B: Clicking inside PLAYER Inventory ---
        else if (clickedInv.equals(event.getView().getBottomInventory())) {
            if (event.getAction() == InventoryAction.DROP_ALL_SLOT || event.getAction() == InventoryAction.DROP_ONE_SLOT) {
                event.setCancelled(true);
                return;
            }

            // Handle Shift-Clicking (Move to Trade)
            if (event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
                event.setCancelled(true); // Cancel vanilla move to prevent glitches

                if (isPlayerReady(session, player)) {
                    player.sendMessage(ChatColor.RED + "You cannot add items while ready.");
                    return;
                }

                ItemStack current = event.getCurrentItem();
                if (current == null || current.getType() == Material.AIR) return;

                // UPDATED: Pass the Raw Slot to ensure the correct item is removed
                boolean success = session.tryAddItem(player, current, event.getRawSlot());

                if (success) {
                    player.playSound(player.getLocation(), Sound.CLICK, 1f, 1f);
                    // CRITICAL: 1.8 Inventory Desync Fix
                    player.updateInventory();
                } else {
                    player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                }
            }
            // ADDITIONAL SAFETY: Force inventory refresh regardless of success
            player.updateInventory();
        }
        // Allow normal inventory management (sorting own inv)
        else {
            event.setCancelled(false);
        }
    }

    /**
     * prevents dragging items across the boundary between inventories
     * which can often bypass click checks.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onTradeDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        TradeSession session = plugin.getTradeManager().getTrade(player);
        if (session == null) return;

        if (!event.getView().getTopInventory().equals(session.getGUI())) return;

        // If dragging involves the top inventory, purely cancel it to be safe.
        // Allowing complex drags in custom GUIs is a primary source of dupes.
        int topSize = event.getView().getTopInventory().getSize();
        boolean involvesTop = event.getRawSlots().stream().anyMatch(s -> s < topSize);
        if (involvesTop) {
            event.setCancelled(true);
        }
    }

    /**
     * Handles safe closure of trades.
     * Checks if the session still exists to avoid loops with TradeManager.cancel()
     */
    @EventHandler
    public void onTradeClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();

        TradeSession session = plugin.getTradeManager().getTrade(player);
        if (session == null) return; // Already handled/cancelled by manager

        // If the GUI being closed is the trade GUI
        if (event.getInventory().equals(session.getGUI())) {
            // "Active" means the manager still tracks it, so this close was
            // triggered by the client (ESC) or another plugin.
            session.cancel("Player closed inventory");
        }
    }

    /**
     * Helper to determine if a player is marked as ready.
     * Checks the metadata (Durability) of the status button since
     * TradeSession doesn't expose a public isReady() getter.
     *
     * Green Clay (5) = Ready
     * Red Clay (14) = Not Ready
     */
    private boolean isPlayerReady(TradeSession session, Player player) {
        int slot = session.getStatusSlot(player);
        ItemStack item = session.getGUI().getItem(slot);
        if (item == null || item.getType() != Material.STAINED_CLAY) return false;
        return item.getDurability() == 5;
    }
}
