package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Rank /tpa with 10s stand-still warmup. Combat cancels. No /tpahere.
 */
public class TpaCommand implements CommandExecutor, Listener {

    private static final int WARMUP_SECONDS = 10;
    private static final long REQUEST_EXPIRE_MS = 60_000L;

    private final ApexCore plugin;
    private final Map<UUID, UUID> outgoing = new HashMap<UUID, UUID>();
    private final Map<UUID, UUID> incoming = new HashMap<UUID, UUID>();
    private final Map<UUID, Long> requestTimes = new HashMap<UUID, Long>();
    private final Map<UUID, BukkitTask> warmupTasks = new HashMap<UUID, BukkitTask>();
    private final Map<UUID, Location> warmupStarts = new HashMap<UUID, Location>();

    public TpaCommand(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        Player player = (Player) sender;
        String cmd = command.getName().toLowerCase();

        if ("tpaccept".equals(cmd) || "tpdeny".equals(cmd)) {
            return handleAcceptDeny(player, cmd.equals("tpaccept"));
        }

        if (!player.hasPermission("apex.tpa")) {
            player.sendMessage(ChatUtil.color("&cYou need a rank with &e/tpa&c."));
            return true;
        }
        if (args.length < 1) {
            player.sendMessage(ChatUtil.color("&cUsage: /tpa <player>"));
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || !target.isOnline()) {
            player.sendMessage(ChatUtil.color("&cThat player is not online."));
            return true;
        }
        if (target.equals(player)) {
            player.sendMessage(ChatUtil.color("&cYou cannot teleport to yourself."));
            return true;
        }
        if (plugin.getCombatManager().isTagged(player)) {
            player.sendMessage(ChatUtil.color("&cYou cannot use &e/tpa &cwhile in combat."));
            return true;
        }

        cancelWarmup(player.getUniqueId());
        outgoing.put(player.getUniqueId(), target.getUniqueId());
        incoming.put(target.getUniqueId(), player.getUniqueId());
        requestTimes.put(player.getUniqueId(), System.currentTimeMillis());

        player.sendMessage(ChatUtil.color("&aTeleport request sent to &f" + target.getName() + "&a."));
        target.sendMessage(ChatUtil.color("&e" + player.getName() + " &7wants to teleport to you."));
        target.sendMessage(ChatUtil.color("&7Use &a/tpaccept &7or &c/tpdeny&7."));
        return true;
    }

    private boolean handleAcceptDeny(Player target, boolean accept) {
        UUID requesterId = incoming.get(target.getUniqueId());
        if (requesterId == null) {
            target.sendMessage(ChatUtil.color("&cNo pending teleport request."));
            return true;
        }
        Long sentAt = requestTimes.get(requesterId);
        if (sentAt == null || System.currentTimeMillis() - sentAt > REQUEST_EXPIRE_MS) {
            clearRequest(requesterId, target.getUniqueId());
            target.sendMessage(ChatUtil.color("&cThat request expired."));
            return true;
        }

        Player requester = Bukkit.getPlayer(requesterId);
        clearRequest(requesterId, target.getUniqueId());

        if (!accept) {
            target.sendMessage(ChatUtil.color("&cTeleport request denied."));
            if (requester != null) {
                requester.sendMessage(ChatUtil.color("&c" + target.getName() + " denied your /tpa."));
            }
            return true;
        }

        if (requester == null || !requester.isOnline()) {
            target.sendMessage(ChatUtil.color("&cThat player went offline."));
            return true;
        }
        if (plugin.getCombatManager().isTagged(requester)) {
            target.sendMessage(ChatUtil.color("&cThey entered combat — request cancelled."));
            requester.sendMessage(ChatUtil.color("&cYour /tpa was cancelled — you entered combat."));
            return true;
        }

        beginWarmup(requester, target);
        target.sendMessage(ChatUtil.color("&aAccepted &f" + requester.getName() + "&a — teleporting in &e"
                + WARMUP_SECONDS + "s&a."));
        return true;
    }

    private void beginWarmup(final Player traveler, final Player destination) {
        cancelWarmup(traveler.getUniqueId());
        final UUID uuid = traveler.getUniqueId();
        warmupStarts.put(uuid, traveler.getLocation().clone());

        traveler.sendMessage(ChatUtil.color("&7Teleporting to &f" + destination.getName()
                + " &7in &e" + WARMUP_SECONDS + "s&7. Stand still."));
        TitleUtils.sendActionBar(traveler, ChatUtil.color("&7TPA in &e" + WARMUP_SECONDS + "s&7..."));

        BukkitTask task = new BukkitRunnable() {
            int remaining = WARMUP_SECONDS;

            @Override
            public void run() {
                if (!traveler.isOnline()) {
                    cancelWarmup(uuid);
                    return;
                }
                if (plugin.getCombatManager().isTagged(traveler)) {
                    cancelWarmup(uuid);
                    traveler.sendMessage(ChatUtil.color("&cTeleport cancelled — combat."));
                    return;
                }
                Location start = warmupStarts.get(uuid);
                Location now = traveler.getLocation();
                if (start != null && (Math.abs(now.getX() - start.getX()) > 0.5
                        || Math.abs(now.getZ() - start.getZ()) > 0.5)) {
                    cancelWarmup(uuid);
                    traveler.sendMessage(ChatUtil.color("&cTeleport cancelled — you moved."));
                    return;
                }
                remaining--;
                if (remaining <= 0) {
                    cancelWarmup(uuid);
                    if (destination.isOnline()) {
                        traveler.teleport(destination.getLocation());
                        traveler.playSound(traveler.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
                    } else {
                        traveler.sendMessage(ChatUtil.color("&cTarget went offline."));
                    }
                } else {
                    TitleUtils.sendActionBar(traveler, ChatUtil.color("&7TPA in &e" + remaining + "s&7..."));
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        warmupTasks.put(uuid, task);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageDuringWarmup(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player p = (Player) e.getEntity();
        if (!warmupTasks.containsKey(p.getUniqueId())) return;
        cancelWarmup(p.getUniqueId());
        p.sendMessage(ChatUtil.color("&cTeleport cancelled — you took damage."));
    }

    private void cancelWarmup(UUID uuid) {
        BukkitTask task = warmupTasks.remove(uuid);
        if (task != null) task.cancel();
        warmupStarts.remove(uuid);
    }

    private void clearRequest(UUID requesterId, UUID targetId) {
        outgoing.remove(requesterId);
        incoming.remove(targetId);
        requestTimes.remove(requesterId);
    }
}
