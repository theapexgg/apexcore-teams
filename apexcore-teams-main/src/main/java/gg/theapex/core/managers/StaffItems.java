package gg.theapex.core.managers;

import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

public enum StaffItems {

    FREEZE_STICK(new ItemBuilder(Material.PACKED_ICE)
            .setName("&b&lFREEZE")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Hit a player to &bfreeze &7/ &eunfreeze&7.",
                    "&7Frozen players cannot move.",
                    "&7Logging out while frozen = &cAUTO-JAIL&7."
            ).addGlow()),

    RANDOM_TELEPORT(new ItemBuilder(Material.ENDER_PEARL)
            .setName("&d&lRandom Teleport")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Right-Click to teleport to a random",
                    "&7non-staff player. Great for catching hackers."
            ).addGlow()),

    PLAYER_TELEPORTER(new ItemBuilder(Material.COMPASS)
            .setName("&e&lPlayer Teleporter")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Right-Click to open the player list.",
                    "&7Click a player to teleport to them."
            ).addGlow()),

    INSPECT_INVENTORY(new ItemBuilder(Material.CHEST)
            .setName("&b&lInventory Inspector")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Hit or Right-Click a player to",
                    "&7inspect their live inventory."
            ).addGlow()),

    JAIL_STICK(new ItemBuilder(Material.BLAZE_ROD)
            .setName("&c&lJail Stick")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Hit a player to jail them.",
                    "&7Or: Right-Click → type name in chat."
            ).addGlow()),

    PLAYER_EDITOR(new ItemBuilder(Material.BOOK_AND_QUILL)
            .setName("&6&lPlayer Editor")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Right-Click to open player selector.",
                    "&7Quick edit levels, money, stats, inventory."
            ).addGlow()),

    REPORTS(new ItemBuilder(Material.PAPER)
            .setName("&c&lPlayer Reports")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Left-Click  &8» &f/report list",
                    "&7Right-Click &8» &f/report list all"
            ).addGlow()),

    // ── CENTER ITEM ──────────────────────────────────
    STAFF_MENU(new ItemBuilder(Material.NETHER_STAR)
            .setName("&e&lStaff Menu")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Right-Click to open the staff control panel.",
                    "",
                    "&8Includes: Chat Controls, AntiCheat,",
                    "&8Host Events, Vanish, and more."
            ).addGlow()),

    CHAT_CONTROLS(new ItemBuilder(Material.BOOK)
            .setName("&a&lChat Controls")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Left-Click  &8» &c/chat lock",
                    "&7Right-Click &8» &a/chat clear",
                    "&7Use &f/chat slow <s> &7for slow mode."
            ).addGlow()),

    ANTICHEAT_MENU(new ItemBuilder(Material.WATCH)
            .setName("&d&lAntiCheat Panel")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Left-Click  &8» &f/karhu alerts",
                    "&7Right-Click &8» &fOpen Logs Menu"
            ).addGlow()),

    VANISH_TOGGLE(new ItemBuilder(Material.INK_SACK, 1, (short) 8)
            .setName("&7&lVanish Toggle")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Click to toggle vanish on/off."
            ).addGlow()),

    HOST_EVENTS(new ItemBuilder(Material.FIREWORK)
            .setName("&6&lHost Events")
            .setLore(
                    "&8Staff Tool",
                    "",
                    "&7Right-Click to open the Event Host menu.",
                    "&7Start server-wide events for players."
            ).addGlow()),

    EXIT_STAFF_MODE(new ItemBuilder(Material.BARRIER)
            .setName("&c&lExit Staff Mode")
            .setLore(
                    "",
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
