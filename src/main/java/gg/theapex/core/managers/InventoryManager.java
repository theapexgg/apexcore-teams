package gg.theapex.core.managers;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class InventoryManager {
    private final Map<UUID, ItemStack[]> armorContents     = new ConcurrentHashMap<>();
    private final Map<UUID, ItemStack[]> inventoryContents = new ConcurrentHashMap<>();

    /**
     * Saves AND clears the player's inventory.
     * Use ONLY for external spectators entering a duel.
     */
    public void saveInventory(Player p) {
        armorContents.put(p.getUniqueId(), deepClone(p.getInventory().getArmorContents()));
        inventoryContents.put(p.getUniqueId(), deepClone(p.getInventory().getContents()));
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
    }

    /**
     * Saves the player's inventory WITHOUT clearing it.
     * Use for duel participants — DuelBase.saveState() owns the actual snapshot,
     * this is just an InventoryManager-level backup for restoreInventory() calls.
     */
    public void saveInventoryOnly(Player p) {
        armorContents.put(p.getUniqueId(), deepClone(p.getInventory().getArmorContents()));
        inventoryContents.put(p.getUniqueId(), deepClone(p.getInventory().getContents()));
    }

    public void restoreInventory(Player p) {
        UUID uuid = p.getUniqueId();
        if (!inventoryContents.containsKey(uuid)) return;

        p.getInventory().setContents(inventoryContents.get(uuid));
        p.getInventory().setArmorContents(armorContents.get(uuid));
        p.updateInventory();

        inventoryContents.remove(uuid);
        armorContents.remove(uuid);
    }

    public boolean hasSavedInventory(Player p) {
        return p != null && hasSavedInventory(p.getUniqueId());
    }

    public boolean hasSavedInventory(UUID uuid) {
        return uuid != null && inventoryContents.containsKey(uuid);
    }

    /** Removes and returns the stash without applying it. */
    public ItemStack[] takeInventoryContents(UUID uuid) {
        if (uuid == null) return null;
        return inventoryContents.remove(uuid);
    }

    public ItemStack[] takeArmorContents(UUID uuid) {
        if (uuid == null) return null;
        return armorContents.remove(uuid);
    }

    /** Discards any saved duel/spectator inventory backup without restoring. */
    public void discardSavedInventory(UUID uuid) {
        if (uuid == null) return;
        inventoryContents.remove(uuid);
        armorContents.remove(uuid);
    }

    private ItemStack[] deepClone(ItemStack[] original) {
        if (original == null) return new ItemStack[0];
        ItemStack[] copy = new ItemStack[original.length];
        for (int i = 0; i < original.length; i++) {
            copy[i] = (original[i] != null) ? original[i].clone() : null;
        }
        return copy;
    }
}
