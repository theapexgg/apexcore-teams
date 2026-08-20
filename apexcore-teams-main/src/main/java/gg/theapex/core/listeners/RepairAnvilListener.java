package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

/**
 * Normal right-click on an anvil opens the vanilla GUI.
 * Shift + left-click runs the same repair flow as {@code /fix}.
 */
public class RepairAnvilListener implements Listener {

    private final ApexCore plugin;

    public RepairAnvilListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onAnvilUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.LEFT_CLICK_BLOCK) return;

        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.ANVIL) return;

        Player player = event.getPlayer();
        if (!player.isSneaking()) return;

        event.setCancelled(true);

        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) {
            player.sendMessage(org.bukkit.ChatColor.RED + "You cannot repair while in combat.");
            return;
        }

        plugin.getRepairManager().handleFixRequest(player, true);
    }
}
