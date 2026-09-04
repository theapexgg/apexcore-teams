package gg.theapex.core.gui;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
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
 * Sword Upgrade Forge — upgrades eligible diamond swords and axes by +1% PvP damage per level.
 *
 * Layout (27 slots, 3 rows):
 *   Row 0: decorative frame
 *   Row 1: [slot 9]border [slot 10]filler [slot 11]INPUT [slot 12]arrow [slot 13]PREVIEW
 *           [slot 14]filler [slot 15]CONFIRM [slot 16]filler [slot 17]border
 *   Row 2: decorative frame with [slot 22]CANCEL in centre
 */
public class SwordUpgradeGUI implements Listener {

    public static final String TITLE = ChatUtil.color("&8[&6&lSWORD UPGRADE&8]");

    public static final class SwordUpgradeHolder implements InventoryHolder {
        private final UUID playerUuid;
        private ItemStack inputItem = null;

        public SwordUpgradeHolder(UUID playerUuid) { this.playerUuid = playerUuid; }

        @Override public Inventory getInventory() { return null; }
        public UUID getPlayerUuid() { return playerUuid; }
        public ItemStack getInputItem() { return inputItem; }
        public void setInputItem(ItemStack item) { this.inputItem = item; }
    }

    private static final int SLOT_INPUT   = 11;
    private static final int SLOT_ARROW   = 12;
    private static final int SLOT_PREVIEW = 13;
    private static final int SLOT_CONFIRM = 15;
    private static final int SLOT_CANCEL  = 22;

    private final ApexCore plugin;
    private double upgradeCost;

    public SwordUpgradeGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.upgradeCost = plugin.getConfig().getDouble("sword-upgrades.costs.per-level", 12_000.0);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player) {
        SwordUpgradeHolder holder = new SwordUpgradeHolder(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, 27, TITLE);
        drawFrame(inv);
        drawInputArea(inv, null);
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.7f, 1.2f);
    }

    private void drawFrame(Inventory inv) {
        ItemStack gray  = pane((short) 7, "&8");
        ItemStack light = pane((short) 15, "&8");
        int[] borderSlots = {0, 1, 2, 3, 4, 5, 6, 7, 8, 18, 19, 20, 21, 22, 23, 24, 25, 26};
        for (int s : borderSlots) inv.setItem(s, gray);
        for (int s : new int[]{9, 10, 14, 16, 17}) inv.setItem(s, light);
    }

    private void drawInputArea(Inventory inv, ItemStack inputItem) {
        boolean hasInput   = inputItem != null && inputItem.getType() != Material.AIR;
        boolean canUpgrade = hasInput && isUpgradeable(inputItem);

        // Arrow divider
        inv.setItem(SLOT_ARROW, pane((short) 5, "&a→"));

        // Preview slot
        if (canUpgrade) {
            int current = getDamageBonus(inputItem);
            int target = Math.min(getWeaponDamageCap(), current + 1);
            ItemStack preview = inputItem.clone();
            ItemMeta m = preview.getItemMeta();
            List<String> l = new ArrayList<>(m != null && m.getLore() != null ? m.getLore() : new ArrayList<>());
            l.add("");
            l.add(ChatUtil.color("&7PvP Damage: &e+" + current + "% &8→ &a+" + target + "%"));
            l.add(ChatUtil.color("&7Upgrade cost: &6$" + String.format("%,.0f", upgradeCost)));
            if (m != null) {
                m.setLore(l);
                preview.setItemMeta(m);
            }
            inv.setItem(SLOT_PREVIEW, preview);
        } else if (hasInput) {
            inv.setItem(SLOT_PREVIEW, pane((short) 14, "&cInvalid item",
                    "&7This weapon cannot be upgraded."));
        } else {
            inv.setItem(SLOT_PREVIEW, pane((short) 8, "&7Place your sword or axe",
                    "&7Each upgrade adds &a+1% PvP damage",
                    "&7up to the configured hard cap."));
        }

        // Confirm button
        if (canUpgrade) {
            int current = getDamageBonus(inputItem);
            int target = Math.min(getWeaponDamageCap(), current + 1);
            inv.setItem(SLOT_CONFIRM, pane((short) 5, "&a&lCONFIRM UPGRADE",
                    "&7PvP Damage &8(+" + current + "%) &8→ &6(+" + target + "%)",
                    "&7Cost: &6$" + String.format("%,.0f", upgradeCost),
                    "",
                    "&eClick to upgrade!"));
        } else {
            inv.setItem(SLOT_CONFIRM, pane((short) 8, "&7&lUPGRADE",
                    "&8Place an eligible weapon first."));
        }

        // Cancel / close button
        inv.setItem(SLOT_CANCEL, pane((short) 14, "&c&lCANCEL", "&7Returns your item and closes."));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CLICK
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof SwordUpgradeHolder)) return;

        SwordUpgradeHolder holder = (SwordUpgradeHolder) top.getHolder();
        Player player = (Player) e.getWhoClicked();
        int raw  = e.getRawSlot();
        int topSize = top.getSize();
        boolean isTopClick    = raw < topSize;
        boolean isBottomClick = raw >= topSize;

        if (e.getClick() == ClickType.NUMBER_KEY
                || e.getClick() == ClickType.DOUBLE_CLICK
                || e.getAction() == InventoryAction.COLLECT_TO_CURSOR
                || e.getAction() == InventoryAction.HOTBAR_SWAP
                || e.getAction() == InventoryAction.HOTBAR_MOVE_AND_READD) {
            e.setCancelled(true);
            player.updateInventory();
            return;
        }

        if (isBottomClick) {
            // Let vanilla move from player inventory only when input is empty.
            if (!e.isShiftClick()) return;
            ItemStack clicked = e.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR) return;

            if (top.getItem(SLOT_INPUT) == null || top.getItem(SLOT_INPUT).getType() == Material.AIR) {
                e.setCancelled(false);
                Bukkit.getScheduler().runTask(plugin, () -> refreshGui(player, top, holder));
            } else {
                e.setCancelled(true);
            }
            return;
        }

        if (e.getSlot() == SLOT_INPUT) {
            // Safe path: let vanilla handle slot transfer, then redraw.
            e.setCancelled(false);
            Bukkit.getScheduler().runTask(plugin, () -> refreshGui(player, top, holder));
            return;
        }

        e.setCancelled(true);

        if (e.getSlot() == SLOT_CONFIRM) {
            handleConfirm(player, top, holder);
            return;
        }

        if (e.getSlot() == SLOT_CANCEL) {
            player.closeInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof SwordUpgradeHolder)) return;
        int topSize = top.getSize();

        for (int raw : e.getRawSlots()) {
            if (raw < topSize && raw != SLOT_INPUT) {
                e.setCancelled(true);
                return;
            }
        }

        // Allow drag into input slot only, then redraw.
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = (Player) e.getWhoClicked();
            SwordUpgradeHolder holder = (SwordUpgradeHolder) top.getHolder();
            refreshGui(player, top, holder);
        });
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        Inventory inv = e.getInventory();
        if (inv == null || !(inv.getHolder() instanceof SwordUpgradeHolder)) return;
        SwordUpgradeHolder holder = (SwordUpgradeHolder) inv.getHolder();
        Player player = (Player) e.getPlayer();
        returnInputItem(player, inv, holder);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CONFIRM
    // ─────────────────────────────────────────────────────────────────────────

    private void handleConfirm(Player player, Inventory inv, SwordUpgradeHolder holder) {
        ItemStack input = inv.getItem(SLOT_INPUT);
        if (input == null || input.getType() == Material.AIR) {
            player.sendMessage(ChatUtil.color("&cPlace an eligible weapon in the input slot first."));
            return;
        }
        if (!isUpgradeable(input)) {
            returnInputItem(player, inv, holder);
            player.sendMessage(ChatUtil.color("&cThat weapon cannot be upgraded here."));
            return;
        }

        // Refresh cost from config (in case of hot reload)
        upgradeCost = plugin.getConfig().getDouble("sword-upgrades.costs.per-level", 12_000.0);

        if (!plugin.getEconomyManager().has(player, upgradeCost)) {
            player.sendMessage(ChatUtil.color("&cYou need &6$" + String.format("%,.0f", upgradeCost)
                    + " &cto upgrade your weapon."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        plugin.getEconomyManager().withdraw(player, upgradeCost);
        int current = getDamageBonus(input);
        int target = Math.min(getWeaponDamageCap(), current + 1);
        ItemStack upgraded = applyDamageBonus(input.clone(), target);

        inv.setItem(SLOT_INPUT, upgraded);
        holder.setInputItem(upgraded);

        player.playSound(player.getLocation(), Sound.ANVIL_USE, 1f, 1.3f);
        player.sendMessage(ChatUtil.color("&6&lFORGE &8» &aWeapon upgraded to &6(+" + target + "%)&a!"));
        player.sendMessage(ChatUtil.color("&7Cost: &6$" + String.format("%,.0f", upgradeCost)));

        refreshGui(player, inv, holder);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    private void refreshGui(Player player, Inventory inv, SwordUpgradeHolder holder) {
        ItemStack inputItem = inv.getItem(SLOT_INPUT);
        if (inputItem != null && inputItem.getType() == Material.AIR) inputItem = null;
        holder.setInputItem(inputItem);
        drawInputArea(inv, inputItem);
        player.updateInventory();
    }

    private void returnInputItem(Player player, Inventory inv, SwordUpgradeHolder holder) {
        ItemStack input = inv.getItem(SLOT_INPUT);
        if (input == null || input.getType() == Material.AIR) return;
        inv.setItem(SLOT_INPUT, null);
        holder.setInputItem(null);
        Map<Integer, ItemStack> leftOver = player.getInventory().addItem(input);
        leftOver.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
    }

    private boolean isEligibleWeapon(ItemStack item) {
        if (item == null) return false;
        Material type = item.getType();
        return type == Material.DIAMOND_SWORD || type == Material.DIAMOND_AXE;
    }

    private boolean isUpgradeable(ItemStack item) {
        if (!isEligibleWeapon(item)) return false;
        String name = "";
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        }
        int bonus = getDamageBonus(item);
        if (bonus >= getWeaponDamageCap()) return false;
        if (bonus == 0 && (name == null || !name.toLowerCase().contains("armando"))) {
            return false;
        }
        return true;
    }

    private int getDamageBonus(ItemStack item) {
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey("apex_pvp_damage_bonus")) {
                return Math.max(0, nbt.getInteger("apex_pvp_damage_bonus"));
            }
        } catch (Exception ignored) {}
        return 0;
    }

    private ItemStack applyDamageBonus(ItemStack item, int bonus) {
        NBTItem nbt = new NBTItem(item);
        nbt.setInteger("apex_pvp_damage_bonus", Math.min(getWeaponDamageCap(), bonus));
        return nbt.getItem();
    }

    private int getWeaponDamageCap() {
        return Math.max(1, plugin.getConfig().getInt("combat-balance.weapon-damage-cap-percent", 7));
    }

    private static ItemStack pane(short data, String name, String... lore) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatUtil.color(name));
            if (lore.length > 0) {
                List<String> l = new ArrayList<>();
                for (String s : lore) l.add(ChatUtil.color(s));
                meta.setLore(l);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
