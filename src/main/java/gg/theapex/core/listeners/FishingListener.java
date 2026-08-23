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
import org.bukkit.scheduler.BukkitRunnable;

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
    /** v1_8_R3 EntityFishingHook.aw = ticks until a fish starts approaching. Not field e (treasure table). */
    private static final String[] HOOK_WAIT_FIELDS = {"aw", "ticksCaughtDelay"};

    private static Field cachedHookWaitField;
    private static boolean hookWaitFieldResolved;
    private static boolean hookWaitFieldWarned;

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

        PlayerFishEvent.State state = e.getState();

        if (isInBlockedFishingRegion(p)) {
            e.setCancelled(true);
            if (state == PlayerFishEvent.State.FISHING
                    || state == PlayerFishEvent.State.CAUGHT_FISH) {
                tellFishingBlocked(p);
            }
            return;
        }

        // Fishing is global outside the blacklist. Re-allow casts/catches WorldGuard cancelled.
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

        // Vanilla 1.8 Lure V subtracts 500 ticks from a 100–900 wait. If the result is
        // <= 0, Carbon can leave the bobber dead until recast. Override the real wait
        // field (aw) after the hook is in water so God Rods keep Lure V and still bite.
        if (state == PlayerFishEvent.State.FISHING && e.getHook() != null) {
            scheduleHookWaitOverride(e.getHook(), rollHookWaitTicks(p.getItemInHand()));
            return;
        }

        if (state != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(e.getCaught() instanceof Item)) return;

        // ── Region check ──────────────────────────────────────────────────────
        if (!isInFishingArena(p)) {
            e.setCancelled(true);
            return;
        }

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
        manager.handleCatch(p, loot);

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

    private int rollHookWaitTicks(ItemStack rod) {
        int minWait = Math.max(20, plugin.getConfig().getInt("fishing.time-range.min-ticks", 80));
        int maxWait = Math.max(minWait + 1, plugin.getConfig().getInt("fishing.time-range.max-ticks", 200));

        int quickBite = 0;
        if (rod != null && plugin.getCombatEnchantListener() != null) {
            quickBite = Math.min(MAX_SUPPORTED_QUICK_BITE_LEVEL,
                    plugin.getCombatEnchantListener().getEnchantLevel(rod, ApexEnchant.QUICK_BITE));
        }
        if (quickBite > 0) {
            double reduction = ApexEnchant.QUICK_BITE.getValue(quickBite);
            minWait = Math.max(20, (int) Math.round(minWait * (1.0 - reduction)));
            maxWait = Math.max(minWait + 1, (int) Math.round(maxWait * (1.0 - reduction)));
        } else if (rod != null) {
            int lureLevel = rod.getEnchantmentLevel(Enchantment.LURE);
            if (lureLevel > 0) {
                double lureReduction = Math.min(0.40D, lureLevel * 0.08D);
                minWait = Math.max(20, (int) Math.round(minWait * (1.0 - lureReduction)));
                maxWait = Math.max(minWait + 1, (int) Math.round(maxWait * (1.0 - lureReduction)));
            }
        }
        return ThreadLocalRandom.current().nextInt(minWait, maxWait);
    }

    /**
     * Vanilla only starts the wait countdown after the bobber is in water, and may
     * overwrite a cast-time value. Set once in water, then once more the next tick
     * so Carbon's water-entry Lure math cannot leave aw <= 0.
     */
    private void scheduleHookWaitOverride(final org.bukkit.entity.Fish hook, final int waitTicks) {
        setHookWaitTime(hook, waitTicks);
        new BukkitRunnable() {
            int ticksLived = 0;
            boolean seenWater = false;

            @Override
            public void run() {
                if (hook.isDead() || !hook.isValid() || ticksLived++ > 80) {
                    cancel();
                    return;
                }
                if (!isHookInWater(hook)) {
                    return;
                }
                setHookWaitTime(hook, waitTicks);
                if (seenWater) {
                    cancel();
                    return;
                }
                seenWater = true;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private boolean isHookInWater(org.bukkit.entity.Fish hook) {
        Material type = hook.getLocation().getBlock().getType();
        return type == Material.WATER || type == Material.STATIONARY_WATER;
    }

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
     * Writes EntityFishingHook.aw (ticks until a fish approaches). Field e is the
     * treasure loot list — setting it as an int always fails.
     */
    private void setHookWaitTime(org.bukkit.entity.Fish hook, int ticks) {
        try {
            Object nmsHook = hook.getClass().getMethod("getHandle").invoke(hook);
            Field waitField = resolveHookWaitField(nmsHook.getClass());
            if (waitField == null) return;
            waitField.setInt(nmsHook, Math.max(1, ticks));
        } catch (Exception ex) {
            plugin.getLogger().fine("[Fishing] setHookWaitTime failed: " + ex.getMessage());
        }
    }
    private Field resolveHookWaitField(Class<?> nmsClass) {
        if (hookWaitFieldResolved) return cachedHookWaitField;
        hookWaitFieldResolved = true;
        for (int i = 0; i < HOOK_WAIT_FIELDS.length; i++) {
            try {
                Field field = nmsClass.getDeclaredField(HOOK_WAIT_FIELDS[i]);
                if (field.getType() != int.class) continue;
                field.setAccessible(true);
                cachedHookWaitField = field;
                return field;
            } catch (NoSuchFieldException ignored) {
            }
        }
        if (!hookWaitFieldWarned) {
            hookWaitFieldWarned = true;
            plugin.getLogger().warning("[Fishing] Could not find hook wait field (aw). "
                    + "Lure IV+ rods may stall until recast.");
        }
        return null;
    }

    /**
     * Checks whether the player is inside the configured fishing region.
     *
     * Config key: fishing.region (default: "arena")
     *
     * Fail-open behavior:
     * - If WorldGuard is unavailable, fishing is allowed.
     * - If the configured region id does not exist in this world, fishing is allowed.
     *   (Prevents accidental hard-lock when region names are changed on prod.)
     */
    private boolean isInFishingArena(Player p) {
        try {
            if (WGBukkit.getRegionManager(p.getWorld()) == null) return true;

            String regionId = plugin.getConfig().getString("fishing.region", "arena");
            if (regionId == null) regionId = "arena";
            regionId = regionId.trim();
            if (regionId.isEmpty()) return true;

            // If admins renamed or deleted the configured region, do not brick fishing.
            if (WGBukkit.getRegionManager(p.getWorld()).getRegion(regionId) == null) {
                return true;
            }

            for (ProtectedRegion r : WGBukkit.getRegionManager(p.getWorld())
                    .getApplicableRegions(p.getLocation())) {
                if (r.getId().equalsIgnoreCase(regionId)) return true;
            }
            return false;
        } catch (NoClassDefFoundError | Exception ex) {
            return true;
        }
    }
}
