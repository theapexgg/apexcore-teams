package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps shop/crate/drop pearls (and other vanilla stackables) mergeable in player inventories.
 */
public class StackableItemListener implements Listener {

    private final ApexCore plugin;
    private final Set<UUID> consolidatePending = ConcurrentHashMap.newKeySet();

    public StackableItemListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    /**
     * Only re-give items that still carry shop/crate display names. Plain ground drops (e.g. shot arrows)
     * must use vanilla pickup — cancelling and re-giving while the entity stays causes infinite dupes.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(PlayerPickupItemEvent event) {
        ItemStack stack = event.getItem().getItemStack();
        if (!StackableItemUtil.needsNormalization(stack)) return;

        event.setCancelled(true);
        event.getItem().remove();
        StackableItemUtil.giveToPlayer(event.getPlayer(), stack);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        ItemStack slotItem = null;
        if (event.getClickedInventory() != null) {
            slotItem = event.getClickedInventory().getItem(event.getSlot());
        }
        if (!StackableItemUtil.needsNormalization(event.getCurrentItem())
                && !StackableItemUtil.needsNormalization(event.getCursor())
                && !StackableItemUtil.needsNormalization(slotItem)) {
            return;
        }
        scheduleConsolidate((Player) event.getWhoClicked());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!StackableItemUtil.needsNormalization(event.getOldCursor())) return;
        scheduleConsolidate((Player) event.getWhoClicked());
    }

    private void scheduleConsolidate(Player player) {
        UUID id = player.getUniqueId();
        if (!consolidatePending.add(id)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            consolidatePending.remove(id);
            if (!player.isOnline()) return;
            StackableItemUtil.consolidateInventory(player);
        });
    }

}
