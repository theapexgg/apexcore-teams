package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.CustomEnchantUtil;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Picker opened by the Enchant Removal Token: choose one CE or vanilla enchant to strip.
 */
public class EnchantRemovalGUI implements Listener {

    public static final String TITLE = GuiTitles.action("REMOVE");

    private static final int SLOT_GEAR = 4;
    private static final int SLOT_CANCEL = 22;
    private static final int[] ENCHANT_SLOTS = {9, 10, 11, 12, 13, 14, 15, 16, 17};

    private static final Map<String, String> VANILLA_NAMES = new HashMap<String, String>();

    static {
        VANILLA_NAMES.put("DAMAGE_ALL", "Sharpness");
        VANILLA_NAMES.put("DAMAGE_ARTHROPODS", "Bane of Arthropods");
        VANILLA_NAMES.put("DAMAGE_UNDEAD", "Smite");
        VANILLA_NAMES.put("DIG_SPEED", "Efficiency");
        VANILLA_NAMES.put("DURABILITY", "Unbreaking");
        VANILLA_NAMES.put("THORNS", "Thorns");
        VANILLA_NAMES.put("FIRE_ASPECT", "Fire Aspect");
        VANILLA_NAMES.put("KNOCKBACK", "Knockback");
        VANILLA_NAMES.put("LOOT_BONUS_BLOCKS", "Fortune");
        VANILLA_NAMES.put("LOOT_BONUS_MOBS", "Looting");
        VANILLA_NAMES.put("OXYGEN", "Respiration");
        VANILLA_NAMES.put("PROTECTION_ENVIRONMENTAL", "Protection");
        VANILLA_NAMES.put("PROTECTION_EXPLOSIONS", "Blast Protection");
        VANILLA_NAMES.put("PROTECTION_FALL", "Feather Falling");
        VANILLA_NAMES.put("PROTECTION_FIRE", "Fire Protection");
        VANILLA_NAMES.put("PROTECTION_PROJECTILE", "Projectile Protection");
        VANILLA_NAMES.put("SILK_TOUCH", "Silk Touch");
        VANILLA_NAMES.put("WATER_WORKER", "Aqua Affinity");
        VANILLA_NAMES.put("ARROW_FIRE", "Flame");
        VANILLA_NAMES.put("ARROW_DAMAGE", "Power");
        VANILLA_NAMES.put("ARROW_KNOCKBACK", "Punch");
        VANILLA_NAMES.put("ARROW_INFINITE", "Infinity");
        VANILLA_NAMES.put("LUCK", "Luck of the Sea");
        VANILLA_NAMES.put("LURE", "Lure");
        VANILLA_NAMES.put("DEPTH_STRIDER", "Depth Strider");
    }

    public static final class EnchantRemovalHolder implements InventoryHolder {
        private final UUID playerUuid;
        private final int inventorySlot;
        private final Material expectedType;
        private final Map<Integer, RemovableEnchant> bySlot = new LinkedHashMap<Integer, RemovableEnchant>();
        private boolean refundPending = true;
        private boolean confirmed;
        private boolean silentClose;

        public EnchantRemovalHolder(UUID playerUuid, int inventorySlot, Material expectedType) {
            this.playerUuid = playerUuid;
            this.inventorySlot = inventorySlot;
            this.expectedType = expectedType;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }

        public UUID getPlayerUuid() {
            return playerUuid;
        }

        public int getInventorySlot() {
            return inventorySlot;
        }

        public Material getExpectedType() {
            return expectedType;
        }

        public Map<Integer, RemovableEnchant> getBySlot() {
            return bySlot;
        }

        public boolean isRefundPending() {
            return refundPending;
        }

        public void setRefundPending(boolean refundPending) {
            this.refundPending = refundPending;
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
    }

    public static final class RemovableEnchant {
        private final ApexEnchant custom;
        private final Enchantment vanilla;
        private final int level;
        private final String displayName;

        private RemovableEnchant(ApexEnchant custom, Enchantment vanilla, int level, String displayName) {
            this.custom = custom;
            this.vanilla = vanilla;
            this.level = level;
            this.displayName = displayName;
        }

        public static RemovableEnchant ofCustom(ApexEnchant enchant, int level) {
            return new RemovableEnchant(enchant, null, level,
                    enchant.getRarity().getColor() + enchant.getDisplayName(level));
        }

        public static RemovableEnchant ofVanilla(Enchantment enchant, int level) {
            return new RemovableEnchant(null, enchant, level,
                    ChatColor.AQUA + prettyVanillaName(enchant) + " " + toRoman(level));
        }

        public boolean isCustom() {
            return custom != null;
        }

        public ApexEnchant getCustom() {
            return custom;
        }

        public Enchantment getVanilla() {
            return vanilla;
        }

        public int getLevel() {
            return level;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getPlainName() {
            return ChatColor.stripColor(displayName);
        }
    }

    private final ApexCore plugin;

    public EnchantRemovalGUI(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player, int inventorySlot, ItemStack gear) {
        if (player == null || gear == null || gear.getType() == Material.AIR) return;

        List<RemovableEnchant> options = listRemovable(gear);
        if (options.isEmpty()) {
            player.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&cThat item has no enchants to remove."));
            refundToken(player);
            return;
        }

        EnchantRemovalHolder holder = new EnchantRemovalHolder(
                player.getUniqueId(), inventorySlot, gear.getType());
        Inventory inv = Bukkit.createInventory(holder, 27, TITLE);
        drawFrame(inv);
        inv.setItem(SLOT_GEAR, gear.clone());

        int limit = Math.min(options.size(), ENCHANT_SLOTS.length);
        for (int i = 0; i < limit; i++) {
            RemovableEnchant option = options.get(i);
            int slot = ENCHANT_SLOTS[i];
            holder.getBySlot().put(slot, option);
            inv.setItem(slot, buildOptionIcon(option));
        }

        inv.setItem(SLOT_CANCEL, pane((short) 14, "&c&lCANCEL",
                "&7Close and keep your token."));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.7f, 1.2f);
    }

    public static List<RemovableEnchant> listRemovable(ItemStack item) {
        List<RemovableEnchant> list = new ArrayList<RemovableEnchant>();
        if (item == null || item.getType() == Material.AIR) return list;

        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.getWeight() <= 0) continue;
            int level = CustomEnchantUtil.getLevel(item, ae);
            if (level > 0) {
                list.add(RemovableEnchant.ofCustom(ae, level));
            }
        }

        Map<Enchantment, Integer> vanilla = item.getEnchantments();
        if (vanilla != null) {
            for (Map.Entry<Enchantment, Integer> entry : vanilla.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) continue;
                list.add(RemovableEnchant.ofVanilla(entry.getKey(), entry.getValue()));
            }
        }
        return list;
    }

    public static boolean hasRemovableEnchants(ItemStack item) {
        return !listRemovable(item).isEmpty();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof EnchantRemovalHolder)) return;

        EnchantRemovalHolder holder = (EnchantRemovalHolder) top.getHolder();
        if (!(e.getWhoClicked() instanceof Player)) {
            e.setCancelled(true);
            return;
        }
        Player player = (Player) e.getWhoClicked();
        if (!player.getUniqueId().equals(holder.getPlayerUuid())) {
            e.setCancelled(true);
            return;
        }

        e.setCancelled(true);
        if (e.getRawSlot() >= top.getSize()) return;

        int slot = e.getSlot();
        if (slot == SLOT_CANCEL) {
            player.closeInventory();
            return;
        }

        RemovableEnchant option = holder.getBySlot().get(slot);
        if (option == null) return;

        ItemStack live = player.getInventory().getItem(holder.getInventorySlot());
        if (live == null || live.getType() != holder.getExpectedType() || !stillHas(live, option)) {
            holder.setRefundPending(true);
            holder.setConfirmed(false);
            holder.setSilentClose(true);
            player.closeInventory();
            player.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&cItem moved."));
            return;
        }

        ItemStack updated;
        if (option.isCustom()) {
            updated = CustomEnchantUtil.clearLevel(live, option.getCustom());
        } else {
            live.removeEnchantment(option.getVanilla());
            updated = live;
        }

        player.getInventory().setItem(holder.getInventorySlot(), updated);
        giveStrippedBook(player, option);
        holder.setConfirmed(true);
        holder.setRefundPending(false);
        player.closeInventory();
        player.playSound(player.getLocation(), Sound.ANVIL_USE, 1f, 2f);
        player.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color(
                "&aStripped &f" + option.getPlainName() + " &7onto a book."));
        Bukkit.getScheduler().runTask(plugin, player::updateInventory);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof EnchantRemovalHolder)) return;
        int topSize = top.getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < topSize) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        Inventory inv = e.getInventory();
        if (inv == null || !(inv.getHolder() instanceof EnchantRemovalHolder)) return;
        EnchantRemovalHolder holder = (EnchantRemovalHolder) inv.getHolder();
        if (!(e.getPlayer() instanceof Player)) return;
        Player player = (Player) e.getPlayer();
        if (!player.getUniqueId().equals(holder.getPlayerUuid())) return;
        if (holder.isConfirmed() || !holder.isRefundPending()) return;

        holder.setRefundPending(false);
        refundToken(player);
        if (!holder.isSilentClose()) {
            player.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&7Removal cancelled. Token returned."));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player player = e.getPlayer();
        Inventory open = player.getOpenInventory() != null ? player.getOpenInventory().getTopInventory() : null;
        if (open == null || !(open.getHolder() instanceof EnchantRemovalHolder)) return;
        EnchantRemovalHolder holder = (EnchantRemovalHolder) open.getHolder();
        if (!player.getUniqueId().equals(holder.getPlayerUuid())) return;
        if (holder.isConfirmed() || !holder.isRefundPending()) return;
        holder.setRefundPending(false);
        refundToken(player);
    }

    private void refundToken(Player player) {
        giveOrDrop(player, plugin.getItemManager().createEnchantRemovalToken());
    }

    private void giveStrippedBook(Player player, RemovableEnchant option) {
        if (player == null || option == null) return;
        ItemStack book = null;
        if (option.isCustom()) {
            if (plugin.getEnchantManager() != null) {
                book = plugin.getEnchantManager().createSecureBook(option.getCustom(), option.getLevel());
            }
        } else if (plugin.getEnchantManager() != null) {
            book = plugin.getEnchantManager().createVanillaStoredBook(option.getVanilla(), option.getLevel());
        }
        if (book != null) {
            giveOrDrop(player, book);
        }
    }

    private void giveOrDrop(Player player, ItemStack stack) {
        if (player == null || stack == null) return;
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(stack);
        for (ItemStack drop : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), drop);
        }
    }

    private static boolean stillHas(ItemStack item, RemovableEnchant option) {
        if (option.isCustom()) {
            return CustomEnchantUtil.getLevel(item, option.getCustom()) > 0;
        }
        Integer level = item.getEnchantments().get(option.getVanilla());
        return level != null && level > 0;
    }

    private static ItemStack buildOptionIcon(RemovableEnchant option) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(option.getDisplayName());
            List<String> lore = new ArrayList<String>();
            if (option.isCustom()) {
                lore.addAll(CustomEnchantUtil.descriptionBulletLines(option.getCustom()));
                lore.add("");
                lore.add(ChatUtil.color("&eClick to strip onto a book."));
            } else {
                lore.add(ChatUtil.color("&7Vanilla enchant"));
                lore.add("");
                lore.add(ChatUtil.color("&eClick to strip onto a book."));
            }
            meta.setLore(lore);
            book.setItemMeta(meta);
        }
        return book;
    }

    private static void drawFrame(Inventory inv) {
        ItemStack gray = pane((short) 7, "&8");
        ItemStack dark = pane((short) 15, "&8");
        for (int s = 0; s < 27; s++) {
            inv.setItem(s, gray);
        }
        for (int s : new int[]{0, 1, 2, 3, 5, 6, 7, 8, 9, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26}) {
            inv.setItem(s, dark);
        }
        for (int s : ENCHANT_SLOTS) {
            inv.setItem(s, gray);
        }
    }

    private static ItemStack pane(short data, String name, String... lore) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatUtil.color(name));
            if (lore.length > 0) {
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

    private static String prettyVanillaName(Enchantment ench) {
        if (ench == null) return "Unknown";
        String mapped = VANILLA_NAMES.get(ench.getName());
        if (mapped != null) return mapped;
        String raw = ench.getName();
        if (raw == null || raw.isEmpty()) return "Unknown";
        String[] parts = raw.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    private static String toRoman(int number) {
        if (number <= 0) return "0";
        if (number == 1) return "I";
        if (number == 2) return "II";
        if (number == 3) return "III";
        if (number == 4) return "IV";
        if (number == 5) return "V";
        if (number == 6) return "VI";
        if (number == 7) return "VII";
        if (number == 8) return "VIII";
        if (number == 9) return "IX";
        if (number == 10) return "X";
        return String.valueOf(number);
    }
}
