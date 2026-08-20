package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.managers.CrateManager;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class BlockListener implements Listener {

    private final Map<UUID, Long> cooldownMap    = new HashMap<>();
    private final Set<UUID> processedThisTick    = new HashSet<>();

    private final ApexCore plugin;

    public BlockListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDamage(BlockDamageEvent event) {
        if (plugin.getCrateManager().getCrateAt(event.getBlock().getLocation()) != null)
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (plugin.getCrateManager().getCrateAt(event.getBlock().getLocation()) != null) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "You cannot break a Crate! Use /crate remove instead.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> plugin.getCrateManager().getCrateAt(b.getLocation()) != null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        ItemStack item = event.getItemInHand();
        if (item != null
                && item.getType() == Material.TRIPWIRE_HOOK
                && item.hasItemMeta()
                && item.getItemMeta().hasDisplayName()
                && plugin.getCrateManager().getCrateByKey(item) != null) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "You cannot place a Crate Key!");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK
                && event.getAction() != Action.LEFT_CLICK_BLOCK) return;

        Block block = event.getClickedBlock();
        if (block == null) return;

        CrateManager crateManager = plugin.getCrateManager();
        Crate crate = crateManager.getCrateAt(block.getLocation());
        if (crate == null) {
            if (event.getAction() == Action.RIGHT_CLICK_BLOCK
                    && crateManager.getCrateByKey(event.getPlayer().getItemInHand()) != null) {
                event.setCancelled(true);
                event.getPlayer().sendMessage(ChatColor.RED + "Use crate keys on their matching crate block.");
            }
            return;
        }

        // Always cancel interaction with crate blocks
        event.setCancelled(true);

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        // ── FIX 1: 1.8 double-fire deduplication ─────────────────────────────
        // 1.8 fires PlayerInteractEvent twice per click on certain block types.
        // Block the second event for 2 ticks (not 1 — lag can delay the second fire).
        if (processedThisTick.contains(uuid)) return;
        processedThisTick.add(uuid);
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> processedThisTick.remove(uuid), 2L);
        // ─────────────────────────────────────────────────────────────────────

        if (isCooldown(uuid)) return;
        setCooldown(uuid);

        if (event.getAction() == Action.LEFT_CLICK_BLOCK) {
            crateManager.preview(player, crate);
        } else {
            crateManager.open(player, crate, player.getItemInHand());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        cooldownMap.remove(uuid);
        processedThisTick.remove(uuid);
    }

    private boolean isCooldown(UUID uuid) {
        Long expiry = cooldownMap.get(uuid);
        if (expiry == null) return false;
        if (System.currentTimeMillis() >= expiry) { cooldownMap.remove(uuid); return false; }
        return true;
    }

    private void setCooldown(UUID uuid) {
        cooldownMap.put(uuid, System.currentTimeMillis() + 500L);
    }
}
