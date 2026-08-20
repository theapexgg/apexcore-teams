package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

public class NightVisionListener implements Listener {
    private final ApexCore plugin;
    private BukkitRunnable nightVisionTask;  // Single task for ALL players

    public NightVisionListener(ApexCore plugin) {
        this.plugin = plugin;
        startNightVisionTask();  // Start once
    }

    private void startNightVisionTask() {
        nightVisionTask = new BukkitRunnable() {
            @Override
            public void run() {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    applyNightVision(player);
                }
            }
        };
        nightVisionTask.runTaskTimer(plugin, 20L, 20L);  // 1s interval
    }

    // Static method unchanged
    public static void applyNightVision(Player player) {
        gg.theapex.core.data.PlayerData data = ApexCore.getInstance().getPlayerDataManager().getData(player);

        // SAFE: Null check before method call
        if (data != null && data.isNightVisionEnabled()) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 999999, 0, false, false));
        } else {
            // Remove effect if data is null or disabled
            player.removePotionEffect(PotionEffectType.NIGHT_VISION);
        }
    }
}
