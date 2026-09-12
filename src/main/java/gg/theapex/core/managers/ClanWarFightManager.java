package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Team War fight layer — multi-arena pads, own items or preset kit, auto wipe.
 */
public class ClanWarFightManager implements Listener {

    private static final String PREFIX = "§6§l⚔ TEAM WAR §8» ";

    private final ApexCore plugin;
    private final ClanWarManager wars;

    private final Map<String, Arena> arenas = new LinkedHashMap<String, Arena>();
    private final Set<String> busyArenas = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private final Map<String, LiveMatch> liveByKey = new ConcurrentHashMap<String, LiveMatch>();
    private final Map<UUID, LiveMatch> liveByPlayer = new ConcurrentHashMap<UUID, LiveMatch>();

    private final Map<UUID, ItemStack[]> deathContents = new ConcurrentHashMap<UUID, ItemStack[]>();
    private final Map<UUID, ItemStack[]> deathArmor = new ConcurrentHashMap<UUID, ItemStack[]>();
    private final Map<UUID, ItemStack[]> stashContents = new ConcurrentHashMap<UUID, ItemStack[]>();
    private final Map<UUID, ItemStack[]> stashArmor = new ConcurrentHashMap<UUID, ItemStack[]>();
    private final Set<UUID> keepKitUntilRespawn = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private final Map<UUID, PendingRestore> pendingRestore = new ConcurrentHashMap<UUID, PendingRestore>();

    private BukkitTask tickTask;

    public ClanWarFightManager(ApexCore plugin, ClanWarManager wars) {
        this.plugin = plugin;
        this.wars = wars;
        loadArenas();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                tick();
            }
        }, 20L, 20L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        for (LiveMatch match : new ArrayList<LiveMatch>(liveByKey.values())) {
            endMatch(match, null, "Server reload", true);
        }
    }

    public void loadArenas() {
        arenas.clear();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("clanwar.arenas");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            String id = key.toLowerCase(Locale.ROOT);
            Location a = parseLoc(section.getString(key + ".pos1"));
            Location b = parseLoc(section.getString(key + ".pos2"));
            Location spec = parseLoc(section.getString(key + ".spec"));
            String region = section.getString(key + ".region", "");
            if (region == null) region = "";
            arenas.put(id, new Arena(id, a, b, spec, region));
        }
    }

    public List<String> getArenaNames() {
        return new ArrayList<String>(arenas.keySet());
    }

    public boolean isArenaReady(Arena arena) {
        return arena != null && arena.pos1 != null && arena.pos2 != null && arena.spec != null
                && arena.pos1.getWorld() != null && arena.pos2.getWorld() != null && arena.spec.getWorld() != null;
    }

    public Arena findFreeArena() {
        for (Arena arena : arenas.values()) {
            if (!isArenaReady(arena)) continue;
            if (busyArenas.contains(arena.id)) continue;
            return arena;
        }
        return null;
    }

    public void setSpawn(Player staff, String arenaName, String which) {
        if (arenaName == null || arenaName.trim().isEmpty()) {
            staff.sendMessage(PREFIX + ChatUtil.color("&cUsage: /cw setspawn <arena> a|b|spec"));
            return;
        }
        String id = arenaName.toLowerCase(Locale.ROOT);
        Arena arena = arenas.get(id);
        if (arena == null) {
            arena = new Arena(id, null, null, null, "");
            arenas.put(id, arena);
        }
        Location loc = staff.getLocation();
        if ("a".equals(which) || "1".equals(which) || "pos1".equals(which)) {
            arena.pos1 = loc.clone();
        } else if ("b".equals(which) || "2".equals(which) || "pos2".equals(which)) {
            arena.pos2 = loc.clone();
        } else if ("spec".equals(which) || "spectator".equals(which)) {
            arena.spec = loc.clone();
        } else {
            staff.sendMessage(PREFIX + ChatUtil.color("&cUse a, b, or spec."));
            return;
        }
        saveArena(arena);
        staff.sendMessage(PREFIX + ChatUtil.color("&aSet &f" + id + " &7spawn &f" + which + "&a."));
    }

    public void setArenaRegion(Player staff, String arenaName, String regionId) {
        if (arenaName == null || arenaName.trim().isEmpty()) {
            staff.sendMessage(PREFIX + ChatUtil.color("&cUsage: /cw setarena <arena> [region]"));
            return;
        }
        String id = arenaName.toLowerCase(Locale.ROOT);
        Arena arena = arenas.get(id);
        if (arena == null) {
            arena = new Arena(id, null, null, null, "");
            arenas.put(id, arena);
        }
        if (regionId == null || regionId.trim().isEmpty()) {
            String standing = regionAt(staff.getLocation());
            if (standing == null) {
                staff.sendMessage(PREFIX + ChatUtil.color("&cStand in a WorldGuard region or name it."));
                return;
            }
            arena.region = standing;
        } else {
            arena.region = regionId.trim();
        }
        saveArena(arena);
        staff.sendMessage(PREFIX + ChatUtil.color("&aArena &f" + id + " &7region &f" + arena.region + "&a."));
    }

    public void sendArenaInfo(CommandSender sender) {
        if (arenas.isEmpty()) {
            sender.sendMessage(PREFIX + ChatUtil.color("&cNo Team War arenas. Use /cw setspawn <name> a|b|spec."));
            return;
        }
        for (Arena arena : arenas.values()) {
            sender.sendMessage(PREFIX + ChatUtil.color("&e" + arena.id
                    + (isArenaReady(arena) ? " &aREADY" : " &cINCOMPLETE")
                    + (busyArenas.contains(arena.id) ? " &6BUSY" : "")));
            sender.sendMessage(ChatUtil.color("  &7A: " + fmtLoc(arena.pos1)));
            sender.sendMessage(ChatUtil.color("  &7B: " + fmtLoc(arena.pos2)));
            sender.sendMessage(ChatUtil.color("  &7Spec: " + fmtLoc(arena.spec)));
            sender.sendMessage(ChatUtil.color("  &7Region: &f"
                    + (arena.region == null || arena.region.isEmpty() ? "none" : arena.region)));
        }
    }

    private void saveArena(Arena arena) {
        String path = "clanwar.arenas." + arena.id;
        writeLoc(path + ".pos1", arena.pos1);
        writeLoc(path + ".pos2", arena.pos2);
        writeLoc(path + ".spec", arena.spec);
        plugin.getConfig().set(path + ".region", arena.region == null ? "" : arena.region);
        plugin.saveConfig();
        loadArenas();
    }

    public boolean isInFight(Player p) {
        return p != null && liveByPlayer.containsKey(p.getUniqueId());
    }

    public boolean isInFight(UUID uuid) {
        return uuid != null && liveByPlayer.containsKey(uuid);
    }

    public boolean shouldKeepWarKit(Player p) {
        return p != null && (isInFight(p) || keepKitUntilRespawn.contains(p.getUniqueId()));
    }

    public void startMatch(CommandSender staff, String tagA, String tagB) {
        if (wars.getState() == ClanWarManager.CWState.PAUSED) {
            staff.sendMessage(PREFIX + ChatUtil.color("&cTeam War is paused."));
            return;
        }
        if (wars.getState() != ClanWarManager.CWState.BRACKET_READY
                && wars.getState() != ClanWarManager.CWState.RUNNING) {
            staff.sendMessage(PREFIX + ChatUtil.color("&cNo active bracket."));
            return;
        }
        String a = tagA.toLowerCase(Locale.ROOT);
        String b = tagB.toLowerCase(Locale.ROOT);
        if (!wars.hasBracketMatch(a, b)) {
            staff.sendMessage(PREFIX + ChatUtil.color("&cThat match is not in the current bracket."));
            return;
        }
        if (findLive(a, b) != null) {
            staff.sendMessage(PREFIX + ChatUtil.color("&cThat match is already live."));
            return;
        }
        Arena arena = findFreeArena();
        if (arena == null || !busyArenas.add(arena.id)) {
            staff.sendMessage(PREFIX + ChatUtil.color("&cNo free Team War arena. Set pads with /cw setspawn."));
            return;
        }

        List<UUID> rosterA = wars.resolveFightRoster(a);
        List<UUID> rosterB = wars.resolveFightRoster(b);
        String blockA = wars.validateFightRoster(a, rosterA);
        if (blockA != null) {
            busyArenas.remove(arena.id);
            staff.sendMessage(PREFIX + ChatUtil.color(blockA));
            return;
        }
        String blockB = wars.validateFightRoster(b, rosterB);
        if (blockB != null) {
            busyArenas.remove(arena.id);
            staff.sendMessage(PREFIX + ChatUtil.color(blockB));
            return;
        }

        List<Player> aPlayers = resolveOnline(rosterA);
        List<Player> bPlayers = resolveOnline(rosterB);
        for (Player p : aPlayers) {
            String gate = canFight(p);
            if (gate != null) {
                busyArenas.remove(arena.id);
                staff.sendMessage(PREFIX + ChatUtil.color("&c" + p.getName() + " &7cannot fight. " + gate));
                return;
            }
        }
        for (Player p : bPlayers) {
            String gate = canFight(p);
            if (gate != null) {
                busyArenas.remove(arena.id);
                staff.sendMessage(PREFIX + ChatUtil.color("&c" + p.getName() + " &7cannot fight. " + gate));
                return;
            }
        }
        String kitId = wars.getActiveKitId();
        boolean ownItems = plugin.getDuelKitManager() != null
                && plugin.getDuelKitManager().isOwnItems(kitId);

        LiveMatch match = new LiveMatch(a, b, new LinkedHashSet<UUID>(rosterA),
                new LinkedHashSet<UUID>(rosterB), arena.id, kitId, ownItems,
                System.currentTimeMillis());
        match.fightStartsAt = System.currentTimeMillis() + 5000L;
        match.endsAt = match.fightStartsAt + getMatchSeconds() * 1000L;
        match.pos1 = arena.pos1.clone();
        match.pos2 = arena.pos2.clone();
        match.spec = arena.spec.clone();
        match.region = arena.region == null ? "" : arena.region;

        liveByKey.put(pairKey(a, b), match);
        for (UUID id : match.allFighters()) {
            liveByPlayer.put(id, match);
        }

        if (!ownItems && plugin.getDuelKitManager() != null) {
            for (Player p : aPlayers) stashAndApply(p, kitId);
            for (Player p : bPlayers) stashAndApply(p, kitId);
        }

        scatter(aPlayers, match.pos1);
        scatter(bPlayers, match.pos2);

        wars.markRunning();
        Bukkit.broadcastMessage(PREFIX + ChatUtil.color("&a" + a.toUpperCase()
                + " &7vs &a" + b.toUpperCase()
                + " &8(&f" + wars.getTeamSize() + "v" + wars.getTeamSize()
                + " &7on &f" + arena.id + "&8)"));
        for (Player p : aPlayers) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.45f, 1.3f);
            p.sendMessage(PREFIX + ChatUtil.color("&aFight starts in &f5s&a. Last team standing."));
        }
        for (Player p : bPlayers) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.45f, 1.3f);
            p.sendMessage(PREFIX + ChatUtil.color("&aFight starts in &f5s&a. Last team standing."));
        }
        runCountdown(match);
        staff.sendMessage(PREFIX + ChatUtil.color("&aMatch started on &f" + arena.id + "&a."));
    }

    private void runCountdown(final LiveMatch match) {
        for (int i = 5; i >= 1; i--) {
            final int sec = i;
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override
                public void run() {
                    if (match.ended) return;
                    for (UUID id : match.alive()) {
                        Player p = Bukkit.getPlayer(id);
                        if (p != null && p.isOnline()) {
                            p.sendMessage(PREFIX + ChatUtil.color("&e" + sec + "&7..."));
                            p.playSound(p.getLocation(), Sound.NOTE_PLING, 0.8f, 1.0f + (5 - sec) * 0.15f);
                        }
                    }
                }
            }, (5 - i) * 20L);
        }
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (match.ended) return;
                for (UUID id : match.alive()) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null && p.isOnline()) {
                        p.sendMessage(PREFIX + ChatUtil.color("&aFight!"));
                        p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 0.4f, 1.4f);
                    }
                }
            }
        }, 100L);
    }

    public void cancelLive(CommandSender staff, String tagA, String tagB) {
        LiveMatch match = null;
        if (tagA != null && tagB != null) {
            match = findLive(tagA, tagB);
        } else if (liveByKey.size() == 1) {
            match = liveByKey.values().iterator().next();
        }
        if (match == null) {
            staff.sendMessage(PREFIX + ChatUtil.color("&cNo live match to cancel. /cw cancel <a> <b>"));
            return;
        }
        endMatch(match, null, "Staff cancelled", true);
        staff.sendMessage(PREFIX + ChatUtil.color("&aMatch cancelled. No Team Points awarded."));
    }

    /** Stop a live fight without awarding — used when staff already recorded the bracket win. */
    public void dismissLive(String tagA, String tagB) {
        LiveMatch match = findLive(tagA, tagB);
        if (match != null) {
            endMatch(match, null, "Bracket result", true);
        }
    }

    public void cancelAll(String reason) {
        for (LiveMatch match : new ArrayList<LiveMatch>(liveByKey.values())) {
            endMatch(match, null, reason, true);
        }
    }

    private void endMatch(LiveMatch match, String winnerTag, String reason, boolean cancel) {
        if (match == null || match.ended) return;
        match.ended = true;

        liveByKey.remove(pairKey(match.clanA, match.clanB));
        busyArenas.remove(match.arenaId);

        Set<UUID> everyone = new HashSet<UUID>(match.rosterA);
        everyone.addAll(match.rosterB);
        everyone.addAll(match.spectators);
        keepKitUntilRespawn.addAll(everyone);

        for (UUID id : everyone) {
            liveByPlayer.remove(id);
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) {
                pendingRestore.put(id, new PendingRestore(
                        match.ownItems,
                        stashContents.remove(id),
                        stashArmor.remove(id),
                        deathContents.remove(id),
                        deathArmor.remove(id)));
                continue;
            }
            if (!match.ownItems) {
                restoreStash(p);
            } else {
                restoreInv(p);
            }
            p.setGameMode(GameMode.SURVIVAL);
            p.setAllowFlight(false);
            p.setFlying(false);
            if (plugin.getSpawnManager() != null) {
                plugin.getSpawnManager().teleportToSpawn(p);
            }
        }

        final Set<UUID> clearIds = everyone;
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                for (UUID id : clearIds) {
                    if (pendingRestore.containsKey(id)) continue;
                    deathContents.remove(id);
                    deathArmor.remove(id);
                    keepKitUntilRespawn.remove(id);
                    stashContents.remove(id);
                    stashArmor.remove(id);
                }
            }
        }, 60L);

        if (cancel || winnerTag == null) {
            if (reason != null && !"Bracket result".equals(reason)) {
                Bukkit.broadcastMessage(PREFIX + ChatUtil.color("&7Match called off &8· &f" + reason));
            }
            return;
        }

        String loser = winnerTag.equalsIgnoreCase(match.clanA) ? match.clanB : match.clanA;
        wars.reportMatchWin(winnerTag, loser, Bukkit.getConsoleSender());
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (LiveMatch match : new ArrayList<LiveMatch>(liveByKey.values())) {
            if (match.ended) continue;
            if (now >= match.endsAt) {
                finishByTimer(match);
                continue;
            }
            checkWipe(match);
            if (match.ended) continue;
            if (match.region != null && !match.region.isEmpty()) {
                for (UUID id : new ArrayList<UUID>(match.alive())) {
                    Player p = Bukkit.getPlayer(id);
                    if (p == null || !p.isOnline()) continue;
                    if (!inArena(match, p.getLocation())) {
                        Location pad = match.rosterA.contains(id) ? match.pos1 : match.pos2;
                        if (pad != null) p.teleport(pad);
                    }
                }
            }
        }
    }

    private void finishByTimer(LiveMatch match) {
        int aliveA = countAlive(match, match.rosterA);
        int aliveB = countAlive(match, match.rosterB);
        if (aliveA > aliveB) {
            endMatch(match, match.clanA, "Time", false);
        } else if (aliveB > aliveA) {
            endMatch(match, match.clanB, "Time", false);
        } else {
            double hpA = remainingHp(match, match.rosterA);
            double hpB = remainingHp(match, match.rosterB);
            if (hpA > hpB) {
                endMatch(match, match.clanA, "Time", false);
            } else if (hpB > hpA) {
                endMatch(match, match.clanB, "Time", false);
            } else {
                endMatch(match, null, "Draw", true);
            }
        }
    }

    private void checkWipe(LiveMatch match) {
        if (match == null || match.ended) return;
        int aliveA = countAlive(match, match.rosterA);
        int aliveB = countAlive(match, match.rosterB);
        if (aliveA <= 0 && aliveB <= 0) {
            endMatch(match, null, "Draw", true);
        } else if (aliveA <= 0) {
            endMatch(match, match.clanB, "Wipe", false);
        } else if (aliveB <= 0) {
            endMatch(match, match.clanA, "Wipe", false);
        }
    }

    private int countAlive(LiveMatch match, Set<UUID> roster) {
        int n = 0;
        long now = System.currentTimeMillis();
        for (UUID id : roster) {
            if (match.eliminated.contains(id)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                n++;
                continue;
            }
            Long until = match.disconnected.get(id);
            if (until != null && until.longValue() > now) n++;
        }
        return n;
    }

    private double remainingHp(LiveMatch match, Set<UUID> roster) {
        double hp = 0;
        for (UUID id : roster) {
            if (match.eliminated.contains(id)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) hp += p.getHealth();
        }
        return hp;
    }

    private void eliminate(LiveMatch match, Player p) {
        match.eliminated.add(p.getUniqueId());
        match.spectators.add(p.getUniqueId());
        keepKitUntilRespawn.add(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                restoreInv(p);
                if (match.ended || !liveByPlayer.containsKey(p.getUniqueId())) return;
                p.setGameMode(GameMode.SPECTATOR);
                if (match.spec != null) p.teleport(match.spec);
            }
        }, 1L);
        checkWipe(match);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        LiveMatch match = liveByPlayer.get(victim.getUniqueId());
        if (match == null || match.ended) return;
        if (System.currentTimeMillis() < match.fightStartsAt) {
            e.setCancelled(true);
            return;
        }
        Player attacker = resolveAttacker(e);
        if (attacker == null) return;
        LiveMatch attackerMatch = liveByPlayer.get(attacker.getUniqueId());
        if (attackerMatch != match) {
            e.setCancelled(true);
            return;
        }
        if (match.eliminated.contains(victim.getUniqueId()) || match.eliminated.contains(attacker.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        boolean sameA = match.rosterA.contains(attacker.getUniqueId()) && match.rosterA.contains(victim.getUniqueId());
        boolean sameB = match.rosterB.contains(attacker.getUniqueId()) && match.rosterB.contains(victim.getUniqueId());
        if (sameA || sameB) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAnyDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (e instanceof EntityDamageByEntityEvent) return;
        Player p = (Player) e.getEntity();
        LiveMatch match = liveByPlayer.get(p.getUniqueId());
        if (match == null || match.ended) return;
        if (System.currentTimeMillis() < match.fightStartsAt) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLethal(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player p = (Player) e.getEntity();
        LiveMatch match = liveByPlayer.get(p.getUniqueId());
        if (match == null || match.ended || match.eliminated.contains(p.getUniqueId())) return;
        if (p.getHealth() - e.getFinalDamage() > 0.0D) return;
        snapshotInv(p, null);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        LiveMatch match = liveByPlayer.get(p.getUniqueId());
        if (match == null || match.ended || match.eliminated.contains(p.getUniqueId())) return;
        e.setKeepInventory(true);
        snapshotInv(p, e);
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setDeathMessage(null);
        keepKitUntilRespawn.add(p.getUniqueId());
        eliminate(match, p);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        LiveMatch match = liveByPlayer.get(p.getUniqueId());
        boolean holdKit = keepKitUntilRespawn.contains(p.getUniqueId());
        if (match == null && !holdKit) return;
        if (match != null && match.spec != null) e.setRespawnLocation(match.spec);
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                restoreInv(p);
                LiveMatch live = liveByPlayer.get(p.getUniqueId());
                if (live != null && live.eliminated.contains(p.getUniqueId())) {
                    p.setGameMode(GameMode.SPECTATOR);
                    if (live.spec != null) p.teleport(live.spec);
                }
            }
        }, 1L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (applyPendingRestore(p)) return;
        LiveMatch match = liveByPlayer.get(p.getUniqueId());
        if (match == null || match.ended) return;
        match.disconnected.remove(p.getUniqueId());
        final UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                LiveMatch live = liveByPlayer.get(id);
                if (live == null || live.ended) return;
                Player back = Bukkit.getPlayer(id);
                if (back == null || !back.isOnline()) return;
                restoreInv(back);
                if (live.eliminated.contains(id)) {
                    back.setGameMode(GameMode.SPECTATOR);
                    if (live.spec != null) back.teleport(live.spec);
                    return;
                }
                Location pad = live.rosterA.contains(id) ? live.pos1 : live.pos2;
                if (pad != null) back.teleport(pad);
                back.setGameMode(GameMode.SURVIVAL);
            }
        }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        LiveMatch match = liveByPlayer.get(p.getUniqueId());
        if (match == null || match.ended || match.eliminated.contains(p.getUniqueId())) return;
        match.disconnected.put(p.getUniqueId(), System.currentTimeMillis() + getReconnectSeconds() * 1000L);
        final UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                LiveMatch live = liveByPlayer.get(id);
                if (live == null || live.ended) return;
                Long until = live.disconnected.get(id);
                if (until == null) return;
                Player back = Bukkit.getPlayer(id);
                if (back != null && back.isOnline()) return;
                live.eliminated.add(id);
                live.disconnected.remove(id);
                checkWipe(live);
            }
        }, getReconnectSeconds() * 20L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getTo() == null) return;
        if (e.getFrom().getBlockX() == e.getTo().getBlockX()
                && e.getFrom().getBlockY() == e.getTo().getBlockY()
                && e.getFrom().getBlockZ() == e.getTo().getBlockZ()) return;
        Player p = e.getPlayer();
        LiveMatch match = liveByPlayer.get(p.getUniqueId());
        if (match == null || match.ended || match.eliminated.contains(p.getUniqueId())) return;
        if (System.currentTimeMillis() < match.fightStartsAt) {
            e.setTo(e.getFrom());
            return;
        }
        if (match.region == null || match.region.isEmpty()) return;
        if (!inArena(match, e.getTo())) {
            e.setTo(match.rosterA.contains(p.getUniqueId()) ? match.pos1 : match.pos2);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        LiveMatch match = liveByPlayer.get(p.getUniqueId());
        if (match == null || match.ended) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.PLUGIN) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.UNKNOWN) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;
        if (match.eliminated.contains(p.getUniqueId())) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        LiveMatch match = liveByPlayer.get(p.getUniqueId());
        if (match == null || match.ended) return;
        String msg = e.getMessage().toLowerCase(Locale.ROOT);
        if (msg.startsWith("/spawn") || msg.startsWith("/home") || msg.startsWith("/warp")
                || msg.startsWith("/kit") || msg.startsWith("/tp ") || msg.startsWith("/tpa")
                || msg.startsWith("/event") || msg.startsWith("/duel") || msg.startsWith("/team wager")) {
            e.setCancelled(true);
            p.sendMessage(PREFIX + ChatUtil.color("&cFinish the fight."));
        }
    }

    private void stashAndApply(Player p, String kitId) {
        stashContents.put(p.getUniqueId(), cloneItems(p.getInventory().getContents()));
        stashArmor.put(p.getUniqueId(), cloneItems(p.getInventory().getArmorContents()));
        plugin.getDuelKitManager().applyTo(p, kitId);
        deathContents.put(p.getUniqueId(), cloneItems(p.getInventory().getContents()));
        deathArmor.put(p.getUniqueId(), cloneItems(p.getInventory().getArmorContents()));
    }

    private boolean applyPendingRestore(Player p) {
        PendingRestore pending = pendingRestore.remove(p.getUniqueId());
        if (pending == null) return false;
        if (pending.ownItems) {
            if (pending.deathContents != null) deathContents.put(p.getUniqueId(), pending.deathContents);
            if (pending.deathArmor != null) deathArmor.put(p.getUniqueId(), pending.deathArmor);
            restoreInv(p);
        } else {
            if (pending.stashContents != null) p.getInventory().setContents(cloneItems(pending.stashContents));
            if (pending.stashArmor != null) p.getInventory().setArmorContents(cloneItems(pending.stashArmor));
            p.updateInventory();
        }
        UUID id = p.getUniqueId();
        stashContents.remove(id);
        stashArmor.remove(id);
        deathContents.remove(id);
        deathArmor.remove(id);
        keepKitUntilRespawn.add(id);
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        p.setFlying(false);
        if (plugin.getEventManager() != null) {
            plugin.getEventManager().suppressRespawnKit(id, 40);
        }
        if (plugin.getSpawnManager() != null) {
            plugin.getSpawnManager().teleportToSpawn(p);
        }
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                keepKitUntilRespawn.remove(id);
            }
        }, 60L);
        return true;
    }

    private void restoreStash(Player p) {
        ItemStack[] contents = stashContents.remove(p.getUniqueId());
        ItemStack[] armor = stashArmor.remove(p.getUniqueId());
        if (contents != null) p.getInventory().setContents(cloneItems(contents));
        if (armor != null) p.getInventory().setArmorContents(cloneItems(armor));
        p.updateInventory();
    }

    private void snapshotInv(Player p, PlayerDeathEvent death) {
        ItemStack[] contents = cloneItems(p.getInventory().getContents());
        ItemStack[] armor = cloneItems(p.getInventory().getArmorContents());
        if (isEmpty(contents) && isEmpty(armor) && death != null && death.getDrops() != null) {
            contents = packDrops(death.getDrops());
        }
        if (isEmpty(contents) && isEmpty(armor)) {
            if (deathContents.containsKey(p.getUniqueId())) return;
            return;
        }
        deathContents.put(p.getUniqueId(), contents);
        deathArmor.put(p.getUniqueId(), armor);
    }

    private void restoreInv(Player p) {
        if (p == null) return;
        ItemStack[] contents = deathContents.get(p.getUniqueId());
        ItemStack[] armor = deathArmor.get(p.getUniqueId());
        if (contents == null && armor == null) return;
        if (!isEmpty(p.getInventory().getContents()) && !isEmpty(p.getInventory().getArmorContents())) {
            return;
        }
        if (contents != null) p.getInventory().setContents(cloneItems(contents));
        if (armor != null) p.getInventory().setArmorContents(cloneItems(armor));
        p.updateInventory();
    }

    private String canFight(Player p) {
        if (plugin.getWagerManager() != null && plugin.getWagerManager().isInWager(p)) {
            return "&cLeave Ranked first.";
        }
        if (plugin.getSeriesManager() != null && plugin.getSeriesManager().isInSeries(p)) {
            return "&cFinish the series first.";
        }
        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(p)) {
            return "&cLeave the event first.";
        }
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(p)) {
            return "&cFinish your duel first.";
        }
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isInTournament(p)) {
            return "&cLeave the tournament first.";
        }
        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
            return "&cCombat tagged.";
        }
        if (isInFight(p)) return "&cAlready in a Team War fight.";
        return null;
    }

    private LiveMatch findLive(String a, String b) {
        LiveMatch m = liveByKey.get(pairKey(a, b));
        return m != null && !m.ended ? m : null;
    }

    private String pairKey(String a, String b) {
        String x = a.toLowerCase(Locale.ROOT);
        String y = b.toLowerCase(Locale.ROOT);
        if (x.compareTo(y) < 0) return x + ":" + y;
        return y + ":" + x;
    }

    private List<Player> resolveOnline(List<UUID> ids) {
        List<Player> out = new ArrayList<Player>();
        for (UUID id : ids) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) out.add(p);
        }
        return out;
    }

    private void scatter(List<Player> players, Location base) {
        int i = 0;
        for (Player p : players) {
            Location pad = base.clone().add((i % 3) - 1, 0, (i / 3) - 1);
            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(pad);
            p.closeInventory();
            i++;
        }
    }

    private int getMatchSeconds() {
        return Math.max(60, plugin.getConfig().getInt("clanwar.match-seconds", 600));
    }

    private int getReconnectSeconds() {
        return Math.max(5, plugin.getConfig().getInt("clanwar.reconnect-seconds", 30));
    }

    private boolean inArena(LiveMatch match, Location loc) {
        if (match.region == null || match.region.isEmpty() || loc == null || loc.getWorld() == null) return true;
        if (Bukkit.getPluginManager().getPlugin("WorldGuard") == null) return true;
        try {
            RegionManager rm = WGBukkit.getRegionManager(loc.getWorld());
            if (rm == null) return true;
            ApplicableRegionSet set = rm.getApplicableRegions(loc);
            for (ProtectedRegion region : set) {
                if (region.getId().equalsIgnoreCase(match.region)) return true;
            }
        } catch (Throwable ignored) {
            return true;
        }
        return false;
    }

    private String regionAt(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        if (Bukkit.getPluginManager().getPlugin("WorldGuard") == null) return null;
        try {
            RegionManager rm = WGBukkit.getRegionManager(loc.getWorld());
            if (rm == null) return null;
            ApplicableRegionSet set = rm.getApplicableRegions(loc);
            for (ProtectedRegion region : set) {
                if (!"spawn".equalsIgnoreCase(region.getId()) && !"__global__".equalsIgnoreCase(region.getId())) {
                    return region.getId();
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Location parseLoc(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String[] parts = raw.split(":");
        if (parts.length < 4) return null;
        World world = Bukkit.getWorld(parts[0]);
        if (world == null) return null;
        try {
            float yaw = parts.length > 4 ? Float.parseFloat(parts[4]) : 0f;
            float pitch = parts.length > 5 ? Float.parseFloat(parts[5]) : 0f;
            return new Location(world,
                    Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]),
                    Double.parseDouble(parts[3]),
                    yaw, pitch);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void writeLoc(String path, Location loc) {
        if (loc == null || loc.getWorld() == null) {
            plugin.getConfig().set(path, null);
            return;
        }
        plugin.getConfig().set(path, loc.getWorld().getName() + ":"
                + loc.getX() + ":" + loc.getY() + ":" + loc.getZ() + ":"
                + loc.getYaw() + ":" + loc.getPitch());
    }

    private String fmtLoc(Location loc) {
        if (loc == null || loc.getWorld() == null) return "&cunset";
        return "&f" + loc.getWorld().getName() + " "
                + loc.getBlockX() + " " + loc.getBlockY() + " " + loc.getBlockZ();
    }

    private Player resolveAttacker(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player) return (Player) e.getDamager();
        if (e.getDamager() instanceof Projectile) {
            ProjectileSource src = ((Projectile) e.getDamager()).getShooter();
            if (src instanceof Player) return (Player) src;
        }
        return null;
    }

    private ItemStack[] cloneItems(ItemStack[] src) {
        if (src == null) return new ItemStack[0];
        ItemStack[] out = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) {
            out[i] = src[i] == null ? null : src[i].clone();
        }
        return out;
    }

    private boolean isEmpty(ItemStack[] items) {
        if (items == null) return true;
        for (int i = 0; i < items.length; i++) {
            ItemStack it = items[i];
            if (it != null && it.getType() != Material.AIR && it.getAmount() > 0) return false;
        }
        return true;
    }

    private ItemStack[] packDrops(java.util.Collection<ItemStack> drops) {
        ItemStack[] out = new ItemStack[36];
        int i = 0;
        for (ItemStack it : drops) {
            if (it == null || it.getType() == Material.AIR) continue;
            if (i >= out.length) break;
            out[i++] = it.clone();
        }
        return out;
    }

    private static final class PendingRestore {
        private final boolean ownItems;
        private final ItemStack[] stashContents;
        private final ItemStack[] stashArmor;
        private final ItemStack[] deathContents;
        private final ItemStack[] deathArmor;

        private PendingRestore(boolean ownItems, ItemStack[] stashContents, ItemStack[] stashArmor,
                               ItemStack[] deathContents, ItemStack[] deathArmor) {
            this.ownItems = ownItems;
            this.stashContents = stashContents;
            this.stashArmor = stashArmor;
            this.deathContents = deathContents;
            this.deathArmor = deathArmor;
        }
    }

    public static final class Arena {
        final String id;
        Location pos1;
        Location pos2;
        Location spec;
        String region;

        Arena(String id, Location pos1, Location pos2, Location spec, String region) {
            this.id = id;
            this.pos1 = pos1;
            this.pos2 = pos2;
            this.spec = spec;
            this.region = region;
        }
    }

    public static final class LiveMatch {
        final String clanA;
        final String clanB;
        final Set<UUID> rosterA;
        final Set<UUID> rosterB;
        final Set<UUID> eliminated = new HashSet<UUID>();
        final Set<UUID> spectators = new HashSet<UUID>();
        final Map<UUID, Long> disconnected = new HashMap<UUID, Long>();
        final String arenaId;
        final String kitId;
        final boolean ownItems;
        final long startedAt;
        long fightStartsAt;
        long endsAt;
        Location pos1;
        Location pos2;
        Location spec;
        String region = "";
        boolean ended;

        LiveMatch(String clanA, String clanB, Set<UUID> rosterA, Set<UUID> rosterB,
                  String arenaId, String kitId, boolean ownItems, long startedAt) {
            this.clanA = clanA;
            this.clanB = clanB;
            this.rosterA = rosterA;
            this.rosterB = rosterB;
            this.arenaId = arenaId;
            this.kitId = kitId;
            this.ownItems = ownItems;
            this.startedAt = startedAt;
            this.fightStartsAt = startedAt;
        }

        Set<UUID> allFighters() {
            Set<UUID> out = new HashSet<UUID>(rosterA);
            out.addAll(rosterB);
            return out;
        }

        Set<UUID> alive() {
            Set<UUID> out = new HashSet<UUID>(rosterA);
            out.addAll(rosterB);
            out.removeAll(eliminated);
            return out;
        }
    }
}
