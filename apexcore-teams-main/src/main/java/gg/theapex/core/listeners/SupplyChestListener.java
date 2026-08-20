package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.envoy.ApexEnvoy;
import gg.theapex.core.managers.SupplyCacheManager;
import gg.theapex.core.managers.SupplySignalManager;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;

public class SupplyChestListener implements Listener {

    private final ApexCore plugin;

    public SupplyChestListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCacheInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK) return;

        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.CHEST) return;
        if (!isSupplyCache(block)) return;

        event.setCancelled(true);
        tryClaim(event.getPlayer(), block);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCacheInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof Chest)) return;

        Chest chest = (Chest) event.getInventory().getHolder();
        Block block = chest.getBlock();
        if (!isSupplyCache(block)) return;

        event.setCancelled(true);
        tryClaim((Player) event.getPlayer(), block);
    }

    private boolean isSupplyCache(Block block) {
        SupplyCacheManager cacheMgr = plugin.getSupplyCacheManager();
        if (cacheMgr != null && cacheMgr.isAdminTestChest(block.getLocation())) return true;

        ApexEnvoy envoy = plugin.getEnvoyManager();
        SupplySignalManager signal = plugin.getSupplySignalManager();
        if (envoy != null && envoy.isEnvoyCacheChest(block.getLocation())) return true;
        return signal != null && signal.isSupplyCacheChest(block.getLocation());
    }

    private void tryClaim(Player player, Block block) {
        SupplyCacheManager cacheMgr = plugin.getSupplyCacheManager();
        if (cacheMgr != null && cacheMgr.isAdminTestChest(block.getLocation())) {
            cacheMgr.tryClaimAdminTestCache(player, block);
            return;
        }

        ApexEnvoy envoy = plugin.getEnvoyManager();
        if (envoy != null && envoy.isEnvoyCacheChest(block.getLocation())) {
            envoy.tryClaimCache(player, block);
            return;
        }

        SupplySignalManager signal = plugin.getSupplySignalManager();
        if (signal != null && signal.isSupplyCacheChest(block.getLocation())) {
            signal.tryClaimCache(player, block);
        }
    }
}
