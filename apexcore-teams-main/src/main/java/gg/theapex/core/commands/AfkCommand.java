package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.AFKPoolManager;
import gg.theapex.core.managers.AFKPoolRewardTable;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AfkCommand implements CommandExecutor, TabCompleter {

    private static final int WARMUP_SECONDS = 5;

    private final ApexCore plugin;
    private final Map<UUID, BukkitTask> pendingTasks = new HashMap<>();
    private final Map<UUID, Location> startLocations = new HashMap<>();

    public AfkCommand(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(new Listener() {
            @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
            public void onDamageDuringAfkWarmup(EntityDamageEvent e) {
                if (!(e.getEntity() instanceof Player)) return;
                Player pl = (Player) e.getEntity();
                if (!pendingTasks.containsKey(pl.getUniqueId())) return;
                cancelWarmup(pl.getUniqueId());
                pl.sendMessage(ChatUtil.color("&b&lAFK POOL &8» &cTeleport cancelled &7— you took damage."));
                TitleUtils.sendActionBar(pl, ChatUtil.color("&b&lAFK POOL &8» &cWarmup cancelled &8| &7damage"));
            }
        }, plugin);
    }

    @Override
    public boolean onCommand(
            CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;
        if (args.length > 0
                && (args[0].equalsIgnoreCase("rewards")
                || args[0].equalsIgnoreCase("reward"))) {
            sendRewardsInfo(player);
            return true;
        }

        Location afkSpawn = null;
        AFKPoolManager poolManager = plugin.getAfkPoolManager();
        if (poolManager != null) {
            afkSpawn = poolManager.getAfkSpawnLocation();
        }
        if (afkSpawn == null) {
            afkSpawn = plugin.getWarpManager().getWarp("afkpool");
        }
        if (afkSpawn == null) {
            afkSpawn = plugin.getWarpManager().getWarp("afk");
        }

        if (afkSpawn == null) {
            player.sendMessage(ChatUtil.color(
                    "&b&lAFK POOL &8» &7AFK spawn is not configured. &f/afkpool setspawn"));
            return true;
        }

        final Location target = afkSpawn;
        UUID uuid = player.getUniqueId();

        if (pendingTasks.containsKey(uuid)) {
            cancelWarmup(uuid);
            player.sendMessage(ChatUtil.color("&b&lAFK POOL &8» &cWarmup cancelled."));
            return true;
        }

        if (plugin.getCombatManager().isTagged(player)) {
            player.sendMessage(ChatUtil.color("&b&lAFK POOL &8» &cYou cannot teleport while in combat."));
            return true;
        }

        if (player.hasPermission("apex.staff")) {
            doTeleport(player, target);
            return true;
        }

        final Location origin = player.getLocation().clone();
        startLocations.put(uuid, origin);

        player.sendMessage(ChatUtil.color("&b&lAFK POOL &8» &7Teleporting in &e" + WARMUP_SECONDS + "s&7. Don't move or take damage."));
        TitleUtils.sendActionBar(player, ChatUtil.color("&b&lAFK POOL &8» &7Teleporting in &e" + WARMUP_SECONDS + "s..."));

        BukkitTask task = new BukkitRunnable() {
            int remaining = WARMUP_SECONDS;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancelWarmup(uuid);
                    return;
                }

                Location current = player.getLocation();
                Location start = startLocations.get(uuid);
                if (start != null && (Math.abs(current.getX() - start.getX()) > 0.5
                        || Math.abs(current.getZ() - start.getZ()) > 0.5)) {
                    cancelWarmup(uuid);
                    player.sendMessage(ChatUtil.color("&b&lAFK POOL &8» &cTeleport cancelled &7— you moved."));
                    TitleUtils.sendActionBar(player, ChatUtil.color("&b&lAFK POOL &8» &cWarmup cancelled &8| &7moved"));
                    return;
                }

                if (plugin.getCombatManager().isTagged(player)) {
                    cancelWarmup(uuid);
                    player.sendMessage(ChatUtil.color("&b&lAFK POOL &8» &cTeleport cancelled &7— you entered combat."));
                    TitleUtils.sendActionBar(player, ChatUtil.color("&b&lAFK POOL &8» &cWarmup cancelled &8| &7combat"));
                    return;
                }

                remaining--;

                if (remaining <= 0) {
                    cancelWarmup(uuid);
                    doTeleport(player, target);
                } else {
                    TitleUtils.sendActionBar(player, ChatUtil.color("&b&lAFK POOL &8» &7Teleporting in &e" + remaining + "s..."));
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);

        pendingTasks.put(uuid, task);
        return true;
    }

    private void doTeleport(Player player, Location target) {
        player.teleport(target);
        player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1.2f);
        player.sendMessage(ChatUtil.color("&b&lAFK POOL &8» &7Teleported to the AFK Pool"));
        TitleUtils.sendActionBar(player, ChatUtil.color("&b&lAFK POOL"));
    }

    private void cancelWarmup(UUID uuid) {
        BukkitTask task = pendingTasks.remove(uuid);
        if (task != null) task.cancel();
        startLocations.remove(uuid);
    }

    private void sendRewardsInfo(Player player) {
        AFKPoolManager manager = plugin.getAfkPoolManager();
        AFKPoolRewardTable table =
                manager == null ? null : manager.getRewardTable();

        int seconds = Math.max(
                1, plugin.getConfig().getInt("afk-pool.reward-seconds", 60));
        int entries = table == null ? 0 : table.getEntries().size();
        double chance = table == null ? 0.0D : table.getChancePercent();

        player.sendMessage(ChatUtil.color("&b&lAFK POOL &8» &7Rewards info"));
        player.sendMessage(ChatUtil.color(
                " &8• &7Reward roll every: &f" + seconds + " seconds"));
        player.sendMessage(ChatUtil.color(
                " &8• &7Reward chance: &b" + String.format("%.2f", chance) + "%"));
        player.sendMessage(ChatUtil.color(
                " &8• &7Configured item rewards: &f" + entries));
        player.sendMessage(ChatUtil.color(
                " &8• &7Requirement: &fstand inside a claimed AFK Pool while in water"));
        player.sendMessage(ChatUtil.color(
                " &8• &7Leaving the water resets your current timer"));
        player.sendMessage(ChatUtil.color(" &8• &7Use &f/afk &7to warp to the pool."));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = Arrays.asList("rewards");
            String lower = args[0].toLowerCase();
            for (String opt : options) {
                if (opt.startsWith(lower)) return Collections.singletonList(opt);
            }
        }
        return Collections.emptyList();
    }
}