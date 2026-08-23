package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.managers.CrateManager;
import gg.theapex.core.managers.RetentionManager;
import gg.theapex.core.managers.RetentionManager.DailyTier;
import gg.theapex.core.managers.RetentionManager.ItemGrant;
import gg.theapex.core.managers.RetentionManager.KeyGrant;
import gg.theapex.core.managers.RetentionManager.PlaytimeTier;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * In-game editor for daily and playtime rewards ({@code /retention editor}).
 */
public final class RetentionAdminGUI implements Listener {

    public static final String PERMISSION = "apex.retention.admin";

    private static final int[] KEY_SLOTS = {19, 20, 21, 22, 23, 24, 25};
    private static final int[] ITEM_SLOTS = {
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private static final int MONEY_MINUS_BIG = 10;
    private static final int MONEY_MINUS = 11;
    private static final int MONEY_DISPLAY = 13;
    private static final int MONEY_PLUS = 15;
    private static final int MONEY_PLUS_BIG = 16;
    private static final int TIME_SLOT = 2;
    private static final int SUMMARY_SLOT = 4;
    private static final int BACK_SLOT = 45;
    private static final int HELP_SLOT = 49;
    private static final int DELETE_SLOT = 53;

    private static final int HUB_DAILY = 11;
    private static final int HUB_PLAYTIME = 13;
    private static final int HUB_RELOAD = 15;
    private static final int HUB_RESET = 31;

    private static final int TRACK_BACK = 45;
    private static final int TRACK_ADD = 49;

    private enum Awaiting {
        DAILY_MONEY, PLAYTIME_MONEY, PLAYTIME_SECONDS, ADD_PLAYTIME
    }

    private static final class Session {
        Awaiting awaiting;
        int focusIndex;
    }

    public static final class HubHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class DailyTrackHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class PlaytimeTrackHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class DailyEditHolder implements InventoryHolder {
        private final int dayIndex;

        public DailyEditHolder(int dayIndex) {
            this.dayIndex = dayIndex;
        }

        public int getDayIndex() {
            return dayIndex;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class PlaytimeEditHolder implements InventoryHolder {
        private final int tierIndex;

        public PlaytimeEditHolder(int tierIndex) {
            this.tierIndex = tierIndex;
        }

        public int getTierIndex() {
            return tierIndex;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final ApexCore plugin;
    private final Map<UUID, Session> sessions = new HashMap<UUID, Session>();

    public RetentionAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static boolean hasAccess(Player player) {
        return player != null && (player.hasPermission(PERMISSION) || player.hasPermission("apex.admin"));
    }

    public void openHub(Player player) {
        Inventory inv = Bukkit.createInventory(new HubHolder(), 54, GuiTitles.action("RETENTION"));
        fillGlass(inv);

        RetentionManager retention = plugin.getRetentionManager();
        inv.setItem(HUB_DAILY, named(Material.STORAGE_MINECART, "&6&lDaily Rewards",
                "&7" + retention.getDailyTierCount() + " login days",
                "",
                "&eClick &7to edit the week"));
        inv.setItem(HUB_PLAYTIME, named(Material.WATCH, "&b&lPlaytime Rewards",
                "&7" + retention.getPlaytimeTiers().size() + " milestones",
                "",
                "&eClick &7to edit the track"));
        inv.setItem(HUB_RELOAD, named(Material.HOPPER, "&e&lReload File",
                "&7Reload &fretention.yml &7from disk."));
        inv.setItem(HUB_RESET, named(Material.BARRIER, "&c&lReset Defaults",
                "&7Restore the built-in daily",
                "&7and playtime tables.",
                "",
                "&cShift-click to confirm"));
        inv.setItem(HELP_SLOT, named(Material.BOOK, "&e&lHelp",
                "&7Drop items and crate keys onto",
                "&7a day or milestone to add them.",
                "&7Left/Right cash, Q removes entries.",
                "",
                "&f/retention reload",
                "&f/retention reset"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.2f);
    }

    public void openDailyTrack(Player player) {
        Inventory inv = Bukkit.createInventory(new DailyTrackHolder(), 54, GuiTitles.action("RETENTION", "Daily"));
        fillGlass(inv);

        RetentionManager retention = plugin.getRetentionManager();
        int count = Math.min(retention.getDailyTierCount(), RetentionGUI.DAILY_SLOTS.length);
        for (int i = 0; i < count; i++) {
            DailyTier tier = retention.getDailyTier(i);
            inv.setItem(RetentionGUI.DAILY_SLOTS[i], named(Material.STORAGE_MINECART,
                    "&6&lDay " + (i + 1),
                    summaryLore(tier.money, tier.keys, tier.items,
                            "&eClick &7to edit this day")));
        }
        inv.setItem(TRACK_BACK, named(Material.ARROW, "&c&lBACK", "&7Return to hub"));
        player.openInventory(inv);
    }

    public void openPlaytimeTrack(Player player) {
        Inventory inv = Bukkit.createInventory(new PlaytimeTrackHolder(), 54, GuiTitles.action("RETENTION", "Playtime"));
        fillGlass(inv);

        RetentionManager retention = plugin.getRetentionManager();
        List<PlaytimeTier> tiers = retention.getPlaytimeTiers();
        int count = Math.min(tiers.size(), RetentionGUI.PLAYTIME_REWARD_SLOTS.length);
        for (int i = 0; i < count; i++) {
            PlaytimeTier tier = tiers.get(i);
            inv.setItem(RetentionGUI.PLAYTIME_REWARD_SLOTS[i], named(Material.WATCH,
                    "&b&l" + retention.formatTime(tier.seconds),
                    summaryLore(tier.money, tier.keys, tier.items,
                            "&eClick &7to edit",
                            "&cQ &7to remove this milestone")));
        }
        inv.setItem(TRACK_BACK, named(Material.ARROW, "&c&lBACK", "&7Return to hub"));
        inv.setItem(TRACK_ADD, named(Material.EMERALD, "&a&lAdd Milestone",
                "&7Type a time in chat: &f2h&7, &f4d&7, &f18h",
                "&7Max &f" + RetentionManager.MAX_PLAYTIME_TIERS + " &7steps."));
        player.openInventory(inv);
    }

    public void openDailyEditor(Player player, int dayIndex) {
        RetentionManager retention = plugin.getRetentionManager();
        DailyTier tier = retention.getDailyTier(dayIndex);
        if (tier == null) {
            openDailyTrack(player);
            return;
        }

        Inventory inv = Bukkit.createInventory(new DailyEditHolder(dayIndex), 54,
                GuiTitles.action("DAILY", "Day " + (dayIndex + 1)));
        fillGlass(inv);
        paintMoneyRow(inv, tier.money);
        paintKeys(inv, tier.keys);
        paintItems(inv, tier.items);
        inv.setItem(SUMMARY_SLOT, named(Material.STORAGE_MINECART, "&6&lDay " + (dayIndex + 1),
                summaryLore(tier.money, tier.keys, tier.items)));
        inv.setItem(BACK_SLOT, named(Material.ARROW, "&c&lBACK", "&7Return to daily track"));
        inv.setItem(HELP_SLOT, editorHelp(false));
        player.openInventory(inv);
    }

    public void openPlaytimeEditor(Player player, int tierIndex) {
        RetentionManager retention = plugin.getRetentionManager();
        PlaytimeTier tier = retention.getPlaytimeTier(tierIndex);
        if (tier == null) {
            openPlaytimeTrack(player);
            return;
        }

        Inventory inv = Bukkit.createInventory(new PlaytimeEditHolder(tierIndex), 54,
                GuiTitles.action("PLAYTIME", retention.formatTime(tier.seconds)));
        fillGlass(inv);
        paintMoneyRow(inv, tier.money);
        paintKeys(inv, tier.keys);
        paintItems(inv, tier.items);
        inv.setItem(TIME_SLOT, named(Material.WATCH, "&b&l" + retention.formatTime(tier.seconds),
                "&7" + tier.seconds + " seconds",
                "",
                "&eClick &7to type a new time",
                "&8e.g. 8h, 2d, 18h"));
        inv.setItem(SUMMARY_SLOT, named(Material.EMERALD_BLOCK, "&b&l" + retention.formatTime(tier.seconds),
                summaryLore(tier.money, tier.keys, tier.items)));
        inv.setItem(BACK_SLOT, named(Material.ARROW, "&c&lBACK", "&7Return to playtime track"));
        inv.setItem(HELP_SLOT, editorHelp(true));
        inv.setItem(DELETE_SLOT, named(Material.BARRIER, "&c&lRemove Milestone",
                "&7Deletes this playtime step.",
                "&cShift-click to confirm"));
        player.openInventory(inv);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top == null || !isEditorHolder(top.getHolder())) return;
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < top.getSize()) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Inventory top = event.getView().getTopInventory();
        if (top == null || !isEditorHolder(top.getHolder())) return;

        Player player = (Player) event.getWhoClicked();
        if (!hasAccess(player)) {
            event.setCancelled(true);
            player.closeInventory();
            return;
        }

        boolean clickedTop = event.getClickedInventory() != null
                && event.getClickedInventory().equals(top);
        if (!clickedTop) {
            if (event.getClick() == ClickType.SHIFT_LEFT || event.getClick() == ClickType.SHIFT_RIGHT) {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);
        InventoryHolder holder = top.getHolder();
        if (holder instanceof HubHolder) {
            handleHub(player, event);
        } else if (holder instanceof DailyTrackHolder) {
            handleDailyTrack(player, event);
        } else if (holder instanceof PlaytimeTrackHolder) {
            handlePlaytimeTrack(player, event);
        } else if (holder instanceof DailyEditHolder) {
            handleDailyEdit(player, (DailyEditHolder) holder, event);
        } else if (holder instanceof PlaytimeEditHolder) {
            handlePlaytimeEdit(player, (PlaytimeEditHolder) holder, event);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        Session session = sessions.get(player.getUniqueId());
        if (session == null || session.awaiting == null) return;

        event.setCancelled(true);
        final String message = event.getMessage().trim();
        final Awaiting awaiting = session.awaiting;
        final int focus = session.focusIndex;
        session.awaiting = null;

        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                handleChat(player, awaiting, focus, message);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
    }

    private void handleHub(Player player, InventoryClickEvent event) {
        int slot = event.getSlot();
        if (slot == HUB_DAILY) {
            openDailyTrack(player);
            return;
        }
        if (slot == HUB_PLAYTIME) {
            openPlaytimeTrack(player);
            return;
        }
        if (slot == HUB_RELOAD) {
            plugin.getRetentionManager().reloadRetention();
            player.sendMessage(ApexTheme.prefix("&aReloaded &fretention.yml&a."));
            openHub(player);
            return;
        }
        if (slot == HUB_RESET) {
            if (event.getClick() != ClickType.SHIFT_LEFT && event.getClick() != ClickType.SHIFT_RIGHT) {
                player.sendMessage(ApexTheme.prefix("&cShift-click to reset retention rewards to defaults."));
                return;
            }
            plugin.getRetentionManager().resetRetentionDefaults();
            player.sendMessage(ApexTheme.prefix("&aRestored built-in daily and playtime rewards."));
            openHub(player);
        }
    }

    private void handleDailyTrack(Player player, InventoryClickEvent event) {
        if (event.getSlot() == TRACK_BACK) {
            openHub(player);
            return;
        }
        for (int i = 0; i < RetentionGUI.DAILY_SLOTS.length; i++) {
            if (event.getSlot() == RetentionGUI.DAILY_SLOTS[i]) {
                openDailyEditor(player, i);
                return;
            }
        }
    }

    private void handlePlaytimeTrack(Player player, InventoryClickEvent event) {
        RetentionManager retention = plugin.getRetentionManager();
        if (event.getSlot() == TRACK_BACK) {
            openHub(player);
            return;
        }
        if (event.getSlot() == TRACK_ADD) {
            beginAwait(player, Awaiting.ADD_PLAYTIME, -1);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&7Type a playtime time (&f2h&7, &f4d&7, &f18h&7) or &ccancel&7."));
            return;
        }
        int count = Math.min(retention.getPlaytimeTiers().size(), RetentionGUI.PLAYTIME_REWARD_SLOTS.length);
        for (int i = 0; i < count; i++) {
            if (event.getSlot() != RetentionGUI.PLAYTIME_REWARD_SLOTS[i]) continue;
            if (event.getClick() == ClickType.DROP || event.getClick() == ClickType.CONTROL_DROP) {
                if (retention.removePlaytimeMilestone(i)) {
                    player.sendMessage(ApexTheme.prefix("&cRemoved playtime milestone."));
                } else {
                    player.sendMessage(ApexTheme.prefix("&cKeep at least one playtime milestone."));
                }
                openPlaytimeTrack(player);
                return;
            }
            openPlaytimeEditor(player, i);
            return;
        }
    }

    private void handleDailyEdit(Player player, DailyEditHolder holder, InventoryClickEvent event) {
        int day = holder.getDayIndex();
        RetentionManager retention = plugin.getRetentionManager();
        DailyTier tier = retention.getDailyTier(day);
        if (tier == null) {
            openDailyTrack(player);
            return;
        }

        if (event.getSlot() == BACK_SLOT) {
            openDailyTrack(player);
            return;
        }
        if (handleMoneyClick(event, player, true, day, tier.money)) return;
        if (handleKeyClick(event, player, true, day, tier.keys)) return;
        handleItemClick(event, player, true, day, tier.items);
    }

    private void handlePlaytimeEdit(Player player, PlaytimeEditHolder holder, InventoryClickEvent event) {
        int index = holder.getTierIndex();
        RetentionManager retention = plugin.getRetentionManager();
        PlaytimeTier tier = retention.getPlaytimeTier(index);
        if (tier == null) {
            openPlaytimeTrack(player);
            return;
        }

        if (event.getSlot() == BACK_SLOT) {
            openPlaytimeTrack(player);
            return;
        }
        if (event.getSlot() == DELETE_SLOT) {
            if (event.getClick() != ClickType.SHIFT_LEFT && event.getClick() != ClickType.SHIFT_RIGHT) {
                player.sendMessage(ApexTheme.prefix("&cShift-click to remove this milestone."));
                return;
            }
            if (retention.removePlaytimeMilestone(index)) {
                player.sendMessage(ApexTheme.prefix("&cRemoved playtime milestone."));
            } else {
                player.sendMessage(ApexTheme.prefix("&cKeep at least one playtime milestone."));
            }
            openPlaytimeTrack(player);
            return;
        }
        if (event.getSlot() == TIME_SLOT) {
            beginAwait(player, Awaiting.PLAYTIME_SECONDS, index);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&7Type a new time for &f"
                    + retention.formatTime(tier.seconds) + " &7or &ccancel&7."));
            return;
        }
        if (handleMoneyClick(event, player, false, index, tier.money)) return;
        if (handleKeyClick(event, player, false, index, tier.keys)) return;
        handleItemClick(event, player, false, index, tier.items);
    }

    private boolean handleMoneyClick(InventoryClickEvent event, Player player, boolean daily, int index, double current) {
        ClickType click = event.getClick();
        int slot = event.getSlot();
        if (slot == MONEY_DISPLAY) {
            beginAwait(player, daily ? Awaiting.DAILY_MONEY : Awaiting.PLAYTIME_MONEY, index);
            player.closeInventory();
            player.sendMessage(ApexTheme.prefix("&7Type a cash amount (current &a$" + (int) current + "&7) or &ccancel&7."));
            return true;
        }
        int delta = 0;
        if (slot == MONEY_MINUS) delta = -100;
        else if (slot == MONEY_MINUS_BIG) delta = -1000;
        else if (slot == MONEY_PLUS) delta = 100;
        else if (slot == MONEY_PLUS_BIG) delta = 1000;
        else return false;

        if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
            delta *= 5;
        }
        if (daily) {
            plugin.getRetentionManager().adjustDailyMoney(index, delta);
            openDailyEditor(player, index);
        } else {
            plugin.getRetentionManager().adjustPlaytimeMoney(index, delta);
            openPlaytimeEditor(player, index);
        }
        player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.3f);
        return true;
    }

    private boolean handleKeyClick(InventoryClickEvent event, Player player, boolean daily, int index, List<KeyGrant> keys) {
        int keyIndex = indexOf(KEY_SLOTS, event.getSlot());
        if (keyIndex < 0) return false;

        ItemStack cursor = event.getCursor();
        boolean cursorItem = cursor != null && cursor.getType() != Material.AIR;
        CrateManager crates = plugin.getCrateManager();

        if (cursorItem) {
            Crate crate = crates == null ? null : crates.getCrateByKey(cursor);
            if (crate == null) {
                player.sendMessage(ApexTheme.prefix("&cDrop a crate key on this row."));
                return true;
            }
            boolean added = daily
                    ? plugin.getRetentionManager().addDailyKey(index, crate.getId(), Math.max(1, cursor.getAmount()))
                    : plugin.getRetentionManager().addPlaytimeKey(index, crate.getId(), Math.max(1, cursor.getAmount()));
            if (added) {
                event.setCursor(null);
                player.sendMessage(ApexTheme.prefix("&aAdded &f" + crate.getId() + " &akey."));
            } else {
                player.sendMessage(ApexTheme.prefix("&cCould not add that key (max "
                        + RetentionManager.MAX_TIER_KEYS + ")."));
            }
            reopenEditor(player, daily, index);
            return true;
        }

        if (keyIndex >= keys.size()) return true;
        ClickType click = event.getClick();
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            if (daily) plugin.getRetentionManager().removeDailyKey(index, keyIndex);
            else plugin.getRetentionManager().removePlaytimeKey(index, keyIndex);
            reopenEditor(player, daily, index);
            return true;
        }
        int delta = 0;
        if (click == ClickType.LEFT) delta = 1;
        else if (click == ClickType.RIGHT) delta = -1;
        else if (click == ClickType.SHIFT_LEFT) delta = 5;
        else if (click == ClickType.SHIFT_RIGHT) delta = -5;
        if (delta != 0) {
            if (daily) plugin.getRetentionManager().adjustDailyKeyAmount(index, keyIndex, delta);
            else plugin.getRetentionManager().adjustPlaytimeKeyAmount(index, keyIndex, delta);
            reopenEditor(player, daily, index);
        }
        return true;
    }

    private boolean handleItemClick(InventoryClickEvent event, Player player, boolean daily, int index, List<ItemGrant> items) {
        int itemIndex = indexOf(ITEM_SLOTS, event.getSlot());
        if (itemIndex < 0) return false;

        ItemStack cursor = event.getCursor();
        boolean cursorItem = cursor != null && cursor.getType() != Material.AIR;
        if (cursorItem) {
            CrateManager crates = plugin.getCrateManager();
            if (crates != null && crates.getCrateByKey(cursor) != null) {
                player.sendMessage(ApexTheme.prefix("&cCrate keys go on the key row above."));
                return true;
            }
            boolean added = daily
                    ? plugin.getRetentionManager().addDailyItem(index, cursor)
                    : plugin.getRetentionManager().addPlaytimeItem(index, cursor);
            if (added) {
                event.setCursor(null);
                player.sendMessage(ApexTheme.prefix("&aAdded item to this reward."));
            } else {
                player.sendMessage(ApexTheme.prefix("&cCould not add that item (max "
                        + RetentionManager.MAX_TIER_ITEMS + ")."));
            }
            reopenEditor(player, daily, index);
            return true;
        }

        if (itemIndex >= items.size()) return true;
        if (event.getClick() == ClickType.DROP || event.getClick() == ClickType.CONTROL_DROP) {
            if (daily) plugin.getRetentionManager().removeDailyItem(index, itemIndex);
            else plugin.getRetentionManager().removePlaytimeItem(index, itemIndex);
            reopenEditor(player, daily, index);
        }
        return true;
    }

    private void handleChat(Player player, Awaiting awaiting, int focus, String message) {
        if (message.equalsIgnoreCase("cancel")) {
            player.sendMessage(ApexTheme.prefix("&7Cancelled."));
            reopenAfterChat(player, awaiting, focus);
            return;
        }

        RetentionManager retention = plugin.getRetentionManager();
        if (awaiting == Awaiting.ADD_PLAYTIME) {
            int seconds = retention.parsePlaytimeInput(message);
            if (seconds < 0) {
                player.sendMessage(ApexTheme.prefix("&cCould not read that time. Try &f8h &cor &f2d&c."));
                return;
            }
            if (retention.addPlaytimeMilestone(seconds)) {
                player.sendMessage(ApexTheme.prefix("&aAdded playtime milestone &f" + retention.formatTime(seconds) + "&a."));
            } else {
                player.sendMessage(ApexTheme.prefix("&cThat time already exists, or the track is full."));
            }
            openPlaytimeTrack(player);
            return;
        }
        if (awaiting == Awaiting.PLAYTIME_SECONDS) {
            int seconds = retention.parsePlaytimeInput(message);
            if (seconds < 0) {
                player.sendMessage(ApexTheme.prefix("&cCould not read that time. Try &f8h &cor &f2d&c."));
                return;
            }
            if (retention.setPlaytimeSeconds(focus, seconds)) {
                player.sendMessage(ApexTheme.prefix("&aUpdated milestone to &f" + retention.formatTime(seconds) + "&a."));
            } else {
                player.sendMessage(ApexTheme.prefix("&cThat time already exists."));
            }
            int newIndex = indexOfSeconds(retention, seconds);
            openPlaytimeEditor(player, newIndex >= 0 ? newIndex : focus);
            return;
        }

        double money = retention.parseMoneyInput(message);
        if (money < 0D) {
            player.sendMessage(ApexTheme.prefix("&cType a number, e.g. &f500&c."));
            return;
        }
        if (awaiting == Awaiting.DAILY_MONEY) {
            retention.setDailyMoney(focus, money);
            player.sendMessage(ApexTheme.prefix("&aDaily cash set to &a$" + (int) money + "&a."));
            openDailyEditor(player, focus);
            return;
        }
        retention.setPlaytimeMoney(focus, money);
        player.sendMessage(ApexTheme.prefix("&aPlaytime cash set to &a$" + (int) money + "&a."));
        openPlaytimeEditor(player, focus);
    }

    private void reopenAfterChat(Player player, Awaiting awaiting, int focus) {
        if (awaiting == Awaiting.ADD_PLAYTIME) {
            openPlaytimeTrack(player);
        } else if (awaiting == Awaiting.DAILY_MONEY) {
            openDailyEditor(player, focus);
        } else {
            openPlaytimeEditor(player, focus);
        }
    }

    private void reopenEditor(Player player, boolean daily, int index) {
        if (daily) openDailyEditor(player, index);
        else openPlaytimeEditor(player, index);
    }

    private void beginAwait(Player player, Awaiting awaiting, int focusIndex) {
        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            session = new Session();
            sessions.put(player.getUniqueId(), session);
        }
        session.awaiting = awaiting;
        session.focusIndex = focusIndex;
    }

    private static int indexOfSeconds(RetentionManager retention, int seconds) {
        List<PlaytimeTier> tiers = retention.getPlaytimeTiers();
        for (int i = 0; i < tiers.size(); i++) {
            if (tiers.get(i).seconds == seconds) return i;
        }
        return -1;
    }

    private void paintMoneyRow(Inventory inv, double money) {
        inv.setItem(MONEY_MINUS_BIG, named(Material.REDSTONE, "&c- $1,000", "&7Shift: &c- $5,000"));
        inv.setItem(MONEY_MINUS, named(Material.REDSTONE, "&c- $100", "&7Shift: &c- $500"));
        inv.setItem(MONEY_DISPLAY, named(Material.GOLD_INGOT, "&a&l$" + (int) money,
                "&eClick &7to type an exact amount"));
        inv.setItem(MONEY_PLUS, named(Material.EMERALD, "&a+ $100", "&7Shift: &a+ $500"));
        inv.setItem(MONEY_PLUS_BIG, named(Material.EMERALD, "&a+ $1,000", "&7Shift: &a+ $5,000"));
    }

    private void paintKeys(Inventory inv, List<KeyGrant> keys) {
        CrateManager crates = plugin.getCrateManager();
        for (int i = 0; i < KEY_SLOTS.length; i++) {
            if (i < keys.size()) {
                KeyGrant grant = keys.get(i);
                ItemStack icon;
                if (crates != null && crates.getCrate(grant.crateId) != null
                        && crates.getCrate(grant.crateId).getKeyItem() != null) {
                    icon = crates.getCrate(grant.crateId).getKeyItem().clone();
                    icon.setAmount(Math.min(64, grant.amount));
                } else {
                    icon = new ItemStack(Material.TRIPWIRE_HOOK, Math.min(64, grant.amount));
                }
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    if (!meta.hasDisplayName()) {
                        meta.setDisplayName(ChatUtil.color("&e" + grant.crateId + " Key"));
                    }
                    List<String> lore = meta.hasLore() ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
                    lore.add("");
                    lore.add(ChatUtil.color("&7Amount: &f" + grant.amount));
                    lore.add(ChatUtil.color("&eLeft/Right &7±1   &eShift &7±5"));
                    lore.add(ChatUtil.color("&cQ &7remove"));
                    meta.setLore(lore);
                    icon.setItemMeta(meta);
                }
                inv.setItem(KEY_SLOTS[i], icon);
            } else {
                inv.setItem(KEY_SLOTS[i], named(Material.TRIPWIRE_HOOK, "&7Empty key slot",
                        "&7Drop a crate key here."));
            }
        }
    }

    private void paintItems(Inventory inv, List<ItemGrant> items) {
        for (int i = 0; i < ITEM_SLOTS.length; i++) {
            if (i < items.size()) {
                ItemGrant grant = items.get(i);
                ItemStack icon = grant.itemClone();
                if (icon == null) icon = new ItemStack(Material.CHEST);
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    List<String> lore = meta.hasLore() ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
                    lore.add("");
                    lore.add(ChatUtil.color("&b" + grant.loreLabel));
                    lore.add(ChatUtil.color("&cQ &7remove"));
                    meta.setLore(lore);
                    icon.setItemMeta(meta);
                }
                inv.setItem(ITEM_SLOTS[i], icon);
            } else {
                inv.setItem(ITEM_SLOTS[i], named(Material.STAINED_GLASS_PANE, (short) 7, "&7Empty item slot",
                        "&7Drop an item here."));
            }
        }
    }

    private ItemStack editorHelp(boolean playtime) {
        List<String> lore = new ArrayList<String>();
        lore.add("&7Drop items onto empty item slots.");
        lore.add("&7Drop crate keys onto the key row.");
        lore.add("&eLeft/Right &7cash ±100 / ±1,000");
        lore.add("&cQ &7removes a key or item.");
        if (playtime) {
            lore.add("&eClock &7types a new time.");
        }
        return named(Material.BOOK, "&e&lHelp", lore.toArray(new String[lore.size()]));
    }

    private String[] summaryLore(double money, List<KeyGrant> keys, List<ItemGrant> items, String... extra) {
        List<String> lore = new ArrayList<String>();
        lore.add("&a$" + (int) money);
        if (keys != null) {
            for (KeyGrant grant : keys) {
                lore.add("&e" + grant.amount + "x " + grant.crateId + " key");
            }
        }
        if (items != null) {
            for (ItemGrant grant : items) {
                lore.add("&b" + grant.loreLabel);
            }
        }
        if (extra != null && extra.length > 0) {
            lore.add("");
            lore.addAll(Arrays.asList(extra));
        }
        return lore.toArray(new String[lore.size()]);
    }

    private static boolean isEditorHolder(InventoryHolder holder) {
        return holder instanceof HubHolder
                || holder instanceof DailyTrackHolder
                || holder instanceof PlaytimeTrackHolder
                || holder instanceof DailyEditHolder
                || holder instanceof PlaytimeEditHolder;
    }

    private static int indexOf(int[] slots, int slot) {
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == slot) return i;
        }
        return -1;
    }

    private static void fillGlass(Inventory inv) {
        ItemStack pane = named(Material.STAINED_GLASS_PANE, (short) 15, " ");
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) {
                inv.setItem(i, pane);
            }
        }
    }

    private static ItemStack named(Material material, String name, String... lore) {
        return named(material, (short) 0, name, lore);
    }

    private static ItemStack named(Material material, short data, String name, String... lore) {
        ItemStack item = new ItemStack(material, 1, data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (name != null && !name.isEmpty()) {
                meta.setDisplayName(ChatUtil.color(name));
            }
            if (lore != null && lore.length > 0 && !(lore.length == 1 && " ".equals(lore[0]))) {
                List<String> lines = new ArrayList<String>();
                for (String line : lore) {
                    lines.add(ChatUtil.color(line));
                }
                meta.setLore(lines);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
