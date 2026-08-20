package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class ShowcaseManager {
    private final ApexCore plugin;
    private final Map<String, Inventory> snapshots = new HashMap<>();

    public ShowcaseManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    // Added for compatibility
    public ShowcaseManager() {
        this(ApexCore.getInstance());
    }

    public String createSnapshot(Player player) {
        String id = UUID.randomUUID().toString().substring(0, 8);
        Inventory gui = Bukkit.createInventory(null, 54, player.getName() + "'s Inventory");

        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] != null) gui.setItem(i, contents[i].clone());
        }

        ItemStack[] armor = player.getInventory().getArmorContents();
        if (armor.length >= 4) {
            gui.setItem(45, armor[3]); // Helm
            gui.setItem(46, armor[2]); // Chest
            gui.setItem(47, armor[1]); // Legs
            gui.setItem(48, armor[0]); // Boots
        }

        snapshots.put(id, gui);
        return id;
    }

    public Inventory getSnapshot(String id) {
        return snapshots.get(id);
    }
}
