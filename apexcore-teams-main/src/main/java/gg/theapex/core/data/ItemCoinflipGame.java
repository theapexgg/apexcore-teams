package gg.theapex.core.data;

import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public class ItemCoinflipGame {

    private final int id;
    private final UUID creator;
    private final String creatorName;
    private final ItemStack wagerItem;
    private final long createdAt;

    public ItemCoinflipGame(int id, UUID creator, String creatorName, ItemStack wagerItem) {
        this.id = id;
        this.creator = creator;
        this.creatorName = creatorName;
        this.wagerItem = wagerItem;
        this.createdAt = System.currentTimeMillis();
    }

    public int getId() {
        return id;
    }

    public UUID getCreator() {
        return creator;
    }

    public String getCreatorName() {
        return creatorName;
    }

    public ItemStack getWagerItem() {
        return wagerItem;
    }

    public long getCreatedAt() {
        return createdAt;
    }
}
