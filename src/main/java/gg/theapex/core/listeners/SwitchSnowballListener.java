package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.HungerGamesEvent;
import gg.theapex.core.managers.CombatManager;
import gg.theapex.core.managers.CooldownManager;
import gg.theapex.core.util.PetUseRegionUtil;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * HCF-style switch snowballs: hit a player within 10 blocks to swap positions.
 */
public class SwitchSnowballListener implements Listener {

    public static final String META_KEY = "apex_switch_snowball";
    private static final String META_DONE = "apex_switch_resolved";
    private static final String COOLDOWN_ID = "switch_snowball";
    private static final int THROW_COOLDOWN_SECONDS = 10;
    private static final double MAX_RANGE = 10.0D;
    private static final double MAX_RANGE_SQ = MAX_RANGE * MAX_RANGE;
    private static final long PENDING_MS = 400L;

    private final ApexCore plugin;
    private final Map<UUID, Long> pendingThrow = new HashMap<UUID, Long>();

    public SwitchSnowballListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static boolean isSwitchProjectile(org.bukkit.entity.Entity entity) {
        return entity != null && entity.hasMetadata(META_KEY);
    }

    /** @return true if this projectile was already handled */
    private boolean markResolved(Snowball snowball) {
        if (snowball.hasMetadata(META_DONE)) return true;
        snowball.setMetadata(META_DONE, new FixedMetadataValue(plugin, Boolean.TRUE));
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || !plugin.getItemManager().isSwitchSnowball(item)) return;

        Player player = event.getPlayer();
        String blockReason = throwBlockedReason(player);
        if (blockReason != null) {
            event.setCancelled(true);
            player.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color(blockReason));
            player.updateInventory();
            return;
        }

        CooldownManager cds = plugin.getCooldownManager();
        if (cds != null && cds.hasCooldown(player, COOLDOWN_ID)) {
            event.setCancelled(true);
            long left = Math.max(1L, cds.getCooldownRemaining(player, COOLDOWN_ID));
            player.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color("&7Wait &c" + left + "s&7."));
            player.updateInventory();
            return;
        }

        pendingThrow.put(player.getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Snowball)) return;
        if (!(event.getEntity().getShooter() instanceof Player)) return;

        Player shooter = (Player) event.getEntity().getShooter();
        Long pendingAt = pendingThrow.remove(shooter.getUniqueId());
        ItemStack hand = shooter.getItemInHand();
        boolean fromHand = plugin.getItemManager().isSwitchSnowball(hand);
        boolean pending = pendingAt != null && System.currentTimeMillis() - pendingAt <= PENDING_MS;
        if (!pending && !fromHand) return;

        String blockReason = throwBlockedReason(shooter);
        if (blockReason != null) {
            event.setCancelled(true);
            shooter.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color(blockReason));
            shooter.updateInventory();
            return;
        }

        CooldownManager cds = plugin.getCooldownManager();
        if (cds != null && cds.hasCooldown(shooter, COOLDOWN_ID)) {
            event.setCancelled(true);
            long left = Math.max(1L, cds.getCooldownRemaining(shooter, COOLDOWN_ID));
            shooter.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color("&7Wait &c" + left + "s&7."));
            shooter.updateInventory();
            return;
        }

        if (cds != null) {
            cds.applyCooldown(shooter, COOLDOWN_ID, THROW_COOLDOWN_SECONDS);
        }
        event.getEntity().setMetadata(META_KEY, new FixedMetadataValue(plugin, Boolean.TRUE));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onHitPlayer(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Snowball)) return;
        if (!(event.getEntity() instanceof Player)) return;
        Snowball snowball = (Snowball) event.getDamager();
        if (!isSwitchProjectile(snowball)) return;

        event.setCancelled(true);
        event.setDamage(0.0D);

        if (!(snowball.getShooter() instanceof Player)) return;
        Player shooter = (Player) snowball.getShooter();
        Player target = (Player) event.getEntity();
        if (markResolved(snowball)) return;

        trySwap(shooter, target);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Snowball)) return;
        Snowball snowball = (Snowball) event.getEntity();
        if (!isSwitchProjectile(snowball)) return;
        if (!(snowball.getShooter() instanceof Player)) return;
        Player shooter = (Player) snowball.getShooter();
        if (markResolved(snowball)) return;
        shooter.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color("&7Missed."));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingThrow.remove(event.getPlayer().getUniqueId());
    }

    private void trySwap(Player shooter, Player target) {
        if (shooter == null || target == null || shooter.equals(target)) return;
        if (!shooter.isOnline() || !target.isOnline()) return;
        if (shooter.isDead() || target.isDead()) return;

        String shooterBlock = throwBlockedReason(shooter);
        if (shooterBlock != null) {
            shooter.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color(shooterBlock));
            return;
        }
        if (PetUseRegionUtil.isActivationBlocked(plugin, target.getLocation())) {
            shooter.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color("&7They are in a safe zone."));
            return;
        }
        if (plugin.getEventManager() != null) {
            boolean shooterEvent = plugin.getEventManager().isPlayerInEvent(shooter);
            boolean targetEvent = plugin.getEventManager().isPlayerInEvent(target);
            if (shooterEvent || targetEvent) {
                if (!hungerGamesSwitchAllowed(shooter, target)) {
                    shooter.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color("&7Not during events."));
                    return;
                }
            }
        }
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isDuelBusy(target)) {
            shooter.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color("&7Not in duels."));
            return;
        }

        if (shooter.getWorld() != target.getWorld()
                || shooter.getLocation().distanceSquared(target.getLocation()) > MAX_RANGE_SQ) {
            shooter.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color("&7Out of range."));
            return;
        }

        Location shooterFrom = shooter.getLocation();
        Location targetFrom = target.getLocation();
        Location shooterDest = targetFrom.clone();
        shooterDest.setYaw(shooterFrom.getYaw());
        shooterDest.setPitch(shooterFrom.getPitch());
        Location targetDest = shooterFrom.clone();
        targetDest.setYaw(targetFrom.getYaw());
        targetDest.setPitch(targetFrom.getPitch());

        CombatManager combat = plugin.getCombatManager();
        if (combat != null) {
            combat.allowNextTeleport(shooter);
            combat.allowNextTeleport(target);
        }
        shooter.teleport(shooterDest);
        target.teleport(targetDest);

        if (combat != null) {
            combat.tag(target, shooter);
        }

        shooter.getWorld().playSound(shooterDest, Sound.ENDERMAN_TELEPORT, 1.0f, 1.2f);
        target.getWorld().playSound(targetDest, Sound.ENDERMAN_TELEPORT, 1.0f, 1.2f);

        shooter.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color("&7Switched with &f" + target.getName() + "&7."));
        target.sendMessage(ChatUtil.channel("SWITCH") + ChatUtil.color("&7Switched with &f" + shooter.getName() + "&7."));
    }

    private String throwBlockedReason(Player player) {
        // Series pads: switch is ON during a live round, off between rounds / after elimination.
        if (plugin.getSeriesManager() != null && plugin.getSeriesManager().isInSeries(player)
                && !plugin.getSeriesManager().isRoundLive(player)) {
            return "&7Round is not live.";
        }
        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(player)) {
            if (!hungerGamesSwitchAllowed(player, null)) {
                return "&7Not during events.";
            }
        }
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isDuelBusy(player)) {
            return "&7Not in duels.";
        }
        if (PetUseRegionUtil.isActivationBlocked(plugin, player.getLocation())) {
            return "&7You cannot switch here.";
        }
        return null;
    }

    /** Switch snowballs work in live Hunger Games between alive fighters. */
    private boolean hungerGamesSwitchAllowed(Player shooter, Player target) {
        if (plugin.getEventManager() == null || !plugin.getEventManager().isLiveHungerGames()) {
            return false;
        }
        if (!(plugin.getEventManager().getCurrentEvent() instanceof HungerGamesEvent)) return false;
        HungerGamesEvent hg = (HungerGamesEvent) plugin.getEventManager().getCurrentEvent();
        if (shooter != null && !hg.isAlive(shooter.getUniqueId())) return false;
        if (target != null && !hg.isAlive(target.getUniqueId())) return false;
        return true;
    }
}
