package gg.theapex.core.listeners;

import de.tr7zw.changeme.nbtapi.NBTItem;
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

/**
 * Handles right-click redemption of Tag Voucher items.
 *
 * Tag vouchers unlock chat tags without requiring in-game currency.
 * Identified via NBT {@code apex_tag_id}, with lore fallback for old items.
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

        String tagId = null;
        try {
            NBTItem nbt = new NBTItem(item);
            if ("tag_voucher".equalsIgnoreCase(nbt.getString("apex_item_type"))) {
                tagId = nbt.getString("apex_tag_id");
            }
        } catch (Exception ignored) {}

        if (tagId == null || tagId.isEmpty()) {
            ItemMeta meta = item.getItemMeta();
            if (meta.hasLore()) {
                for (String line : meta.getLore()) {
                    String stripped = ChatColor.stripColor(line);
                    if (stripped.startsWith("TagVoucher:")) {
                        tagId = stripped.substring("TagVoucher:".length()).trim();
                        break;
                    }
                }
            }
        }

        if (tagId == null || tagId.isEmpty()) return;

        event.setCancelled(true);

        boolean success = plugin.getChatTagManager().unlockTagViaVoucher(player, tagId);

        if (success) {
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
