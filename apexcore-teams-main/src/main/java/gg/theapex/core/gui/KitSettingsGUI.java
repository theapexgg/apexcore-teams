package gg.theapex.core.gui;

import gg.theapex.core.managers.KitManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Click-to-edit kit metadata (chat prompts handled by {@link KitEditorGUIHandler}).
 */
public class KitSettingsGUI implements InventoryHolder {

    public static final int SLOT_DISPLAY = 11;
    public static final int SLOT_DESC = 12;
    public static final int SLOT_ICON = 13;
    public static final int SLOT_COOLDOWN = 14;
    public static final int SLOT_PERM = 15;
    public static final int SLOT_MENU = 16;
    public static final int SLOT_BACK = 22;

    private final String kitId;
    private Inventory inventory;

    public KitSettingsGUI(String kitId) {
        this.kitId = kitId;
    }

    public Inventory createInventory(KitManager.Kit kit) {
        inventory = Bukkit.createInventory(this, 27,
                ChatUtil.color("&8Kit Settings &7— &f" + kitId));
        ItemStack border = glass((short) 15);
        for (int i = 0; i < 27; i++) {
            inventory.setItem(i, border);
        }

        inventory.setItem(SLOT_DISPLAY, settingItem(Material.NAME_TAG, "&6Display Name",
                kit.getDisplayName(), "&7Click to change in chat"));
        inventory.setItem(SLOT_DESC, settingItem(Material.PAPER, "&6Description",
                truncate(kit.getDescription(), 40), "&7Use \\n for new lines"));
        inventory.setItem(SLOT_ICON, settingItem(kit.getIcon(), "&6Icon Material",
                kit.getIcon().name(), "&7Type a Material name"));
        inventory.setItem(SLOT_COOLDOWN, settingItem(Material.WATCH, "&6Cooldown",
                String.valueOf(kit.getCooldownSeconds()) + " seconds",
                "&7Type a number (0 = once-per-life for 247/default)"));
        inventory.setItem(SLOT_PERM, settingItem(Material.IRON_FENCE, "&6Permission",
                kit.getPermission() == null ? "none" : kit.getPermission(),
                "&7Type none to clear"));
        inventory.setItem(SLOT_MENU, settingItem(Material.ENDER_CHEST, "&6Menu Visible",
                kit.isMenuVisible() ? "&aYes" : "&cNo",
                "&7Click to toggle"));
        inventory.setItem(SLOT_BACK, settingItem(Material.ARROW, "&c« Back",
                "&7Return to kit list", ""));
        return inventory;
    }

    public String getKitId() {
        return kitId;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private ItemStack settingItem(Material mat, String title, String value, String hint) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(title));
        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color("&7Current: &f" + ChatUtil.color(value)));
        if (hint != null && !hint.isEmpty()) {
            lore.add("");
            lore.add(ChatUtil.color(hint));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack glass(short data) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    private String truncate(String text, int max) {
        if (text == null) return "";
        String plain = text.replace('\n', ' ');
        if (plain.length() <= max) return plain;
        return plain.substring(0, max - 3) + "...";
    }
}
