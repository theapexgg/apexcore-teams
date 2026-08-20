package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.StoredDuelKit;
import gg.theapex.core.managers.DuelKitManager;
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
 * Paginated admin list of duel/tournament kits.
 */
public class TournamentKitEditorGUI implements InventoryHolder {

    public static final String TITLE = ChatUtil.color("&4&lAdmin &8✦ &6Tournament Kits");

    private static final int[] KIT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ApexCore plugin;
    private final DuelKitManager kitManager;
    private Inventory inventory;
    private int page = 0;
    private final Map<Integer, String> slotToKit = new java.util.HashMap<>();

    public TournamentKitEditorGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.kitManager = plugin.getDuelKitManager();
    }

    public void open(Player player) {
        page = 0;
        render(player);
    }

    public void render(Player player) {
        slotToKit.clear();
        inventory = Bukkit.createInventory(this, 54, TITLE);
        fillBorder();

        List<String> kitIds = kitManager.getEditableKitIds();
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
                "&cShift+Click &8→ Reset or delete"));
        inventory.setItem(49, makeItem(Material.EMERALD, "&a&l+ Create Kit", "&7Click then type id in chat"));
        inventory.setItem(51, makeItem(Material.NETHER_STAR, "&b↺ Reload", "&7Reload kits from config"));
        inventory.setItem(53, (page + 1) < totalPages
                ? makeItem(Material.ARROW, "&eNext ►", "&7Page " + (page + 2) + "/" + totalPages)
                : glassPane(7));

        ItemStack filler = glassPane(8);
        for (int i = 0; i < perPage; i++) {
            int dataIdx = startIdx + i;
            if (dataIdx < kitIds.size()) {
                String kitId = kitIds.get(dataIdx);
                inventory.setItem(KIT_SLOTS[i], buildKitItem(kitManager.resolve(kitId)));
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
        List<String> kitIds = kitManager.getEditableKitIds();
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

    private ItemStack buildKitItem(StoredDuelKit kit) {
        Material mat = kit.getIcon() != null ? kit.getIcon() : Material.CHEST;
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&e&l" + kit.getDisplayName()));

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8" + kit.getId()));
        if (kit.isCustom()) {
            lore.add(ChatUtil.color("&dCustom kit"));
        } else if (kit.hasOverride()) {
            lore.add(ChatUtil.color("&6Modified override"));
        } else {
            lore.add(ChatUtil.color("&7Default loadout"));
        }
        if (kit.getDescription() != null && !kit.getDescription().isEmpty()) {
            lore.add(ChatUtil.color("&7" + kit.getDescription()));
        }
        lore.add(ChatUtil.color(""));
        lore.add(ChatUtil.color("&eLeft &8→ Edit"));
        lore.add(ChatUtil.color("&eRight &8→ Preview"));
        lore.add(ChatUtil.color("&cShift &8→ " + (kit.isCustom() ? "Delete" : "Reset override")));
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
        List<String> lore = new ArrayList<>();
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
