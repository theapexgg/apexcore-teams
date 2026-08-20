package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/**
 * Handles right-click redemption of Tag Voucher items.
 * 
 * Tag vouchers unlock chat tags without requiring in-game currency.
 * They are identified via lore string: "TagVoucher:<tagId>"
 */
public class TagVoucherListener implements Listener {

    private final ApexCore plugin;

    public TagVoucherListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onVoucherRedeem(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR 
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack item = event.getItem();

        if (item == null || item.getType() != Material.NAME_TAG) return;
        if (!item.hasItemMeta()) return;

        ItemMeta meta = item.getItemMeta();
        if (!meta.hasLore()) return;

        // Check lore for tag voucher identifier
        String tagId = null;
        for (String line : meta.getLore()) {
            String stripped = ChatColor.stripColor(line);
            if (stripped.startsWith("TagVoucher:")) {
                tagId = stripped.substring("TagVoucher:".length()).trim();
                break;
            }
        }

        if (tagId == null) return;

        event.setCancelled(true);

        boolean success = plugin.getChatTagManager().unlockTagViaVoucher(player, tagId);

        if (success) {
            // Consume the voucher
            if (item.getAmount() > 1) {
                item.setAmount(item.getAmount() - 1);
            } else {
                player.getInventory().setItemInHand(null);
            }
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 2f);
        } else {
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
        }
    }
}

