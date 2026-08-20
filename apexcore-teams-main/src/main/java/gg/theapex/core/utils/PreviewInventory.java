package gg.theapex.core.utils;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;

public class PreviewInventory implements Listener {
    protected final Inventory inventory;
    protected final JavaPlugin plugin;
    protected final Player player;

    public PreviewInventory(JavaPlugin plugin, Player player) {
        this.inventory = Bukkit.createInventory(null, 6 * 9, "§r");
        this.plugin = plugin;
        this.player = player;

        this.prepare();
    }

    protected void prepare() {
        ItemStack skull = this.buildSkull();
        ItemStack separator = this.buildSeparator();

        int[] separatorSlots = {4, 5, 6, 7, 8, 36, 37, 38, 39, 41, 42, 43, 44};
        for (int slot : separatorSlots) {
            inventory.setItem(slot, separator.clone());
        }

        inventory.setItem(40, skull.clone());

        this.update();

        PluginManager pluginManager = plugin.getServer().getPluginManager();
        pluginManager.registerEvents(this, plugin);
    }

    protected ItemStack buildSkull() {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta skullMeta = (SkullMeta) skull.getItemMeta();
        String playerName = player.getName();

        skullMeta.setOwner(playerName);
        skullMeta.setDisplayName("§6§l" + playerName);
        skull.setItemMeta(skullMeta);
        return skull;
    }

    protected ItemStack buildSeparator() {
        ItemStack separator = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta itemMeta = separator.getItemMeta();

        itemMeta.setDisplayName("§r");
        separator.setItemMeta(itemMeta);
        return separator;
    }

    protected ItemStack buildNA() {
        ItemStack itemStack = new ItemStack(Material.BARRIER);
        ItemMeta itemMeta = itemStack.getItemMeta();

        itemMeta.setDisplayName("§r");
        itemStack.setItemMeta(itemMeta);
        return itemStack;
    }

    @EventHandler
    protected void onInteract(InventoryInteractEvent event) {
        if (event.isCancelled()) {
            return;
        }

        HumanEntity whoClicked = event.getWhoClicked();
        if (!(whoClicked instanceof Player)) {
            return;
        }

        Player playerClicked = (Player) whoClicked;
        if (playerClicked.equals(player)) {
            this.update();
            return;
        }

        Inventory interactedInventory = event.getInventory();
        if (!interactedInventory.equals(inventory)) {
            return;
        }

        event.setCancelled(true);
    }

    public void open(Player player) {
        if (player == null || !player.isOnline()) {
            throw new IllegalArgumentException("Player cannot be null or offline!");
        }

        player.openInventory(inventory);
    }

    public void update() {
        boolean armorsChanged = updateArmors();
        boolean contentsChanged = updateContents();
        boolean changed = armorsChanged || contentsChanged;
        if (!changed) {
            return;
        }

        inventory.getViewers().forEach((viewer) -> {
            if (viewer instanceof Player) {
                ((Player) viewer).updateInventory();
            }
        });
    }

    public boolean updateArmors() {
        PlayerInventory playerInventory = player.getInventory();
        ItemStack[] armors = playerInventory.getArmorContents();
        boolean changed = false;

        ItemStack naItem = this.buildNA();
        for (int slot = 0; slot < 4; slot++) {
            ItemStack target = armors[slot];
            ItemStack desired = (target == null ||
                    target.getType() == Material.AIR) ?
                    naItem.clone() :
                    target;

            ItemStack current = inventory.getItem(slot);
            if (current == null || !current.equals(desired)) {
                inventory.setItem(slot, desired);
                changed = true;
            }
        }
        return changed;
    }

    public boolean updateContents() {
        PlayerInventory playerInventory = player.getInventory();
        ItemStack[] contents = playerInventory.getContents();
        boolean changed = false;

        for (int slot = 9; slot <= 35; slot++) {
            ItemStack target = contents[slot];
            ItemStack current = inventory.getItem(slot);

            if (target == null) {
                if (current != null) {
                    inventory.setItem(slot, null);
                    changed = true;
                }
            } else {
                if (current == null || !current.equals(target)) {
                    inventory.setItem(slot, target);
                    changed = true;
                }
            }
        }

        for (int hot = 0; hot < 9; hot++) {
            int customSlot = 45 + hot;
            ItemStack target = contents[hot];
            ItemStack current = inventory.getItem(customSlot);

            if (target == null) {
                if (current != null) {
                    inventory.setItem(customSlot, null);
                    changed = true;
                }
            } else {
                if (current == null || !current.equals(target)) {
                    inventory.setItem(customSlot, target);
                    changed = true;
                }
            }
        }

        return changed;
    }

    public void unregister() {
        HandlerList.unregisterAll(this);
    }

    public void cleanup() {
        unregister();
    }

}
