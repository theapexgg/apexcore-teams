package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.hardpoint.HardpointEvent;
import gg.theapex.core.managers.HardpointManager;
import gg.theapex.core.utils.KothRegionUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Interactive Hardpoint editor ({@code /hardpoint editor}).
 *
 * Hub for live start/stop, WG zones, timings, schedule, and the payouts GUI.
 */
public class HardpointEditorGUI implements Listener {

    public static final String TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lHP &8» &6Editor");
    public static final String SCHED_TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lHP &8» &eTimes");

    private static final int SIZE = 54;
    private static final int SCHED_SIZE = 54;

    private static final int SLOT_STATUS = 4;
    private static final int SLOT_ADD_ZONE = 10;
    private static final int SLOT_LIST_ZONES = 12;
    private static final int SLOT_REMOVE_ZONE = 14;
    private static final int SLOT_EVENT_DURATION = 19;
    private static final int SLOT_ZONE_DURATION = 21;
    private static final int SLOT_WARNING = 23;
    private static final int SLOT_POINTS = 25;
    private static final int SLOT_MAX_POINTS = 28;
    private static final int SLOT_SCHEDULE = 31;
    private static final int SLOT_REWARDS = 33;
    private static final int SLOT_START = 38;
    private static final int SLOT_STOP = 40;
    private static final int SLOT_CLOSE = 49;

    private static final int[] CONTENT_SLOTS = {
            SLOT_STATUS, SLOT_ADD_ZONE, SLOT_LIST_ZONES, SLOT_REMOVE_ZONE,
            SLOT_EVENT_DURATION, SLOT_ZONE_DURATION, SLOT_WARNING, SLOT_POINTS,
            SLOT_MAX_POINTS, SLOT_SCHEDULE, SLOT_REWARDS, SLOT_START, SLOT_STOP, SLOT_CLOSE
    };

    private static final int[] SCHED_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final int SCHED_BACK = 45;
    private static final int SCHED_ADD = 49;

    private final ApexCore plugin;
    private final Map<UUID, Boolean> awaitingTime = new HashMap<UUID, Boolean>();

    public HardpointEditorGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        HardpointManager hm = plugin.getHardpointManager();
        Inventory inv = Bukkit.createInventory(null, SIZE, TITLE);
        fillBorder(inv);

        inv.setItem(SLOT_STATUS, buildStatusItem(hm));

        List<String> zones = hm.getZonePool();
        inv.setItem(SLOT_ADD_ZONE, icon(Material.BEACON, "&e&lAdd zone",
                "&7Uses the &fWorldGuard &7region at your feet",
                "&7(highest priority, not &f__global__&7).",
                "&7Pool: &f" + zones.size() + " &7zones",
                "",
                "&aClick &7— stand inside a Hardpoint poly."));
        inv.setItem(SLOT_LIST_ZONES, icon(Material.MAP, "&6&lZone list",
                "&7Prints the pool to chat.",
                "",
                "&eClick"));
        inv.setItem(SLOT_REMOVE_ZONE, icon(Material.TNT, "&c&lRemove zone",
                "&7Removes the WG region at your feet",
                "&7from &fhardpoint.zones&7.",
                "",
                "&cClick &7— stand in the zone to drop.",
                "&cShift-click &7— remove the last zone."));

        inv.setItem(SLOT_EVENT_DURATION, icon(Material.WATCH, "&e&lEvent length",
                "&7Current: &f" + formatSeconds(hm.getEventDuration()),
                "",
                "&aLeft &7+30s &8| &cRight &7-30s",
                "&aShift-L &7+60s &8| &cShift-R &7-60s"));
        inv.setItem(SLOT_ZONE_DURATION, icon(Material.COMPASS, "&6&lZone rotate",
                "&7Current: &f" + formatSeconds(hm.getZoneDuration()),
                "",
                "&aLeft &7+5s &8| &cRight &7-5s",
                "&aShift-L &7+15s &8| &cShift-R &7-15s"));
        inv.setItem(SLOT_WARNING, icon(Material.REDSTONE_TORCH_ON, "&c&lPre-start warning",
                "&7Current: &f" + formatSeconds(hm.getWarningSeconds()),
                "&70 = start at the scheduled minute.",
                "",
                "&aLeft &7+15s &8| &cRight &7-15s",
                "&aShift-L &7+60s &8| &cShift-R &7-60s"));
        inv.setItem(SLOT_POINTS, icon(Material.NETHER_STAR, "&e&lPoints / second",
                "&7Current: &f" + hm.getPointsPerSecond(),
                "",
                "&aLeft &7+1 &8| &cRight &7-1"));
        inv.setItem(SLOT_MAX_POINTS, icon(Material.GOLD_NUGGET, "&6&lCap per zone",
                "&7Current: &f" + hm.getMaxPointsPerZone(),
                "&7Max points a team can farm on one hill.",
                "",
                "&aLeft &7+5 &8| &cRight &7-5",
                "&aShift-L &7+10 &8| &cShift-R &7-10"));

        inv.setItem(SLOT_SCHEDULE, icon(Material.WATCH, "&e&lSchedule",
                "&7Daily start times (server clock).",
                "&7Slots: &f" + String.join("&7, &f", hm.getScheduledTimes()),
                "",
                "&eClick to edit"));
        inv.setItem(SLOT_REWARDS, icon(Material.GOLD_INGOT, "&6&lPayouts",
                "&6#1 &7" + hm.formatTierRewardSummary("first"),
                "&e#2 &7" + hm.formatTierRewardSummary("second"),
                "&f#3 &7" + hm.formatTierRewardSummary("third"),
                "&eMVP &7" + hm.formatTierRewardSummary("mvp"),
                "",
                "&6Click to edit"));

        boolean live = hm.isActive();
        inv.setItem(SLOT_START, icon(live ? Material.REDSTONE_BLOCK : Material.EMERALD_BLOCK,
                live ? "&c&lAlready live" : "&a&lStart Hardpoint",
                live ? "&7Stop it first if you need a restart." : "&7Force-start now (skips the warning).",
                "",
                live ? "&8—" : "&aClick"));
        inv.setItem(SLOT_STOP, icon(Material.BARRIER, "&c&lStop",
                live ? "&7Force-end the live event." : "&7Nothing is running.",
                "",
                live ? "&cClick" : "&8—"));
        inv.setItem(SLOT_CLOSE, icon(Material.ARROW, "&7&lClose"));

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.1f);
    }

    public void openSchedule(Player p) {
        HardpointManager hm = plugin.getHardpointManager();
        Inventory inv = Bukkit.createInventory(null, SCHED_SIZE, SCHED_TITLE);
        fillGlass(inv, SCHED_SIZE);

        List<String> times = hm.getScheduledTimes();
        for (int i = 0; i < SCHED_SLOTS.length && i < times.size(); i++) {
            String time = times.get(i);
            inv.setItem(SCHED_SLOTS[i], icon(Material.WATCH, "&e&l" + time,
                    "&7Daily auto-start",
                    "",
                    "&cClick to remove"));
        }

        inv.setItem(SCHED_BACK, icon(Material.ARROW, "&7&lBack", "&7Return to the editor"));
        inv.setItem(SCHED_ADD, icon(Material.EMERALD, "&a&lAdd time",
                "&7Type &fHH:mm &7in chat (24-hour).",
                "&7Example: &f20:30",
                "",
                "&aClick"));

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CLICK, 0.4f, 1.2f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        String title = e.getView().getTitle();
        if (!TITLE.equals(title) && !SCHED_TITLE.equals(title)) return;
        e.setCancelled(true);
        if (e.getRawSlot() >= e.getView().getTopInventory().getSize()) return;

        Player p = (Player) e.getWhoClicked();
        if (!p.hasPermission("apex.admin")) {
            p.closeInventory();
            return;
        }

        if (TITLE.equals(title)) {
            handleHubClick(p, e.getRawSlot(), e.getClick());
        } else {
            handleScheduleClick(p, e.getRawSlot());
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player player = e.getPlayer();
        if (!Boolean.TRUE.equals(awaitingTime.get(player.getUniqueId()))) return;

        e.setCancelled(true);
        String msg = e.getMessage() != null ? e.getMessage().trim() : "";
        awaitingTime.remove(player.getUniqueId());

        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (msg.equalsIgnoreCase("cancel")) {
                    player.sendMessage(ChatColor.RED + "Cancelled.");
                    openSchedule(player);
                    return;
                }
                HardpointManager hm = plugin.getHardpointManager();
                if (hm.addScheduleTime(msg)) {
                    player.sendMessage(ChatColor.GREEN + "Added Hardpoint time " + HardpointManager.normalizeTime(msg) + ".");
                    player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.4f, 1.4f);
                } else {
                    player.sendMessage(ChatColor.RED + "Could not add that time. Use HH:mm (e.g. 20:30), and avoid duplicates.");
                    player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                }
                openSchedule(player);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        awaitingTime.remove(e.getPlayer().getUniqueId());
    }

    private void handleHubClick(Player p, int slot, ClickType click) {
        HardpointManager hm = plugin.getHardpointManager();

        if (slot == SLOT_STATUS || slot == SLOT_CLOSE) {
            if (slot == SLOT_CLOSE) {
                p.closeInventory();
            } else {
                open(p);
            }
            return;
        }

        if (slot == SLOT_ADD_ZONE) {
            String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
            p.closeInventory();
            if (id == null) {
                p.sendMessage(ChatColor.RED + "No WorldGuard region at your feet.");
                listFeet(p);
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                return;
            }
            if (hm.addZone(id)) {
                p.sendMessage(ChatColor.GREEN + "Added Hardpoint zone " + id + " (" + hm.getZoneDisplayName(id) + ").");
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.4f, 1.4f);
            } else {
                p.sendMessage(ChatColor.RED + id + " is already in the Hardpoint pool.");
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            }
            return;
        }

        if (slot == SLOT_LIST_ZONES) {
            listZones(p, hm);
            return;
        }

        if (slot == SLOT_REMOVE_ZONE) {
            p.closeInventory();
            if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
                List<String> pool = hm.getZonePool();
                if (pool.isEmpty()) {
                    p.sendMessage(ChatColor.RED + "Zone pool is empty.");
                    p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                    return;
                }
                String last = pool.get(pool.size() - 1);
                hm.removeZone(last);
                p.sendMessage(ChatColor.YELLOW + "Removed last Hardpoint zone " + last + ".");
                p.playSound(p.getLocation(), Sound.ITEM_BREAK, 0.5f, 1.1f);
                return;
            }
            String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
            if (id == null || !hm.removeZone(id)) {
                p.sendMessage(ChatColor.RED + "Stand in a Hardpoint zone to remove it, or shift-click to drop the last one.");
                listFeet(p);
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                return;
            }
            p.sendMessage(ChatColor.YELLOW + "Removed Hardpoint zone " + id + ".");
            p.playSound(p.getLocation(), Sound.ITEM_BREAK, 0.5f, 1.1f);
            return;
        }

        if (slot == SLOT_EVENT_DURATION) {
            int delta = adjustAmount(click, 30, 60);
            if (delta == 0) return;
            hm.setEventDuration(hm.getEventDuration() + delta);
            p.sendMessage(ChatColor.GRAY + "Event length: " + ChatColor.YELLOW + formatSeconds(hm.getEventDuration()));
            clickSound(p);
            open(p);
            return;
        }
        if (slot == SLOT_ZONE_DURATION) {
            int delta = adjustAmount(click, 5, 15);
            if (delta == 0) return;
            hm.setZoneDuration(hm.getZoneDuration() + delta);
            p.sendMessage(ChatColor.GRAY + "Zone rotate: " + ChatColor.YELLOW + formatSeconds(hm.getZoneDuration()));
            clickSound(p);
            open(p);
            return;
        }
        if (slot == SLOT_WARNING) {
            int delta = adjustAmount(click, 15, 60);
            if (delta == 0) return;
            hm.setWarningSeconds(hm.getWarningSeconds() + delta);
            p.sendMessage(ChatColor.GRAY + "Warning: " + ChatColor.YELLOW + formatSeconds(hm.getWarningSeconds()));
            clickSound(p);
            open(p);
            return;
        }
        if (slot == SLOT_POINTS) {
            int delta = adjustAmount(click, 1, 1);
            if (delta == 0) return;
            hm.setPointsPerSecond(hm.getPointsPerSecond() + delta);
            p.sendMessage(ChatColor.GRAY + "Points / second: " + ChatColor.YELLOW + hm.getPointsPerSecond());
            clickSound(p);
            open(p);
            return;
        }
        if (slot == SLOT_MAX_POINTS) {
            int delta = adjustAmount(click, 5, 10);
            if (delta == 0) return;
            hm.setMaxPointsPerZone(hm.getMaxPointsPerZone() + delta);
            p.sendMessage(ChatColor.GRAY + "Cap per zone: " + ChatColor.YELLOW + hm.getMaxPointsPerZone());
            clickSound(p);
            open(p);
            return;
        }

        if (slot == SLOT_SCHEDULE) {
            openSchedule(p);
            return;
        }
        if (slot == SLOT_REWARDS) {
            plugin.getHardpointRewardsGUI().open(p, true);
            return;
        }

        if (slot == SLOT_START) {
            p.closeInventory();
            hm.startEvent(p);
            return;
        }
        if (slot == SLOT_STOP) {
            p.closeInventory();
            hm.stopEvent(p, "Stopped by " + p.getName() + " (editor)");
        }
    }

    private void handleScheduleClick(Player p, int slot) {
        HardpointManager hm = plugin.getHardpointManager();
        if (slot == SCHED_BACK) {
            open(p);
            return;
        }
        if (slot == SCHED_ADD) {
            awaitingTime.put(p.getUniqueId(), Boolean.TRUE);
            p.closeInventory();
            p.sendMessage(ChatColor.YELLOW + "Type a time in chat as HH:mm (e.g. 20:30). Type cancel to abort.");
            return;
        }

        List<String> times = hm.getScheduledTimes();
        for (int i = 0; i < SCHED_SLOTS.length && i < times.size(); i++) {
            if (SCHED_SLOTS[i] == slot) {
                String time = times.get(i);
                hm.removeScheduleTime(time);
                p.sendMessage(ChatColor.YELLOW + "Removed Hardpoint time " + time + ".");
                clickSound(p);
                openSchedule(p);
                return;
            }
        }
    }

    private ItemStack buildStatusItem(HardpointManager hm) {
        if (!hm.isActive()) {
            return icon(Material.REDSTONE_BLOCK, "&7&lStatus: &c&lIDLE",
                    "&7No Hardpoint is running.",
                    "&7Times: &f" + hm.getScheduledTimes().size() + " &7daily slots",
                    "&7Zones: &f" + hm.getZonePool().size(),
                    "",
                    "&7Click to refresh.");
        }
        HardpointEvent ev = hm.getActiveEvent();
        List<String> lore = new ArrayList<String>();
        lore.add("&aEvent is live.");
        if (ev != null) {
            String[] lines = ev.getScoreboardLines();
            if (lines != null) {
                for (String line : lines) {
                    lore.add(line);
                }
            }
        }
        lore.add("");
        lore.add("&7Click to refresh.");
        return icon(Material.EMERALD_BLOCK, "&a&lStatus: &a&lLIVE", lore.toArray(new String[0]));
    }

    private void listZones(Player p, HardpointManager hm) {
        List<String> zones = hm.getZonePool();
        p.sendMessage(ChatColor.GOLD + "Hardpoint zones (" + zones.size() + "):");
        if (zones.isEmpty()) {
            p.sendMessage(ChatColor.DARK_GRAY + "  Stand in a WG poly and use Add zone.");
        } else {
            for (String zone : zones) {
                p.sendMessage(ChatColor.GRAY + "  • " + ChatColor.YELLOW + zone
                        + ChatColor.DARK_GRAY + " — " + ChatColor.WHITE + hm.getZoneDisplayName(zone));
            }
        }
        listFeet(p);
        p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.2f);
    }

    private void listFeet(Player p) {
        List<String> atFeet = KothRegionUtil.listRegionIdsAt(p.getLocation());
        p.sendMessage(ChatColor.GOLD + "WorldGuard at your feet:");
        if (atFeet.isEmpty()) {
            p.sendMessage(ChatColor.DARK_GRAY + "  none");
        } else {
            for (String id : atFeet) {
                p.sendMessage(ChatColor.GRAY + "  • " + ChatColor.WHITE + id);
            }
        }
    }

    private static String formatSeconds(int total) {
        int t = Math.max(0, total);
        int m = t / 60;
        int s = t % 60;
        if (m <= 0) return s + "s";
        return s == 0 ? m + "m" : m + "m " + s + "s";
    }

    private static int adjustAmount(ClickType click, int primary, int secondary) {
        if (click == ClickType.LEFT) return primary;
        if (click == ClickType.RIGHT) return -primary;
        if (click == ClickType.SHIFT_LEFT) return secondary;
        if (click == ClickType.SHIFT_RIGHT) return -secondary;
        return 0;
    }

    private static void clickSound(Player p) {
        p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.3f);
    }

    private ItemStack icon(Material mat, String name, String... loreLines) {
        ItemStack it = new ItemStack(mat, 1);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        List<String> lore = new ArrayList<String>();
        for (String line : loreLines) {
            lore.add(ChatColor.translateAlternateColorCodes('&', line));
        }
        meta.setLore(lore);
        it.setItemMeta(meta);
        return it;
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = blankGlass();
        outer:
        for (int i = 0; i < SIZE; i++) {
            for (int slot : CONTENT_SLOTS) {
                if (i == slot) continue outer;
            }
            if (i < 9 || i >= SIZE - 9 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, glass);
        }
    }

    private void fillGlass(Inventory inv, int size) {
        ItemStack glass = blankGlass();
        for (int i = 0; i < size; i++) {
            if (inv.getItem(i) == null) inv.setItem(i, glass);
        }
    }

    private ItemStack blankGlass() {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta m = glass.getItemMeta();
        m.setDisplayName(" ");
        glass.setItemMeta(m);
        return glass;
    }
}
