package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Simple config-backed editor for Arsenal outpost loot drops.
 *
 * Supported item formats:
 *  - MATERIAL:min:max
 *  - RARITY:MATERIAL:min:max
 */
public class ArsenalLootEditorGUI implements Listener {

    public static final String TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lArsenal &8» &6Loot Editor");

    private static final int SIZE = 54;
    private static final int PREVIOUS = 45;
    private static final int ADD_HAND = 49;
    private static final int RELOAD = 50;
    private static final int NEXT = 53;
    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final String[] RARITIES = {"COMMON", "RARE", "LEGENDARY"};

    private final ApexCore plugin;
    private final Map<UUID, Session> sessions = new HashMap<UUID, Session>();

    public ArsenalLootEditorGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        open(player, "arsenal", 0);
    }

    public void open(Player player, String outpostId) {
        open(player, outpostId, 0);
    }

    private void open(Player player, String outpostId, int page) {
        String id = sanitizeOutpostId(outpostId);
        String path = path(id);
        if (!plugin.getConfig().isConfigurationSection("outposts." + id)) {
            player.sendMessage(ChatColor.RED + "Outpost not found in config.yml: " + id);
            return;
        }
        Session session = new Session();
        session.outpostId = id;
        session.page = Math.max(0, page);
        sessions.put(player.getUniqueId(), session);
        render(player, session);
    }

    private void render(Player player, Session session) {
        List<String> entries = getEntries(session.outpostId);
        int maxPage = Math.max(0, (entries.size() - 1) / CONTENT_SLOTS.length);
        if (session.page > maxPage) session.page = maxPage;

        Inventory inv = Bukkit.createInventory(null, SIZE, TITLE);
        fillBorder(inv);

        inv.setItem(4, icon(Material.CHEST, "&6&lArsenal Loot Editor",
                "&7Outpost: &f" + session.outpostId,
                "&7Items: &f" + entries.size(),
                "&7Page: &f" + (session.page + 1) + "&7/&f" + (maxPage + 1),
                "",
                "&7Left click reward: &ecycle rarity",
                "&7Right click reward: &a+1 max amount",
                "&7Shift-right reward: &c-1 max amount",
                "&7Drop key reward: &cremove"));

        int start = session.page * CONTENT_SLOTS.length;
        for (int i = 0; i < CONTENT_SLOTS.length; i++) {
            int index = start + i;
            if (index >= entries.size()) break;
            inv.setItem(CONTENT_SLOTS[i], buildRewardItem(index, parse(entries.get(index))));
        }

        inv.setItem(PREVIOUS, icon(Material.ARROW, "&e&lPrevious Page", "&7Go back one page"));
        inv.setItem(ADD_HAND, icon(Material.EMERALD_BLOCK, "&a&lAdd Item In Hand",
                "&7Adds your held item material to the table.",
                "&7Amount becomes the default min/max range."));
        inv.setItem(RELOAD, icon(Material.REDSTONE_COMPARATOR, "&b&lReload Outposts",
                "&7Reloads config and reward timers after edits."));
        inv.setItem(NEXT, icon(Material.ARROW, "&e&lNext Page", "&7Go forward one page"));

        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        if (event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;

        Player player = (Player) event.getWhoClicked();
        if (!player.hasPermission("apex.outpost.admin")) {
            player.closeInventory();
            return;
        }

        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.closeInventory();
            return;
        }

        int slot = event.getRawSlot();
        if (slot == PREVIOUS) {
            session.page = Math.max(0, session.page - 1);
            render(player, session);
            return;
        }
        if (slot == NEXT) {
            session.page++;
            render(player, session);
            return;
        }
        if (slot == ADD_HAND) {
            addHeldItem(player, session);
            return;
        }
        if (slot == RELOAD) {
            plugin.reloadConfig();
            plugin.getOutpostManager().reloadFromConfig();
            player.sendMessage(ChatColor.GREEN + "Reloaded outpost config and loot timers.");
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.5f, 1.2f);
            render(player, session);
            return;
        }

        Integer contentIndex = contentIndex(slot);
        if (contentIndex == null) return;
        int absoluteIndex = session.page * CONTENT_SLOTS.length + contentIndex;
        List<String> entries = getEntries(session.outpostId);
        if (absoluteIndex < 0 || absoluteIndex >= entries.size()) return;

        LootEntry entry = parse(entries.get(absoluteIndex));
        ClickType click = event.getClick();
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP || click == ClickType.MIDDLE) {
            entries.remove(absoluteIndex);
            saveEntries(session.outpostId, entries);
            player.sendMessage(ChatColor.RED + "Removed Arsenal loot entry: " + entry.material.name());
            player.playSound(player.getLocation(), Sound.FIZZ, 0.4f, 1.0f);
            render(player, session);
            return;
        }
        if (click.isRightClick()) {
            int delta = click.isShiftClick() ? -1 : 1;
            entry.max = Math.max(entry.min, entry.max + delta);
            entries.set(absoluteIndex, entry.serialize());
            saveEntries(session.outpostId, entries);
            render(player, session);
            return;
        }
        if (click.isLeftClick()) {
            entry.rarity = nextRarity(entry.rarity);
            entries.set(absoluteIndex, entry.serialize());
            saveEntries(session.outpostId, entries);
            render(player, session);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
    }

    private void addHeldItem(Player player, Session session) {
        ItemStack hand = player.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            player.sendMessage(ChatColor.RED + "Hold an item first.");
            return;
        }
        if (plugin.getCrateManager() != null && plugin.getCrateManager().getCrateByKey(hand) != null) {
            player.sendMessage(ChatColor.RED + "Crate keys are not loot items. They go to the team leader as virtual keys.");
            return;
        }
        LootEntry entry = new LootEntry();
        entry.rarity = "COMMON";
        entry.material = hand.getType();
        entry.min = Math.max(1, hand.getAmount());
        entry.max = Math.max(entry.min, hand.getAmount());
        List<String> entries = getEntries(session.outpostId);
        entries.add(entry.serialize());
        saveEntries(session.outpostId, entries);
        player.sendMessage(ChatColor.GREEN + "Added " + hand.getType().name() + " to Arsenal loot.");
        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 0.5f, 1.3f);
        render(player, session);
    }

    private List<String> getEntries(String outpostId) {
        return new ArrayList<String>(plugin.getConfig().getStringList(path(outpostId)));
    }

    private void saveEntries(String outpostId, List<String> entries) {
        FileConfiguration config = plugin.getConfig();
        config.set(path(outpostId), entries);
        plugin.saveConfig();
    }

    private String path(String outpostId) {
        return "outposts." + sanitizeOutpostId(outpostId) + ".rewards.loot_drop.items";
    }

    private String sanitizeOutpostId(String id) {
        if (id == null || id.trim().isEmpty()) return "arsenal";
        return id.trim().toLowerCase(Locale.ROOT).replace(" ", "_");
    }

    private Integer contentIndex(int slot) {
        for (int i = 0; i < CONTENT_SLOTS.length; i++) {
            if (CONTENT_SLOTS[i] == slot) return i;
        }
        return null;
    }

    private LootEntry parse(String raw) {
        LootEntry entry = new LootEntry();
        entry.rarity = "COMMON";
        entry.material = Material.DIAMOND;
        entry.min = 1;
        entry.max = 1;
        if (raw == null) return entry;
        String[] parts = raw.split(":");
        int offset = 0;
        if (parts.length >= 2 && isRarity(parts[0])) {
            entry.rarity = parts[0].toUpperCase(Locale.ROOT);
            offset = 1;
        }
        if (offset < parts.length && "item".equalsIgnoreCase(parts[offset])) {
            if (parts.length > offset + 1) {
                entry.token = parts[offset + 1].toLowerCase(Locale.ROOT);
                entry.material = tokenMaterial(entry.token);
            }
            int numStart = offset + 2;
            try {
                if (parts.length > numStart) entry.min = Math.max(1, Integer.parseInt(parts[numStart]));
                if (parts.length > numStart + 1) entry.max = Math.max(entry.min, Integer.parseInt(parts[numStart + 1]));
                else entry.max = entry.min;
            } catch (Exception ignored) {
            }
            return entry;
        }
        try {
            entry.material = Material.valueOf(parts[offset].toUpperCase(Locale.ROOT));
            if (parts.length > offset + 1) entry.min = Math.max(1, Integer.parseInt(parts[offset + 1]));
            if (parts.length > offset + 2) entry.max = Math.max(entry.min, Integer.parseInt(parts[offset + 2]));
            else entry.max = entry.min;
        } catch (Exception ignored) {
        }
        return entry;
    }

    private Material tokenMaterial(String token) {
        if ("web".equals(token)) return Material.WEB;
        if ("mix_plate".equals(token) || "p3u3".equals(token) || "p4u3".equals(token)) {
            return Material.DIAMOND_CHESTPLATE;
        }
        return Material.DIAMOND;
    }

    private String tokenLabel(String token) {
        if ("web".equals(token)) return "Web Field";
        if ("mix_plate".equals(token)) return "Mix plate";
        if ("p3u3".equals(token)) return "P3U3 plate";
        if ("p4u3".equals(token)) return "P4U3 plate";
        return token;
    }

    private boolean isRarity(String value) {
        if (value == null) return false;
        String upper = value.toUpperCase(Locale.ROOT);
        return Arrays.asList(RARITIES).contains(upper);
    }

    private String nextRarity(String rarity) {
        String current = rarity == null ? "COMMON" : rarity.toUpperCase(Locale.ROOT);
        for (int i = 0; i < RARITIES.length; i++) {
            if (RARITIES[i].equals(current)) {
                return RARITIES[(i + 1) % RARITIES.length];
            }
        }
        return "COMMON";
    }

    private ItemStack buildRewardItem(int index, LootEntry entry) {
        ItemStack item = new ItemStack(entry.material, Math.max(1, Math.min(64, entry.max)));
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(rarityColor(entry.rarity) + "&l" + entry.rarity + " &8» &f" + displayName(entry)));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&7Index: &f" + (index + 1)));
        lore.add(color("&7Amount: &f" + entry.min + "&7-&f" + entry.max));
        lore.add(color("&7Saved: &f" + entry.serialize()));
        lore.add("");
        lore.add(color("&eLeft click &7cycle rarity"));
        lore.add(color("&aRight click &7increase max"));
        lore.add(color("&cShift-right &7decrease max"));
        lore.add(color("&cDrop/Middle &7remove"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private String rarityColor(String rarity) {
        if ("LEGENDARY".equalsIgnoreCase(rarity)) return "&6";
        if ("RARE".equalsIgnoreCase(rarity)) return "&b";
        return "&7";
    }

    private ItemStack icon(Material material, String name, String... lore) {
        return icon(new ItemStack(material), name, lore);
    }

    private ItemStack icon(ItemStack item, String name, String... lore) {
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        List<String> colored = new ArrayList<String>();
        for (String line : lore) colored.add(color(line));
        meta.setLore(colored);
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder(Inventory inv) {
        ItemStack pane = icon(new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 7), " ");
        for (int i = 0; i < inv.getSize(); i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) inv.setItem(i, pane);
        }
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }

    private static class Session {
        String outpostId;
        int page;
    }

    private static class LootEntry {
        String rarity;
        Material material;
        String token;
        int min;
        int max;

        String serialize() {
            String rarityPart = rarity.toUpperCase(Locale.ROOT);
            if (token != null && !token.isEmpty()) {
                return rarityPart + ":item:" + token + ":" + min + ":" + max;
            }
            return rarityPart + ":" + material.name() + ":" + min + ":" + max;
        }
    }

    private String displayName(LootEntry entry) {
        if (entry.token != null && !entry.token.isEmpty()) return tokenLabel(entry.token);
        return entry.material.name();
    }
}
