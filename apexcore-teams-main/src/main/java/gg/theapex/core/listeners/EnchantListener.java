package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.managers.EnchantManager;
import gg.theapex.core.quests.QuestType;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class EnchantListener implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, Long> enchanterClickCooldown = new ConcurrentHashMap<>();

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
        if      (slot == 11) plugin.getEnchantManager().buyBookDirectly(p, 1, 1200);
        else if (slot == 13) plugin.getEnchantManager().buyBookDirectly(p, 2, 3500);
        else if (slot == 15) plugin.getEnchantManager().buyBookDirectly(p, 3, 10000);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CUSTOM ENCHANT ROLL ON VANILLA ENCHANT (Tinker replacement)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * When a player enchants at a vanilla table, roll a chance for a Custom Enchant
     * to be applied directly to the item. Combat CEs (weapon/bow) and Legendary
     * tier are the rarest rolls.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVanillaEnchant(org.bukkit.event.enchantment.EnchantItemEvent e) {
        final Player p = e.getEnchanter();
        ItemStack item = e.getItem();
        if (item == null || !isValidGear(item)) return;

        double chance = plugin.getConfig().getDouble("enchanting.ce-on-vanilla-chance", 0.20);
        if (java.util.concurrent.ThreadLocalRandom.current().nextDouble() >= chance) return;

        final ApexEnchant picked = pickWeightedEnchant(item);
        if (picked == null) return;

        int level = 1;
        if (picked.getMaxLevel() >= 2
                && java.util.concurrent.ThreadLocalRandom.current().nextInt(100) < 10) {
            level = 2;
        }

        if (!checkCap(picked, item) || hasEnchantLore(item, picked)) return;

        // Apply to a clone of the enchanted stack and write it back to slot 0 immediately
        // so a fast take cannot race a next-tick apply onto the wrong item.
        ItemStack blessed = gg.theapex.core.utils.CustomEnchantUtil.setLevel(item.clone(), picked, level);
        e.getInventory().setItem(0, blessed);

        p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "ENCHANT " + ChatColor.DARK_GRAY + "» "
                + ChatColor.GRAY + "Your item was blessed with "
                + picked.getRarity().getColor() + picked.getDisplayName() + " " + toRoman(level)
                + ChatColor.GRAY + "!");
        p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1.4f);
    }

    /** Rarity-weighted pick among CEs valid for this item; combat CEs are halved. */
    private ApexEnchant pickWeightedEnchant(ItemStack gear) {
        List<ApexEnchant> candidates = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        int totalWeight = 0;

        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.getWeight() <= 0) continue; // retired / disabled
            if (!canApply(ae, gear.getType())) continue;
            if (hasEnchantLore(gear, ae)) continue;
            if (getConflict(ae, gear) != null) continue;

            int w;
            switch (ae.getRarityTier()) {
                case 3:  w = 6;  break; // legendary — rarest
                case 2:  w = 24; break;
                default: w = 70; break;
            }
            // Combat CEs (weapon/bow) roll half as often as utility.
            if (ae.getType() == ApexEnchant.EnchantType.WEAPON
                    || ae.getType() == ApexEnchant.EnchantType.BOW) {
                w = Math.max(1, w / 2);
            }
            // Further bias using per-enchant weight (legendary combat CEs are very low).
            w = Math.max(1, (w * Math.max(1, ae.getWeight())) / 50);
            candidates.add(ae);
            weights.add(w);
            totalWeight += w;
        }
        if (candidates.isEmpty() || totalWeight <= 0) return null;

        int roll = java.util.concurrent.ThreadLocalRandom.current().nextInt(totalWeight);
        for (int i = 0; i < candidates.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) return candidates.get(i);
        }
        return candidates.get(candidates.size() - 1);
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

    private boolean isValidGear(ItemStack item) {
        if (item == null) return false;
        String t = item.getType().toString();
        return t.endsWith("SWORD")  || t.endsWith("AXE")
                || t.endsWith("HELMET") || t.endsWith("CHESTPLATE")
                || t.endsWith("LEGGINGS") || t.endsWith("BOOTS")
                || t.equals("BOW")      || t.equals("FISHING_ROD");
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
    private static final int MAX_CUSTOM_ENCHANTS = 5;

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

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        enchanterClickCooldown.remove(e.getPlayer().getUniqueId());
    }
}
