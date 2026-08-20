package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.MoneyPouchManager;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MoneyPouchListener implements Listener {

    private final ApexCore plugin;
    private final Set<UUID> processedThisTick = ConcurrentHashMap.newKeySet();

    public MoneyPouchListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPouchUse(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        MoneyPouchManager manager = plugin.getMoneyPouchManager();
        if (manager == null || !manager.isEnabled()) {
            return;
        }

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        ItemStack item = event.getItem();
        if (item == null || item.getType() == org.bukkit.Material.AIR) {
            item = player.getItemInHand();
        }
        if (!manager.isMoneyPouch(item)) {
            return;
        }

        // Always cancel pouch interacts so the ender chest never places / opens.
        event.setCancelled(true);
        event.setUseItemInHand(Event.Result.DENY);
        if (action == Action.RIGHT_CLICK_BLOCK) {
            event.setUseInteractedBlock(Event.Result.DENY);
        }

        // Block spam while a reveal is already running (full animation, not 2 ticks).
        if (manager.hasPendingOpen(uuid)) {
            player.sendMessage(ChatColor.RED + "Wait for your current money pouch to finish opening!");
            return;
        }

        if (processedThisTick.contains(uuid)) {
            return;
        }
        processedThisTick.add(uuid);
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> processedThisTick.remove(uuid), 2L);

        if (plugin.getConfig().getBoolean("money-pouches.block-in-combat", true)
                && plugin.getCombatManager() != null
                && plugin.getCombatManager().isTagged(player)) {
            player.sendMessage(ChatColor.RED + "You cannot open a money pouch while combat tagged.");
            return;
        }

        manager.openPouch(player, item);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        MoneyPouchManager manager = plugin.getMoneyPouchManager();
        if (manager == null || !manager.isEnabled()) {
            return;
        }

        ItemStack item = event.getItemInHand();
        if (item != null && manager.isMoneyPouch(item)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "You cannot place a money pouch.");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        MoneyPouchManager manager = plugin.getMoneyPouchManager();
        if (manager != null) {
            manager.flushPending(event.getPlayer().getUniqueId());
        }
    }
}
