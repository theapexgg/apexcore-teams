package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import gg.theapex.core.ApexCore;
import gg.theapex.core.util.ContestDailyScheduler;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.util.WorldGuardLocationUtil;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.material.Ladder;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class KingOfTheLadderManager implements Listener {

    private static final BlockFace[] SUPPORT_TRY_ORDER = {
            BlockFace.EAST, BlockFace.WEST, BlockFace.SOUTH, BlockFace.NORTH
    };

    private final ApexCore plugin;
    private final Map<UUID, Integer> topSeconds = new HashMap<>();
    private final List<LocalTime> dailySchedule = new ArrayList<>();
    private final List<ArmorStand> holoStands = new ArrayList<>();

    private BukkitTask liveTask;
    private BukkitTask schedulerTask;
    private LocalDate scheduledForDay;
    /** Prevents double-firing when the scheduler ticks multiple times in the same clock minute. */
    private LocalTime lastAutoStartSlot;
    private int lastAutoStartDayOfYear = -1;
    private ZonedDateTime lastScheduleCheck;
    private int secondsLeft;
    /** Admin fallback when random region is unset or yields no candidates. */
    private Location persistedKotlSpawn;
    /** Active round only — random or persisted. Cleared after stop. */
    private Location ladderBase;
    private Location topBlock;
    /** Side of the pillar where ladder rungs are placed (y=1 and y=2). */
    private BlockFace ladderSide = BlockFace.EAST;
    private boolean active;
    private WorldGuardPlugin worldGuard;

    public KingOfTheLadderManager(ApexCore plugin) {
        this.plugin = plugin;
        this.persistedKotlSpawn = loadSpawnFromConfig();
        Plugin wg = plugin.getServer().getPluginManager().getPlugin("WorldGuard");
        if (wg instanceof WorldGuardPlugin) {
            this.worldGuard = (WorldGuardPlugin) wg;
        }
        this.scheduledForDay = null;
        rebuildDailySchedule();
        startScheduler();
    }

    public boolean isActive() {
        return active;
    }

    public int getSecondsLeft() {
        return secondsLeft;
    }

    public int getPeakSeconds(UUID uuid) {
        return topSeconds.getOrDefault(uuid, 0);
    }

    /** Block location of the active iron peak, or null when no round is running. */
    public Location getActivePeakLocation() {
        return active ? topBlock : null;
    }

    /**
     * Sidebar lines while a round is running (time + peak status).
     * When the player stands on the iron peak, shows their accumulated hold seconds.
     */
    public String[] getSidebarLines(Player player) {
        if (!active) return null;
        List<String> lines = new ArrayList<>();
        lines.add("&e&lKing of the Ladder");
        lines.add("&7Time &8» &f" + formatTime(secondsLeft));
        if (topBlock != null) {
            lines.add("&7Peak &8» &f" + topBlock.getBlockX()
                    + "&7, &f" + (topBlock.getBlockY() + 1)
                    + "&7, &f" + topBlock.getBlockZ());
        }
        if (isStandingOnPeak(player)) {
            int held = topSeconds.getOrDefault(player.getUniqueId(), 0);
            lines.add("&aOn peak &8» &f" + held + "s");
        } else {
            lines.add("&7Climb the iron peak!");
        }
        return lines.toArray(new String[0]);
    }

    public boolean isStandingOnPeak(Player player) {
        if (!active || topBlock == null || player == null) return false;
        if (!player.getWorld().equals(topBlock.getWorld())) return false;
        Location feet = player.getLocation();
        return feet.getBlockX() == topBlock.getBlockX()
                && (feet.getBlockY() == topBlock.getBlockY() + 1 || feet.getBlockY() == topBlock.getBlockY())
                && feet.getBlockZ() == topBlock.getBlockZ();
    }

    public List<LocalTime> getDailySchedule() {
        return new ArrayList<>(dailySchedule);
    }

    public void setSpawn(Location location) {
        this.persistedKotlSpawn = location.clone();
        plugin.getConfig().set("events.kotl.spawn.world", location.getWorld().getName());
        plugin.getConfig().set("events.kotl.spawn.x", location.getX());
        plugin.getConfig().set("events.kotl.spawn.y", location.getY());
        plugin.getConfig().set("events.kotl.spawn.z", location.getZ());
        plugin.saveConfig();
    }

    private Location loadSpawnFromConfig() {
        if (!plugin.getConfig().contains("events.kotl.spawn.world")) return null;
        String worldName = plugin.getConfig().getString("events.kotl.spawn.world");
        World world = Bukkit.getWorld(worldName);
        if (world == null) return null;
        double x = plugin.getConfig().getDouble("events.kotl.spawn.x");
        double y = plugin.getConfig().getDouble("events.kotl.spawn.y");
        double z = plugin.getConfig().getDouble("events.kotl.spawn.z");
        return new Location(world, x, y, z);
    }

    /**
     * Random floor in configured WG region, else persisted /setspawn.
     */
    private Location resolveLadderBaseForRound() {
        String region = plugin.getConfig().getString("events.kotl.random-region", "").trim();
        String worldOverride = plugin.getConfig().getString("events.kotl.random-world", "").trim();

        if (!region.isEmpty() && worldGuard != null) {
            World world = null;
            if (!worldOverride.isEmpty()) {
                world = Bukkit.getWorld(worldOverride);
            }
            if (world == null && persistedKotlSpawn != null) {
                world = persistedKotlSpawn.getWorld();
            }
            if (world == null && !Bukkit.getWorlds().isEmpty()) {
                world = Bukkit.getWorlds().get(0);
            }
            if (world != null) {
                List<Location> candidates = WorldGuardLocationUtil.collectAirAboveSolid(worldGuard, world, region);
                Collections.shuffle(candidates, ThreadLocalRandom.current());
                Location pick = WorldGuardLocationUtil.pickOne(candidates);
                if (pick != null) {
                    return pick;
                }
                plugin.getLogger().warning("[KOTL] Region '" + region + "' has no valid floor candidates — using setspawn fallback.");
            }
        }

        if (persistedKotlSpawn != null) {
            return persistedKotlSpawn.clone();
        }
        return null;
    }

    public void startNow() {
        if (active) return;
        Location base = resolveLadderBaseForRound();
        if (base == null) {
            plugin.getLogger().warning("[KOTL] Cannot start: set /kotl setspawn or configure events.kotl.random-region.");
            return;
        }
        this.ladderBase = base.clone();
        spawnLadder();
        active = true;
        secondsLeft = 5 * 60;
        topSeconds.clear();

        ApexTheme.announce(
                "&e&lKing of the Ladder",
                "&7Climb and stand on the &firon peak&7.",
                "&7Most seconds held wins &eevent key&7, &a" + getRewardMobCoins() + " MobCoins &7+ &6"
                        + getRewardClanPoints() + " Team Points&7!",
                "&7Duration &8» &f" + formatTime(secondsLeft));

        liveTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!active) return;
            secondsLeft--;
            tickPeakHolders();
            refreshHologram();
            if (secondsLeft <= 0) {
                stopAndReward();
            }
        }, 20L, 20L);
    }

    public void stopNow(String reason) {
        if (!active) return;
        active = false;
        if (liveTask != null) liveTask.cancel();
        liveTask = null;
        removeLadder();
        ladderBase = null;
        topSeconds.clear();
        ApexTheme.announce("&c&lKoTL stopped", "&7" + reason);
    }

    /**
     * Adds exactly +1 second for each player currently on the peak.
     * Called from the 1-second live task to avoid movement-spam inflation.
     */
    private void tickPeakHolders() {
        if (!active || topBlock == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!isStandingOnPeak(player)) continue;
            topSeconds.merge(player.getUniqueId(), 1, Integer::sum);
        }
    }

    private void stopAndReward() {
        active = false;
        if (liveTask != null) liveTask.cancel();
        liveTask = null;
        removeLadder();
        ladderBase = null;

        UUID winnerId = null;
        int best = 0;
        for (Map.Entry<UUID, Integer> entry : topSeconds.entrySet()) {
            if (entry.getValue() > best) {
                best = entry.getValue();
                winnerId = entry.getKey();
            }
        }

        if (winnerId != null) {
            Player winner = Bukkit.getPlayer(winnerId);
            String winnerName = winner != null ? winner.getName() : Bukkit.getOfflinePlayer(winnerId).getName();
            ApexTheme.announce(
                    "&e&lKing of the Ladder",
                    "&6" + winnerName + " &7held the peak for &f" + best + "s&7.",
                    "&7Rewards: &eevent key&7, &a" + getRewardMobCoins() + " MobCoins &7+ &6"
                            + getRewardClanPoints() + " Team Points&7!");
            if (winner != null) {
                rewardWinner(winner);
            }
        } else {
            ApexTheme.announce(
                    "&7KoTL ended",
                    "&7Nobody held the iron peak long enough.");
        }
        topSeconds.clear();
    }

    private void spawnLadder() {
        removeLadder();
        World world = ladderBase.getWorld();
        Location base = ladderBase.getBlock().getLocation();
        ladderSide = pickLadderSide(base);

        // 4-block pillar: bottom 3 stone, top iron peak
        for (int dy = 0; dy < 3; dy++) {
            base.clone().add(0, dy, 0).getBlock().setType(Material.STONE);
        }
        Location top = base.clone().add(0, 3, 0);
        top.getBlock().setType(Material.IRON_BLOCK);
        this.topBlock = top;

        // Middle two blocks (y=1, y=2) get ladder rungs on one side
        BlockFace mountFace = ladderSide.getOppositeFace();
        setLadderBlock(base.clone().add(ladderSide.getModX(), 1, ladderSide.getModZ()).getBlock(), mountFace);
        setLadderBlock(base.clone().add(ladderSide.getModX(), 2, ladderSide.getModZ()).getBlock(), mountFace);

        world.strikeLightningEffect(top);
        spawnHologram(top.clone().add(0.5, 0, 0.5));
        refreshHologram();
    }

    /** Pick a side with air for the two ladder blocks beside y=1 and y=2. */
    private BlockFace pickLadderSide(Location base) {
        Block origin = base.getBlock();
        for (BlockFace face : SUPPORT_TRY_ORDER) {
            boolean ok = true;
            for (int dy = 1; dy <= 2; dy++) {
                Block b = origin.getRelative(face.getModX(), dy, face.getModZ());
                Material t = b.getType();
                if (t != Material.AIR && t != Material.LONG_GRASS && t != Material.DOUBLE_PLANT) {
                    ok = false;
                    break;
                }
            }
            if (ok) return face;
        }
        return BlockFace.EAST;
    }

    private void setLadderBlock(Block block, BlockFace mountFace) {
        block.setType(Material.LADDER);
        Ladder data = new Ladder();
        // Bukkit 1.8: facing is the block face the ladder is mounted on (toward the pillar).
        data.setFacingDirection(mountFace);
        block.setData(data.getData(), true);
        block.getState().update(true, false);
    }

    private void spawnHologram(Location anchorOnTopBlock) {
        removeHologramStands();
        // Start higher so the title sits above head-height; 0.30 spacing gives comfortable readability.
        Location lineLoc = anchorOnTopBlock.clone().add(0, 2.0, 0);
        for (int i = 0; i < 3; i++) {
            ArmorStand stand = lineLoc.getWorld().spawn(lineLoc, ArmorStand.class);
            stand.setVisible(false);
            stand.setGravity(false);
            stand.setMarker(true);
            stand.setSmall(true);
            stand.setRemoveWhenFarAway(false);
            stand.setCustomName(ChatColor.GRAY + "...");
            stand.setCustomNameVisible(true);
            holoStands.add(stand);
            lineLoc.subtract(0, 0.30, 0);
        }
    }

    private void refreshHologram() {
        if (holoStands.size() < 3 || !active) return;
        String leaderLine = formatLeaderLine();
        String[] lines = new String[]{
                ChatUtil.color("&e&lKing of the Ladder"),
                ChatUtil.color("&7Time &8» &f" + formatTime(Math.max(0, secondsLeft))),
                ChatUtil.color(leaderLine)
        };
        for (int i = 0; i < 3; i++) {
            ArmorStand s = holoStands.get(i);
            if (s == null || !s.isValid()) continue;
            // No leading BLACK — it breaks 1.8 armor stand name rendering for colored text.
            s.setCustomName(lines[i]);
        }
    }

    private String formatLeaderLine() {
        UUID bestId = null;
        int best = 0;
        for (Map.Entry<UUID, Integer> e : topSeconds.entrySet()) {
            if (e.getValue() > best) {
                best = e.getValue();
                bestId = e.getKey();
            }
        }
        if (bestId == null || best <= 0) {
            return "&7Leader &8» &8None yet";
        }
        Player online = Bukkit.getPlayer(bestId);
        String name = online != null ? online.getName() : Bukkit.getOfflinePlayer(bestId).getName();
        if (name == null) name = "?";
        return "&7Leader &8» &e" + name + " &f" + best + "s";
    }

    private static String formatTime(int totalSeconds) {
        int s = Math.max(0, totalSeconds);
        return String.format("%d:%02d", s / 60, s % 60);
    }

    private int getRewardClanPoints() {
        if (plugin.getClanManager() == null) return 0;
        return (int) plugin.getClanManager().getConfiguredClanPoints("kotl-win");
    }

    private int getRewardMobCoins() {
        return plugin.getConfig().getInt("events.kotl.rewards.mobcoins", 400);
    }

    private void rewardWinner(Player winner) {
        if (plugin.getCrateManager() != null) {
            plugin.getCrateManager().giveKey(winner, "event", 1);
        }
        int mobcoins = getRewardMobCoins();
        if (mobcoins > 0 && plugin.getMobCoinManager() != null) {
            plugin.getMobCoinManager().addMobCoins(winner, mobcoins);
        }
        if (plugin.getClanManager() != null) {
            int clanPoints = getRewardClanPoints();
            if (clanPoints > 0) {
                plugin.getClanManager().awardClanPoints(winner, clanPoints, true, true, "kotl-win");
            }
        }
    }

    private void removeHologramStands() {
        for (ArmorStand stand : holoStands) {
            if (stand != null && stand.isValid()) stand.remove();
        }
        holoStands.clear();
    }

    private void removeLadder() {
        removeHologramStands();
        if (ladderBase == null) {
            topBlock = null;
            return;
        }
        Location base = ladderBase.getBlock().getLocation();
        BlockFace side = ladderSide != null ? ladderSide : BlockFace.EAST;
        // Ladder rungs first — clearing pillar blocks while rungs remain causes vanilla ladder drops.
        base.clone().add(side.getModX(), 1, side.getModZ()).getBlock().setType(Material.AIR);
        base.clone().add(side.getModX(), 2, side.getModZ()).getBlock().setType(Material.AIR);
        for (int dy = 0; dy < 4; dy++) {
            base.clone().add(0, dy, 0).getBlock().setType(Material.AIR);
        }
        topBlock = null;
    }

    private boolean isKotlBlock(Block block) {
        if (!active || ladderBase == null || block == null) return false;
        Location loc = block.getLocation();
        if (!loc.getWorld().equals(ladderBase.getWorld())) return false;

        int bx = ladderBase.getBlockX();
        int by = ladderBase.getBlockY();
        int bz = ladderBase.getBlockZ();
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();
        BlockFace side = ladderSide != null ? ladderSide : BlockFace.EAST;

        if (x == bx && z == bz && y >= by && y < by + 4) return true;
        return (y == by + 1 || y == by + 2)
                && x == bx + side.getModX()
                && z == bz + side.getModZ();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onKotlBlockBreak(BlockBreakEvent event) {
        if (isKotlBlock(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    private void startScheduler() {
        if (schedulerTask != null) {
            schedulerTask.cancel();
            schedulerTask = null;
        }
        lastScheduleCheck = null;
        schedulerTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                tickSchedule();
            }
        }, 20L, 20L);
    }

    private void tickSchedule() {
        ZoneId zone = scheduleZone();
        ZonedDateTime zoned = ZonedDateTime.now(zone);
        LocalDate today = zoned.toLocalDate();
        if (scheduledForDay == null || !scheduledForDay.equals(today)) {
            rebuildDailySchedule();
        }
        ZonedDateTime from = lastScheduleCheck;
        lastScheduleCheck = zoned;

        if (active) {
            consumeDueKotlSlots(from, zoned, zone);
            return;
        }

        for (LocalTime slot : dailySchedule) {
            ZonedDateTime occ = ContestDailyScheduler.dueOccurrence(
                    slot, zone, from, zoned, ContestDailyScheduler.CATCH_UP_MILLIS);
            boolean inMinute = ContestDailyScheduler.inSlotMinute(slot, zoned);
            if (occ == null && !inMinute) continue;

            ZonedDateTime keyTime = occ != null ? occ : zoned;
            int doy = keyTime.toLocalDate().getDayOfYear();
            if (lastAutoStartSlot != null && lastAutoStartSlot.equals(slot) && lastAutoStartDayOfYear == doy) {
                continue;
            }
            if (!OnlinePopulation.allow(plugin, "KOTL")) {
                return;
            }
            lastAutoStartSlot = slot;
            lastAutoStartDayOfYear = doy;
            startNow();
            return;
        }
    }

    private void consumeDueKotlSlots(ZonedDateTime from, ZonedDateTime zoned, ZoneId zone) {
        for (LocalTime slot : dailySchedule) {
            ZonedDateTime occ = ContestDailyScheduler.dueOccurrence(
                    slot, zone, from, zoned, ContestDailyScheduler.CATCH_UP_MILLIS);
            boolean inMinute = ContestDailyScheduler.inSlotMinute(slot, zoned);
            if (occ == null && !inMinute) continue;
            ZonedDateTime keyTime = occ != null ? occ : zoned;
            lastAutoStartSlot = slot;
            lastAutoStartDayOfYear = keyTime.toLocalDate().getDayOfYear();
            return;
        }
    }

    private void rebuildDailySchedule() {
        ZoneId zone = scheduleZone();
        scheduledForDay = ZonedDateTime.now(zone).toLocalDate();
        lastAutoStartSlot = null;
        lastAutoStartDayOfYear = -1;
        dailySchedule.clear();

        int dailyMin = Math.max(1, plugin.getConfig().getInt("events.kotl.schedule.daily-min", 8));
        int dailyMax = Math.max(dailyMin, plugin.getConfig().getInt("events.kotl.schedule.daily-max", 12));
        int hourStart = plugin.getConfig().getInt("events.kotl.schedule.hour-start", 0);
        int hourEnd = plugin.getConfig().getInt("events.kotl.schedule.hour-end", 24);
        hourStart = Math.max(0, Math.min(23, hourStart));
        hourEnd = Math.max(hourStart + 1, Math.min(24, hourEnd));

        int count = ThreadLocalRandom.current().nextInt(dailyMin, dailyMax + 1);
        for (int i = 0; i < count; i++) {
            int hour = ThreadLocalRandom.current().nextInt(hourStart, hourEnd);
            int minute = ThreadLocalRandom.current().nextInt(0, 60);
            dailySchedule.add(LocalTime.of(hour, minute).withSecond(0).withNano(0));
        }
        Collections.sort(dailySchedule);
    }

    private ZoneId scheduleZone() {
        return ContestDailyScheduler.parseZone(
                plugin.getConfig().getString("events.kotl.schedule.timezone",
                        plugin.getConfig().getString("team-sprints.timezone", "Europe/Berlin")));
    }
}
