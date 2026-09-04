package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.managers.KothHill;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.managers.KothRewards;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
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
import java.util.List;
import java.util.Map;

/**
 * KoTH / Citadel hub menu.
 *
 * Layout (54 slot):
 *   slot 4  — slim header (now live / next)
 *   slot 19 — Colosseum KoTH
 *   slot 20 — End KoTH
 *   slot 21 — Dinosaur KoTH (teleport when live)
 *   slot 22 — Clash
 *   slot 23 — Mesa KoTH (teleport when live)
 *   slot 25 — Citadel (teleport when live)
 *   slot 31 — Schedule
 *   slot 40 — Live standings (only while running)
 *   slot 49 — How it works
 */
public class KothGUI implements Listener {

    public static final String TITLE = ChatUtil.color("&8&l\u2756 &6&lKing of the Hill &8&l\u2756");

    private static final int SLOT_HEADER     = 4;
    private static final int SLOT_COLOSSEUM  = 19;
    private static final int SLOT_END        = 20;
    private static final int SLOT_DINOSAUR   = 21;
    private static final int SLOT_CLASH      = 22;
    private static final int SLOT_MESA       = 23;
    private static final int SLOT_CITADEL    = 25;
    private static final int SLOT_SCHEDULE   = 31;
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

    private void fillBorder(Inventory inv) {
        ItemStack gold = pane((short) 1);
        ItemStack dark = pane((short) 15);
        for (int i = 0; i < 9; i++) inv.setItem(i, gold);
        for (int i = 45; i < 54; i++) inv.setItem(i, gold);
        for (int i = 9; i < 45; i += 9) inv.setItem(i, dark);
        for (int i = 17; i < 54; i += 9) inv.setItem(i, dark);
    }

    private ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    private void refresh(Inventory inv) {
        inv.setItem(SLOT_HEADER, buildHeader());
        inv.setItem(SLOT_COLOSSEUM, buildHillTile(KothHill.SNOW));
        inv.setItem(SLOT_END, buildHillTile(KothHill.END));
        inv.setItem(SLOT_DINOSAUR, buildHillTile(KothHill.DINOSAUR));
        inv.setItem(SLOT_CLASH, buildClashTile());
        inv.setItem(SLOT_MESA, buildHillTile(KothHill.MESA));
        inv.setItem(SLOT_CITADEL, buildCitadelTile());
        inv.setItem(SLOT_SCHEDULE, buildScheduleTile());

        KothManager km = plugin.getKothManager();
        if (km.isRunning() && km.getActiveKoth() != null) {
            inv.setItem(SLOT_LIVE_BOARD, buildLiveBoardTile(km.getActiveKoth()));
        } else {
            inv.setItem(SLOT_LIVE_BOARD, pane((short) 15));
        }

        inv.setItem(SLOT_FOOTER, buildFooter());
    }

    // ── Header ──────────────────────────────────────────────────────────────

    private ItemStack buildHeader() {
        KothManager km = plugin.getKothManager();
        List<String> lore = new ArrayList<String>();
        lore.add(DIVIDER);

        if (km.isRunning() && km.getActiveKoth() != null) {
            KothEvent ev = km.getActiveKoth();
            lore.add("&7Now live &8» &a&l" + stripColor(ev.getDisplayName()));
            lore.add("&8» &7Standings update in the action bar.");
        } else {
            lore.add("&7Now live &8» &cNothing");
            lore.add("&7Next &8» &f" + overallNextLabel());
            lore.add("&8» &7All times in &fCET&7.");
        }

        lore.add(DIVIDER);
        return new ItemBuilder(Material.NETHER_STAR).addGlow()
                .setName("&6&lApex KoTH")
                .setLore(loreLines(lore))
                .build();
    }

    // ── Standard hill tiles ─────────────────────────────────────────────────

    private ItemStack buildHillTile(KothHill hill) {
        KothManager km = plugin.getKothManager();
        boolean live = isHillLive(hill);
        KothEvent ev = live ? km.getActiveKoth() : null;
        boolean canTeleport = hill == KothHill.DINOSAUR || hill == KothHill.MESA;

        List<String> lore = new ArrayList<String>();
        lore.add(hillTagline(hill));
        lore.add(DIVIDER);

        if (live && ev != null) {
            lore.add("&7Status &8» " + statusLabel(ev.getKothStatus()));
            lore.add("&7Capping &8» &6" + safe(ev.getCapperName(), "None"));
            lore.add("&7To capture &8» &e" + formatTime(ev.getTimer()));
            appendCoordinates(lore, km.getRegionForHill(hill));
        } else {
            lore.add("&7Status &8» &cInactive");
            lore.add("&7Next &8» &f" + nextLabel(KothEvent.KothType.STANDARD, hill));
        }

        lore.add("");
        lore.add("&7Reward &8» &f#1 " + rewardsFor(hill).getFirst().formatShort());
        lore.add("");
        if (canTeleport) {
            lore.add(live
                    ? "&eClick &7to teleport (&75s, stand still&7)."
                    : "&8Teleport when this is live.");
        } else {
            lore.add(live
                    ? "&7In the &cWarzone &7— no teleport."
                    : "&8Walk there when live.");
        }
        lore.add(DIVIDER);

        ItemBuilder builder = new ItemBuilder(hillIcon(hill))
                .setName(hillDisplayColor(hill) + "&l" + stripColor(km.getDisplayNameForHill(hill)))
                .setLore(loreLines(lore));
        if (live) builder.addGlow();
        return builder.build();
    }

    private ItemStack buildClashTile() {
        KothManager km = plugin.getKothManager();
        boolean live = km.isRunning()
                && km.getActiveKoth() != null
                && km.getActiveKoth().getType() == KothEvent.KothType.CLASH;

        List<String> lore = new ArrayList<String>();
        lore.add("&8Short warzone hill");
        lore.add(DIVIDER);

        if (live) {
            KothEvent ev = km.getActiveKoth();
            lore.add("&7Status &8» " + statusLabel(ev.getKothStatus()));
            lore.add("&7Capping &8» &6" + safe(ev.getCapperName(), "None"));
            lore.add("&7To capture &8» &e" + formatTime(ev.getTimer()));
            appendCoordinates(lore, km.getClashRegion());
        } else {
            lore.add("&7Status &8» &cInactive");
            lore.add("&7Next &8» &f" + nextLabel(KothEvent.KothType.CLASH, null));
            lore.add("&7Capture &8» &e" + formatMmSs(km.getClashCaptureTime()));
        }

        lore.add("");
        lore.add("&7Reward &8» &f#1 " + km.getClashRewards().getFirst().formatShort());
        lore.add("");
        lore.add(live
                ? "&7In the &cWarzone &7— no teleport."
                : "&8Walk there when live.");
        lore.add(DIVIDER);

        ItemBuilder builder = new ItemBuilder(live ? Material.DIAMOND_SWORD : Material.STONE_SWORD)
                .setName("&d&l" + stripColor(km.getClashDisplayName()))
                .setLore(loreLines(lore));
        if (live) builder.addGlow();
        return builder.build();
    }

    private ItemStack buildCitadelTile() {
        KothManager km = plugin.getKothManager();
        boolean live = km.isRunning()
                && km.getActiveKoth() != null
                && km.getActiveKoth().getType() == KothEvent.KothType.CITADEL;

        List<String> lore = new ArrayList<String>();
        lore.add("&8Weekend hold");
        lore.add(DIVIDER);

        if (live) {
            KothEvent ev = km.getActiveKoth();
            lore.add("&7Status &8» " + statusLabel(ev.getKothStatus()));
            lore.add("&7Holding &8» &6" + safe(ev.getCitadelControllerName(), "None"));
            lore.add("&7To win &8» &e" + formatMmSs(ev.getCitadelTimeRemaining()));
            appendCoordinates(lore, km.getCitadelRegion());
        } else {
            lore.add("&7Status &8» &cInactive");
            lore.add("&7Next &8» &f" + nextLabel(KothEvent.KothType.CITADEL, null));
            lore.add("&7Win at &8» &e" + formatMmSs(km.getCitadelWinSeconds()));
        }

        lore.add("");
        lore.add("&7Reward &8» &f#1 " + km.getCitadelRewards().getFirst().formatShort());
        lore.add("");
        lore.add(live
                ? "&eClick &7to teleport (&75s, stand still&7)."
                : "&8Teleport when this is live.");
        lore.add(DIVIDER);

        ItemBuilder builder = new ItemBuilder(live ? Material.GOLD_BLOCK : Material.COAL_BLOCK)
                .setName("&6&l" + stripColor(km.getCitadelDisplayName()))
                .setLore(loreLines(lore));
        if (live) builder.addGlow();
        return builder.build();
    }

    // ── Schedule / standings / footer ───────────────────────────────────────

    private ItemStack buildScheduleTile() {
        List<String> lore = new ArrayList<String>();
        lore.add("&8All times in &fCET");
        lore.add(DIVIDER);

        List<KothManager.KothSchedule> schedules = plugin.getKothManager().getSchedules();
        if (schedules.isEmpty()) {
            lore.add(" &7No schedules configured yet.");
        } else {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
            List<KothManager.KothSchedule> sorted = new ArrayList<KothManager.KothSchedule>(schedules);
            java.util.Collections.sort(sorted, new java.util.Comparator<KothManager.KothSchedule>() {
                @Override
                public int compare(KothManager.KothSchedule a, KothManager.KothSchedule b) {
                    return a.getTime().compareTo(b.getTime());
                }
            });
            for (KothManager.KothSchedule s : sorted) {
                String tag;
                if (s.getType() == KothEvent.KothType.CITADEL) {
                    tag = "&6[Citadel]";
                } else if (s.getType() == KothEvent.KothType.CLASH) {
                    tag = "&d[Clash]";
                } else {
                    tag = s.getHill().scheduleTag();
                }
                lore.add(" &f" + s.getTime().format(fmt) + " &8» " + tag + " &7" + dayLabel(s));
            }
        }

        lore.add("");
        lore.add("&eClick &7to print schedule in chat.");
        lore.add(DIVIDER);

        return new ItemBuilder(Material.WATCH)
                .setName("&e&lEvent Schedule")
                .setLore(loreLines(lore))
                .build();
    }

    private ItemStack buildLiveBoardTile(KothEvent ev) {
        List<String> lore = new ArrayList<String>();
        lore.add("&8Top 5 — updates live");
        lore.add(DIVIDER);

        Map<String, Integer> scores;
        Map<String, String> names;
        boolean asMmSs;
        String suffix;
        if (ev.getType() == KothEvent.KothType.CITADEL) {
            scores = ev.getCitadelProgress();
            names = ev.getCitadelFactionNames();
            asMmSs = true;
            suffix = null;
        } else {
            scores = ev.getKothTimeHeld();
            names = ev.getKothClanNames();
            asMmSs = true;
            suffix = null;
        }

        if (scores.isEmpty()) {
            lore.add(" &7No standings yet.");
        } else {
            List<Map.Entry<String, Integer>> ranked = new ArrayList<Map.Entry<String, Integer>>(scores.entrySet());
            java.util.Collections.sort(ranked, new java.util.Comparator<Map.Entry<String, Integer>>() {
                @Override
                public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                    return b.getValue().intValue() - a.getValue().intValue();
                }
            });
            int rank = 1;
            for (Map.Entry<String, Integer> e : ranked) {
                if (rank > 5) break;
                String nm = names.getOrDefault(e.getKey(), "?");
                String val;
                if (suffix != null) val = e.getValue() + suffix;
                else if (asMmSs) val = formatMmSs(e.getValue());
                else val = formatTime(e.getValue());
                lore.add(" &8#" + (rank++) + " &f" + nm + " &8— &e" + val);
            }
        }

        lore.add(DIVIDER);

        Material icon = Material.GOLD_INGOT;
        return new ItemBuilder(icon)
                .setName("&6&lLive Standings")
                .setLore(loreLines(lore))
                .build();
    }

    private ItemStack buildFooter() {
        return new ItemBuilder(Material.BOOK)
                .setName("&6&lHow it works")
                .setLore(
                        DIVIDER,
                        "&e1. &7Colosseum / End / Clash: walk the &cWarzone&7.",
                        "&e2. &7Dino / Mesa / Citadel: click to teleport when live.",
                        "&e3. &7Hold the cap. Top &63 &7split the rewards.",
                        DIVIDER
                ).build();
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
        if (slot == SLOT_CLASH) {
            handleClashClick(p);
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

    private void handleClashClick(Player p) {
        KothManager km = plugin.getKothManager();
        boolean live = km.isRunning()
                && km.getActiveKoth() != null
                && km.getActiveKoth().getType() == KothEvent.KothType.CLASH;
        if (!live) {
            p.sendMessage(ChatUtil.color("&6&lCLASH &8» &7Not live. Next: &f"
                    + ChatColor.stripColor(ChatUtil.color(nextLabel(KothEvent.KothType.CLASH, null)))));
            p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            return;
        }
        p.closeInventory();
        Location center = KothRegionUtil.centerOf(km.getClashRegion());
        if (center != null) {
            p.sendMessage(ChatUtil.color("&6&lCLASH &8» "
                    + ApexTheme.coordinatesLine(center.getBlockX(), center.getBlockY(), center.getBlockZ())));
        }
        p.sendMessage(ChatUtil.color("&6&lCLASH &8» &7Plate is live in the &cWarzone&7. Fight your way there!"));
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.2f);
    }

    private void handleCitadelClick(Player p) {
        KothManager km = plugin.getKothManager();
        boolean live = km.isRunning()
                && km.getActiveKoth() != null
                && km.getActiveKoth().getType() == KothEvent.KothType.CITADEL;
        if (!live) {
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
        p.sendMessage(ChatUtil.color("&8&m─────────────────────────────────"));
        p.sendMessage(ChatUtil.color("&6&lKOTH &8» &eSchedule &8(&7CET&8)"));
        if (schedules.isEmpty()) {
            p.sendMessage(ChatUtil.color(" &7No schedules configured."));
        } else {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
            List<KothManager.KothSchedule> sorted = new ArrayList<KothManager.KothSchedule>(schedules);
            java.util.Collections.sort(sorted, new java.util.Comparator<KothManager.KothSchedule>() {
                @Override
                public int compare(KothManager.KothSchedule a, KothManager.KothSchedule b) {
                    return a.getTime().compareTo(b.getTime());
                }
            });
            for (KothManager.KothSchedule s : sorted) {
                String tag;
                if (s.getType() == KothEvent.KothType.CITADEL) tag = "&6[Citadel]";
                else if (s.getType() == KothEvent.KothType.CLASH) tag = "&d[Clash]";
                else tag = s.getHill().scheduleTag();
                p.sendMessage(ChatUtil.color(" &f" + s.getTime().format(fmt) + " &8» " + tag + " &7" + dayLabel(s)));
            }
        }
        p.sendMessage(ChatUtil.color("&8&m─────────────────────────────────"));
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
        if (hill == KothHill.END) return "&8End hill";
        if (hill == KothHill.DINOSAUR) return "&8Special island — teleport when live";
        if (hill == KothHill.MESA) return "&8Mesa hill — teleport when live";
        return "&8Warzone hill";
    }

    private String statusLabel(KothEvent.KothStatus status) {
        switch (status) {
            case ACTIVE:    return "&a&lACTIVE";
            case CONTESTED: return "&c&lCONTESTED";
            case GRACE:     return "&e&lGRACE";
            default:        return "&7&lIDLE";
        }
    }

    private String nextLabel(KothEvent.KothType type, KothHill hill) {
        return plugin.getKothManager().getNextEventFormatted(type, hill);
    }

    /** Nearest upcoming player-facing event (hills + Citadel). */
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
        long clash = km.getSecondsUntilNext(KothEvent.KothType.CLASH, null);
        if (clash < best) {
            best = clash;
            label = stripColor(km.getClashDisplayName()) + " &8· &f" + formatCountdown(clash);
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
