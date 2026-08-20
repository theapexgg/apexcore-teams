package gg.theapex.core.listeners;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public class SupplySignalListener implements Listener {

    private final ApexCore plugin;

    public SupplySignalListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFlareInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!event.hasItem()) return;

        ItemStack item = event.getItem();
        if (plugin.getSupplySignalManager().isFlare(item)) {
            event.setCancelled(true);

            Player player = event.getPlayer();
            Block clickedBlock = event.getClickedBlock();
            BlockFace face = event.getBlockFace();
            Block targetBlock = clickedBlock.getRelative(face);

            if (isInBlockedRegion(player)) {
                player.sendMessage(ChatUtil.color("&6&lAPEX &8» &cSupply signals cannot be used here."));
                return;
            }

            if (targetBlock.getType() != Material.AIR) {
                player.sendMessage(ChatUtil.color("&6&lAPEX &8» &cPlace on open ground."));
                return;
            }

            boolean success = plugin.getSupplySignalManager().startSignal(targetBlock.getLocation(), player);

            if (success) {
                if (item.getAmount() > 1) {
                    item.setAmount(item.getAmount() - 1);
                } else {
                    player.setItemInHand(null);
                }
                player.updateInventory();
            } else {
                player.sendMessage(ChatUtil.color("&6&lAPEX &8» &cCannot place a supply signal here."));
            }
        }
    }

    private boolean isInBlockedRegion(Player p) {
        if (plugin.getSupplyCacheManager() == null) {
            return isRegionNamed(p, "spawn");
        }
        List<String> blocked = plugin.getSupplyCacheManager().getSignalSettings().getBlockedRegions();
        if (blocked == null || blocked.isEmpty()) return false;
        RegionManager manager = WGBukkit.getRegionManager(p.getWorld());
        if (manager == null) return false;
        ApplicableRegionSet set = manager.getApplicableRegions(p.getLocation());
        for (ProtectedRegion region : set) {
            for (String blockedId : blocked) {
                if (region.getId().equalsIgnoreCase(blockedId)) return true;
            }
        }
        return false;
    }

    private boolean isRegionNamed(Player p, String regionId) {
        RegionManager manager = WGBukkit.getRegionManager(p.getWorld());
        if (manager == null) return false;
        ApplicableRegionSet set = manager.getApplicableRegions(p.getLocation());
        for (ProtectedRegion region : set) {
            if (region.getId().equalsIgnoreCase(regionId)) return true;
        }
        return false;
    }
}
