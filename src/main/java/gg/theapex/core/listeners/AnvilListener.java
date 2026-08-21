package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.enums.ApexEnchant.EnchantType;
import net.minecraft.server.v1_8_R3.ContainerAnvil;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.PacketPlayOutSetSlot;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_8_R3.inventory.CraftItemStack;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.Repairable;
import org.bukkit.scheduler.BukkitRunnable;

import java.lang.reflect.Method;
import java.util.*;

public class AnvilListener implements Listener {

    private final ApexCore plugin;

    // =========================================================================
    // CONFLICT MAP — Enchants that cannot coexist on the same item.
    // Checked at merge time; blocks application silently at anvil.
    // =========================================================================
    private static final Map<ApexEnchant, ApexEnchant> CONFLICTS = new HashMap<>();
    static {
        CONFLICTS.put(ApexEnchant.POISON,  ApexEnchant.WITHER);
        CONFLICTS.put(ApexEnchant.WITHER,  ApexEnchant.POISON);
    }

    // 1.8 client hides / greys the result when cost is 0 or >= 40 ("Too Expensive").
    private static final int MAX_CLIENT_ANVIL_COST = 39;

    // =========================================================================
    // MAX CUSTOM ENCHANTS PER ITEM (swords, axes, bow, rod, armor pieces)
    // =========================================================================
    private static final int MAX_CUSTOM_ENCHANTS = 5;

    private int getMaxCustomEnchants(Material mat) {
        String type = mat.toString();
        if (type.endsWith("_SWORD") || type.endsWith("_AXE")) return MAX_CUSTOM_ENCHANTS;
        if (type.equals("BOW") || type.equals("FISHING_ROD")) return MAX_CUSTOM_ENCHANTS;
        if (type.endsWith("_HELMET") || type.endsWith("_CHESTPLATE")
                || type.endsWith("_LEGGINGS") || type.endsWith("_BOOTS")) return MAX_CUSTOM_ENCHANTS;
        return MAX_CUSTOM_ENCHANTS;
    }

    public AnvilListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // =========================================================================
    // EVENT HANDLER
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvilInteract(InventoryClickEvent e) {
        if (e.getView() == null || e.getView().getTopInventory().getType() != InventoryType.ANVIL) return;

        if (e.getRawSlot() == 2) {
            handleResultClick(e);
            return;
        }

        scheduleAnvilRefresh(e.getView().getTopInventory());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvilDrag(InventoryDragEvent e) {
        if (e.getView() == null || e.getView().getTopInventory().getType() != InventoryType.ANVIL) return;
        scheduleAnvilRefresh(e.getView().getTopInventory());
    }

    private void scheduleAnvilRefresh(Inventory anvilInv) {
        new BukkitRunnable() {
            @Override
            public void run() {
                updateAnvilResult(anvilInv);
            }
        }.runTaskLater(plugin, 1L);
    }

    // =========================================================================
    // UPDATE RESULT SLOT
    // =========================================================================
    private void updateAnvilResult(Inventory inv) {
        Player viewer = getAnvilViewer(inv);
        if (viewer == null) return;
        InventoryView view = viewer.getOpenInventory();
        if (view == null || view.getTopInventory() == null
                || view.getTopInventory().getType() != InventoryType.ANVIL) return;

        // Container slots (0/1/2) — CraftInventoryAnvil in 1.8 only wraps the 2 input slots,
        // so Inventory.getItem(2) / setItem(2) often no-ops and wipes the vanilla result.
        ItemStack first  = view.getItem(0);
        ItemStack second = view.getItem(1);

        if (first != null && first.getType() != Material.AIR && isRenameProtected(first)) {
            applyAnvilOutput(viewer, null, 0);
            return;
        }
        if (second != null && second.getType() != Material.AIR && isRenameProtected(second)) {
            applyAnvilOutput(viewer, null, 0);
            return;
        }

        // Item sinks: Unrepairable and 24/7 Starter gear cannot be repaired/merged in anvils.
        if (isAnvilBlocked(first) || isAnvilBlocked(second)) {
            applyAnvilOutput(viewer, null, 0);
            return;
        }

        // One filled slot = vanilla rename. Do not clear the result or renaming breaks.
        if (first == null || second == null ||
                first.getType() == Material.AIR || second.getType() == Material.AIR) {
            return;
        }

        boolean firstIsBook  = first.getType() == Material.ENCHANTED_BOOK;
        boolean secondIsBook = second.getType() == Material.ENCHANTED_BOOK;
        boolean isSameItem   = first.getType() == second.getType();
        boolean materialRepair = isMaterialRepairPair(first, second);

        if (!isSameItem && !firstIsBook && !secondIsBook && !materialRepair) {
            applyAnvilOutput(viewer, null, 0);
            return;
        }

        ItemStack result;
        if (firstIsBook ^ secondIsBook) {
            // Accept book in either slot — target is always the gear piece
            ItemStack target    = firstIsBook ? second : first;
            ItemStack sacrifice = firstIsBook ? first : second;
            result = createMergedItem(target, sacrifice);
        } else if (isMaterialRepairPair(first, second)) {
            ItemStack target    = isRepairGear(first) ? first : second;
            ItemStack sacrifice = target == first ? second : first;
            result = createMergedItem(target, sacrifice);
        } else {
            result = createMergedItem(first, second);
        }

        if (result != null) {
            int cost = clampAnvilCost(resolveXpCost(inv, first, second));
            result = withTemporaryAnvilCostLore(result, cost, calculateMoneyCost(cost), calculateTokenCost(cost));
            applyAnvilOutput(viewer, result, cost);
        } else {
            applyAnvilOutput(viewer, null, 0);
        }
    }

    private Player getAnvilViewer(Inventory inv) {
        if (inv == null || inv.getViewers() == null || inv.getViewers().isEmpty()) return null;
        Object viewer = inv.getViewers().get(0);
        return viewer instanceof Player ? (Player) viewer : null;
    }

    /**
     * 1.8 anvil GUI only paints slot 2 when the window-cost property is 1–39.
     * Bukkit Inventory.setItem(2) is unreliable here, so write the result through NMS.
     */
    private void applyAnvilOutput(Player player, ItemStack result, int cost) {
        if (player == null || !(player instanceof CraftPlayer)) return;
        EntityPlayer nms = ((CraftPlayer) player).getHandle();
        if (!(nms.activeContainer instanceof ContainerAnvil)) return;

        ContainerAnvil anvil = (ContainerAnvil) nms.activeContainer;
        boolean empty = result == null || result.getType() == Material.AIR;
        net.minecraft.server.v1_8_R3.ItemStack nmsStack = empty ? null : CraftItemStack.asNMSCopy(result);
        anvil.getSlot(2).set(nmsStack);

        int sendCost = empty ? 0 : clampAnvilCost(cost);
        anvil.a = sendCost;
        nms.setContainerData(anvil, 0, sendCost);
        nms.playerConnection.sendPacket(new PacketPlayOutSetSlot(anvil.windowId, 2, nmsStack));
    }

    private int clampAnvilCost(int cost) {
        return Math.max(1, Math.min(MAX_CLIENT_ANVIL_COST, cost));
    }

    // =========================================================================
    // HANDLE RESULT CLICK (XP Deduction + Item Give)
    // =========================================================================
    private void handleResultClick(InventoryClickEvent e) {
        ItemStack result = e.getCurrentItem();
        if (result == null || result.getType() == Material.AIR) return;
        if (!(e.getWhoClicked() instanceof Player)) return;

        Player p = (Player) e.getWhoClicked();

        if (e.getCursor() != null && e.getCursor().getType() != Material.AIR) {
            e.setCancelled(true);
            return;
        }

        InventoryView view = e.getView();
        Inventory inv = e.getInventory();
        ItemStack left  = view != null ? view.getItem(0) : inv.getItem(0);
        ItemStack right = view != null ? view.getItem(1) : inv.getItem(1);

        if ((left != null && isRenameProtected(left)) || (right != null && isRenameProtected(right))) {
            e.setCancelled(true);
            applyAnvilOutput(p, null, 0);
            p.sendMessage(ChatColor.RED + "That item cannot be renamed in an anvil.");
            return;
        }

        if (isAnvilBlocked(left) || isAnvilBlocked(right)) {
            e.setCancelled(true);
            applyAnvilOutput(p, null, 0);
            p.sendMessage(ChatColor.RED + "Unrepairable and Starter items cannot be used in anvils.");
            return;
        }

        if (left != null && right != null) {
            e.setCancelled(true);

            int cost = clampAnvilCost(resolveXpCost(inv, left, right));

            int tokenCost = calculateTokenCost(cost);
            double moneyCost = calculateMoneyCost(cost);
            if (p.getLevel() < cost && p.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                p.sendMessage(ChatColor.RED + "You need " + cost + " XP levels to use the anvil!");
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                if (tokenCost > 0 && plugin.getPlayerDataManager().getTokens(p.getUniqueId()) < tokenCost) {
                    p.sendMessage(ChatColor.RED + "You need " + tokenCost + " tokens to use the anvil!");
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    return;
                }
                if (moneyCost > 0 && plugin.getEconomyManager().getBalance(p) < moneyCost) {
                    p.sendMessage(ChatColor.RED + "You need $" + String.format("%,.0f", moneyCost) + " to use the anvil!");
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    return;
                }
            }

            // Clean up any temporary lore we may have added
            ItemStack finalResult = result.clone();
            ItemMeta meta = finalResult.getItemMeta();
            List<String> lore = meta != null ? meta.getLore() : null;
            if (meta != null && lore != null) {
                lore.removeIf(this::isTemporaryAnvilCostLore);
                meta.setLore(lore);
                finalResult.setItemMeta(meta);
            }

            boolean success = false;

            if (e.isShiftClick()) {
                HashMap<Integer, ItemStack> leftover = p.getInventory().addItem(finalResult);
                if (leftover.isEmpty()) success = true;
                else p.sendMessage(ChatColor.RED + "Inventory full!");
            } else {
                p.setItemOnCursor(finalResult);
                success = true;
            }

            if (success) {
                if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                    p.setLevel(p.getLevel() - cost);
                    if (tokenCost > 0) plugin.getPlayerDataManager().removeTokens(p.getUniqueId(), tokenCost);
                    if (moneyCost > 0) plugin.getEconomyManager().withdraw(p, moneyCost);
                    p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1f);
                }

                int gearSlot = 0;
                int matSlot = 1;
                ItemStack gear = left;
                ItemStack material = right;
                if (!isMaterialRepairPair(left, right)) {
                    gearSlot = -1;
                } else if (!isRepairGear(left)) {
                    gear = right;
                    material = left;
                    gearSlot = 1;
                    matSlot = 0;
                }

                if (gearSlot >= 0) {
                    int damageRepaired = gear.getDurability() - result.getDurability();
                    if (damageRepaired > 0 && material != null) {
                        int maxDurability       = gear.getType().getMaxDurability();
                        double durabilityPerMat = maxDurability * 0.25;
                        int materialsNeeded     = (int) Math.ceil(damageRepaired / durabilityPerMat);
                        materialsNeeded         = Math.max(1, Math.min(materialsNeeded, material.getAmount()));
                        if (material.getAmount() > materialsNeeded) {
                            material.setAmount(material.getAmount() - materialsNeeded);
                            inv.setItem(matSlot, material);
                        } else {
                            inv.setItem(matSlot, null);
                        }
                    } else {
                        inv.setItem(matSlot, null);
                    }
                    inv.setItem(gearSlot, null);
                } else {
                    inv.setItem(1, null);
                    inv.setItem(0, null);
                }
                applyAnvilOutput(p, null, 0);
                p.updateInventory();
            }
        }
    }


    // =========================================================================
    // CONFIGURABLE MONEY / TOKEN COSTS + TEMPORARY RESULT LORE
    // Money defaults to: base + (vanilla/anvil XP cost * per-xp-level).
    // The lore is only shown on the anvil result preview and is stripped before
    // the item is given to the player.
    // =========================================================================
    private int resolveXpCost(Inventory inv, ItemStack left, ItemStack right) {
        if (plugin.getConfig().getBoolean("custom-anvil.use-vanilla-xp-cost", true)) {
            int vanilla = readVanillaRepairCost(inv);
            if (vanilla > 0) return vanilla;
        }
        return calculateRepairCost(left, right);
    }

    private int readVanillaRepairCost(Inventory inv) {
        if (inv == null) return -1;
        try {
            Method method = inv.getClass().getMethod("getRepairCost");
            Object value = method.invoke(inv);
            if (value instanceof Number) return Math.max(0, ((Number) value).intValue());
        } catch (Throwable ignored) {
            // 1.8 forks may not expose this through the public inventory class.
        }
        return -1;
    }

    private double calculateMoneyCost(int xpCost) {
        boolean enabled = plugin.getConfig().getBoolean("custom-anvil.money.enabled", true);
        if (!enabled) return 0.0D;

        double oldFlat = plugin.getConfig().getDouble("custom-anvil.money-cost", 0.0D);
        double base = plugin.getConfig().getDouble("custom-anvil.money.base", oldFlat > 0.0D ? oldFlat : 50.0D);
        double perLevel = plugin.getConfig().getDouble("custom-anvil.money.per-xp-level", oldFlat > 0.0D ? 0.0D : 50.0D);
        double cost = base + (Math.max(0, xpCost) * perLevel);
        return Math.max(0.0D, cost);
    }

    private int calculateTokenCost(int xpCost) {
        boolean enabled = plugin.getConfig().getBoolean("custom-anvil.tokens.enabled", false);
        if (!enabled) return Math.max(0, plugin.getConfig().getInt("custom-anvil.token-cost", 0));

        int oldFlat = plugin.getConfig().getInt("custom-anvil.token-cost", 0);
        int base = plugin.getConfig().getInt("custom-anvil.tokens.base", oldFlat);
        int perLevel = plugin.getConfig().getInt("custom-anvil.tokens.per-xp-level", 0);
        return Math.max(0, base + (Math.max(0, xpCost) * perLevel));
    }

    private ItemStack withTemporaryAnvilCostLore(ItemStack item, int xpCost, double moneyCost, int tokenCost) {
        if (item == null || item.getType() == Material.AIR) return item;
        if (!plugin.getConfig().getBoolean("custom-anvil.show-cost-lore", true)) return item;
        if (moneyCost <= 0.0D && tokenCost <= 0) return item;

        ItemStack clone = item.clone();
        ItemMeta meta = clone.getItemMeta();
        if (meta == null) return clone;

        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.removeIf(this::isTemporaryAnvilCostLore);

        if (moneyCost > 0.0D) {
            String format = plugin.getConfig().getString("custom-anvil.money.result-lore", "&7Anvil Cost: &6{money}");
            lore.add(color(formatCostLine(format, xpCost, moneyCost, tokenCost)));
        }
        if (tokenCost > 0) {
            String format = plugin.getConfig().getString("custom-anvil.tokens.result-lore", "&7Token Cost: &e{tokens}");
            lore.add(color(formatCostLine(format, xpCost, moneyCost, tokenCost)));
        }

        meta.setLore(lore);
        clone.setItemMeta(meta);
        return clone;
    }

    private String formatCostLine(String line, int xpCost, double moneyCost, int tokenCost) {
        return line
                .replace("${cost}", formatMoney(moneyCost))
                .replace("{xp}", String.valueOf(xpCost))
                .replace("{levels}", String.valueOf(xpCost))
                .replace("{money}", formatMoney(moneyCost))
                .replace("{cost}", formatMoney(moneyCost))
                .replace("{tokens}", String.valueOf(tokenCost));
    }

    private String formatMoney(double money) {
        if (Math.abs(money - Math.rint(money)) < 0.01D) {
            return "$" + String.format("%,.0f", money);
        }
        return "$" + String.format("%,.2f", money);
    }

    private String color(String line) {
        return ChatColor.translateAlternateColorCodes('&', line == null ? "" : line);
    }

    private boolean isTemporaryAnvilCostLore(String line) {
        if (line == null) return false;
        String stripped = ChatColor.stripColor(line).trim().toLowerCase();
        return stripped.startsWith("anvil cost:")
                || stripped.startsWith("token cost:")
                || stripped.startsWith("money cost:")
                || stripped.contains("temporary anvil cost");
    }

    // =========================================================================
    // XP COST CALCULATION
    // Scales by tier: T1 (Common) = level*2, T2 (Rare) = level*5, T3 (Legendary) = level*10
    // Capped at vanilla 40 level limit.
    // =========================================================================
    private int calculateRepairCost(ItemStack target, ItemStack sacrifice) {
        int cost = 1; // Base anvil fee

        if (isRepairable(target.getType()) && target.getDurability() > 0) cost += 2;
        if (isMaterialRepairPair(target, sacrifice)) cost += 1;

        Map<Object, Integer> sacrificeEnchants = new HashMap<>();
        loadEnchants(sacrifice, sacrificeEnchants);

        for (Map.Entry<Object, Integer> entry : sacrificeEnchants.entrySet()) {
            int level   = entry.getValue();
            Object key  = entry.getKey();

            if (key instanceof ApexEnchant) {
                ApexEnchant ae = (ApexEnchant) key;
                int tierCost;
                switch (ae.getRarityTier()) {
                    case 1: tierCost = level * 2;  break; // Common   — cheap
                    case 2: tierCost = level * 5;  break; // Rare     — mid
                    case 3: tierCost = level * 10; break; // Legendary — expensive
                    default: tierCost = level * 2;
                }
                cost += tierCost;
            } else {
                cost += level; // Vanilla enchants stay cheap
            }
        }

        return Math.min(cost, MAX_CLIENT_ANVIL_COST);
    }

    // =========================================================================
    // CORE MERGE LOGIC
    // =========================================================================
    private ItemStack createMergedItem(ItemStack target, ItemStack sacrifice) {
        ItemStack result = target.clone();

        // --- 1. REPAIR DURABILITY ---
        if (target.getType() == sacrifice.getType() && isRepairable(target.getType())) {
            short maxDurability     = target.getType().getMaxDurability();
            int bonus               = (int) (maxDurability * 0.12);
            int sacrificeRemaining  = maxDurability - sacrifice.getDurability();
            int newDamage           = target.getDurability() - (sacrificeRemaining + bonus);
            if (newDamage < 0) newDamage = 0;
            result.setDurability((short) newDamage);
        } else if (isMaterialRepairPair(target, sacrifice)) {
            applyMaterialDurabilityRepair(result, target, sacrifice);
        }

        // --- 2. LOAD ENCHANTS FROM BOTH INPUTS ---
        Map<Object, Integer> targetEnchants   = new HashMap<>();
        Map<Object, Integer> sacrificeEnchants = new HashMap<>();

        loadEnchants(target,   targetEnchants);
        loadEnchants(sacrifice, sacrificeEnchants);

        // --- 3. MERGE WITH CONFLICT + CAP CHECKS ---
        boolean droppedSacrificeCe = false;
        for (Map.Entry<Object, Integer> entry : sacrificeEnchants.entrySet()) {
            Object key  = entry.getKey();
            int level   = entry.getValue();

            // 3a. Item slot compatibility
            if (!canApply(key, result.getType())) {
                if (key instanceof ApexEnchant) droppedSacrificeCe = true;
                continue;
            }

            // 3b. Conflict check (e.g. Poison blocks Wither)
            if (key instanceof ApexEnchant) {
                ApexEnchant incoming = (ApexEnchant) key;
                ApexEnchant conflict = CONFLICTS.get(incoming);
                if (conflict != null && targetEnchants.containsKey(conflict)) {
                    droppedSacrificeCe = true;
                    continue; // Blocked
                }
            }

            // 3c. Max custom enchant cap per item type
            if (key instanceof ApexEnchant && result.getType() != Material.ENCHANTED_BOOK) {
                int cap         = getMaxCustomEnchants(result.getType());
                long current    = targetEnchants.keySet().stream()
                        .filter(k -> k instanceof ApexEnchant)
                        .count();
                // Only block if the key is NEW (not an upgrade)
                if (!targetEnchants.containsKey(key) && current >= cap) {
                    droppedSacrificeCe = true;
                    continue;
                }
            }

            mergeIntoMap(targetEnchants, key, level);
        }

        // Refuse merge if a sacrifice custom enchant would be silently lost
        if (droppedSacrificeCe) {
            return null;
        }

        // --- 4. APPLY TO RESULT ITEM ---
        ItemMeta meta = result.getItemMeta();

        // Clear existing enchants from NBT to prevent duplicates
        for (Enchantment enc : meta.getEnchants().keySet()) meta.removeEnchant(enc);
        if (meta instanceof EnchantmentStorageMeta) {
            for (Enchantment enc : ((EnchantmentStorageMeta) meta).getStoredEnchants().keySet())
                ((EnchantmentStorageMeta) meta).removeStoredEnchant(enc);
        }

        List<String> newLore = new ArrayList<>();

        // 4a. Apply vanilla enchants (books via meta; gear via unsafe on stack for Prot V / Unb V on 1.8)
        List<Map.Entry<Enchantment, Integer>> vanillaToApply = new ArrayList<>();
        for (Map.Entry<Object, Integer> entry : targetEnchants.entrySet()) {
            if (!(entry.getKey() instanceof Enchantment)) continue;
            Enchantment enc = (Enchantment) entry.getKey();
            int level = entry.getValue();
            if (result.getType() == Material.ENCHANTED_BOOK) {
                ((EnchantmentStorageMeta) meta).addStoredEnchant(enc, level, true);
            } else {
                vanillaToApply.add(new AbstractMap.SimpleEntry<>(enc, level));
            }
        }

        // 4b. Sort custom enchants: Legendary → Rare → Common
        List<ApexEnchant> sortedCustoms = new ArrayList<>();
        for (Object key : targetEnchants.keySet()) {
            if (key instanceof ApexEnchant) sortedCustoms.add((ApexEnchant) key);
        }
        sortedCustoms.sort((a, b) -> Integer.compare(b.getRarityTier(), a.getRarityTier()));

        // 4c. Build Lore
        if (result.getType() == Material.ENCHANTED_BOOK && !sortedCustoms.isEmpty()) {
            // Book Format — show primary enchant in title
            ApexEnchant primary = sortedCustoms.get(0);
            int lvl             = targetEnchants.get(primary);
            meta.setDisplayName(getRarityColor(primary) + primary.getDisplayName(lvl) + " Book");
            newLore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------");
            for (String line : primary.getDescriptionLines()) newLore.add(ChatColor.GOLD + line);
            newLore.add("");
            newLore.add(ChatColor.YELLOW + "Drag & Drop to Apply!");
            newLore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------");
        } else {
            // Gear Format — list all custom enchants by tier
            for (ApexEnchant ae : sortedCustoms) {
                newLore.add(getRarityColor(ae) + ae.getDisplayName(targetEnchants.get(ae)));
            }
            // Preserve non-enchant lore (kill counters, item names, etc.)
            newLore.addAll(extractExtraLore(target));
        }

        if (meta instanceof Repairable) ((Repairable) meta).setRepairCost(0); // Keep anvil reuse cheap
        meta.setLore(newLore);
        result.setItemMeta(meta);
        for (Map.Entry<Enchantment, Integer> entry : vanillaToApply) {
            result.addUnsafeEnchantment(entry.getKey(), entry.getValue());
        }
        // Persist custom enchant levels in NBT for combat readers
        for (ApexEnchant ae : sortedCustoms) {
            Integer lvl = targetEnchants.get(ae);
            if (lvl != null && lvl > 0) {
                result = gg.theapex.core.utils.CustomEnchantUtil.setLevel(result, ae, lvl);
            }
        }
        return result;
    }

    // =========================================================================
    // MERGE LEVEL LOGIC — I+I=II, I+II=II, also respects existing over-cap levels
    // =========================================================================
    private void mergeIntoMap(Map<Object, Integer> map, Object key, int incomingLevel) {
        int vanillaMax     = getMaxLevel(key);
        int current        = map.getOrDefault(key, 0);
        int effectiveLimit = Math.max(vanillaMax, Math.max(current, incomingLevel));
        int newLevel       = current;

        if (incomingLevel > current)       newLevel = incomingLevel;
        else if (incomingLevel == current) newLevel = current + 1;

        if (newLevel > effectiveLimit) newLevel = effectiveLimit;
        if (newLevel > 0) map.put(key, newLevel);
    }

    // =========================================================================
    // canApply — Updated for all new EnchantTypes
    // =========================================================================
    private boolean canApply(Object enchant, Material mat) {
        if (mat == Material.ENCHANTED_BOOK) return true; // Books hold anything

        if (enchant instanceof ApexEnchant) {
            ApexEnchant ae = (ApexEnchant) enchant;
            String type    = mat.toString();

            switch (ae.getType()) {
                case WEAPON:
                    return type.endsWith("_SWORD") || type.endsWith("_AXE");
                case ARMOR:
                    return type.endsWith("_HELMET") || type.endsWith("_CHESTPLATE") ||
                            type.endsWith("_LEGGINGS") || type.endsWith("_BOOTS");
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
        if (enchant instanceof Enchantment) {
            Enchantment enc = (Enchantment) enchant;
            if (enc.canEnchantItem(new ItemStack(mat))) return true;
            // 1.8 canEnchantItem is type-only, but some forks/items fail the probe.
            return isVanillaCompatible(enc, mat);
        }
        return false;
    }

    /** Fallback when {@link Enchantment#canEnchantItem} rejects a legal 1.8 pairing. */
    private boolean isVanillaCompatible(Enchantment enc, Material mat) {
        if (enc == null || mat == null) return false;
        if (enc.equals(Enchantment.DURABILITY)) return isRepairable(mat);
        if (mat == Material.BOW) {
            return enc.equals(Enchantment.ARROW_DAMAGE)
                    || enc.equals(Enchantment.ARROW_KNOCKBACK)
                    || enc.equals(Enchantment.ARROW_FIRE)
                    || enc.equals(Enchantment.ARROW_INFINITE);
        }
        if (mat == Material.FISHING_ROD) {
            return enc.equals(Enchantment.LUCK) || enc.equals(Enchantment.LURE);
        }
        String name = mat.name();
        boolean armor = name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
        if (armor) {
            return enc.equals(Enchantment.PROTECTION_ENVIRONMENTAL)
                    || enc.equals(Enchantment.PROTECTION_FIRE)
                    || enc.equals(Enchantment.PROTECTION_EXPLOSIONS)
                    || enc.equals(Enchantment.PROTECTION_PROJECTILE)
                    || enc.equals(Enchantment.PROTECTION_FALL)
                    || enc.equals(Enchantment.THORNS)
                    || enc.equals(Enchantment.OXYGEN)
                    || enc.equals(Enchantment.WATER_WORKER)
                    || enc.equals(Enchantment.DEPTH_STRIDER);
        }
        if (name.endsWith("_SWORD")) {
            return enc.equals(Enchantment.DAMAGE_ALL)
                    || enc.equals(Enchantment.DAMAGE_UNDEAD)
                    || enc.equals(Enchantment.DAMAGE_ARTHROPODS)
                    || enc.equals(Enchantment.KNOCKBACK)
                    || enc.equals(Enchantment.FIRE_ASPECT)
                    || enc.equals(Enchantment.LOOT_BONUS_MOBS);
        }
        boolean tool = name.endsWith("_PICKAXE") || name.endsWith("_AXE")
                || name.endsWith("_SPADE") || name.endsWith("_HOE") || mat == Material.SHEARS;
        if (tool) {
            return enc.equals(Enchantment.DIG_SPEED)
                    || enc.equals(Enchantment.SILK_TOUCH)
                    || enc.equals(Enchantment.LOOT_BONUS_BLOCKS);
        }
        return false;
    }

    // =========================================================================
    // UTILS
    // =========================================================================
    private boolean isRepairable(Material type) {
        return type.getMaxDurability() > 0 && type != Material.ENCHANTED_BOOK;
    }

    private boolean isRepairGear(ItemStack item) {
        return item != null && item.getType() != Material.AIR && isRepairable(item.getType());
    }

    /** Gear + ingot/gem repair (e.g. diamond sword + diamond). */
    private boolean isMaterialRepairPair(ItemStack a, ItemStack b) {
        if (a == null || b == null) return false;
        return isMaterialRepairFor(a, b) || isMaterialRepairFor(b, a);
    }

    private boolean isMaterialRepairFor(ItemStack gear, ItemStack material) {
        if (!isRepairGear(gear) || material == null) return false;
        Material expected = getRepairMaterial(gear.getType());
        return expected != null && material.getType() == expected;
    }

    /** Vanilla-style repair ingredient for tools/armor (1.8). */
    private Material getRepairMaterial(Material gearType) {
        String name = gearType.name();
        if (name.startsWith("DIAMOND_")) return Material.DIAMOND;
        if (name.startsWith("IRON_") || name.startsWith("CHAINMAIL_")) return Material.IRON_INGOT;
        if (name.startsWith("GOLD_")) return Material.GOLD_INGOT;
        if (name.startsWith("STONE_")) return Material.COBBLESTONE;
        if (name.startsWith("WOOD_")) return Material.WOOD;
        if (name.startsWith("LEATHER_")) return Material.LEATHER;
        return null;
    }

    /** Each repair unit restores 25% of max durability (vanilla anvil rule). */
    private void applyMaterialDurabilityRepair(ItemStack result, ItemStack target, ItemStack sacrifice) {
        int maxDurability = target.getType().getMaxDurability();
        if (maxDurability <= 0) return;

        int perUnit = (int) Math.ceil(maxDurability * 0.25);
        if (perUnit < 1) perUnit = 1;

        int repairPool = perUnit * Math.max(1, sacrifice.getAmount());
        int currentDamage = target.getDurability();
        int newDamage = Math.max(0, currentDamage - repairPool);
        result.setDurability((short) newDamage);
    }

    private int getMaxLevel(Object key) {
        if (key instanceof ApexEnchant) return ((ApexEnchant) key).getMaxLevel();
        if (key instanceof Enchantment)  return ((Enchantment)  key).getMaxLevel();
        return 5;
    }

    private String getRarityColor(ApexEnchant ae) {
        switch (ae.getRarityTier()) {
            case 1: return "§a";
            case 2: return "§e";
            case 3: return "§6";
            default: return "§7";
        }
    }

    private void loadEnchants(ItemStack item, Map<Object, Integer> map) {
        if (item == null) return;

        for (Map.Entry<Enchantment, Integer> e : item.getEnchantments().entrySet()) {
            if (e.getKey() == null || e.getValue() == null || e.getValue() <= 0) continue;
            mergeIntoMap(map, e.getKey(), e.getValue());
        }

        if (!item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();

        if (meta instanceof EnchantmentStorageMeta) {
            for (Map.Entry<Enchantment, Integer> e : ((EnchantmentStorageMeta) meta).getStoredEnchants().entrySet()) {
                if (e.getKey() == null || e.getValue() == null || e.getValue() <= 0) continue;
                mergeIntoMap(map, e.getKey(), e.getValue());
            }
        }

        // Prefer NBT custom enchants, then lore fallback
        for (ApexEnchant ae : ApexEnchant.values()) {
            int nbtLevel = gg.theapex.core.utils.CustomEnchantUtil.getLevel(item, ae);
            if (nbtLevel > 0) {
                if (!map.containsKey(ae)) map.put(ae, nbtLevel);
                else mergeIntoMap(map, ae, nbtLevel);
            }
        }

        // Special: Enchanted Books store primary enchant in DisplayName
        if (item.getType() == Material.ENCHANTED_BOOK && meta.hasDisplayName()) {
            String dn = meta.getDisplayName();
            if (dn.endsWith(" Book")) dn = dn.substring(0, dn.length() - 5);
            ApexEnchant ae = parseEnchantFromLore(dn);
            if (ae != null) {
                int level = parseLevelFromLore(dn, ae);
                if (!map.containsKey(ae)) map.put(ae, level);
                else mergeIntoMap(map, ae, level);
            }
        }
    }

    private ApexEnchant parseEnchantFromLore(String line) {
        String stripped = ChatColor.stripColor(line).trim().toLowerCase();
        if (stripped.isEmpty()) return null;
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (stripped.startsWith(ae.getDisplayName().toLowerCase())) return ae;
            if (stripped.startsWith(ae.getName().toLowerCase())) return ae;
        }
        return null;
    }

    private int parseLevelFromLore(String line, ApexEnchant ae) {
        String stripped = ChatColor.stripColor(line).trim();
        String display  = ae.getDisplayName();
        String suffix   = "";
        if (stripped.toLowerCase().startsWith(display.toLowerCase()) && stripped.length() > display.length())
            suffix = stripped.substring(display.length()).trim();
        else if (stripped.toLowerCase().startsWith(ae.getName().toLowerCase()) && stripped.length() > ae.getName().length())
            suffix = stripped.substring(ae.getName().length()).trim();
        if (suffix.isEmpty()) return 1;
        int parsed = gg.theapex.core.utils.CustomEnchantUtil.parseRoman(suffix);
        return parsed > 0 ? parsed : 1;
    }

    private List<String> extractExtraLore(ItemStack item) {
        List<String> extra = new ArrayList<>();
        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return extra;
        for (String line : item.getItemMeta().getLore()) {
            if (isTemporaryAnvilCostLore(line)) continue;
            if (parseEnchantFromLore(line) != null) continue;
            if (item.getType() == Material.ENCHANTED_BOOK) {
                String s = ChatColor.stripColor(line).trim();
                if (s.contains("Drag") || s.contains("-----") || s.isEmpty()) continue;
            }
            extra.add(line);
        }
        return extra;
    }

    private boolean isRenameProtected(ItemStack item) {
        return plugin.getItemManager() != null && plugin.getItemManager().isRenameProtected(item);
    }

    /** Economy sink tags — Unrepairable + 24/7 Starter gear stay out of anvils. */
    private boolean isAnvilBlocked(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        return gg.theapex.core.utils.ItemSinkUtil.isUnrepairable(item)
                || gg.theapex.core.utils.ItemSinkUtil.isStarterItem(item);
    }
}
