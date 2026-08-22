package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.managers.FishingManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class FishingListener implements Listener {

    private static final String PREFIX = ChatUtil.color("&b&lFISHING &8» &f");
    private static final int MAX_SUPPORTED_QUICK_BITE_LEVEL = ApexEnchant.QUICK_BITE.getMaxLevel();
    private static final int MAX_VANILLA_ROD_ENCHANT_LEVEL = 3; // Lure / Luck of the Sea

    private final ApexCore plugin;
    private final Map<UUID, Long> lastBlockedMessage = new HashMap<UUID, Long>();

    public FishingListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    /**
     * WorldGuard {@code use deny} (typical spawn) cancels rod right-clicks before
     * a hook ever spawns, so fishing looks "broken" even in water. Allow casts
     * through that without opening chests/anvils/doors while holding a rod.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onRodCast(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack hand = e.getPlayer().getItemInHand();
        if (hand == null || hand.getType() != Material.FISHING_ROD) return;

        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            Material type = e.getClickedBlock().getType();
            if (type != Material.WATER && type != Material.STATIONARY_WATER && type != Material.AIR) {
                return;
            }
        }
        if (isInBlockedFishingRegion(e.getPlayer())) {
            e.setCancelled(true);
            tellFishingBlocked(e.getPlayer());
            return;
        }
        e.setCancelled(false);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onFish(PlayerFishEvent e) {
        Player         p       = e.getPlayer();
        FishingManager manager = plugin.getFishingManager();

        // ── Anti-AFK checks ───────────────────────────────────────────────────
        if (manager.isBanned(p)) {
            e.setCancelled(true);
            long seconds = manager.getBanTimeLeft(p) / 1000L;
            p.sendMessage(PREFIX + ChatUtil.color(
                    "&cYou are fishing-banned for &f" + seconds + "s&c."));
            return;
        }

        if (manager.isCaptchaActive(p)) {
            e.setCancelled(true);
            p.sendMessage(PREFIX + ChatUtil.color(
                    "&cType the captcha code in chat before fishing!"));
            return;
        }

        if (isInBlockedFishingRegion(p)) {
            e.setCancelled(true);
            if (e.getState() == PlayerFishEvent.State.FISHING
                    || e.getState() == PlayerFishEvent.State.CAUGHT_FISH) {
                tellFishingBlocked(p);
            }
            return;
        }

        // Fishing is global outside the blacklist. Re-allow casts/catches WorldGuard cancelled.
        PlayerFishEvent.State state = e.getState();
        if (e.isCancelled()) {
            if (state == PlayerFishEvent.State.FISHING
                    || state == PlayerFishEvent.State.CAUGHT_FISH
                    || state == PlayerFishEvent.State.FAILED_ATTEMPT
                    || state == PlayerFishEvent.State.IN_GROUND) {
                e.setCancelled(false);
            } else {
                return;
            }
        }

        // ── Cast-time wait override (opt-in QuickBite only) ───────────────────
        if (state == PlayerFishEvent.State.FISHING && e.getHook() != null) {
            ItemStack rod      = sanitizeVanillaRodEnchants(p, p.getItemInHand());
            int baseMinTicks = Math.max(20, plugin.getConfig().getInt("fishing.time-range.min-ticks", 165));
            int baseMaxTicks = Math.max(baseMinTicks + 1, plugin.getConfig().getInt("fishing.time-range.max-ticks", 325));
            int quickBiteRaw   = 0;
            if (plugin.getCombatEnchantListener() != null) {
                quickBiteRaw = plugin.getCombatEnchantListener().getEnchantLevel(rod, ApexEnchant.QUICK_BITE);
            }
            if (quickBiteRaw > 0
                    && plugin.getConfig().getBoolean("fishing.quickbite.nms-wait-override-enabled", false)) {
                // Opt-in only. The 1.8 hook field this writes is not the wait timer on Carbon,
                // so a wrong write stalls bites. Vanilla Lure already shortens wait in NMS.
                if (quickBiteRaw > MAX_SUPPORTED_QUICK_BITE_LEVEL) {
                    plugin.getLogger().warning("[QuickBite] Ignoring unsupported level "
                            + quickBiteRaw + " on rod for " + p.getName() + " (max supported: "
                            + MAX_SUPPORTED_QUICK_BITE_LEVEL + ").");
                    return;
                }

                int quickBite = Math.max(1, quickBiteRaw);
                double reduction = ApexEnchant.QUICK_BITE.getValue(quickBite);
                int minWait      = Math.max(100, (int) Math.round(baseMinTicks * (1.0 - reduction)));
                int maxWait      = Math.max(minWait + 20, (int) Math.round(baseMaxTicks * (1.0 - reduction)));
                setHookWaitTime(e.getHook(), ThreadLocalRandom.current().nextInt(minWait, maxWait));
            }
            return; // FISHING state — nothing else to process
        }

        if (state != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(e.getCaught() instanceof Item)) return;

        // ── Inventory space check ─────────────────────────────────────────────
        if (p.getInventory().firstEmpty() == -1) {
            e.setCancelled(true);
            p.sendMessage(PREFIX + ChatUtil.color(
                    "&cYour inventory is full — make space before fishing!"));
            return;
        }

        Item caught    = (Item) e.getCaught();
        ItemStack rod  = p.getItemInHand();

        // ── Roll catch (regular fish table + rare special table) ─────────────
        int looter = 0;
        if (plugin.getCombatEnchantListener() != null) {
            looter = plugin.getCombatEnchantListener().getEnchantLevel(rod, ApexEnchant.LOOTER);
        }
        ItemStack loot = manager.rollFishingCatch(p, looter);
        if (loot != null) {
            caught.setItemStack(loot);
            p.getInventory().addItem(loot);
        }
        caught.remove();

        p.playSound(p.getLocation(), Sound.ITEM_PICKUP, 1f, 1.5f);
        manager.handleCatch(p);

        // ── MULTI_CATCH: extra fish (proc roll — not every catch) ─────────────
        int multiCatch = 0;
        if (plugin.getCombatEnchantListener() != null) {
            multiCatch = plugin.getCombatEnchantListener().getEnchantLevel(rod, ApexEnchant.MULTI_CATCH);
        }
        if (multiCatch > 0) {
            double chance = plugin.getCombatEnchantListener() != null
                    ? plugin.getCombatEnchantListener().getMultiCatchProcChance(multiCatch)
                    : ApexEnchant.MULTI_CATCH.getProcChance(multiCatch);
            if (ThreadLocalRandom.current().nextDouble() < chance) {
                int extras = (int) ApexEnchant.MULTI_CATCH.getValue(multiCatch);
                int given  = 0;
                for (int i = 0; i < extras; i++) {
                    ItemStack bonus = manager.getRegularFishLoot(looter);
                    if (p.getInventory().firstEmpty() != -1) {
                        p.getInventory().addItem(bonus);
                        given++;
                    } else {
                        p.getWorld().dropItemNaturally(p.getLocation(), bonus);
                        given++;
                    }
                }
                if (given > 0) {
                    manager.awardVanillaCatchXp(p, given);
                    if (plugin.getStatsManager() != null) {
                        plugin.getStatsManager().addStat(p.getUniqueId(), "fish_caught", given);
                    }
                    TitleUtils.sendActionBar(p, ChatUtil.color("&bMulti-Catch &8» &f+" + given + " fish"));
                }
            }
        }
    }

    /**
     * Carbon/Paper can behave inconsistently with overleveled vanilla rod enchants.
     * Clamp live rods to vanilla-safe caps so fishing remains stable.
     */
    private ItemStack sanitizeVanillaRodEnchants(Player player, ItemStack rod) {
        if (rod == null || rod.getType() != Material.FISHING_ROD) return rod;

        int lure = rod.getEnchantmentLevel(Enchantment.LURE);
        int luck = rod.getEnchantmentLevel(Enchantment.LUCK);
        if (lure <= MAX_VANILLA_ROD_ENCHANT_LEVEL && luck <= MAX_VANILLA_ROD_ENCHANT_LEVEL) {
            return rod;
        }

        ItemStack fixed = rod.clone();
        if (lure > MAX_VANILLA_ROD_ENCHANT_LEVEL) {
            fixed.removeEnchantment(Enchantment.LURE);
            fixed.addUnsafeEnchantment(Enchantment.LURE, MAX_VANILLA_ROD_ENCHANT_LEVEL);
        }
        if (luck > MAX_VANILLA_ROD_ENCHANT_LEVEL) {
            fixed.removeEnchantment(Enchantment.LUCK);
            fixed.addUnsafeEnchantment(Enchantment.LUCK, MAX_VANILLA_ROD_ENCHANT_LEVEL);
        }

        player.setItemInHand(fixed);
        player.updateInventory();
        player.sendMessage(PREFIX + ChatUtil.color(
                "&eYour rod had unsupported vanilla enchant levels. &fLure/Luck were capped to &aIII&e."));
        return fixed;
    }

    // ── Fish Merchant ─────────────────────────────────────────────────────────

    @EventHandler
    public void onMerchantClick(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof Villager)) return;
        Villager v = (Villager) e.getRightClicked();
        if (v.getCustomName() == null) return;
        if (ChatColor.stripColor(v.getCustomName()).contains("Fish Merchant")) {
            e.setCancelled(true);
            plugin.getFishMerchantGUI().open(e.getPlayer());
        }
    }

    @EventHandler
    public void onMerchantDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Villager)) return;
        Villager v = (Villager) e.getEntity();
        if (v.getCustomName() != null
                && ChatColor.stripColor(v.getCustomName()).contains("Fish Merchant")) {
            e.setCancelled(true);
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * True when the player's feet are in a WorldGuard region listed under
     * {@code fishing.blocked-regions}. Missing key defaults to spawn. Empty list
     * blocks nowhere. WorldGuard missing → not blocked.
     */
    private boolean isInBlockedFishingRegion(Player p) {
        try {
            if (p.getServer().getPluginManager().getPlugin("WorldGuard") == null) return false;
            if (WGBukkit.getRegionManager(p.getWorld()) == null) return false;

            List<String> blocked;
            if (!plugin.getConfig().contains("fishing.blocked-regions")) {
                blocked = Collections.singletonList("spawn");
            } else {
                blocked = plugin.getConfig().getStringList("fishing.blocked-regions");
            }
            if (blocked == null || blocked.isEmpty()) return false;

            for (ProtectedRegion r : WGBukkit.getRegionManager(p.getWorld())
                    .getApplicableRegions(p.getLocation())) {
                String id = r.getId();
                if (id == null) continue;
                for (String raw : blocked) {
                    if (raw == null) continue;
                    if (id.equalsIgnoreCase(raw.trim())) return true;
                }
            }
            return false;
        } catch (NoClassDefFoundError | Exception ex) {
            return false;
        }
    }

    private void tellFishingBlocked(Player p) {
        long now = System.currentTimeMillis();
        Long last = lastBlockedMessage.get(p.getUniqueId());
        if (last != null && now - last < 1500L) return;
        lastBlockedMessage.put(p.getUniqueId(), now);
        p.sendMessage(PREFIX + ChatUtil.color("&cYou can't fish here."));
    }

    /**
     * Opt-in QuickBite wait write. Field {@code e} on 1.8 EntityFishingHook is tile X,
     * not wait time — a miss is ignored; a hit can stall the hook. Left for forks
     * that actually map wait onto {@code e}.
     */
    private void setHookWaitTime(org.bukkit.entity.Fish hook, int ticks) {
        try {
            Object nmsHook = hook.getClass().getMethod("getHandle").invoke(hook);
            Field waitField = nmsHook.getClass().getDeclaredField("e");
            waitField.setAccessible(true);
            waitField.setInt(nmsHook, ticks);
        } catch (Exception ex) {
            plugin.getLogger().fine("[QuickBite] setHookWaitTime failed: " + ex.getMessage());
        }
    }
}
