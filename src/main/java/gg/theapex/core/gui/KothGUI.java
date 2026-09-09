package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.managers.KothHill;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.managers.KothRewards;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTitles;
import gg.theapex.core.utils.GuiTypography;
import gg.theapex.core.utils.ItemBuilder;
import gg.theapex.core.utils.KothRegionUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Player KoTH hub.
 *
 * Layout (54):
 *   4        header (LIVE tag when an event is running)
 *   20–23    Colosseum / End / Dino / Mesa
 *   31       Citadel
 *   38       schedule
 *   40       live standings
 *   42       how it works
 */
public class KothGUI implements Listener {

    public static final String TITLE = GuiTitles.action("KOTH");

    private static final int SLOT_HEADER     = 4;
    private static final int SLOT_COLOSSEUM  = 20;
    private static final int SLOT_END        = 21;
    private static final int SLOT_DINOSAUR   = 22;
    private static final int SLOT_MESA       = 23;
    private static final int SLOT_CITADEL    = 31;
    private static final int SLOT_SCHEDULE   = 38;
    private static final int SLOT_LIVE_BOARD = 40;
    private static final int SLOT_FOOTER     = 42;

    private static final String TAG_ACTIVE = "&8[&a&lACTIVE&8] ";

    private final ApexCore plugin;

    public KothGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);
        fillFrame(inv);
        refresh(inv);
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.2f);
        startUpdater(p, inv);
    }

    private void startUpdater(final Player p, final Inventory inv) {
        new BukkitRunnable() {
            @Override
            public void run() {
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

    private void fillFrame(Inventory inv) {
        ItemStack inner = pane((short) 8);
        ItemStack edge = pane((short) 15);
        for (int i = 0; i < 54; i++) inv.setItem(i, inner);
        int[] edges = {
                0, 1, 2, 3, 5, 6, 7, 8,
                9, 17,
                18, 26,
                27, 35,
                36, 44,
                45, 46, 47, 48, 49, 50, 51, 52, 53
        };
        for (int s : edges) inv.setItem(s, edge);
    }

    private ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    private void refresh(Inventory inv) {
        KothManager km = plugin.getKothManager();
        boolean live = km.isRunning() && km.getActiveKoth() != null;
        short top = live ? (short) 5 : (short) 1;
        for (int i = 0; i < 9; i++) {
            if (i == SLOT_HEADER) continue;
            inv.setItem(i, pane(top));
        }

        inv.setItem(SLOT_HEADER, buildHeader());
        inv.setItem(SLOT_COLOSSEUM, buildHillTile(KothHill.SNOW));
        inv.setItem(SLOT_END, buildHillTile(KothHill.END));
        inv.setItem(SLOT_DINOSAUR, buildHillTile(KothHill.DINOSAUR));
        inv.setItem(SLOT_MESA, buildHillTile(KothHill.MESA));
        inv.setItem(SLOT_CITADEL, buildCitadelTile());
        inv.setItem(SLOT_SCHEDULE, buildScheduleTile());
        inv.setItem(SLOT_LIVE_BOARD, live ? buildLiveBoardTile(km.getActiveKoth()) : buildIdleBoardTile());
        inv.setItem(SLOT_FOOTER, buildFooter());
    }

    // ── Header ──────────────────────────────────────────────────────────────

    private ItemStack buildHeader() {
        KothManager km = plugin.getKothManager();
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);

        if (km.isRunning() && km.getActiveKoth() != null) {
            KothEvent ev = km.getActiveKoth();
            lore.add(GuiTypography.row("Now", "&a" + stripColor(ev.getDisplayName())));
            lore.add(GuiTypography.row("Cap", statusValue(ev.getKothStatus())));
            lore.add("");
            lore.add(GuiTypography.note("Glowing tile below is the live event."));
        } else {
            lore.add(GuiTypography.row("Now", "&cNothing live"));
            lore.add(GuiTypography.row("Next", overallNextLabel()));
            lore.add(GuiTypography.bullet("Times in CET"));
        }

        lore.add(GuiTypography.DIV);

        String name = (km.isRunning() && km.getActiveKoth() != null)
                ? TAG_ACTIVE + "&6&l" + stripColor(km.getActiveKoth().getDisplayName())
                : "&6&lKoTH";

        ItemBuilder builder = new ItemBuilder(Material.NETHER_STAR)
                .setName(name)
                .setLore(loreLines(lore));
        if (km.isRunning()) builder.addGlow();
        return builder.build();
    }

    // ── Standard hill tiles ─────────────────────────────────────────────────

    private ItemStack buildHillTile(KothHill hill) {
        KothManager km = plugin.getKothManager();
        boolean live = isHillLive(hill);
        KothEvent ev = live ? km.getActiveKoth() : null;
        boolean canTeleport = hill == KothHill.DINOSAUR || hill == KothHill.MESA;

        List<String> lore = new ArrayList<String>();
        lore.add(hillTagline(hill));
        lore.add(GuiTypography.DIV);

        if (live && ev != null) {
            appendLiveCap(lore, ev, false);
            appendCoordinates(lore, km.getRegionForHill(hill));
        } else {
            lore.add(GuiTypography.row("Status", "&7Inactive"));
            lore.add(GuiTypography.row("Next", nextLabel(KothEvent.KothType.STANDARD, hill)));
        }

        lore.add("");
        lore.add(GuiTypography.row("Reward", "&f#1 " + rewardsFor(hill).getFirst().formatShort()));
        lore.add("");
        lore.add(joinHint(live, canTeleport));
        lore.add(GuiTypography.DIV);

        ItemBuilder builder = new ItemBuilder(hillIcon(hill))
                .setName(tileName(live, hillDisplayColor(hill), stripColor(km.getDisplayNameForHill(hill))))
                .setLore(loreLines(lore));
        if (live) builder.addGlow();
        return builder.build();
    }

    private ItemStack buildCitadelTile() {
        KothManager km = plugin.getKothManager();
        boolean live = isTypeLive(KothEvent.KothType.CITADEL);

        List<String> lore = new ArrayList<String>();
        lore.add("&8Weekend hold");
        lore.add(GuiTypography.DIV);

        if (live) {
            KothEvent ev = km.getActiveKoth();
            appendLiveCap(lore, ev, true);
            appendCoordinates(lore, km.getCitadelRegion());
        } else {
            lore.add(GuiTypography.row("Status", "&7Inactive"));
            lore.add(GuiTypography.row("Next", nextLabel(KothEvent.KothType.CITADEL, null)));
            lore.add(GuiTypography.row("Win at", "&e" + formatMmSs(km.getCitadelWinSeconds())));
        }

        lore.add("");
        lore.add(GuiTypography.row("Reward", "&f#1 " + km.getCitadelRewards().getFirst().formatShort()));
        lore.add(GuiTypography.bullet(citadelFloorHint(km)));
        lore.add("");
        lore.add(joinHint(live, true));
        lore.add(GuiTypography.DIV);

        ItemBuilder builder = new ItemBuilder(live ? Material.GOLD_BLOCK : Material.COAL_BLOCK)
                .setName(tileName(live, "&6", stripColor(km.getCitadelDisplayName())))
                .setLore(loreLines(lore));
        if (live) builder.addGlow();
        return builder.build();
    }

    private void appendLiveCap(List<String> lore, KothEvent ev, boolean citadel) {
        lore.add(GuiTypography.row("Cap", statusValue(ev.getKothStatus())));
        if (citadel) {
            lore.add(GuiTypography.row("Holding", "&6" + safe(ev.getCitadelControllerName(), "None")));
            lore.add(GuiTypography.row("To win", "&e" + formatMmSs(ev.getCitadelTimeRemaining())));
        } else {
            lore.add(GuiTypography.row("Capping", "&6" + safe(ev.getCapperName(), "None")));
            lore.add(GuiTypography.row("To capture", "&e" + formatTime(ev.getTimer())));
        }
    }

    // ── Schedule / standings / footer ───────────────────────────────────────

    private ItemStack buildScheduleTile() {
        List<String> lore = new ArrayList<String>();
        lore.add("&8All times in CET");
        lore.add(GuiTypography.DIV);

        List<KothManager.KothSchedule> schedules = plugin.getKothManager().getSchedules();
        if (schedules.isEmpty()) {
            lore.add(GuiTypography.bullet("No times set yet."));
        } else {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
            List<KothManager.KothSchedule> sorted = sortedSchedules(schedules);
            int shown = 0;
            for (KothManager.KothSchedule s : sorted) {
                if (shown >= 8) {
                    lore.add(GuiTypography.note("Click for the full list."));
                    break;
                }
                lore.add(" &f" + s.getTime().format(fmt) + " " + ApexTypography.SEP_CHANNEL.trim()
                        + " " + scheduleTag(s) + " &7" + dayLabel(s));
                shown++;
            }
        }

        lore.add("");
        lore.add(GuiTypography.note("Click to print in chat."));
        lore.add(GuiTypography.DIV);

        return new ItemBuilder(Material.WATCH)
                .setName("&e&lSchedule")
                .setLore(loreLines(lore))
                .build();
    }

    private ItemStack buildIdleBoardTile() {
        List<String> lore = new ArrayList<String>();
        lore.add("&8Standings when an event is live");
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.row("Now", "&cNothing live"));
        lore.add(GuiTypography.row("Next", overallNextLabel()));
        lore.add(GuiTypography.DIV);
        return new ItemBuilder(Material.PAPER)
                .setName("&7Live Standings")
                .setLore(loreLines(lore))
                .build();
    }

    private ItemStack buildLiveBoardTile(KothEvent ev) {
        List<String> lore = new ArrayList<String>();
        lore.add("&8Top 5 " + ApexTypography.SEP_META + "&aupdates live");
        lore.add(GuiTypography.DIV);

        Map<String, Integer> scores;
        Map<String, String> names;
        if (ev.getType() == KothEvent.KothType.CITADEL) {
            scores = ev.getCitadelProgress();
            names = ev.getCitadelFactionNames();
        } else {
            scores = ev.getKothTimeHeld();
            names = ev.getKothClanNames();
        }

        if (scores.isEmpty()) {
            lore.add(GuiTypography.bullet("No standings yet."));
        } else {
            List<Map.Entry<String, Integer>> ranked = rankedScores(scores);
            int rank = 1;
            for (Map.Entry<String, Integer> e : ranked) {
                if (rank > 5) break;
                String nm = names.getOrDefault(e.getKey(), "?");
                lore.add(" &8#" + rank + " &f" + nm + " " + ApexTypography.SEP_META + "&e" + formatMmSs(e.getValue()));
                rank++;
            }
        }

        lore.add("");
        lore.add(GuiTypography.note("Click to print in chat."));
        lore.add(GuiTypography.DIV);

        return new ItemBuilder(Material.GOLD_INGOT)
                .setName(TAG_ACTIVE + "&6&lStandings")
                .setLore(loreLines(lore))
                .addGlow()
                .build();
    }

    private ItemStack buildFooter() {
        return new ItemBuilder(Material.BOOK)
                .setName("&6&lHow to play")
                .setLore(loreLines(Arrays.asList(
                        GuiTypography.DIV,
                        GuiTypography.bullet("&eWalk &7Colosseum / End in the &cWarzone&7."),
                        GuiTypography.bullet("&eClick &7Dino, Mesa, Citadel when they are live."),
                        GuiTypography.bullet("Hold the cap. Top &63 &7split rewards."),
                        GuiTypography.bullet("The Well is an outpost &8· &7/outpost"),
                        GuiTypography.bullet("Citadel leave snaps to last floor."),
                        GuiTypography.DIV
                )))
                .build();
    }

    // ── Clicks ──────────────────────────────────────────────────────────────

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!TITLE.equals(e.getView().getTitle())) return;

        e.setCancelled(true);

        Player p = (Player) e.getWhoClicked();
        int slot = e.getRawSlot();

        if (slot == SLOT_COLOSSEUM) {
            handleWarzoneHillClick(p, KothHill.SNOW);
            return;
        }
        if (slot == SLOT_END) {
            handleWarzoneHillClick(p, KothHill.END);
            return;
        }
        if (slot == SLOT_DINOSAUR) {
            handleTeleportHillClick(p, KothHill.DINOSAUR);
            return;
        }
        if (slot == SLOT_MESA) {
            handleTeleportHillClick(p, KothHill.MESA);
            return;
        }
        if (slot == SLOT_CITADEL) {
            handleCitadelClick(p);
            return;
        }
        if (slot == SLOT_SCHEDULE) {
            dumpSchedule(p);
            return;
        }
        if (slot == SLOT_LIVE_BOARD) {
            dumpStandings(p);
        }
    }

    private void handleWarzoneHillClick(Player p, KothHill hill) {
        KothManager km = plugin.getKothManager();
        if (!isHillLive(hill)) {
            p.sendMessage(ChatUtil.color("&6&lKOTH &8» &7Not live. Next: &f"
                    + ChatColor.stripColor(ChatUtil.color(nextLabel(KothEvent.KothType.STANDARD, hill)))));
            p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            return;
        }
        p.closeInventory();
        Location center = KothRegionUtil.centerOf(km.getRegionForHill(hill));
        if (center != null) {
            p.sendMessage(ChatUtil.color("&6&lKOTH &8» "
                    + ApexTheme.coordinatesLine(center.getBlockX(), center.getBlockY(), center.getBlockZ())));
        }
        p.sendMessage(ChatUtil.color("&6&lKOTH &8» &7Hill is live in the &cWarzone&7. Fight your way there!"));
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.2f);
    }

    private void handleTeleportHillClick(Player p, KothHill hill) {
        if (!isHillLive(hill)) {
            p.sendMessage(ChatUtil.color("&6&lKOTH &8» &7Not live. Next: &f"
                    + ChatColor.stripColor(ChatUtil.color(nextLabel(KothEvent.KothType.STANDARD, hill)))));
            p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            return;
        }
        p.closeInventory();
        if (hill == KothHill.MESA) {
            plugin.getKothManager().teleportToMesa(p);
        } else {
            plugin.getKothManager().teleportToDinosaur(p);
        }
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.2f);
    }

    private void handleCitadelClick(Player p) {
        KothManager km = plugin.getKothManager();
        if (!isTypeLive(KothEvent.KothType.CITADEL)) {
            p.sendMessage(ChatUtil.color("&6&lCITADEL &8» &7Not live. Next: &f"
                    + ChatColor.stripColor(ChatUtil.color(nextLabel(KothEvent.KothType.CITADEL, null)))));
            p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            return;
        }
        p.closeInventory();
        km.teleportToCitadel(p);
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.2f);
    }

    private void dumpSchedule(Player p) {
        List<KothManager.KothSchedule> schedules = plugin.getKothManager().getSchedules();
        p.sendMessage(ChatUtil.color("&8&m---------------------------------"));
        p.sendMessage(ChatUtil.color("&6&lKOTH &8» &eSchedule &8(&7CET&8)"));
        if (schedules.isEmpty()) {
            p.sendMessage(ChatUtil.color(" &7No schedules configured."));
        } else {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
            for (KothManager.KothSchedule s : sortedSchedules(schedules)) {
                p.sendMessage(ChatUtil.color(" &f" + s.getTime().format(fmt) + " &8» "
                        + scheduleTag(s) + " &7" + dayLabel(s)));
            }
        }
        p.sendMessage(ChatUtil.color("&8&m---------------------------------"));
        p.playSound(p.getLocation(), Sound.CLICK, 0.8f, 1.2f);
    }

    private void dumpStandings(Player p) {
        KothManager km = plugin.getKothManager();
        if (!km.isRunning() || km.getActiveKoth() == null) {
            p.sendMessage(ChatUtil.color("&6&lKOTH &8» &7Nothing live. Next: &f"
                    + ChatColor.stripColor(ChatUtil.color(overallNextLabel()))));
            p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            return;
        }
        KothEvent ev = km.getActiveKoth();
        Map<String, Integer> scores = ev.getType() == KothEvent.KothType.CITADEL
                ? ev.getCitadelProgress() : ev.getKothTimeHeld();
        Map<String, String> names = ev.getType() == KothEvent.KothType.CITADEL
                ? ev.getCitadelFactionNames() : ev.getKothClanNames();

        p.sendMessage(ChatUtil.color("&8&m---------------------------------"));
        p.sendMessage(ChatUtil.color("&6&lKOTH &8» &a" + stripColor(ev.getDisplayName()) + " &7standings"));
        if (scores.isEmpty()) {
            p.sendMessage(ChatUtil.color(" &7No standings yet."));
        } else {
            int rank = 1;
            for (Map.Entry<String, Integer> e : rankedScores(scores)) {
                if (rank > 5) break;
                p.sendMessage(ChatUtil.color(" &8#" + rank + " &f" + names.getOrDefault(e.getKey(), "?")
                        + " &8· &e" + formatMmSs(e.getValue())));
                rank++;
            }
        }
        p.sendMessage(ChatUtil.color("&8&m---------------------------------"));
        p.playSound(p.getLocation(), Sound.CLICK, 0.8f, 1.2f);
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private boolean isHillLive(KothHill hill) {
        KothManager km = plugin.getKothManager();
        return km.isRunning()
                && km.getActiveKoth() != null
                && km.getActiveKoth().getType() == KothEvent.KothType.STANDARD
                && km.getActiveKoth().getHill() == hill;
    }

    private boolean isTypeLive(KothEvent.KothType type) {
        KothManager km = plugin.getKothManager();
        return km.isRunning()
                && km.getActiveKoth() != null
                && km.getActiveKoth().getType() == type;
    }

    private String tileName(boolean live, String color, String name) {
        if (live) return TAG_ACTIVE + color + "&l" + name;
        return color + "&l" + name;
    }

    private String joinHint(boolean live, boolean canTeleport) {
        if (canTeleport) {
            return live
                    ? GuiTypography.note("&eClick to teleport &8· &75s, stand still")
                    : GuiTypography.note("Teleport when this is live.");
        }
        return live
                ? GuiTypography.note("&eWalk the Warzone &8· &7no teleport")
                : GuiTypography.note("Walk there when live.");
    }

    private void appendCoordinates(List<String> lore, String regionId) {
        Location center = KothRegionUtil.centerOf(regionId);
        if (center != null) {
            lore.add(ApexTheme.coordinatesLine(center.getBlockX(), center.getBlockY(), center.getBlockZ()));
        }
    }

    private KothRewards.Set rewardsFor(KothHill hill) {
        return plugin.getKothManager().getRewardsForHill(hill);
    }

    private Material hillIcon(KothHill hill) {
        if (hill == KothHill.END) return Material.ENDER_STONE;
        if (hill == KothHill.DINOSAUR) return Material.BONE;
        if (hill == KothHill.MESA) return Material.RED_SANDSTONE;
        return Material.SNOW_BLOCK;
    }

    private String hillDisplayColor(KothHill hill) {
        if (hill == KothHill.END) return "&b";
        if (hill == KothHill.DINOSAUR) return "&2";
        if (hill == KothHill.MESA) return "&c";
        return "&e";
    }

    private String hillTagline(KothHill hill) {
        if (hill == KothHill.END) return "&8End &8· &7walk there";
        if (hill == KothHill.DINOSAUR) return "&8Island &8· &7click to teleport";
        if (hill == KothHill.MESA) return "&8Mesa &8· &7click to teleport";
        return "&8Warzone &8· &7walk there";
    }

    private String statusValue(KothEvent.KothStatus status) {
        switch (status) {
            case ACTIVE:
                return "&aHolding";
            case CONTESTED:
                return "&cContested";
            case GRACE:
                return "&eGrace";
            default:
                return "&7Open";
        }
    }

    private String citadelFloorHint(KothManager km) {
        List<Integer> miles = km.getCitadelMilestones();
        if (miles == null || miles.isEmpty()) {
            return "Leave snaps to last floor";
        }
        StringBuilder sb = new StringBuilder("Floors lock at ");
        for (int i = 0; i < miles.size(); i++) {
            if (i > 0) sb.append(" / ");
            sb.append(formatMmSs(miles.get(i)));
        }
        return sb.toString();
    }

    private String nextLabel(KothEvent.KothType type, KothHill hill) {
        return plugin.getKothManager().getNextEventFormatted(type, hill);
    }

    private String overallNextLabel() {
        KothManager km = plugin.getKothManager();
        long best = Long.MAX_VALUE;
        String label = "&cNone scheduled";

        long snow = km.getSecondsUntilNext(KothEvent.KothType.STANDARD, KothHill.SNOW);
        if (snow < best) {
            best = snow;
            label = stripColor(km.getDisplayNameForHill(KothHill.SNOW)) + " &8· &f" + formatCountdown(snow);
        }
        long end = km.getSecondsUntilNext(KothEvent.KothType.STANDARD, KothHill.END);
        if (end < best) {
            best = end;
            label = stripColor(km.getDisplayNameForHill(KothHill.END)) + " &8· &f" + formatCountdown(end);
        }
        long dino = km.getSecondsUntilNext(KothEvent.KothType.STANDARD, KothHill.DINOSAUR);
        if (dino < best) {
            best = dino;
            label = stripColor(km.getDisplayNameForHill(KothHill.DINOSAUR)) + " &8· &f" + formatCountdown(dino);
        }
        long mesa = km.getSecondsUntilNext(KothEvent.KothType.STANDARD, KothHill.MESA);
        if (mesa < best) {
            best = mesa;
            label = stripColor(km.getDisplayNameForHill(KothHill.MESA)) + " &8· &f" + formatCountdown(mesa);
        }
        long citadel = km.getSecondsUntilNext(KothEvent.KothType.CITADEL, null);
        if (citadel < best) {
            best = citadel;
            label = stripColor(km.getCitadelDisplayName()) + " &8· &f" + formatCountdown(citadel);
        }
        if (best == Long.MAX_VALUE) return "&cNone scheduled";
        return label;
    }

    private String formatCountdown(long totalSeconds) {
        if (totalSeconds == Long.MAX_VALUE) return "None";
        if (totalSeconds < 60) return "<1m";
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        if (hours > 0) return hours + "h " + minutes + "m";
        return minutes + "m";
    }

    private String scheduleTag(KothManager.KothSchedule s) {
        if (s.getType() == KothEvent.KothType.CITADEL) return "&6[Citadel]";
        return s.getHill().scheduleTag();
    }

    private List<KothManager.KothSchedule> sortedSchedules(List<KothManager.KothSchedule> schedules) {
        List<KothManager.KothSchedule> sorted = new ArrayList<KothManager.KothSchedule>(schedules);
        java.util.Collections.sort(sorted, new java.util.Comparator<KothManager.KothSchedule>() {
            @Override
            public int compare(KothManager.KothSchedule a, KothManager.KothSchedule b) {
                return a.getTime().compareTo(b.getTime());
            }
        });
        return sorted;
    }

    private List<Map.Entry<String, Integer>> rankedScores(Map<String, Integer> scores) {
        List<Map.Entry<String, Integer>> ranked = new ArrayList<Map.Entry<String, Integer>>(scores.entrySet());
        java.util.Collections.sort(ranked, new java.util.Comparator<Map.Entry<String, Integer>>() {
            @Override
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return b.getValue().intValue() - a.getValue().intValue();
            }
        });
        return ranked;
    }

    private String dayLabel(KothManager.KothSchedule s) {
        int wd = s.getWeekdayOccurrences();
        int we = s.getWeekendOccurrences();
        if (wd == 5 && we == 2) return "Every day";
        if (wd == 5) return "Weekdays";
        if (we == 2 && wd == 0) return "Weekends";
        StringBuilder sb = new StringBuilder();
        for (java.time.DayOfWeek d : s.getDays()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(d.toString().substring(0, 3));
        }
        return sb.toString();
    }

    private String formatTime(int seconds) {
        if (seconds >= 3600) return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
        if (seconds >= 60) return (seconds / 60) + "m " + (seconds % 60) + "s";
        return seconds + "s";
    }

    private String formatMmSs(int seconds) {
        int sec = Math.max(0, seconds);
        return (sec / 60) + ":" + String.format("%02d", sec % 60);
    }

    private String safe(String s, String fallback) {
        return (s == null || s.trim().isEmpty()) ? fallback : s;
    }

    private String stripColor(String colored) {
        if (colored == null) return "";
        return ChatColor.stripColor(colored);
    }

    private List<String> loreLines(List<String> raw) {
        List<String> out = new ArrayList<String>(raw.size());
        for (String line : raw) out.add(ChatUtil.color(line));
        return out;
    }
}
