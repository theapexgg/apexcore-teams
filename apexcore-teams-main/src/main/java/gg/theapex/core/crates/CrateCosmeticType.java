package gg.theapex.core.crates;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.cosmetics.Crate3DViewCosmetic;
import gg.theapex.core.crates.cosmetics.CrateChestCosmetic;
import gg.theapex.core.gui.CrateOpenGUI;
import gg.theapex.core.managers.CrateManager;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public enum CrateCosmeticType {

    IN_GAME_UI("gui") {
        @Override
        public void open(Player player, Crate crate, ItemStack key) {
            CrateOpenGUI.begin(player, crate);
        }
    },
    THREE_D_VIEW("3d-view") {
        @Override
        public void open(Player player, Crate crate, ItemStack key) {
            Crate3DViewCosmetic.open(player, crate, key);
        }
    },
    CHEST("chest") {
        @Override
        public void open(Player player, Crate crate, ItemStack key) {
            CrateChestCosmetic.open(player, crate, key);
        }
    };

    public abstract void open(Player player, Crate crate, ItemStack key);

    private final String name;

    CrateCosmeticType(String name) {
        this.name = name;
    }

    public String getName() { return name; }

    public static CrateCosmeticType byName(String name) {
        for (CrateCosmeticType value : values()) {
            if (value.getName().equalsIgnoreCase(name)) return value;
        }
        return null;
    }
}
