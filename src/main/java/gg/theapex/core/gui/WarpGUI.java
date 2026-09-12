package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.WarpManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class WarpGUI implements Listener {

    public static final String TITLE = ChatUtil.color("&8» &6&lWARP MENU &8«");

    private final ApexCore plugin;
    private final WarpManager warpManager;

    // Slots in a 54-slot inventory where warp icons are placed (3×7 grid inside borders)
    private static final int[] WARP_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    public WarpGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.warpManager = plugin.getWarpManager();
    }

    public void openWarpMenu(Player p) {
        if (!isStaff(p)) return;

        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        // Border: black panes on outer ring
        ItemStack border = glassPane((short) 15, " ");
        ItemStack accent = glassPane((short) 7, " ");
        for (int i = 0; i < 54; i++) {
            if (isBorder(i)) {
                inv.setItem(i, border);
            } else {
                inv.setItem(i, accent);
            }
        }

        // Bottom info bar
        inv.setItem(49, infoItem());

        // Warp icons — center grid
        List<String> names = new ArrayList<>(warpManager.getWarpNames());
        names.sort(String.CASE_INSENSITIVE_ORDER);

        for (int i = 0; i < Math.min(names.size(), WARP_SLOTS.length); i++) {
            String name = names.get(i);
            Location loc = warpManager.getWarp(name);
            if (loc != null) {
                inv.setItem(WARP_SLOTS[i], warpIcon(name, loc));
            }
        }

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 0.8f, 1.1f);
    }

    // ── Item builders ─────────────────────────────────────────────────────────

    private ItemStack warpIcon(String warpName, Location loc) {
        ItemStack item = new ItemStack(Material.ENDER_PEARL);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&l" + warpName.toUpperCase()));
        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(ChatUtil.color("&7World &8» &f" + loc.getWorld().getName()));
        lore.add(ChatUtil.color("&7Coordinates &8» &f" + (int) loc.getX() + ", " + (int) loc.getY() + ", " + (int) loc.getZ()));
        lore.add("");
        lore.add(ChatUtil.color("&eClick &7to warp"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack infoItem() {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lINFO"));
        meta.setLore(Arrays.asList(
                "",
                ChatUtil.color("&7A &e5 second &7warmup applies to all warps."),
                ChatUtil.color("&7Moving or entering &ccombat &7will cancel the teleport."),
                ""
        ));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack glassPane(short data, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        item.setItemMeta(meta);
        return item;
    }

    private static boolean isStaff(Player player) {
        return player.hasPermission("apex.staff") || player.hasPermission("apex.admin");
    }

    private boolean isBorder(int slot) {
        int row = slot / 9;
        int col = slot % 9;
        return row == 0 || row == 5 || col == 0 || col == 8;
    }

    // ── Click handler ─────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (e.getView() == null || !TITLE.equals(e.getView().getTitle())) return;

        e.setCancelled(true);

        if (e.getClickedInventory() == null) return;
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;

        int slot = e.getRawSlot();
        if (slot < 0 || slot >= 54) return;

        // Only act on warp-slot clicks
        boolean isWarpSlot = false;
        for (int ws : WARP_SLOTS) {
            if (ws == slot) { isWarpSlot = true; break; }
        }
        if (!isWarpSlot) return;

        Player p = (Player) e.getWhoClicked();
        if (!isStaff(p)) {
            p.closeInventory();
            return;
        }
        String displayName = ChatColor.stripColor(item.getItemMeta().getDisplayName()).trim();
        String warpName = displayName.toLowerCase();

        if (!warpManager.hasWarp(warpName)) {
            p.sendMessage(ChatUtil.channel("WARP") + ChatUtil.color("&cWarp not found."));
            return;
        }

        p.closeInventory();
        warpManager.teleportWithWarmup(p, warpManager.getWarp(warpName), warpName);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null || !TITLE.equals(e.getView().getTitle())) return;
        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }
}
