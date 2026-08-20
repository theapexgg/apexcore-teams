package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class TournamentArenaGUI implements InventoryHolder {

    public static final String TITLE = ChatUtil.color("&4&lAdmin &8✦ &6Tournament Arenas");

    private static final int[] ARENA_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ApexCore plugin;
    private final TournamentManager tm;
    private Inventory inventory;
    private int page = 0;
    private final Map<Integer, String> slotToArena = new HashMap<>();

    public TournamentArenaGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.tm = plugin.getTournamentManager();
    }

    public void open(Player player) {
        this.page = 0;
        render(player);
    }

    public void render(Player player) {
        slotToArena.clear();
        this.inventory = Bukkit.createInventory(this, 54, TITLE);
        fillBorder();

        List<String> arenaKeys = tm.getAllArenaConfigKeys();
        int perPage = ARENA_SLOTS.length;
        int startIdx = page * perPage;
        int totalPages = Math.max(1, (int) Math.ceil(arenaKeys.size() / (double) perPage));

        inventory.setItem(45, page > 0
                ? makeItem(Material.ARROW, "&e◄ Previous", "&7Page " + page + "/" + totalPages)
                : glassPane(7));
        inventory.setItem(47, makeItem(Material.BOOK, "&6&lArena Manager",
                "&7Total: &f" + arenaKeys.size(),
                "&7Page: &f" + (page + 1) + "/" + totalPages,
                "",
                "&eClick an arena &8→ Open edit page",
                "&aCreate &8→ Add new arena",
                "&cShift+Click arena &8→ Quick delete"));
        inventory.setItem(49, makeItem(Material.EMERALD, "&a&l+ Create Arena", "&7Click then type name in chat"));
        inventory.setItem(51, makeItem(Material.NETHER_STAR, "&b↺ Reload", "&7Reload from config"));
        inventory.setItem(53, (page + 1) < totalPages
                ? makeItem(Material.ARROW, "&eNext ►", "&7Page " + (page + 2) + "/" + totalPages)
                : glassPane(7));

        ItemStack filler = glassPane(8);
        for (int i = 0; i < perPage; i++) {
            int dataIdx = startIdx + i;
            if (dataIdx < arenaKeys.size()) {
                String name = arenaKeys.get(dataIdx);
                Location[] locs = tm.getArenaConfigLocations(name);
                inventory.setItem(ARENA_SLOTS[i], buildArenaItem(name, locs));
                slotToArena.put(ARENA_SLOTS[i], name);
            } else {
                inventory.setItem(ARENA_SLOTS[i], filler);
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
        int total = tm.getAllArenaConfigKeys().size();
        if ((page + 1) * ARENA_SLOTS.length >= total) return false;
        page++;
        return true;
    }

    public String getArenaAtSlot(int slot) {
        return slotToArena.get(slot);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private ItemStack buildArenaItem(String name, Location[] locs) {
        boolean hasPos1 = locs != null && locs[0] != null;
        boolean hasPos2 = locs != null && locs[1] != null;
        boolean ready = hasPos1 && hasPos2;
        boolean busy = tm.isArenaBusy(name);

        Material mat = Material.STAINED_CLAY;
        short data = ready ? (short) 5 : (hasPos1 || hasPos2 ? (short) 4 : (short) 14);
        if (busy) data = 1;

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8" + name));
        lore.add(ChatUtil.color(busy ? "&9▶ In use" : ready ? "&a✔ Ready" : "&e⚠ Incomplete"));
        lore.add(ChatUtil.color((hasPos1 ? "&a✔" : "&c✖") + " &7Pos1"));
        lore.add(ChatUtil.color((hasPos2 ? "&a✔" : "&c✖") + " &7Pos2"));
        lore.add(ChatUtil.color(""));
        lore.add(ChatUtil.color("&eClick &8→ Open edit page"));
        lore.add(ChatUtil.color("&cShift+Click &8→ Quick delete"));

        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color((busy ? "&9" : ready ? "&a" : "&e") + "&l" + name.toUpperCase()));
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
