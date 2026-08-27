package gg.theapex.core.managers;

import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

public enum StaffItems {

    // Apex-styled staff-mode hotbar items. The materials remain familiar,
    // while the names and lore consistently match the Core's presentation.
    ZOOM(new ItemBuilder(Material.COMPASS)
            .setName("&6&lZoom")
            .setLore(
                    "&7Use the compass to focus on",
                    "&7players from a distance."
            )),

    INVENTORY_VIEWER(new ItemBuilder(Material.BOOK)
            .setName("&e&lInventory Viewer")
            .setLore(
                    "&7Right-click a player to inspect",
                    "&7their inventory and live status."
            )),

    FREEZE(new ItemBuilder(Material.PACKED_ICE)
            .setName("&c&lFreeze Player")
            .setLore(
                    "&7Right-click a player to",
                    "&7freeze or unfreeze them."
            )),

    BETTER_VIEW(new ItemBuilder(Material.CARPET, 1, (short) 0)
            .setName("&b&lBetter View")
            .setLore(
                    "&7Hold this item to enable",
                    "&7a clearer view of the area."
            )),

    RANDOM_TP(new ItemBuilder(Material.WATCH)
            .setName("&d&lRandom Teleport")
            .setLore(
                    "&7Right-click to teleport to",
                    "&7a random active player."
            )),

    VANISH_ON(new ItemBuilder(Material.INK_SACK, 1, (short) 10)
            .setName("&a&lVanish: Enabled")
            .setLore(
                    "&7You are currently hidden.",
                    "&7Right-click to become visible."
            )),

    VANISH_OFF(new ItemBuilder(Material.INK_SACK, 1, (short) 8)
            .setName("&c&lVanish: Disabled")
            .setLore(
                    "&7You are currently visible.",
                    "&7Right-click to become hidden."
            )),

    STAFF_MENU(new ItemBuilder(Material.NETHER_STAR)
            .setName("&6&lStaff Menu")
            .setLore(
                    "&7Right-click to open the",
                    "&7Apex staff control panel."
            )),
    REPORTS(new ItemBuilder(Material.PAPER)
            .setName("&c&lPlayer Reports")
            .setLore(
                    "&7Click to view player reports."
            )),

    CHAT_CONTROLS(new ItemBuilder(Material.BOOK)
            .setName("&a&lChat Controls")
            .setLore(
                    "&7Left-Click  &8» &c/chat lock",
                    "&7Right-Click &8» &a/chat clear",
                    "&7Use &f/chat slow <s> &7for slow mode."
            )),

    ANTICHEAT_MENU(new ItemBuilder(Material.WATCH)
            .setName("&d&lAntiCheat Panel")
            .setLore(
                    "&7Left-Click  &8» &f/karhu alerts",
                    "&7Right-Click &8» &fOpen Logs Menu"
            )),

    VANISH_TOGGLE(new ItemBuilder(Material.INK_SACK, 1, (short) 8)
            .setName("&7&lVanish Toggle")
            .setLore(
                    "&7Click to toggle vanish on/off."
            )),

    HOST_EVENTS(new ItemBuilder(Material.FIREWORK)
            .setName("&6&lHost Events")
            .setLore(
                    "&7Right-Click to open the Event Host menu.",
                    "&7Start server-wide events for players."
            )),

    EXIT_STAFF_MODE(new ItemBuilder(Material.BARRIER)
            .setName("&c&lExit Staff Mode")
            .setLore(
                    "&7Click to exit staff mode.",
                    "&7Your inventory will be restored."
            ));

    private final ItemBuilder builder;

    StaffItems(ItemBuilder builder) {
        this.builder = builder;
    }

    public ItemStack build() {
        return builder.build();
    }
}
