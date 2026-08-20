package gg.theapex.core.data;

import org.bukkit.entity.Player;
import java.util.UUID;

public class CoinflipGame {

    private final UUID creator;
    private final String creatorName; // STORES NAME SAFELY
    private final double amount;
    private final boolean creatorHeads;
    private final long timestamp;

    public CoinflipGame(Player player, double amount, boolean heads) {
        this.creator = player.getUniqueId();
        this.creatorName = player.getName(); // CACHED
        this.amount = amount;
        this.creatorHeads = heads;
        this.timestamp = System.currentTimeMillis();
    }

    public UUID getCreator() { return creator; }
    public String getCreatorName() { return creatorName; }
    public double getAmount() { return amount; }
    public boolean isCreatorHeads() { return creatorHeads; }
    public long getTimestamp() { return timestamp; }
}
