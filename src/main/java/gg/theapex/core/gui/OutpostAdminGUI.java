package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.Outpost.BuffConfig;
import gg.theapex.core.data.Outpost.OutpostBuffType;
import gg.theapex.core.managers.OutpostManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Admin GUI for editing outpost passive buffs ({@code /outpost admin edit}).
 */
public class OutpostAdminGUI implements Listener {

    public static final String HUB_TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lOutposts &8» &cAdmin");
    public static final String EDIT_TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lOutposts &8» &6Edit Buffs");
    public static final String PICK_TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lOutposts &8» &aAdd Buff");

    private static final int HUB_SIZE = 54;
    private static final int EDIT_SIZE = 54;
    private static final int PICK_SIZE = 54;

    private static final int EDIT_BACK = 45;
    private static final int EDIT_SAVE = 49;
    private static final int EDIT_ADD = 53;
    private static final int PICK_BACK = 45;

    private static final int[] HUB_SLOTS = {19, 20, 21, 22, 23, 24, 25};
    private static final int[] EDIT_BUFF_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};

    private final ApexCore plugin;
    private final Map<UUID, EditSession> sessions = new HashMap<UUID, EditSession>();

    public OutpostAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openHub(Player player) {
        sessions.remove(player.getUniqueId());
        OutpostManager om = plugin.getOutpostManager();
        List<Outpost> sites = new ArrayList<Outpost>(om.getAllOutposts());

        Inventory inv = Bukkit.createInventory(null, HUB_SIZE, HUB_TITLE);
        fillBorder(inv, HUB_SIZE);

        inv.setItem(4, icon(Material.NETHER_STAR, "&c&lOutpost Buff Editor",
                "&7Click an outpost to edit its passive buffs.",
                "&7Changes save to &fconfig.yml&7."));

        int count = Math.min(sites.size(), HUB_SLOTS.length);
        int start = (HUB_SLOTS.length - count) / 2;
        for (int i = 0; i < count; i++) {
            Outpost op = sites.get(i);
            inv.setItem(HUB_SLOTS[start + i], buildHubItem(op));
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.1f);
    }

    public void openEditor(Player player, String outpostId) {
        Outpost op = plugin.getOutpostManager().getOutpost(outpostId);
        if (op == null) {
            player.sendMessage(ChatColor.RED + "Outpost not found.");
            return;
        }

        EditSession session = new EditSession();
        session.outpostId = op.getId().toLowerCase(Locale.ROOT);
        session.draft = OutpostManager.copyBuffMap(op.getBuffs());
        sessions.put(player.getUniqueId(), session);
        renderEditor(player, session);
    }

    private void renderEditor(Player player, EditSession session) {
        Outpost op = plugin.getOutpostManager().getOutpost(session.outpostId);
        if (op == null) {
            player.closeInventory();
            sessions.remove(player.getUniqueId());
            return;
        }

        Inventory inv = Bukkit.createInventory(null, EDIT_SIZE, EDIT_TITLE);
        fillBorder(inv, EDIT_SIZE);

        inv.setItem(4, icon(Material.BEACON, "&6&l" + op.getDisplayName(),
                "&7Config id: &f" + session.outpostId,
                "",
                "&7Left click buff: &c-1% &8(shift &c-5%&8)",
                "&7Right click buff: &a+1% &8(shift &a+5%&8)",
                "&7Drop / middle click: &cremove buff"));

        List<OutpostBuffType> types = new ArrayList<OutpostBuffType>(session.draft.keySet());
        for (int i = 0; i < EDIT_BUFF_SLOTS.length; i++) {
            if (i >= types.size()) break;
            OutpostBuffType type = types.get(i);
            BuffConfig buff = session.draft.get(type);
            inv.setItem(EDIT_BUFF_SLOTS[i], buildBuffItem(type, buff));
        }

        inv.setItem(EDIT_BACK, icon(Material.ARROW, "&7&lBack", "&7Discard unsaved changes"));
        inv.setItem(EDIT_SAVE, icon(Material.EMERALD_BLOCK, "&a&lSave Buffs",
                "&7Write to &fconfig.yml",
                "&7and apply in memory"));
        inv.setItem(EDIT_ADD, icon(new ItemStack(Material.INK_SACK, 1, (short) 10), "&a&lAdd Buff",
                "&7Pick a buff type to add"));

        player.openInventory(inv);
    }

    private void openBuffPicker(Player player, EditSession session) {
        Inventory inv = Bukkit.createInventory(null, PICK_SIZE, PICK_TITLE);
        fillBorder(inv, PICK_SIZE);

        int slot = 10;
        OutpostManager om = plugin.getOutpostManager();
        for (OutpostBuffType type : OutpostBuffType.values()) {
            if (!om.isEditableBuffType(type)) continue;
            if (session.draft.containsKey(type)) continue;
            if (slot >= 44) break;
            if (slot % 9 == 8) slot += 2;
            inv.setItem(slot++, buildPickItem(type));
        }

        inv.setItem(PICK_BACK, icon(Material.ARROW, "&7&lBack", "&7Return to buff editor"));
        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        String title = e.getView().getTitle();
        if (!HUB_TITLE.equals(title) && !EDIT_TITLE.equals(title) && !PICK_TITLE.equals(title)) return;

        e.setCancelled(true);
        if (e.getRawSlot() >= e.getView().getTopInventory().getSize()) return;

        Player player = (Player) e.getWhoClicked();
        if (!player.hasPermission("apex.outpost.admin")) {
            player.closeInventory();
            return;
        }

        if (HUB_TITLE.equals(title)) {
            handleHubClick(player, e.getRawSlot(), e.getCurrentItem());
            return;
        }
        if (PICK_TITLE.equals(title)) {
            handlePickClick(player, e.getRawSlot(), e.getCurrentItem());
            return;
        }
        handleEditClick(player, e.getRawSlot(), e.getClick(), e.getCurrentItem());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        sessions.remove(e.getPlayer().getUniqueId());
    }

    private void handleHubClick(Player player, int slot, ItemStack item) {
        String id = getHiddenId(item);
        if (id == null) return;
        openEditor(player, id);
    }

    private void handleEditClick(Player player, int slot, ClickType click, ItemStack item) {
        EditSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.closeInventory();
            return;
        }

        if (slot == EDIT_BACK) {
            sessions.remove(player.getUniqueId());
            openHub(player);
            return;
        }
        if (slot == EDIT_SAVE) {
            plugin.getOutpostManager().applyBuffDraft(session.outpostId, session.draft);
            plugin.getOutpostManager().saveOutpostBuffs(session.outpostId);
            Outpost op = plugin.getOutpostManager().getOutpost(session.outpostId);
            player.sendMessage(ChatColor.GREEN + "Saved buffs for "
                    + (op != null ? op.getDisplayName() : session.outpostId) + " to config.yml.");
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.5f, 1.4f);
            renderEditor(player, session);
            return;
        }
        if (slot == EDIT_ADD) {
            openBuffPicker(player, session);
            return;
        }

        OutpostBuffType type = getBuffTypeFromItem(item);
        if (type == null || !session.draft.containsKey(type)) return;

        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP || click == ClickType.MIDDLE) {
            session.draft.remove(type);
            player.playSound(player.getLocation(), Sound.FIZZ, 0.4f, 1.2f);
            renderEditor(player, session);
            return;
        }

        BuffConfig buff = session.draft.get(type);
        if (buff == null) return;

        int delta = 1;
        if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
            delta = 5;
        }
        if (click == ClickType.LEFT || click == ClickType.SHIFT_LEFT) {
            adjustBuffPercent(buff, -delta);
        } else if (click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT) {
            adjustBuffPercent(buff, delta);
        } else {
            return;
        }

        player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.6f);
        renderEditor(player, session);
    }

    private void handlePickClick(Player player, int slot, ItemStack item) {
        EditSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.closeInventory();
            return;
        }
        if (slot == PICK_BACK) {
            renderEditor(player, session);
            return;
        }

        OutpostBuffType type = getBuffTypeFromItem(item);
        if (type == null) return;

        BuffConfig buff = new BuffConfig(type);
        buff.set("percent", defaultPercentFor(type));
        session.draft.put(type, buff);
        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 0.4f, 1.3f);
        renderEditor(player, session);
    }

    private void adjustBuffPercent(BuffConfig buff, int delta) {
        if (buff.getType() == OutpostBuffType.NO_HUNGER) return;
        if (buff.getPropertyKeys().contains("percent") || usesPercent(buff.getType())) {
            double next = Math.max(0.0, buff.getDouble("percent", 0.0) + delta);
            buff.set("percent", next);
            return;
        }
        int next = Math.max(0, buff.getInt("level", 1) + delta);
        buff.set("level", next);
    }

    private boolean usesPercent(OutpostBuffType type) {
        switch (type) {
            case DAMAGE_BOOST:
            case DAMAGE_REDUCTION:
            case COIN_BOOST:
            case POINTS_BOOST:
            case XP_BOOST:
                return true;
            default:
                return false;
        }
    }

    private double defaultPercentFor(OutpostBuffType type) {
        switch (type) {
            case DAMAGE_BOOST:
            case DAMAGE_REDUCTION:
                return 10.0;
            case COIN_BOOST:
            case POINTS_BOOST:
                return 10.0;
            case XP_BOOST:
                return 25.0;
            default:
                return 10.0;
        }
    }

    private ItemStack buildHubItem(Outpost op) {
        Material mat = hubIcon(op.getId());
        List<String> lore = new ArrayList<String>();
        lore.add(c("&8&m-----------------------------"));
        Map<OutpostBuffType, BuffConfig> buffs = op.getBuffs();
        if (buffs.isEmpty()) {
            lore.add(c("&7No passive buffs configured"));
        } else {
            lore.add(c("&6Buffs:"));
            for (BuffConfig buff : buffs.values()) {
                lore.add(c(" &8\u25b8 " + formatBuffLabel(buff)));
            }
        }
        lore.add("");
        lore.add(c("&aClick to edit buffs"));
        lore.add(c("&0id:" + op.getId().toLowerCase(Locale.ROOT)));
        return icon(mat, "&e&l" + op.getDisplayName(), lore.toArray(new String[0]));
    }

    private ItemStack buildBuffItem(OutpostBuffType type, BuffConfig buff) {
        Material mat = buffMaterial(type);
        List<String> lore = new ArrayList<String>();
        lore.add(c("&8&m-----------------------------"));
        lore.add(c("&7" + formatBuffLabel(buff)));
        if (usesPercent(type)) {
            lore.add(c("&7Percent: &f" + (int) buff.getDouble("percent", 0.0) + "%"));
        } else if (type == OutpostBuffType.NO_HUNGER) {
            lore.add(c("&7Toggle buff — no numeric value"));
        } else {
            lore.add(c("&7Level: &f" + buff.getInt("level", 1)));
        }
        lore.add("");
        lore.add(c("&7Left: &c-1% &8| &7Shift-left: &c-5%"));
        lore.add(c("&7Right: &a+1% &8| &7Shift-right: &a+5%"));
        lore.add(c("&7Drop: &cremove"));
        lore.add(c("&0buff:" + type.name()));
        return icon(mat, "&6&l" + prettyTypeName(type), lore.toArray(new String[0]));
    }

    private ItemStack buildPickItem(OutpostBuffType type) {
        return icon(buffMaterial(type), "&a&l" + prettyTypeName(type),
                "&7Click to add this buff",
                "&0buff:" + type.name());
    }

    private Material hubIcon(String id) {
        switch (id.toLowerCase(Locale.ROOT)) {
            case "arsenal": return Material.IRON_SWORD;
            case "forge": return Material.NETHER_STAR;
            case "shrine": return Material.COMPASS;
            case "mint": return Material.EMERALD;
            case "well": return Material.WATER_BUCKET;
            case "drip": return Material.WATER_BUCKET;
            default: return Material.BEACON;
        }
    }

    private Material buffMaterial(OutpostBuffType type) {
        switch (type) {
            case DAMAGE_BOOST: return Material.DIAMOND_SWORD;
            case DAMAGE_REDUCTION: return Material.IRON_CHESTPLATE;
            case COIN_BOOST: return Material.GOLD_INGOT;
            case POINTS_BOOST: return Material.NETHER_STAR;
            case XP_BOOST: return Material.EXP_BOTTLE;
            case NO_HUNGER: return Material.COOKED_BEEF;
            default: return Material.PAPER;
        }
    }

    private String formatBuffLabel(BuffConfig buff) {
        switch (buff.getType()) {
            case DAMAGE_BOOST:
                return c("&c+" + (int) buff.getDouble("percent", 0) + "% Damage Dealt");
            case DAMAGE_REDUCTION:
                return c("&b-" + (int) buff.getDouble("percent", 0) + "% Damage Taken");
            case COIN_BOOST:
                return c("&6+" + (int) buff.getDouble("percent", 0) + "% Kill Money");
            case POINTS_BOOST:
                return c("&e+" + (int) buff.getDouble("percent", 0) + "% Team Points");
            case XP_BOOST:
                return c("&b+" + (int) buff.getDouble("percent", 0) + "% Vanilla XP");
            case NO_HUNGER:
                return c("&aNo Hunger Loss");
            default:
                return c("&7" + buff.getType().name());
        }
    }

    private String prettyTypeName(OutpostBuffType type) {
        return type.name().replace('_', ' ');
    }

    private String getHiddenId(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return null;
        for (String line : item.getItemMeta().getLore()) {
            String stripped = ChatColor.stripColor(line).trim().toLowerCase(Locale.ROOT);
            if (stripped.startsWith("id:")) {
                return stripped.substring(3);
            }
        }
        return null;
    }

    private OutpostBuffType getBuffTypeFromItem(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return null;
        for (String line : item.getItemMeta().getLore()) {
            String stripped = ChatColor.stripColor(line).trim();
            if (stripped.toLowerCase(Locale.ROOT).startsWith("buff:")) {
                try {
                    return OutpostBuffType.valueOf(stripped.substring(5).trim().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private ItemStack icon(Material mat, String name, String... lore) {
        return icon(new ItemStack(mat), name, lore);
    }

    private ItemStack icon(ItemStack item, String name, String... lore) {
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(c(name));
        if (lore.length > 0) {
            List<String> lines = new ArrayList<String>();
            for (String line : lore) lines.add(c(line));
            meta.setLore(lines);
        }
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder(Inventory inv, int size) {
        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = pane.getItemMeta();
        meta.setDisplayName(" ");
        pane.setItemMeta(meta);
        for (int i = 0; i < size; i++) {
            inv.setItem(i, pane);
        }
    }

    private String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private static final class EditSession {
        private String outpostId;
        private Map<OutpostBuffType, BuffConfig> draft = new LinkedHashMap<OutpostBuffType, BuffConfig>();
    }
}
