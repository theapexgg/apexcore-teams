package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * In-game config editor for common season / LMS / economy / reclaim keys.
 * Opened by {@code /apexcore manage}.
 */
public final class ApexManageGUI implements Listener {

    public static final String MAIN_TITLE = color("&8» &6&lAPEX MANAGE &8«");
    public static final String SEASON_TITLE = color("&8» &e&lSEASON CONFIG &8«");
    public static final String LMS_TITLE = color("&8» &6&lLMS CONFIG &8«");
    public static final String ECO_TITLE = color("&8» &a&lECONOMY CONFIG &8«");
    public static final String RECLAIM_TITLE = color("&8» &b&lRECLAIM CONFIG &8«");

    private enum ChatField {
        MAP_END_DATE,
        MAP_END_LABEL,
        RECLAIM_MAP_ID
    }

    private final ApexCore plugin;
    private final Map<UUID, ChatField> awaiting = new HashMap<UUID, ChatField>();

    public ApexManageGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static class MainHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class SeasonHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class LmsHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class EconomyHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class ReclaimHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public void openMain(Player player) {
        Inventory inv = Bukkit.createInventory(new MainHolder(), 45, MAIN_TITLE);
        fillFrame(inv);

        inv.setItem(4, item(Material.BOOK, "&6&lApex Config Manager",
                "&7Edit live config.yml values",
                "&7without opening the file.",
                "",
                "&7Changes save immediately."));

        inv.setItem(19, item(Material.WATCH, "&e&lSeason",
                "&7number, map-end-date, label",
                "&7Current: &fSeason " + cfgInt("season.number", 1),
                "",
                "&eClick to edit"));

        inv.setItem(21, item(Material.DIAMOND_SWORD, "&6&lLMS",
                "&7countdown, border, host scatter",
                "&7Warning: &f" + cfgInt("events.lms.warning-seconds", 120) + "s",
                "",
                "&eClick to edit"));

        inv.setItem(23, item(Material.GOLD_INGOT, "&a&lEconomy",
                "&7starting balances",
                "&7Reset bal: &a$" + formatMoney(cfgDouble("economy.season-reset-starting-balance", 150.0)),
                "",
                "&eClick to edit"));

        inv.setItem(25, item(Material.CHEST, "&b&lReclaim",
                "&7map-id + enabled toggle",
                "&7Map: &f" + cfgString("reclaim.map-id", "map-1"),
                "",
                "&eClick to edit"));

        inv.setItem(31, item(Material.TNT, "&c&lSeason Finale",
                "&7LMS → archive → wipe panel",
                "",
                "&eClick to open"));

        inv.setItem(40, item(Material.REDSTONE, "&c&lReload config.yml",
                "&7Re-read from disk.",
                "&7Overwrites unsaved in-memory",
                "&7edits if the file changed.",
                "",
                "&eClick to reload"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    public void openSeason(Player player) {
        Inventory inv = Bukkit.createInventory(new SeasonHolder(), 45, SEASON_TITLE);
        fillFrame(inv);

        int season = cfgInt("season.number", 1);
        inv.setItem(4, item(Material.BOOK, "&e&lSeason Settings",
                "&7Season number auto-bumps on wipe.",
                "&7Dates are for placeholders / website."));

        inv.setItem(20, intItem(Material.NETHER_STAR, "&e&lSeason Number",
                "season.number", season, 1, 1, 5));

        inv.setItem(22, item(Material.PAPER, "&e&lMap End Date",
                "&7Current: &f" + cfgString("season.map-end-date", ""),
                "",
                "&7Example: &f2026-09-01",
                "&eClick &7→ type in chat"));

        inv.setItem(24, item(Material.NAME_TAG, "&e&lMap End Label",
                "&7Current: &f" + cfgString("season.map-end-label", ""),
                "",
                "&7Example: &f1st September",
                "&eClick &7→ type in chat"));

        inv.setItem(36, backItem());
        inv.setItem(40, item(Material.TNT, "&c&lOpen Season Finale",
                "&7LMS + archive + wipe",
                "",
                "&eClick"));

        player.openInventory(inv);
    }

    public void openLms(Player player) {
        Inventory inv = Bukkit.createInventory(new LmsHolder(), 54, LMS_TITLE);
        fillFrame(inv);

        inv.setItem(4, item(Material.BOOK, "&6&lLMS Settings",
                "&7Used by season-finale LMS",
                "&7and /event lms start."));

        inv.setItem(19, intItem(Material.WATCH, "&e&lWarning Seconds",
                "events.lms.warning-seconds", cfgInt("events.lms.warning-seconds", 120), 5, 10, 30));
        inv.setItem(20, intItem(Material.WATCH, "&e&lTime Limit (s)",
                "events.lms.time-limit-seconds", cfgInt("events.lms.time-limit-seconds", 1800), 30, 60, 300));
        inv.setItem(21, intItem(Material.COMPASS, "&e&lStart Radius",
                "events.lms.start-radius", cfgInt("events.lms.start-radius", 150), 5, 10, 25));
        inv.setItem(22, intItem(Material.COMPASS, "&e&lFinal Radius",
                "events.lms.final-radius", cfgInt("events.lms.final-radius", 15), 1, 5, 10));
        inv.setItem(23, doubleItem(Material.ENDER_PEARL, "&e&lHost Scatter Radius",
                "events.lms.host-scatter-radius", cfgDouble("events.lms.host-scatter-radius", 8.0), 0.5, 1.0, 2.0));
        inv.setItem(24, intItem(Material.ARMOR_STAND, "&e&lHost Spawn Points",
                "events.lms.host-spawn-points", cfgInt("events.lms.host-spawn-points", 12), 1, 2, 4));
        inv.setItem(25, intItem(Material.IRON_FENCE, "&e&lShrink Delay (s)",
                "events.lms.shrink.delay-seconds", cfgInt("events.lms.shrink.delay-seconds", 900), 10, 30, 60));
        inv.setItem(28, intItem(Material.IRON_FENCE, "&e&lShrink Interval (s)",
                "events.lms.shrink.interval-seconds", cfgInt("events.lms.shrink.interval-seconds", 60), 5, 10, 30));
        inv.setItem(29, intItem(Material.IRON_FENCE, "&e&lRadius Step",
                "events.lms.shrink.radius-step", cfgInt("events.lms.shrink.radius-step", 10), 1, 2, 5));

        inv.setItem(45, backItem());
        player.openInventory(inv);
    }

    public void openEconomy(Player player) {
        Inventory inv = Bukkit.createInventory(new EconomyHolder(), 45, ECO_TITLE);
        fillFrame(inv);

        inv.setItem(4, item(Material.BOOK, "&a&lEconomy Settings",
                "&7Balances applied on season wipe",
                "&7and first-join defaults."));

        inv.setItem(21, doubleItem(Material.GOLD_INGOT, "&a&lSeason Reset Balance",
                "economy.season-reset-starting-balance",
                cfgDouble("economy.season-reset-starting-balance", 150.0),
                10.0, 50.0, 100.0));
        inv.setItem(23, doubleItem(Material.EMERALD, "&a&lInitial Balance",
                "economy.initial-balance",
                cfgDouble("economy.initial-balance", 150.0),
                10.0, 50.0, 100.0));

        inv.setItem(36, backItem());
        player.openInventory(inv);
    }

    public void openReclaim(Player player) {
        Inventory inv = Bukkit.createInventory(new ReclaimHolder(), 45, RECLAIM_TITLE);
        fillFrame(inv);

        boolean enabled = plugin.getConfig().getBoolean("reclaim.enabled", true);
        inv.setItem(4, item(Material.BOOK, "&b&lReclaim Settings",
                "&7map-id bumps automatically on wipe.",
                "&7Ranks reclaim once per map-id."));

        inv.setItem(21, item(enabled ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                enabled ? "&a&lReclaim Enabled" : "&c&lReclaim Disabled",
                "&7Current: " + (enabled ? "&aON" : "&cOFF"),
                "",
                "&eClick to toggle"));

        inv.setItem(23, item(Material.NAME_TAG, "&b&lReclaim Map ID",
                "&7Current: &f" + cfgString("reclaim.map-id", "map-1"),
                "",
                "&7Example: &fmap-2",
                "&eClick &7→ type in chat"));

        inv.setItem(36, backItem());
        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = e.getInventory().getHolder();
        if (!isOurs(holder)) return;

        e.setCancelled(true);
        if (e.getClickedInventory() == null || e.getCurrentItem() == null) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        Player player = (Player) e.getWhoClicked();
        if (!player.hasPermission("apex.admin")) {
            player.closeInventory();
            return;
        }

        int slot = e.getRawSlot();
        ClickType click = e.getClick();

        if (holder instanceof MainHolder) {
            handleMain(player, slot);
            return;
        }
        if (holder instanceof SeasonHolder) {
            handleSeason(player, slot, click);
            return;
        }
        if (holder instanceof LmsHolder) {
            handleLms(player, slot, click);
            return;
        }
        if (holder instanceof EconomyHolder) {
            handleEconomy(player, slot, click);
            return;
        }
        if (holder instanceof ReclaimHolder) {
            handleReclaim(player, slot);
        }
    }

    private void handleMain(Player player, int slot) {
        if (slot == 19) {
            openSeason(player);
        } else if (slot == 21) {
            openLms(player);
        } else if (slot == 23) {
            openEconomy(player);
        } else if (slot == 25) {
            openReclaim(player);
        } else if (slot == 31) {
            player.closeInventory();
            if (plugin.getSeasonFinaleGUI() != null) {
                plugin.getSeasonFinaleGUI().open(player);
            }
        } else if (slot == 40) {
            plugin.reloadConfig();
            player.sendMessage(ChatUtil.color("&aReloaded config.yml from disk."));
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.4f);
            openMain(player);
        }
    }

    private void handleSeason(Player player, int slot, ClickType click) {
        if (slot == 36) {
            openMain(player);
            return;
        }
        if (slot == 40) {
            player.closeInventory();
            if (plugin.getSeasonFinaleGUI() != null) {
                plugin.getSeasonFinaleGUI().open(player);
            }
            return;
        }
        if (slot == 20) {
            adjustInt(player, "season.number", deltaFromClickType(click), 1, 999);
            openSeason(player);
            return;
        }
        if (slot == 22) {
            beginChat(player, ChatField.MAP_END_DATE,
                    "&7Type the new &fmap-end-date&7 (e.g. &f2026-09-01&7)",
                    "&7or &fcancel");
            return;
        }
        if (slot == 24) {
            beginChat(player, ChatField.MAP_END_LABEL,
                    "&7Type the new &fmap-end-label&7 (e.g. &f1st September&7)",
                    "&7or &fcancel");
        }
    }

    private void handleLms(Player player, int slot, ClickType click) {
        if (slot == 45) {
            openMain(player);
            return;
        }
        int d = deltaFromClickType(click);
        double dd = doubleDeltaFromClick(click);

        if (slot == 19) {
            adjustInt(player, "events.lms.warning-seconds", d * 5, 5, 3600);
        } else if (slot == 20) {
            adjustInt(player, "events.lms.time-limit-seconds", d * 30, 60, 7200);
        } else if (slot == 21) {
            adjustInt(player, "events.lms.start-radius", d * 5, 10, 500);
        } else if (slot == 22) {
            adjustInt(player, "events.lms.final-radius", d, 3, 200);
        } else if (slot == 23) {
            adjustDouble(player, "events.lms.host-scatter-radius", dd, 2.0, 64.0);
        } else if (slot == 24) {
            adjustInt(player, "events.lms.host-spawn-points", d, 4, 32);
        } else if (slot == 25) {
            adjustInt(player, "events.lms.shrink.delay-seconds", d * 10, 5, 3600);
        } else if (slot == 28) {
            adjustInt(player, "events.lms.shrink.interval-seconds", d * 5, 5, 600);
        } else if (slot == 29) {
            adjustInt(player, "events.lms.shrink.radius-step", d, 1, 50);
        } else {
            return;
        }
        openLms(player);
    }

    private void handleEconomy(Player player, int slot, ClickType click) {
        if (slot == 36) {
            openMain(player);
            return;
        }
        double d = moneyDelta(click);
        if (slot == 21) {
            adjustDouble(player, "economy.season-reset-starting-balance", d, 0.0, 1_000_000.0);
            openEconomy(player);
        } else if (slot == 23) {
            adjustDouble(player, "economy.initial-balance", d, 0.0, 1_000_000.0);
            openEconomy(player);
        }
    }

    private void handleReclaim(Player player, int slot) {
        if (slot == 36) {
            openMain(player);
            return;
        }
        if (slot == 21) {
            boolean next = !plugin.getConfig().getBoolean("reclaim.enabled", true);
            plugin.getConfig().set("reclaim.enabled", next);
            plugin.saveConfig();
            player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.2f);
            openReclaim(player);
            return;
        }
        if (slot == 23) {
            beginChat(player, ChatField.RECLAIM_MAP_ID,
                    "&7Type the new &freclaim.map-id&7 (e.g. &fmap-2&7)",
                    "&7or &fcancel");
        }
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
        ChatField field = awaiting.get(player.getUniqueId());
        if (field == null) return;

        e.setCancelled(true);
        awaiting.remove(player.getUniqueId());
        final String input = e.getMessage().trim();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (input.equalsIgnoreCase("cancel")) {
                player.sendMessage(ApexTheme.prefix("&7Input cancelled."));
                reopenForField(player, field);
                return;
            }
            if (input.isEmpty()) {
                player.sendMessage(ApexTheme.prefix("&cEmpty value — cancelled."));
                reopenForField(player, field);
                return;
            }

            switch (field) {
                case MAP_END_DATE:
                    plugin.getConfig().set("season.map-end-date", input);
                    break;
                case MAP_END_LABEL:
                    plugin.getConfig().set("season.map-end-label", input);
                    break;
                case RECLAIM_MAP_ID:
                    plugin.getConfig().set("reclaim.map-id", input);
                    break;
                default:
                    break;
            }
            plugin.saveConfig();
            player.sendMessage(ApexTheme.prefix("&aSaved &f" + input));
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
            reopenForField(player, field);
        });
    }

    private void reopenForField(Player player, ChatField field) {
        if (field == ChatField.RECLAIM_MAP_ID) {
            openReclaim(player);
        } else {
            openSeason(player);
        }
    }

    private void beginChat(Player player, ChatField field, String... lines) {
        awaiting.put(player.getUniqueId(), field);
        player.closeInventory();
        player.sendMessage(ApexTheme.prefix("&6Config Editor"));
        for (String line : lines) {
            player.sendMessage(ChatUtil.color(line));
        }
    }

    private void adjustInt(Player player, String path, int delta, int min, int max) {
        int cur = plugin.getConfig().getInt(path, min);
        int next = Math.max(min, Math.min(max, cur + delta));
        plugin.getConfig().set(path, next);
        plugin.saveConfig();
        player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.3f);
    }

    private void adjustDouble(Player player, String path, double delta, double min, double max) {
        double cur = plugin.getConfig().getDouble(path, min);
        double next = Math.max(min, Math.min(max, cur + delta));
        // Keep nice decimals
        next = Math.round(next * 100.0) / 100.0;
        plugin.getConfig().set(path, next);
        plugin.saveConfig();
        player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.3f);
    }

    private int deltaFromClickType(ClickType click) {
        if (click == ClickType.SHIFT_LEFT) return 2;
        if (click == ClickType.SHIFT_RIGHT) return -2;
        if (click == ClickType.RIGHT) return -1;
        return 1;
    }

    private double doubleDeltaFromClick(ClickType click) {
        if (click == ClickType.SHIFT_LEFT) return 2.0;
        if (click == ClickType.SHIFT_RIGHT) return -2.0;
        if (click == ClickType.RIGHT) return -0.5;
        return 0.5;
    }

    private double moneyDelta(ClickType click) {
        if (click == ClickType.SHIFT_LEFT) return 100.0;
        if (click == ClickType.SHIFT_RIGHT) return -100.0;
        if (click == ClickType.RIGHT) return -10.0;
        return 10.0;
    }

    private ItemStack intItem(Material mat, String name, String path, int value,
                              int stepHint, int shiftHint, int largeHint) {
        return item(mat, name,
                "&7Key: &8" + path,
                "&7Value: &f" + value,
                "",
                "&eLeft/Right &7adjust",
                "&eShift &7larger steps");
    }

    private ItemStack doubleItem(Material mat, String name, String path, double value,
                                 double step, double shift, double large) {
        return item(mat, name,
                "&7Key: &8" + path,
                "&7Value: &f" + formatMoney(value),
                "",
                "&eLeft/Right &7±" + formatMoney(step),
                "&eShift &7±" + formatMoney(shift));
    }

    private ItemStack backItem() {
        return item(Material.ARROW, "&c« Back", "&7Return to Apex Manage");
    }

    private int cfgInt(String path, int def) {
        return plugin.getConfig().getInt(path, def);
    }

    private double cfgDouble(String path, double def) {
        return plugin.getConfig().getDouble(path, def);
    }

    private String cfgString(String path, String def) {
        String v = plugin.getConfig().getString(path, def);
        return v != null ? v : def;
    }

    private static boolean isOurs(InventoryHolder holder) {
        return holder instanceof MainHolder
                || holder instanceof SeasonHolder
                || holder instanceof LmsHolder
                || holder instanceof EconomyHolder
                || holder instanceof ReclaimHolder;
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

    private static String formatMoney(double amount) {
        if (Math.abs(amount - Math.rint(amount)) < 0.001D) {
            return String.format(Locale.US, "%,.0f", amount);
        }
        return String.format(Locale.US, "%,.2f", amount);
    }

    private static String color(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }
}
