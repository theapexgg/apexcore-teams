package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.TimeUnit;

public class ParkourManager implements Listener, CommandExecutor {

    private final ApexCore plugin;
    private final long COOLDOWN = TimeUnit.HOURS.toMillis(24); // 24 Hours

    public ParkourManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    // --- 1. THE COMMAND (/parkour) ---
    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length > 0 && p.hasPermission("apex.admin")) {
            if (args[0].equalsIgnoreCase("setstart")) {
                setConfigLoc("parkour.start", p.getLocation());
                p.sendMessage(ChatColor.GREEN + "Parkour Start set!");
                return true;
            }
            if (args[0].equalsIgnoreCase("setend")) {
                Block target = p.getTargetBlock((java.util.Set<Material>) null, 5);

                if (target == null || target.getType() != Material.CHEST) {
                    p.sendMessage(ChatColor.RED + "Look at a Chest!");
                    return true;
                }
                String locStr = locToString(target.getLocation());
                plugin.getConfig().set("parkour.end-block", locStr);
                plugin.saveConfig();
                p.sendMessage(ChatColor.GREEN + "Parkour End Chest set!");
                return true;
            }
        }

        // Teleport to Start
        // ... existing admin checks ...

        if (plugin.getCombatManager() != null && plugin.getCombatManager().blockCombatTeleport(p)) {
            return true;
        }

        // Teleport with 3s Delay
        Location start = getConfigLoc("parkour.start");
        if (start == null) {
            p.sendMessage(ChatColor.RED + "Parkour location not set yet.");
            return true;
        }

        p.sendMessage(ChatColor.GRAY + "Teleporting to Parkour in " + ChatColor.GREEN + "3 seconds" + ChatColor.GRAY + "... Don't move!");

        final Location origin = p.getLocation();

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            // 1. Check if online
            if (!p.isOnline()) return;

            // 2. Check movement (X/Y/Z) - Allow looking around
            Location current = p.getLocation();
            if (current.getBlockX() != origin.getBlockX() ||
                    current.getBlockY() != origin.getBlockY() ||
                    current.getBlockZ() != origin.getBlockZ()) {

                p.sendMessage(ChatColor.RED + "Teleport cancelled! You moved.");
                return;
            }

            if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
                plugin.getCombatManager().sendCombatTeleportDenied(p);
                return;
            }

            // 3. Teleport
            p.teleport(start);
            p.sendMessage(ChatColor.GREEN + "You have warped to the Parkour!");
            p.playSound(p.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
        }, 60L); // 60 Ticks = 3 Seconds

        return true;

    }

    // --- 2. THE REWARD (Chest Click) ---
    @EventHandler
    public void onChestClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block.getType() != Material.CHEST) return;

        // Check if this is the configured End Chest
        String savedLoc = plugin.getConfig().getString("parkour.end-block");
        if (savedLoc == null) return;

        String clickedLoc = locToString(block.getLocation());
        if (!clickedLoc.equals(savedLoc)) return;

        event.setCancelled(true); // Don't open inventory
        Player p = event.getPlayer();

        // Check Cooldown
        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());
        long lastClaim = data.getLastParkourClaim();
        long now = System.currentTimeMillis();

        if (now - lastClaim < COOLDOWN) {
            long remaining = COOLDOWN - (now - lastClaim);
            long hours = TimeUnit.MILLISECONDS.toHours(remaining);
            p.sendMessage(ChatColor.RED + "You already finished today! Come back in " + hours + "h.");
        } else {
            // SUCCESS!
            data.setLastParkourClaim(now);

            // Reward: 1 Daily Key
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "crate key " + p.getName() + " parkour 1");
            BroadcastUtil.inlineChannel("&e&lPARKOUR",
                    "&f" + p.getName() + " &7has finished parkour (&a/parkour&7).");
            p.sendMessage(ChatColor.GREEN + "&a&lParkour Completed!");
            TitleUtils.sendTitle(p, "&a&lCOMPLETED!", "&7Reward: &eParkour Key", 10, 40, 10);
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
        }

        // Instant return to spawn (no /spawn warmup)
        if (plugin.getCombatManager() != null) {
            plugin.getCombatManager().allowNextTeleport(p);
        }
        plugin.getSpawnManager().teleportToSpawn(p);
        p.playSound(p.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1.2f);
        p.sendMessage(ChatColor.GRAY + "Returned to " + ChatColor.GREEN + "Spawn" + ChatColor.GRAY + ".");
    }

    // --- Utils ---
    private void setConfigLoc(String path, Location loc) {
        plugin.getConfig().set(path + ".world", loc.getWorld().getName());
        plugin.getConfig().set(path + ".x", loc.getX());
        plugin.getConfig().set(path + ".y", loc.getY());
        plugin.getConfig().set(path + ".z", loc.getZ());
        plugin.getConfig().set(path + ".yaw", loc.getYaw());
        plugin.getConfig().set(path + ".pitch", loc.getPitch());
        plugin.saveConfig();
    }

    private Location getConfigLoc(String path) {
        if (!plugin.getConfig().contains(path)) return null;
        return new Location(
                Bukkit.getWorld(plugin.getConfig().getString(path + ".world")),
                plugin.getConfig().getDouble(path + ".x"),
                plugin.getConfig().getDouble(path + ".y"),
                plugin.getConfig().getDouble(path + ".z"),
                (float) plugin.getConfig().getDouble(path + ".yaw"),
                (float) plugin.getConfig().getDouble(path + ".pitch")
        );
    }

    private String locToString(Location loc) {
        return loc.getWorld().getName() + "," + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }
}
