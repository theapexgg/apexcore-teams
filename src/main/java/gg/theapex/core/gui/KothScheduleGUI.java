package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.managers.KothManager.KothSchedule;
import gg.theapex.core.managers.KothManager.KothScheduleDraft;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Interactive KoTH / Citadel schedule editor (times, days, event type).
 */
public class KothScheduleGUI implements Listener {

    public static final String LIST_TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lKoTH &8» &eSchedule");
    public static final String EDIT_TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lKoTH &8» &eEdit Time");

    private static final int LIST_SIZE = 54;
    private static final int EDIT_SIZE = 45;

    private static final int[] LIST_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private static final int LIST_BACK = 45;
    private static final int LIST_ADD = 49;

    private static final int EDIT_HOUR_MINUS = 10;
    private static final int EDIT_MIN_MINUS = 12;
    private static final int EDIT_TIME = 13;
    private static final int EDIT_MIN_PLUS = 14;
    private static final int EDIT_HOUR_PLUS = 16;

    private static final int EDIT_DAY_MON = 19;
    private static final int EDIT_PRESET_ALL = 28;
    private static final int EDIT_PRESET_WEEK = 29;
    private static final int EDIT_PRESET_WEEKEND = 30;
    private static final int EDIT_EVENT_TYPE = 32;

    private static final int EDIT_DELETE = 38;
    private static final int EDIT_BACK = 40;
    private static final int EDIT_SAVE = 41;

    private static final DayOfWeek[] DAY_ORDER = {
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY
    };

    private final ApexCore plugin;
    private final Map<UUID, EditSession> sessions = new HashMap<>();
    private final Map<UUID, Boolean> returnToSetup = new HashMap<>();

    public KothScheduleGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openList(Player player) {
        openList(player, false);
    }

    public void openList(Player player, boolean returnToSetupOnBack) {
        sessions.remove(player.getUniqueId());
        returnToSetup.put(player.getUniqueId(), returnToSetupOnBack);
        Inventory inv = Bukkit.createInventory(null, LIST_SIZE, LIST_TITLE);
        fillGlass(inv, LIST_SIZE, -1);

        List<KothSchedule> schedules = plugin.getKothManager().getSchedules();
        for (int i = 0; i < LIST_SLOTS.length; i++) {
            if (i >= schedules.size()) break;
            inv.setItem(LIST_SLOTS[i], scheduleListIcon(schedules.get(i), i));
        }

        inv.setItem(LIST_BACK, icon(Material.ARROW, "&7&lBack",
                returnToSetupOnBack ? "&7Return to &f/koth setup" : "&7Close"));
        inv.setItem(LIST_ADD, icon(Material.EMERALD, "&a&lAdd schedule",
                "&7Create a new auto-start time",
                "",
                "&aClick"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.15f);
    }

    public void openEditor(Player player, int index, KothScheduleDraft draft) {
        EditSession session = new EditSession();
        session.index = index;
        session.draft = draft;
        sessions.put(player.getUniqueId(), session);
        renderEditor(player, session);
    }

    private void renderEditor(Player player, EditSession session) {
        KothScheduleDraft draft = session.draft;
        Inventory inv = Bukkit.createInventory(null, EDIT_SIZE, EDIT_TITLE);
        fillGlass(inv, EDIT_SIZE, -1);

        inv.setItem(EDIT_HOUR_MINUS, icon(Material.REDSTONE_BLOCK, "&c&l-1 Hour"));
        inv.setItem(EDIT_MIN_MINUS, icon(Material.GOLD_NUGGET, "&6&l-15 Min"));
        inv.setItem(EDIT_TIME, icon(Material.WATCH, "&e&l" + draft.formatTime(),
                "&7Server local time (CET on schedule board)",
                "&7Click days below to toggle"));
        inv.setItem(EDIT_MIN_PLUS, icon(Material.GOLD_INGOT, "&a&l+15 Min"));
        inv.setItem(EDIT_HOUR_PLUS, icon(Material.EMERALD_BLOCK, "&a&l+1 Hour"));

        for (int i = 0; i < DAY_ORDER.length; i++) {
            DayOfWeek day = DAY_ORDER[i];
            boolean on = draft.hasDay(day);
            inv.setItem(EDIT_DAY_MON + i, woolDay(day, on));
        }

        inv.setItem(EDIT_PRESET_ALL, icon(Material.EMERALD, "&aEvery day",
                "&7Enable all seven days"));
        inv.setItem(EDIT_PRESET_WEEK, icon(Material.BOOK, "&eWeekdays",
                "&7Mon – Fri"));
        inv.setItem(EDIT_PRESET_WEEKEND, icon(Material.BED, "&bWeekends",
                "&7Sat – Sun"));

        Material typeMat = Material.BEACON;
        String typeColor = "&e";
        if (draft.getType() == KothEvent.KothType.CITADEL) {
            typeMat = Material.GOLD_BLOCK;
            typeColor = "&6";
        } else if (draft.getType() == KothEvent.KothType.CLASH) {
            typeMat = Material.DIAMOND_SWORD;
            typeColor = "&d";
        } else if (draft.getHill() == gg.theapex.core.managers.KothHill.END) {
            typeMat = Material.ENDER_STONE;
            typeColor = "&b";
        } else if (draft.getHill() == gg.theapex.core.managers.KothHill.DINOSAUR) {
            typeMat = Material.MONSTER_EGG;
            typeColor = "&2";
        } else if (draft.getHill() == gg.theapex.core.managers.KothHill.MESA) {
            typeMat = Material.RED_SANDSTONE;
            typeColor = "&c";
        }
        inv.setItem(EDIT_EVENT_TYPE, icon(typeMat, typeColor + "&l" + draft.eventLabel(),
                "&7Click to cycle event type",
                "&8» &eSnow &8→ &bEnd &8→ &2Dinosaur &8→ &cMesa &8→ &dClash &8→ &6Citadel"));

        if (session.index >= 0) {
            inv.setItem(EDIT_DELETE, icon(Material.LAVA_BUCKET, "&c&lDelete",
                    "&7Remove this schedule slot"));
        }
        inv.setItem(EDIT_BACK, icon(Material.ARROW, "&7&lBack",
                "&7Discard changes"));
        inv.setItem(EDIT_SAVE, icon(Material.EMERALD_BLOCK, "&a&lSave",
                "&7Write to &fconfig.yml",
                draft.isValid() ? "&aReady" : "&cPick at least one day"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.2f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        String title = e.getView().getTitle();
        if (!LIST_TITLE.equals(title) && !EDIT_TITLE.equals(title)) return;
        e.setCancelled(true);
        if (e.getRawSlot() >= e.getView().getTopInventory().getSize()) return;

        Player player = (Player) e.getWhoClicked();
        if (!player.hasPermission("apex.koth.admin")) {
            player.closeInventory();
            return;
        }

        int slot = e.getRawSlot();
        if (LIST_TITLE.equals(title)) {
            handleListClick(player, slot);
        } else {
            handleEditClick(player, slot);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        sessions.remove(id);
        returnToSetup.remove(id);
    }

    private void handleListClick(Player player, int slot) {
        if (slot == LIST_BACK) {
            boolean toSetup = Boolean.TRUE.equals(returnToSetup.remove(player.getUniqueId()));
            player.closeInventory();
            if (toSetup && player.hasPermission("apex.koth.admin")) {
                plugin.getKothSetupGUI().open(player);
            }
            return;
        }
        if (slot == LIST_ADD) {
            openEditor(player, -1, KothScheduleDraft.defaults());
            return;
        }
        for (int i = 0; i < LIST_SLOTS.length; i++) {
            if (LIST_SLOTS[i] != slot) continue;
            List<KothSchedule> schedules = plugin.getKothManager().getSchedules();
            if (i >= schedules.size()) return;
            openEditor(player, i, KothScheduleDraft.fromSchedule(schedules.get(i)));
            return;
        }
    }

    private void handleEditClick(Player player, int slot) {
        EditSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.closeInventory();
            return;
        }
        KothScheduleDraft draft = session.draft;
        KothManager km = plugin.getKothManager();

        if (slot == EDIT_BACK) {
            sessions.remove(player.getUniqueId());
            openList(player);
            return;
        }
        if (slot == EDIT_SAVE) {
            if (!draft.isValid()) {
                player.sendMessage(ChatColor.RED + "Pick at least one day before saving.");
                player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                return;
            }
            if (km.saveScheduleDraft(session.index, draft)) {
                player.sendMessage(ChatColor.GREEN + "Schedule saved: "
                        + ChatColor.WHITE + draft.formatTime() + ChatColor.GREEN
                        + " — " + ChatColor.YELLOW + draft.eventLabel()
                        + ChatColor.GRAY + " (" + draft.daysLabel() + ")");
                sessions.remove(player.getUniqueId());
                openList(player);
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.5f, 1.4f);
            } else {
                player.sendMessage(ChatColor.RED + "Could not save schedule.");
                player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            }
            return;
        }
        if (slot == EDIT_DELETE && session.index >= 0) {
            if (km.removeSchedule(session.index)) {
                player.sendMessage(ChatColor.YELLOW + "Schedule removed.");
                sessions.remove(player.getUniqueId());
                openList(player);
                player.playSound(player.getLocation(), Sound.ORB_PICKUP, 0.5f, 0.8f);
            }
            return;
        }
        if (slot == EDIT_HOUR_MINUS) draft.adjustHour(-1);
        else if (slot == EDIT_HOUR_PLUS) draft.adjustHour(1);
        else if (slot == EDIT_MIN_MINUS) draft.adjustMinute(-15);
        else if (slot == EDIT_MIN_PLUS) draft.adjustMinute(15);
        else if (slot == EDIT_PRESET_ALL) draft.setEveryDay();
        else if (slot == EDIT_PRESET_WEEK) draft.setWeekdays();
        else if (slot == EDIT_PRESET_WEEKEND) draft.setWeekends();
        else if (slot == EDIT_EVENT_TYPE) draft.cycleEventType();
        else if (slot >= EDIT_DAY_MON && slot < EDIT_DAY_MON + DAY_ORDER.length) {
            draft.toggleDay(DAY_ORDER[slot - EDIT_DAY_MON]);
        } else {
            return;
        }

        renderEditor(player, session);
    }

    private ItemStack scheduleListIcon(KothSchedule schedule, int index) {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
        String time = schedule.getTime().format(fmt);
        String typeTag;
        if (schedule.getType() == KothEvent.KothType.CITADEL) typeTag = "&6[Citadel]";
        else if (schedule.getType() == KothEvent.KothType.CLASH) typeTag = "&d[Clash]";
        else typeTag = schedule.getHill().scheduleTag();
        KothScheduleDraft draft = KothScheduleDraft.fromSchedule(schedule);
        return icon(Material.WATCH, "&e&l" + time + " &8#" + (index + 1),
                "&7Event &8» " + typeTag,
                "&7Days &8» &f" + draft.daysLabel(),
                "",
                "&eClick &7to edit");
    }

    private ItemStack woolDay(DayOfWeek day, boolean enabled) {
        short data = enabled ? DyeColor.LIME.getWoolData() : DyeColor.GRAY.getWoolData();
        String state = enabled ? "&aON" : "&7OFF";
        return icon(new ItemStack(Material.WOOL, 1, data),
                (enabled ? "&a" : "&7") + "&l" + day.name().substring(0, 3),
                "&7Toggle &f" + day.name(),
                state);
    }

    private ItemStack icon(Material mat, String name, String... lore) {
        return icon(new ItemStack(mat, 1), name, lore);
    }

    private ItemStack icon(ItemStack stack, String name, String... lore) {
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        List<String> lines = new ArrayList<>();
        for (String line : lore) {
            lines.add(ChatColor.translateAlternateColorCodes('&', line));
        }
        meta.setLore(lines);
        stack.setItemMeta(meta);
        return stack;
    }

    private void fillGlass(Inventory inv, int size, int skipSlot) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);
        for (int i = 0; i < size; i++) {
            if (i == skipSlot) continue;
            if (inv.getItem(i) == null) inv.setItem(i, glass);
        }
    }

    private static final class EditSession {
        int index = -1;
        KothScheduleDraft draft;
    }
}
