package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.SeasonArchiveManager;
import gg.theapex.core.managers.SeasonResetManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Season finale control panel: LMS → archive + wipe.
 * Opened by {@code /apexcore seasonend} / {@code /apexcore seasonreset}.
 */
public final class SeasonFinaleGUI implements Listener {

    public static final String TITLE = color("&8» &6&lSEASON FINALE &8«");

    private static final int SLOT_STATUS = 4;
    private static final int SLOT_LMS = 20;
    private static final int SLOT_ARCHIVE = 24;
    private static final int SLOT_MANAGE = 31;
    private static final int SLOT_REFRESH = 49;

    private final ApexCore plugin;

    public SeasonFinaleGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static class Holder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(new Holder(), 45, TITLE);
        fillFrame(inv);

        SeasonArchiveManager archive = plugin.getSeasonArchiveManager();
        int season = archive != null ? archive.currentSeasonNumber()
                : plugin.getConfig().getInt("season.number", 1);
        String mapId = plugin.getConfig().getString("reclaim.map-id", "map-1");
        String nextMap = SeasonResetManager.bumpReclaimMapId(mapId);
        boolean lmsLive = archive != null && archive.isLmsLive();
        boolean lmsDone = archive != null && archive.isLmsCompleted();
        String winner = archive != null ? archive.getLmsWinnerName() : null;
        String endDate = plugin.getConfig().getString("season.map-end-date", "?");
        String endLabel = plugin.getConfig().getString("season.map-end-label", "?");

        List<String> statusLore = new ArrayList<String>();
        statusLore.add("&7Current season: &e" + season);
        statusLore.add("&7Reclaim map: &f" + mapId + " &7→ &a" + nextMap);
        statusLore.add("&7After wipe: Season &a" + (season + 1));
        statusLore.add("");
        statusLore.add("&7End date: &f" + endDate);
        statusLore.add("&7End label: &f" + endLabel);
        statusLore.add("");
        if (lmsLive) {
            statusLore.add("&aLMS: IN PROGRESS");
        } else if (lmsDone) {
            statusLore.add("&aLMS: DONE" + (winner != null ? " &8— &f" + winner : ""));
        } else {
            statusLore.add("&cLMS: not finished this session");
        }
        inv.setItem(SLOT_STATUS, item(Material.BOOK, "&6&lSeason " + season, statusLore.toArray(new String[0])));

        List<String> lmsLore = new ArrayList<String>();
        lmsLore.add("&7Stand in the LMS arena center.");
        lmsLore.add("&7Everyone teleports to &fyou&7.");
        lmsLore.add("&7No map name required.");
        lmsLore.add("");
        if (lmsLive) {
            lmsLore.add("&eAlready running — wait for a winner.");
        } else if (lmsDone) {
            lmsLore.add("&aCompleted" + (winner != null ? ": &f" + winner : ""));
            lmsLore.add("&7Click to start another LMS.");
        } else {
            lmsLore.add("&eClick to start LMS countdown");
        }
        inv.setItem(SLOT_LMS, item(Material.DIAMOND_SWORD, "&e&l① Start LMS", lmsLore.toArray(new String[0])));

        List<String> wipeLore = new ArrayList<String>();
        wipeLore.add("&7Seals Season &f" + season + " &7into Mongo");
        wipeLore.add("&fseason_archives &7(website data),");
        wipeLore.add("&7then wipes players/clans.");
        wipeLore.add("");
        wipeLore.add("&7Next: Season &a" + (season + 1) + " &8| &amap " + nextMap);
        wipeLore.add("");
        if (lmsLive) {
            wipeLore.add("&cBlocked while LMS is live.");
        } else {
            wipeLore.add("&c&lSHIFT-CLICK &7to archive + wipe");
            if (!lmsDone) {
                wipeLore.add("&eLMS not done — still allowed.");
            }
        }
        inv.setItem(SLOT_ARCHIVE, item(Material.TNT, "&c&l② Archive + Reset", wipeLore.toArray(new String[0])));

        inv.setItem(SLOT_MANAGE, item(Material.REDSTONE_COMPARATOR, "&6&lConfig Manager",
                "&7Edit season dates, LMS timings,",
                "&7reclaim map-id, starting balance",
                "&7without touching config.yml.",
                "",
                "&eClick to open /apexcore manage"));

        inv.setItem(SLOT_REFRESH, item(Material.EMERALD, "&a&lRefresh",
                "&7Reload this panel."));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!(e.getInventory().getHolder() instanceof Holder)) return;

        e.setCancelled(true);
        if (e.getClickedInventory() == null || e.getCurrentItem() == null) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        Player player = (Player) e.getWhoClicked();
        if (!player.hasPermission("apex.admin")) {
            player.closeInventory();
            return;
        }

        int slot = e.getRawSlot();
        SeasonArchiveManager archive = plugin.getSeasonArchiveManager();

        if (slot == SLOT_REFRESH || slot == SLOT_STATUS) {
            open(player);
            return;
        }

        if (slot == SLOT_MANAGE) {
            player.closeInventory();
            if (plugin.getApexManageGUI() != null) {
                plugin.getApexManageGUI().openMain(player);
            }
            return;
        }

        if (slot == SLOT_LMS) {
            if (archive == null) {
                player.sendMessage(ChatUtil.color("&cSeason archive manager unavailable."));
                return;
            }
            if (archive.isLmsLive()) {
                player.sendMessage(ChatUtil.color("&cLMS is already running."));
                player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            player.closeInventory();
            String err = archive.startHostLms(player);
            if (err != null) {
                player.sendMessage(ChatUtil.color("&c&l! &7" + err));
                player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            } else {
                player.sendMessage(ChatUtil.color("&6&lSEASON FINALE &8» &aLMS countdown started."));
                player.sendMessage(ChatUtil.color("&7Arena center = &fyour location&7."));
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
            }
            return;
        }

        if (slot == SLOT_ARCHIVE) {
            if (archive == null) {
                player.sendMessage(ChatUtil.color("&cSeason archive manager unavailable."));
                return;
            }
            if (archive.isLmsLive()) {
                player.sendMessage(ChatUtil.color("&cLMS is still running — finish it first."));
                player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            if (!e.isShiftClick()) {
                player.sendMessage(ChatUtil.color("&cShift-click to confirm archive + wipe."));
                player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.8f);
                return;
            }
            player.closeInventory();
            archive.executeArchiveAndReset(player);
            return;
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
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
}
