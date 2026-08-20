package gg.theapex.core.data;

import java.util.UUID;

public class RPSGame {
    private final UUID creator;
    private final String creatorName;
    private final double amount;
    private final long timestamp;

    public RPSGame(org.bukkit.entity.Player player, double amount) {
        this.creator = player.getUniqueId();
        this.creatorName = player.getName();
        this.amount = amount;
        this.timestamp = System.currentTimeMillis();
    }

    public UUID getCreator() { return creator; }
    public String getCreatorName() { return creatorName; }
    public double getAmount() { return amount; }
    public long getTimestamp() { return timestamp; }
}
