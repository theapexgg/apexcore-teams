package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.managers.KothHill;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.managers.KothRewards;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * KoTH / Citadel hub menu.
 *
 * Layout (54 slot, QuestGUI-style):
 *   slot 4  — header (overview + how-it-works)
 *   slot 20 — Standard KoTH tile
 *   slot 22 — Citadel tile
 *   slot 24 — Schedule tile
 *   slot 40 — Live leaderboard (only while an event is running)
 *   slot 49 — Hint footer
 */
public class KothGUI implements Listener {

    public static final String TITLE = ChatUtil.color("&8&l\u2756 &6&lKing of the Hill &8&l\u2756");

    private static final int SLOT_HEADER     = 4;
    private static final int SLOT_KOTH       = 20;
    private static final int SLOT_CITADEL    = 22;
    private static final int SLOT_SCHEDULE   = 24;
    private static final int SLOT_LIVE_BOARD = 40;
    private static final int SLOT_FOOTER     = 49;

    private static final String DIVIDER = "&8\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC\u25AC";

    private final ApexCore plugin;

    public KothGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);
        fillBorder(inv);
        refresh(inv);
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.2f);
        startUpdater(p, inv);
    }

    private void startUpdater(Player p, Inventory inv) {
        new BukkitRunnable() {
            @Override public void run() {
                if (!p.isOnline()
                        || p.getOpenInventory() == null
                        || !TITLE.equals(p.getOpenInventory().getTitle())) {
                    cancel();
                    return;
                }
                refresh(inv);
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    // ───────────────────────────────────────────────────────────────────────
    // Frame
    // ───────────────────────────────────────────────────────────────────────

    private void fillBorder(Inventory inv) {
        ItemStack gold = pane((short) 1);  // orange (top + bottom)
        ItemStack dark = pane((short) 15); // black (sides)
        for (int i = 0; i < 9; i++)       inv.setItem(i, gold);
        for (int i = 45; i < 54; i++)     inv.setItem(i, gold);
        for (int i = 9; i < 45; i += 9)   inv.setItem(i, dark);
        for (int i = 17; i < 54; i += 9)  inv.setItem(i, dark);
    }

    private ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    private void refresh(Inventory inv) {
        inv.setItem(SLOT_HEADER,   buildHeader());
        inv.setItem(SLOT_KOTH,     buildKothTile());
        inv.setItem(SLOT_CITADEL,  buildCitadelTile());
        inv.setItem(SLOT_SCHEDULE, buildScheduleTile());

        KothManager km = plugin.getKothManager();
        if (km.isRunning() && km.getActiveKoth() != null) {
            inv.setItem(SLOT_LIVE_BOARD, buildLiveBoardTile(km.getActiveKoth()));
        } else {
            inv.setItem(SLOT_LIVE_BOARD, pane((short) 15));
        }

        inv.setItem(SLOT_FOOTER, buildFooter());
    }

    // ───────────────────────────────────────────────────────────────────────
    // Header
    // ───────────────────────────────────────────────────────────────────────

    private ItemStack buildHeader() {
        KothManager km = plugin.getKothManager();
        boolean running = km.isRunning() && km.getActiveKoth() != null;

        List<String> lore = new ArrayList<>();
        lore.add(DIVIDER);
        lore.add("&7Two competitive zones live in the &cWarzone&7.");
        lore.add("&7Capture, defend, and stack rewards for your team.");
        lore.add("");
        lore.add("&6&lModes");
        lore.add("&8\u2503 &eSnow KoTH     &8\u2014 &712:00 &7+ &f18:00 &7CET slots.");
        lore.add("&8\u2503 &bEnd KoTH      &8\u2014 &715:00 &7+ &f20:00 &7CET slots.");
        lore.add("&8\u2503 &2Dinosaur KoTH &8\u2014 &7special event with GUI teleport.");
        lore.add("&8\u2503 &6Citadel      &8\u2014 &7Sat/Sun &f21:00 &7CET weekend hold.");
        lore.add("");
        lore.add("&6&lTips");
        lore.add("&8\u2503 &7Standings stay live in the action bar.");
        lore.add("&8\u2503 &7Rewards split to top &63 &7teams / solo cappers.");
        lore.add("&8\u2503 &7All times in &fCET&7.");
        lore.add("");
        if (running) {
            KothEvent ev = km.getActiveKoth();
            String label;
            if (ev.getType() == KothEvent.KothType.CITADEL) label = "&6&lCITADEL";
            else if (ev.getType() == KothEvent.KothType.CONQUEST) label = "&d&lCONQUEST";
            else label = "&e&lKOTH";
            lore.add("&7Now live &8\u00BB " + label + " &8\u2014 &f" + ev.getDisplayName());
        } else {
            lore.add("&7Now live &8\u00BB &c&lNOTHING");
            lore.add("&8\u2503 &7Next: &f" + nextLabel(null));
        }
        lore.add(DIVIDER);

        return new ItemBuilder(Material.NETHER_STAR).addGlow()
                .setName("&6&l\u2756 &e&lApex KoTH &6&l\u2756")
                .setLore(loreLines(lore))
                .build();
    }

    // ───────────────────────────────────────────────────────────────────────
    // KoTH tile
    // ───────────────────────────────────────────────────────────────────────

    private ItemStack buildKothTile() {
        KothManager km = plugin.getKothManager();
        boolean active = km.isRunning()
                && km.getActiveKoth() != null
                && km.getActiveKoth().getType() == KothEvent.KothType.STANDARD;

        KothEvent ev = active ? km.getActiveKoth() : null;

        List<String> lore = new ArrayList<>();
        lore.add("&8Standard mode");
        lore.add(DIVIDER);

        if (active && ev != null) {
            int totalHeld = ev.getCurrentCapperTotalSeconds();
            int streak = ev.getCapStreakSeconds();
            lore.add(" &fKoTH       &8\u00BB &e" + ev.getDisplayName());
            lore.add(" &fStatus      &8\u00BB " + statusLabel(ev.getKothStatus()));
            lore.add(" &fCapping     &8\u00BB &6" + safe(ev.getCapperName(), "None"));
            lore.add(" &fStreak      &8\u00BB &e" + formatTime(streak)
                    + " &8/ &f" + formatTime(ev.getMaxTime()));
            lore.add(" &fTo capture  &8\u00BB &e" + formatTime(ev.getTimer()));
            lore.add(" &fTotal hold  &8\u00BB &e" + formatTime(totalHeld)
                    + " &8(&7#2/#3 rewards&8)");
        } else {
            lore.add(" &fSnow       &8\u00BB &e" + km.getDisplayNameForHill(KothHill.SNOW));
            lore.add(" &fEnd        &8\u00BB &b" + km.getDisplayNameForHill(KothHill.END));
            lore.add(" &fDinosaur   &8\u00BB &2" + km.getDisplayNameForHill(KothHill.DINOSAUR));
            lore.add(" &fStatus      &8\u00BB &c&lINACTIVE");
            lore.add(" &fNext Snow   &8\u00BB &f" + nextLabel(KothEvent.KothType.STANDARD, KothHill.SNOW));
            lore.add(" &fNext End    &8\u00BB &f" + nextLabel(KothEvent.KothType.STANDARD, KothHill.END));
            lore.add(" &fNext Dino   &8\u00BB &f" + nextLabel(KothEvent.KothType.STANDARD, KothHill.DINOSAUR));
        }
        lore.add("");
        lore.add("&6&lRewards &8(&7#1 capture · #2/#3 total hold&8)");
        lore.add(" &8Snow #1 &7" + km.getSnowRewards().getFirst().formatShort());
        lore.add(" &8End #1  &7" + km.getEndRewards().getFirst().formatShort());
        lore.add(" &8Dino #1 &7" + km.getDinosaurRewards().getFirst().formatShort());
        lore.add("");
        boolean dinosaurActive = active && ev != null && ev.getHill() == KothHill.DINOSAUR;
        lore.add(active
                ? (dinosaurActive
                    ? "&eClick &7to teleport nearby (&75s warmup, stand still&7)."
                    : "&eClick &7for directions (&8no teleport&7).")
                : "&8Opens hints when KoTH is live.");
        lore.add(DIVIDER);

        ItemStack item = new ItemStack(active ? Material.BEACON : Material.REDSTONE_BLOCK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&e&lKing of the Hill"));
        meta.setLore(loreLines(lore));
        item.setItemMeta(meta);
        return item;
    }

    // ───────────────────────────────────────────────────────────────────────
    // Citadel tile
    // ───────────────────────────────────────────────────────────────────────

    private ItemStack buildCitadelTile() {
        KothManager km = plugin.getKothManager();
        boolean active = km.isRunning()
                && km.getActiveKoth() != null
                && km.getActiveKoth().getType() == KothEvent.KothType.CITADEL;

        List<String> lore = new ArrayList<>();
        lore.add("&8Weekend hold mode");
        lore.add(DIVIDER);

        if (active) {
            KothEvent ev = km.getActiveKoth();
            lore.add(" &fEvent        &8\u00BB &6" + ev.getDisplayName());
            lore.add(" &fStatus       &8\u00BB " + statusLabel(ev.getKothStatus()));
            lore.add(" &fHolding      &8\u00BB &6" + safe(ev.getCitadelControllerName(), "None"));
            lore.add(" &fTo win       &8\u00BB &e" + formatMmSs(ev.getCitadelTimeRemaining()));
            lore.add(" &fMilestones   &8\u00BB &e3:00 &7+ &e7:00 &7then &e12:00");
            int top = 0;
            for (Integer v : ev.getCitadelProgress().values()) {
                if (v != null && v > top) top = v;
            }
            lore.add(" &fTop hold     &8\u00BB &e" + formatMmSs(top));
        } else {
            lore.add(" &fWin at       &8\u00BB &e" + formatMmSs(km.getCitadelWinSeconds()));
            lore.add(" &fMilestones   &8\u00BB &e3:00 &7+ &e7:00");
            lore.add(" &fZone         &8\u00BB &6" + km.getCitadelDisplayName());
            lore.add(" &fStatus       &8\u00BB &c&lINACTIVE");
            lore.add(" &fNext start   &8\u00BB &f" + nextLabel(KothEvent.KothType.CITADEL));
        }
        lore.add("");
        lore.add("&6&lRewards");
        appendRewardLore(lore, km.getCitadelRewards(), "&6");
        lore.add("");
        lore.add(active
                ? "&eClick &7to teleport nearby (&75s warmup, stand still&7)."
                : "&8Teleport starts when Citadel is live.");
        lore.add(DIVIDER);

        ItemStack item = new ItemStack(active ? Material.GOLD_BLOCK : Material.COAL_BLOCK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lCitadel"));
        meta.setLore(loreLines(lore));
        item.setItemMeta(meta);
        return item;
    }

    // ───────────────────────────────────────────────────────────────────────
    // Schedule tile
    // ───────────────────────────────────────────────────────────────────────

    private ItemStack buildScheduleTile() {
        List<String> lore = new ArrayList<>();
        lore.add("&8All times in &fCET");
        lore.add(DIVIDER);

        List<KothManager.KothSchedule> schedules = plugin.getKothManager().getSchedules();
        if (schedules.isEmpty()) {
            lore.add(" &7No schedules configured yet.");
        } else {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
            schedules.stream()
                    .sorted((a, b) -> a.getTime().compareTo(b.getTime()))
                    .forEach(s -> {
                        String tag;
                        if (s.getType() == KothEvent.KothType.CITADEL) tag = "&6[Citadel]";
                        else if (s.getType() == KothEvent.KothType.CONQUEST) tag = "&d[Conquest]";
                        else tag = s.getHill().scheduleTag();
                        lore.add(" &f" + s.getTime().format(fmt) + " &8\u00BB " + tag + " &7" + dayLabel(s));
                    });
        }

        lore.add(DIVIDER);

        return new ItemBuilder(Material.WATCH)
                .setName("&e&lEvent Schedule")
                .setLore(loreLines(lore))
                .build();
    }

    // ───────────────────────────────────────────────────────────────────────
    // Live leaderboard (only when running)
    // ───────────────────────────────────────────────────────────────────────

    private ItemStack buildLiveBoardTile(KothEvent ev) {
        List<String> lore = new ArrayList<>();
        lore.add("&8Top 5 &8\u2014 updates live");
        lore.add(DIVIDER);

        Map<String, Integer> scores;
        Map<String, String>  names;
        boolean asMmSs;
        String suffix;
        if (ev.getType() == KothEvent.KothType.CONQUEST) {
            scores = ev.getConquestPoints();
            names  = ev.getConquestFactionNames();
            asMmSs = false;
            suffix = " pts";
        } else if (ev.getType() == KothEvent.KothType.CITADEL) {
            scores = ev.getCitadelProgress();
            names  = ev.getCitadelFactionNames();
            asMmSs = true;
            suffix = null;
        } else {
            scores = ev.getKothTimeHeld();
            names  = ev.getKothClanNames();
            asMmSs = true;
            suffix = null;
        }

        if (scores.isEmpty()) {
            lore.add(" &7No standings yet.");
        } else {
            int[] rank = {1};
            scores.entrySet().stream()
                    .sorted((a, b) -> b.getValue() - a.getValue())
                    .limit(5)
                    .forEach(e -> {
                        String nm  = names.getOrDefault(e.getKey(), "?");
                        String val;
                        if (suffix != null) val = e.getValue() + suffix;
                        else if (asMmSs) val = formatMmSs(e.getValue());
                        else val = formatTime(e.getValue());
                        lore.add(" &8#" + (rank[0]++) + " &f" + nm + " &8\u2014 &e" + val);
                    });
        }

        lore.add(DIVIDER);

        Material icon;
        if (ev.getType() == KothEvent.KothType.CITADEL) icon = Material.GOLD_INGOT;
        else if (ev.getType() == KothEvent.KothType.CONQUEST) icon = Material.DIAMOND;
        else icon = Material.GOLD_INGOT;
        return new ItemBuilder(icon)
                .setName("&6&lLive Standings")
                .setLore(loreLines(lore))
                .build();
    }

    // ───────────────────────────────────────────────────────────────────────
    // Footer
    // ───────────────────────────────────────────────────────────────────────

    private ItemStack buildFooter() {
        return new ItemBuilder(Material.BOOK)
                .setName("&6&lHow it works")
                .setLore(
                        DIVIDER,
                        "&e1. &7Watch the &fSchedule &7tile for next event.",
                        "&e2. &7Snow/End KoTH: on foot. Dinosaur/Citadel: click to teleport.",
                        "&e3. &7KoTH wins at consecutive hold. Citadel wins at &e12:00 &7hold.",
                        "",
                        "&7Top &63 &7teams split keys, cash and points.",
                        DIVIDER
                ).build();
    }

    // ───────────────────────────────────────────────────────────────────────
    // Click
    // ───────────────────────────────────────────────────────────────────────

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!TITLE.equals(e.getView().getTitle())) return;

        e.setCancelled(true);

        Player p = (Player) e.getWhoClicked();
        int slot = e.getRawSlot();

        if (slot == SLOT_KOTH) {
            if (!plugin.getKothManager().isRunning()
                    || plugin.getKothManager().getActiveKoth() == null
                    || plugin.getKothManager().getActiveKoth().getType() != KothEvent.KothType.STANDARD) {
                p.sendMessage(ChatUtil.color("&6&lKOTH &8\u00BB &7Not active right now. Check the &fSchedule &7tile."));
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                return;
            }
            p.closeInventory();
            KothEvent ev = plugin.getKothManager().getActiveKoth();
            if (ev != null && ev.getHill() == KothHill.DINOSAUR) {
                plugin.getKothManager().teleportToDinosaur(p);
            } else {
                p.sendMessage(ChatUtil.color("&6&lKOTH &8\u00BB &7Hill is live in the &cWarzone&7. Fight your way there!"));
            }
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.2f);
            return;
        }

        if (slot == SLOT_CITADEL) {
            if (!plugin.getKothManager().isRunning()
                    || plugin.getKothManager().getActiveKoth() == null
                    || plugin.getKothManager().getActiveKoth().getType() != KothEvent.KothType.CITADEL) {
                p.sendMessage(ChatUtil.color("&6&lCITADEL &8\u00BB &7Not active right now. Check the &fSchedule &7tile."));
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                return;
            }
            p.closeInventory();
            plugin.getKothManager().teleportToCitadel(p);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.2f);
        }
    }

    // ───────────────────────────────────────────────────────────────────────
    // Helpers
    // ───────────────────────────────────────────────────────────────────────

    private String statusLabel(KothEvent.KothStatus status) {
        switch (status) {
            case ACTIVE:    return "&a&lACTIVE";
            case CONTESTED: return "&c&lCONTESTED";
            case GRACE:     return "&e&lGRACE";
            default:        return "&7&lIDLE";
        }
    }

    private String nextLabel(KothEvent.KothType type) {
        return nextLabel(type, null);
    }

    private String nextLabel(KothEvent.KothType type, KothHill hill) {
        if (type == null) {
            return plugin.getKothManager().getNextEventFormatted(KothEvent.KothType.STANDARD, KothHill.SNOW);
        }
        return plugin.getKothManager().getNextEventFormatted(type, hill);
    }

    private String dayLabel(KothManager.KothSchedule s) {
        int wd = s.getWeekdayOccurrences(), we = s.getWeekendOccurrences();
        if (wd == 5 && we == 2) return "Every day";
        if (wd == 5) return "Weekdays";
        if (we == 2 && wd == 0) return "Weekends";
        return s.getDays().stream()
                .map(d -> d.toString().substring(0, 3))
                .reduce((a, b) -> a + ", " + b).orElse("");
    }

    private void appendRewardLore(List<String> lore, KothRewards.Set rewards, String rankColor) {
        lore.add(" &8\u2503 " + rankColor + "#1 &7" + rewards.getFirst().formatShort());
        lore.add(" &8\u2503 " + rankColor + "#2 &7" + rewards.getSecond().formatShort());
        lore.add(" &8\u2503 " + rankColor + "#3 &7" + rewards.getThird().formatShort());
    }

    private String formatTime(int seconds) {
        if (seconds >= 3600) return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
        if (seconds >= 60)   return (seconds / 60) + "m " + (seconds % 60) + "s";
        return seconds + "s";
    }

    private String formatMmSs(int seconds) {
        int sec = Math.max(0, seconds);
        return (sec / 60) + ":" + String.format("%02d", sec % 60);
    }

    private String safe(String s, String fallback) {
        return (s == null || s.trim().isEmpty()) ? fallback : s;
    }

    private List<String> loreLines(List<String> raw) {
        List<String> out = new ArrayList<>(raw.size());
        for (String line : raw) out.add(ChatUtil.color(line));
        return out;
    }
}
