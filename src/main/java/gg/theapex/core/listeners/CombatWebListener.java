package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.CombatWebManager;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

public class CombatWebListener implements Listener {

    private final ApexCore plugin;
    private final CombatWebManager webManager;

    public CombatWebListener(ApexCore plugin) {
        this.plugin = plugin;
        this.webManager = plugin.getCombatWebManager();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWebInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!event.hasItem()) return;

        ItemStack item = event.getItem();
        if (item.getType() != Material.WEB || !item.hasItemMeta() ||
                !item.getItemMeta().hasDisplayName()) return;

        Player player = event.getPlayer();
        Block clickedBlock = event.getClickedBlock();
        BlockFace face = event.getBlockFace();
        Block targetBlock = clickedBlock.getRelative(face);

        String displayName = item.getItemMeta().getDisplayName();
        String strippedName = ChatColor.stripColor(displayName);

        if (isCommonWeb(strippedName)) {
            event.setCancelled(true);
            boolean success = webManager.spawnWeb(player, targetBlock.getLocation(), false);

            if (success) {
                consumeItem(player, item);
                player.sendMessage(ChatColor.RED + "Placed web.");
            }
            return;
        }

        if (isRareWeb(strippedName)) {
            event.setCancelled(true);
            boolean success = webManager.spawnWeb(player, targetBlock.getLocation(), true);

            if (success) {
                consumeItem(player, item);
                player.sendMessage(ChatColor.GOLD + "Placed web field.");
            }
            return;
        }
    }

    private static boolean isCommonWeb(String stripped) {
        return "Web".equalsIgnoreCase(stripped)
                || "Combat Web".equalsIgnoreCase(stripped);
    }

    private static boolean isRareWeb(String stripped) {
        return "Web Field".equalsIgnoreCase(stripped)
                || "Rare Combat Web".equalsIgnoreCase(stripped)
                || "Reinforced Web".equalsIgnoreCase(stripped)
                || "Refined Combat Web".equalsIgnoreCase(stripped)
                || "Prime Combat Web".equalsIgnoreCase(stripped);
    }

    private void consumeItem(Player player, ItemStack item) {
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else {
            player.setItemInHand(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWebBreak(BlockBreakEvent event) {
        // STRICTLY CANCEL - Combat webs cannot be broken manually
        if (webManager.isCombatWeb(event.getBlock())) {
            event.setCancelled(true);
        }
    }
}
