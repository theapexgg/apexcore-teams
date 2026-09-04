package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.CustomEnchantUtil;
import gg.theapex.core.utils.ExperienceManager;
import gg.theapex.core.utils.GearCombineIdentity;
import gg.theapex.core.utils.GuiTitles;
import gg.theapex.core.utils.ItemBuilder;
import gg.theapex.core.utils.ItemSinkUtil;
import gg.theapex.core.utils.VanillaEnchantCompat;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Safe two-input custom-enchant combiner based on MrBasic's Item Combiner.
 * Apex's own CE NBT/lore format and application rules remain authoritative.
 */
public class EnchantCombineGUI implements Listener {

    public static final String TITLE = GuiTitles.action("COMBINE");

    private static final int SLOT_HEADER = 4;
    private static final int SLOT_GEAR = 11;
    private static final int SLOT_BOOK = 13;
    private static final int SLOT_RESULT = 15;

    private static final int MAX_CUSTOM_ENCHANTS = 6;

    public static final class CombineHolder implements InventoryHolder {
        private final UUID owner;
        private boolean refunded;

        public CombineHolder(UUID owner) {
            this.owner = owner;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }

        public UUID getOwner() {
            return owner;
        }


        public boolean isRefunded() {
            return refunded;
        }

        public void setRefunded(boolean refunded) {
            this.refunded = refunded;
        }
    }

    private static final class BookData {
        private final ApexEnchant enchant;
        private final int level;

        private BookData(ApexEnchant enchant, int level) {
            this.enchant = enchant;
            this.level = level;
        }
    }

    private static final class CombinePreview {
        private final ItemStack result;
        private final ApexEnchant enchant;
        private final int oldLevel;
        private final int newLevel;
        private final int xpCost;
        private final int enchantChanges;
        private final String resultLabel;
        private final String error;

        private CombinePreview(ItemStack result, ApexEnchant enchant, int oldLevel,
                               int newLevel, int xpCost, int enchantChanges,
                               String resultLabel, String error) {
            this.result = result;
            this.enchant = enchant;
            this.oldLevel = oldLevel;
            this.newLevel = newLevel;
            this.xpCost = xpCost;
            this.enchantChanges = enchantChanges;
            this.resultLabel = resultLabel;
            this.error = error;
        }

        private static CombinePreview failure(String error) {
            return new CombinePreview(null, null, 0, 0, 0, 0, null, error);
        }

        private boolean isValid() {
            return result != null && error == null;
        }
    }

    private final ApexCore plugin;

    public EnchantCombineGUI(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player) {
        if (player == null) return;

        CombineHolder holder = new CombineHolder(player.getUniqueId());
        Inventory inventory = Bukkit.createInventory(holder, 27, TITLE);
        drawChrome(inventory);
        inventory.setItem(SLOT_HEADER, buildHeader());
        inventory.setItem(SLOT_GEAR, buildGearPlaceholder());
        inventory.setItem(SLOT_BOOK, buildBookPlaceholder());
        inventory.setItem(SLOT_RESULT, buildWaitingResult());

        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.7F, 1.2F);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvilInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getClickedBlock() == null
                || event.getClickedBlock().getType() != Material.ANVIL) {
            return;
        }

        Player player = event.getPlayer();
        // Sneaking is reserved for Apex's instant anvil repair shortcut.
        if (player.isSneaking()) return;

        event.setCancelled(true);
        if (!player.hasPermission("apex.enchant.combine")) {
            deny(player, "You do not have permission to use the custom-enchant combiner.");
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) open(player);
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView() == null ? null : event.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof CombineHolder)) return;

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player)) return;

        Player player = (Player) event.getWhoClicked();
        CombineHolder holder = (CombineHolder) top.getHolder();
        if (!player.getUniqueId().equals(holder.getOwner())) return;

        int rawSlot = event.getRawSlot();
        if (rawSlot >= top.getSize()) {
            if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) return;
            if (event.isShiftClick()) {
                shiftDeposit(player, top, event);
            } else {
                // Ordinary clicks in the player's own inventory must remain usable.
                event.setCancelled(false);
            }
            return;
        }

        if (rawSlot == SLOT_GEAR) {
            handleInputClick(player, top, event, SLOT_GEAR, true);
            return;
        }
        if (rawSlot == SLOT_BOOK) {
            handleInputClick(player, top, event, SLOT_BOOK, false);
            return;
        }
        if (rawSlot == SLOT_RESULT) {
            complete(player, top, holder, event.isShiftClick());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView() == null ? null : event.getView().getTopInventory();
        if (top == null || !(top.getHolder() instanceof CombineHolder)) return;
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < top.getSize()) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        Inventory inventory = event.getInventory();
        if (inventory == null || !(inventory.getHolder() instanceof CombineHolder)) return;
        if (!(event.getPlayer() instanceof Player)) return;

        CombineHolder holder = (CombineHolder) inventory.getHolder();
        Player player = (Player) event.getPlayer();
        if (!player.getUniqueId().equals(holder.getOwner())) return;
        if (holder.isRefunded()) return;

        holder.setRefunded(true);
        refundInput(player, inventory, SLOT_GEAR);
        refundInput(player, inventory, SLOT_BOOK);
    }

    private void shiftDeposit(Player player, Inventory top, InventoryClickEvent event) {
        ItemStack clicked = event.getCurrentItem();
        if (isEmpty(clicked)) return;

        int destination;
        if (resolveBook(clicked) != null || isVanillaEnchantBook(clicked)) {
            destination = SLOT_BOOK;
        } else if (isValidGear(clicked)) {
            destination = isEmptyInput(top.getItem(SLOT_GEAR)) ? SLOT_GEAR : SLOT_BOOK;
        } else {
            deny(player, "Use gear, an Apex enchant book, or a normal enchanted book.");
            return;
        }

        if (!isEmptyInput(top.getItem(destination))) {
            deny(player, destination == SLOT_GEAR ? "The gear slot is already occupied."
                    : "The enchant-book slot is already occupied.");
            return;
        }

        top.setItem(destination, clicked.clone());
        event.setCurrentItem(null);
        refresh(top);
        player.updateInventory();
    }

    private void handleInputClick(Player player, Inventory top, InventoryClickEvent event,
                                  int slot, boolean gearSlot) {
        ItemStack cursor = event.getCursor();
        ItemStack current = realInput(top.getItem(slot));

        if (isEmpty(cursor)) {
            if (isEmpty(current)) return;
            player.setItemOnCursor(current.clone());
            top.setItem(slot, gearSlot ? buildGearPlaceholder() : buildBookPlaceholder());
            refresh(top);
            player.updateInventory();
            return;
        }

        boolean accepted = gearSlot ? isValidGear(cursor)
                : resolveBook(cursor) != null || isVanillaEnchantBook(cursor) || isValidGear(cursor);
        if (!accepted) {
            deny(player, gearSlot
                    ? "Place a sword, axe, armor piece, bow, or fishing rod here."
                    : "Place matching gear, an Apex enchant book, or a normal enchanted book here.");
            return;
        }

        ItemStack returning = isEmpty(current) ? null : current.clone();
        top.setItem(slot, cursor.clone());
        player.setItemOnCursor(returning);
        refresh(top);
        player.updateInventory();
    }

    private void complete(Player player, Inventory top, CombineHolder holder, boolean shiftClick) {
        if (!isEmpty(player.getItemOnCursor())) {
            deny(player, "Clear your cursor before taking the result.");
            return;
        }

        ItemStack gear = realInput(top.getItem(SLOT_GEAR));
        ItemStack book = realInput(top.getItem(SLOT_BOOK));
        CombinePreview preview = createPreview(gear, book);
        if (!preview.isValid()) {
            deny(player, preview.error == null ? "That combination is not valid." : preview.error);
            refresh(top);
            return;
        }

        boolean creative = player.getGameMode() == GameMode.CREATIVE;
        if (!creative && ExperienceManager.getAvailableLevels(player) < preview.xpCost) {
            deny(player, "You need " + preview.xpCost + " XP levels to combine these items.");
            return;
        }

        ItemStack result = preview.result.clone();
        if (shiftClick) {
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(result);
            if (!leftover.isEmpty()) {
                deny(player, "Your inventory is full.");
                return;
            }
        } else {
            player.setItemOnCursor(result);
        }

        if (!creative) ExperienceManager.takeLevels(player, preview.xpCost);
        consumeOne(top, SLOT_GEAR, true);
        consumeOne(top, SLOT_BOOK, false);

        if (hasCustomEnchantIncrease(gear, preview.result)
                && plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(player, QuestType.APPLY_ENCHANTS, 1);
        }

        player.playSound(player.getLocation(), Sound.ANVIL_USE, 1F, 1F);
        String success;
        if (preview.enchant != null) {
            String action = preview.oldLevel > 0 ? "Upgraded" : "Applied";
            success = "&a" + action + " &f" + preview.enchant.getDisplayName() + " "
                    + toRoman(preview.newLevel) + "&a successfully.";
        } else {
            success = "&aCombined both items successfully.";
        }
        player.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color(success
                + (creative ? "" : " &8(&e-" + preview.xpCost + " levels&8)")));

        refresh(top);
        Bukkit.getScheduler().runTask(plugin, player::updateInventory);
    }

    private CombinePreview createPreview(ItemStack gear, ItemStack sacrifice) {
        if (isEmpty(gear) || isEmpty(sacrifice)) {
            return CombinePreview.failure("Place one gear item and a book or second item first.");
        }
        if (!isValidGear(gear)) {
            return CombinePreview.failure("The left item is not supported gear.");
        }

        BookData data = resolveBook(sacrifice);
        if (data == null) {
            if (isVanillaEnchantBook(sacrifice)) {
                return createVanillaBookPreview(gear, sacrifice);
            }
            return createItemPreview(gear, sacrifice);
        }

        if (!canApply(data.enchant, gear.getType())) {
            return CombinePreview.failure(data.enchant.getDisplayName()
                    + " only applies to " + data.enchant.getTypeDisplayName() + ".");
        }

        if (data.enchant.getWeight() <= 0) {
            return CombinePreview.failure(data.enchant.getDisplayName() + " was retired.");
        }

        ApexEnchant conflict = getConflict(data.enchant, gear);
        if (conflict != null) {
            return CombinePreview.failure(data.enchant.getDisplayName()
                    + " conflicts with " + conflict.getDisplayName() + ".");
        }

        int existingLevel = CustomEnchantUtil.getLevel(gear, data.enchant);
        if (existingLevel <= 0 && CustomEnchantUtil.countCustomEnchants(gear) >= MAX_CUSTOM_ENCHANTS) {
            return CombinePreview.failure("This item already has the maximum of "
                    + MAX_CUSTOM_ENCHANTS + " custom enchants.");
        }
        if (existingLevel > data.level) {
            return CombinePreview.failure("This item already has " + data.enchant.getDisplayName()
                    + " " + toRoman(existingLevel) + " or higher.");
        }

        int newLevel = data.level;
        if (existingLevel == data.level) {
            if (existingLevel >= data.enchant.getMaxLevel()) {
                return CombinePreview.failure(data.enchant.getDisplayName() + " is already max level.");
            }
            newLevel = existingLevel + 1;
        }
        newLevel = Math.min(newLevel, data.enchant.getMaxLevel());

        ItemStack result = CustomEnchantUtil.setLevel(
                gear.clone(), data.enchant, newLevel);
        result = preserveSinkTags(result, gear, sacrifice);
        int xpCost = 1 + data.level * rarityMultiplier(data.enchant.getRarityTier());
        return new CombinePreview(result, data.enchant, existingLevel, newLevel, xpCost,
                1, data.enchant.getDisplayName() + " " + toRoman(newLevel), null);
    }

    /** Merge a second matching gear item into the special-set identity when present. */
    private CombinePreview createItemPreview(ItemStack left, ItemStack right) {
        if (!isValidGear(right)) {
            return CombinePreview.failure(
                    "The middle item must be matching gear, an Apex enchant book, or a normal enchanted book.");
        }
        if (left.getType() != right.getType()) {
            return CombinePreview.failure("Both gear items must be the same item type.");
        }

        GearCombineIdentity.Resolve identity = GearCombineIdentity.resolve(left, right);
        if (identity.hasError()) {
            return CombinePreview.failure(identity.getError());
        }

        ItemStack target = identity.getBase();
        ItemStack sacrifice = identity.getDonor();
        ItemStack result = target.clone();
        boolean sinkTagged = ItemSinkUtil.isStarterItem(target)
                || ItemSinkUtil.isStarterItem(sacrifice);
        boolean repaired = !sinkTagged
                && repairDurability(result, target, sacrifice);
        int enchantChanges = 0;

        for (Map.Entry<Enchantment, Integer> entry : sacrifice.getEnchantments().entrySet()) {
            Enchantment enchantment = entry.getKey();
            int incoming = entry.getValue() == null ? 0 : entry.getValue();
            int current = result.getEnchantmentLevel(enchantment);
            int merged = mergeLevel(current, incoming,
                    Math.max(enchantment.getMaxLevel(), Math.max(current, incoming)));
            if (merged > current) {
                result.addUnsafeEnchantment(enchantment, merged);
                enchantChanges++;
            }
        }

        int finalCustomCount = 0;
        int poisonLevel = 0;
        int witherLevel = 0;
        for (ApexEnchant enchant : ApexEnchant.values()) {
            if (enchant.getWeight() <= 0) {
                if (CustomEnchantUtil.getStoredLevel(result, enchant) > 0) {
                    result = CustomEnchantUtil.clearLevel(result, enchant);
                }
                continue;
            }
            int current = CustomEnchantUtil.getLevel(target, enchant);
            int incoming = CustomEnchantUtil.getLevel(sacrifice, enchant);
            if (incoming > 0 && !canApply(enchant, target.getType())) {
                return CombinePreview.failure(enchant.getDisplayName()
                        + " cannot be applied to this item.");
            }

            int merged = mergeLevel(current, incoming, enchant.getMaxLevel());
            if (merged > 0 && enchant.getWeight() > 0) finalCustomCount++;
            if (enchant == ApexEnchant.POISON) poisonLevel = merged;
            if (enchant == ApexEnchant.WITHER) witherLevel = merged;

            if (merged > current) {
                result = CustomEnchantUtil.setLevel(result, enchant, merged);
                enchantChanges++;
            }
        }

        if (poisonLevel > 0 && witherLevel > 0) {
            return CombinePreview.failure("Poison and Wither cannot be combined on one item.");
        }
        if (finalCustomCount > MAX_CUSTOM_ENCHANTS) {
            return CombinePreview.failure("The result would exceed the maximum of "
                    + MAX_CUSTOM_ENCHANTS + " custom enchants.");
        }
        if (!repaired && enchantChanges == 0) {
            return CombinePreview.failure("The second item does not add or upgrade anything.");
        }

        result = preserveSinkTags(result, target, sacrifice);
        int xpCost = calculateItemCost(sacrifice, repaired);
        String resultLabel;
        if (enchantChanges <= 0) {
            resultLabel = "Durability repaired";
        } else {
            resultLabel = enchantChanges == 1 ? "1 enchant upgraded"
                    : enchantChanges + " enchants upgraded";
            if (repaired) resultLabel += " + durability";
        }
        return new CombinePreview(result, null, 0, 0, xpCost, enchantChanges, resultLabel, null);
    }

    private CombinePreview createVanillaBookPreview(ItemStack gear, ItemStack book) {
        Map<Enchantment, Integer> stored = storedVanillaEnchants(book);
        if (stored.isEmpty()) {
            return CombinePreview.failure("That enchanted book has no enchants to apply.");
        }

        ItemStack result = gear.clone();
        int enchantChanges = 0;
        for (Map.Entry<Enchantment, Integer> entry : stored.entrySet()) {
            Enchantment enchantment = entry.getKey();
            if (enchantment == null || !VanillaEnchantCompat.canApply(enchantment, gear.getType())) {
                continue;
            }
            int incoming = entry.getValue() == null ? 0 : entry.getValue();
            int current = result.getEnchantmentLevel(enchantment);
            int merged = mergeLevel(current, incoming,
                    Math.max(enchantment.getMaxLevel(), Math.max(current, incoming)));
            if (merged > current) {
                result.addUnsafeEnchantment(enchantment, merged);
                enchantChanges++;
            }
        }

        if (enchantChanges == 0) {
            return CombinePreview.failure("That book does not add or upgrade anything.");
        }

        result = preserveSinkTags(result, gear, book);
        int xpCost = calculateVanillaBookCost(stored);
        String resultLabel = enchantChanges == 1 ? "1 enchant upgraded"
                : enchantChanges + " enchants upgraded";
        return new CombinePreview(result, null, 0, 0, xpCost, enchantChanges, resultLabel, null);
    }

    /**
     * A successful custom combine removes the legacy Unrepairable marker.
     * Starter provenance still follows the result even if the tagged item was
     * placed in the middle slot.
     */
    private ItemStack preserveSinkTags(ItemStack result, ItemStack first,
                                       ItemStack second) {
        ItemSinkUtil.stripUnrepairableTag(result);
        if (ItemSinkUtil.isStarterItem(first)
                || ItemSinkUtil.isStarterItem(second)) {
            ItemSinkUtil.applyStarterTag(result);
        }
        return result;
    }

    private boolean repairDurability(ItemStack result, ItemStack target, ItemStack sacrifice) {
        short maxDurability = target.getType().getMaxDurability();
        if (maxDurability <= 0 || target.getDurability() <= 0) return false;
        int bonus = (int) (maxDurability * 0.12D);
        int sacrificeRemaining = maxDurability - sacrifice.getDurability();
        int newDamage = Math.max(0, target.getDurability() - sacrificeRemaining - bonus);
        if (newDamage >= target.getDurability()) return false;
        result.setDurability((short) newDamage);
        return true;
    }

    private int mergeLevel(int current, int incoming, int limit) {
        if (incoming <= 0) return current;
        int merged = current;
        if (incoming > current) merged = incoming;
        else if (incoming == current) merged = current + 1;
        return Math.min(Math.max(0, limit), merged);
    }

    private int calculateItemCost(ItemStack sacrifice, boolean repaired) {
        int cost = repaired ? 3 : 1;
        for (Integer level : sacrifice.getEnchantments().values()) {
            if (level != null && level > 0) cost += level;
        }
        for (ApexEnchant enchant : ApexEnchant.values()) {
            int level = CustomEnchantUtil.getLevel(sacrifice, enchant);
            if (level > 0) cost += level * rarityMultiplier(enchant.getRarityTier());
        }
        return Math.min(39, Math.max(1, cost));
    }

    private int calculateVanillaBookCost(Map<Enchantment, Integer> stored) {
        int cost = 1;
        for (Integer level : stored.values()) {
            if (level != null && level > 0) cost += level;
        }
        return Math.min(39, Math.max(1, cost));
    }

    private boolean hasCustomEnchantIncrease(ItemStack before, ItemStack after) {
        for (ApexEnchant enchant : ApexEnchant.values()) {
            if (CustomEnchantUtil.getLevel(after, enchant)
                    > CustomEnchantUtil.getLevel(before, enchant)) {
                return true;
            }
        }
        return false;
    }

    private BookData resolveBook(ItemStack item) {
        if (item == null || item.getType() != Material.ENCHANTED_BOOK || !item.hasItemMeta()) return null;
        ItemMeta meta = item.getItemMeta();
        if (!meta.hasDisplayName() || !meta.hasLore()) return null;

        boolean authenticLore = false;
        for (String line : meta.getLore()) {
            if ("Drag & Drop to Apply!".equals(ChatColor.stripColor(line).trim())) {
                authenticLore = true;
                break;
            }
        }
        if (!authenticLore) return null;

        String display = ChatColor.stripColor(meta.getDisplayName()).trim();
        if (display.endsWith(" Book")) {
            display = display.substring(0, display.length() - 5).trim();
        }
        String lower = display.toLowerCase();

        for (ApexEnchant enchant : ApexEnchant.values()) {
            String name = enchant.getDisplayName();
            String nameLower = name.toLowerCase();
            if (!lower.startsWith(nameLower)) continue;
            if (display.length() > name.length() && !Character.isWhitespace(display.charAt(name.length()))) {
                continue;
            }
            int secureLevel = CustomEnchantUtil.getLevel(item, enchant);
            if (secureLevel <= 0) return null;
            return new BookData(enchant, Math.min(secureLevel, enchant.getMaxLevel()));
        }
        return null;
    }

    private boolean isVanillaEnchantBook(ItemStack item) {
        return !storedVanillaEnchants(item).isEmpty();
    }

    private Map<Enchantment, Integer> storedVanillaEnchants(ItemStack item) {
        Map<Enchantment, Integer> stored = new LinkedHashMap<Enchantment, Integer>();
        if (item == null || item.getType() != Material.ENCHANTED_BOOK || !item.hasItemMeta()) {
            return stored;
        }
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof EnchantmentStorageMeta)) return stored;
        for (Map.Entry<Enchantment, Integer> entry
                : ((EnchantmentStorageMeta) meta).getStoredEnchants().entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) continue;
            stored.put(entry.getKey(), entry.getValue());
        }
        return stored;
    }

    private void refresh(Inventory inventory) {
        ItemStack gear = realInput(inventory.getItem(SLOT_GEAR));
        ItemStack book = realInput(inventory.getItem(SLOT_BOOK));

        if (isEmpty(gear)) inventory.setItem(SLOT_GEAR, buildGearPlaceholder());
        if (isEmpty(book)) inventory.setItem(SLOT_BOOK, buildBookPlaceholder());

        if (isEmpty(gear) || isEmpty(book)) {
            inventory.setItem(SLOT_RESULT, buildWaitingResult());
            return;
        }

        CombinePreview preview = createPreview(gear, book);
        if (!preview.isValid()) {
            inventory.setItem(SLOT_RESULT, buildInvalidResult(preview.error));
            return;
        }
        inventory.setItem(SLOT_RESULT, buildResultPreview(preview));
    }

    private ItemStack buildResultPreview(CombinePreview preview) {
        ItemStack display = preview.result.clone();
        ItemMeta meta = display.getItemMeta();
        if (meta == null) return display;

        List<String> lore = meta.hasLore()
                ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
        if (!lore.isEmpty() && !ChatColor.stripColor(lore.get(lore.size() - 1)).trim().isEmpty()) {
            lore.add("");
        }
        lore.add(ChatUtil.color("&8&m------------------"));
        lore.add(ChatUtil.color("&7Result &8» &f" + preview.resultLabel));
        lore.add(ChatUtil.color("&7Cost &8» &e" + preview.xpCost + " XP levels"));
        lore.add("");
        lore.add(ChatUtil.color("&aClick to combine."));
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    private void consumeOne(Inventory inventory, int slot, boolean gearSlot) {
        ItemStack input = realInput(inventory.getItem(slot));
        if (isEmpty(input) || input.getAmount() <= 1) {
            inventory.setItem(slot, gearSlot ? buildGearPlaceholder() : buildBookPlaceholder());
            return;
        }
        input.setAmount(input.getAmount() - 1);
        inventory.setItem(slot, input);
    }

    private void refundInput(Player player, Inventory inventory, int slot) {
        ItemStack item = realInput(inventory.getItem(slot));
        if (isEmpty(item)) return;
        inventory.setItem(slot, null);
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
        for (ItemStack drop : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), drop);
        }
    }

    private boolean isValidGear(ItemStack item) {
        if (isEmpty(item)) return false;
        String type = item.getType().toString();
        return type.endsWith("_SWORD") || type.endsWith("_AXE")
                || type.endsWith("_HELMET") || type.endsWith("_CHESTPLATE")
                || type.endsWith("_LEGGINGS") || type.endsWith("_BOOTS")
                || type.equals("BOW") || type.equals("FISHING_ROD");
    }

    private boolean canApply(ApexEnchant enchant, Material material) {
        String type = material.toString();
        switch (enchant.getType()) {
            case WEAPON:
                return type.endsWith("_SWORD") || type.endsWith("_AXE");
            case ARMOR:
                return type.endsWith("_HELMET") || type.endsWith("_CHESTPLATE")
                        || type.endsWith("_LEGGINGS") || type.endsWith("_BOOTS");
            case BOOTS:
                return type.endsWith("_BOOTS");
            case BOW:
                return type.equals("BOW");
            case FISHING_ROD:
                return type.equals("FISHING_ROD");
            default:
                return false;
        }
    }

    private ApexEnchant getConflict(ApexEnchant incoming, ItemStack gear) {
        if (incoming == ApexEnchant.POISON
                && CustomEnchantUtil.getLevel(gear, ApexEnchant.WITHER) > 0) {
            return ApexEnchant.WITHER;
        }
        if (incoming == ApexEnchant.WITHER
                && CustomEnchantUtil.getLevel(gear, ApexEnchant.POISON) > 0) {
            return ApexEnchant.POISON;
        }
        return null;
    }

    private int rarityMultiplier(int tier) {
        if (tier == 2) return 5;
        if (tier == 3) return 10;
        return 2;
    }

    private ItemStack realInput(ItemStack item) {
        return isPlaceholder(item) ? null : item;
    }

    private boolean isEmptyInput(ItemStack item) {
        return isEmpty(realInput(item));
    }

    private boolean isPlaceholder(ItemStack item) {
        return item != null && item.getType() == Material.STAINED_GLASS_PANE;
    }

    private boolean isEmpty(ItemStack item) {
        return item == null || item.getType() == Material.AIR;
    }

    private void deny(Player player, String message) {
        player.sendMessage(ChatUtil.channel("ENCHANT") + ChatUtil.color("&c" + message));
        player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1F, 1F);
    }

    private void drawChrome(Inventory inventory) {
        ItemStack inner = pane((short) 7);
        ItemStack edge = pane((short) 15);
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, inner);
        }
        for (int slot : new int[]{0, 1, 2, 3, 5, 6, 7, 8, 9, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26}) {
            inventory.setItem(slot, edge);
        }
        inventory.setItem(12, arrow());
        inventory.setItem(14, arrow());
    }

    private ItemStack buildHeader() {
        return new ItemBuilder(Material.ANVIL)
                .setName("&6&lCUSTOM ENCHANT COMBINER")
                .setLore(
                        ChatUtil.color("&7Add enchants to your gear."),
                        "",
                        ChatUtil.color("&f1. &7Place your gear on the left."),
                        ChatUtil.color("&f2. &7Place matching gear or a book in the middle."),
                        ChatUtil.color("&f3. &7Review and click the result."),
                        "",
                        ChatUtil.color("&8Valid combinations are checked automatically."))
                .build();
    }

    private ItemStack buildGearPlaceholder() {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 5)
                .setName("&a&lGEAR ITEM")
                .setLore(
                        ChatUtil.color("&7Place a sword, axe, armor piece,"),
                        ChatUtil.color("&7bow, or fishing rod here."))
                .build();
    }

    private ItemStack buildBookPlaceholder() {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 5)
                .setName("&e&lBOOK / SACRIFICE")
                .setLore(
                        ChatUtil.color("&7Place matching gear, an Apex enchant book,"),
                        ChatUtil.color("&7or a normal enchanted book here."))
                .build();
    }

    private ItemStack buildWaitingResult() {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 14)
                .setName("&c&lRESULT")
                .setLore(ChatUtil.color("&7Waiting for gear and a sacrifice."))
                .build();
    }

    private ItemStack buildInvalidResult(String error) {
        return new ItemBuilder(Material.BARRIER)
                .setName("&c&lCANNOT COMBINE")
                .setLore(
                        ChatUtil.color("&7" + (error == null ? "Invalid combination." : error)),
                        "",
                        ChatUtil.color("&8Change one of the input items."))
                .build();
    }

    private ItemStack arrow() {
        return new ItemBuilder(Material.ARROW)
                .setName("&8»")
                .build();
    }

    private ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data)
                .setName(" ")
                .build();
    }

    private static String toRoman(int level) {
        if (level == 1) return "I";
        if (level == 2) return "II";
        if (level == 3) return "III";
        if (level == 4) return "IV";
        if (level == 5) return "V";
        return String.valueOf(level);
    }
}
