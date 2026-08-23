package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.GiftManager.GiftEntry;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * KitPvP-style gifts: {@code /gift <player>} opens a deposit GUI; place items and confirm.
 * {@code /gifts} opens the inbox to claim bundles.
 */
public class GiftGUI implements Listener {

    public static final String TITLE_INBOX = ChatUtil.color("&8» &dYour Gift Inbox");

    private final ApexCore plugin;

    private static final Map<UUID, List<GiftEntry>> inboxSnapshots = new ConcurrentHashMap<>();
    /** Players whose compose GUI was closed programmatically after a successful send. */
    private static final Set<UUID> pendingSend = Collections.newSetFromMap(new ConcurrentHashMap<>());
    /** One confirm action per player per tick — blocks duplicate click events before the deferred task runs. */
    private static final Set<UUID> confirmTaskScheduled = Collections.newSetFromMap(new ConcurrentHashMap<>());
    /** After a successful send, ignore stray empty-confirm feedback for a short window (client double-fires / close). */
    private static final Map<UUID, Long> lastSuccessfulGiftSendMs = new ConcurrentHashMap<>();
    /** One claim action per player at a time — blocks duplicate claim clicks before inbox refresh. */
    private static final Set<UUID> claimInProgress = Collections.newSetFromMap(new ConcurrentHashMap<>());

    /** Deposit area (28 slots) — middle of a 54 chest. */
    private static final int[] COMPOSE_DEPOSIT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final int SLOT_CONFIRM = 49;
    private static final int SLOT_CANCEL = 47;
    private static final int SLOT_STAFF_CLEAR_ALL = 47;
    private static final int SLOT_STAFF_INFO = 49;

    private static final int[] INTERIOR_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    public static final class GiftInboxHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    /** Staff read-only view of another player's gift inbox. */
    public static final class GiftStaffInboxHolder implements InventoryHolder {
        final UUID targetUuid;
        final String targetName;

        GiftStaffInboxHolder(UUID targetUuid, String targetName) {
            this.targetUuid = targetUuid;
            this.targetName = targetName;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class GiftComposeHolder implements InventoryHolder {
        final UUID targetUuid;
        final String targetName;

        GiftComposeHolder(UUID targetUuid, String targetName) {
            this.targetUuid = targetUuid;
            this.targetName = targetName;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public GiftGUI(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public static String composeTitle(String targetName) {
        return ChatUtil.color("&8Gift &7> &f" + targetName);
    }

    public static void openCompose(Player p, ApexCore plugin, UUID targetUuid, String targetDisplayName) {
        Inventory inv = Bukkit.createInventory(new GiftComposeHolder(targetUuid, targetDisplayName), 54, composeTitle(targetDisplayName));
        fillComposeBorder(inv);

        ItemStack confirm = pane((short) 5, "&a&lSEND GIFT",
                "&7Click to send everything you placed",
                "&7in the slots above to &f" + targetDisplayName + "&7.");
        inv.setItem(SLOT_CONFIRM, confirm);

        ItemStack cancel = pane((short) 14, "&c&lCANCEL",
                "&7Closes the menu and returns",
                "&7your items.");
        inv.setItem(SLOT_CANCEL, cancel);

        ItemStack hint = new ItemStack(Material.PAPER);
        ItemMeta hm = hint.getItemMeta();
        hm.setDisplayName(ChatUtil.color("&e&lHow it works"));
        hm.setLore(Arrays.asList(
                ChatUtil.color("&7Put any items in the empty area"),
                ChatUtil.color("&7above, then click &aSend Gift&7."),
                ChatUtil.color("&8One inbox entry per send (bundle).")
        ));
        hint.setItemMeta(hm);
        inv.setItem(45, hint);

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1.2f);
    }

    private static void fillComposeBorder(Inventory inv) {
        ItemStack black = pane((short) 15, " ");
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, black);
        }
        for (int s : COMPOSE_DEPOSIT_SLOTS) {
            inv.setItem(s, null);
        }
    }

    private static ItemStack pane(short data, String name, String... loreLines) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta gm = glass.getItemMeta();
        gm.setDisplayName(ChatUtil.color(name));
        if (loreLines.length > 0) {
            List<String> lore = new ArrayList<>();
            for (String line : loreLines) {
                lore.add(ChatUtil.color(line));
            }
            gm.setLore(lore);
        }
        glass.setItemMeta(gm);
        return glass;
    }

    public static String staffInboxTitle(String targetName) {
        return ChatUtil.color("&8» &dGifts &7» &f" + targetName);
    }

    public static void openStaffInbox(Player staff, ApexCore plugin, UUID targetUuid, String targetName) {
        List<GiftEntry> entries = plugin.getGiftManager().listGifts(targetUuid);
        inboxSnapshots.put(staff.getUniqueId(), entries);

        Inventory inv = Bukkit.createInventory(new GiftStaffInboxHolder(targetUuid, targetName), 54, staffInboxTitle(targetName));
        drawBorder(inv);

        int slotIdx = 0;
        for (GiftEntry entry : entries) {
            if (slotIdx >= INTERIOR_SLOTS.length) break;
            inv.setItem(INTERIOR_SLOTS[slotIdx], staffGiftDisplayIcon(entry, slotIdx + 1));
            slotIdx++;
        }

        ItemStack clearAll = pane((short) 14, "&c&lCLEAR ALL",
                "&7Delete every pending gift for",
                "&f" + targetName + "&7.",
                "&cCannot be undone.");
        inv.setItem(SLOT_STAFF_CLEAR_ALL, clearAll);

        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta im = info.getItemMeta();
        im.setDisplayName(ChatUtil.color("&6&lSTAFF VIEW"));
        im.setLore(Arrays.asList(
                ChatUtil.color("&7Player: &f" + targetName),
                ChatUtil.color("&7Pending gifts: &d" + entries.size()),
                ChatUtil.color(" "),
                ChatUtil.color("&cClick a gift entry to remove it."),
                ChatUtil.color("&cClick &4Clear All &cto wipe the inbox."),
                ChatUtil.color("&8Removed items are deleted.")
        ));
        info.setItemMeta(im);
        inv.setItem(SLOT_STAFF_INFO, info);

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public static void openInbox(Player p, ApexCore plugin) {
        List<GiftEntry> entries = plugin.getGiftManager().listGifts(p.getUniqueId());
        inboxSnapshots.put(p.getUniqueId(), entries);

        Inventory inv = Bukkit.createInventory(new GiftInboxHolder(), 54, TITLE_INBOX);
        drawBorder(inv);

        int slotIdx = 0;
        for (GiftEntry entry : entries) {
            if (slotIdx >= INTERIOR_SLOTS.length) break;
            inv.setItem(INTERIOR_SLOTS[slotIdx], inboxGiftDisplayIcon(entry));
            slotIdx++;
        }

        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta im = info.getItemMeta();
        im.setDisplayName(ChatUtil.color("&d&lGIFT INBOX"));
        im.setLore(Arrays.asList(
                ChatUtil.color("&7You have &d" + entries.size() + " &7pending gift(s)."),
                ChatUtil.color("&7Click an entry to claim. Bundles give all items at once.")
        ));
        info.setItemMeta(im);
        inv.setItem(49, info);

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    private static void drawBorder(Inventory inv) {
        ItemStack dark = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta dm = dark.getItemMeta();
        dm.setDisplayName(" ");
        dark.setItemMeta(dm);

        for (int i = 0; i < inv.getSize(); i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, dark);
            }
        }
    }

    private static boolean isComposeDepositSlot(int slot) {
        for (int s : COMPOSE_DEPOSIT_SLOTS) {
            if (s == slot) return true;
        }
        return false;
    }

    private static int resolveInteriorGiftIndex(int slot) {
        for (int i = 0; i < INTERIOR_SLOTS.length; i++) {
            if (INTERIOR_SLOTS[i] == slot) return i;
        }
        return -1;
    }

    /** Empty interior slots only. Do not treat BOOK/glass as chrome — mystery CE books are Material.BOOK. */
    private static boolean isEmptyInboxSlot(ItemStack item) {
        return item == null || item.getType() == Material.AIR;
    }

    private static ItemStack inboxGiftDisplayIcon(GiftEntry entry) {
        return decorateGiftDisplayIcon(entry.getDisplayIcon().clone(), entry, false, -1);
    }

    private static ItemStack staffGiftDisplayIcon(GiftEntry entry, int displayNumber) {
        return decorateGiftDisplayIcon(entry.getDisplayIcon().clone(), entry, true, displayNumber);
    }

    private static ItemStack decorateGiftDisplayIcon(ItemStack icon, GiftEntry entry, boolean staffView, int displayNumber) {
        ItemMeta meta = icon.getItemMeta();
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add(ChatUtil.color(" "));
        lore.add(ChatUtil.color("&7From: &f" + entry.getSenderDisplayName()));
        if (staffView) {
            lore.add(ChatUtil.color("&8Gift &7#" + displayNumber));
            lore.add(ChatUtil.color("&c&lCLICK TO REMOVE"));
            lore.add(ChatUtil.color("&8Deleted — not added to your inventory."));
        } else {
            lore.add(ChatUtil.color("&aClick to claim."));
        }
        meta.setLore(lore);
        icon.setItemMeta(meta);
        return icon;
    }

    private static List<ItemStack> collectDeposit(Inventory top) {
        List<ItemStack> out = new ArrayList<>();
        for (int s : COMPOSE_DEPOSIT_SLOTS) {
            ItemStack it = top.getItem(s);
            if (it != null && it.getType() != Material.AIR) {
                out.add(it.clone());
            }
        }
        return out;
    }

    private static void clearDeposit(Inventory top) {
        for (int s : COMPOSE_DEPOSIT_SLOTS) {
            top.setItem(s, null);
        }
    }

    private static void returnDepositToPlayer(Player p, Inventory top) {
        List<ItemStack> items = collectDeposit(top);
        clearDeposit(top);
        for (ItemStack it : items) {
            giveOrDrop(p, it);
        }
    }

    private static boolean canFitStorage(Player p, ItemStack[] stacks) {
        Inventory sim = Bukkit.createInventory(null, 36, "");
        for (int i = 0; i < 36; i++) {
            ItemStack it = p.getInventory().getItem(i);
            sim.setItem(i, it == null ? null : it.clone());
        }
        ItemStack[] clones = new ItemStack[stacks.length];
        for (int i = 0; i < stacks.length; i++) {
            clones[i] = stacks[i] == null ? null : stacks[i].clone();
        }
        return sim.addItem(clones).isEmpty();
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onComposeDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Inventory top = e.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof GiftComposeHolder)) return;

        int topSize = top.getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < topSize && !isComposeDepositSlot(raw)) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        Inventory top = e.getView().getTopInventory();
        if (top == null) return;

        InventoryHolder holder = top.getHolder();

        if (holder instanceof GiftComposeHolder) {
            GiftComposeHolder h = (GiftComposeHolder) holder;
            Inventory clicked = e.getClickedInventory();
            int slot = e.getSlot();

            if (clicked != null && clicked.equals(top)) {
                if (isComposeDepositSlot(slot)) {
                    e.setCancelled(false);
                    return;
                }
                if (slot == SLOT_CONFIRM) {
                    e.setCancelled(true);
                    if (!confirmTaskScheduled.add(p.getUniqueId())) {
                        return;
                    }
                    final GiftComposeHolder holderSnap = h;
                    final UUID senderUuid = p.getUniqueId();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        try {
                            Player sender = Bukkit.getPlayer(senderUuid);
                            if (sender == null || !sender.isOnline()) return;

                            Inventory t = sender.getOpenInventory().getTopInventory();
                            if (t == null || !(t.getHolder() instanceof GiftComposeHolder)) return;
                            GiftComposeHolder hh = (GiftComposeHolder) t.getHolder();
                            if (!hh.targetUuid.equals(holderSnap.targetUuid)) return;

                            List<ItemStack> stacks = collectDeposit(t);
                            if (stacks.isEmpty()) {
                                long lastOk = lastSuccessfulGiftSendMs.getOrDefault(senderUuid, 0L);
                                if (System.currentTimeMillis() - lastOk < 3000L) {
                                    return;
                                }
                                sender.sendMessage(ChatUtil.color("&cPut at least one item in the gift area first."));
                                sender.playSound(sender.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                                return;
                            }

                            ItemStack[] arr = stacks.toArray(new ItemStack[0]);
                            plugin.getGiftManager().addGiftBundle(hh.targetUuid, arr,
                                    sender.getUniqueId(), sender.getName());
                            clearDeposit(t);
                            pendingSend.add(senderUuid);
                            sender.closeInventory();

                            lastSuccessfulGiftSendMs.put(senderUuid, System.currentTimeMillis());
                            if (plugin.getStaffLogManager() != null) {
                                java.util.Map<String, Object> details = new java.util.LinkedHashMap<String, Object>();
                                details.put("itemCount", arr.length);
                                details.put("items", gg.theapex.core.managers.StaffLogManager.formatItemList(java.util.Arrays.asList(arr)));
                                String summary = sender.getName() + " sent a gift to " + hh.targetName;
                                plugin.getStaffLogManager().append(
                                        gg.theapex.core.stafflogs.StaffLogType.GIFT_SEND,
                                        sender.getUniqueId(), sender.getName(),
                                        hh.targetUuid, hh.targetName,
                                        summary, details);
                            }
                            sender.sendMessage(ChatUtil.color("&aYour gift has been sent to " + hh.targetName + "!"));

                            OfflinePlayer target = Bukkit.getOfflinePlayer(hh.targetUuid);
                            if (target.isOnline()) {
                                Player online = target.getPlayer();
                                if (online != null) {
                                    online.sendMessage(ChatUtil.color(
                                            "&d&lGIFT &8» &7You received a gift from &f" + sender.getName() + "&7! &d/gifts &7to open."));
                                    online.playSound(online.getLocation(), Sound.NOTE_PLING, 1f, 1f);
                                }
                            }
                            sender.playSound(sender.getLocation(), Sound.LEVEL_UP, 1f, 1.4f);
                        } finally {
                            confirmTaskScheduled.remove(senderUuid);
                        }
                    });
                    return;
                }
                if (slot == SLOT_CANCEL) {
                    e.setCancelled(true);
                    returnDepositToPlayer(p, top);
                    p.closeInventory();
                    p.sendMessage(ChatUtil.color("&7Gift cancelled."));
                    return;
                }
                e.setCancelled(true);
                return;
            }

            // Shift-click into deposit allowed; double-click "collect" from top is a 1.8 dupe vector.
            if (e.getClick() == ClickType.DOUBLE_CLICK) {
                e.setCancelled(true);
                return;
            }
            e.setCancelled(false);
            return;
        }

        if (holder instanceof GiftStaffInboxHolder) {
            e.setCancelled(true);
            if (!p.hasPermission("apex.admin")) {
                p.sendMessage(ChatUtil.color("&cNo permission."));
                return;
            }

            GiftStaffInboxHolder staffHolder = (GiftStaffInboxHolder) holder;
            if (e.getClickedInventory() == null || !e.getClickedInventory().equals(top)) return;

            if (e.getSlot() == SLOT_STAFF_CLEAR_ALL) {
                int removed = plugin.getGiftManager().clearGiftsForReceiver(staffHolder.targetUuid);
                if (removed == 0) {
                    p.sendMessage(ChatUtil.color("&7&f" + staffHolder.targetName + " &7has no pending gifts."));
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    return;
                }
                LogUtil.logAdminAction(p.getName(), "GiftInboxClear", staffHolder.targetName + " count=" + removed);
                p.playSound(p.getLocation(), Sound.ITEM_BREAK, 1f, 0.6f);
                p.sendMessage(ChatUtil.color("&cCleared &f" + removed + " &cpending gift(s) from &f" + staffHolder.targetName + "&c."));
                openStaffInbox(p, plugin, staffHolder.targetUuid, staffHolder.targetName);
                return;
            }

            if (isEmptyInboxSlot(e.getCurrentItem())) return;

            int giftIndex = resolveInteriorGiftIndex(e.getSlot());
            if (giftIndex == -1) return;

            List<GiftEntry> snap = inboxSnapshots.get(p.getUniqueId());
            if (snap == null || giftIndex >= snap.size()) return;

            GiftEntry entry = snap.get(giftIndex);
            if (!plugin.getGiftManager().removeGiftAtYamlIndex(staffHolder.targetUuid, entry.getYamlLineIndex())) {
                p.sendMessage(ChatUtil.color("&cThat gift is no longer pending — inbox refreshed."));
                openStaffInbox(p, plugin, staffHolder.targetUuid, staffHolder.targetName);
                return;
            }
            LogUtil.logAdminAction(p.getName(), "GiftInboxRemove", staffHolder.targetName + " #" + (giftIndex + 1));

            p.playSound(p.getLocation(), Sound.ITEM_BREAK, 1f, 0.8f);
            p.sendMessage(ChatUtil.color("&cRemoved gift &8#" + (giftIndex + 1) + " &cfrom &f" + staffHolder.targetName + "&c."));
            openStaffInbox(p, plugin, staffHolder.targetUuid, staffHolder.targetName);
            return;
        }

        if (holder instanceof GiftInboxHolder && top.getTitle().equals(TITLE_INBOX)) {
            e.setCancelled(true);
            if (isEmptyInboxSlot(e.getCurrentItem())) return;

            int giftIndex = resolveInteriorGiftIndex(e.getSlot());
            if (giftIndex == -1) return;

            List<GiftEntry> snap = inboxSnapshots.get(p.getUniqueId());
            if (snap == null || giftIndex >= snap.size()) return;

            if (!claimInProgress.add(p.getUniqueId())) {
                return;
            }
            try {
                GiftEntry entry = snap.get(giftIndex);
                ItemStack[] toGive = entry.getContents();

                if (!canFitStorage(p, toGive)) {
                    p.sendMessage(ChatUtil.color("&cNot enough inventory space to claim this gift."));
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    return;
                }

                if (!plugin.getGiftManager().removeGiftAtYamlIndex(p.getUniqueId(), entry.getYamlLineIndex())) {
                    p.sendMessage(ChatUtil.color("&cThat gift is no longer available. Inbox refreshed."));
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    openInbox(p, plugin);
                    return;
                }

                p.getInventory().addItem(toGive);

                if (plugin.getStaffLogManager() != null) {
                    java.util.Map<String, Object> details = new java.util.LinkedHashMap<String, Object>();
                    details.put("itemCount", toGive.length);
                    details.put("items", gg.theapex.core.managers.StaffLogManager.formatItemList(java.util.Arrays.asList(toGive)));
                    String senderName = entry.getSenderName() != null ? entry.getSenderName() : "Unknown";
                    String summary = p.getName() + " claimed a gift from " + senderName;
                    plugin.getStaffLogManager().append(
                            gg.theapex.core.stafflogs.StaffLogType.GIFT_CLAIM,
                            p.getUniqueId(), p.getName(),
                            entry.getSenderUuid(), senderName,
                            summary, details);
                }

                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 2f);
                p.sendMessage(ChatUtil.color("&aYou claimed a gift!"));

                openInbox(p, plugin);
            } finally {
                claimInProgress.remove(p.getUniqueId());
            }
        }
    }

    private static void giveOrDrop(Player p, ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR) return;
        Map<Integer, ItemStack> left = p.getInventory().addItem(stack);
        for (ItemStack excess : left.values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), excess);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player)) return;
        Player p = (Player) e.getPlayer();
        Inventory inv = e.getInventory();
        if (inv == null) return;

        if (inv.getHolder() instanceof GiftInboxHolder || inv.getHolder() instanceof GiftStaffInboxHolder) {
            inboxSnapshots.remove(p.getUniqueId());
        }

        if (inv.getHolder() instanceof GiftComposeHolder) {
            // Skip return if the close was triggered by a successful send.
            if (pendingSend.remove(p.getUniqueId())) return;
            final UUID uid = p.getUniqueId();
            // Confirm is processed next tick — delay return so the send task can read slots first.
            if (confirmTaskScheduled.contains(uid)) {
                final Inventory snap = inv;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (pendingSend.contains(uid)) return;
                    if (!p.isOnline()) return;
                    returnDepositToPlayer(p, snap);
                }, 2L);
                return;
            }
            returnDepositToPlayer(p, inv);
        }
    }
}
