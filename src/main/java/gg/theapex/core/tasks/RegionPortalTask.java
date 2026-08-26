package gg.theapex.core.tasks;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Drives WorldGuard-region-based portals.
 *
 * Two triggers are used for low-latency detection:
 *   1. {@link PlayerMoveEvent} — fires instantly on a block-change. Only this
 *      event-driven path is expected to fire for >99% of real teleports.
 *   2. A lightweight tick fallback (every {@code poll-interval-ticks}) catches
 *      edge cases where move events are suppressed (e.g. vehicles, velocity
 *      pushes, teleport-in).
 *
 * Portal definitions live in {@code config.yml} under the {@code portals:}
 * section and can be edited live via {@code /portal} admin commands.
 */
public class RegionPortalTask extends BukkitRunnable implements Listener {

    private final ApexCore plugin;

    // Loaded portal definitions — keyed by lowercase id
    private final Map<String, Portal> portals = new LinkedHashMap<String, Portal>();

    // Per-player cooldown window (prevents double-fires on the same edge)
    private final ConcurrentHashMap<UUID, Long> cooldowns = new ConcurrentHashMap<UUID, Long>();

    // Portal id the player was already standing in last check — only fire on change (region enter).
    private final ConcurrentHashMap<UUID, String> insidePortal = new ConcurrentHashMap<UUID, String>();

    // Tuning (overridable in config.yml)
    private long cooldownMs      = 2000L;
    private boolean debug        = false;
    private double exitVelocity  = 0.45;
    private int pollIntervalTicks = 5;

    public RegionPortalTask(ApexCore plugin) {
        this.plugin = plugin;
        reload();
    }

    public int getPollIntervalTicks() { return pollIntervalTicks; }

    // ── Config / model ────────────────────────────────────────────────────────

    public void reload() {
        portals.clear();
        FileConfiguration cfg = plugin.getConfig();

        this.cooldownMs       = Math.max(500L, cfg.getLong("portals.cooldown-ms", 2000L));
        this.debug            = cfg.getBoolean("portals.debug", false);
        this.exitVelocity     = Math.max(0.0,  cfg.getDouble("portals.exit-velocity", 0.45));
        this.pollIntervalTicks= Math.max(1,    cfg.getInt("portals.poll-interval-ticks", 20));

        ConfigurationSection defs = cfg.getConfigurationSection("portals.definitions");
        if (defs == null) {
            // Install sensible defaults on first boot so admins see the format.
            installDefaults();
            defs = plugin.getConfig().getConfigurationSection("portals.definitions");
            if (defs == null) return;
        }

        for (String id : defs.getKeys(false)) {
            ConfigurationSection p = defs.getConfigurationSection(id);
            if (p == null) continue;

            Portal portal = Portal.fromConfig(id.toLowerCase(Locale.ROOT), p);
            if (portal == null) {
                plugin.getLogger().warning("[Portals] Skipping malformed portal '" + id + "'");
                continue;
            }
            portals.put(portal.id, portal);
        }
        plugin.getLogger().info("[Portals] Loaded " + portals.size() + " portal(s).");
    }

    private void installDefaults() {
        FileConfiguration cfg = plugin.getConfig();
        cfg.set("portals.poll-interval-ticks", 20);
        cfg.set("portals.cooldown-ms", 2000);
        cfg.set("portals.debug", false);
        cfg.set("portals.exit-velocity", 0.45);

        // End entrance
        String base = "portals.definitions.end-entrance.";
        cfg.set(base + "display",  "&5&lEND ENTRANCE");
        cfg.set(base + "subtitle", "&7Teleporting to the Silverfish Arena...");
        cfg.set(base + "sound",    "ENDERMAN_TELEPORT");
        cfg.set(base + "effect",   "END");
        cfg.set(base + "enter-regions", new ArrayList<String>() {{
            add("portal_to_end"); add("end_portal"); add("silverfish_portal");
        }});
        cfg.set(base + "destination.world", "world_the_end");
        cfg.set(base + "destination.x", -1074.5);
        cfg.set(base + "destination.y",  45.0);
        cfg.set(base + "destination.z", -1064.5);
        cfg.set(base + "destination.yaw",   0.0);
        cfg.set(base + "destination.pitch", 0.0);

        // End exit -> spawn
        String base2 = "portals.definitions.end-exit.";
        cfg.set(base2 + "display",  "&a&lRETURN TO SPAWN");
        cfg.set(base2 + "subtitle", "&7Returning you to spawn...");
        cfg.set(base2 + "sound",    "CHICKEN_EGG_POP");
        cfg.set(base2 + "effect",   "SPAWN");
        cfg.set(base2 + "enter-regions", new ArrayList<String>() {{
            add("portal_to_spawn"); add("spawn_portal"); add("end_exit");
        }});
        cfg.set(base2 + "use-spawn", true);

        plugin.saveConfig();
    }

    /**
     * Persists portal definitions back to config.yml. Called by admin commands.
     */
    public synchronized void save() {
        FileConfiguration cfg = plugin.getConfig();
        cfg.set("portals.cooldown-ms", cooldownMs);
        cfg.set("portals.debug", debug);
        cfg.set("portals.exit-velocity", exitVelocity);
        cfg.set("portals.poll-interval-ticks", pollIntervalTicks);

        // Wipe + rewrite definitions
        cfg.set("portals.definitions", null);
        for (Portal portal : portals.values()) {
            String base = "portals.definitions." + portal.id + ".";
            cfg.set(base + "display",   portal.display);
            cfg.set(base + "subtitle",  portal.subtitle);
            cfg.set(base + "sound",     portal.sound.name());
            cfg.set(base + "effect",    portal.effect.name());
            cfg.set(base + "enter-regions", new ArrayList<String>(portal.enterRegions));
            if (portal.useSpawn) {
                cfg.set(base + "use-spawn", true);
            } else if (portal.destination != null) {
                Location d = portal.destination;
                cfg.set(base + "destination.world", d.getWorld() != null ? d.getWorld().getName() : null);
                cfg.set(base + "destination.x", d.getX());
                cfg.set(base + "destination.y", d.getY());
                cfg.set(base + "destination.z", d.getZ());
                cfg.set(base + "destination.yaw",   (double) d.getYaw());
                cfg.set(base + "destination.pitch", (double) d.getPitch());
            }
        }
        plugin.saveConfig();
    }

    public Map<String, Portal> getPortals() { return Collections.unmodifiableMap(portals); }

    public Portal getPortal(String id) {
        return id == null ? null : portals.get(id.toLowerCase(Locale.ROOT));
    }

    public Portal createPortal(String id) {
        String key = id.toLowerCase(Locale.ROOT);
        if (portals.containsKey(key)) return null;
        Portal portal = new Portal();
        portal.id = key;
        portal.display  = "&e&lPORTAL";
        portal.subtitle = "&7Teleporting...";
        portal.sound    = Sound.ENDERMAN_TELEPORT;
        portal.effect   = PortalEffect.NONE;
        portals.put(key, portal);
        return portal;
    }

    public boolean deletePortal(String id) {
        return portals.remove(id.toLowerCase(Locale.ROOT)) != null;
    }

    // ── Tick fallback ─────────────────────────────────────────────────────────

    @Override
    public void run() {
        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null || portals.isEmpty()) return;

        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            tryPortal(p, wg, now);
        }

        // Drop stale entries so the maps don't grow unbounded
        cooldowns.entrySet().removeIf(e -> now - e.getValue() > 30_000L);
        insidePortal.keySet().removeIf(uuid -> Bukkit.getPlayer(uuid) == null);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onQuit(PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        cooldowns.remove(uuid);
        insidePortal.remove(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJoin(PlayerJoinEvent e) {
        if (portals.isEmpty()) return;

        Player p = e.getPlayer();
        UUID uuid = p.getUniqueId();

        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null) return;

        Portal match = findBestPortalAt(p.getLocation(), wg);
        if (match != null && match.id != null) {
            insidePortal.put(uuid, match.id);
            debug(p, "join-seed inside=" + match.id);
        } else {
            insidePortal.remove(uuid);
            debug(p, "join-seed inside=<none>");
        }
        cooldowns.remove(uuid);
    }

    // ── Move-event instant trigger ────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (portals.isEmpty()) return;
        // Only react on block-change to avoid firing on every micro-movement.
        Location from = e.getFrom();
        Location to   = e.getTo();
        if (to == null) return;
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()) {
            return;
        }

        Player p = e.getPlayer();
        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null) return;

        tryPortal(p, wg, System.currentTimeMillis());
    }

    /** Pearls / plugin teleports skip PlayerMoveEvent block-changes — catch them here. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (portals.isEmpty()) return;
        Location to = e.getTo();
        if (to == null) return;

        Player p = e.getPlayer();
        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null) return;

        tryPortal(p, wg, System.currentTimeMillis());
    }

    private boolean isCoolingDown(UUID uuid, long now) {
        Long last = cooldowns.get(uuid);
        return last != null && (now - last) < cooldownMs;
    }

    // ── Portal resolution ─────────────────────────────────────────────────────

    private void tryPortal(Player p, WorldGuardPlugin wg, long now) {
        Location loc = p.getLocation();
        World world = loc.getWorld();
        if (world == null) return;

        RegionManager rm = wg.getRegionManager(world);
        if (rm == null) return;

        ApplicableRegionSet set;
        try {
            set = rm.getApplicableRegions(loc);
        } catch (Throwable t) {
            return;
        }

        Portal match = findBestPortal(set);
        String portalId = match != null ? match.id : null;
        UUID uuid = p.getUniqueId();

        // Only trigger when the player newly enters a portal region, not while standing inside.
        String wasInside = insidePortal.get(uuid);
        if (Objects.equals(portalId, wasInside)) {
            return;
        }
        if (portalId != null) {
            insidePortal.put(uuid, portalId);
        } else {
            insidePortal.remove(uuid);
        }
        debug(p, "edge from=" + (wasInside == null ? "<none>" : wasInside) + " to=" + (portalId == null ? "<none>" : portalId));

        // Still update region state while cooling down so post-teleport checks
        // don't "re-enter" a destination portal the moment cooldown expires.
        if (isCoolingDown(uuid, now)) {
            if (match != null) {
                debug(p, "suppressed by cooldown portal=" + match.id);
            }
            return;
        }

        if (match != null) {
            debug(p, "firing portal=" + match.id);
            fire(p, match);
        }
    }

    private Portal findBestPortalAt(Location loc, WorldGuardPlugin wg) {
        World world = loc.getWorld();
        if (world == null) return null;

        RegionManager rm = wg.getRegionManager(world);
        if (rm == null) return null;

        ApplicableRegionSet set;
        try {
            set = rm.getApplicableRegions(loc);
        } catch (Throwable t) {
            return null;
        }
        return findBestPortal(set);
    }

    private Portal findBestPortal(ApplicableRegionSet set) {
        Portal bestPortal = null;
        int bestScore = Integer.MIN_VALUE;
        List<ProtectedRegion> ordered = new ArrayList<ProtectedRegion>();
        for (ProtectedRegion region : set) {
            ordered.add(region);
        }
        // Higher-priority regions should win when scores tie.
        ordered.sort(Comparator.comparingInt(ProtectedRegion::getPriority).reversed());

        for (ProtectedRegion region : ordered) {
            String regionId = region.getId().toLowerCase(Locale.ROOT);
            int regionPriorityBonus = Math.max(0, region.getPriority()) * 10;
            for (Portal portal : portals.values()) {
                int baseScore = portalMatchScore(portal, regionId);
                // Never select a portal unless at least one enter-region pattern matched.
                if (baseScore == Integer.MIN_VALUE) {
                    continue;
                }
                int score = baseScore + regionPriorityBonus;
                if (score > bestScore) {
                    bestScore = score;
                    bestPortal = portal;
                }
            }
        }
        return bestPortal;
    }

    private int portalMatchScore(Portal portal, String regionId) {
        int best = Integer.MIN_VALUE;
        for (String pattern : portal.enterRegions) {
            best = Math.max(best, portalMatchScore(pattern, regionId));
        }
        return best;
    }

    private int portalMatchScore(String rawPattern, String regionId) {
        if (rawPattern == null) return Integer.MIN_VALUE;
        String pattern = rawPattern.toLowerCase(Locale.ROOT).trim();
        if (pattern.isEmpty()) return Integer.MIN_VALUE;

        if (regionId.equals(pattern)) {
            return 200_000 + pattern.length();
        }

        // Optional wildcard syntax for explicit flexible matching.
        if (pattern.contains("*")) {
            String regex = pattern.replace(".", "\\.").replace("*", ".*");
            if (regionId.matches(regex)) {
                return 100_000 + pattern.replace("*", "").length();
            }
        }

        // Backward-compat fallback for existing configs using broad fragments.
        if (regionId.contains(pattern)) {
            return 10_000 + pattern.length();
        }
        return Integer.MIN_VALUE;
    }

    // ── Teleport execution ────────────────────────────────────────────────────

    private void fire(Player p, Portal portal) {
        if (plugin.getCombatManager() != null) {
            // Portals are always allowed, even in combat.
            // PlayerTeleportEvent still enforces combat rules globally, so grant one-shot bypass here.
            plugin.getCombatManager().allowNextTeleport(p);
        }

        UUID uuid = p.getUniqueId();
        long now  = System.currentTimeMillis();

        // Claim the cooldown slot first so concurrent move+tick can't both fire.
        Long prev = cooldowns.putIfAbsent(uuid, now);
        if (prev != null && (now - prev) < cooldownMs) return;
        cooldowns.put(uuid, now);

        Location dest = resolveDestination(portal, p);
        if (dest == null || dest.getWorld() == null) {
            p.sendMessage("§cPortal destination is missing. Notify staff.");
            return;
        }

        // Retain facing if the stored destination has a null yaw.
        Location target = dest.clone();
        if (target.getYaw() == 0f && target.getPitch() == 0f) {
            target.setYaw(p.getLocation().getYaw());
            target.setPitch(0f);
        }
        if (target.getChunk() != null && !target.getChunk().isLoaded()) {
            target.getChunk().load();
        }
        if (target.getY() <= 1.0 && target.getWorld() != null) {
            int safeY = target.getWorld().getHighestBlockYAt(target) + 1;
            if (safeY > 1) target.setY(safeY);
        }

        p.setFallDistance(0f);
        p.teleport(target);

        if (exitVelocity > 0) {
            Vector push = target.getDirection().setY(0).normalize().multiply(exitVelocity);
            p.setVelocity(push);
        }

        TitleUtils.sendActionBar(p, color(portal.display) + " §8- " + color(portal.subtitle));
        p.playSound(target, portal.sound, 0.9f, 0.6f);

        switch (portal.effect) {
            case END:
                playEndBurst(target);
                break;
            case SPAWN:
                target.getWorld().playEffect(target.clone().add(0, 1, 0), Effect.ENDER_SIGNAL, 0);
                break;
            case NONE:
            default:
                break;
        }
    }

    private Location resolveDestination(Portal portal, Player p) {
        if (portal.useSpawn) {
            Location spawn = plugin.getSpawnManager() != null
                    ? plugin.getSpawnManager().getSpawnLocation()
                    : null;
            return spawn;
        }
        Location d = portal.destination;
        if (d == null) return null;
        if (d.getWorld() == null && portal.destinationWorldName != null) {
            // World might've loaded after config parsing
            d.setWorld(Bukkit.getWorld(portal.destinationWorldName));
        }
        return d;
    }

    private void playEndBurst(Location loc) {
        World w = loc.getWorld();
        if (w == null) return;
        for (double i = 0; i < Math.PI * 2; i += Math.PI / 8) {
            double x = Math.cos(i) * 1.5;
            double z = Math.sin(i) * 1.5;
            Location pl = loc.clone().add(x, 1.0, z);
            w.playEffect(pl, Effect.PORTAL, 0);
            if (Math.random() > 0.5) w.playEffect(pl, Effect.WITCH_MAGIC, 0);
        }
    }

    private static String color(String s) {
        return s == null ? "" : org.bukkit.ChatColor.translateAlternateColorCodes('&', s);
    }

    private void debug(Player p, String msg) {
        if (!debug) return;
        plugin.getLogger().info("[PortalsDebug] " + p.getName() + " " + msg);
    }

    // ── Model ─────────────────────────────────────────────────────────────────

    public enum PortalEffect { NONE, END, SPAWN }

    public static class Portal {
        public String id;
        public String display   = "&e&lPORTAL";
        public String subtitle  = "&7Teleporting...";
        public Sound sound      = Sound.ENDERMAN_TELEPORT;
        public PortalEffect effect = PortalEffect.NONE;
        public final Set<String> enterRegions = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
        public Location destination;              // null if useSpawn=true
        public String destinationWorldName;       // retained for late world loads
        public boolean useSpawn = false;

        static Portal fromConfig(String id, ConfigurationSection sec) {
            Portal p = new Portal();
            p.id       = id;
            p.display  = sec.getString("display", "&e&lPORTAL");
            p.subtitle = sec.getString("subtitle", "&7Teleporting...");
            try { p.sound = Sound.valueOf(sec.getString("sound", "ENDERMAN_TELEPORT")); }
            catch (Exception ex) { p.sound = Sound.ENDERMAN_TELEPORT; }
            try { p.effect = PortalEffect.valueOf(sec.getString("effect", "NONE").toUpperCase(Locale.ROOT)); }
            catch (Exception ex) { p.effect = PortalEffect.NONE; }

            List<String> regions = sec.getStringList("enter-regions");
            for (String r : regions) {
                if (r != null && !r.isEmpty()) p.enterRegions.add(r.toLowerCase(Locale.ROOT));
            }

            p.useSpawn = sec.getBoolean("use-spawn", false);

            if (!p.useSpawn) {
                ConfigurationSection d = sec.getConfigurationSection("destination");
                if (d == null) return null;
                String worldName = d.getString("world");
                p.destinationWorldName = worldName;
                World world = worldName != null ? Bukkit.getWorld(worldName) : null;
                p.destination = new Location(
                        world,
                        d.getDouble("x"),
                        d.getDouble("y"),
                        d.getDouble("z"),
                        (float) d.getDouble("yaw", 0.0),
                        (float) d.getDouble("pitch", 0.0)
                );
            }

            if (p.enterRegions.isEmpty()) return null;
            return p;
        }

        public void setDestination(Location loc) {
            this.useSpawn = false;
            this.destination = loc.clone();
            this.destinationWorldName = loc.getWorld() != null ? loc.getWorld().getName() : null;
        }

        public void setSpawnDestination() {
            this.useSpawn = true;
            this.destination = null;
            this.destinationWorldName = null;
        }
    }
}
