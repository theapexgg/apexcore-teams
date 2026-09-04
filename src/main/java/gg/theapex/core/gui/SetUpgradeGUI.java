package gg.theapex.core.gui;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/**
 * Set Upgrade GUI — redesigned to accept a single set piece dropped into a
 * dedicated input slot.  The player does NOT need to be wearing the set.
 *
 * Layout (27 slots):
 *   Row 0: all filler
 *   Row 1: filler | filler | INPUT(slot 11) | filler | filler | filler | CONFIRM(slot 15) | filler | filler
 *   Row 2: all filler   (CANCEL at slot 22, INFO at slot 24)
 *
 * Concretely:
 *   Slot 11 — input (player drops set piece here)
 *   Slot 13 — preview / info panel (auto-updated when item placed)
 *   Slot 15 — confirm upgrade button
 *   Slot 22 — cancel / close
 */
public class SetUpgradeGUI implements Listener {

    // ── GUI state per player ──────────────────────────────────────────────────
    public static final class SetUpgradeHolder implements InventoryHolder {
        private final UUID playerUuid;
        private ItemStack inputItem = null;  // Set piece placed by the player

        public SetUpgradeHolder(UUID playerUuid) { this.playerUuid = playerUuid; }

        public UUID getPlayerUuid()  { return playerUuid; }
        public ItemStack getInputItem() { return inputItem; }
        public void setInputItem(ItemStack item) { this.inputItem = item; }

        @Override public Inventory getInventory() { return null; }
    }

    // ── Slot constants ────────────────────────────────────────────────────────
    private static final int SLOT_INPUT   = 11;
    private static final int SLOT_INFO    = 13;
    private static final int SLOT_CONFIRM = 15;
    private static final int SLOT_CANCEL  = 22;

    private static final int GUI_SIZE = 27;
    public  static final String TITLE = ChatUtil.color("&8[&6&lSET UPGRADE&8]");

    private final ApexCore plugin;
    private final Map<Integer, Double> costs = new HashMap<>();

    public SetUpgradeGUI(ApexCore plugin) {
        this.plugin = plugin;
        reloadCosts();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private void reloadCosts() {
        costs.put(2, plugin.getConfig().getDouble("set-upgrades.costs.level2", 13_500.0));
        costs.put(3, plugin.getConfig().getDouble("set-upgrades.costs.level3", 16_500.0));
    }

    // ── Public entry point ────────────────────────────────────────────────────

    public void open(Player player) {
        reloadCosts();
        SetUpgradeHolder holder = new SetUpgradeHolder(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, GUI_SIZE, TITLE);
        fillFrame(inv);
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1.2f);
    }

    // ── Frame drawing ─────────────────────────────────────────────────────────

    /**
     * Draws the static frame around the input + action buttons.
     * If {@code set} and {@code level} are provided, also renders the info panel.
     *
     * Input slot starts empty so nothing decorative can be taken from the GUI.
     */
    private void fillFrame(Inventory inv) {
        ItemStack filler = pane((short) 7, " ");
        for (int i = 0; i < GUI_SIZE; i++) inv.setItem(i, filler);

        inv.setItem(SLOT_INPUT, null);

        ItemStack inputItem = null;
        inv.setItem(SLOT_INFO, buildInfoPanel(inputItem));

        SetBonus detectedSet   = null;
        int currentLevel       = (inputItem != null && detectedSet != null) ? detectLevel(inputItem) : 0;
        int targetLevel        = currentLevel + 1;
        double cost            = costs.getOrDefault(targetLevel, 0.0);
        boolean canUpgrade     = detectedSet != null && targetLevel <= 3;

        if (canUpgrade) {
            inv.setItem(SLOT_CONFIRM, pane((short) 5, "&a&lCONFIRM UPGRADE",
                    "&7Upgrade this piece to &eLv" + targetLevel,
                    "&7Cost: &6$" + String.format("%,.0f", cost),
                    "",
                    "&aClick to upgrade!"));
        } else {
            inv.setItem(SLOT_CONFIRM, pane((short) 8,
                    detectedSet == null ? "&7Place a set piece in the left slot" : "&cAlready max level (Lv3)",
                    "&7to see upgrade options."));
        }

        inv.setItem(SLOT_CANCEL, pane((short) 14, "&c&lCANCEL", "&7Returns your item and closes."));
    }

    // ── Item builders ─────────────────────────────────────────────────────────

    private ItemStack buildInfoPanel(ItemStack inputItem) {
        if (inputItem == null || inputItem.getType() == Material.AIR) {
            return pane((short) 3, "&7&lSET UPGRADE INFO",
                    "&7Drag a &6diamond set armor &7piece into",
                    "&7the empty slot on the left.",
                    "",
                    "&8You do &enot &8need to wear the full set.",
                    "&8One piece at a time per upgrade.");
        }

        if (!isDiamondArmor(inputItem)) {
            return pane((short) 14, "&c&lWRONG ITEM TYPE",
                    "&7Only &6diamond &7helmet, chestplate,",
                    "&7leggings, or boots from a set work here.");
        }

        SetBonus set = SetBonus.detectSetFromSinglePiece(inputItem);
        if (set == null) {
            return pane((short) 14, "&c&lNOT FROM A SET",
                    "&7That diamond piece is not part of an",
                    "&7APEX series set we upgrade here.");
        }

        int currentLevel = detectLevel(inputItem);
        int targetLevel  = currentLevel + 1;
        double cost      = costs.getOrDefault(targetLevel, 0.0);

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8Set Upgrade Preview"));
        lore.add(ChatUtil.color(""));
        lore.add(ChatUtil.color("&7Set: &e" + set.getName()));
        lore.add(ChatUtil.color("&7Current level: &6Lv" + currentLevel));

        if (targetLevel <= 3) {
            lore.add(ChatUtil.color("&7Upgrade to: &aLv" + targetLevel));
            lore.add(ChatUtil.color(""));
            lore.add(ChatUtil.color("&f&lCOST"));
            lore.add(ChatUtil.color("&7 | &6$" + String.format("%,.0f", cost)));
        } else {
            lore.add(ChatUtil.color("&a&lMAX LEVEL REACHED &8(Lv3)"));
        }

        ItemStack icon = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = icon.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&l" + set.getName().toUpperCase()));
        meta.setLore(lore);
        icon.setItemMeta(meta);
        return icon;
    }

    // ── Event handlers ────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Inventory top = event.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof SetUpgradeHolder)) return;

        Player player = (Player) event.getWhoClicked();
        SetUpgradeHolder holder = (SetUpgradeHolder) top.getHolder();
        int slot = event.getSlot();
        Inventory clickedInv = event.getClickedInventory();

        if (event.getClick() == ClickType.NUMBER_KEY
                || event.getClick() == ClickType.DOUBLE_CLICK
                || event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                || event.getAction() == InventoryAction.HOTBAR_SWAP
                || event.getAction() == InventoryAction.HOTBAR_MOVE_AND_READD) {
            event.setCancelled(true);
            player.updateInventory();
            return;
        }

        boolean isTopClick = clickedInv != null && clickedInv.equals(top);

        // ── Input slot — allow free placement and removal ─────────────────────
        if (isTopClick && slot == SLOT_INPUT) {
            event.setCancelled(false);  // let vanilla handle the item transfer
            // Schedule redraw after the tick so the item is physically in the slot
            Bukkit.getScheduler().runTask(plugin, () -> refreshGui(player, top, holder));
            return;
        }

        // ── Shift-click from player inventory into the GUI ────────────────────
        if (!isTopClick && event.getClickedInventory() != null) {
            // Only allow shift-clicks if the input slot is empty
            if (top.getItem(SLOT_INPUT) == null || top.getItem(SLOT_INPUT).getType() == Material.AIR) {
                event.setCancelled(false);
                Bukkit.getScheduler().runTask(plugin, () -> refreshGui(player, top, holder));
                return;
            }
            event.setCancelled(true);
            return;
        }

        // ── All other top-inventory clicks ────────────────────────────────────
        event.setCancelled(true);

        if (!isTopClick) return;

        if (slot == SLOT_CONFIRM) {
            handleConfirm(player, top, holder);
            return;
        }

        if (slot == SLOT_CANCEL) {
            returnInputItem(player, top, holder);
            player.closeInventory();
            return;
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Inventory top = event.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof SetUpgradeHolder)) return;

        int topSize = top.getSize();
        for (int raw : event.getRawSlots()) {
            // Allow drags only into the input slot (raw == SLOT_INPUT) or player inventory
            if (raw < topSize && raw != SLOT_INPUT) {
                event.setCancelled(true);
                return;
            }
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player p = (Player) event.getWhoClicked();
            SetUpgradeHolder holder = (SetUpgradeHolder) top.getHolder();
            refreshGui(p, top, holder);
        });
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Inventory inv = event.getInventory();
        if (inv == null || !(inv.getHolder() instanceof SetUpgradeHolder)) return;

        Player player = (Player) event.getPlayer();
        SetUpgradeHolder holder = (SetUpgradeHolder) inv.getHolder();
        // Return any item still in the input slot
        returnInputItem(player, inv, holder);
    }

    // ── Confirm upgrade logic ─────────────────────────────────────────────────

    private void handleConfirm(Player player, Inventory inv, SetUpgradeHolder holder) {
        ItemStack input = inv.getItem(SLOT_INPUT);
        if (input == null || input.getType() == Material.AIR) {
            player.sendMessage(ChatUtil.color("&cPut a diamond set piece in the left slot first."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (!isDiamondArmor(input)) {
            player.sendMessage(ChatUtil.color("&cOnly &6diamond set armor &ccan be upgraded here."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        SetBonus set = SetBonus.detectSetFromSinglePiece(input);
        if (set == null) {
            player.sendMessage(ChatUtil.color("&cThat diamond piece is not from an upgradeable set."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        int currentLevel = detectLevel(input);
        int targetLevel  = currentLevel + 1;

        if (targetLevel > 3) {
            player.sendMessage(ChatUtil.color("&cThis piece is already at max level (Lv3)."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        reloadCosts();
        double cost = costs.getOrDefault(targetLevel, 0.0);
        if (!plugin.getEconomyManager().has(player, cost)) {
            player.sendMessage(ChatUtil.color("&cYou need &6$" + String.format("%,.0f", cost) + " &cto upgrade."));
            player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.8f);
            return;
        }

        // Deduct cost and create upgraded piece
        plugin.getEconomyManager().withdraw(player, cost);
        ItemStack upgraded = plugin.getItemManager().createUpgradedSetPiece(set, input.getType(), targetLevel, input);
        upgraded.setDurability(input.getDurability());
        upgraded = plugin.getItemManager().mergeDonorOntoUpgradedSetPiece(upgraded, input);

        // Put the upgraded piece back in the input slot
        inv.setItem(SLOT_INPUT, upgraded);
        refreshGui(player, inv, holder);

        player.sendMessage(ChatUtil.color("&6&lSET &8» &aUpgraded piece to &eLv" + targetLevel
                + " &8[&e" + set.getName() + "&8]&a! Take it from the slot."));
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1f);

        // Trigger set re-evaluation if the player is wearing matching pieces
        plugin.getSetBonusManager().reevaluateSet(player);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Re-renders the info panel and confirm button based on what is in the input slot. */
    private void refreshGui(Player player, Inventory inv, SetUpgradeHolder holder) {
        ItemStack inputItem = inv.getItem(SLOT_INPUT);
        if (inputItem != null && inputItem.getType() == Material.AIR) inputItem = null;

        if (inputItem != null && !isValidUpgradeInput(inputItem)) {
            inv.setItem(SLOT_INPUT, null);
            Map<Integer, ItemStack> leftOver = player.getInventory().addItem(inputItem);
            for (ItemStack excess : leftOver.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), excess);
            }
            if (!isDiamondArmor(inputItem)) {
                player.sendMessage(ChatUtil.color("&cOnly &6diamond set armor &cbelongs in that slot."));
            } else {
                player.sendMessage(ChatUtil.color("&cThat diamond piece is not from an upgradeable set."));
            }
            inputItem = null;
        }

        // Redraw everything except the input slot itself
        ItemStack filler = pane((short) 7, " ");
        for (int i = 0; i < GUI_SIZE; i++) {
            if (i == SLOT_INPUT) continue; // don't overwrite the player's item
            inv.setItem(i, filler);
        }

        inv.setItem(SLOT_INFO, buildInfoPanel(inputItem));

        SetBonus detectedSet = (inputItem != null) ? SetBonus.detectSetFromSinglePiece(inputItem) : null;
        int currentLevel     = (inputItem != null && detectedSet != null) ? detectLevel(inputItem) : 0;
        int targetLevel      = currentLevel + 1;
        double cost          = costs.getOrDefault(targetLevel, 0.0);
        boolean canUpgrade   = detectedSet != null && targetLevel <= 3;

        if (canUpgrade) {
            inv.setItem(SLOT_CONFIRM, pane((short) 5, "&a&lCONFIRM UPGRADE",
                    "&7Upgrade this piece to &eLv" + targetLevel,
                    "&7Cost: &6$" + String.format("%,.0f", cost),
                    "",
                    "&aClick to upgrade!"));
        } else {
            inv.setItem(SLOT_CONFIRM, pane((short) 8,
                    detectedSet == null ? "&7Place a set piece on the left" : "&cMax level reached (Lv3)",
                    "&7to see upgrade options."));
        }

        inv.setItem(SLOT_CANCEL, pane((short) 14, "&c&lCANCEL", "&7Returns your item and closes."));
        player.updateInventory();
    }

    /** Level from NBT when present, else lore/display heuristics (default 1). */
    private int detectLevel(ItemStack item) {
        if (item == null) return 1;
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey(SetBonus.NBT_TAG_SET_LEVEL)) {
                int lv = nbt.getInteger(SetBonus.NBT_TAG_SET_LEVEL);
                if (lv >= 1 && lv <= 3) return lv;
            }
        } catch (Throwable ignored) { }

        if (!item.hasItemMeta()) return 1;
        ItemMeta meta = item.getItemMeta();
        if (meta.hasLore()) {
            for (String line : meta.getLore()) {
                int level = parseLevelText(line);
                if (level > 0) return level;
            }
        }
        if (meta.hasDisplayName()) {
            int level = parseLevelText(meta.getDisplayName());
            if (level > 0) return level;
        }
        return 1;
    }

    private int parseLevelText(String raw) {
        if (raw == null) return 0;
        String stripped = org.bukkit.ChatColor.stripColor(raw).toLowerCase();
        if (!stripped.contains("level") && !stripped.contains("lv")) return 0;
        if (stripped.contains("3")) return 3;
        if (stripped.contains("2")) return 2;
        if (stripped.contains("1")) return 1;
        return 0;
    }

    private static boolean isDiamondArmor(ItemStack it) {
        if (it == null) return false;
        Material m = it.getType();
        return m == Material.DIAMOND_HELMET || m == Material.DIAMOND_CHESTPLATE
                || m == Material.DIAMOND_LEGGINGS || m == Material.DIAMOND_BOOTS;
    }

    private static boolean isValidUpgradeInput(ItemStack it) {
        return isDiamondArmor(it) && SetBonus.detectSetFromSinglePiece(it) != null;
    }

    /** Returns the input slot item to the player's inventory (or drops it). */
    private void returnInputItem(Player player, Inventory inv, SetUpgradeHolder holder) {
        ItemStack input = inv.getItem(SLOT_INPUT);
        if (input == null || input.getType() == Material.AIR) return;
        inv.setItem(SLOT_INPUT, null);
        Map<Integer, ItemStack> leftOver = player.getInventory().addItem(input);
        for (ItemStack excess : leftOver.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), excess);
        }
    }

    private ItemStack pane(short data, String name, String... loreLines) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        if (loreLines.length > 0) {
            List<String> lore = new ArrayList<>();
            for (String line : loreLines) lore.add(ChatUtil.color(line));
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
        return item;
    }
}
