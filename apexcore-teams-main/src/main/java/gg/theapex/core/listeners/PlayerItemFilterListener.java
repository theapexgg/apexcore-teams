package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.FilterManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerPickupItemEvent;

public class PlayerItemFilterListener implements Listener {

    private final ApexCore plugin;

    public PlayerItemFilterListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // FIXED: Item Filter deletes items
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(PlayerPickupItemEvent event) {
        Player player = event.getPlayer();
        // Null check for safety
        if (event.getItem() == null || event.getItem().getItemStack() == null) return;

        Material material = event.getItem().getItemStack().getType();

        FilterManager filter = plugin.getFilterManager();
        if (filter.shouldBlockPickup(player, material)) {
            // Stop the pickup event
            event.setCancelled(true);

            // REMOVED: event.getItem().remove();
            // This line was permanently deleting the item entity from the world.
            // By removing it, the item stays on the ground (clientside and serverside).

            // OPTIONAL: Prevent pickup spam sound/lag
            // If the item is blocked, you might want to set a small temporary pickup delay
            // so the event doesn't fire 20 times a second while standing on it.
            // Note: This affects everyone, so only use if 'Filter' implies 'Global Trash'.
            // if (filter.isGlobalTrash(material)) {
            //     event.getItem().setPickupDelay(20);
            // }
        }
    }
}
