package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentPrizePreset;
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

public class TournamentPrizeEditorGUI implements InventoryHolder {

    public static final String LIST_TITLE = ChatUtil.color("&4&lAdmin &8✦ &6Tournament Prizes");
    public static final String EDIT_TITLE_PREFIX = ChatUtil.color("&4&lAdmin &8✦ &6Prize: ");

    private static final int[] PRIZE_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private final ApexCore plugin;
    private final TournamentManager tournamentManager;
    private Inventory inventory;
    private int page = 0;
    private final Map<Integer, String> slotToKey = new java.util.HashMap<>();
    private String editingKey;

    public TournamentPrizeEditorGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.tournamentManager = plugin.getTournamentManager();
    }

    public void openList(Player player) {
        editingKey = null;
        page = 0;
        renderList(player);
    }

    public void openEdit(Player player, String prizeKey) {
        editingKey = prizeKey;
        renderEdit(player);
    }

    public void renderList(Player player) {
        slotToKey.clear();
        inventory = Bukkit.createInventory(this, 54, LIST_TITLE);
        fillBorder();

        List<String> keys = tournamentManager.getPrizeKeys();
        int perPage = PRIZE_SLOTS.length;
        int startIdx = page * perPage;
        int totalPages = Math.max(1, (int) Math.ceil(keys.size() / (double) perPage));

        inventory.setItem(45, page > 0
                ? makeItem(Material.ARROW, "&e◄ Previous", "&7Page " + page + "/" + totalPages)
                : glassPane(7));
        inventory.setItem(47, makeItem(Material.BOOK, "&6&lPrize Editor",
                "&7Total presets: &f" + keys.size(),
                "",
                "&eClick a preset to edit",
                "&aEmerald &8→ Create new"));
        inventory.setItem(49, makeItem(Material.EMERALD, "&a&l+ Create Preset", "&7Click then type id in chat"));
        inventory.setItem(53, (page + 1) < totalPages
                ? makeItem(Material.ARROW, "&eNext ►", "&7Page " + (page + 2) + "/" + totalPages)
                : glassPane(7));

        for (int i = 0; i < perPage; i++) {
            int dataIdx = startIdx + i;
            if (dataIdx < keys.size()) {
                String key = keys.get(dataIdx);
                inventory.setItem(PRIZE_SLOTS[i], buildPresetItem(tournamentManager.loadPrizePreset(key)));
                slotToKey.put(PRIZE_SLOTS[i], key);
            } else {
                inventory.setItem(PRIZE_SLOTS[i], glassPane(8));
            }
        }

        openOrRefresh(player);
    }

    public void renderEdit(Player player) {
        if (editingKey == null) return;
        TournamentPrizePreset preset = tournamentManager.loadPrizePreset(editingKey);
        inventory = Bukkit.createInventory(this, 54, EDIT_TITLE_PREFIX + editingKey);

        fillBorder();
        inventory.setItem(4, makeItem(Material.NETHER_STAR, "&6&l" + preset.getDisplayName(),
                "&7Key: &f" + preset.getKey(),
                "",
                "&eClick to edit display name"));

        inventory.setItem(20, makeItem(Material.GOLD_BLOCK, "&6&l1st Place",
                mergeLore(loreForLines(preset.getFirst()), "", "&eClick to edit lines in chat")));
        inventory.setItem(22, makeItem(Material.IRON_BLOCK, "&e&l2nd Place",
                mergeLore(loreForLines(preset.getSecond()), "", "&eClick to edit lines in chat")));
        inventory.setItem(24, makeItem(Material.STONE, "&f&l3rd Place",
                mergeLore(loreForLines(preset.getThird()), "", "&eClick to edit lines in chat")));

        inventory.setItem(40, makeItem(Material.ARROW, "&e◄ Back", "&7Return to prize list"));
        inventory.setItem(49, makeItem(Material.TNT, "&c&lDelete Preset",
                "&7Shift-click confirm in list",
                "&7Or use delete here then &f/t yes"));

        openOrRefresh(player);
    }

    private String[] loreForLines(List<String> lines) {
        List<String> lore = new ArrayList<>();
        if (lines == null || lines.isEmpty()) {
            lore.add("&7(none)");
            return lore.toArray(new String[0]);
        }
        int count = Math.min(4, lines.size());
        for (int i = 0; i < count; i++) {
            lore.add("&8- &f" + lines.get(i).replace('§', '&'));
        }
        if (lines.size() > count) {
            lore.add("&7+" + (lines.size() - count) + " more");
        }
        return lore.toArray(new String[0]);
    }

    private String[] mergeLore(String[] lines, String... extra) {
        List<String> out = new ArrayList<>();
        if (lines != null) {
            for (String line : lines) {
                out.add(line);
            }
        }
        if (extra != null) {
            for (String line : extra) {
                out.add(line);
            }
        }
        return out.toArray(new String[0]);
    }

    private ItemStack buildPresetItem(TournamentPrizePreset preset) {
        ItemStack item = new ItemStack(Material.CHEST);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6" + preset.getDisplayName()));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7Key: &f" + preset.getKey()));
        lore.add("");
        appendTierLore(lore, "&6#1", preset.getFirst());
        appendTierLore(lore, "&e#2", preset.getSecond());
        appendTierLore(lore, "&f#3", preset.getThird());
        if (!preset.hasStructuredTiers() && !preset.getLegacyLines().isEmpty()) {
            lore.add(ChatUtil.color("&7Legacy lines: &f" + preset.getLegacyLines().size()));
        }
        lore.add("");
        lore.add(ChatUtil.color("&eClick to edit"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void appendTierLore(List<String> lore, String label, List<String> lines) {
        if (lines == null || lines.isEmpty()) return;
        lore.add(ChatUtil.color(label + " &8» &f" + lines.get(0).replace('§', '&')));
    }

    public boolean prevPage() {
        if (editingKey != null || page <= 0) return false;
        page--;
        return true;
    }

    public boolean nextPage() {
        if (editingKey != null) return false;
        List<String> keys = tournamentManager.getPrizeKeys();
        if ((page + 1) * PRIZE_SLOTS.length >= keys.size()) return false;
        page++;
        return true;
    }

    public String getPrizeAtSlot(int slot) {
        return slotToKey.get(slot);
    }

    public String getEditingKey() {
        return editingKey;
    }

    public boolean isEditMode() {
        return editingKey != null;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private void openOrRefresh(Player player) {
        if (player.getOpenInventory() != null
                && player.getOpenInventory().getTopInventory().getHolder() == this) {
            player.getOpenInventory().getTopInventory().setContents(inventory.getContents());
        } else {
            player.openInventory(inventory);
            player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
        }
    }

    private void fillBorder() {
        ItemStack pane = glassPane(7);
        for (int i = 0; i < 9; i++) inventory.setItem(i, pane);
        for (int i = 45; i < 54; i++) inventory.setItem(i, pane);
        inventory.setItem(9, pane);
        inventory.setItem(17, pane);
        inventory.setItem(18, pane);
        inventory.setItem(26, pane);
        inventory.setItem(27, pane);
        inventory.setItem(35, pane);
        inventory.setItem(36, pane);
        inventory.setItem(44, pane);
    }

    private ItemStack glassPane(int data) {
        return makeItem(Material.STAINED_GLASS_PANE, " ", data);
    }

    private ItemStack makeItem(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) (mat == Material.STAINED_GLASS_PANE ? 7 : 0));
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        if (lore.length > 0) {
            List<String> lines = new ArrayList<>();
            for (String line : lore) {
                if (line != null) lines.add(ChatUtil.color(line));
            }
            meta.setLore(lines);
        }
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack makeItem(Material mat, String name, int data, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        if (lore.length > 0) {
            List<String> lines = new ArrayList<>();
            for (String line : lore) {
                if (line != null) lines.add(ChatUtil.color(line));
            }
            meta.setLore(lines);
        }
        item.setItemMeta(meta);
        return item;
    }
}
