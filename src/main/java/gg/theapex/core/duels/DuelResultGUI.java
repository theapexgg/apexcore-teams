package gg.theapex.core.duels;

import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Practice-style frozen duel inventory. View-only.
 */
public final class DuelResultGUI implements InventoryHolder, Listener {

    private final DuelResultSnapshot snapshot;
    private final Inventory inventory;

    private DuelResultGUI(DuelResultSnapshot snapshot) {
        this.snapshot = snapshot;
        String title = ChatUtil.color("&8Duel — " + snapshot.getName());
        if (title.length() > 32) {
            title = title.substring(0, 32);
        }
        this.inventory = Bukkit.createInventory(this, 54, title);
        fill();
    }

    public static void open(Player viewer, DuelResultSnapshot snapshot) {
        if (viewer == null || !viewer.isOnline() || snapshot == null) return;
        DuelResultGUI gui = new DuelResultGUI(snapshot);
        Bukkit.getPluginManager().registerEvents(gui, gg.theapex.core.ApexCore.getInstance());
        viewer.openInventory(gui.inventory);
    }

    private void fill() {
        ItemStack separator = pane();
        int[] separatorSlots = {4, 5, 6, 7, 8, 36, 37, 38, 39, 41, 42, 43, 44};
        for (int slot : separatorSlots) {
            inventory.setItem(slot, separator.clone());
        }

        // Armor: boots, legs, chest, helm in slots 0-3 (same as PreviewInventory)
        ItemStack[] armor = snapshot.getArmor();
        ItemStack na = barrier();
        for (int slot = 0; slot < 4; slot++) {
            ItemStack piece = (armor != null && slot < armor.length) ? armor[slot] : null;
            inventory.setItem(slot, (piece == null || piece.getType() == Material.AIR) ? na.clone() : piece.clone());
        }

        inventory.setItem(40, buildInfoSkull());

        ItemStack[] contents = snapshot.getContents();
        if (contents != null) {
            for (int slot = 9; slot <= 35; slot++) {
                if (slot >= contents.length) break;
                ItemStack item = contents[slot];
                if (item != null && item.getType() != Material.AIR) {
                    inventory.setItem(slot, item.clone());
                }
            }
            for (int hot = 0; hot < 9; hot++) {
                if (hot >= contents.length) break;
                ItemStack item = contents[hot];
                if (item != null && item.getType() != Material.AIR) {
                    inventory.setItem(45 + hot, item.clone());
                }
            }
        }
    }

    private ItemStack buildInfoSkull() {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(snapshot.getName());
        meta.setDisplayName(ChatUtil.color("&6&l" + snapshot.getName()));
        List<String> lore = new ArrayList<String>();
        lore.add("");
        lore.add(ChatUtil.color(snapshot.isWinner() ? "&a&lWIN" : "&c&lLOSS"));
        lore.add(ChatUtil.color("&7vs &f" + snapshot.getOpponentName()));
        lore.add("");
        lore.add(ChatUtil.color("&7Health &8» &c"
                + String.format("%.1f", snapshot.getHealth()) + "&7/&c"
                + String.format("%.0f", snapshot.getMaxHealth()) + " HP"));
        lore.add(ChatUtil.color("&7Hunger &8» &e" + snapshot.getFood() + "&7/20"));
        lore.add(ChatUtil.color("&7Health pots &8» &c" + snapshot.getHealPots()));
        lore.add(ChatUtil.color("&7Duration &8» &f" + snapshot.formatDuration()));
        meta.setLore(lore);
        skull.setItemMeta(meta);
        return skull;
    }

    private static ItemStack pane() {
        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = pane.getItemMeta();
        meta.setDisplayName(" ");
        pane.setItemMeta(meta);
        return pane;
    }

    private static ItemStack barrier() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView() == null || e.getView().getTopInventory() == null) return;
        if (e.getView().getTopInventory().getHolder() != this) return;
        e.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null || e.getView().getTopInventory() == null) return;
        if (e.getView().getTopInventory().getHolder() != this) return;
        e.setCancelled(true);
    }

    @EventHandler
    public void onClose(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (e.getInventory() == null || e.getInventory().getHolder() != this) return;
        org.bukkit.event.HandlerList.unregisterAll(this);
    }
}
