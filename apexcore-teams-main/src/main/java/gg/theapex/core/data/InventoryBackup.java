package gg.theapex.core.data;

import java.util.UUID;

public class InventoryBackup {

    private final String id;
    private final UUID owner;
    private final String ownerName;
    private final String inventoryData;
    private final String armorData;
    private final long timestamp;
    private final String deathReason;
    private final boolean itemsDropped;
    private final boolean deathMetaRecorded;
    private final String killerName;
    private final UUID killerUuid;
    private final boolean gapOnCooldown;
    private final double gapCooldownRemaining;

    public InventoryBackup(String id, UUID owner, String ownerName, String inventoryData, String armorData,
                           long timestamp, String deathReason, boolean itemsDropped) {
        this(id, owner, ownerName, inventoryData, armorData, timestamp, deathReason, itemsDropped,
                false, null, null, false, 0);
    }

    public InventoryBackup(String id, UUID owner, String ownerName, String inventoryData, String armorData,
                           long timestamp, String deathReason, boolean itemsDropped,
                           boolean deathMetaRecorded, String killerName, UUID killerUuid,
                           boolean gapOnCooldown, double gapCooldownRemaining) {
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName;
        this.inventoryData = inventoryData;
        this.armorData = armorData;
        this.timestamp = timestamp;
        this.deathReason = deathReason;
        this.itemsDropped = itemsDropped;
        this.deathMetaRecorded = deathMetaRecorded;
        this.killerName = killerName;
        this.killerUuid = killerUuid;
        this.gapOnCooldown = gapOnCooldown;
        this.gapCooldownRemaining = gapCooldownRemaining;
    }

    public String getId() { return id; }
    public UUID getOwner() { return owner; }
    public String getOwnerName() { return ownerName; }
    public String getInventoryData() { return inventoryData; }
    public String getArmorData() { return armorData; }
    public long getTimestamp() { return timestamp; }
    public String getDeathReason() { return deathReason; }
    public boolean wereItemsDropped() { return itemsDropped; }
    public boolean isDeathMetaRecorded() { return deathMetaRecorded; }
    public String getKillerName() { return killerName; }
    public UUID getKillerUuid() { return killerUuid; }
    public boolean isGapOnCooldown() { return gapOnCooldown; }
    public double getGapCooldownRemaining() { return gapCooldownRemaining; }
}
