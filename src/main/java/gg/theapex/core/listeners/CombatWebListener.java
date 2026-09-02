package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.CombatWebManager;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

public class CombatWebListener implements Listener {

    private final ApexCore plugin;
    private final CombatWebManager webManager;

    public CombatWebListener(ApexCore plugin) {
        this.plugin = plugin;
        this.webManager = plugin.getCombatWebManager();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onWebPunch(PlayerInteractEvent event) {
        if (event.getAction() != Action.LEFT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null || !webManager.isCombatWeb(clicked)) return;
        event.setCancelled(true);
        webManager.removeWeb(clicked.getLocation());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWebInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!event.hasItem()) return;

        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.WEB) return;

        Player player = event.getPlayer();
        boolean rare = isRareWeb(item);
        boolean namedCombat = isCommonWeb(item);

        // Creative map work: unnamed cobwebs place vanilla. Named combat items still use the trap.
        if (player.getGameMode() == GameMode.CREATIVE && !rare && !namedCombat) {
            return;
        }

        event.setCancelled(true);

        Block clickedBlock = event.getClickedBlock();
        if (clickedBlock == null) return;
        BlockFace face = event.getBlockFace();
        Block targetBlock = clickedBlock.getRelative(face);

        boolean success = webManager.spawnWeb(player, targetBlock.getLocation(), rare);
        if (success) {
            consumeItem(player, item);
        } else {
            plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVanillaWebPlace(BlockPlaceEvent event) {
        if (event.getBlockPlaced() == null || event.getBlockPlaced().getType() != Material.WEB) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) return;
        // Interact already placed a timed combat web — don't revert it.
        if (webManager.isCombatWeb(event.getBlockPlaced())) return;
        event.setCancelled(true);
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
    }

    private static boolean isCommonWeb(ItemStack item) {
        String stripped = strippedName(item);
        if (stripped == null) return false;
        return "Web".equalsIgnoreCase(stripped)
                || "Combat Web".equalsIgnoreCase(stripped);
    }

    private static boolean isRareWeb(ItemStack item) {
        String stripped = strippedName(item);
        if (stripped == null) return false;
        return "Web Field".equalsIgnoreCase(stripped)
                || "Rare Combat Web".equalsIgnoreCase(stripped)
                || "Reinforced Web".equalsIgnoreCase(stripped)
                || "Refined Combat Web".equalsIgnoreCase(stripped)
                || "Prime Combat Web".equalsIgnoreCase(stripped);
    }

    private static String strippedName(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return null;
        return ChatColor.stripColor(item.getItemMeta().getDisplayName());
    }

    private void consumeItem(Player player, ItemStack item) {
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else {
            player.setItemInHand(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onWebBreak(BlockBreakEvent event) {
        if (!webManager.isCombatWeb(event.getBlock())) return;
        event.setCancelled(true);
        webManager.removeWeb(event.getBlock().getLocation());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        webManager.clearPlayer(event.getPlayer().getUniqueId());
    }
}
