package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;

public class AutoBroadcastManager {
    private final ApexCore plugin;
    private BukkitTask task;

    public AutoBroadcastManager(ApexCore plugin) {
        this.plugin = plugin;
        start();
    }

    /** Restart from the currently loaded config (no player kick). */
    public void reload() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        start();
    }

    private void start() {
        if (!plugin.getConfig().getBoolean("autobroadcast.enabled", true)) return;

        final List<String> messages = plugin.getConfig().getStringList("autobroadcast.messages");
        if (messages.isEmpty()) return;

        long interval = plugin.getConfig().getLong("autobroadcast.interval", 300) * 20L;

        task = new BukkitRunnable() {
            int index = 0;
            @Override
            public void run() {
                String msg = messages.get(index++ % messages.size());
                Bukkit.broadcastMessage("");
                Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', msg));
                Bukkit.broadcastMessage("");
            }
        }.runTaskTimer(plugin, interval, interval);
    }
}
