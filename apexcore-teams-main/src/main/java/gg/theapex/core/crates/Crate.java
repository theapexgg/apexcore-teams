package gg.theapex.core.crates;

import org.bukkit.inventory.ItemStack;
import java.util.List;

public class Crate {
    private final String id;
    private final String displayName;
    private final ItemStack keyItem;
    private final int glassColor;
    private final List<CrateReward> rewards;
    private final List<String> hologram;
    private final boolean hologramEnabled;
    private final CrateCosmeticType cosmeticType;

    public Crate(String id, String displayName, ItemStack keyItem, int glassColor, List<CrateReward> rewards, List<String> hologram, boolean hologramEnabled, CrateCosmeticType cosmeticType) {
        this.id = id;
        this.displayName = displayName;
        this.keyItem = keyItem;
        this.glassColor = glassColor;
        this.rewards = rewards;
        this.hologram = hologram;
        this.hologramEnabled = hologramEnabled;
        this.cosmeticType = cosmeticType;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public ItemStack getKeyItem() { return keyItem; }
    public int getGlassColor() { return glassColor; }
    public List<CrateReward> getRewards() { return rewards; }
    public List<String> getHologram() { return hologram; }
    public boolean isHologramEnabled() { return hologramEnabled; }
    public CrateCosmeticType getCosmeticType() { return cosmeticType; }

    public double getTotalChance() {
        return rewards.stream().mapToDouble(CrateReward::getChance).sum();
    }
}