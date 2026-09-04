package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.CombatWebManager;
import gg.theapex.core.managers.CooldownManager;
import gg.theapex.core.util.PetUseRegionUtil;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Consumable shears that clear nearby combat webs (not map cobwebs).
 */
public class WebBreakerListener implements Listener {

    private static final String COOLDOWN_ID = "web_breaker";
    private static final int COOLDOWN_SECONDS = 3;
    private static final double RADIUS = 5.0D;

    private final ApexCore plugin;

    public WebBreakerListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || !plugin.getItemManager().isWebBreaker(item)) return;

        Player player = event.getPlayer();
        event.setCancelled(true);

        if (PetUseRegionUtil.isActivationBlocked(plugin, player.getLocation())) {
            player.sendMessage(ChatUtil.channel("WEB") + ChatUtil.color("&7You cannot cut webs here."));
            player.updateInventory();
            return;
        }

        CooldownManager cds = plugin.getCooldownManager();
        if (cds != null && cds.hasCooldown(player, COOLDOWN_ID)) {
            long left = Math.max(1L, cds.getCooldownRemaining(player, COOLDOWN_ID));
            player.sendMessage(ChatUtil.channel("WEB") + ChatUtil.color("&7Wait &c" + left + "s&7."));
            player.updateInventory();
            return;
        }

        CombatWebManager webs = plugin.getCombatWebManager();
        if (webs == null) {
            player.updateInventory();
            return;
        }

        int cleared = webs.clearNearby(player.getLocation(), RADIUS);
        if (cleared <= 0) {
            player.sendMessage(ChatUtil.channel("WEB") + ChatUtil.color("&7No combat webs nearby."));
            player.updateInventory();
            return;
        }

        consumeOne(player, item);
        if (cds != null) {
            cds.applyCooldown(player, COOLDOWN_ID, COOLDOWN_SECONDS);
        }
        player.sendMessage(ChatUtil.channel("WEB") + ChatUtil.color("&7Cut &f" + cleared + " &7web" + (cleared == 1 ? "" : "s") + "."));
        player.updateInventory();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        ItemStack hand = event.getPlayer().getItemInHand();
        if (hand == null || !plugin.getItemManager().isWebBreaker(hand)) return;
        event.setCancelled(true);
    }

    private void consumeOne(Player player, ItemStack item) {
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else {
            player.setItemInHand(null);
        }
    }
}
