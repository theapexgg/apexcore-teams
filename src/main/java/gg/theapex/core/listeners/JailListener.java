package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.JailManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.spigotmc.event.player.PlayerSpawnLocationEvent;

public class JailListener implements Listener {

    private final ApexCore plugin;
    private final JailManager manager;

    public JailListener(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getJailManager();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String msg = e.getMessage().toLowerCase();
        Player p   = e.getPlayer();

        if (msg.startsWith("/labor") || msg.startsWith("/jailinfo") || msg.startsWith("/credits")) {
            if (manager.isJailed(p)) {
                e.setCancelled(true);
                manager.sendJailStatus(p);
            }
            return;
        }

        if (!manager.isJailed(p)) return;
        if (manager.getGlobalFlag("use-commands")) return;

        String cmd = msg.substring(1).split(" ")[0];
        if (cmd.contains(":")) cmd = cmd.split(":")[1];

        boolean allowed = false;
        for (String w : manager.getWhitelistedCommands()) {
            if (cmd.equalsIgnoreCase(w)) { allowed = true; break; }
        }

        if (!allowed && !p.hasPermission("apex.admin")) {
            e.setCancelled(true);
            p.sendMessage(ChatUtil.color(
                    "&cBlocked. Allowed commands: " + String.join(", ", manager.getWhitelistedCommands())
            ));
        }
    }


    @EventHandler(priority = EventPriority.LOW)
    public void onChat(AsyncPlayerChatEvent e) {
        if (!manager.isJailed(e.getPlayer())) return;
        if (!manager.getGlobalFlag("chatting")) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("§cChatting is disabled while jailed.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent e) {
        Player player = e.getPlayer();
        if (!manager.isJailed(player)) return;

        // CRITICAL: Always cancel to prevent real destruction/drops
        e.setCancelled(true);

        Block block = e.getBlock();
        Material type = block.getType();

        boolean insideMine = manager.isInsideMine(block.getLocation());
        boolean validOre = (type == Material.STONE || type == Material.COBBLESTONE || type == Material.COAL_ORE || type == Material.IRON_ORE);

        if (insideMine && validOre) {
            manager.handleBlockBreak(player);
            block.getWorld().playEffect(block.getLocation(), org.bukkit.Effect.STEP_SOUND, type.getId());

            manager.addRegeneratingBlock(block.getLocation(), type);
            block.setType(Material.BEDROCK);

            // Safely regenerates the specific block, preserving the exact layout of your pasted schematic
            new BukkitRunnable() {
                @Override
                public void run() {
                    if (block.getType() == Material.BEDROCK) {
                        block.setType(type);
                    }
                    manager.removeRegeneratingBlock(block.getLocation());
                }
            }.runTaskLater(plugin, 60L); // 3-second block regeneration
        } else {
            if (manager.getGlobalFlag("break-blocks")) {
                e.setCancelled(false);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPlace(BlockPlaceEvent e) {
        Player player = e.getPlayer();
        if (!manager.isJailed(player)) return;

        if (manager.getGlobalFlag("place-blocks")) return;

        e.setCancelled(true);
        new BukkitRunnable() {
            @Override
            public void run() {
                player.sendBlockChange(e.getBlock().getLocation(), Material.AIR, (byte) 0);
                player.sendBlockChange(e.getBlockAgainst().getLocation(), e.getBlockAgainst().getType(), e.getBlockAgainst().getData());
                player.updateInventory();
            }
        }.runTaskLater(plugin, 1L);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (manager.isJailed(e.getPlayer()) && !manager.getGlobalFlag("drop-items")) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onPickup(PlayerPickupItemEvent e) {
        if (manager.isJailed(e.getPlayer()) && !manager.getGlobalFlag("pickup-items")) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawnLoc(PlayerSpawnLocationEvent e) {
        if (!plugin.getPlayerDataManager().hasPlayedBefore(e.getPlayer().getUniqueId())) return;
        Location override = manager.resolveJoinSpawnOverride(e.getPlayer().getUniqueId(), e.getSpawnLocation());
        if (override != null) e.setSpawnLocation(override);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        manager.handlePlayerJoin(e.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        if (manager.isJailed(e.getPlayer()) && manager.getJailLocation() != null) {
            e.setRespawnLocation(manager.getJailLocation());

            final Player player = e.getPlayer();
            new BukkitRunnable() {
                @Override
                public void run() {
                    if (!player.isOnline() || !manager.isJailed(player)) return;
                    plugin.getJailManager().finishJailOnRespawn(player);
                }
            }.runTaskLater(plugin, 1L);
        }
    }

    /** No PvP involving jailed players (cheap UUID check). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onJailPvP(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        if (manager.isJailed(victim)) {
            e.setCancelled(true);
            return;
        }
        if (e.getDamager() instanceof Player && manager.isJailed((Player) e.getDamager())) {
            e.setCancelled(true);
            return;
        }
        if (e.getDamager() instanceof Projectile) {
            ProjectileSource src = ((Projectile) e.getDamager()).getShooter();
            if (src instanceof Player && manager.isJailed((Player) src)) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onJailHunger(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (manager.isJailed((Player) e.getEntity())) {
            e.setCancelled(true);
        }
    }

    /** Prevent jail pickaxe durability loss while mining. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onJailPickDamage(PlayerItemDamageEvent e) {
        if (!manager.isJailed(e.getPlayer())) return;
        ItemStack it = e.getItem();
        if (it != null && it.getType() == Material.DIAMOND_PICKAXE) {
            e.setCancelled(true);
        }
    }

    /** Jail pickaxes must never drop into the world (e.g. environmental death in jail). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJailDeathDrops(org.bukkit.event.entity.PlayerDeathEvent e) {
        java.util.Iterator<ItemStack> it = e.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack drop = it.next();
            if (drop == null || drop.getType() != Material.DIAMOND_PICKAXE || !drop.hasItemMeta()) continue;
            org.bukkit.inventory.meta.ItemMeta meta = drop.getItemMeta();
            if (meta.hasDisplayName()
                    && org.bukkit.ChatColor.stripColor(meta.getDisplayName()).contains("Jail Pickaxe")) {
                it.remove();
            }
        }
    }
}
