package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.VaultManager;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class VaultListener implements Listener {
    private final ApexCore plugin;
    private final VaultManager vaultManager;

    public VaultListener(ApexCore plugin) {
        this.plugin = plugin;
        this.vaultManager = plugin.getVaultManager();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();

        String title = event.getView().getTitle();
        if (!VaultManager.isVaultTitle(title)) return;

        try {
            String[] parts = title.split("#");
            if (parts.length < 2) {
                vaultManager.forceCloseVault(player); // Failsafe
                return;
            }

            int vaultId = Integer.parseInt(parts[1].trim());
            vaultManager.saveVault(player, vaultId, event.getInventory());
        } catch (Exception e) {
            plugin.getLogger().severe("Error saving vault for " + player.getName() + ": " + e.getMessage());
            vaultManager.forceCloseVault(player); // Release lock to prevent player getting stuck
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        // Persist before releasing the session — a quit that skips InventoryClose
        // used to keep the old vault in Mongo while items were already in inventory.
        vaultManager.persistOpenIfAny(event.getPlayer(), true);
        vaultManager.forceCloseVault(event.getPlayer());
    }
}
