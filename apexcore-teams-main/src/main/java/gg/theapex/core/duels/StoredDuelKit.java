package gg.theapex.core.duels;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * Resolved duel/tournament kit view (built-in enum, config override, or custom).
 */
public final class StoredDuelKit {

    private final String id;
    private final String displayName;
    private final Material icon;
    private final String description;
    private final ItemStack[] armor;
    private final ItemStack[] contents;
    private final boolean custom;
    private final boolean hasOverride;

    public StoredDuelKit(String id, String displayName, Material icon, String description,
                         ItemStack[] armor, ItemStack[] contents, boolean custom, boolean hasOverride) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
        this.description = description;
        this.armor = cloneArray(armor);
        this.contents = cloneArray(contents);
        this.custom = custom;
        this.hasOverride = hasOverride;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public Material getIcon() { return icon; }
    public String getDescription() { return description; }
    public ItemStack[] getArmor() { return cloneArray(armor); }
    public ItemStack[] getContents() { return cloneArray(contents); }
    public boolean isCustom() { return custom; }
    public boolean hasOverride() { return hasOverride; }

    private static ItemStack[] cloneArray(ItemStack[] src) {
        if (src == null) return null;
        ItemStack[] copy = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) {
            copy[i] = src[i] == null ? null : src[i].clone();
        }
        return copy;
    }
}
