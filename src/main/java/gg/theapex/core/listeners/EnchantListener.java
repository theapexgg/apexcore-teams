package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.gui.EnchantCombineGUI;
import gg.theapex.core.managers.EnchantManager;
import gg.theapex.core.managers.EnchantSettings;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.utils.HiddenItemLore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import de.tr7zw.changeme.nbtapi.NBTItem;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class EnchantListener implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, Long> enchanterClickCooldown = new ConcurrentHashMap<>();
    /** Consecutive vanilla-table CE misses (session). Pity stamps the next valid roll. */
    private final Map<UUID, Integer> tableMissStreak = new ConcurrentHashMap<>();

    public EnchantListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // MYSTERY BOOK OPEN + ENCHANTMENT TABLE GUI
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.RIGHT_CLICK_AIR) return;

        Player    p    = e.getPlayer();
        ItemStack hand = p.getItemInHand();

        // ── Mystery Book open ────────────────────────────────────────────────
        if (hand != null && hand.getType() == Material.BOOK
                && hand.hasItemMeta() && hand.getItemMeta().hasDisplayName()) {

            String name = ChatColor.stripColor(hand.getItemMeta().getDisplayName());
            if (name.contains("Enchantment Book") || name.contains("Mystery Book")) {
                e.setCancelled(true);

                int tier = 1;
                ChatColor tierColor = ChatColor.GREEN;
                String    tierName  = "Common";

                if (name.contains("Rare")) {
                    tier = 2; tierColor = ChatColor.YELLOW; tierName = "Rare";
                } else if (name.contains("Legendary")) {
                    tier = 3; tierColor = ChatColor.GOLD;   tierName = "Legendary";
                }

                // SECURITY: safe stack decrement — prevents 1.8 ghost-item desync
                if (hand.getAmount() > 1) {
                    hand.setAmount(hand.getAmount() - 1);
                } else {
                    p.setItemInHand(new ItemStack(Material.AIR));
                }

                ItemStack reward = plugin.getEnchantManager().getCustomBook(tier);
                if (reward != null) {
                    ItemMeta meta = reward.getItemMeta();
                    if (meta != null && meta.hasDisplayName()) {
                        meta.setDisplayName(tierColor + ChatColor.stripColor(meta.getDisplayName()));
                        reward.setItemMeta(meta);
                    }
                    if (p.getInventory().firstEmpty() != -1) {
                        p.getInventory().addItem(reward);
                    } else {
                        p.getWorld().dropItemNaturally(p.getLocation(), reward);
                    }
                }

                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.8f);
                p.sendMessage(ChatColor.GRAY + "You revealed a "
                        + tierColor + ChatColor.BOLD + tierName
                        + ChatColor.GRAY + " Enchantment Scroll!");

                // Force sync update to fix 1.8 hand desync on cancelled interact
                Bukkit.getScheduler().runTask(plugin, p::updateInventory);
                return;
            }
        }

        // ── Enchantment Table → open Enchanter GUI ───────────────────────────
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK
                && e.getClickedBlock() != null
                && e.getClickedBlock().getType() == Material.ENCHANTMENT_TABLE) {

            Location loc = e.getClickedBlock().getLocation();
            if (plugin.getEnchantManager().isTableLocation(loc)) {
                e.setCancelled(true);
                plugin.getEnchantManager().openEnchanterGUI(p);
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ENCHANTER GUI CLICK
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler
    public void onGUIClick(InventoryClickEvent e) {
        if (e.getInventory() == null || e.getInventory().getTitle() == null) return;
        if (!e.getInventory().getTitle().equals(EnchantManager.TITLE_ENCHANTER)) return;

        e.setCancelled(true);
        if (e.getRawSlot() >= e.getInventory().getSize()) return; // bottom inv clicks

        Player p = (Player) e.getWhoClicked();
        long now = System.currentTimeMillis();
        long last = enchanterClickCooldown.getOrDefault(p.getUniqueId(), 0L);
        if (now - last < 200L) return;
        enchanterClickCooldown.put(p.getUniqueId(), now);

        int slot = e.getSlot();
        EnchantSettings settings = plugin.getEnchantSettings();
        if (slot == 11) {
            double price = settings != null ? settings.getEnchanterPrice(1) : 450.0D;
            plugin.getEnchantManager().buyBookDirectly(p, 1, price);
        } else if (slot == 13) {
            double price = settings != null ? settings.getEnchanterPrice(2) : 1350.0D;
            plugin.getEnchantManager().buyBookDirectly(p, 2, price);
        } else if (slot == 15) {
            double price = settings != null ? settings.getEnchanterPrice(3) : 2700.0D;
            plugin.getEnchantManager().buyBookDirectly(p, 3, price);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CUSTOM ENCHANT ROLL ON VANILLA ENCHANT (Tinker replacement)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * When a player enchants at a vanilla table, roll a chance for a Custom Enchant
     * on gear or books. Full rate starts at displayed cost 8 (1.8 spawn tables without
     * 15 bookshelves never reach 30). Blank gear (not books) gets a first-CE bonus.
     * <p>
     * CarbonSpigot/1.8 applies vanilla AFTER this event and, for books, replaces the
     * slot with a brand-new ENCHANTED_BOOK. Stamp retries across a few ticks onto
     * the table slot, cursor, or inventory.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVanillaEnchant(org.bukkit.event.enchantment.EnchantItemEvent e) {
        final Player p = e.getEnchanter();
        ItemStack item = e.getItem();
        if (item == null || !isValidEnchantTarget(item)) return;

        EnchantSettings settings = plugin.getEnchantSettings();
        boolean emptyGear = !isBook(item)
                && gg.theapex.core.utils.CustomEnchantUtil.countCustomEnchants(item) <= 0;
        double chance;
        int pityAfter = 2;
        if (settings != null) {
            chance = settings.getTableStampChance(e.getExpLevelCost(), emptyGear);
            pityAfter = settings.getPityMisses();
        } else {
            chance = e.getExpLevelCost() >= 8 ? 0.55D : e.getExpLevelCost() >= 4 ? 0.48D : 0.38D;
            if (emptyGear) chance = Math.min(1.0D, chance + 0.20D);
        }

        UUID uuid = p.getUniqueId();
        int misses = tableMissStreak.getOrDefault(uuid, 0);
        boolean pityHit = pityAfter > 0 && misses >= pityAfter;
        if (!pityHit && ThreadLocalRandom.current().nextDouble() >= chance) {
            tableMissStreak.put(uuid, misses + 1);
            return;
        }
        tableMissStreak.remove(uuid);

        Map<Enchantment, Integer> vanillaToAdd = copyEnchantMap(e.getEnchantsToAdd());
        final ApexEnchant picked = pickWeightedEnchant(item, vanillaToAdd);
        if (picked == null) {
            tableMissStreak.put(uuid, misses + 1);
            return;
        }

        int level = rollCeLevel(e.getExpLevelCost(), picked.getMaxLevel());

        // Books hold a single CE from the table; gear still respects the 5-CE cap.
        if (!isBook(item) && (!checkCap(picked, item) || hasEnchantLore(item, picked))) {
            tableMissStreak.put(uuid, misses + 1);
            return;
        }
        if (isBook(item) && hasEnchantLore(item, picked)) {
            tableMissStreak.put(uuid, misses + 1);
            return;
        }

        final boolean bookTarget = isBook(item);
        final Material sourceType = item.getType();
        final int priorMisses = misses;
        scheduleStampAttempts(p, e, picked, level, bookTarget, sourceType, vanillaToAdd, uuid, priorMisses);
    }

    /**
     * 1.8 writes vanilla after this event (books replace the slot). Retry a few times
     * so a won roll actually lands. Table slot 0 is trusted as the result.
     */
    private void scheduleStampAttempts(final Player p,
                                       final org.bukkit.event.enchantment.EnchantItemEvent e,
                                       final ApexEnchant picked, final int level,
                                       final boolean bookTarget, final Material sourceType,
                                       final Map<Enchantment, Integer> vanillaToAdd,
                                       final UUID uuid, final int priorMisses) {
        final AtomicBoolean done = new AtomicBoolean(false);
        final AtomicInteger pending = new AtomicInteger(3);
        int[] delays = {1, 3, 6};
        for (int i = 0; i < delays.length; i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (done.get()) return;
                if (!p.isOnline()) {
                    if (pending.decrementAndGet() <= 0 && done.compareAndSet(false, true)) {
                        tableMissStreak.put(uuid, priorMisses + 1);
                    }
                    return;
                }
                ItemStack stamped = findAndStamp(p, e, picked, level, bookTarget, sourceType, vanillaToAdd);
                if (stamped != null && done.compareAndSet(false, true)) {
                    p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "ENCHANT " + ChatColor.DARK_GRAY + "» "
                            + ChatColor.GRAY + "Your item was blessed with "
                            + picked.getRarity().getColor() + picked.getDisplayName() + " " + toRoman(level)
                            + ChatColor.GRAY + "!");
                    p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1.4f);
                    p.updateInventory();
                    return;
                }
                if (pending.decrementAndGet() <= 0 && done.compareAndSet(false, true)) {
                    tableMissStreak.put(uuid, priorMisses + 1);
                }
            }, delays[i]);
        }
    }

    private ItemStack findAndStamp(Player p, org.bukkit.event.enchantment.EnchantItemEvent e,
                                   ApexEnchant picked, int level, boolean bookTarget,
                                   Material sourceType, Map<Enchantment, Integer> vanillaToAdd) {
        // 1) Still in the table — this is the result. Do not require vanilla enchant match.
        ItemStack slot = e.getInventory() != null ? e.getInventory().getItem(0) : null;
        if (isPlausibleTableResult(slot, bookTarget, sourceType)
                && gg.theapex.core.utils.CustomEnchantUtil.getLevel(slot, picked) <= 0) {
            ItemStack stamped = stampCeOntoResult(slot, picked, level, vanillaToAdd);
            if (stamped != null) {
                e.getInventory().setItem(0, stamped);
                return stamped;
            }
        }

        // 2) Already taken — cursor first, then inventory (keep matching so we don't stamp a random sword)
        ItemStack cursor = p.getItemOnCursor();
        if (cursor != null && cursor.getType() != Material.AIR
                && matchesVanillaResult(cursor, bookTarget, sourceType, vanillaToAdd)
                && gg.theapex.core.utils.CustomEnchantUtil.getLevel(cursor, picked) <= 0) {
            ItemStack stamped = stampCeOntoResult(cursor, picked, level, vanillaToAdd);
            if (stamped != null) {
                p.setItemOnCursor(stamped);
                return stamped;
            }
        }

        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack invItem = contents[i];
            if (invItem == null || invItem.getType() == Material.AIR) continue;
            if (!matchesVanillaResult(invItem, bookTarget, sourceType, vanillaToAdd)) continue;
            if (gg.theapex.core.utils.CustomEnchantUtil.getLevel(invItem, picked) > 0) continue;
            ItemStack stamped = stampCeOntoResult(invItem, picked, level, vanillaToAdd);
            if (stamped != null) {
                p.getInventory().setItem(i, stamped);
                return stamped;
            }
        }
        return null;
    }

    /** Table slot 0 after the click — same item family, not an existing CE apply-book. */
    private boolean isPlausibleTableResult(ItemStack stack, boolean bookTarget, Material sourceType) {
        if (stack == null || stack.getType() == Material.AIR) return false;
        if (bookTarget) {
            if (stack.getType() != Material.ENCHANTED_BOOK) return false;
            return !hasDragDropLore(stack);
        }
        return stack.getType() == sourceType;
    }

    /**
     * CE level follows displayed table cost. Cost 8+ (spawn max without shelves) never
     * rolls I when the CE can go to II+. Max-1 CEs (Blaze) stay I.
     */
    private int rollCeLevel(int expCost, int maxLevel) {
        if (maxLevel <= 1) return 1;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (expCost >= 8) {
            if (maxLevel == 2) return 2;
            return r.nextInt(100) < 60 ? 2 : Math.min(3, maxLevel);
        }
        if (expCost >= 4) {
            if (maxLevel >= 3 && r.nextInt(100) < 15) return 3;
            return Math.min(2, maxLevel);
        }
        if (maxLevel >= 2 && r.nextInt(100) < 10) return 2;
        return 1;
    }

    private Map<Enchantment, Integer> copyEnchantMap(Map<Enchantment, Integer> src) {
        Map<Enchantment, Integer> copy = new HashMap<>();
        if (src == null) return copy;
        for (Map.Entry<Enchantment, Integer> entry : src.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) continue;
            copy.put(entry.getKey(), entry.getValue());
        }
        return copy;
    }

    /**
     * True if this stack looks like the vanilla table result we just enchanted
     * (book with matching stored enchants, or same gear type with those enchants).
     */
    private boolean matchesVanillaResult(ItemStack stack, boolean bookTarget, Material sourceType,
                                         Map<Enchantment, Integer> vanilla) {
        if (stack == null) return false;
        if (bookTarget) {
            if (stack.getType() != Material.ENCHANTED_BOOK) return false;
            // Already a CE apply-book — leave it alone
            if (hasDragDropLore(stack)) return false;
            return hasAllStoredEnchants(stack, vanilla);
        }
        if (stack.getType() != sourceType) return false;
        return hasAllGearEnchants(stack, vanilla);
    }

    private boolean hasDragDropLore(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta() || !stack.getItemMeta().hasLore()) return false;
        for (String line : stack.getItemMeta().getLore()) {
            if (ChatColor.stripColor(line).equals("Drag & Drop to Apply!")) return true;
        }
        return false;
    }

    private boolean hasAllStoredEnchants(ItemStack book, Map<Enchantment, Integer> vanilla) {
        if (vanilla == null || vanilla.isEmpty()) return true;
        ItemMeta raw = book.getItemMeta();
        if (!(raw instanceof EnchantmentStorageMeta)) return false;
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) raw;
        for (Map.Entry<Enchantment, Integer> entry : vanilla.entrySet()) {
            if (!meta.hasStoredEnchant(entry.getKey())) return false;
            if (meta.getStoredEnchantLevel(entry.getKey()) < entry.getValue()) return false;
        }
        return true;
    }

    private boolean hasAllGearEnchants(ItemStack gear, Map<Enchantment, Integer> vanilla) {
        if (vanilla == null || vanilla.isEmpty()) return true;
        for (Map.Entry<Enchantment, Integer> entry : vanilla.entrySet()) {
            if (gear.getEnchantmentLevel(entry.getKey()) < entry.getValue()) return false;
        }
        return true;
    }

    private ItemStack stampCeOntoResult(ItemStack current, ApexEnchant picked, int level,
                                        Map<Enchantment, Integer> vanillaFallback) {
        if (current == null) return null;
        if (current.getType() == Material.ENCHANTED_BOOK || current.getType() == Material.BOOK) {
            Map<Enchantment, Integer> vanilla = readStoredEnchants(current);
            if (vanilla.isEmpty() && vanillaFallback != null) {
                vanilla = vanillaFallback;
            }
            return buildHybridCeBook(vanilla, picked, level);
        }
        return gg.theapex.core.utils.CustomEnchantUtil.setLevel(current.clone(), picked, level);
    }

    private Map<Enchantment, Integer> readStoredEnchants(ItemStack book) {
        Map<Enchantment, Integer> map = new HashMap<>();
        if (book == null || !book.hasItemMeta()) return map;
        ItemMeta raw = book.getItemMeta();
        if (!(raw instanceof EnchantmentStorageMeta)) return map;
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) raw;
        for (Map.Entry<Enchantment, Integer> entry : meta.getStoredEnchants().entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) continue;
            map.put(entry.getKey(), entry.getValue());
        }
        return map;
    }

    /**
     * Enchanted book with stored vanilla enchants + CE book presentation + NBT,
     * so anvil merge and drag-drop both work.
     */
    private ItemStack buildHybridCeBook(Map<Enchantment, Integer> vanilla,
                                        ApexEnchant picked, int level) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
        if (meta == null) return null;

        if (vanilla != null) {
            for (Map.Entry<Enchantment, Integer> entry : vanilla.entrySet()) {
                Enchantment enc = entry.getKey();
                Integer lvl = entry.getValue();
                if (enc == null || lvl == null || lvl <= 0) continue;
                meta.addStoredEnchant(enc, lvl, true);
            }
        }

        meta.setDisplayName(picked.getRarity().getColor() + picked.getDisplayName(level) + " Book");
        List<String> lore = new ArrayList<>();
        lore.addAll(gg.theapex.core.utils.CustomEnchantUtil.descriptionBulletLines(picked));
        lore.add("");
        lore.add(ChatColor.YELLOW + "Drag & Drop to Apply!");
        meta.setLore(lore);
        book.setItemMeta(meta);

        // NBT last so setItemMeta does not strip the CE key.
        try {
            NBTItem nbt = new NBTItem(book);
            nbt.setInteger(gg.theapex.core.utils.CustomEnchantUtil.nbtKey(picked), level);
            return nbt.getItem();
        } catch (Throwable ignored) {
            return book;
        }
    }

    /**
     * Weighted pick among CEs valid for this item.
     * Rarity bias is a mild mix, not a 70% Common first-stage — swords only have
     * one Common (Poison), so the old 70/24/6 dump made almost every stamp Poison.
     * Combat divisor only applies when the pool mixes combat + utility (books).
     */
    private ApexEnchant pickWeightedEnchant(ItemStack item, Map<Enchantment, Integer> vanillaToAdd) {
        List<ApexEnchant> candidates = new ArrayList<>();

        boolean book = isBook(item);
        Set<ApexEnchant.EnchantType> typeFilter = book ? inferCeTypes(vanillaToAdd) : null;
        EnchantSettings settings = plugin.getEnchantSettings();

        for (ApexEnchant ae : ApexEnchant.values()) {
            int rollWeight = settings != null ? settings.getRollWeight(ae) : ae.getWeight();
            if (rollWeight <= 0) continue; // retired / disabled from rolls
            if (book) {
                if (typeFilter != null && !typeFilter.isEmpty() && !typeFilter.contains(ae.getType())) {
                    continue;
                }
            } else if (!canApply(ae, item.getType())) {
                continue;
            }
            if (hasEnchantLore(item, ae)) continue;
            if (getConflict(ae, item) != null) continue;
            candidates.add(ae);
        }
        if (candidates.isEmpty()) return null;

        boolean anyCombat = false;
        boolean anyUtility = false;
        for (int i = 0; i < candidates.size(); i++) {
            if (isCombatCeType(candidates.get(i))) {
                anyCombat = true;
            } else {
                anyUtility = true;
            }
        }
        boolean mixedPool = anyCombat && anyUtility;
        int combatDivisor = mixedPool && settings != null ? settings.getCombatTypeDivisor() : 1;

        List<Integer> weights = new ArrayList<>();
        int totalWeight = 0;
        for (int i = 0; i < candidates.size(); i++) {
            ApexEnchant ae = candidates.get(i);
            int rollWeight = settings != null ? settings.getRollWeight(ae) : ae.getWeight();
            int bias = settings != null ? settings.getRarityBias(ae.getRarityTier()) : (
                    ae.getRarityTier() == 3 ? 22 : ae.getRarityTier() == 2 ? 36 : 48);
            int w = Math.max(1, bias);
            if (mixedPool && isCombatCeType(ae)) {
                w = Math.max(1, w / Math.max(1, combatDivisor));
            }
            w = Math.max(1, (w * Math.max(1, rollWeight)) / 50);
            weights.add(w);
            totalWeight += w;
        }
        if (totalWeight <= 0) return null;

        int roll = ThreadLocalRandom.current().nextInt(totalWeight);
        for (int i = 0; i < candidates.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) return candidates.get(i);
        }
        return candidates.get(candidates.size() - 1);
    }

    private boolean isCombatCeType(ApexEnchant ae) {
        return ae.getType() == ApexEnchant.EnchantType.WEAPON
                || ae.getType() == ApexEnchant.EnchantType.BOW;
    }

    /**
     * Map vanilla stored enchants to CE types so a Protection book does not roll
     * a weapon CE that anvil would refuse to merge onto armor.
     * Unbreaking-only (or unknown) → empty set → full pool.
     */
    private Set<ApexEnchant.EnchantType> inferCeTypes(Map<Enchantment, Integer> vanilla) {
        Set<ApexEnchant.EnchantType> types = EnumSet.noneOf(ApexEnchant.EnchantType.class);
        if (vanilla == null || vanilla.isEmpty()) return types;

        for (Enchantment enc : vanilla.keySet()) {
            if (enc == null) continue;
            if (enc.equals(Enchantment.DAMAGE_ALL)
                    || enc.equals(Enchantment.DAMAGE_UNDEAD)
                    || enc.equals(Enchantment.DAMAGE_ARTHROPODS)
                    || enc.equals(Enchantment.KNOCKBACK)
                    || enc.equals(Enchantment.FIRE_ASPECT)
                    || enc.equals(Enchantment.LOOT_BONUS_MOBS)) {
                types.add(ApexEnchant.EnchantType.WEAPON);
            } else if (enc.equals(Enchantment.PROTECTION_ENVIRONMENTAL)
                    || enc.equals(Enchantment.PROTECTION_FIRE)
                    || enc.equals(Enchantment.PROTECTION_EXPLOSIONS)
                    || enc.equals(Enchantment.PROTECTION_PROJECTILE)
                    || enc.equals(Enchantment.THORNS)
                    || enc.equals(Enchantment.OXYGEN)
                    || enc.equals(Enchantment.WATER_WORKER)) {
                types.add(ApexEnchant.EnchantType.ARMOR);
            } else if (enc.equals(Enchantment.PROTECTION_FALL)
                    || enc.equals(Enchantment.DEPTH_STRIDER)) {
                types.add(ApexEnchant.EnchantType.BOOTS);
            } else if (enc.equals(Enchantment.ARROW_DAMAGE)
                    || enc.equals(Enchantment.ARROW_KNOCKBACK)
                    || enc.equals(Enchantment.ARROW_FIRE)
                    || enc.equals(Enchantment.ARROW_INFINITE)) {
                types.add(ApexEnchant.EnchantType.BOW);
            } else if (enc.equals(Enchantment.LUCK) || enc.equals(Enchantment.LURE)) {
                types.add(ApexEnchant.EnchantType.FISHING_ROD);
            }
            // DURABILITY / dig enchants → no typed family (full pool)
        }
        return types;
    }

    private boolean hasEnchantLore(ItemStack gear, ApexEnchant enchant) {
        return gg.theapex.core.utils.CustomEnchantUtil.getLevel(gear, enchant) > 0;
    }

    /** Adds the CE lore + NBT onto gear in-place (replaces item meta/NBT via returned stack copy). */
    private ItemStack withEnchant(ItemStack gear, ApexEnchant enchant, int level) {
        return gg.theapex.core.utils.CustomEnchantUtil.setLevel(gear, enchant, level);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // DRAG-DROP BOOK APPLY
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onApply(InventoryClickEvent e) {
        // The combiner owns its input slots; the generic drag/drop handler must not consume its cursor book.
        if (e.getView() != null && e.getView().getTopInventory() != null
                && e.getView().getTopInventory().getHolder() instanceof EnchantCombineGUI.CombineHolder) {
            return;
        }
        ItemStack book = e.getCursor();
        ItemStack gear = e.getCurrentItem();
        if (book == null || gear == null) return;
        if (book.getType() != Material.ENCHANTED_BOOK) return;
        if (!isValidGear(gear)) return;

        ItemMeta bookMeta = book.getItemMeta();
        if (bookMeta == null || !bookMeta.hasDisplayName() || !bookMeta.hasLore()) return;

        // SECURITY: Prevent anvil exploit — only accept books containing the secret lore line
        boolean isAuthentic = false;
        for (String line : bookMeta.getLore()) {
            if (ChatColor.stripColor(line).equals("Drag & Drop to Apply!")) {
                isAuthentic = true;
                break;
            }
        }
        if (!isAuthentic) return;

        // Resolve which ApexEnchant this book contains
        ApexEnchant foundEnchant = null;
        int         foundLevel   = 1;
        String raw = ChatColor.stripColor(bookMeta.getDisplayName()).trim();
        // AnvilListener titles end with " Book"; strip so level parses as "II" not "II Book"
        if (raw.endsWith(" Book")) {
            raw = raw.substring(0, raw.length() - 5).trim();
        }

        for (ApexEnchant ae : ApexEnchant.values()) {
            String check = ae.getDisplayName();
            if (raw.startsWith(check)) {
                foundEnchant = ae;
                foundLevel   = gg.theapex.core.utils.CustomEnchantUtil.parseRoman(raw.substring(check.length()).trim());
                break;
            }
        }
        if (foundEnchant == null || foundLevel <= 0) return;

        if (foundEnchant.getWeight() <= 0) {
            if (!(e.getWhoClicked() instanceof Player)) return;
            Player p = (Player) e.getWhoClicked();
            denyApply(p, e, book.clone());
            p.sendMessage(ChatColor.RED + foundEnchant.getDisplayName() + " was retired.");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }
        foundLevel = Math.min(foundLevel, foundEnchant.getMaxLevel());

        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        final ItemStack bookRefund = book.clone();

        // Validate the item type accepts this enchant
        if (!canApply(foundEnchant, gear.getType())) {
            denyApply(p, e, bookRefund);
            p.sendMessage(ChatColor.RED + foundEnchant.getDisplayName() + " cannot be applied to that item!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Check Poison <-> Wither mutual exclusion
        ApexEnchant conflict = getConflict(foundEnchant, gear);
        if (conflict != null) {
            denyApply(p, e, bookRefund);
            p.sendMessage(ChatColor.RED + foundEnchant.getDisplayName()
                    + " cannot be combined with " + conflict.getDisplayName() + " on the same item!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Check per-item enchant cap
        if (!checkCap(foundEnchant, gear)) {
            denyApply(p, e, bookRefund);
            p.sendMessage(ChatColor.RED + "This item has reached its enchantment limit!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        int existingLevel = gg.theapex.core.utils.CustomEnchantUtil.getLevel(gear, foundEnchant);

        // Same merge rules as AnvilListener: higher book replaces; equal level upgrades +1 (I+I=II).
        int applyLevel = foundLevel;
        if (existingLevel > 0) {
            if (foundLevel < existingLevel) {
                denyApply(p, e, bookRefund);
                p.sendMessage(ChatColor.RED + "Item already has "
                        + foundEnchant.getDisplayName() + " " + toRoman(existingLevel) + " or higher!");
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            if (foundLevel == existingLevel) {
                applyLevel = existingLevel + 1;
                if (applyLevel > foundEnchant.getMaxLevel()) {
                    denyApply(p, e, bookRefund);
                    p.sendMessage(ChatColor.RED + foundEnchant.getDisplayName()
                            + " is already max level (" + toRoman(existingLevel) + ")!");
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    return;
                }
            }
        }

        if (existingLevel > 0) {
            p.sendMessage(ChatColor.GOLD + "Upgraded " + foundEnchant.getDisplayName()
                    + " " + toRoman(existingLevel) + " → " + toRoman(applyLevel));
        } else {
            p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD
                    + "Applied " + foundEnchant.getDisplayName() + " " + toRoman(applyLevel));
        }

        e.setCurrentItem(withEnchant(gear, foundEnchant, applyLevel));
        e.setCancelled(true);

        // FIX: safe cursor decrement (was wiping cursor to null which causes client desync on 1.8)
        if (book.getAmount() > 1) {
            book.setAmount(book.getAmount() - 1);
            e.setCursor(book);
        } else {
            e.setCursor(new ItemStack(Material.AIR));
        }

        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(p, QuestType.APPLY_ENCHANTS, 1);
        }

        p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1f);
        Bukkit.getScheduler().runTask(plugin, p::updateInventory);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    private boolean canApply(ApexEnchant enchant, Material mat) {
        if (mat == Material.BOOK || mat == Material.ENCHANTED_BOOK) return true;
        String t = mat.toString();
        switch (enchant.getType()) {
            case WEAPON:    return t.endsWith("SWORD") || t.endsWith("AXE");
            case ARMOR:     return t.endsWith("HELMET") || t.endsWith("CHESTPLATE")
                    || t.endsWith("LEGGINGS") || t.endsWith("BOOTS");
            case BOOTS:     return t.endsWith("BOOTS");
            case BOW:       return t.equals("BOW");
            case FISHING_ROD: return t.equals("FISHING_ROD");
            default:        return false;
        }
    }

    /** Gear that can receive a direct table CE bless (drag-drop still uses this). */
    private boolean isValidGear(ItemStack item) {
        if (item == null) return false;
        String t = item.getType().toString();
        return t.endsWith("SWORD")  || t.endsWith("AXE")
                || t.endsWith("HELMET") || t.endsWith("CHESTPLATE")
                || t.endsWith("LEGGINGS") || t.endsWith("BOOTS")
                || t.equals("BOW")      || t.equals("FISHING_ROD");
    }

    /** Gear or blank/enchanted books at a vanilla table. */
    private boolean isValidEnchantTarget(ItemStack item) {
        return isValidGear(item) || isBook(item);
    }

    private boolean isBook(ItemStack item) {
        if (item == null) return false;
        Material t = item.getType();
        return t == Material.BOOK || t == Material.ENCHANTED_BOOK;
    }

    /** Poison and Wither are mutually exclusive. */
    private ApexEnchant getConflict(ApexEnchant incoming, ItemStack gear) {
        if (incoming == ApexEnchant.POISON
                && gg.theapex.core.utils.CustomEnchantUtil.getLevel(gear, ApexEnchant.WITHER) > 0) {
            return ApexEnchant.WITHER;
        }
        if (incoming == ApexEnchant.WITHER
                && gg.theapex.core.utils.CustomEnchantUtil.getLevel(gear, ApexEnchant.POISON) > 0) {
            return ApexEnchant.POISON;
        }
        return null;
    }

    /**
     * 1.8 drag-drop can consume the cursor book even when the click is cancelled — refund explicitly.
     * Delayed addItem is a fallback only when the book is missing from both cursor and inventory.
     */
    private void denyApply(Player p, InventoryClickEvent e, ItemStack bookRefund) {
        e.setCancelled(true);
        ItemStack refund = bookRefund.clone();
        e.setCursor(refund);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (hasSimilarBook(p.getItemOnCursor(), refund) || hasSimilarBookInInventory(p, refund)) {
                p.updateInventory();
                return;
            }
            HashMap<Integer, ItemStack> leftover = p.getInventory().addItem(refund.clone());
            for (ItemStack drop : leftover.values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), drop);
            }
            p.updateInventory();
        });
    }

    private boolean hasSimilarBook(ItemStack stack, ItemStack refund) {
        return stack != null && stack.getType() == Material.ENCHANTED_BOOK && stack.isSimilar(refund);
    }

    private boolean hasSimilarBookInInventory(Player p, ItemStack refund) {
        for (ItemStack slot : p.getInventory().getContents()) {
            if (hasSimilarBook(slot, refund)) return true;
        }
        return false;
    }

    /** Max custom enchants per gear piece (must match {@link AnvilListener}). */
    private static final int MAX_CUSTOM_ENCHANTS = 6;

    private boolean checkCap(ApexEnchant incoming, ItemStack gear) {
        int cap = MAX_CUSTOM_ENCHANTS;
        int count = 0;
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.getWeight() <= 0) continue;
            if (ae == incoming) continue;
            if (gg.theapex.core.utils.CustomEnchantUtil.getLevel(gear, ae) > 0) count++;
        }
        return count < cap;
    }

    private String toRoman(int n) {
        if (n == 1) return "I";
        if (n == 2) return "II";
        if (n == 3) return "III";
        return String.valueOf(n);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickupStripRetired(PlayerPickupItemEvent e) {
        ItemStack stack = e.getItem().getItemStack();
        ItemStack cleaned = HiddenItemLore.sanitize(stack);
        if (cleaned != stack) e.getItem().setItemStack(cleaned);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpenStripRetired(InventoryOpenEvent e) {
        Inventory inv = e.getInventory();
        if (inv == null) return;
        if (!isWorldContainer(inv)) return;
        HiddenItemLore.sanitizeInventory(inv);
    }

    private static boolean isWorldContainer(Inventory inv) {
        InventoryType type = inv.getType();
        if (type == InventoryType.ENDER_CHEST) return true;
        InventoryHolder holder = inv.getHolder();
        if (holder instanceof org.bukkit.block.Chest) return true;
        if (holder instanceof org.bukkit.block.DoubleChest) return true;
        if (holder instanceof org.bukkit.block.Hopper) return true;
        if (holder instanceof org.bukkit.block.Dispenser) return true;
        if (holder instanceof org.bukkit.block.Dropper) return true;
        if (holder instanceof org.bukkit.entity.minecart.StorageMinecart) return true;
        if (holder instanceof org.bukkit.entity.minecart.HopperMinecart) return true;
        return false;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        enchanterClickCooldown.remove(id);
        tableMissStreak.remove(id);
    }
}
