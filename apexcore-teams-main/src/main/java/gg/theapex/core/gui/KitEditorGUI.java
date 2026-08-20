package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.KitManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Paginated admin list of KitPvP kits (config-driven via kits.yml).
 */
public class KitEditorGUI implements InventoryHolder {

    public static final String TITLE = ChatUtil.color("&4&lAdmin &8✦ &6KitPvP Kits");

    private static final int[] KIT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ApexCore plugin;
    private Inventory inventory;
    private int page = 0;
    private final Map<Integer, String> slotToKit = new java.util.HashMap<Integer, String>();

    public KitEditorGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        page = 0;
        render(player);
    }

    public void render(Player player) {
        slotToKit.clear();
        inventory = Bukkit.createInventory(this, 54, TITLE);
        fillBorder();

        List<String> kitIds = plugin.getKitManager().getEditableKitIds();
        int perPage = KIT_SLOTS.length;
        int startIdx = page * perPage;
        int totalPages = Math.max(1, (int) Math.ceil(kitIds.size() / (double) perPage));

        inventory.setItem(45, page > 0
                ? makeItem(Material.ARROW, "&e◄ Previous", "&7Page " + page + "/" + totalPages)
                : glassPane(7));
        inventory.setItem(47, makeItem(Material.BOOK, "&6&lKit Editor",
                "&7Total: &f" + kitIds.size(),
                "&7Page: &f" + (page + 1) + "/" + totalPages,
                "",
                "&eLeft &8→ Edit loadout",
                "&eRight &8→ Preview",
                "&eShift+Right &8→ Properties",
                "&cShift+Left &8→ Delete kit",
                "&eMiddle &8→ Give to target"));
        inventory.setItem(49, makeItem(Material.EMERALD, "&a&l+ Create Kit", "&7Click then type id in chat"));
        inventory.setItem(51, makeItem(Material.NETHER_STAR, "&b↺ Reload", "&7Reload kits.yml from disk"));
        inventory.setItem(53, (page + 1) < totalPages
                ? makeItem(Material.ARROW, "&eNext ►", "&7Page " + (page + 2) + "/" + totalPages)
                : glassPane(7));

        ItemStack filler = glassPane(8);
        for (int i = 0; i < perPage; i++) {
            int dataIdx = startIdx + i;
            if (dataIdx < kitIds.size()) {
                String kitId = kitIds.get(dataIdx);
                KitManager.Kit kit = plugin.getKitManager().getKit(kitId);
                inventory.setItem(KIT_SLOTS[i], buildKitItem(kit));
                slotToKit.put(KIT_SLOTS[i], kitId);
            } else {
                inventory.setItem(KIT_SLOTS[i], filler);
            }
        }

        if (player.getOpenInventory() != null
                && player.getOpenInventory().getTopInventory().getHolder() == this) {
            player.getOpenInventory().getTopInventory().setContents(inventory.getContents());
        } else {
            player.openInventory(inventory);
            player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
        }
    }

    public boolean prevPage() {
        if (page <= 0) return false;
        page--;
        return true;
    }

    public boolean nextPage() {
        List<String> kitIds = plugin.getKitManager().getEditableKitIds();
        if ((page + 1) * KIT_SLOTS.length >= kitIds.size()) return false;
        page++;
        return true;
    }

    public String getKitAtSlot(int slot) {
        return slotToKit.get(slot);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private ItemStack buildKitItem(KitManager.Kit kit) {
        if (kit == null) {
            return makeItem(Material.BARRIER, "&cMissing kit", "&7Not loaded");
        }
        ItemStack item = new ItemStack(kit.getIcon() != null ? kit.getIcon() : Material.CHEST);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&e&l" + kit.getDisplayName()));

        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color("&8" + kit.getId()));
        if (!kit.isMenuVisible()) {
            lore.add(ChatUtil.color("&7Hidden from /kit menu"));
        }
        if (kit.getPermission() != null && !kit.getPermission().isEmpty()) {
            lore.add(ChatUtil.color("&7Perm: &f" + kit.getPermission()));
        }
        if (kit.getCooldownSeconds() > 0) {
            lore.add(ChatUtil.color("&7Cooldown: &f" + kit.getCooldownSeconds() + "s"));
        }
        if (kit.getDescription() != null && !kit.getDescription().isEmpty()) {
            for (String line : kit.getDescription().split("\n")) {
                lore.add(ChatUtil.color("&7" + line));
            }
        }
        lore.add(ChatUtil.color(""));
        lore.add(ChatUtil.color("&eLeft &8→ Edit loadout"));
        lore.add(ChatUtil.color("&eRight &8→ Preview"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder() {
        ItemStack border = glassPane(7);
        for (int i = 0; i < 9; i++) inventory.setItem(i, border);
        for (int i = 9; i < 45; i += 9) {
            inventory.setItem(i, border);
            inventory.setItem(i + 8, border);
        }
        for (int i = 45; i < 54; i++) {
            if (inventory.getItem(i) == null) inventory.setItem(i, glassPane(15));
        }
    }

    private ItemStack makeItem(Material mat, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lore = new ArrayList<String>();
        for (String line : loreLines) lore.add(ChatUtil.color(line));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack glassPane(int colorData) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) colorData);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);
        return glass;
    }
}
