package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.LogUtil;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public class TradeManager {

    private final ApexCore plugin;
    private final Map<UUID, UUID> invites = new HashMap<>(); // Sender -> Target
    private final Map<UUID, TradeSession> activeTrades = new HashMap<>(); // Player -> Session

    public TradeManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    // --- Invitation Logic ---

    public void sendInvite(Player sender, Player target) {
        if (sender.getUniqueId().equals(target.getUniqueId())) {
            sender.sendMessage(ChatColor.RED + "You cannot trade with yourself.");
            return;
        }

        if (activeTrades.containsKey(sender.getUniqueId()) || activeTrades.containsKey(target.getUniqueId())) {
            sender.sendMessage(ChatColor.RED + "One of you is already in a trade.");
            return;
        }

        if (invites.containsKey(sender.getUniqueId())) {
            sender.sendMessage(ChatColor.RED + "You already have a pending request. Wait for it to expire.");
            return;
        }

        invites.put(sender.getUniqueId(), target.getUniqueId());

        // --- SENDER MESSAGE ---
        sender.sendMessage(ChatColor.GREEN + "Sent trade request to " + target.getName() + ".");

        // --- TARGET MESSAGE (Clickable) ---
        target.playSound(target.getLocation(), Sound.ORB_PICKUP, 1f, 1f);
        target.sendMessage(ChatColor.DARK_GRAY + "§m---------------------------");
        target.sendMessage(ChatColor.YELLOW + sender.getName() + " §7wants to trade with you");
        target.sendMessage("");
        sendClickableCommand(target, "/trade accept", "§e§l[CLICK TO ACCEPT]");

        target.sendMessage(ChatColor.DARK_GRAY + "§m---------------------------");

        // Expire invite after 30 seconds
        new BukkitRunnable() {
            @Override
            public void run() {
                if (invites.containsKey(sender.getUniqueId()) && invites.get(sender.getUniqueId()).equals(target.getUniqueId())) {
                    invites.remove(sender.getUniqueId());
                    if (sender.isOnline()) sender.sendMessage(ChatColor.YELLOW + "Trade request to " + target.getName() + " expired.");
                }
            }
        }.runTaskLater(plugin, 600L);
    }

    public void acceptInvite(Player acceptor) {
        UUID senderUUID = null;

        // Find who invited this player
        for (Map.Entry<UUID, UUID> entry : invites.entrySet()) {
            if (entry.getValue().equals(acceptor.getUniqueId())) {
                senderUUID = entry.getKey();
                break;
            }
        }

        if (senderUUID == null) {
            acceptor.sendMessage(ChatColor.RED + "You have no pending trade requests.");
            return;
        }

        Player sender = Bukkit.getPlayer(senderUUID);
        if (sender == null || !sender.isOnline()) {
            acceptor.sendMessage(ChatColor.RED + "The player who invited you is offline.");
            invites.remove(senderUUID);
            return;
        }

        invites.remove(senderUUID);
        startTrade(sender, acceptor);
    }

    private void sendClickableCommand(Player p, String command, String text) {
        TextComponent message = new TextComponent(ChatColor.translateAlternateColorCodes('&', text));
        message.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        message.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatColor.GREEN + "Click to accept trade").create()));
        p.spigot().sendMessage(message);
    }

    public void startTrade(Player p1, Player p2) {
        TradeSession session = new TradeSession(p1, p2);
        activeTrades.put(p1.getUniqueId(), session);
        activeTrades.put(p2.getUniqueId(), session);
        session.open();
    }

    public TradeSession getTrade(Player p) {
        return activeTrades.get(p.getUniqueId());
    }

    public boolean hasActiveTrade(Player p) {
        return activeTrades.containsKey(p.getUniqueId());
    }

    public void removeTrade(Player p) {
        activeTrades.remove(p.getUniqueId());
    }

    public void cancelAll() {
        for (TradeSession session : new HashSet<>(activeTrades.values())) {
            session.cancel("Server Reload");
        }
        activeTrades.clear();
    }

    private ItemStack createItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        if (lore.length > 0) {
            List<String> l = new ArrayList<>();
            for (String line : lore) l.add(ChatColor.translateAlternateColorCodes('&', line));
            meta.setLore(l);
        }
        item.setItemMeta(meta);
        return item;
    }

    // ==========================================
    // INNER CLASS: Trade Session (The GUI)
    // ==========================================
    public class TradeSession {
        private final Player p1;
        private final Player p2;
        private final Inventory gui;
        private boolean p1Ready = false;
        private boolean p2Ready = false;
        private boolean countingDown = false;
        private BukkitRunnable countdownTask;

        // Slot Mapping (20 slots each)
        private final List<Integer> p1Slots = Arrays.asList(0,1,2,3, 9,10,11,12, 18,19,20,21, 27,28,29,30, 36,37,38,39);
        private final List<Integer> p2Slots = Arrays.asList(5,6,7,8, 14,15,16,17, 23,24,25,26, 32,33,34,35, 41,42,43,44);

        private final int STATUS_SLOT_P1 = 48;
        private final int STATUS_SLOT_P2 = 50;

        public TradeSession(Player p1, Player p2) {
            this.p1 = p1;
            this.p2 = p2;
            this.gui = Bukkit.createInventory(null, 54, ChatColor.DARK_GRAY + "Trade: " + p1.getName() + " vs " + p2.getName());
            setupGUI();
        }

        private void setupGUI() {
            ItemStack divider = createItem(Material.STAINED_GLASS_PANE, 15, " ");
            for (int i = 4; i < 54; i += 9) gui.setItem(i, divider);

            ItemStack filler = createItem(Material.STAINED_GLASS_PANE, 7, " ");
            for (int i = 45; i < 54; i++) {
                if (i != STATUS_SLOT_P1 && i != STATUS_SLOT_P2) {
                    gui.setItem(i, filler);
                }
            }

            updateStatusButtons();
        }

        public Inventory getGUI() { return gui; }
        public boolean isCountingDown() { return countingDown; }
        public int getStatusSlot(Player p) { return p.equals(p1) ? STATUS_SLOT_P1 : STATUS_SLOT_P2; }

        public void open() {
            p1.openInventory(gui);
            p2.openInventory(gui);
            p1.playSound(p1.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            p2.playSound(p2.getLocation(), Sound.LEVEL_UP, 1f, 1f);
        }

        public boolean isMySlot(Player clicker, int slot) {
            if (clicker.equals(p1)) return p1Slots.contains(slot);
            if (clicker.equals(p2)) return p2Slots.contains(slot);
            return false;
        }

        /**
         * Safely adds an item to the player's trade slots.
         * Used for Shift-Clicking. This method REMOVES items from the player's inventory
         * using the exact Raw Slot ID to prevent "wrong stack removal" bugs.
         *
         * @param p The player moving the item
         * @param item The item being moved
         * @param sourceSlot The RAW slot index in the InventoryView where the item resides
         */
        public boolean tryAddItem(Player p, ItemStack item, int sourceSlot) {
            if (item == null || item.getType() == Material.AIR) return false;

            List<Integer> slots = p.equals(p1) ? p1Slots : p2Slots;
            ItemStack toMove = item.clone();
            int originalAmount = toMove.getAmount();

            // 1. Try to stack existing items first
            for (int slot : slots) {
                ItemStack current = gui.getItem(slot);
                if (current != null && current.isSimilar(toMove)) {
                    int space = current.getMaxStackSize() - current.getAmount();
                    if (space > 0) {
                        int toAdd = Math.min(space, toMove.getAmount());
                        current.setAmount(current.getAmount() + toAdd);
                        toMove.setAmount(toMove.getAmount() - toAdd);
                        gui.setItem(slot, current);
                        if (toMove.getAmount() <= 0) break;
                    }
                }
            }

            // 2. Try empty slots
            if (toMove.getAmount() > 0) {
                for (int slot : slots) {
                    if (gui.getItem(slot) == null || gui.getItem(slot).getType() == Material.AIR) {
                        gui.setItem(slot, toMove.clone());
                        toMove.setAmount(0);
                        break;
                    }
                }
            }

            // 3. Calculate how much was actually moved
            int moved = originalAmount - toMove.getAmount();
            if (moved > 0) {
                // HARDENED LOGIC: Remove from the actual inventory slot via View ID
                // Previously: p.getInventory().first(item) -> Risky!
                // Now: p.getOpenInventory().getItem(sourceSlot) -> Exact!

                ItemStack sourceItem = p.getOpenInventory().getItem(sourceSlot);

                // Sanity Check: Ensure the item in the slot hasn't magically changed
                if (sourceItem != null && sourceItem.getType() != Material.AIR) {
                    if (moved >= sourceItem.getAmount()) {
                        p.getOpenInventory().setItem(sourceSlot, null);
                    } else {
                        sourceItem.setAmount(sourceItem.getAmount() - moved);
                        p.getOpenInventory().setItem(sourceSlot, sourceItem);
                    }
                }

                p.updateInventory(); // Force 1.8 sync to prevent ghost items
                return true;
            }

            return false;
        }

        public void onAction() {
            if (p1Ready || p2Ready) {
                p1Ready = false;
                p2Ready = false;
                updateStatusButtons();

                if (countingDown) {
                    countingDown = false;
                    if (countdownTask != null) countdownTask.cancel();

                    ItemStack divider = createItem(Material.STAINED_GLASS_PANE, 15, " ");
                    for (int i = 4; i < 54; i += 9) gui.setItem(i, divider);

                    p1.playSound(p1.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    p2.playSound(p2.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                }
            }
        }

        public void toggleReady(Player clicker) {
            if (countingDown) return;
            if (clicker.equals(p1)) p1Ready = !p1Ready;
            else if (clicker.equals(p2)) p2Ready = !p2Ready;

            clicker.playSound(clicker.getLocation(), Sound.CLICK, 1f, 1f);
            updateStatusButtons();
            checkStart();
        }

        public void cancel(String reason) {
            activeTrades.remove(p1.getUniqueId());
            activeTrades.remove(p2.getUniqueId());

            if (countingDown && countdownTask != null) countdownTask.cancel();

            List<ItemStack> p1Items = collectItems(p1Slots);
            List<ItemStack> p2Items = collectItems(p2Slots);
            gui.clear();

            for (ItemStack is : p1Items) giveOrDrop(p1, is);
            for (ItemStack is : p2Items) giveOrDrop(p2, is);

            closeSafely(p1);
            closeSafely(p2);

            p1.sendMessage(ChatColor.RED + "Trade Cancelled: " + reason);
            p1.playSound(p1.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            p2.sendMessage(ChatColor.RED + "Trade Cancelled: " + reason);
            p2.playSound(p2.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
        }

        private void closeSafely(Player p) {
            if (p.getOpenInventory() != null && p.getOpenInventory().getTopInventory().equals(gui)) {
                p.closeInventory();
            }
        }

        private void giveOrDrop(Player p, ItemStack item) {
            if (p.getInventory().firstEmpty() != -1) {
                p.getInventory().addItem(item);
            } else {
                p.getWorld().dropItemNaturally(p.getLocation(), item);
            }
        }

        private void updateStatusButtons() {
            gui.setItem(STATUS_SLOT_P1, createItem(
                    Material.STAINED_CLAY,
                    p1Ready ? 5 : 14,
                    p1Ready ? "&a&l" + p1.getName() + " IS READY" : "&c&l" + p1.getName() + " NOT READY",
                    "&7Click to toggle status"
            ));
            gui.setItem(STATUS_SLOT_P2, createItem(
                    Material.STAINED_CLAY,
                    p2Ready ? 5 : 14,
                    p2Ready ? "&a&l" + p2.getName() + " IS READY" : "&c&l" + p2.getName() + " NOT READY",
                    "&7Click to toggle status"
            ));
        }

        private void checkStart() {
            if (p1Ready && p2Ready) {
                countingDown = true;
                countdownTask = new BukkitRunnable() {
                    int seconds = 3;
                    @Override
                    public void run() {
                        if (!p1.isOnline() || !p2.isOnline()) {
                            cancel();
                            return;
                        }

                        if (seconds > 0) {
                            p1.playSound(p1.getLocation(), Sound.NOTE_PLING, 1f, 2f);
                            p2.playSound(p2.getLocation(), Sound.NOTE_PLING, 1f, 2f);

                            ItemStack glass = createItem(Material.STAINED_GLASS_PANE, 5, "&a&lTRADING IN " + seconds + "...");
                            for (int i = 4; i < 54; i += 9) gui.setItem(i, glass);

                            seconds--;
                        } else {
                            completeTrade();
                            this.cancel();
                        }
                    }
                };
                countdownTask.runTaskTimer(plugin, 0L, 20L);
            }
        }

        private void completeTrade() {
            // Remove from map BEFORE closing to prevent onClose recursion
            activeTrades.remove(p1.getUniqueId());
            activeTrades.remove(p2.getUniqueId());

            List<ItemStack> fromP1 = collectItems(p1Slots);
            List<ItemStack> fromP2 = collectItems(p2Slots);

            // LOG IT BEFORE CLEARING
            LogUtil.logTrade(p1.getName(), fromP1, p2.getName(), fromP2);

            gui.clear();

            for (ItemStack item : fromP1) giveOrDrop(p2, item);
            for (ItemStack item : fromP2) giveOrDrop(p1, item);
            p1.playSound(p1.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
            p2.playSound(p2.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);

            p1.closeInventory();
            p2.closeInventory();
        }

        private List<ItemStack> collectItems(List<Integer> slots) {
            List<ItemStack> items = new ArrayList<>();
            for (int slot : slots) {
                ItemStack item = gui.getItem(slot);
                if (item != null && item.getType() != Material.AIR) {
                    items.add(item.clone());
                }
            }
            return items;
        }
    }
}
