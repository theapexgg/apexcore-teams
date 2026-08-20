package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.List;

public class LeaderboardListener implements Listener {

    private final ApexCore plugin;

    public LeaderboardListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        String title = e.getView().getTitle();

        if (!title.contains("Leaderboard") && !title.contains("Top 10")) return;

        e.setCancelled(true);

        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;
        if (!e.getCurrentItem().hasItemMeta()) return;

        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();

        // Check for Back Button
        if (e.getCurrentItem().getType() == Material.ARROW) {
            plugin.getLeaderboardGUI().openMainMenu(p);
            return;
        }

        // Check for Hidden Category ID
        if (e.getCurrentItem().getItemMeta().hasLore()) {
            List<String> lore = e.getCurrentItem().getItemMeta().getLore();
            if (!lore.isEmpty()) {
                String lastLine = ChatColor.stripColor(lore.get(lore.size() - 1));
                if (lastLine.startsWith("ID:")) {
                    String category = lastLine.replace("ID:", "").trim();
                    plugin.getLeaderboardGUI().openLeaderboard(p, category);
                    p.playSound(p.getLocation(), org.bukkit.Sound.CLICK, 1f, 1f);
                }
            }
        }
    }
}
