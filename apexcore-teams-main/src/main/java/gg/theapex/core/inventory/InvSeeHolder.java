package gg.theapex.core.inventory;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.UUID;

/** Marks admin invsee chest GUIs (storage 0-35, armor 36-39). */
public class InvSeeHolder implements InventoryHolder {

    public static final int SIZE = 45;
    public static final int ARMOR_START = 36;

    private final UUID targetId;
    private final boolean online;

    public InvSeeHolder(UUID targetId, boolean online) {
        this.targetId = targetId;
        this.online = online;
    }

    public UUID getTargetId() {
        return targetId;
    }

    public boolean isOnline() {
        return online;
    }

    @Override
    public Inventory getInventory() {
        return null;
    }
}
