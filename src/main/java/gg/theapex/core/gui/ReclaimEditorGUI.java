package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.managers.CrateManager;
import gg.theapex.core.managers.SeasonResetManager;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * In-game editor for {@code reclaim.packs} — rank cards, crate-key amounts,
 * map-id. Opened from {@code /apexcore manage} → Reclaim.
 */
public final class ReclaimEditorGUI implements Listener {

    public static final String HUB_TITLE = color("&8» &b&lRECLAIM EDITOR &8«");
    public static final String PACK_TITLE = color("&8» &b&lRECLAIM PACK &8«");
    public static final String PICKER_TITLE = color("&8» &e&lADD RECLAIM KEY &8«");

    private static final String[] CANONICAL = {"warrior", "vanguard", "serpent", "apex"};
    private static final int[] PACK_SLOTS = {28, 29, 30, 31, 32, 33, 34};
    private static final int[] KEY_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25
    };
    private static final int[] PICKER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private static final int SLOT_ENABLED = 19;
    private static final int SLOT_MAP_ID = 21;
    private static final int SLOT_BUMP = 23;
    private static final int SLOT_BACK = 45;
    private static final int SLOT_ADD = 40;
    private static final int SLOT_GIVE = 49;
    private static final int SLOT_PREV = 48;
    private static final int SLOT_NEXT = 50;

    private final ApexCore plugin;
    private final Map<UUID, Boolean> awaitingMapId = new HashMap<UUID, Boolean>();

    public ReclaimEditorGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static class HubHolder implements InventoryHolder {
        private final Map<Integer, String> slotToPack = new HashMap<Integer, String>();
        public String packAt(int slot) { return slotToPack.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    public static class PackHolder implements InventoryHolder {
        private final String packId;
        private final Map<Integer, Integer> slotToKey = new HashMap<Integer, Integer>();
        public PackHolder(String packId) { this.packId = packId; }
        public String getPackId() { return packId; }
        public Integer keyAt(int slot) { return slotToKey.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    public static class PickerHolder implements InventoryHolder {
        private final String packId;
        private final int page;
        private final Map<Integer, String> slotToCrate = new HashMap<Integer, String>();
        public PickerHolder(String packId, int page) {
            this.packId = packId;
            this.page = page;
        }
        public String getPackId() { return packId; }
        public int getPage() { return page; }
        public String crateAt(int slot) { return slotToCrate.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    public void openHub(Player player) {
        HubHolder holder = new HubHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, HUB_TITLE);
        fillFrame(inv);

        boolean enabled = plugin.getConfig().getBoolean("reclaim.enabled", true);
        String mapId = cfgString("reclaim.map-id", "map-1");

        inv.setItem(4, item(Material.BOOK, "&b&lReclaim Editor",
                "&7One pack per rank. Highest pack wins.",
                "&7Once per rank per map. Rank-up unlocks",
                "&7the new pack (e.g. Serpent → APEX).",
                "",
                "&7Enabled: " + (enabled ? "&aON" : "&cOFF"),
                "&7Map: &f" + mapId));

        inv.setItem(SLOT_ENABLED, item(enabled ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                enabled ? "&a&lReclaim Enabled" : "&c&lReclaim Disabled",
                "&7Current: " + (enabled ? "&aON" : "&cOFF"),
                "",
                "&eClick to toggle"));

        inv.setItem(SLOT_MAP_ID, item(Material.NAME_TAG, "&b&lReclaim Map ID",
                "&7Current: &f" + mapId,
                "",
                "&eClick &7→ type in chat"));

        inv.setItem(SLOT_BUMP, item(Material.WATCH, "&e&lBump Map ID",
                "&7Current: &f" + mapId,
                "&7Next: &a" + SeasonResetManager.bumpReclaimMapId(mapId),
                "",
                "&7Lets everyone reclaim again.",
                "&eClick to bump"));

        List<String> packs = packIds();
        for (int i = 0; i < packs.size() && i < PACK_SLOTS.length; i++) {
            String id = packs.get(i);
            int slot = PACK_SLOTS[i];
            holder.slotToPack.put(slot, id);
            inv.setItem(slot, packCard(id));
        }

        inv.setItem(SLOT_BACK, item(Material.ARROW, "&c« Back", "&7Return to Apex Manage"));
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    public void openPack(Player player, String packId) {
        ensurePack(packId);
        PackHolder holder = new PackHolder(packId);
        Inventory inv = Bukkit.createInventory(holder, 54, PACK_TITLE);
        fillFrame(inv);

        List<KeyLine> keys = loadKeys(packId);
        String display = packDisplay(packId);
        inv.setItem(4, item(packIcon(packId), "&b&l" + display,
                "&7Id: &f" + packId,
                "&7Permission: &f" + packPermission(packId),
                "&7Priority: &f" + packPriority(packId),
                "&7Keys: &f" + keys.size(),
                "",
                "&eLeft/Right &7priority ±1",
                "&eShift &7priority ±5"));

        for (int i = 0; i < keys.size() && i < KEY_SLOTS.length; i++) {
            int slot = KEY_SLOTS[i];
            holder.slotToKey.put(slot, i);
            inv.setItem(slot, keyItem(keys.get(i)));
        }

        inv.setItem(SLOT_ADD, item(Material.HOPPER, "&a&lAdd Key",
                "&7Open the crate picker,",
                "&7or drop a crate key here.",
                "",
                "&eClick to pick a crate"));
        inv.setItem(SLOT_GIVE, item(Material.TRIPWIRE_HOOK, "&e&lGive Yourself",
                "&7Grants this pack's keys now.",
                "&7Does not mark reclaim claimed.",
                "",
                "&eClick to give"));
        inv.setItem(SLOT_BACK, item(Material.ARROW, "&c« Back", "&7Return to reclaim hub"));

        player.openInventory(inv);
    }

    public void openPicker(Player player, String packId, int page) {
        List<Crate> crates = listedCrates();
        int perPage = PICKER_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(crates.size() / (double) perPage));
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        PickerHolder holder = new PickerHolder(packId, page);
        Inventory inv = Bukkit.createInventory(holder, 54, PICKER_TITLE);
        fillFrame(inv);

        inv.setItem(4, item(Material.BOOK, "&e&lAdd a crate key",
                "&7Pack: &f" + packDisplay(packId),
                "&7Click a crate to add x1.",
                "&7Already on the pack? amount +1."));

        int start = (page - 1) * perPage;
        int end = Math.min(start + perPage, crates.size());
        for (int i = start; i < end; i++) {
            Crate crate = crates.get(i);
            int slot = PICKER_SLOTS[i - start];
            holder.slotToCrate.put(slot, crate.getId());
            inv.setItem(slot, pickerCrateItem(crate, amountOnPack(packId, crate.getId())));
        }

        if (page > 1) {
            inv.setItem(SLOT_PREV, item(Material.ARROW, "&e« Previous", "&7Page " + (page - 1)));
        }
        inv.setItem(49, item(Material.PAPER, "&ePage &f" + page + "/" + totalPages,
                "&7" + crates.size() + " crates"));
        if (page < totalPages) {
            inv.setItem(SLOT_NEXT, item(Material.ARROW, "&eNext »", "&7Page " + (page + 1)));
        }
        inv.setItem(SLOT_BACK, item(Material.ARROW, "&c« Back", "&7Return to pack"));

        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = e.getInventory().getHolder();
        if (!isOurs(holder)) return;

        e.setCancelled(true);
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getView().getTopInventory()) {
            return;
        }

        Player player = (Player) e.getWhoClicked();
        if (!player.hasPermission("apex.admin")) {
            player.closeInventory();
            return;
        }

        int slot = e.getRawSlot();
        ClickType click = e.getClick();

        if (holder instanceof HubHolder) {
            handleHub(player, (HubHolder) holder, slot, click);
        } else if (holder instanceof PackHolder) {
            handlePack(player, (PackHolder) holder, slot, click, e.getCursor());
        } else if (holder instanceof PickerHolder) {
            handlePicker(player, (PickerHolder) holder, slot);
        }
    }

    private void handleHub(Player player, HubHolder holder, int slot, ClickType click) {
        if (slot == SLOT_BACK) {
            if (plugin.getApexManageGUI() != null) {
                plugin.getApexManageGUI().openMain(player);
            }
            return;
        }
        if (slot == SLOT_ENABLED) {
            boolean next = !plugin.getConfig().getBoolean("reclaim.enabled", true);
            plugin.getConfig().set("reclaim.enabled", next);
            plugin.saveConfig();
            player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.2f);
            openHub(player);
            return;
        }
        if (slot == SLOT_MAP_ID) {
            awaitingMapId.put(player.getUniqueId(), Boolean.TRUE);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&6Config Editor"));
            player.sendMessage(ChatUtil.color("&7Type the new &freclaim.map-id&7 (e.g. &fmap-2&7)"));
            player.sendMessage(ChatUtil.color("&7or &fcancel"));
            return;
        }
        if (slot == SLOT_BUMP) {
            String current = cfgString("reclaim.map-id", "map-1");
            String next = SeasonResetManager.bumpReclaimMapId(current);
            plugin.getConfig().set("reclaim.map-id", next);
            plugin.saveConfig();
            player.sendMessage(ApexTheme.prefix("&aMap-id &f" + current + " &a→ &f" + next));
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.4f);
            openHub(player);
            return;
        }
        String packId = holder.packAt(slot);
        if (packId == null) return;
        if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
            givePack(player, packId);
            return;
        }
        openPack(player, packId);
    }

    private void handlePack(Player player, PackHolder holder, int slot, ClickType click, ItemStack cursor) {
        String packId = holder.getPackId();
        if (slot == SLOT_BACK) {
            openHub(player);
            return;
        }
        if (slot == SLOT_ADD || isKeySlot(slot)) {
            if (tryAddFromCursor(player, packId, cursor)) {
                openPack(player, packId);
                return;
            }
        }
        if (slot == SLOT_ADD) {
            openPicker(player, packId, 1);
            return;
        }
        if (slot == SLOT_GIVE) {
            givePack(player, packId);
            return;
        }
        if (slot == 4) {
            int delta = 1;
            if (click == ClickType.SHIFT_LEFT) delta = 5;
            else if (click == ClickType.SHIFT_RIGHT) delta = -5;
            else if (click == ClickType.RIGHT) delta = -1;
            int next = Math.max(0, packPriority(packId) + delta);
            plugin.getConfig().set("reclaim.packs." + packId + ".priority", next);
            plugin.saveConfig();
            player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.3f);
            openPack(player, packId);
            return;
        }

        Integer index = holder.keyAt(slot);
        if (index == null) {
            if (isKeySlot(slot)) {
                openPicker(player, packId, 1);
            }
            return;
        }

        List<KeyLine> keys = loadKeys(packId);
        if (index < 0 || index >= keys.size()) {
            openPack(player, packId);
            return;
        }

        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            keys.remove(index.intValue());
            saveKeys(packId, keys);
            player.playSound(player.getLocation(), Sound.ITEM_BREAK, 0.7f, 1.2f);
            openPack(player, packId);
            return;
        }

        int delta = 1;
        if (click == ClickType.SHIFT_LEFT) delta = 5;
        else if (click == ClickType.SHIFT_RIGHT) delta = -5;
        else if (click == ClickType.RIGHT) delta = -1;

        KeyLine line = keys.get(index.intValue());
        int next = line.amount + delta;
        if (next <= 0) {
            keys.remove(index.intValue());
            player.playSound(player.getLocation(), Sound.ITEM_BREAK, 0.7f, 1.2f);
        } else {
            line.amount = Math.min(64, next);
            player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.3f);
        }
        saveKeys(packId, keys);
        openPack(player, packId);
    }

    private void handlePicker(Player player, PickerHolder holder, int slot) {
        if (slot == SLOT_BACK) {
            openPack(player, holder.getPackId());
            return;
        }
        if (slot == SLOT_PREV) {
            openPicker(player, holder.getPackId(), holder.getPage() - 1);
            return;
        }
        if (slot == SLOT_NEXT) {
            openPicker(player, holder.getPackId(), holder.getPage() + 1);
            return;
        }
        String crateId = holder.crateAt(slot);
        if (crateId == null) return;
        addOrBumpKey(holder.getPackId(), crateId, 1);
        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.6f);
        player.sendMessage(ApexTheme.prefix("&aAdded &f" + crateId + " &ato &f" + packDisplay(holder.getPackId())));
        openPack(player, holder.getPackId());
    }

    private static boolean isKeySlot(int slot) {
        for (int keySlot : KEY_SLOTS) {
            if (keySlot == slot) return true;
        }
        return false;
    }

    private boolean tryAddFromCursor(Player player, String packId, ItemStack cursor) {
        if (cursor == null || cursor.getType() == Material.AIR) return false;
        CrateManager crates = plugin.getCrateManager();
        if (crates == null) return false;
        Crate crate = crates.getCrateByKey(cursor);
        if (crate == null) return false;
        addOrBumpKey(packId, crate.getId(), 1);
        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.6f);
        player.sendMessage(ApexTheme.prefix("&aAdded &f" + crate.getId() + " &ato &f" + packDisplay(packId)));
        return true;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (isOurs(e.getInventory().getHolder())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player player = e.getPlayer();
        if (!awaitingMapId.containsKey(player.getUniqueId())) return;

        e.setCancelled(true);
        awaitingMapId.remove(player.getUniqueId());
        final String input = e.getMessage().trim();

        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (input.equalsIgnoreCase("cancel") || input.isEmpty()) {
                    player.sendMessage(ApexTheme.prefix("&7Input cancelled."));
                    openHub(player);
                    return;
                }
                plugin.getConfig().set("reclaim.map-id", input);
                plugin.saveConfig();
                player.sendMessage(ApexTheme.prefix("&aSaved &f" + input));
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
                openHub(player);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        awaitingMapId.remove(e.getPlayer().getUniqueId());
    }

    private void givePack(Player player, String packId) {
        CrateManager crates = plugin.getCrateManager();
        if (crates == null) return;
        List<KeyLine> keys = loadKeys(packId);
        if (keys.isEmpty()) {
            player.sendMessage(ApexTheme.prefix("&c" + packDisplay(packId) + " has no keys."));
            return;
        }
        for (KeyLine line : keys) {
            if (crates.getCrate(line.crateId) == null) {
                player.sendMessage(ApexTheme.prefix("&cMissing crate &f" + line.crateId));
                continue;
            }
            crates.giveKey(player, line.crateId, line.amount, true);
        }
        player.sendMessage(ApexTheme.prefix("&aGave yourself the &f" + packDisplay(packId) + " &apack."));
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.4f);
    }

    private List<String> packIds() {
        LinkedHashSet<String> ids = new LinkedHashSet<String>();
        for (String id : CANONICAL) ids.add(id);
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("reclaim.packs");
        if (section != null) {
            List<String> extra = new ArrayList<String>(section.getKeys(false));
            Collections.sort(extra, String.CASE_INSENSITIVE_ORDER);
            for (String id : extra) {
                if (id != null && !id.trim().isEmpty()) ids.add(id.trim());
            }
        }
        return new ArrayList<String>(ids);
    }

    private void ensurePack(String packId) {
        FileConfiguration cfg = plugin.getConfig();
        String path = "reclaim.packs." + packId;
        boolean created = false;
        if (!cfg.isConfigurationSection(path)) {
            cfg.set(path + ".permission", defaultPermission(packId));
            cfg.set(path + ".display-name", packId.toUpperCase(Locale.ROOT));
            cfg.set(path + ".priority", defaultPriority(packId));
            cfg.set(path + ".keys", defaultKeyMaps(packId));
            created = true;
        }
        String perm = cfg.getString(path + ".permission", defaultPermission(packId));
        List<String> perms = new ArrayList<String>(cfg.getStringList("reclaim.permissions"));
        if (perm != null && !perm.trim().isEmpty() && !perms.contains(perm.trim())) {
            perms.add(perm.trim());
            cfg.set("reclaim.permissions", perms);
            created = true;
        }
        if (created) plugin.saveConfig();
    }

    private List<KeyLine> loadKeys(String packId) {
        List<KeyLine> keys = new ArrayList<KeyLine>();
        List<Map<?, ?>> maps = plugin.getConfig().getMapList("reclaim.packs." + packId + ".keys");
        if (maps == null) return keys;
        for (Map<?, ?> map : maps) {
            Object rawId = map.containsKey("crate") ? map.get("crate") : map.get("id");
            if (rawId == null) rawId = map.get("key");
            String crateId = rawId == null ? null : String.valueOf(rawId).trim();
            int amount = 1;
            Object rawAmount = map.get("amount");
            if (rawAmount instanceof Number) amount = ((Number) rawAmount).intValue();
            else if (rawAmount != null) {
                try {
                    amount = Integer.parseInt(String.valueOf(rawAmount));
                } catch (NumberFormatException ignored) {
                }
            }
            if (crateId == null || crateId.isEmpty()) continue;
            keys.add(new KeyLine(crateId, Math.max(1, amount)));
        }
        return keys;
    }

    private void saveKeys(String packId, List<KeyLine> keys) {
        ensurePack(packId);
        List<Map<String, Object>> maps = new ArrayList<Map<String, Object>>();
        for (KeyLine line : keys) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("crate", line.crateId);
            row.put("amount", Integer.valueOf(line.amount));
            maps.add(row);
        }
        plugin.getConfig().set("reclaim.packs." + packId + ".keys", maps);
        plugin.saveConfig();
    }

    private void addOrBumpKey(String packId, String crateId, int amount) {
        ensurePack(packId);
        List<KeyLine> keys = loadKeys(packId);
        for (KeyLine line : keys) {
            if (line.crateId.equalsIgnoreCase(crateId)) {
                line.amount = Math.min(64, line.amount + Math.max(1, amount));
                saveKeys(packId, keys);
                return;
            }
        }
        keys.add(new KeyLine(crateId, Math.max(1, amount)));
        saveKeys(packId, keys);
    }

    private int amountOnPack(String packId, String crateId) {
        for (KeyLine line : loadKeys(packId)) {
            if (line.crateId.equalsIgnoreCase(crateId)) return line.amount;
        }
        return 0;
    }

    private ItemStack packCard(String packId) {
        List<KeyLine> keys = loadKeys(packId);
        List<String> lore = new ArrayList<String>();
        lore.add("&7Permission: &f" + packPermission(packId));
        lore.add("&7Priority: &f" + packPriority(packId));
        lore.add("");
        if (keys.isEmpty()) {
            lore.add("&8No keys yet");
        } else {
            for (KeyLine line : keys) {
                lore.add("&8• &fx" + line.amount + " &e" + line.crateId);
            }
        }
        lore.add("");
        lore.add("&eClick &7to edit keys");
        lore.add("&eShift-click &7to give yourself");
        return item(packIcon(packId), "&b&l" + packDisplay(packId), lore.toArray(new String[0]));
    }

    private ItemStack keyItem(KeyLine line) {
        Crate crate = plugin.getCrateManager() == null ? null : plugin.getCrateManager().getCrate(line.crateId);
        ItemStack stack;
        if (crate != null && crate.getKeyItem() != null) {
            stack = crate.getKeyItem().clone();
        } else {
            stack = new ItemStack(Material.BARRIER);
        }
        stack.setAmount(Math.max(1, Math.min(64, line.amount)));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            String name = crate != null ? crate.getDisplayName() : "&c" + line.crateId;
            meta.setDisplayName(color("&e&lx" + line.amount + " &f" + ChatColor.stripColor(color(name))));
            List<String> lore = new ArrayList<String>();
            lore.add(color("&7Crate: &f" + line.crateId));
            lore.add(color("&7Amount: &f" + line.amount));
            if (crate == null) lore.add(color("&cMissing from crates.yml"));
            lore.add("");
            lore.add(color("&eLeft/Right &7±1"));
            lore.add(color("&eShift &7±5"));
            lore.add(color("&eQ &7remove"));
            meta.setLore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack pickerCrateItem(Crate crate, int onPack) {
        ItemStack stack = crate.getKeyItem() != null ? crate.getKeyItem().clone() : new ItemStack(Material.CHEST);
        stack.setAmount(1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color("&e" + crate.getDisplayName()));
            List<String> lore = new ArrayList<String>();
            lore.add(color("&7Id: &f" + crate.getId()));
            if (onPack > 0) lore.add(color("&7On this pack: &ax" + onPack));
            else lore.add(color("&7On this pack: &8none"));
            lore.add("");
            lore.add(color("&eClick to add x1"));
            meta.setLore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private List<Crate> listedCrates() {
        List<Crate> crates = new ArrayList<Crate>();
        if (plugin.getCrateManager() != null) {
            crates.addAll(plugin.getCrateManager().getCrates());
        }
        Collections.sort(crates, new Comparator<Crate>() {
            @Override
            public int compare(Crate a, Crate b) {
                return a.getId().compareToIgnoreCase(b.getId());
            }
        });
        return crates;
    }

    private String packDisplay(String packId) {
        String path = "reclaim.packs." + packId + ".display-name";
        String v = plugin.getConfig().getString(path, packId.toUpperCase(Locale.ROOT));
        return v == null || v.trim().isEmpty() ? packId.toUpperCase(Locale.ROOT) : v.trim();
    }

    private String packPermission(String packId) {
        return plugin.getConfig().getString("reclaim.packs." + packId + ".permission",
                defaultPermission(packId));
    }

    private int packPriority(String packId) {
        return plugin.getConfig().getInt("reclaim.packs." + packId + ".priority", defaultPriority(packId));
    }

    private static List<Map<String, Object>> defaultKeyMaps(String packId) {
        List<Map<String, Object>> keys = new ArrayList<Map<String, Object>>();
        String id = packId == null ? "" : packId.toLowerCase(Locale.ROOT);
        if ("warrior".equals(id)) {
            keys.add(keyMap("vote", 2));
        } else if ("vanguard".equals(id)) {
            keys.add(keyMap("vote", 3));
            keys.add(keyMap("event", 1));
        } else if ("serpent".equals(id)) {
            keys.add(keyMap("vote", 5));
            keys.add(keyMap("event", 2));
            keys.add(keyMap("kill", 1));
        } else if ("apex".equals(id)) {
            keys.add(keyMap("vote", 8));
            keys.add(keyMap("event", 3));
            keys.add(keyMap("kill", 2));
            keys.add(keyMap("apex", 1));
        }
        return keys;
    }

    private static Map<String, Object> keyMap(String crate, int amount) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("crate", crate);
        row.put("amount", Integer.valueOf(amount));
        return row;
    }

    private static String defaultPermission(String packId) {
        return "apex.rank." + packId.toLowerCase(Locale.ROOT);
    }

    private static int defaultPriority(String packId) {
        String key = packId == null ? "" : packId.toLowerCase(Locale.ROOT);
        if ("apex".equals(key)) return 30;
        if ("serpent".equals(key)) return 20;
        if ("vanguard".equals(key)) return 10;
        if ("warrior".equals(key)) return 5;
        if ("staff".equals(key)) return 1000;
        return 1;
    }

    private static Material packIcon(String packId) {
        String key = packId == null ? "" : packId.toLowerCase(Locale.ROOT);
        if ("warrior".equals(key)) return Material.IRON_CHESTPLATE;
        if ("vanguard".equals(key)) return Material.GOLD_CHESTPLATE;
        if ("serpent".equals(key)) return Material.EMERALD;
        if ("apex".equals(key)) return Material.NETHER_STAR;
        if ("staff".equals(key)) return Material.BLAZE_ROD;
        return Material.CHEST;
    }

    private String cfgString(String path, String def) {
        String v = plugin.getConfig().getString(path, def);
        return v != null ? v : def;
    }

    private static boolean isOurs(InventoryHolder holder) {
        return holder instanceof HubHolder
                || holder instanceof PackHolder
                || holder instanceof PickerHolder;
    }

    private static ItemStack item(Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        meta.setDisplayName(color(name));
        if (lore != null && lore.length > 0) {
            List<String> lines = new ArrayList<String>();
            for (String l : lore) lines.add(color(l));
            meta.setLore(lines);
        }
        it.setItemMeta(meta);
        return it;
    }

    private static void fillFrame(Inventory inv) {
        ItemStack pane = glass((short) 15);
        for (int i = 0; i < inv.getSize(); i++) {
            boolean edge = i < 9 || i >= inv.getSize() - 9 || i % 9 == 0 || i % 9 == 8;
            if (edge) inv.setItem(i, pane);
        }
    }

    private static ItemStack glass(short data) {
        ItemStack it = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = it.getItemMeta();
        if (m != null) {
            m.setDisplayName(" ");
            it.setItemMeta(m);
        }
        return it;
    }

    private static String color(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }

    private static final class KeyLine {
        private final String crateId;
        private int amount;

        private KeyLine(String crateId, int amount) {
            this.crateId = crateId;
            this.amount = amount;
        }
    }
}
