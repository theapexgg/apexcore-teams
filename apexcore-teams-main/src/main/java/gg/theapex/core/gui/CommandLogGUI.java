package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.CommandLogManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

public class CommandLogGUI implements Listener {

    private static final int[] INTERIOR_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final Map<UUID, UUID> activeLookup = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> activePage = new ConcurrentHashMap<>();
    private static final int ITEMS_PER_PAGE = INTERIOR_SLOTS.length;

    public static void open(Player viewer, OfflinePlayer target, ApexCore plugin) {
        open(viewer, target, plugin, 1);
    }

    public static void open(Player viewer, OfflinePlayer target, ApexCore plugin, int page) {
        activeLookup.put(viewer.getUniqueId(), target.getUniqueId());
        activePage.put(viewer.getUniqueId(), page);

        String targetName = target.getName() == null ? "Unknown" : target.getName();
        Inventory inv = Bukkit.createInventory(new CommandLogHolder(plugin), 54, ChatUtil.color("&8» &0Logs: " + targetName));
        drawBorder(inv, target);

        List<CommandLogManager.CommandLogEntry> history = plugin.getCommandLogManager().getHistory(target.getUniqueId());
        int totalPages = Math.max(1, (int) Math.ceil((double) history.size() / ITEMS_PER_PAGE));
        int validPage = Math.max(1, Math.min(page, totalPages));
        activePage.put(viewer.getUniqueId(), validPage);
        int start = (validPage - 1) * ITEMS_PER_PAGE;
        int end = Math.min(start + ITEMS_PER_PAGE, history.size());

        if (history.isEmpty()) {
            ItemStack empty = new ItemStack(Material.BARRIER);
            ItemMeta meta = empty.getItemMeta();
            meta.setDisplayName(ChatUtil.color("&cNo recent commands recorded."));
            empty.setItemMeta(meta);
            inv.setItem(22, empty);
        } else {
            int slotIdx = 0;
            for (int i = start; i < end; i++) {
                if (slotIdx >= INTERIOR_SLOTS.length) break;

                CommandLogManager.CommandLogEntry entry = history.get(i);
                ItemStack paper = new ItemStack(Material.PAPER);
                ItemMeta meta = paper.getItemMeta();
                String statusColor = entry.isCancelled() ? "&cBlocked" : "&aExecuted";
                meta.setDisplayName(ChatUtil.color("&eCommand &8• " + statusColor));
                meta.setLore(Arrays.asList(
                        ChatUtil.color("&7[" + plugin.getCommandLogManager().formatAbsoluteTime(entry.getTimestamp()) + "] &e" + entry.getCommand()),
                        ChatUtil.color("&7Status: " + (entry.isCancelled() ? "&cCancelled" : "&aAllowed")),
                        "",
                        ChatUtil.color("&8Recorded live this runtime.")
                ));
                paper.setItemMeta(meta);
                inv.setItem(INTERIOR_SLOTS[slotIdx], paper);
                slotIdx++;
            }
        }

        if (validPage > 1) {
            inv.setItem(45, createSimpleItem(Material.ARROW, "&e&l<- Previous Page", "&7Go to page " + (validPage - 1)));
        }
        inv.setItem(49, createSimpleItem(Material.BOOK, "&f&lPage " + validPage + " &7/ " + totalPages,
                "&7Showing recent command activity"));
        if (validPage < totalPages) {
            inv.setItem(53, createSimpleItem(Material.ARROW, "&e&lNext Page ->", "&7Go to page " + (validPage + 1)));
        }

        viewer.openInventory(inv);
        viewer.playSound(viewer.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    private static void drawBorder(Inventory inv, OfflinePlayer target) {
        ItemStack dark = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta dm = dark.getItemMeta(); dm.setDisplayName(" "); dark.setItemMeta(dm);

        for (int i = 0; i < inv.getSize(); i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, dark);
            }
        }

        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta sm = (SkullMeta) skull.getItemMeta();
        sm.setOwner(target.getName());
        sm.setDisplayName(ChatUtil.color("&b&l" + target.getName() + "'s Logs"));
        sm.setLore(Arrays.asList(
                ChatUtil.color("&7Shows up to 120 most recent commands."),
                ChatUtil.color("&7Sensitive auth commands are masked.")
        ));
        skull.setItemMeta(sm);
        inv.setItem(4, skull);
    }

    private static ItemStack createSimpleItem(Material material, String name, String lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        meta.setLore(Arrays.asList(ChatUtil.color(lore)));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof CommandLogHolder)) return;
        e.setCancelled(true);

        if (!(e.getWhoClicked() instanceof Player)) return;
        Player viewer = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;

        UUID targetUuid = activeLookup.get(viewer.getUniqueId());
        if (targetUuid == null) return;
        int page = activePage.getOrDefault(viewer.getUniqueId(), 1);
        OfflinePlayer target = Bukkit.getOfflinePlayer(targetUuid);
        CommandLogHolder holder = (CommandLogHolder) e.getInventory().getHolder();
        ApexCore plugin = holder.plugin;

        if (e.getRawSlot() == 45 && item.getType() == Material.ARROW) {
            open(viewer, target, plugin, page - 1);
            viewer.playSound(viewer.getLocation(), Sound.CLICK, 1f, 1.2f);
            return;
        }

        if (e.getRawSlot() == 53 && item.getType() == Material.ARROW) {
            open(viewer, target, plugin, page + 1);
            viewer.playSound(viewer.getLocation(), Sound.CLICK, 1f, 1.2f);
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH)
    public void onDrag(org.bukkit.event.inventory.InventoryDragEvent e) {
        if (e.getView() == null || e.getView().getTopInventory() == null) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof CommandLogHolder)) return;

        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private static class CommandLogHolder implements InventoryHolder {
        private final ApexCore plugin;
        private CommandLogHolder(ApexCore plugin) { this.plugin = plugin; }
        @Override public Inventory getInventory() { return null; }
    }
}