package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.List;

public class AutoBroadcastManager {
    private final ApexCore plugin;

    public AutoBroadcastManager(ApexCore plugin) {
        this.plugin = plugin;
        start();
    }

    private void start() {
        if (!plugin.getConfig().getBoolean("autobroadcast.enabled", true)) return;

        List<String> messages = plugin.getConfig().getStringList("autobroadcast.messages");
        if (messages.isEmpty()) return;

        long interval = plugin.getConfig().getLong("autobroadcast.interval", 300) * 20L;

        new BukkitRunnable() {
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
