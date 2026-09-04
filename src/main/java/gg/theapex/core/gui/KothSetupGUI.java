package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.managers.KothHill;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.utils.ApexTheme;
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
 * Interactive KoTH editor ({@code /koth editor} / {@code /koth setup}).
 *
 * One hub for everything KoTH:
 *  - Live controls — start Snow / End / Dinosaur / Mesa / Clash / Citadel, stop the active event, live status.
 *  - Zones — WG capture zones, Citadel zone, menu-TP spawns.
 *  - Names — player-facing labels used in titles, chat, and the scoreboard.
 *  - Timing — capture time, uncaptured auto-cancel.
 *  - Sub-editors — schedule and rewards GUIs.
 */
public class KothSetupGUI implements Listener {

    public static final String TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lKoTH &8» &cEditor");
    public static final String NAMES_TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lKoTH &8» &eNames");

    private static final int SIZE = 54;

    // Row 0 — info
    private static final int SLOT_STATUS = 4;

    // Row 1 — zones
    private static final int SLOT_KOTH_REGION = 10;
    private static final int SLOT_END_REGION = 11;
    private static final int SLOT_DINOSAUR_REGION = 12;
    private static final int SLOT_MESA_REGION = 13;
    private static final int SLOT_CITADEL_REGION = 14;
    private static final int SLOT_ADD_CITADEL_SPAWN = 15;
    private static final int SLOT_ADD_DINOSAUR_SPAWN = 16;

    // Row 2 — lists
    private static final int SLOT_LIST_REGIONS = 19;
    private static final int SLOT_ADD_MESA_SPAWN = 20;
    private static final int SLOT_LIST_SPAWNS = 21;
    private static final int SLOT_RENAME = 22;

    // Row 3 — timing + sub-editors
    private static final int SLOT_CAPTURE_TIME = 28;
    private static final int SLOT_REWARDS = 29;
    private static final int SLOT_SCHEDULE = 31;
    private static final int SLOT_AUTO_CANCEL = 32;
    private static final int SLOT_START_ANNOUNCE = 33;

    // Row 4 — live controls
    private static final int SLOT_START_CLASH = 36;
    private static final int SLOT_START_SNOW = 37;
    private static final int SLOT_START_END = 38;
    private static final int SLOT_START_DINOSAUR = 39;
    private static final int SLOT_START_MESA = 40;
    private static final int SLOT_START_CITADEL = 41;
    private static final int SLOT_STOP = 42;

    private static final int[] CONTENT_SLOTS = {
            SLOT_STATUS,
            SLOT_KOTH_REGION, SLOT_END_REGION, SLOT_DINOSAUR_REGION, SLOT_MESA_REGION, SLOT_CITADEL_REGION,
            SLOT_ADD_CITADEL_SPAWN, SLOT_ADD_DINOSAUR_SPAWN, SLOT_ADD_MESA_SPAWN,
            SLOT_LIST_REGIONS, SLOT_LIST_SPAWNS, SLOT_RENAME,
            SLOT_CAPTURE_TIME, SLOT_REWARDS, SLOT_SCHEDULE, SLOT_AUTO_CANCEL,
            SLOT_START_ANNOUNCE,
            SLOT_START_CLASH, SLOT_START_SNOW, SLOT_START_END, SLOT_START_DINOSAUR, SLOT_START_MESA, SLOT_START_CITADEL, SLOT_STOP
    };

    private static final int NAMES_SIZE = 27;
    private static final int SLOT_NAME_SNOW = 10;
    private static final int SLOT_NAME_END = 11;
    private static final int SLOT_NAME_DINOSAUR = 12;
    private static final int SLOT_NAME_MESA = 13;
    private static final int SLOT_NAME_CITADEL = 14;
    private static final int SLOT_NAMES_BACK = 22;

    private static final int DISPLAY_NAME_MAX_STRIPPED = 32;

    private enum AwaitingInput {
        TITLE, SUBTITLE, COORDS_LINE,
        NAME_SNOW, NAME_END, NAME_DINOSAUR, NAME_MESA, NAME_CITADEL
    }

    private final Map<UUID, AwaitingInput> awaiting = new HashMap<>();

    private final ApexCore plugin;

    public KothSetupGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        KothManager km = plugin.getKothManager();
        Inventory inv = Bukkit.createInventory(null, SIZE, TITLE);
        fillBorder(inv);

        inv.setItem(SLOT_STATUS, buildStatusItem(km));

        // ── Zones ────────────────────────────────────────────────────────────
        inv.setItem(SLOT_KOTH_REGION, icon(Material.BEACON, "&e&lSet Snow KoTH zone",
                "&7Uses the &fWorldGuard &7region at your feet",
                "&7(highest priority, not &f__global__&7).",
                "&7Current: &f" + km.getKothRegion(),
                "",
                "&aClick &7— stand inside the Snow hill poly."));
        inv.setItem(SLOT_END_REGION, icon(Material.ENDER_STONE, "&b&lSet End KoTH zone",
                "&7Same as Snow: WG region at your feet",
                "&7saved as &fkoth.end-region&7.",
                "&7Current: &f" + km.getEndRegion(),
                "",
                "&bClick &7— stand inside the End hill poly."));
        inv.setItem(SLOT_DINOSAUR_REGION, icon(Material.MONSTER_EGG, "&2&lSet Dinosaur KoTH zone",
                "&7WG region at your feet",
                "&7saved as &fkoth.dinosaur-region&7.",
                "&7Current: &f" + km.getDinosaurRegion(),
                "",
                "&2Click &7— stand inside the Dinosaur hill poly."));
        inv.setItem(SLOT_MESA_REGION, icon(Material.RED_SANDSTONE, "&c&lSet Mesa KoTH zone",
                "&7WG region at your feet",
                "&7saved as &fkoth.mesa-region&7.",
                "&7Current: &f" + km.getMesaRegion(),
                "",
                "&cClick &7— stand inside the Mesa hill poly."));
        inv.setItem(SLOT_CITADEL_REGION, icon(Material.GOLD_BLOCK, "&6&lSet Citadel zone",
                "&7Single hold zone at your feet",
                "&7saved as &fkoth.citadel-region&7.",
                "&7Current: &f" + km.getCitadelRegion(),
                "&7Win: &e" + formatSeconds(km.getCitadelWinSeconds()),
                "",
                "&6Click &7— stand inside the Citadel poly."));
        inv.setItem(SLOT_ADD_CITADEL_SPAWN, icon(Material.EMERALD, "&a&lAdd Citadel spawn",
                "&7Citadel &fmenu teleport &7only",
                "&7when Citadel is live.",
                "&7Current: &f" + km.getCitadelSpawnPoints().size(),
                "",
                "&aClick"));
        inv.setItem(SLOT_ADD_DINOSAUR_SPAWN, icon(Material.SLIME_BALL, "&2&lAdd Dinosaur spawn",
                "&7Dinosaur KoTH &fmenu teleport &7only",
                "&7when that hill is live.",
                "&7Current: &f" + km.getDinosaurSpawnPoints().size(),
                "",
                "&2Click"));

        // ── Lists ────────────────────────────────────────────────────────────
        inv.setItem(SLOT_LIST_REGIONS, icon(Material.MAP, "&f&lWG regions here",
                "&7Prints every non-global region",
                "&7over your feet block (&esorted by priority&7).",
                "",
                "&eClick"));
        inv.setItem(SLOT_LIST_SPAWNS, icon(Material.BOOK, "&6&lList menu TP spawns",
                "&7Citadel + Dino + Mesa landing points.",
                "&f/koth setcitadelspawn &7| &fsetdinosaurspawn &7| &fsetmesaspawn",
                "",
                "&eClick"));
        inv.setItem(SLOT_ADD_MESA_SPAWN, icon(Material.SLIME_BALL, "&c&lAdd Mesa spawn",
                "&7Mesa KoTH &fmenu teleport &7only",
                "&7when that hill is live.",
                "&7Current: &f" + km.getMesaSpawnPoints().size(),
                "",
                "&cClick"));
        inv.setItem(SLOT_RENAME, icon(Material.NAME_TAG, "&e&lRename events",
                "&7Player-facing names for titles, chat,",
                "&7and the scoreboard.",
                "&7Snow: &f" + km.getDisplayNameForHill(KothHill.SNOW),
                "&7End: &f" + km.getDisplayNameForHill(KothHill.END),
                "&7Dinosaur: &f" + km.getDisplayNameForHill(KothHill.DINOSAUR),
                "&7Mesa: &f" + km.getDisplayNameForHill(KothHill.MESA),
                "&7Citadel: &f" + km.getCitadelDisplayName(),
                "",
                "&eClick to edit"));

        // ── Timing ───────────────────────────────────────────────────────────
        inv.setItem(SLOT_CAPTURE_TIME, icon(Material.WATCH, "&e&lCapture time",
                "&7Consecutive hold seconds to win",
                "&7Snow / End / Dinosaur / Mesa KoTHs.",
                "&7Current: &e" + formatSeconds(km.getCaptureTimeSeconds()),
                "",
                "&eLeft/Right: &7±30s",
                "&eShift ±: &7±60s"));
        int autoCancel = km.getAutoCancelMinutes();
        inv.setItem(SLOT_AUTO_CANCEL, icon(Material.REDSTONE_TORCH_ON, "&c&lAuto-cancel timeout",
                "&7Cancels an uncaptured standard KoTH",
                "&7after this many minutes.",
                "&7Current: " + (autoCancel > 0 ? "&e" + autoCancel + "m" : "&cDisabled"),
                "",
                "&eLeft/Right: &7±5 min",
                "&eShift ±: &7±1 min &8(&70 = never&8)"));

        // ── Sub-editors ──────────────────────────────────────────────────────
        inv.setItem(SLOT_SCHEDULE, icon(Material.WATCH, "&e&lEdit schedule",
                "&7Add, edit, or remove auto-start times",
                "&7for Snow, End, Dinosaur, Mesa, and Citadel.",
                "",
                "&aClick"));
        inv.setItem(SLOT_REWARDS, icon(Material.GOLD_INGOT, "&6&lEdit rewards",
                "&7Configure #1 / #2 / #3 payouts",
                "&7for KoTH and Citadel.",
                "",
                "&aClick"));
        String coordsTpl = km.getStartAnnounceCoordsLineTemplate();
        if (coordsTpl == null || coordsTpl.trim().isEmpty()) {
            coordsTpl = "&7Coordinates &8» &f{x}, {y}, {z}";
        }
        inv.setItem(SLOT_START_ANNOUNCE, icon(Material.SIGN, "&6&lStart announce",
                "&7Title: &f" + km.getStartAnnounceTitle(),
                "&7Subtitle: &f" + km.getStartAnnounceSubtitle(),
                "&7Chat coordinates: " + (km.isStartAnnounceChatCoords() ? "&aON" : "&cOFF"),
                "&7Coordinates line: &f" + coordsTpl,
                "",
                "&eLeft &7— edit title",
                "&eRight &7— edit subtitle",
                "&eShift-Left &7— toggle chat coords",
                "&eShift-Right &7— edit coords line"));

        // ── Live controls ────────────────────────────────────────────────────
        inv.setItem(SLOT_START_CLASH, icon(Material.DIAMOND_SWORD, "&d&lStart Clash",
                "&7Force-starts Clash (90s consecutive hold).",
                "",
                "&aClick to start"));
        inv.setItem(SLOT_START_SNOW, icon(Material.SNOW_BLOCK, "&f&lStart Snow KoTH",
                "&7Force-starts &f" + km.getDisplayNameForHill(KothHill.SNOW) + "&7.",
                "",
                "&aClick to start"));
        inv.setItem(SLOT_START_END, icon(Material.ENDER_PEARL, "&b&lStart End KoTH",
                "&7Force-starts &f" + km.getDisplayNameForHill(KothHill.END) + "&7.",
                "",
                "&aClick to start"));
        inv.setItem(SLOT_START_DINOSAUR, icon(Material.BONE, "&2&lStart Dinosaur KoTH",
                "&7Force-starts &f" + km.getDisplayNameForHill(KothHill.DINOSAUR) + "&7.",
                "",
                "&aClick to start"));
        inv.setItem(SLOT_START_MESA, icon(Material.RED_SANDSTONE, "&c&lStart Mesa KoTH",
                "&7Force-starts &f" + km.getDisplayNameForHill(KothHill.MESA) + "&7.",
                "",
                "&aClick to start"));
        inv.setItem(SLOT_START_CITADEL, icon(Material.GOLD_BLOCK, "&6&lStart Citadel",
                "&7Force-starts the Citadel hold event",
                "&7(win at &e" + formatSeconds(km.getCitadelWinSeconds()) + "&7).",
                "",
                "&aClick to start"));
        inv.setItem(SLOT_STOP, icon(Material.BARRIER, "&c&lStop active KoTH",
                km.isRunning()
                        ? "&7Ends the running event and pays out."
                        : "&8No KoTH is currently running.",
                "",
                km.isRunning() ? "&cClick to stop" : "&8—"));

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.1f);
    }

    public void openNames(Player p) {
        KothManager km = plugin.getKothManager();
        Inventory inv = Bukkit.createInventory(null, NAMES_SIZE, NAMES_TITLE);
        fillBorder(inv, NAMES_SIZE);

        inv.setItem(SLOT_NAME_SNOW, icon(Material.SNOW_BLOCK, "&f&lSnow KoTH",
                nameLore(km.getDisplayNameForHill(KothHill.SNOW), km.getRawDisplayNameForHill(KothHill.SNOW))));
        inv.setItem(SLOT_NAME_END, icon(Material.ENDER_PEARL, "&b&lEnd KoTH",
                nameLore(km.getDisplayNameForHill(KothHill.END), km.getRawDisplayNameForHill(KothHill.END))));
        inv.setItem(SLOT_NAME_DINOSAUR, icon(Material.BONE, "&2&lDinosaur KoTH",
                nameLore(km.getDisplayNameForHill(KothHill.DINOSAUR), km.getRawDisplayNameForHill(KothHill.DINOSAUR))));
        inv.setItem(SLOT_NAME_MESA, icon(Material.RED_SANDSTONE, "&c&lMesa KoTH",
                nameLore(km.getDisplayNameForHill(KothHill.MESA), km.getRawDisplayNameForHill(KothHill.MESA))));
        inv.setItem(SLOT_NAME_CITADEL, icon(Material.GOLD_BLOCK, "&6&lCitadel",
                nameLore(km.getCitadelDisplayName(), km.getRawCitadelDisplayName())));
        inv.setItem(SLOT_NAMES_BACK, icon(Material.ARROW, "&7&lBack",
                "&7Return to the KoTH editor."));

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.2f);
    }

    private static String[] nameLore(String live, String raw) {
        String rawLine = (raw == null || raw.trim().isEmpty()) ? "&8(region fallback)" : "&f" + raw;
        return new String[] {
                "&7Live: &f" + live,
                "&7Config: " + rawLine,
                "",
                "&eClick &7— type a new name in chat.",
                "&7Color codes: &f&&a &&b &&l &7etc.",
                "&8Type &creset &8for the stock name.",
                "&8Type &ccancel &8to abort."
        };
    }

    private ItemStack buildStatusItem(KothManager km) {
        KothEvent active = km.getActiveKoth();
        if (active == null) {
            return icon(Material.REDSTONE_BLOCK, "&7&lStatus: &c&lIDLE",
                    "&7No KoTH is running.",
                    "&7Next: &f" + km.getSchedules().size() + " &7scheduled entries",
                    "",
                    "&7Use the bottom row to force-start.");
        }
        List<String> lore = new ArrayList<>();
        lore.add("&7Event: &f" + active.getDisplayName());
        if (active.getType() == KothEvent.KothType.CITADEL) {
            lore.add("&7Mode: &6Citadel &8(&7hold&8)");
            lore.add("&7Holding: &f" + active.getCitadelControllerName());
            lore.add("&7To win: &e" + formatSeconds(active.getCitadelTimeRemaining()));
        } else if (active.getType() == KothEvent.KothType.CLASH) {
            lore.add("&7Mode: &dClash &8(&7consecutive hold&8)");
            lore.add("&7Capper: &f" + active.getCapperName());
            lore.add("&7Capture in: &e" + formatSeconds(active.getTimer()));
        } else {
            lore.add("&7Capper: &f" + active.getCapperName());
            lore.add("&7Capture in: &e" + formatSeconds(active.getTimer()));
        }
        lore.add("");
        lore.add("&7Click to refresh.");
        return icon(Material.EMERALD_BLOCK, "&a&lStatus: &a&lRUNNING", lore.toArray(new String[0]));
    }

    private static String formatSeconds(int total) {
        int m = Math.max(0, total) / 60;
        int s = Math.max(0, total) % 60;
        if (m <= 0) return s + "s";
        return s == 0 ? m + "m" : m + "m " + s + "s";
    }

    private void fillBorder(Inventory inv) {
        fillBorder(inv, SIZE);
    }

    private void fillBorder(Inventory inv, int size) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta m = glass.getItemMeta();
        m.setDisplayName(" ");
        glass.setItemMeta(m);
        if (size != SIZE) {
            for (int i = 0; i < size; i++) {
                if (i < 9 || i >= size - 9 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, glass);
            }
            return;
        }
        outer:
        for (int i = 0; i < SIZE; i++) {
            for (int slot : CONTENT_SLOTS) {
                if (i == slot) continue outer;
            }
            if (i < 9 || i >= SIZE - 9 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, glass);
        }
    }

    private ItemStack icon(Material mat, String name, String... loreLines) {
        ItemStack it = new ItemStack(mat, 1);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        List<String> lore = new ArrayList<>();
        for (String line : loreLines) {
            lore.add(ChatColor.translateAlternateColorCodes('&', line));
        }
        meta.setLore(lore);
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        String title = e.getView().getTitle();
        boolean hub = TITLE.equals(title);
        boolean names = NAMES_TITLE.equals(title);
        if (!hub && !names) return;
        e.setCancelled(true);
        if (hub && e.getRawSlot() >= SIZE) return;
        if (names && e.getRawSlot() >= NAMES_SIZE) return;

        Player p = (Player) e.getWhoClicked();
        if (!p.hasPermission("apex.koth.admin")) {
            p.closeInventory();
            return;
        }

        if (names) {
            handleNamesClick(p, e.getRawSlot());
            return;
        }

        int slot = e.getRawSlot();
        ClickType click = e.getClick();
        KothManager km = plugin.getKothManager();

        switch (slot) {
            case SLOT_STATUS:
                open(p);
                return;

            // ── Zones ─────────────────────────────────────────────────────────
            case SLOT_KOTH_REGION:
                p.closeInventory();
                sound(p, km.setKothRegionFromFeet(p));
                return;
            case SLOT_END_REGION:
                p.closeInventory();
                sound(p, km.setEndRegionFromFeet(p));
                return;
            case SLOT_DINOSAUR_REGION:
                p.closeInventory();
                sound(p, km.setDinosaurRegionFromFeet(p));
                return;
            case SLOT_MESA_REGION:
                p.closeInventory();
                sound(p, km.setMesaRegionFromFeet(p));
                return;
            case SLOT_CITADEL_REGION:
                p.closeInventory();
                sound(p, km.setCitadelRegionFromFeet(p));
                return;
            case SLOT_ADD_CITADEL_SPAWN:
                p.closeInventory();
                km.addCitadelSpawnPoint(p.getLocation());
                p.sendMessage(ChatColor.GREEN + "✓ Added Citadel spawn #"
                        + km.getCitadelSpawnPoints().size() + " at your location.");
                p.playSound(p.getLocation(), Sound.ORB_PICKUP, 0.6f, 1.2f);
                return;
            case SLOT_ADD_DINOSAUR_SPAWN:
                p.closeInventory();
                km.addDinosaurSpawnPoint(p.getLocation());
                p.sendMessage(ChatColor.GREEN + "✓ Added Dinosaur KoTH spawn #"
                        + km.getDinosaurSpawnPoints().size() + " at your location.");
                p.playSound(p.getLocation(), Sound.ORB_PICKUP, 0.6f, 1.2f);
                return;
            case SLOT_ADD_MESA_SPAWN:
                p.closeInventory();
                km.addMesaSpawnPoint(p.getLocation());
                p.sendMessage(ChatColor.GREEN + "✓ Added Mesa KoTH spawn #"
                        + km.getMesaSpawnPoints().size() + " at your location.");
                p.playSound(p.getLocation(), Sound.ORB_PICKUP, 0.6f, 1.2f);
                return;

            // ── Lists ─────────────────────────────────────────────────────────
            case SLOT_LIST_REGIONS:
                listRegions(p);
                return;
            case SLOT_LIST_SPAWNS:
                listSpawns(p, km);
                return;
            case SLOT_RENAME:
                openNames(p);
                return;

            // ── Timing ────────────────────────────────────────────────────────
            case SLOT_CAPTURE_TIME: {
                int delta = adjustAmount(click, 30, 60);
                if (delta == 0) return;
                km.setCaptureTimeSeconds(km.getCaptureTimeSeconds() + delta);
                p.sendMessage(ChatColor.GRAY + "Capture time: " + ChatColor.YELLOW
                        + formatSeconds(km.getCaptureTimeSeconds()));
                p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.3f);
                open(p);
                return;
            }
            case SLOT_AUTO_CANCEL: {
                int delta = adjustAmount(click, 5, 1);
                if (delta == 0) return;
                km.setAutoCancelMinutes(km.getAutoCancelMinutes() + delta);
                int now = km.getAutoCancelMinutes();
                p.sendMessage(ChatColor.GRAY + "Auto-cancel: "
                        + (now > 0 ? ChatColor.YELLOW + "" + now + "m" : ChatColor.RED + "disabled"));
                p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.3f);
                open(p);
                return;
            }

            // ── Sub-editors ───────────────────────────────────────────────────
            case SLOT_SCHEDULE:
                p.closeInventory();
                plugin.getKothScheduleGUI().openList(p, true);
                return;
            case SLOT_REWARDS:
                p.closeInventory();
                plugin.getKothRewardsGUI().openHub(p, true);
                return;
            case SLOT_START_ANNOUNCE: {
                if (click == ClickType.SHIFT_LEFT) {
                    km.setStartAnnounceChatCoords(!km.isStartAnnounceChatCoords());
                    p.sendMessage(ChatColor.GRAY + "Chat coords: "
                            + (km.isStartAnnounceChatCoords() ? ChatColor.GREEN + "ON" : ChatColor.RED + "OFF"));
                    p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.3f);
                    open(p);
                    return;
                }
                if (click == ClickType.LEFT) {
                    beginChatInput(p, AwaitingInput.TITLE, "&6KoTH Start Announce",
                            "&7Type the &fstart title&7. Placeholders: &f{name} {x} {y} {z}",
                            "&7Current: &f" + km.getStartAnnounceTitle(),
                            "&8Type &ccancel &8to abort.");
                    return;
                }
                if (click == ClickType.RIGHT) {
                    beginChatInput(p, AwaitingInput.SUBTITLE, "&6KoTH Start Announce",
                            "&7Type the &fstart subtitle&7. Placeholders: &f{name} {x} {y} {z}",
                            "&7Current: &f" + km.getStartAnnounceSubtitle(),
                            "&8Type &ccancel &8to abort.");
                    return;
                }
                if (click == ClickType.SHIFT_RIGHT) {
                    beginChatInput(p, AwaitingInput.COORDS_LINE, "&6KoTH Start Announce",
                            "&7Type the &fcoords chat line&7 (empty = default).",
                            "&7Placeholders: &f{name} {x} {y} {z}",
                            "&7Current: &f" + (km.getStartAnnounceCoordsLineTemplate().isEmpty()
                                    ? "(default)" : km.getStartAnnounceCoordsLineTemplate()),
                            "&8Type &ccancel &8to abort.");
                    return;
                }
                return;
            }

            // ── Live controls ─────────────────────────────────────────────────
            case SLOT_START_SNOW:
                startFromEditor(p, km, KothEvent.KothType.STANDARD, KothHill.SNOW);
                return;
            case SLOT_START_END:
                startFromEditor(p, km, KothEvent.KothType.STANDARD, KothHill.END);
                return;
            case SLOT_START_DINOSAUR:
                startFromEditor(p, km, KothEvent.KothType.STANDARD, KothHill.DINOSAUR);
                return;
            case SLOT_START_MESA:
                startFromEditor(p, km, KothEvent.KothType.STANDARD, KothHill.MESA);
                return;
            case SLOT_START_CLASH:
                startFromEditor(p, km, KothEvent.KothType.CLASH, null);
                return;
            case SLOT_START_CITADEL:
                startFromEditor(p, km, KothEvent.KothType.CITADEL, null);
                return;
            case SLOT_STOP:
                if (!km.isRunning()) {
                    p.sendMessage(ChatColor.RED + "No KoTH is currently running.");
                    p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                    return;
                }
                km.stopKoth();
                p.sendMessage(ChatColor.RED + "✗ Stopped active KoTH.");
                p.playSound(p.getLocation(), Sound.ANVIL_LAND, 0.5f, 1.2f);
                open(p);
                return;
            default:
        }
    }

    private void startFromEditor(Player p, KothManager km, KothEvent.KothType type, KothHill hill) {
        p.closeInventory();
        km.startEvent(type, hill);
        String label;
        if (type == KothEvent.KothType.CITADEL) label = "CITADEL";
        else if (type == KothEvent.KothType.CLASH) label = "CLASH";
        else label = km.getDisplayNameForHill(hill != null ? hill : KothHill.SNOW);
        p.sendMessage(ChatColor.GREEN + "✓ Force-started " + ChatColor.YELLOW + label + ChatColor.GREEN + "!");
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.5f, 1.4f);
    }

    /** Left/Right = ±primary, Shift+Left/Right = ±secondary; anything else ignored. */
    private static int adjustAmount(ClickType click, int primary, int secondary) {
        if (click == ClickType.LEFT) return primary;
        if (click == ClickType.RIGHT) return -primary;
        if (click == ClickType.SHIFT_LEFT) return secondary;
        if (click == ClickType.SHIFT_RIGHT) return -secondary;
        return 0;
    }

    private static void sound(Player p, boolean ok) {
        if (ok) {
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.4f, 1.4f);
        } else {
            p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
        }
    }

    private void handleNamesClick(Player p, int slot) {
        KothManager km = plugin.getKothManager();
        switch (slot) {
            case SLOT_NAME_SNOW:
                promptRename(p, AwaitingInput.NAME_SNOW, "Snow KoTH", km.getRawDisplayNameForHill(KothHill.SNOW));
                return;
            case SLOT_NAME_END:
                promptRename(p, AwaitingInput.NAME_END, "End KoTH", km.getRawDisplayNameForHill(KothHill.END));
                return;
            case SLOT_NAME_DINOSAUR:
                promptRename(p, AwaitingInput.NAME_DINOSAUR, "Dinosaur KoTH", km.getRawDisplayNameForHill(KothHill.DINOSAUR));
                return;
            case SLOT_NAME_MESA:
                promptRename(p, AwaitingInput.NAME_MESA, "Mesa KoTH", km.getRawDisplayNameForHill(KothHill.MESA));
                return;
            case SLOT_NAME_CITADEL:
                promptRename(p, AwaitingInput.NAME_CITADEL, "Citadel", km.getRawCitadelDisplayName());
                return;
            case SLOT_NAMES_BACK:
                open(p);
                return;
            default:
        }
    }

    private void promptRename(Player player, AwaitingInput type, String label, String currentRaw) {
        String shown = (currentRaw == null || currentRaw.trim().isEmpty()) ? "(stock)" : currentRaw;
        beginChatInput(player, type, "&6KoTH Name",
                "&7Type the new name for &f" + label + "&7.",
                "&7Current: &f" + shown,
                "&7Color codes: &f&&e &&l &7etc.",
                "&8Type &creset &8for the stock name. Type &ccancel &8to abort.");
    }

    private void beginChatInput(Player player, AwaitingInput type, String header, String... lines) {
        awaiting.put(player.getUniqueId(), type);
        player.closeInventory();
        player.sendMessage(ApexTheme.prefix(header));
        for (String line : lines) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', line));
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player player = e.getPlayer();
        AwaitingInput type = awaiting.get(player.getUniqueId());
        if (type == null) return;

        e.setCancelled(true);
        String msg = e.getMessage() != null ? e.getMessage().trim() : "";
        if (msg.equalsIgnoreCase("cancel")) {
            awaiting.remove(player.getUniqueId());
            Bukkit.getScheduler().runTask(plugin, () -> {
                player.sendMessage(ChatColor.RED + "Cancelled.");
                if (isNameInput(type)) {
                    openNames(player);
                } else {
                    open(player);
                }
            });
            return;
        }

        awaiting.remove(player.getUniqueId());
        final String value = msg;
        Bukkit.getScheduler().runTask(plugin, () -> {
            KothManager km = plugin.getKothManager();
            if (isNameInput(type)) {
                if (!applyDisplayName(player, km, type, value)) {
                    awaiting.put(player.getUniqueId(), type);
                    return;
                }
                openNames(player);
                return;
            }
            switch (type) {
                case TITLE:
                    km.setStartAnnounceTitle(value);
                    player.sendMessage(ChatColor.GREEN + "Title saved.");
                    break;
                case SUBTITLE:
                    km.setStartAnnounceSubtitle(value);
                    player.sendMessage(ChatColor.GREEN + "Subtitle saved.");
                    break;
                case COORDS_LINE:
                    km.setStartAnnounceCoordsLine(value);
                    player.sendMessage(ChatColor.GREEN + "Coordinates line saved.");
                    break;
                default:
                    break;
            }
            open(player);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        awaiting.remove(e.getPlayer().getUniqueId());
    }

    private static boolean isNameInput(AwaitingInput type) {
        return type == AwaitingInput.NAME_SNOW
                || type == AwaitingInput.NAME_END
                || type == AwaitingInput.NAME_DINOSAUR
                || type == AwaitingInput.NAME_MESA
                || type == AwaitingInput.NAME_CITADEL;
    }

    private boolean applyDisplayName(Player player, KothManager km, AwaitingInput type, String value) {
        boolean reset = value.equalsIgnoreCase("reset")
                || value.equalsIgnoreCase("clear")
                || value.equalsIgnoreCase("default");
        String stored = reset ? "" : value;
        if (!reset) {
            String stripped = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', stored));
            if (stripped == null || stripped.trim().isEmpty()) {
                player.sendMessage(ChatColor.RED + "That name is empty after color codes. Try again, or type cancel.");
                player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                return false;
            }
            if (stripped.length() > DISPLAY_NAME_MAX_STRIPPED) {
                player.sendMessage(ChatColor.RED + "Keep it to " + DISPLAY_NAME_MAX_STRIPPED
                        + " characters (without color codes).");
                player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                return false;
            }
        }
        switch (type) {
            case NAME_SNOW:
                km.setDisplayNameForHill(KothHill.SNOW, stored);
                break;
            case NAME_END:
                km.setDisplayNameForHill(KothHill.END, stored);
                break;
            case NAME_DINOSAUR:
                km.setDisplayNameForHill(KothHill.DINOSAUR, stored);
                break;
            case NAME_MESA:
                km.setDisplayNameForHill(KothHill.MESA, stored);
                break;
            case NAME_CITADEL:
                km.setCitadelDisplayName(stored);
                break;
            default:
                return false;
        }
        String shown;
        if (type == AwaitingInput.NAME_CITADEL) shown = km.getCitadelDisplayName();
        else if (type == AwaitingInput.NAME_END) shown = km.getDisplayNameForHill(KothHill.END);
        else if (type == AwaitingInput.NAME_DINOSAUR) shown = km.getDisplayNameForHill(KothHill.DINOSAUR);
        else if (type == AwaitingInput.NAME_MESA) shown = km.getDisplayNameForHill(KothHill.MESA);
        else shown = km.getDisplayNameForHill(KothHill.SNOW);
        player.sendMessage(ChatColor.GREEN + "Name saved: " + ChatColor.RESET + shown);
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.4f, 1.4f);
        return true;
    }

    private void listRegions(Player p) {
        List<String> ids = KothRegionUtil.listRegionIdsAt(p.getLocation());
        p.sendMessage(ChatColor.GOLD + "WorldGuard at your feet:");
        if (ids.isEmpty()) {
            p.sendMessage(ChatColor.GRAY + "  (none except possibly __global__)");
        } else {
            for (int i = 0; i < ids.size(); i++) {
                p.sendMessage(ChatColor.GRAY + "  " + ChatColor.WHITE + "#" + (i + 1) + " " + ids.get(i));
            }
        }
        p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.2f);
    }

    private void listSpawns(Player p, KothManager km) {
        List<org.bukkit.Location> citadelPts = km.getCitadelSpawnPoints();
        p.sendMessage(ChatColor.GOLD + "Citadel menu TP spawns (" + citadelPts.size() + "):");
        for (int i = 0; i < citadelPts.size(); i++) {
            org.bukkit.Location l = citadelPts.get(i);
            p.sendMessage(ChatColor.GRAY + "  #" + (i + 1) + " " + ChatColor.WHITE + l.getWorld().getName()
                    + " " + Math.round(l.getX()) + " " + Math.round(l.getY()) + " " + Math.round(l.getZ()));
        }
        if (citadelPts.isEmpty()) {
            p.sendMessage(ChatColor.DARK_GRAY + "  Use emerald in this menu or /koth setcitadelspawn add");
        }
        List<org.bukkit.Location> dinoPts = km.getDinosaurSpawnPoints();
        p.sendMessage(ChatColor.DARK_GREEN + "Dinosaur KoTH menu TP spawns (" + dinoPts.size() + "):");
        for (int i = 0; i < dinoPts.size(); i++) {
            org.bukkit.Location l = dinoPts.get(i);
            p.sendMessage(ChatColor.GRAY + "  #" + (i + 1) + " " + ChatColor.WHITE + l.getWorld().getName()
                    + " " + Math.round(l.getX()) + " " + Math.round(l.getY()) + " " + Math.round(l.getZ()));
        }
        if (dinoPts.isEmpty()) {
            p.sendMessage(ChatColor.DARK_GRAY + "  Use slime ball in this menu or /koth setdinosaurspawn add");
        }
        List<org.bukkit.Location> mesaPts = km.getMesaSpawnPoints();
        p.sendMessage(ChatColor.RED + "Mesa KoTH menu TP spawns (" + mesaPts.size() + "):");
        for (int i = 0; i < mesaPts.size(); i++) {
            org.bukkit.Location l = mesaPts.get(i);
            p.sendMessage(ChatColor.GRAY + "  #" + (i + 1) + " " + ChatColor.WHITE + l.getWorld().getName()
                    + " " + Math.round(l.getX()) + " " + Math.round(l.getY()) + " " + Math.round(l.getZ()));
        }
        if (mesaPts.isEmpty()) {
            p.sendMessage(ChatColor.DARK_GRAY + "  Use slime ball in this menu or /koth setmesaspawn add");
        }
        p.playSound(p.getLocation(), Sound.CLICK, 0.5f, 1.2f);
    }
}
