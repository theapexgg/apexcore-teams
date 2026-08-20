package gg.theapex.core.duels;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.DuelKitManager;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class DuelKitSelectorGUI implements Listener {

    /** Used by {@link gg.theapex.core.listeners.GUIListener} for title-based protection. */
    public static final String TITLE_PREFIX = ChatUtil.color("&8» &6DUEL &8— ");

    private static final int INV_SIZE = 27;
    private static final int HEADER_SLOT = 4;
    private static final int CANCEL_SLOT = 22;
    private static final int PREV_SLOT = 18;
    private static final int NEXT_SLOT = 26;

    /** Middle row of the 3-row invite menu. */
    private static final int[] KIT_SLOTS = { 10, 11, 12, 13, 14, 15, 16 };

    private final ApexCore plugin;
    private final Map<UUID, UUID> pendingInvites = new HashMap<>();
    private final Map<UUID, Integer> invitePages = new HashMap<>();

    public DuelKitSelectorGUI(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player sender, Player target) {
        pendingInvites.put(sender.getUniqueId(), target.getUniqueId());
        invitePages.put(sender.getUniqueId(), 0);
        render(sender, target);
    }

    public static String buildTitle(Player target) {
        String name = target.getName();
        int maxName = 32 - ChatColor.stripColor(TITLE_PREFIX).length();
        if (name.length() > maxName) {
            name = name.substring(0, Math.max(1, maxName));
        }
        return TITLE_PREFIX + ChatUtil.color("&e" + name);
    }

    private void render(Player sender, Player target) {
        UUID senderId = sender.getUniqueId();
        int page = invitePages.getOrDefault(senderId, 0);
        List<String> kitIds = plugin.getDuelKitManager().getSelectableKitIds();
        int perPage = KIT_SLOTS.length;
        int startIdx = page * perPage;
        int totalPages = Math.max(1, (int) Math.ceil(kitIds.size() / (double) perPage));

        SelectorHolder holder = new SelectorHolder(page, totalPages);
        Inventory gui = Bukkit.createInventory(holder, INV_SIZE, buildTitle(target));
        holder.setInventory(gui);

        fillBorders(gui);

        for (int i = 0; i < perPage; i++) {
            int dataIdx = startIdx + i;
            if (dataIdx < kitIds.size()) {
                String kitId = kitIds.get(dataIdx);
                gui.setItem(KIT_SLOTS[i], buildKitItem(kitId));
                holder.getSlotToKit().put(KIT_SLOTS[i], kitId);
            }
        }

        gui.setItem(HEADER_SLOT, buildHeaderItem(sender, target, page, totalPages));
        gui.setItem(CANCEL_SLOT, buildCancelItem());

        if (page > 0) {
            gui.setItem(PREV_SLOT, new ItemBuilder(Material.ARROW)
                    .setName("&e◄ Previous")
                    .setLore("&7Page " + page + "/" + totalPages)
                    .build());
        }
        if (page + 1 < totalPages) {
            gui.setItem(NEXT_SLOT, new ItemBuilder(Material.ARROW)
                    .setName("&eNext ►")
                    .setLore("&7Page " + (page + 2) + "/" + totalPages)
                    .build());
        }

        sender.openInventory(gui);
        sender.playSound(sender.getLocation(), Sound.CHEST_OPEN, 0.8f, 1.1f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof SelectorHolder)) return;

        event.setCancelled(true);
        Player sender = (Player) event.getWhoClicked();
        SelectorHolder gui = (SelectorHolder) holder;
        int slot = event.getRawSlot();
        int topSize = event.getView().getTopInventory().getSize();
        if (slot < 0 || slot >= topSize) return;

        if (slot == PREV_SLOT && gui.getPage() > 0) {
            UUID targetId = pendingInvites.get(sender.getUniqueId());
            if (targetId == null) return;
            Player target = Bukkit.getPlayer(targetId);
            if (target == null) return;
            invitePages.put(sender.getUniqueId(), gui.getPage() - 1);
            render(sender, target);
            return;
        }
        if (slot == NEXT_SLOT && gui.getPage() + 1 < gui.getTotalPages()) {
            UUID targetId = pendingInvites.get(sender.getUniqueId());
            if (targetId == null) return;
            Player target = Bukkit.getPlayer(targetId);
            if (target == null) return;
            invitePages.put(sender.getUniqueId(), gui.getPage() + 1);
            render(sender, target);
            return;
        }

        if (slot == CANCEL_SLOT) {
            pendingInvites.remove(sender.getUniqueId());
            invitePages.remove(sender.getUniqueId());
            plugin.getDuelManager().clearPendingWager(sender);
            sender.closeInventory();
            sender.sendMessage(cc("&c✖ Duel invite cancelled."));
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR
                || clicked.getType() == Material.STAINED_GLASS_PANE) return;

        String kitId = gui.getSlotToKit().get(slot);
        if (kitId == null) return;

        UUID targetUUID = pendingInvites.remove(sender.getUniqueId());
        invitePages.remove(sender.getUniqueId());
        if (targetUUID == null) {
            sender.closeInventory();
            return;
        }

        Player target = Bukkit.getPlayer(targetUUID);
        if (target == null || !target.isOnline()) {
            sender.closeInventory();
            sender.sendMessage(cc("&c✖ Player went offline!"));
            return;
        }

        sender.closeInventory();

        DuelManager dm = plugin.getDuelManager();
        if (dm.isInDuel(sender)) {
            sender.sendMessage(cc("&cYou are already in a duel!"));
            return;
        }
        if (dm.isInDuel(target)) {
            sender.sendMessage(cc("&c" + target.getName() + " is already in a duel!"));
            return;
        }
        if (dm.isSentRequest(sender)) {
            sender.sendMessage(cc("&cYou already have a pending request! &7(/duel deny)"));
            return;
        }

        sendInvite(sender, target, kitId);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (!(holder instanceof SelectorHolder)) return;
        UUID senderId = event.getPlayer().getUniqueId();
        if (pendingInvites.remove(senderId) != null && event.getPlayer() instanceof Player) {
            invitePages.remove(senderId);
            plugin.getDuelManager().clearPendingWager((Player) event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof SelectorHolder)) return;
        event.setCancelled(true);
    }

    private void sendInvite(Player sender, Player target, String kitId) {
        DuelManager dm = plugin.getDuelManager();
        double wager = dm.getPendingWager(sender);
        if (wager > 0) {
            dm.sendRequest(sender, target, kitId, wager);
        } else {
            dm.sendRequest(sender, target, kitId);
        }
    }

    private ItemStack buildHeaderItem(Player sender, Player target, int page, int totalPages) {
        List<String> lore = new ArrayList<>();
        lore.add("");
        double wager = plugin.getDuelManager().getPendingWager(sender);
        if (wager > 0) {
            lore.add(cc("&7Wager: &6$" + String.format("%.0f", wager)));
        }
        if (totalPages > 1) {
            lore.add(cc("&7Page &e" + (page + 1) + "&7/&e" + totalPages));
        }
        lore.add(cc("&7Select a kit below to send the invite."));
        lore.add("");

        return new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                .setSkullOwner(target.getName())
                .setName("&6&lChallenge &e" + target.getName())
                .setLore(lore)
                .build();
    }

    private ItemStack buildKitItem(String kitId) {
        StoredDuelKit kit = plugin.getDuelKitManager().resolve(kitId);
        Material icon = kit.getIcon() != null ? kit.getIcon() : Material.CHEST;
        ItemStack item = new ItemStack(icon);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(cc("&e&l" + kit.getDisplayName()));

        List<String> lore = new ArrayList<>();
        if (kit.isCustom()) {
            lore.add(cc("&dCustom kit"));
            lore.add("");
        }

        String desc = kit.getDescription();
        if (desc != null && !desc.isEmpty()) {
            lore.add(cc("&7" + desc));
        } else {
            lore.add(cc("&7Standard duel loadout."));
        }

        lore.add("");
        lore.add(cc("&a▶ Click to send invite!"));

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    @SuppressWarnings("deprecation")
    private ItemStack buildCancelItem() {
        return new ItemBuilder(Material.WOOL, 1, (short) 14)
                .setName("&c&lCancel")
                .setLore("&7Click to cancel the invite.")
                .build();
    }

    private void fillBorders(Inventory inv) {
        ItemStack dark = glassPane((short) 15);
        ItemStack border = glassPane((short) 7);
        ItemStack accent = glassPane((short) 4);
        int lastRow = 18;
        for (int i = 0; i < INV_SIZE; i++) {
            if (i < 9 || i >= lastRow) {
                boolean isCorner = (i == 0 || i == 8 || i == lastRow || i == lastRow + 8);
                inv.setItem(i, isCorner ? accent : border);
            } else if (i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, border);
            } else {
                inv.setItem(i, dark);
            }
        }
    }

    private ItemStack glassPane(short data) {
        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = pane.getItemMeta();
        meta.setDisplayName(" ");
        pane.setItemMeta(meta);
        return pane;
    }

    private String cc(String s) {
        return ChatUtil.color(s);
    }

    public static class SelectorHolder implements InventoryHolder {
        private Inventory inventory;
        private final int page;
        private final int totalPages;
        private final Map<Integer, String> slotToKit = new HashMap<>();

        SelectorHolder(int page, int totalPages) {
            this.page = page;
            this.totalPages = totalPages;
        }

        void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        int getPage() {
            return page;
        }

        int getTotalPages() {
            return totalPages;
        }

        Map<Integer, String> getSlotToKit() {
            return slotToKit;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
