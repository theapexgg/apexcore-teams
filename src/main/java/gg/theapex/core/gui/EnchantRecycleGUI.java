package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.CustomEnchantUtil;
import gg.theapex.core.utils.ExperienceManager;
import gg.theapex.core.utils.GuiTitles;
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
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dump leftover CE / mystery books and CE gear for a scrap of XP. Salvage only —
 * payout is capped below table cost so enchanting then recycling cannot print levels.
 * Gear with custom enchants is destroyed (same per-CE rates as books).
 */
public class EnchantRecycleGUI implements Listener {

    public static final String TITLE = GuiTitles.action("RECYCLE");

    private static final int SLOT_HEADER = 4;
    private static final int SLOT_BACK = 45;
    private static final int SLOT_CONFIRM = 49;

    /** Hard ceiling per book. Table cost is 8+ (30 with shelves); never pay enough to farm. */
    private static final int HARD_MAX_LEVELS_PER_BOOK = 2;

    private static final int[] INPUT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private static final Set<Integer> INPUT_SET = new HashSet<Integer>();

    static {
        for (int s : INPUT_SLOTS) {
            INPUT_SET.add(s);
        }
    }

    public static final class RecycleHolder implements InventoryHolder {
        private final UUID playerUuid;
        private boolean confirmed;
        private boolean silentClose;
        private boolean refunded;

        public RecycleHolder(UUID playerUuid) {
            this.playerUuid = playerUuid;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }

        public UUID getPlayerUuid() {
            return playerUuid;
        }

        public boolean isConfirmed() {
            return confirmed;
        }

        public void setConfirmed(boolean confirmed) {
            this.confirmed = confirmed;
        }

        public boolean isSilentClose() {
            return silentClose;
        }

        public void setSilentClose(boolean silentClose) {
            this.silentClose = silentClose;
        }

        public boolean isRefunded() {
            return refunded;
        }

        public void setRefunded(boolean refunded) {
            this.refunded = refunded;
        }
    }

    private final ApexCore plugin;

    public EnchantRecycleGUI(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player) {
        if (player == null) return;

        RecycleHolder holder = new RecycleHolder(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE);
        drawChrome(inv);
        inv.setItem(SLOT_HEADER, buildHeader());
        inv.setItem(SLOT_BACK, buildBack());
        inv.setItem(SLOT_CONFIRM, buildConfirm(0, 0));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.7f, 1.2f);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof RecycleHolder)) return;

        RecycleHolder holder = (RecycleHolder) top.getHolder();
        if (!(e.getWhoClicked() instanceof Player)) {
            e.setCancelled(true);
            return;
        }
        Player player = (Player) e.getWhoClicked();
        if (!player.getUniqueId().equals(holder.getPlayerUuid())) {
            e.setCancelled(true);
            return;
        }

        int raw = e.getRawSlot();
        int topSize = top.getSize();

        // Bottom inventory: allow shift-click of valid stacks into empty input slots.
        if (raw >= topSize) {
            if (e.isShiftClick()) {
                ItemStack clicked = e.getCurrentItem();
                if (!isRecyclable(clicked)) {
                    e.setCancelled(true);
                    return;
                }
                ItemStack moved = tryDeposit(top, clicked);
                if (moved == null) {
                    e.setCancelled(true);
                    return;
                }
                e.setCancelled(true);
                if (moved.getAmount() <= 0) {
                    e.setCurrentItem(null);
                } else {
                    e.setCurrentItem(moved);
                }
                refreshConfirm(top);
                player.updateInventory();
                return;
            }
            // Normal bottom clicks stay free (cursor pickup etc.)
            return;
        }

        e.setCancelled(true);
        int slot = e.getSlot();

        if (slot == SLOT_BACK) {
            holder.setSilentClose(true);
            player.closeInventory();
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                @Override
                public void run() {
                    if (player.isOnline() && plugin.getEnchantListCommand() != null) {
                        plugin.getEnchantListCommand().openEnchantMenu(player, 1);
                    }
                }
            });
            return;
        }

        if (slot == SLOT_CONFIRM) {
            confirm(player, top, holder);
            return;
        }

        if (!INPUT_SET.contains(slot)) return;

        ItemStack cursor = e.getCursor();
        ItemStack current = e.getCurrentItem();

        // Place cursor book into empty / swap with valid book
        if (cursor != null && cursor.getType() != Material.AIR) {
            if (!isRecyclable(cursor)) {
                player.sendMessage(ChatUtil.channel("ENCHANT")
                        + ChatUtil.color("&cOnly CE books, mystery books, or items with custom enchants."));
                return;
            }
            if (current != null && current.getType() != Material.AIR && !isRecyclable(current)) {
                return;
            }
            e.setCancelled(true);
            ItemStack toPlace = cursor.clone();
            ItemStack returning = (current != null && current.getType() != Material.AIR) ? current.clone() : null;
            top.setItem(slot, toPlace);
            player.setItemOnCursor(returning);
            refreshConfirm(top);
            player.updateInventory();
            return;
        }

        // Pick up a deposited stack onto the cursor
        if (current != null && current.getType() != Material.AIR && isRecyclable(current)) {
            e.setCancelled(true);
            player.setItemOnCursor(current.clone());
            top.setItem(slot, null);
            refreshConfirm(top);
            player.updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof RecycleHolder)) return;

        int topSize = top.getSize();
        boolean touchesTop = false;
        for (int raw : e.getRawSlots()) {
            if (raw < topSize) {
                touchesTop = true;
                break;
            }
        }
        if (!touchesTop) return;

        // Only allow drag into input slots with a recyclable stack
        ItemStack old = e.getOldCursor();
        if (!isRecyclable(old)) {
            e.setCancelled(true);
            return;
        }
        for (int raw : e.getRawSlots()) {
            if (raw < topSize && !INPUT_SET.contains(raw)) {
                e.setCancelled(true);
                return;
            }
        }

        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (!(e.getWhoClicked() instanceof Player)) return;
                Player p = (Player) e.getWhoClicked();
                Inventory open = p.getOpenInventory() != null ? p.getOpenInventory().getTopInventory() : null;
                if (open != null && open.getHolder() instanceof RecycleHolder) {
                    // Strip any non-recyclable that somehow landed
                    for (int s : INPUT_SLOTS) {
                        ItemStack stack = open.getItem(s);
                        if (stack != null && stack.getType() != Material.AIR && !isRecyclable(stack)) {
                            open.setItem(s, null);
                            Map<Integer, ItemStack> leftover = p.getInventory().addItem(stack);
                            for (ItemStack drop : leftover.values()) {
                                p.getWorld().dropItemNaturally(p.getLocation(), drop);
                            }
                        }
                    }
                    refreshConfirm(open);
                }
            }
        });
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        Inventory inv = e.getInventory();
        if (inv == null || !(inv.getHolder() instanceof RecycleHolder)) return;
        RecycleHolder holder = (RecycleHolder) inv.getHolder();
        if (!(e.getPlayer() instanceof Player)) return;
        Player player = (Player) e.getPlayer();
        if (!player.getUniqueId().equals(holder.getPlayerUuid())) return;
        if (holder.isConfirmed() || holder.isRefunded()) return;

        holder.setRefunded(true);
        refundBooks(player, inv);
        if (!holder.isSilentClose()) {
            player.sendMessage(ChatUtil.channel("ENCHANT")
                    + ChatUtil.color("&7Recycle cancelled. Items returned."));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player player = e.getPlayer();
        Inventory open = player.getOpenInventory() != null ? player.getOpenInventory().getTopInventory() : null;
        if (open == null || !(open.getHolder() instanceof RecycleHolder)) return;
        RecycleHolder holder = (RecycleHolder) open.getHolder();
        if (!player.getUniqueId().equals(holder.getPlayerUuid())) return;
        if (holder.isConfirmed() || holder.isRefunded()) return;
        holder.setRefunded(true);
        refundBooks(player, open);
    }

    private void confirm(Player player, Inventory top, RecycleHolder holder) {
        int totalXp = 0;
        int itemCount = 0;

        for (int s : INPUT_SLOTS) {
            ItemStack stack = top.getItem(s);
            if (stack == null || stack.getType() == Material.AIR) continue;
            if (!isRecyclable(stack)) continue;
            int per = xpFor(stack);
            if (per <= 0) continue;
            int amount = Math.max(1, stack.getAmount());
            totalXp += per * amount;
            itemCount += amount;
        }

        if (itemCount == 0 || totalXp <= 0) {
            player.sendMessage(ChatUtil.channel("ENCHANT")
                    + ChatUtil.color("&cPut CE books, mystery books, or CE gear in the slots first."));
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        for (int s : INPUT_SLOTS) {
            top.setItem(s, null);
        }

        holder.setConfirmed(true);
        grantLevels(player, totalXp);
        player.closeInventory();
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
        player.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color(
                "&aRecycled &f" + itemCount + " &aitem" + (itemCount == 1 ? "" : "s")
                        + " &7for &e+" + totalXp + " &7XP level" + (totalXp == 1 ? "" : "s")
                        + " &8(&f" + ExperienceManager.getAvailableLevels(player) + " &7total&8)."));
        Bukkit.getScheduler().runTask(plugin, player::updateInventory);
    }

    /** Add real enchantment levels to the player (same as redeeming a /withdrawxp bottle). */
    private void grantLevels(Player player, int levels) {
        if (levels <= 0) return;
        int current = ExperienceManager.getAvailableLevels(player);
        player.setLevel(current + levels);
    }

    private void refundBooks(Player player, Inventory inv) {
        for (int s : INPUT_SLOTS) {
            ItemStack stack = inv.getItem(s);
            if (stack == null || stack.getType() == Material.AIR) continue;
            inv.setItem(s, null);
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(stack);
            for (ItemStack drop : leftover.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
        }
    }

    /** Deposit as much of {@code source} as fits; returns leftover stack or empty amount. */
    private ItemStack tryDeposit(Inventory top, ItemStack source) {
        if (source == null || !isRecyclable(source)) return null;
        ItemStack remaining = source.clone();
        for (int s : INPUT_SLOTS) {
            if (remaining.getAmount() <= 0) break;
            ItemStack slot = top.getItem(s);
            if (slot == null || slot.getType() == Material.AIR) {
                top.setItem(s, remaining.clone());
                remaining.setAmount(0);
                break;
            }
            if (slot.isSimilar(remaining) && slot.getAmount() < slot.getMaxStackSize()) {
                int space = slot.getMaxStackSize() - slot.getAmount();
                int move = Math.min(space, remaining.getAmount());
                slot.setAmount(slot.getAmount() + move);
                remaining.setAmount(remaining.getAmount() - move);
                top.setItem(s, slot);
            }
        }
        if (remaining.getAmount() == source.getAmount()) return null; // nothing moved
        return remaining;
    }

    private void refreshConfirm(Inventory inv) {
        int totalXp = 0;
        int itemCount = 0;
        for (int s : INPUT_SLOTS) {
            ItemStack stack = inv.getItem(s);
            if (stack == null || stack.getType() == Material.AIR || !isRecyclable(stack)) continue;
            int per = xpFor(stack);
            if (per <= 0) continue;
            int amount = Math.max(1, stack.getAmount());
            totalXp += per * amount;
            itemCount += amount;
        }
        inv.setItem(SLOT_CONFIRM, buildConfirm(itemCount, totalXp));
    }

    private void drawChrome(Inventory inv) {
        ItemStack inner = pane((short) 8);
        ItemStack edge = pane((short) 15);
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, inner);
        }
        int[] edges = {
                0, 1, 2, 3, 5, 6, 7, 8,
                9, 17,
                18, 26,
                27, 35,
                36, 37, 38, 39, 40, 41, 42, 43, 44,
                46, 47, 48, 50, 51, 52, 53
        };
        for (int s : edges) {
            inv.setItem(s, edge);
        }
        for (int s : INPUT_SLOTS) {
            inv.setItem(s, null);
        }
    }

    private ItemStack buildHeader() {
        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color("&8Dump leftover CEs"));
        lore.add("");
        lore.add(ChatUtil.color("&7Place named custom enchant books,"));
        lore.add(ChatUtil.color("&7unopened mystery books, or gear"));
        lore.add(ChatUtil.color("&7that already has CEs."));
        lore.add("");
        lore.add(ChatUtil.color("&7Pays a scrap of &eXP &7for leftovers."));
        lore.add(ChatUtil.color("&7Not a refund of the enchant table."));
        lore.add(ChatUtil.color("&cThe item is destroyed."));
        lore.add("");
        lore.add(ChatUtil.color("&8Vanilla enchants on hybrid books"));
        lore.add(ChatUtil.color("&7or gear are lost when recycled."));
        return new ItemBuilder(Material.ANVIL)
                .setName("&6&lRecycle")
                .setLore(lore)
                .build();
    }

    private ItemStack buildBack() {
        return new ItemBuilder(Material.ARROW)
                .setName("&c&lBACK")
                .setLore(ChatUtil.color("&7Return to /ce"))
                .build();
    }

    private ItemStack buildConfirm(int itemCount, int totalXp) {
        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color("&7Items &8» &f" + itemCount));
        lore.add(ChatUtil.color("&7XP &8» &e+" + totalXp + " level" + (totalXp == 1 ? "" : "s")));
        lore.add("");
        if (itemCount <= 0) {
            lore.add(ChatUtil.color("&8Deposit books or CE gear."));
        } else {
            lore.add(ChatUtil.color("&eClick to add levels now."));
            lore.add(ChatUtil.color("&8The item is destroyed."));
        }
        return new ItemBuilder(Material.HOPPER)
                .setName(itemCount > 0 ? "&a&lCONFIRM" : "&7&lCONFIRM")
                .setLore(lore)
                .build();
    }

    private static ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    // ── Detection & XP ───────────────────────────────────────────────────────

    public boolean isRecyclable(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        if (item.getType() == Material.BOOK) {
            return mysteryTier(item) > 0;
        }
        if (item.getType() == Material.ENCHANTED_BOOK) {
            if (resolveNamedBook(item) != null) return true;
            return hasDragDropLore(item) && resolveFromDisplayName(item) != null;
        }
        return hasCustomEnchants(item);
    }

    public int xpFor(ItemStack item) {
        if (item == null) return 0;
        if (item.getType() == Material.BOOK) {
            int tier = mysteryTier(item);
            if (tier <= 0) return 0;
            return mysteryXp(tier);
        }
        if (item.getType() == Material.ENCHANTED_BOOK) {
            NamedBook named = resolveNamedBook(item);
            if (named == null && hasDragDropLore(item)) {
                named = resolveFromDisplayName(item);
            }
            if (named == null) return 0;
            return namedXp(named.enchant.getRarityTier());
        }
        return gearXp(item);
    }

    /** Same per-CE scrap as books. Level does not multiply. */
    private int gearXp(ItemStack item) {
        int total = 0;
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (CustomEnchantUtil.getLevel(item, ae) <= 0) continue;
            total += namedXp(ae.getRarityTier());
        }
        return total;
    }

    private static boolean hasCustomEnchants(ItemStack item) {
        if (item == null) return false;
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (CustomEnchantUtil.getLevel(item, ae) > 0) return true;
        }
        return false;
    }

    private int namedXp(int tier) {
        int base;
        switch (tier) {
            case 2:
                base = plugin.getConfig().getInt("enchanting.recycle.xp-per-book.rare", 1);
                break;
            case 3:
                base = plugin.getConfig().getInt("enchanting.recycle.xp-per-book.legendary", 2);
                break;
            default:
                base = plugin.getConfig().getInt("enchanting.recycle.xp-per-book.common", 1);
                break;
        }
        return clampRecycleXp(base);
    }

    private int mysteryXp(int tier) {
        int xp;
        switch (tier) {
            case 2:
                xp = plugin.getConfig().getInt("enchanting.recycle.mystery-xp.rare", 1);
                break;
            case 3:
                xp = plugin.getConfig().getInt("enchanting.recycle.mystery-xp.legendary", 1);
                break;
            default:
                xp = plugin.getConfig().getInt("enchanting.recycle.mystery-xp.common", 1);
                break;
        }
        return clampRecycleXp(xp);
    }

    private int clampRecycleXp(int xp) {
        int cap = plugin.getConfig().getInt("enchanting.recycle.max-xp-per-book", HARD_MAX_LEVELS_PER_BOOK);
        if (cap < 0) {
            cap = 0;
        }
        if (cap > HARD_MAX_LEVELS_PER_BOOK) {
            cap = HARD_MAX_LEVELS_PER_BOOK;
        }
        return Math.max(0, Math.min(cap, xp));
    }

    /** 1/2/3 for mystery books, or 0 if not a mystery book. */
    private static int mysteryTier(ItemStack item) {
        if (item == null || item.getType() != Material.BOOK) return 0;
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return 0;
        String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        if (name == null) return 0;
        if (!(name.contains("Enchantment Book") || name.contains("Mystery Book"))) return 0;
        if (name.contains("Legendary")) return 3;
        if (name.contains("Rare")) return 2;
        return 1;
    }

    private static boolean hasDragDropLore(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return false;
        for (String line : item.getItemMeta().getLore()) {
            if (ChatColor.stripColor(line).equals("Drag & Drop to Apply!")) return true;
        }
        return false;
    }

    private static NamedBook resolveNamedBook(ItemStack item) {
        for (ApexEnchant ae : ApexEnchant.values()) {
            int level = CustomEnchantUtil.getLevel(item, ae);
            if (level > 0) {
                return new NamedBook(ae, level);
            }
        }
        return resolveFromDisplayName(item);
    }

    private static NamedBook resolveFromDisplayName(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return null;
        String raw = ChatColor.stripColor(item.getItemMeta().getDisplayName()).trim();
        if (raw.endsWith(" Book")) {
            raw = raw.substring(0, raw.length() - 5).trim();
        }
        for (ApexEnchant ae : ApexEnchant.values()) {
            String check = ae.getDisplayName();
            if (!raw.startsWith(check)) continue;
            String suffix = raw.substring(check.length()).trim();
            int level = CustomEnchantUtil.parseRoman(suffix);
            if (level <= 0) level = 1;
            level = Math.min(level, ae.getMaxLevel());
            return new NamedBook(ae, level);
        }
        return null;
    }

    private static final class NamedBook {
        final ApexEnchant enchant;
        final int level;

        NamedBook(ApexEnchant enchant, int level) {
            this.enchant = enchant;
            this.level = level;
        }
    }
}
