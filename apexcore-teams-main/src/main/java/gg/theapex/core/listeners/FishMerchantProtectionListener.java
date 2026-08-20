package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

public class FishMerchantProtectionListener implements Listener {
    private final ApexCore plugin;

    public FishMerchantProtectionListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Villager)) return;
        Villager villager = (Villager) event.getEntity();

        if (isFishMerchant(villager)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onEntityTarget(EntityTargetEvent event) {
        if (!(event.getEntity() instanceof Villager)) return;
        Villager villager = (Villager) event.getEntity();

        if (isFishMerchant(villager)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onMerchantClick(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof Villager)) return;
        Villager v = (Villager) e.getRightClicked();

        if (isFishMerchant(v)) {
            e.setCancelled(true);
        }
    }

    public void freezeMerchant(Villager merchant) {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (merchant == null || merchant.isDead() || !merchant.isValid()) {
                    cancel();
                    return;
                }

                merchant.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, Integer.MAX_VALUE, 127, false, false), true);

                try {

                } catch (NoSuchMethodError ignored) {}
            }
        }.runTaskTimer(plugin, 0L, 100L);
    }

    private boolean isFishMerchant(Villager villager) {
        if (villager.getCustomName() != null) {
            String name = ChatColor.stripColor(villager.getCustomName());
            return name.equalsIgnoreCase("Fish Merchant") || name.contains("Fish Merchant");
        }
        return false;
    }
}
