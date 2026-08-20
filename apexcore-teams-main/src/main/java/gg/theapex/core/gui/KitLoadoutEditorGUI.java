package gg.theapex.core.gui;

import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * Editable KitPvP loadout surface: slots 0-35 inventory, 36-39 armor, 40-53 controls.
 */
public class KitLoadoutEditorGUI implements InventoryHolder {

    public static final int SIZE = 54;
    public static final int ARMOR_START = 36;
    public static final int SLOT_SAVE = 45;
    public static final int SLOT_META = 46;
    public static final int SLOT_CANCEL = 49;
    public static final int SLOT_COPY = 53;

    private final String kitId;
    private final boolean creatingNew;
    private final boolean readOnly;
    private Inventory inventory;

    public KitLoadoutEditorGUI(String kitId, boolean creatingNew, boolean readOnly) {
        this.kitId = kitId;
        this.creatingNew = creatingNew;
        this.readOnly = readOnly;
    }

    public Inventory createInventory(ItemStack[] contents, ItemStack[] armor) {
        String title = readOnly
                ? ChatUtil.color("&8Preview &7— &f" + kitId)
                : ChatUtil.color("&8Edit Kit &7— &f" + kitId);
        inventory = Bukkit.createInventory(this, SIZE, title);
        fillLoadout(contents, armor);
        fillControls();
        return inventory;
    }

    public String getKitId() {
        return kitId;
    }

    public boolean isCreatingNew() {
        return creatingNew;
    }

    public boolean isReadOnly() {
        return readOnly;
    }

    public static boolean isEditableSlot(int rawSlot) {
        return rawSlot >= 0 && rawSlot < ARMOR_START + 4;
    }

    public static boolean isControlSlot(int rawSlot) {
        return rawSlot >= 40 && rawSlot < SIZE;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private void fillLoadout(ItemStack[] contents, ItemStack[] armor) {
        if (contents != null) {
            for (int i = 0; i < Math.min(36, contents.length); i++) {
                if (contents[i] != null) {
                    inventory.setItem(i, contents[i].clone());
                }
            }
        }
        if (armor != null) {
            for (int i = 0; i < Math.min(4, armor.length); i++) {
                if (armor[i] != null) {
                    inventory.setItem(ARMOR_START + i, armor[i].clone());
                }
            }
        }
    }

    private void fillControls() {
        if (readOnly) {
            inventory.setItem(SLOT_CANCEL, controlItem(org.bukkit.Material.BARRIER, "&cClose", "&7Return to kit list"));
            return;
        }
        inventory.setItem(SLOT_SAVE, controlItem(org.bukkit.Material.EMERALD_BLOCK, "&a&lSave Kit",
                "&7Save loadout to kits.yml"));
        inventory.setItem(SLOT_META, controlItem(org.bukkit.Material.BOOK_AND_QUILL, "&6&lKit Properties",
                "&7Edit name, cooldown, permission, icon"));
        inventory.setItem(SLOT_CANCEL, controlItem(org.bukkit.Material.BARRIER, "&cCancel",
                "&7Discard changes"));
        inventory.setItem(SLOT_COPY, controlItem(org.bukkit.Material.CHEST, "&bCopy From You",
                "&7Copy your current inventory"));
    }

    private ItemStack controlItem(org.bukkit.Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        java.util.List<String> lines = new java.util.ArrayList<String>();
        for (String line : lore) {
            lines.add(ChatUtil.color(line));
        }
        meta.setLore(lines);
        item.setItemMeta(meta);
        return item;
    }
}
