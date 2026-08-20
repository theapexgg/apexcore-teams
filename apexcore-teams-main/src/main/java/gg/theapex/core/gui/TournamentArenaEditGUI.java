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

import java.util.ArrayList;
import java.util.List;

public class TournamentArenaEditGUI implements InventoryHolder {

    public static final String TITLE_PREFIX = ChatUtil.color("&4Arena &8✦ &6");

    private final ApexCore plugin;
    private final TournamentManager tm;
    private final String arenaName;
    private Inventory inventory;

    public TournamentArenaEditGUI(ApexCore plugin, String arenaName) {
        this.plugin = plugin;
        this.tm = plugin.getTournamentManager();
        this.arenaName = arenaName == null ? "unknown" : arenaName.toLowerCase();
    }

    public void open(Player player) {
        render(player);
    }

    public void render(Player player) {
        String titleName = arenaName.length() > 14 ? arenaName.substring(0, 14) : arenaName;
        this.inventory = Bukkit.createInventory(this, 54, TITLE_PREFIX + titleName);
        fillBorder();

        Location[] locs = tm.getArenaConfigLocations(arenaName);
        boolean hasPos1 = locs != null && locs[0] != null;
        boolean hasPos2 = locs != null && locs[1] != null;
        boolean ready = hasPos1 && hasPos2;
        boolean busy = tm.isArenaBusy(arenaName);
        List<String> safeProblems = ready ? tm.validateArenaSafeSpawns(arenaName, tm.getSpecialTeamSize()) : new ArrayList<String>();

        inventory.setItem(4, makeStatusItem(ready, busy, safeProblems));
        inventory.setItem(20, makeItem(Material.EMERALD_BLOCK, "&a&lSet Pos1", "&7Sets Team 1 spawn to your", "&7current location.", "", hasPos1 ? "&aCurrent: set" : "&cCurrent: missing"));
        inventory.setItem(24, makeItem(Material.DIAMOND_BLOCK, "&b&lSet Pos2", "&7Sets Team 2 spawn to your", "&7current location.", "", hasPos2 ? "&aCurrent: set" : "&cCurrent: missing"));
        inventory.setItem(29, makeItem(Material.ENDER_PEARL, "&eTeleport Pos1", hasPos1 ? "&7Click to teleport." : "&cPos1 is missing."));
        inventory.setItem(33, makeItem(Material.ENDER_PEARL, "&eTeleport Pos2", hasPos2 ? "&7Click to teleport." : "&cPos2 is missing."));
        inventory.setItem(31, makeItem(safeProblems.isEmpty() && ready ? Material.BEACON : Material.REDSTONE_BLOCK,
                "&6&lTest 3v3 Spawns",
                "&7Checks every generated fighter spawn.",
                "&7Fixes the issue where one player",
                "&7can spawn inside/under arena blocks.",
                "",
                !ready ? "&cSet Pos1 and Pos2 first."
                        : safeProblems.isEmpty() ? "&aAll 3v3 spawns are safe." : "&cUnsafe: " + safeProblems.size() + " generated spawn(s)."));
        inventory.setItem(40, makeItem(Material.NAME_TAG, "&fRename Arena", "&7Click then type the new name in chat."));
        inventory.setItem(45, makeItem(Material.BARRIER, "&c&lDelete Arena", busy ? "&cArena is in use." : "&7Click, then confirm with &f/t yes&7."));
        inventory.setItem(49, makeItem(Material.ARROW, "&eBack", "&7Return to the arena list."));
        inventory.setItem(53, makeItem(Material.NETHER_STAR, "&bReload", "&7Reload arenas from config."));

        if (player.getOpenInventory() != null
                && player.getOpenInventory().getTopInventory().getHolder() == this) {
            player.getOpenInventory().getTopInventory().setContents(inventory.getContents());
        } else {
            player.openInventory(inventory);
            player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
        }
    }

    public String getArenaName() {
        return arenaName;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private ItemStack makeStatusItem(boolean ready, boolean busy, List<String> safeProblems) {
        Material material = busy ? Material.GOLD_BLOCK : ready ? Material.EMERALD : Material.REDSTONE;
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8" + arenaName));
        lore.add(ChatUtil.color(busy ? "&9▶ In use" : ready ? "&a✔ Ready" : "&e⚠ Incomplete"));
        lore.add(ChatUtil.color(ready && safeProblems.isEmpty() ? "&a✔ Safe 3v3 spawns" : ready ? "&c✖ Unsafe generated spawns" : "&c✖ Missing positions"));
        if (ready && !safeProblems.isEmpty()) {
            lore.add(ChatUtil.color(""));
            int shown = 0;
            for (String problem : safeProblems) {
                if (shown++ >= 5) break;
                lore.add(ChatUtil.color("&c• " + problem));
            }
            if (safeProblems.size() > 5) lore.add(ChatUtil.color("&7+" + (safeProblems.size() - 5) + " more"));
        }
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&l" + arenaName.toUpperCase()));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder() {
        ItemStack border = glassPane(7);
        for (int i = 0; i < 9; i++) inventory.setItem(i, border);
        for (int i = 45; i < 54; i++) inventory.setItem(i, border);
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
