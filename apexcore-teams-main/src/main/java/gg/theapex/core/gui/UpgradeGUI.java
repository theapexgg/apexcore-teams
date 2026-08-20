package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public class UpgradeGUI implements Listener {

    public static final String TITLE = ChatUtil.color("&8[&6&lAPEX UPGRADES&8]");

    public static final class UpgradeHubHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    private static final int SLOT_PETS = 12;
    private static final int SLOT_SWORDS = 13;
    private static final int SLOT_SETS = 14;

    private final ApexCore plugin;
    private final SetUpgradeGUI setUpgradeGUI;
    private final SwordUpgradeGUI swordUpgradeGUI;

    public UpgradeGUI(ApexCore plugin, SetUpgradeGUI setUpgradeGUI, SwordUpgradeGUI swordUpgradeGUI) {
        this.plugin = plugin;
        this.setUpgradeGUI = setUpgradeGUI;
        this.swordUpgradeGUI = swordUpgradeGUI;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(new UpgradeHubHolder(), 27, TITLE);
        fill(inv);
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.8f, 1.25f);
    }

    private void fill(Inventory inv) {
        for (int i = 0; i < inv.getSize(); i++) {
            short data = (i == 0 || i == 8 || i == 18 || i == 26) ? (short) 1 : (short) 7;
            inv.setItem(i, new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName("&8").build());
        }

        inv.setItem(4, new ItemBuilder(Material.NETHER_STAR)
                .setName("&6&lAPEX UPGRADES")
                .setLore(
                        "&8Premium Progression",
                        "",
                        "&7Choose the system you want",
                        "&7to improve.")
                .addGlow()
                .build());

        inv.setItem(SLOT_PETS, new ItemBuilder(Material.MONSTER_EGG)
                .setName("&e&lPets")
                .setLore(
                        "&8Companion Upgrades",
                        "",
                        "&7Upgrade pet levels and boost",
                        "&7your passive perks.",
                        "",
                        "&eClick to open.")
                .build());

        inv.setItem(SLOT_SWORDS, new ItemBuilder(Material.DIAMOND_SWORD)
                .setName("&6&lSwords")
                .setLore(
                        "&8Weapon Progression",
                        "",
                        "&7Open the APEX sword forge",
                        "&7upgrade scaffold.",
                        "",
                        "&eClick to open.")
                .addGlow()
                .build());

        inv.setItem(SLOT_SETS, new ItemBuilder(Material.DIAMOND_CHESTPLATE)
                .setName("&b&lSpecial Pieces")
                .setLore(
                        "&8Set Piece Upgrades",
                        "",
                        "&7Upgrade APEX armor pieces",
                        "&7without wearing the full set.",
                        "",
                        "&eClick to open.")
                .build());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof UpgradeHubHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getView().getTopInventory())) return;

        Player player = (Player) event.getWhoClicked();
        if (event.getSlot() == SLOT_PETS) {
            Bukkit.getScheduler().runTask(plugin, () -> plugin.getPetUpgradeGUI().openUpgradeGUI(player));
        } else if (event.getSlot() == SLOT_SWORDS) {
            Bukkit.getScheduler().runTask(plugin, () -> swordUpgradeGUI.open(player));
        } else if (event.getSlot() == SLOT_SETS) {
            Bukkit.getScheduler().runTask(plugin, () -> setUpgradeGUI.open(player));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof UpgradeHubHolder) {
            event.setCancelled(true);
        }
    }
}
