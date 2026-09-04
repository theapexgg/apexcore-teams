package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.*;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class EventAdminGUI implements Listener {

    private final ApexCore plugin;
    private final EventManager manager;
    private final Map<UUID, EventConfigSession> sessions = new HashMap<>();

    public EventAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getEventManager();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player) { openMain(player); }

    public void openMain(Player player) {
        Inventory inv = Bukkit.createInventory(null, 45, ChatUtil.color("&8» &fEvent Control Panel"));
        drawBorder(inv);

        if (manager.getCurrentEvent() != null) {
            GameEvent current = manager.getCurrentEvent();
            boolean isRunning = manager.isEventRunning();
            boolean isLms = current instanceof LMSEvent;
            String statusColor = isRunning ? "&a" : "&6";
            String statusText = isRunning ? "LIVE" : (isLms ? "COUNTDOWN" : "STARTING");

            inv.setItem(13, createItem(Material.WATCH, isLms ? "&6&lLMS STATUS" : "&6&lMINIGAME STATUS", true,
                    "&7Mode: &f" + current.getName(),
                    "&7Status: " + statusColor + statusText,
                    "&7Players: &e" + manager.getPlayers().size(),
                    "",
                    isLms ? "&7Server-wide Last Man Standing." : "&8Match control options active."));

            if (!isRunning && !isLms) {
                inv.setItem(29, createItem(Material.EMERALD, "&a&lFORCE START", false, "&7Skip wait timer.", "", "&e» Click to start"));
            } else if (isRunning) {
                inv.setItem(29, createItem(Material.BARRIER, "&c&lMATCH ACTIVE", false, "&7Match is running."));
            } else {
                inv.setItem(29, createItem(Material.BARRIER, "&6&lCOUNTDOWN", false, "&7LMS starts automatically."));
            }
            if (!isLms) {
                inv.setItem(31, createItem(Material.BEACON, "&b&lRE-BROADCAST", false, "&7Announce event again.", "", "&e» Click to broadcast"));
            }
            inv.setItem(33, createItem(Material.TNT, "&c&lTERMINATE", false, "&7Shutdown match.", "", "&4&l» Shift-Click to Stop"));

        } else {
            inv.setItem(19, createItem(Material.DIAMOND_SWORD, "&6&lTDM", true, "&8Team Deathmatch", "", "&7Team battles.", "", "&e» Click to config"));
            inv.setItem(20, createItem(Material.IRON_SWORD, "&6&lFFA", true, "&8Free For All", "", "&7Solo combat.", "", "&e» Click to config"));
            inv.setItem(21, createItem(Material.LEASH, "&6&lSUMO", true, "&8Sumo Tournament", "", "&71v1 Knockout Bracket.", "", "&e» Click to config"));
            inv.setItem(22, createItem(Material.DIAMOND_SPADE, "&b&lSPLEEF", true, "&8Spleef Arena", "", "&7Break blocks to win.", "", "&e» Click to config"));
            inv.setItem(23, createItem(Material.BOW, "&c&lOITC", true, "&8One In The Chamber", "", "&7One shot bow kills.", "&7Configurable limits.", "", "&e» Click to config"));
            inv.setItem(24, createItem(Material.WOOL, "&d&lBLOCK PARTY", true, (short) 6, "&8Color matching", "", "&7Stand on the right color.", "", "&e» Click to config"));
            inv.setItem(25, createItem(Material.GOLD_SWORD, "&6&lLMS", true, "&8Last Man Standing", "", "&7Server-wide warzone event.", "&7All online &8| &7own gear &8| &7real drops", "", "&e» Click to start"));
            inv.setItem(28, createItem(Material.NETHER_STAR, "&6&lRELIC", true, "&8Keep-away", "", "&7Hold the Relic to score.", "", "&e» Click to config"));
            inv.setItem(29, createItem(Material.CHEST, "&6&lHUNGER GAMES", true, "&8Loot last standing", "", "&7Chests, shrinking circle.", "", "&e» Click to config"));
            inv.setItem(30, createItem(Material.BANNER, "&c&lRED ROVER", true, "&8Captain draft", "", "&7Two captains pick teams.", "&7Then RED vs BLUE.", "", "&e» Click to config"));
        }

        boolean autoOn = manager.isAutoScheduleEnabled();
        int interval = manager.getAutoScheduleInterval();

        inv.setItem(40, createItem(Material.WATCH, "&e&lAUTO SCHEDULER", true,
                "&7Status: " + (autoOn ? "&a&lENABLED" : "&c&lDISABLED"),
                "&7Interval: &f" + interval + " Minutes",
                "",
                "&7Automatically hosts random",
                "&7events from valid arenas.",
                "",
                "&6L-Click &7to Toggle ON/OFF",
                "&6R-Click &7to Cycle Interval"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public void openConfig(Player player, String type) {
        if (sessions.containsKey(player.getUniqueId())) {
            EventConfigSession oldSession = sessions.get(player.getUniqueId());
            if (!oldSession.type.equalsIgnoreCase(type)) {
                sessions.remove(player.getUniqueId());
            }
        }

        EventConfigSession session = sessions.computeIfAbsent(player.getUniqueId(), k -> new EventConfigSession(type));
        session.type = type;

        session.availableMaps = manager.getMaps(type);
        if (session.availableMaps.isEmpty()) session.availableMaps.add("Default");
        if (!session.availableMaps.contains(session.map)) session.map = session.availableMaps.get(0);

        if (type.equalsIgnoreCase("SUMO")) {
            session.min = 2;
            session.max = 2;
        } else if (type.equalsIgnoreCase("REDROVER") && session.max == -1) {
            session.min = plugin.getConfig().getInt("events.redrover.min_players", 3);
            session.max = plugin.getConfig().getInt("events.redrover.max_players", 100);
        } else if (session.max == -1) {
            String key = "events." + type.toLowerCase();
            session.min = plugin.getConfig().getInt(key + ".min_players", 2);
            session.max = plugin.getConfig().getInt(key + ".max_players", 100);
        }

        session.targetKills = plugin.getConfig().getInt("events.oitc.target_kills", 30);
        updateConfigInv(player, session);
    }

    private void updateConfigInv(Player player, EventConfigSession session) {
        Inventory inv = Bukkit.createInventory(null, 54, ChatUtil.color("&8» &0Configure: " + session.type));
        drawBorder(inv);

        inv.setItem(4, createItem(Material.BOOK_AND_QUILL, "&6&l" + session.type + " SETUP", true, "&7Configure match parameters."));

        inv.setItem(20, createItem(Material.EMPTY_MAP, "&e&lMap Select", false, "&7Selected: &f" + session.map, "", "&6L-Click &7Next", "&6R-Click &7Prev"));

        if (session.type.equalsIgnoreCase("LMS")) {
            int warning = plugin.getConfig().getInt("events.lms.warning-seconds", 60);
            inv.setItem(22, createItem(Material.WATCH, "&e&lWarning Countdown", false, "&7All online players teleported", "&7with their own gear after &f" + warning + "s", "", "&7Edit in &fconfig.yml"));
            inv.setItem(40, createItem(Material.STAINED_CLAY, "&6&lSTART SERVER LMS", false, (short) 1, "&7Centered on &fyou&7 — no map needed.", "&7Pull in all online players.", "&7Death drops inventory.", "", "&c» Click to begin countdown"));
        } else if (session.type.equalsIgnoreCase("SUMO")) {
            inv.setItem(22, createItem(Material.SIGN, "&e&lMin Players", false, "&7Required: &f" + session.min, "", "&6L-Click &7+2 | &6R-Click &7-2"));
            inv.setItem(24, createItem(Material.SKULL_ITEM, "&e&lMax Players", false, (short)3, "&7Limit: &f" + session.max, "", "&6L-Click &7+2 | &6R-Click &7-2"));
        } else {
            inv.setItem(22, createItem(Material.SIGN, "&e&lMin Players", false, "&7Required: &f" + session.min, "", "&6L-Click &7+1 | &6R-Click &7-1"));
            inv.setItem(24, createItem(Material.SKULL_ITEM, "&e&lMax Players", false, (short)3, "&7Limit: &f" + session.max, "", "&6L-Click &7+5 | &6R-Click &7-5", "&eShift-Click &7+/- 10"));

            if (session.type.equalsIgnoreCase("OITC")) {
                inv.setItem(31, createItem(Material.ARROW, "&e&lTarget Kills", false, "&7Required: &f" + session.targetKills, "", "&6L-Click &7+5 | &6R-Click &7-5"));
            }

            inv.setItem(40, createItem(Material.STAINED_CLAY, "&a&lHOST MATCH", false, (short)13, "&7Open lobby."));
        }

        inv.setItem(49, createItem(Material.ARROW, "&c&lBACK", false));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.2f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView() == null || e.getInventory() == null) return;
        Player p = (Player) e.getWhoClicked();
        String title = e.getInventory().getTitle();
        if (title == null) return;

        boolean isMain = title.equals(ChatUtil.color("&8» &fEvent Control Panel"));
        boolean isConfig = title.startsWith(ChatUtil.color("&8» &0Configure:"));
        if (!isMain && !isConfig) return;

        e.setCancelled(true);
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;

        if (isMain) {
            Material type = e.getCurrentItem().getType();
            int slot = e.getSlot();

            if (type == Material.DIAMOND_SWORD) openConfig(p, "TDM");
            else if (type == Material.IRON_SWORD) openConfig(p, "FFA");
            else if (type == Material.LEASH) openConfig(p, "SUMO");
            else if (type == Material.DIAMOND_SPADE) openConfig(p, "SPLEEF");
            else if (type == Material.BOW) openConfig(p, "OITC");
            else if (type == Material.WOOL) openConfig(p, "BLOCKPARTY");
            else if (type == Material.GOLD_SWORD) openConfig(p, "LMS");
            else if (type == Material.NETHER_STAR) openConfig(p, "RELIC");
            else if (type == Material.CHEST) openConfig(p, "HUNGERGAMES");
            else if (type == Material.BANNER) openConfig(p, "REDROVER");
            else if (type == Material.TNT && e.isShiftClick()) { manager.endEvent("Terminated by Admin"); p.closeInventory(); }
            else if (type == Material.EMERALD && slot == 29) { plugin.getQueueManager().forceStart(); p.closeInventory(); }
            else if (type == Material.BEACON && slot == 31 && !(manager.getCurrentEvent() instanceof LMSEvent)) {
                manager.broadcastJoinMessage(); p.closeInventory();
            } else if (type == Material.WATCH && slot == 40) {
                if (e.isLeftClick()) {
                    manager.toggleAutoScheduler();
                    p.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Auto Scheduler " + (manager.isAutoScheduleEnabled() ? "&aENABLED" : "&cDISABLED")));
                } else if (e.isRightClick()) {
                    manager.cycleScheduleInterval();
                    p.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Auto Scheduler interval set to &e" + manager.getAutoScheduleInterval() + " minutes."));
                }
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1.5f);
                openMain(p);
            }
        }
        else if (isConfig) {
            EventConfigSession session = sessions.get(p.getUniqueId());
            if (session == null) { openMain(p); return; }

            int slot = e.getSlot();
            if (slot == 20) {
                int idx = session.availableMaps.indexOf(session.map);
                idx = e.isLeftClick() ? (idx + 1) % session.availableMaps.size() : (idx - 1 + session.availableMaps.size()) % session.availableMaps.size();
                session.map = session.availableMaps.get(idx);
                updateConfigInv(p, session);
            }
            else if (slot == 22) {
                int change = session.type.equalsIgnoreCase("SUMO") ? 2 : 1;
                if (e.isRightClick()) change = -change;
                session.min = Math.max(2, Math.min(session.max, session.min + change));
                if (session.type.equalsIgnoreCase("SUMO") && session.min % 2 != 0) session.min++;
                updateConfigInv(p, session);
            }
            else if (slot == 24) {
                int change = session.type.equalsIgnoreCase("SUMO") ? 2 : 5;
                if (e.isShiftClick()) change = 10;
                if (e.isRightClick()) change = -change;
                session.max = Math.max(session.min, session.max + change);
                if (session.type.equalsIgnoreCase("SUMO") && session.max % 2 != 0) session.max++;
                updateConfigInv(p, session);
            }
            else if (slot == 31 && session.type.equalsIgnoreCase("OITC")) {
                int change = 5;
                if (e.isRightClick()) change = -change;
                session.targetKills = Math.max(5, session.targetKills + change);
                updateConfigInv(p, session);
            }
            else if (slot == 40) {
                if (session.type.equalsIgnoreCase("LMS")) {
                    String err = manager.startServerLmsAtHost(p);
                    if (err != null) {
                        p.sendMessage(ChatUtil.color("&c&l! &7" + err));
                        p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    } else {
                        p.sendMessage(ChatUtil.color("&6&lAPEX &8» &fLMS countdown started &7(centered on you)."));
                        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
                    }
                    p.closeInventory();
                    return;
                }

                GameEvent event;
                String msg;

                if (session.type.equalsIgnoreCase("TDM")) {
                    event = new TDMEvent(plugin, manager, session.map);
                    msg = "&6&lAPEX &8» &fTeam Deathmatch initialized.";
                } else if (session.type.equalsIgnoreCase("FFA")) {
                    event = new FFAEvent(plugin, manager, session.map);
                    msg = "&6&lAPEX &8» &fFree For All initialized.";
                } else if (session.type.equalsIgnoreCase("SPLEEF")) {
                    event = new SpleefEvent(plugin, manager, session.map);
                    msg = "&6&lAPEX &8» &fSpleef initialized.";
                } else if (session.type.equalsIgnoreCase("BLOCKPARTY")) {
                    event = new BlockPartyEvent(plugin, manager, session.map);
                    msg = "&6&lAPEX &8» &fBlock Party initialized.";
                } else if (session.type.equalsIgnoreCase("OITC")) {
                    event = new OITCEvent(plugin, manager, session.map, session.targetKills);
                    msg = "&6&lAPEX &8» &fOne In The Chamber initialized.";
                } else if (session.type.equalsIgnoreCase("RELIC")) {
                    event = new RelicEvent(plugin, manager, session.map);
                    msg = "&6&lAPEX &8» &fRelic initialized.";
                } else if (session.type.equalsIgnoreCase("HUNGERGAMES")) {
                    event = new HungerGamesEvent(plugin, manager, session.map);
                    msg = "&6&lAPEX &8» &fHunger Games initialized.";
                } else if (session.type.equalsIgnoreCase("REDROVER")) {
                    event = new RedRoverEvent(plugin, manager, session.map);
                    msg = "&6&lAPEX &8» &fRed Rover initialized.";
                } else {
                    event = new SumoEvent(plugin, manager, session.map);
                    msg = "&6&lAPEX &8» &fSumo Tournament initialized.";
                }

                event.setMinPlayers(session.min);
                event.setMaxPlayers(session.max);
                manager.hostEvent(event);
                p.sendMessage(ChatUtil.color(msg));
                p.closeInventory();
            }
            else if (slot == 49) openMain(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null) return;
        String title = e.getView().getTitle();
        if (title == null) return;
        boolean isMain = title.equals(ChatUtil.color("&8» &fEvent Control Panel"));
        boolean isConfig = title.startsWith(ChatUtil.color("&8» &0Configure:"));
        if (!isMain && !isConfig) return;

        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private void drawBorder(Inventory inv) {
        ItemStack dark = createItem(Material.STAINED_GLASS_PANE, " ", false, (short) 15);
        for (int i = 0; i < inv.getSize(); i++) {
            if (i < 9 || i >= inv.getSize() - 9 || i % 9 == 0 || i % 9 == 8) {
                if (i != 40) inv.setItem(i, dark);
            }
        }
    }

    private ItemStack createItem(Material mat, String name, boolean glowing, String... lore) { return createItem(mat, name, glowing, (short) 0, lore); }
    private ItemStack createItem(Material mat, String name, boolean glowing, short data, String... lore) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> l = new ArrayList<>();
        if (lore != null) for (String s : lore) l.add(ChatUtil.color(s));
        meta.setLore(l);
        if (glowing) meta.addEnchant(Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private static class EventConfigSession {
        String type; String map = "Default"; int min = 2; int max = -1; int targetKills = 30; List<String> availableMaps = new ArrayList<>();
        public EventConfigSession(String type) { this.type = type; }
    }
}