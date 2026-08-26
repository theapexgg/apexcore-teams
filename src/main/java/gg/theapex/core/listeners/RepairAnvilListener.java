package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.Map;

/**
 * Normal right-click on an anvil opens the custom combiner.
 * Shift + right-click runs the same repair flow as {@code /fix}.
 */
public class RepairAnvilListener implements Listener {

    private final ApexCore plugin;

    public RepairAnvilListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onAnvilUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.ANVIL) return;

        Player player = event.getPlayer();
        if (!player.isSneaking()) return;

        event.setCancelled(true);

        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) {
            player.sendMessage(org.bukkit.ChatColor.RED + "You cannot repair while in combat.");
            return;
        }

        if (plugin.getRepairManager().fixHand(player, false)) {
            playRepairAnimation(player, block);
        }
    }

    /**
     * RedstonePVP-style repair animation: float the item above the anvil for
     * three seconds while playing anvil particles and impact sounds.
     */
    private void playRepairAnimation(Player player, Block anvil) {
        ItemStack held = player.getItemInHand();
        if (held == null || held.getType() == Material.AIR) return;

        final ItemStack repairedItem = held.clone();
        final Item display = player.getWorld().dropItem(
                anvil.getLocation().add(0.5D, 1.5D, 0.5D),
                repairedItem.clone()
        );
        display.setVelocity(new Vector(0, 0, 0));
        display.setPickupDelay(80);

        player.setItemInHand(new ItemStack(Material.AIR));
        player.updateInventory();

        final int animationTask = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
            if (!display.isValid() || display.isDead()) return;
            display.getWorld().playEffect(display.getLocation(), Effect.STEP_SOUND, 145);
            float pitch = 1.2F + (float) Math.random() * 0.9F;
            display.getWorld().playSound(display.getLocation(), Sound.ANVIL_LAND, 0.5F, pitch);
        }, 20L, 10L);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Bukkit.getScheduler().cancelTask(animationTask);
            if (display.isValid() && !display.isDead()) display.remove();

            if (!player.isOnline()) {
                anvil.getWorld().dropItemNaturally(anvil.getLocation().add(0.5D, 1.0D, 0.5D), repairedItem);
                return;
            }

            for (Map.Entry<Integer, ItemStack> overflow
                    : player.getInventory().addItem(repairedItem).entrySet()) {
                player.getWorld().dropItemNaturally(player.getLocation(), overflow.getValue());
            }
            player.updateInventory();
        }, 60L);
    }
}
