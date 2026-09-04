package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class EventManageGUI implements Listener {

    private final ApexCore plugin;
    private final EventManager manager;

    public EventManageGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getEventManager();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 45, ChatUtil.color("&8» &0Architectural Hub"));
        drawBorder(inv);

        inv.setItem(19, createItem(Material.DIAMOND_SWORD, "&6&lTDM Editor", "&7Configure Team Spawns"));
        inv.setItem(20, createItem(Material.IRON_SWORD, "&e&lFFA Editor", "&7Configure Free For All"));
        inv.setItem(21, createItem(Material.LEASH, "&b&lSUMO Editor", "&7Configure Sumo Arena"));
        inv.setItem(22, createItem(Material.DIAMOND_SPADE, "&f&lSPLEEF Editor", "&7Configure Spleef Arena"));
        inv.setItem(23, createItem(Material.BOW, "&c&lOITC Editor", "&7Configure OITC Spawns"));
        inv.setItem(24, createItem(Material.WOOL, "&d&lBLOCK PARTY Editor", (short) 6, "&7Configure Colors"));
        inv.setItem(25, createItem(Material.GOLD_SWORD, "&6&lLMS Editor", "&7Configure Warzone LMS"));
        inv.setItem(28, createItem(Material.NETHER_STAR, "&6&lRELIC Editor", "&7Configure Relic Arena"));
        inv.setItem(29, createItem(Material.CHEST, "&6&lHUNGER GAMES Editor", "&7Configure HG Bowl"));
        inv.setItem(30, createItem(Material.BANNER, "&c&lRED ROVER Editor", "&7Configure team spawns"));

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public void openMapSelect(Player p, String mode) {
        Inventory inv = Bukkit.createInventory(null, 45, ChatUtil.color("&8» &0Database: " + mode.toUpperCase()));
        drawBorder(inv);

        List<String> maps = manager.getMaps(mode);
        if (maps.isEmpty()) {
            inv.setItem(22, createItem(Material.COAL_BLOCK, "&c&lNO RECORDS FOUND"));
        } else {
            for (String map : maps) {
                inv.addItem(createItem(Material.EMPTY_MAP, "&6&lARENA: &f" + map));
            }
        }

        inv.setItem(40, createItem(Material.ARROW, "&c« Back"));
        p.openInventory(inv);
    }

    public void openMapDetails(Player p, String mode, String map) {
        Inventory inv = Bukkit.createInventory(null, 45, ChatUtil.color("&8» &0Settings: " + mode.toUpperCase() + " / " + map));
        drawBorder(inv);

        List<ItemStack> pointItems = new ArrayList<>();
        String[] required;

        if (mode.equalsIgnoreCase("LMS")) {
            required = new String[]{"L1", "L2", "L3", "L4", "center", "lobby", "spectator"};
        } else if (mode.equalsIgnoreCase("RELIC")) {
            required = new String[]{"L1", "L2", "L3", "L4", "relic", "lobby", "spectator"};
        } else if (mode.equalsIgnoreCase("HUNGERGAMES")) {
            required = new String[]{"L1", "L2", "L3", "L4", "L5", "L6", "L7", "L8", "center", "lobby", "spectator"};
        } else if (mode.equalsIgnoreCase("FFA") || mode.equalsIgnoreCase("SPLEEF") || mode.equalsIgnoreCase("OITC") || mode.equalsIgnoreCase("BLOCKPARTY")) {
            required = new String[]{"L1", "L2", "L3", "L4", "lobby", "spectator"};
        } else {
            required = new String[]{"team1", "team2", "lobby", "spectator"};
        }

        for (String type : required) {
            boolean isSet = manager.getLocation(mode, map, type) != null;
            Material mat = isSet ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK;
            pointItems.add(createItem(mat, "&6&lPOINT: &e" + type.toUpperCase(),
                    "&7Status: " + (isSet ? "&a&lSET" : "&c&lNOT SET"), "", isSet ? "&4&nShift-Click to Delete" : "&8Waiting..."));
        }

        if (mode.equalsIgnoreCase("SUMO") || mode.equalsIgnoreCase("SPLEEF") || mode.equalsIgnoreCase("BLOCKPARTY") || mode.equalsIgnoreCase("HUNGERGAMES") || mode.equalsIgnoreCase("REDROVER")) {
            boolean regionSet = plugin.getConfig().contains("events." + mode.toLowerCase() + ".regions." + map);
            Material mat = regionSet ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK;
            pointItems.add(createItem(mat, "&b&lREGION LINK", "&7Status: " + (regionSet ? "&a&lLINKED" : "&c&lUNLINKED"), "", "&7Use /event setlocation ... region"));
        }

        int[] dynamicSlots;
        int size = pointItems.size();
        if (size == 4) dynamicSlots = new int[]{20, 21, 23, 24};
        else if (size == 5) dynamicSlots = new int[]{20, 21, 22, 23, 24};
        else if (size == 6) dynamicSlots = new int[]{19, 20, 21, 23, 24, 25};
        else if (size == 7) dynamicSlots = new int[]{19, 20, 21, 22, 23, 24, 25};
        else if (size == 8) dynamicSlots = new int[]{19, 20, 21, 22, 23, 24, 25, 28};
        else dynamicSlots = new int[]{10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};

        for (int i = 0; i < size; i++) {
            inv.setItem(dynamicSlots[i], pointItems.get(i));
        }

        inv.setItem(40, createItem(Material.ARROW, "&c« Back"));
        inv.setItem(44, createItem(Material.TNT, "&4&lWIPE REGISTRY"));
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getInventory() == null || e.getInventory().getTitle() == null) return;
        String rawTitle = e.getInventory().getTitle();
        String plainTitle = ChatColor.stripColor(rawTitle);
        if (!plainTitle.startsWith("» Architectural Hub")
                && !plainTitle.startsWith("» Database:")
                && !plainTitle.startsWith("» Settings:")) return;

        e.setCancelled(true);
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;
        Player p = (Player) e.getWhoClicked();

        if (plainTitle.equals("» Architectural Hub")) {
            if (item.getType() == Material.DIAMOND_SWORD) openMapSelect(p, "TDM");
            else if (item.getType() == Material.IRON_SWORD) openMapSelect(p, "FFA");
            else if (item.getType() == Material.LEASH) openMapSelect(p, "SUMO");
            else if (item.getType() == Material.DIAMOND_SPADE) openMapSelect(p, "SPLEEF");
            else if (item.getType() == Material.BOW) openMapSelect(p, "OITC");
            else if (item.getType() == Material.WOOL) openMapSelect(p, "BLOCKPARTY");
            else if (item.getType() == Material.GOLD_SWORD) openMapSelect(p, "LMS");
            else if (item.getType() == Material.NETHER_STAR) openMapSelect(p, "RELIC");
            else if (item.getType() == Material.CHEST) openMapSelect(p, "HUNGERGAMES");
            else if (item.getType() == Material.BANNER) openMapSelect(p, "REDROVER");
        }
        else if (plainTitle.contains("Database:")) {
            String mode = plainTitle.replace("» Database: ", "").trim();
            if (item.getType() == Material.ARROW) open(p);
            else if (item.getType() == Material.EMPTY_MAP) {
                String mapName = ChatColor.stripColor(item.getItemMeta().getDisplayName()).replace("ARENA: ", "");
                openMapDetails(p, mode, mapName);
            }
        }
        else if (plainTitle.contains("Settings:")) {
            String content = plainTitle.replace("» Settings: ", "");
            String[] parts = content.split(" / ");
            String mode = parts[0].trim();
            String map = parts[1].trim();

            if (item.getType() == Material.ARROW) openMapSelect(p, mode);
            else if (item.getType() == Material.TNT && e.isShiftClick()) {
                manager.removeMap(mode, map);
                openMapSelect(p, mode);
            }
            else if ((item.getType() == Material.EMERALD_BLOCK || item.getType() == Material.REDSTONE_BLOCK) && e.isShiftClick()) {
                String type = ChatColor.stripColor(item.getItemMeta().getDisplayName()).replace("POINT: ", "").toLowerCase();
                if (!type.contains("region")) {
                    manager.removeLocation(mode, map, type);
                    openMapDetails(p, mode, map);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null) return;
        String title = e.getView().getTitle();
        if (title == null) return;
        String plain = ChatColor.stripColor(title);
        if (!plain.startsWith("» Architectural Hub")
                && !plain.startsWith("» Database:")
                && !plain.startsWith("» Settings:")) return;

        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private void drawBorder(Inventory inv) {
        ItemStack dark = createItem(Material.STAINED_GLASS_PANE, " ", (short) 15);
        for (int i = 0; i < inv.getSize(); i++) {
            if (i < 9 || i >= inv.getSize() - 9 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, dark);
            }
        }
    }

    private ItemStack createItem(Material mat, String name, String... lore) { return createItem(mat, name, (short) 0, lore); }
    private ItemStack createItem(Material mat, String name, short data, String... lore) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> list = new ArrayList<>();
        for (String s : lore) list.add(ChatUtil.color(s));
        meta.setLore(list);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }
}