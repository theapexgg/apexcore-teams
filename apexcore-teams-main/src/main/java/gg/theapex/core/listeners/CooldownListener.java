package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.AbsorptionUtil;
import gg.theapex.core.utils.ConsumableUseUtil;
import gg.theapex.core.utils.GodAppleUtil;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.text.DecimalFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CooldownListener implements Listener {

    private static final long GOD_APPLE_MSG_COOLDOWN_MS = 1000L;
    private static final long PEARL_BLOCKED_MSG_COOLDOWN_MS = 1000L;

    private final ApexCore plugin;
    private final DecimalFormat df = new DecimalFormat("0.0");
    private final Map<UUID, Long> lastGodAppleMsgAt = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastPearlBlockedMsgAt = new ConcurrentHashMap<>();
    private final Set<UUID> pendingPearlTeleports = ConcurrentHashMap.newKeySet();

    public CooldownListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST) // enforce even if other plugins run
    public void onPearlInteract(PlayerInteractEvent e) {
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = e.getItem();
        if (item == null || item.getType() != Material.ENDER_PEARL) return;

        Player p = e.getPlayer();

        if (plugin.getCooldownManager().isPearlOnCooldown(p)) {
            e.setCancelled(true);

            // 1.8 client desync prevention
            plugin.getServer().getScheduler().runTask(plugin, p::updateInventory);

            double timeLeft = plugin.getCooldownManager().getPearlCooldown(p);
            p.sendMessage("§c§lCOOLDOWN §8» §7You cannot pearl for another §c" + df.format(timeLeft) + "s§7.");
        }
        // else: DO NOT apply cooldown here (wait until pearl actually launches)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPearlLaunch(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof EnderPearl)) return;
        if (!(e.getEntity().getShooter() instanceof Player)) return;

        Player p = (Player) e.getEntity().getShooter();

        // If on cooldown somehow, hard-cancel launch.
        if (plugin.getCooldownManager().isPearlOnCooldown(p)) {
            e.setCancelled(true);
            plugin.getServer().getScheduler().runTask(plugin, p::updateInventory);
            return;
        }

        plugin.getCooldownManager().applyPearlCooldown(p);
        pendingPearlTeleports.add(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPearlTeleportSuccess(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;
        pendingPearlTeleports.remove(e.getPlayer().getUniqueId());
    }

    /** Refunds pearl cooldown when a tracked throw could not teleport (see {@link PearlSafetyListener}). */
    public void handleBlockedPearlTeleport(Player player) {
        if (player == null) return;

        UUID id = player.getUniqueId();
        if (!pendingPearlTeleports.remove(id)) return;

        plugin.getCooldownManager().clearPearlCooldown(player);

        long now = System.currentTimeMillis();
        Long last = lastPearlBlockedMsgAt.get(id);
        if (last != null && now - last < PEARL_BLOCKED_MSG_COOLDOWN_MS) return;
        lastPearlBlockedMsgAt.put(id, now);

        player.sendMessage("§c§lPEARL §8» §7Your pearl could not land safely.");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGodAppleInteract(PlayerInteractEvent e) {
        Action action = e.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = resolveHeldItem(e);
        if (!StackableItemUtil.isEnchantedGoldenApple(item)) return;
        if (!wouldStartEating(e)) return;

        Player player = e.getPlayer();

        if (handleCagedInstantGodApple(player)) {
            e.setCancelled(true);
            return;
        }

        if (!plugin.getCooldownManager().isGodAppleOnCooldown(player)) return;

        e.setCancelled(true);
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
        sendGodAppleCooldownMessage(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGodAppleConsumeBlock(PlayerItemConsumeEvent e) {
        ItemStack item = resolveConsumedItem(e);
        if (!StackableItemUtil.isEnchantedGoldenApple(item)) return;

        Player player = e.getPlayer();

        if (isCageInstantGodAppleEnabled()
                && plugin.getPetManager() != null
                && plugin.getPetManager().isPlayerInCage(player.getUniqueId())) {
            e.setCancelled(true);
            if (!plugin.getCooldownManager().isGodAppleOnCooldown(player)) {
                if (GodAppleUtil.instantConsume(player)) {
                    plugin.getCooldownManager().applyGodAppleCooldown(player);
                }
            } else {
                sendGodAppleCooldownMessage(player);
            }
            plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
            return;
        }

        if (!plugin.getCooldownManager().isGodAppleOnCooldown(player)) return;

        e.setCancelled(true);
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
        sendGodAppleCooldownMessage(player);
    }

    /** Block god apple entity-interact starts while on CD; otherwise leave vanilla eat alone. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGodAppleEntityInteract(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof Player)) return;

        ItemStack item = e.getPlayer().getItemInHand();
        if (!StackableItemUtil.isEnchantedGoldenApple(item)) return;

        Player player = e.getPlayer();

        if (handleCagedInstantGodApple(player)) {
            e.setCancelled(true);
            return;
        }

        if (!plugin.getCooldownManager().isGodAppleOnCooldown(player)) return;

        e.setCancelled(true);
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
        sendGodAppleCooldownMessage(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGodAppleConsume(PlayerItemConsumeEvent e) {
        if (e.isCancelled()) return;

        ItemStack item = resolveConsumedItem(e);
        if (!StackableItemUtil.isEnchantedGoldenApple(item)) return;

        // Interact handler blocks starts while on CD; apply CD only when vanilla consume succeeds.
        plugin.getCooldownManager().applyGodAppleCooldown(e.getPlayer());
    }

    private ItemStack resolveHeldItem(PlayerInteractEvent e) {
        ItemStack item = e.getItem();
        if (item != null) return item;
        return e.getPlayer().getItemInHand();
    }

    private ItemStack resolveConsumedItem(PlayerItemConsumeEvent e) {
        ItemStack item = e.getItem();
        if (item != null) return item;
        return e.getPlayer().getItemInHand();
    }

    /** True when vanilla would start the eat animation (not open a block UI). */
    private boolean wouldStartEating(PlayerInteractEvent e) {
        Action action = e.getAction();
        if (action == Action.RIGHT_CLICK_AIR) return true;
        if (action != Action.RIGHT_CLICK_BLOCK) return false;

        Block block = e.getClickedBlock();
        if (block == null) return true;
        return !isInteractableBlock(block.getType());
    }

    /** Blocks that consume right-click instead of starting to eat food. */
    private static boolean isInteractableBlock(Material material) {
        switch (material) {
            case CHEST:
            case TRAPPED_CHEST:
            case ENDER_CHEST:
            case WOODEN_DOOR:
            case IRON_DOOR_BLOCK:
            case FENCE_GATE:
            case TRAP_DOOR:
            case WOOD_BUTTON:
            case STONE_BUTTON:
            case LEVER:
            case ANVIL:
            case WORKBENCH:
            case ENCHANTMENT_TABLE:
            case FURNACE:
            case BURNING_FURNACE:
            case BREWING_STAND:
            case HOPPER:
            case DROPPER:
            case DISPENSER:
            case BEACON:
            case NOTE_BLOCK:
            case BED_BLOCK:
                return true;
            default:
                return false;
        }
    }

    /**
     * Regular gapples use vanilla Absorption I. Stale NMS absorption HP (e.g. from Rhino pet cleanup
     * edge cases) can inflate hearts above the normal 2-heart cap — clamp after vanilla applies.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRegularGappleConsume(PlayerItemConsumeEvent e) {
        if (!StackableItemUtil.isRegularGoldenApple(e.getItem())) return;

        Player player = e.getPlayer();
        new BukkitRunnable() {
            private int runs = 0;

            @Override
            public void run() {
                runs++;
                if (!player.isOnline()) {
                    cancel();
                    return;
                }

                PotionEffect absorption = getActiveEffect(player, PotionEffectType.ABSORPTION);
                if (absorption == null) {
                    // Vanilla regular gapple absorption has ended.
                    cancel();
                    return;
                }

                if (absorption.getAmplifier() > 0) {
                    // Respect stronger sources (e.g. enchanted gapple).
                    cancel();
                    return;
                }

                if (AbsorptionUtil.getAbsorptionHearts(player) > AbsorptionUtil.REGULAR_GAPPLE_ABSORPTION_HP) {
                    AbsorptionUtil.setAbsorptionHearts(player, AbsorptionUtil.REGULAR_GAPPLE_ABSORPTION_HP);
                }

                // Keep clamping briefly in case another listener/task mutates absorption later in the tick stream.
                if (runs >= 40) {
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void sendGodAppleCooldownMessage(Player player) {
        long now = System.currentTimeMillis();
        UUID id = player.getUniqueId();
        Long last = lastGodAppleMsgAt.get(id);
        if (last != null && now - last < GOD_APPLE_MSG_COOLDOWN_MS) return;
        lastGodAppleMsgAt.put(id, now);

        double timeLeft = plugin.getCooldownManager().getGodAppleCooldown(player);
        int total = (int) Math.ceil(timeLeft);
        String formatted = total >= 60
                ? (total / 60) + "m " + (total % 60) + "s"
                : df.format(timeLeft) + "s";
        player.sendMessage("§c§lCOOLDOWN §8» §7You cannot eat another god apple for §c" + formatted + "§7.");
    }

    /** Called from {@link ConsumablePacketListener} when entity-interact is swallowed on CD. */
    public void blockGodAppleEntityInteract(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
        sendGodAppleCooldownMessage(player);
    }

    /**
     * {@code combat.cage-instant-god-apple}: instantly apply a held god apple while in a cage pet trap.
     *
     * @return true when caged and holding a god apple (including on cooldown)
     */
    public boolean handleCagedInstantGodApple(Player player) {
        if (player == null || !player.isOnline()) return false;
        if (!isCageInstantGodAppleEnabled()) return false;
        if (plugin.getPetManager() == null || !plugin.getPetManager().isPlayerInCage(player.getUniqueId())) {
            return false;
        }
        if (!StackableItemUtil.isEnchantedGoldenApple(player.getItemInHand())) return false;

        if (plugin.getCooldownManager().isGodAppleOnCooldown(player)) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                player.updateInventory();
                sendGodAppleCooldownMessage(player);
            });
            return true;
        }

        if (GodAppleUtil.instantConsume(player)) {
            plugin.getCooldownManager().applyGodAppleCooldown(player);
        }
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
        return true;
    }

    /** False in cage when instant god apples are enabled. */
    public boolean allowVanillaGodAppleEat(Player player) {
        if (player == null || !isCageInstantGodAppleEnabled()) return true;
        if (plugin.getPetManager() == null) return true;
        return !plugin.getPetManager().isPlayerInCage(player.getUniqueId());
    }

    private boolean isCageInstantGodAppleEnabled() {
        return plugin.getConfig().getBoolean("combat.cage-instant-god-apple", true);
    }

    private PotionEffect getActiveEffect(Player player, PotionEffectType type) {
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (effect.getType().equals(type)) return effect;
        }
        return null;
    }

    // Normal golden apple: no cooldown enforced — vanilla behaviour remains intentional for KitPvP.
}
