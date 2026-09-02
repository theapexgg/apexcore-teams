package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.SpawnRegionUtil;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public class ParkourManager implements Listener, CommandExecutor {

    private static final int DEFAULT_DAILY_CLAIMS = 3;
    private static final int DEFAULT_WINDOW_HOURS = 24;
    private static final int ARENA_COUNT = 3;

    private final ApexCore plugin;
    private final ConcurrentHashMap<String, List<Long>> ipClaimTimes = new ConcurrentHashMap<String, List<Long>>();
    private final Set<String> ipHydrated = ConcurrentHashMap.newKeySet();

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
                int arena = parseArenaArg(args, 1);
                if (arena < 1) {
                    p.sendMessage(ChatColor.RED + "Usage: /parkour setstart [1-3]");
                    return true;
                }
                setConfigLoc(arenaStartPath(arena), p.getLocation());
                // Keep legacy keys in sync for arena 1 (live servers still reading old paths).
                if (arena == 1) {
                    setConfigLoc("parkour.start", p.getLocation());
                }
                p.sendMessage(ChatColor.GREEN + "Parkour course " + arena + " start set!");
                return true;
            }
            if (args[0].equalsIgnoreCase("setend")) {
                int arena = parseArenaArg(args, 1);
                if (arena < 1) {
                    p.sendMessage(ChatColor.RED + "Usage: /parkour setend [1-3]");
                    return true;
                }
                Block target = p.getTargetBlock((java.util.Set<Material>) null, 5);

                if (target == null || target.getType() != Material.CHEST) {
                    p.sendMessage(ChatColor.RED + "Look at a Chest!");
                    return true;
                }
                String locStr = locToString(target.getLocation());
                plugin.getConfig().set(arenaEndPath(arena), locStr);
                if (arena == 1) {
                    plugin.getConfig().set("parkour.end-block", locStr);
                }
                plugin.saveConfig();
                p.sendMessage(ChatColor.GREEN + "Parkour course " + arena + " end chest set!");
                return true;
            }
        }

        if (plugin.getCombatManager() != null && plugin.getCombatManager().blockCombatTeleport(p)) {
            return true;
        }

        if (isSpectatingOrSpectatorMode(p)) {
            p.sendMessage(ChatUtil.color("&cLeave spectate first. &7(/leave)"));
            return true;
        }

        int course = nextCourseFor(p);
        Location start = getArenaStart(course);
        if (start == null) {
            if (course == 1) {
                p.sendMessage(ChatColor.RED + "Parkour location not set yet.");
            } else {
                p.sendMessage(ChatUtil.color("&e&lPARKOUR &8» &7Course &f" + course
                        + "&7 is not set yet. Ask staff to &e/parkour setstart " + course + "&7."));
            }
            return true;
        }

        if (SpawnRegionUtil.isInSpawn(p)) {
            warpToParkour(p, start, course);
            return true;
        }

        p.sendMessage(ChatColor.GRAY + "Teleporting to Parkour in " + ChatColor.GREEN + "3 seconds" + ChatColor.GRAY + "... Don't move!");

        final Location origin = p.getLocation();
        final int warpCourse = course;

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;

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

            if (isSpectatingOrSpectatorMode(p)) {
                p.sendMessage(ChatUtil.color("&cTeleport cancelled. &7Leave spectate first. &8(/leave)"));
                return;
            }

            warpToParkour(p, start, warpCourse);
        }, 60L);

        return true;
    }

    private void warpToParkour(Player p, Location start, int course) {
        p.teleport(start);
        p.sendMessage(ChatColor.GREEN + "You have warped to the Parkour!");
        p.sendMessage(ChatUtil.color("&e&lPARKOUR &8» &7Course &f" + course + "/" + arenaCount()
                + "&7. " + remainingLine(p)));
        p.playSound(p.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
    }

    /** Duel / event / tournament spectate, or leftover SPECTATOR gamemode. */
    private boolean isSpectatingOrSpectatorMode(Player p) {
        if (p == null) return false;
        if (p.getGameMode() == GameMode.SPECTATOR) return true;
        DuelManager dm = plugin.getDuelManager();
        if (dm != null && dm.isSpectating(p)) return true;
        EventManager em = plugin.getEventManager();
        if (em != null && (em.isSpectating(p) || em.isPassiveSpectator(p))) return true;
        TournamentManager tm = plugin.getTournamentManager();
        return tm != null && (tm.isSpectator(p) || tm.isMatchSpectator(p));
    }

    // --- 2. THE REWARD (Chest Click) ---
    @EventHandler
    public void onChestClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.CHEST) return;

        int clickedArena = findArenaByEndBlock(block.getLocation());
        if (clickedArena < 1) return;

        event.setCancelled(true);
        Player p = event.getPlayer();

        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());
        if (data == null) return;

        long now = System.currentTimeMillis();
        long windowMs = claimWindowMs();
        int maxClaims = maxDailyClaims();
        String ip = ipLockEnabled() ? playerIp(p) : null;
        if (ip != null) loadIpClaims(ip);

        ClaimSnapshot snap = snapshot(data, ip, now, windowMs);
        if (snap.playerUsed >= maxClaims || snap.ipUsed >= maxClaims) {
            long remaining = waitMs(snap, now, windowMs, maxClaims);
            boolean ipBlocked = snap.ipUsed >= maxClaims && snap.playerUsed < maxClaims;
            if (ipBlocked) {
                p.sendMessage(ChatUtil.color("&e&lPARKOUR &8» &7This IP already used &f" + maxClaims
                        + " &7keys. Next one in &e" + formatWait(remaining) + "&7. You can still run it."));
            } else {
                p.sendMessage(ChatUtil.color("&e&lPARKOUR &8» &7That's your &f" + maxClaims
                        + " &7keys. Next one in &e" + formatWait(remaining) + "&7. You can still run it."));
            }
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        int nextCourse = nextCourseFromUsed(Math.max(snap.playerUsed, snap.ipUsed));
        if (clickedArena != nextCourse) {
            p.sendMessage(ChatUtil.color("&e&lPARKOUR &8» &7That's course &f" + clickedArena
                    + "&7. Your next key is course &f" + nextCourse + "&7. &e/parkour"));
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        data.addParkourClaim(now);
        if (ip != null) {
            addIpClaim(ip, now);
            persistIpClaims(ip);
        }
        plugin.getPlayerDataManager().saveData(p.getUniqueId());

        int used = Math.max(snap.playerUsed, snap.ipUsed) + 1;
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "crate key " + p.getName() + " parkour 1");
        giveParkourClaimItems(p);
        BroadcastUtil.inlineChannel("&e&lPARKOUR",
                "&f" + p.getName() + " &7has finished parkour (&a/parkour&7).");
        p.sendMessage(ChatUtil.color("&e&lPARKOUR &8» &aCompleted! &7Course &f" + clickedArena
                + "/" + arenaCount() + " &7— &eParkour Key &8+ &fCommon book &8+ &bXP &8(&f" + used + "/" + maxClaims + "&7)"));
        TitleUtils.sendTitle(p, "&a&lCOMPLETED!", "&7Course " + clickedArena + " &8| &7Key &f"
                + used + "/" + maxClaims, 10, 40, 10);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);

        if (plugin.getCombatManager() != null) {
            plugin.getCombatManager().allowNextTeleport(p);
        }
        plugin.getSpawnManager().teleportToSpawn(p);
        p.playSound(p.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1.2f);
        p.sendMessage(ChatColor.GRAY + "Returned to " + ChatColor.GREEN + "Spawn" + ChatColor.GRAY + ".");
    }

    /** Async-safe. Loads persisted IP claim times during pre-login. */
    public void loadIpClaims(String ip) {
        if (ip == null || ip.isEmpty()) return;
        if (ipHydrated.contains(ip)) return;
        if (plugin.getMongoManager() == null || !plugin.getMongoManager().isConnected()) return;
        MongoCollection<Document> ipCol = plugin.getMongoManager().getIpIndexCollection();
        if (ipCol == null) return;

        try {
            Document ipDoc = ipCol.find(Filters.eq("_id", ip)).first();
            List<Long> loaded = new ArrayList<Long>();
            if (ipDoc != null && ipDoc.get("parkourClaims") instanceof List) {
                for (Object o : (List<?>) ipDoc.get("parkourClaims")) {
                    if (o instanceof Number) loaded.add(((Number) o).longValue());
                }
            }
            List<Long> live = ipBucket(ip);
            synchronized (live) {
                if (live.isEmpty() && !loaded.isEmpty()) {
                    live.addAll(loaded);
                }
            }
            ipHydrated.add(ip);
        } catch (Exception e) {
            plugin.getLogger().warning("[Parkour] Failed to load IP claims: " + e.getMessage());
        }
    }

    private int maxDailyClaims() {
        return Math.max(1, plugin.getConfig().getInt("parkour.daily-claims", DEFAULT_DAILY_CLAIMS));
    }

    private void giveParkourClaimItems(Player p) {
        if (p == null) return;
        String bookTier = plugin.getConfig().getString("parkour.claim-mystery-book", "Common");
        if (bookTier != null && !bookTier.trim().isEmpty() && plugin.getItemManager() != null) {
            giveOrDrop(p, plugin.getItemManager().getMysteryBook(bookTier.trim()));
        }
        int xpBottles = Math.max(0, plugin.getConfig().getInt("parkour.claim-xp-bottles", 16));
        if (xpBottles > 0) {
            giveOrDrop(p, StackableItemUtil.createVanillaStack(Material.EXP_BOTTLE, xpBottles));
        }
    }

    private static void giveOrDrop(Player p, ItemStack item) {
        if (p == null || item == null) return;
        Map<Integer, ItemStack> overflow = p.getInventory().addItem(item);
        for (ItemStack left : overflow.values()) {
            if (left != null && left.getType() != Material.AIR) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
        }
    }

    private int arenaCount() {
        return ARENA_COUNT;
    }

    private long claimWindowMs() {
        int hours = Math.max(1, plugin.getConfig().getInt("parkour.claim-window-hours", DEFAULT_WINDOW_HOURS));
        return TimeUnit.HOURS.toMillis(hours);
    }

    private boolean ipLockEnabled() {
        return plugin.getConfig().getBoolean("parkour.ip-lock", true);
    }

    /**
     * Next course for warp: claim index + 1 while keys remain; after cap, practice on course 1.
     */
    private int nextCourseFor(Player p) {
        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());
        if (data == null) return 1;
        long now = System.currentTimeMillis();
        long windowMs = claimWindowMs();
        String ip = ipLockEnabled() ? playerIp(p) : null;
        if (ip != null) loadIpClaims(ip);
        ClaimSnapshot snap = snapshot(data, ip, now, windowMs);
        int used = Math.max(snap.playerUsed, snap.ipUsed);
        int maxClaims = maxDailyClaims();
        if (used >= maxClaims) return 1;
        return nextCourseFromUsed(used);
    }

    private int nextCourseFromUsed(int used) {
        int course = used + 1;
        if (course < 1) return 1;
        int max = Math.min(arenaCount(), maxDailyClaims());
        if (course > max) return max;
        return course;
    }

    private String remainingLine(Player p) {
        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());
        int maxClaims = maxDailyClaims();
        if (data == null) {
            return "&7Up to &f" + maxClaims + " &7keys / day.";
        }
        long now = System.currentTimeMillis();
        long windowMs = claimWindowMs();
        String ip = ipLockEnabled() ? playerIp(p) : null;
        if (ip != null) loadIpClaims(ip);
        ClaimSnapshot snap = snapshot(data, ip, now, windowMs);
        int used = Math.max(snap.playerUsed, snap.ipUsed);
        int left = Math.max(0, maxClaims - used);
        if (left <= 0) {
            long remaining = waitMs(snap, now, windowMs, maxClaims);
            return "&7No keys left. Next in &e" + formatWait(remaining) + "&7 — still free to run.";
        }
        return "&f" + left + "/" + maxClaims + " &7keys left today.";
    }

    private ClaimSnapshot snapshot(PlayerData data, String ip, long now, long windowMs) {
        data.pruneParkourClaims(now, windowMs);
        int playerUsed = data.getParkourClaimTimes().size();
        int ipUsed = ip != null ? pruneAndCountIp(ip, now, windowMs) : 0;
        return new ClaimSnapshot(playerUsed, ipUsed, data.getOldestParkourClaim(),
                ip != null ? oldestIpClaim(ip) : 0L);
    }

    private static long waitMs(ClaimSnapshot snap, long now, long windowMs, int maxClaims) {
        long nextAt = 0L;
        if (snap.playerUsed >= maxClaims && snap.oldestPlayer > 0L) {
            nextAt = Math.max(nextAt, snap.oldestPlayer + windowMs);
        }
        if (snap.ipUsed >= maxClaims && snap.oldestIp > 0L) {
            nextAt = Math.max(nextAt, snap.oldestIp + windowMs);
        }
        return Math.max(0L, nextAt - now);
    }

    private List<Long> ipBucket(String ip) {
        return ipClaimTimes.computeIfAbsent(ip, k -> Collections.synchronizedList(new ArrayList<Long>()));
    }

    private int pruneAndCountIp(String ip, long now, long windowMs) {
        List<Long> times = ipBucket(ip);
        synchronized (times) {
            Iterator<Long> it = times.iterator();
            while (it.hasNext()) {
                Long t = it.next();
                if (t == null || now - t >= windowMs) it.remove();
            }
            return times.size();
        }
    }

    private long oldestIpClaim(String ip) {
        List<Long> times = ipClaimTimes.get(ip);
        if (times == null) return 0L;
        synchronized (times) {
            long oldest = Long.MAX_VALUE;
            for (Long t : times) {
                if (t != null && t > 0L && t < oldest) oldest = t;
            }
            return oldest == Long.MAX_VALUE ? 0L : oldest;
        }
    }

    private void addIpClaim(String ip, long now) {
        List<Long> times = ipBucket(ip);
        synchronized (times) {
            times.add(now);
        }
    }

    private void persistIpClaims(final String ip) {
        if (plugin.getMongoManager() == null || !plugin.getMongoManager().isConnected()) return;
        List<Long> live = ipClaimTimes.get(ip);
        if (live == null) return;
        final List<Long> snap;
        synchronized (live) {
            snap = new ArrayList<Long>(live);
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                MongoCollection<Document> ipCol = plugin.getMongoManager().getIpIndexCollection();
                if (ipCol == null) return;
                ipCol.updateOne(
                        Filters.eq("_id", ip),
                        Updates.set("parkourClaims", snap),
                        new UpdateOptions().upsert(true)
                );
            } catch (Exception e) {
                plugin.getLogger().warning("[Parkour] Failed to save IP claims: " + e.getMessage());
            }
        });
    }

    private static String playerIp(Player p) {
        if (p.getAddress() == null || p.getAddress().getAddress() == null) return null;
        String ip = p.getAddress().getAddress().getHostAddress();
        if (ip == null || ip.trim().isEmpty()) return null;
        return ip.trim();
    }

    private static String formatWait(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long hours = totalSec / 3600L;
        long minutes = (totalSec % 3600L) / 60L;
        if (hours > 0) return hours + "h " + minutes + "m";
        if (minutes > 0) return minutes + "m";
        return Math.max(1L, totalSec) + "s";
    }

    // --- Arena config ---

    private static String arenaStartPath(int arena) {
        return "parkour.arenas." + arena + ".start";
    }

    private static String arenaEndPath(int arena) {
        return "parkour.arenas." + arena + ".end-block";
    }

    /**
     * Parse optional arena index after setstart/setend. Default 1.
     * Returns -1 if present but invalid.
     */
    private int parseArenaArg(String[] args, int index) {
        if (args.length <= index) return 1;
        try {
            int n = Integer.parseInt(args[index]);
            if (n < 1 || n > arenaCount()) return -1;
            return n;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private Location getArenaStart(int arena) {
        Location loc = getConfigLoc(arenaStartPath(arena));
        if (loc != null) return loc;
        // Legacy fallback: only arena 1 used parkour.start
        if (arena == 1) {
            return getConfigLoc("parkour.start");
        }
        return null;
    }

    private String getArenaEndBlock(int arena) {
        String end = plugin.getConfig().getString(arenaEndPath(arena));
        if (end != null && !end.isEmpty()) return end;
        if (arena == 1) {
            return plugin.getConfig().getString("parkour.end-block");
        }
        return null;
    }

    /** @return arena id 1..N, or -1 if not a parkour finish chest */
    private int findArenaByEndBlock(Location loc) {
        String clicked = locToString(loc);
        for (int i = 1; i <= arenaCount(); i++) {
            String end = getArenaEndBlock(i);
            if (end != null && end.equals(clicked)) return i;
        }
        return -1;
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
        if (!plugin.getConfig().contains(path + ".world")) return null;
        String worldName = plugin.getConfig().getString(path + ".world");
        if (worldName == null || Bukkit.getWorld(worldName) == null) return null;
        return new Location(
                Bukkit.getWorld(worldName),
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

    private static final class ClaimSnapshot {
        final int playerUsed;
        final int ipUsed;
        final long oldestPlayer;
        final long oldestIp;

        ClaimSnapshot(int playerUsed, int ipUsed, long oldestPlayer, long oldestIp) {
            this.playerUsed = playerUsed;
            this.ipUsed = ipUsed;
            this.oldestPlayer = oldestPlayer;
            this.oldestIp = oldestIp;
        }
    }
}
