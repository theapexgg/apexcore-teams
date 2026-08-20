package gg.theapex.core.data;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

public class ChatTag {

    public final String id;
    public final String displayName;
    public final String formattedTag;
    public final String displayRaw;
    public final String formattedTagRaw;
    public final String descriptionRaw;
    public final Material icon;
    public final int costDollars;
    public final boolean free;
    public final boolean purchaseable;      // Can be bought in /tags GUI
    public final boolean voucherRequired;   // Requires voucher item to unlock
    public final String description;

    public ChatTag(String id, String displayRaw, String formattedTagRaw, Material icon,
                   int costDollars, boolean free, boolean purchaseable, boolean voucherRequired, String descriptionRaw) {
        this.id = id;
        this.displayRaw = displayRaw != null ? displayRaw : "";
        this.formattedTagRaw = formattedTagRaw != null && !formattedTagRaw.isEmpty()
                ? formattedTagRaw : this.displayRaw;
        this.descriptionRaw = descriptionRaw != null ? descriptionRaw : "";
        this.displayName = ChatColor.translateAlternateColorCodes('&', this.displayRaw);
        this.formattedTag = ChatColor.translateAlternateColorCodes('&', this.formattedTagRaw);
        this.icon = icon;
        this.costDollars = costDollars;
        this.free = free;
        this.purchaseable = purchaseable;
        this.voucherRequired = voucherRequired;
        this.description = ChatColor.translateAlternateColorCodes('&', this.descriptionRaw);
    }

    /**
     * Fallback / Default Constructor (For built-in default tags)
     */
    public ChatTag(String id, String colorCode, String formattedTagRaw, Material icon, int costDollars, boolean free) {
        this(
                id,
                colorCode + "&l" + id.toUpperCase(),
                formattedTagRaw,
                icon,
                costDollars,
                free,
                true,
                false,
                ""
        );
    }

    /**
     * Config loader ΓÇö preserves raw strings for YAML round-trip.
     */
    public static ChatTag fromConfig(ConfigurationSection section) {
        String id = section.getName();

        String guiDisplay = section.getString("display", "&b&l" + id.toUpperCase());
        String chatTag = section.getString("tag", guiDisplay);

        int costDollars = section.getInt("costDollars", 0);
        boolean purchaseable = section.getBoolean("purchaseable", false);
        boolean voucherRequired = section.getBoolean("voucherRequired", !purchaseable);
        boolean free = section.getBoolean("free", false);
        String description = section.getString("description", "");

        return new ChatTag(
                id,
                guiDisplay,
                chatTag,
                Material.NAME_TAG,
                costDollars,
                free,
                purchaseable,
                voucherRequired,
                description
        );
    }
}
