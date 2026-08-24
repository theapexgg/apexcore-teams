package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ItemManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Right-click a dropped player head to sell it instantly.
 * 1.8 fires interact twice on some blocks, so sales are de-duped per tick.
 */
public class HeadSellListener implements Listener {

    private final ApexCore plugin;
    private final Set<UUID> processedThisTick = ConcurrentHashMap.newKeySet();

    public HeadSellListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHeadUse(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        ItemManager items = plugin.getItemManager();
        if (items == null) return;

        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (item == null || item.getType() == Material.AIR) {
            item = player.getItemInHand();
        }
        if (!items.isSellablePlayerHead(item)) return;

        event.setCancelled(true);
        event.setUseItemInHand(Event.Result.DENY);
        if (action == Action.RIGHT_CLICK_BLOCK) {
            event.setUseInteractedBlock(Event.Result.DENY);
        }

        UUID uuid = player.getUniqueId();
        if (!processedThisTick.add(uuid)) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> processedThisTick.remove(uuid), 2L);

        sellHeldHeads(player, item);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHeadPlace(BlockPlaceEvent event) {
        ItemManager items = plugin.getItemManager();
        if (items == null) return;
        ItemStack item = event.getItemInHand();
        if (items.isSellablePlayerHead(item)) {
            event.setCancelled(true);
        }
    }

    private void sellHeldHeads(Player player, ItemStack item) {
        if (plugin.getEconomyManager() == null) {
            player.sendMessage(ChatUtil.color("&6&lHEADS &8» &cEconomy is unavailable right now."));
            return;
        }

        int amount = Math.max(1, item.getAmount());
        double each = plugin.getItemManager().getHeadSellPrice(item);
        if (each <= 0.0D) {
            player.sendMessage(ChatUtil.color("&6&lHEADS &8» &cThis head has no value."));
            return;
        }

        double total = each * amount;
        plugin.getEconomyManager().deposit(player, total);

        player.setItemInHand(new ItemStack(Material.AIR));
        Bukkit.getScheduler().runTask(plugin, player::updateInventory);

        String money = ItemManager.formatHeadPrice(total);
        if (amount == 1) {
            String label = headLabel(item);
            player.sendMessage(ChatUtil.color("&6&lHEADS &8» &7Sold " + label + " &7for &a$" + money + "&7."));
        } else {
            player.sendMessage(ChatUtil.color(
                    "&6&lHEADS &8» &7Sold &e" + amount + " &7heads for &a$" + money + "&7."));
        }
        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.4f);

        if (plugin.getCommandLogManager() != null) {
            plugin.getCommandLogManager().appendSynthetic(player,
                    "head sell " + amount + "x -> $" + money);
        }
    }

    private static String headLabel(ItemStack item) {
        if (item != null && item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            return item.getItemMeta().getDisplayName();
        }
        return ChatUtil.color("&eplayer head");
    }
}
