package gg.theapex.core.crates.cosmetics;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.crates.CrateReward;
import gg.theapex.core.gui.CrateOpenGUI;
import gg.theapex.core.gui.CratePreviewGUI;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.EulerAngle;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class Crate3DViewCosmetic {

    private static final Set<ArmorStand> ACTIVE_STANDS = new HashSet<ArmorStand>();
    /** Hidden name so crash leftovers can be swept on boot. */
    private static final String STAND_TAG = "§0§rapex-crate-3d";
    private static final int MAX_CONCURRENT_3D_OPENS = 2;
    private static int activeOpens = 0;
    private static boolean guardRegistered = false;

    public static void register(ApexCore plugin) {
        if (plugin == null || guardRegistered) return;
        guardRegistered = true;
        plugin.getServer().getPluginManager().registerEvents(new StandGuard(), plugin);
    }

    public static void cleanupAll() {
        Iterator<ArmorStand> it = ACTIVE_STANDS.iterator();
        while (it.hasNext()) {
            ArmorStand s = it.next();
            if (s != null && s.isValid()) s.remove();
            it.remove();
        }
        activeOpens = 0;
    }

    public static void cleanupOrphans() {
        for (World world : Bukkit.getWorlds()) {
            for (ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) {
                if (isFxStand(stand) && stand.isValid()) {
                    stand.remove();
                }
            }
        }
        ACTIVE_STANDS.clear();
        activeOpens = 0;
    }

    private static final double Y_OFFSET = 0.75;

    private static final int PHASE_ORBIT    = 100;
    private static final int PHASE_WINDUP   = 145;
    private static final int PHASE_COLLAPSE = 185;

    /** Hold the prize fan so all 4–6 items are readable, then overlap the fly-ins. */
    private static final int FAN_HOLD = 24;
    private static final int FLY_STAGGER = 8;
    private static final int FLY_DURATION = 26;

    private static final int[]    RING_COUNTS  = {14, 10, 8};
    private static final double[] RING_RADII   = {3.2, 2.3, 1.3};
    private static final double[] RING_HEIGHTS = {0.5, 1.7, 3.0};
    private static final double[] RING_SPEEDS  = {5.5, -8.5, 12.0};

    public static void open(Player player, Crate crate, ItemStack key) {
        if (activeOpens >= MAX_CONCURRENT_3D_OPENS) {
            player.sendMessage(ChatUtil.color(
                    "&5&lAPEX &8» &7Wait for the current open, or sneak-click to skip."));
            ApexCore.getInstance().getCrateManager().removeOpener(player);
            return;
        }

        Block targetBlock = player.getTargetBlock((Set<Material>) null, 5);
        if (targetBlock == null || targetBlock.getType() == Material.AIR) {
            player.sendMessage(ChatColor.RED + "Please look directly at the crate block!");
            ApexCore.getInstance().getCrateManager().removeOpener(player);
            return;
        }

        final Location center = targetBlock.getLocation().clone().add(0.5, 0.0, 0.5);

        final List<CrateReward> winningRewards;
        if (crate.getId().equalsIgnoreCase("apex")) {
            winningRewards = CrateOpenGUI.rollApexWinners(crate);
        } else {
            winningRewards = new ArrayList<CrateReward>();
            winningRewards.add(getWeightedReward(crate));
        }

        Location blastLoc = center.clone().add(0, 1, 0);
        blastLoc.getWorld().playEffect(blastLoc, Effect.EXPLOSION_LARGE, 1);
        blastLoc.getWorld().playSound(center, Sound.EXPLODE, 0.8f, 0.85f);

        final List<OrbitItem> orbitItems = new ArrayList<OrbitItem>();
        final List<CrateReward> allRewards = crate.getRewards();
        final Random rng = new Random();

        for (int ring = 0; ring < 3; ring++) {
            for (int i = 0; i < RING_COUNTS[ring]; i++) {
                CrateReward display = pickOrbitDisplay(allRewards, rng);
                ArmorStand stand = spawnDisplayStand(
                        center.clone().subtract(0, Y_OFFSET, 0),
                        CratePreviewGUI.createSmartRewardDisplay(display));

                OrbitItem oi    = new OrbitItem();
                oi.stand        = stand;
                oi.baseRadius   = RING_RADII[ring];
                oi.baseHeight   = RING_HEIGHTS[ring];
                oi.speed        = RING_SPEEDS[ring];
                oi.currentAngle = (360.0 / RING_COUNTS[ring]) * i;
                orbitItems.add(oi);
            }
        }

        activeOpens++;

        new BukkitRunnable() {
            int     ticks              = 0;
            boolean rewardPhaseActive  = false;
            boolean finished           = false;
            int     rewardFlyStart     = 0;
            int     lastGrantedIndex   = -1;

            final List<RewardFlight> flights = new ArrayList<RewardFlight>();

            @Override
            public void run() {
                if (finished) return;
                if (!player.isOnline()) { doFinish(); return; }
                if (!player.getWorld().equals(center.getWorld()) || player.getLocation().distanceSquared(center) > 40 * 40) {
                    doFinish();
                    return;
                }

                if (ticks < PHASE_ORBIT) {
                    double pulse = Math.sin(ticks * 0.15) * 0.25;
                    double bob   = Math.sin(ticks * 0.10) * 0.14;

                    for (int idx = 0; idx < orbitItems.size(); idx++) {
                        OrbitItem oi = orbitItems.get(idx);
                        oi.currentAngle += oi.speed;
                        double rad = Math.toRadians(oi.currentAngle);
                        double r   = oi.baseRadius + pulse;
                        double h   = oi.baseHeight + bob;
                        Location loc = center.clone().add(Math.cos(rad) * r, h, Math.sin(rad) * r);
                        oi.stand.teleport(loc.clone().subtract(0, Y_OFFSET, 0));
                        oi.stand.setHeadPose(new EulerAngle(0, Math.toRadians(ticks * 12), 0));

                        if (idx < RING_COUNTS[0] && ticks % 4 == 0) {
                            loc.getWorld().playEffect(loc, Effect.SMOKE, 4);
                        }
                        if (idx % 6 == 0 && ticks % 3 == 0) {
                            loc.getWorld().playEffect(loc, Effect.PORTAL, 0);
                        }
                    }

                    if (ticks % 15 == 0) {
                        float pitch = 0.4f + (ticks / (float) PHASE_ORBIT) * 1.0f;
                        center.getWorld().playSound(center, Sound.NOTE_PLING, 0.5f, pitch);
                    }

                } else if (ticks < PHASE_WINDUP) {
                    double windProgress = (ticks - PHASE_ORBIT) / (double) (PHASE_WINDUP - PHASE_ORBIT);
                    double speedMult    = 1.0 + windProgress * 4.0;
                    double radiusMult   = 1.0 - windProgress * 0.3;

                    for (OrbitItem oi : orbitItems) {
                        oi.currentAngle += oi.speed * speedMult;
                        double rad = Math.toRadians(oi.currentAngle);
                        double r   = oi.baseRadius * radiusMult;
                        double h   = oi.baseHeight + 0.4 * windProgress;
                        Location loc = center.clone().add(Math.cos(rad) * r, h, Math.sin(rad) * r);
                        oi.stand.teleport(loc.clone().subtract(0, Y_OFFSET, 0));
                        oi.stand.setHeadPose(new EulerAngle(0, Math.toRadians(ticks * 25), 0));

                        if (ticks % 2 == 0) {
                            loc.getWorld().playEffect(loc, Effect.PORTAL, 0);
                        }
                    }

                    if (ticks % 8 == 0) {
                        center.getWorld().playSound(center, Sound.PORTAL, 0.32f,
                                1.0f + (float) windProgress * 1.2f);
                    }

                } else if (ticks < PHASE_COLLAPSE) {
                    int collapseLocal    = ticks - PHASE_WINDUP;
                    int collapseDuration = PHASE_COLLAPSE - PHASE_WINDUP;

                    if (collapseLocal < 8) {
                        for (OrbitItem oi : orbitItems) {
                            double jitter = (Math.random() - 0.5) * 0.06;
                            Location cur = oi.stand.getLocation();
                            oi.stand.teleport(cur.clone().add(jitter, 0, jitter));
                            oi.stand.setHeadPose(new EulerAngle(0, Math.toRadians(ticks * 45), 0));
                            if (collapseLocal % 2 == 0) {
                                cur.getWorld().playEffect(cur.clone().add(0, Y_OFFSET, 0),
                                        Effect.WITCH_MAGIC, 0);
                            }
                        }
                        if (collapseLocal == 0 || collapseLocal == 2) {
                            center.getWorld().playSound(center, Sound.NOTE_BASS, 1.2f, 0.4f);
                        }
                        if (collapseLocal == 4 || collapseLocal == 6) {
                            center.getWorld().playSound(center, Sound.NOTE_BASS, 1.4f, 0.35f);
                        }

                    } else {
                        double progress  = (collapseLocal - 8) / (double) (collapseDuration - 8);
                        double eased     = easeInCubic(progress);
                        double speedMult = 5.0 + progress * 7.0;

                        for (int idx = 0; idx < orbitItems.size(); idx++) {
                            OrbitItem oi = orbitItems.get(idx);
                            oi.currentAngle += oi.speed * speedMult;
                            double rad = Math.toRadians(oi.currentAngle);
                            double r   = oi.baseRadius * (1.0 - eased);
                            double h   = oi.baseHeight + (2.5 - oi.baseHeight) * eased;
                            Location loc = center.clone().add(Math.cos(rad) * r, h, Math.sin(rad) * r);
                            oi.stand.teleport(loc.clone().subtract(0, Y_OFFSET, 0));

                            if (ticks % 2 == 0) {
                                if (idx % 2 == 0) {
                                    loc.getWorld().playEffect(loc, Effect.PORTAL, 0);
                                } else {
                                    loc.getWorld().playEffect(loc, Effect.WITCH_MAGIC, 0);
                                }
                            }
                        }
                        if (ticks % 5 == 0) {
                            center.getWorld().playSound(center, Sound.PORTAL, 0.4f, 1.8f);
                        }
                    }

                } else if (ticks == PHASE_COLLAPSE) {
                    removeOrbitStands();

                    for (int layer = 0; layer < 2; layer++) {
                        double layerY  = 1.2 + layer * 1.2;
                        int    points  = 12 + layer * 4;
                        double burstR  = 0.8 + layer * 1.2;
                        for (int i = 0; i < points; i++) {
                            double rad = Math.toRadians((360.0 / points) * i);
                            Location burst = center.clone().add(
                                    Math.cos(rad) * burstR, layerY, Math.sin(rad) * burstR);
                            if (i % 2 == 0) {
                                burst.getWorld().playEffect(burst, Effect.SMOKE, 4);
                            } else {
                                burst.getWorld().playEffect(burst, Effect.PORTAL, 0);
                            }
                        }
                    }

                    center.clone().add(0, 2.5, 0).getWorld()
                            .playEffect(center.clone().add(0, 2.5, 0), Effect.EXPLOSION_LARGE, 1);

                    for (int i = 0; i < 16; i++) {
                        double rad = Math.toRadians(i * (360.0 / 16));
                        Location ground = center.clone().add(Math.cos(rad) * 3.5, 0.1, Math.sin(rad) * 3.5);
                        ground.getWorld().playEffect(ground, Effect.SMOKE, 4);
                    }

                    for (double dy = 0; dy <= 3.5; dy += 0.5) {
                        Location col = center.clone().add(0, dy, 0);
                        col.getWorld().playEffect(col, Effect.ENDER_SIGNAL, 0);
                    }

                    Location popLoc = center.clone().add(0, 2.5, 0);
                    center.getWorld().strikeLightningEffect(center.clone().add(0, 1, 0));
                    popLoc.getWorld().playSound(popLoc, Sound.EXPLODE,  1.0f, 0.65f);
                    popLoc.getWorld().playSound(popLoc, Sound.LEVEL_UP, 0.8f, 0.9f);

                    int prizeCount = winningRewards.size();
                    for (int i = 0; i < prizeCount; i++) {
                        CrateReward reward = winningRewards.get(i);
                        Location fan = fanLocation(center, prizeCount, i, 0);
                        ArmorStand stand = spawnDisplayStand(
                                fan.clone().subtract(0, Y_OFFSET, 0),
                                CratePreviewGUI.createSmartRewardDisplay(reward));
                        RewardFlight flight = new RewardFlight();
                        flight.stand = stand;
                        flight.reward = reward;
                        flights.add(flight);
                    }

                    sendChatTitle(player, prizeCount);
                    rewardPhaseActive = true;
                    rewardFlyStart    = ticks + 1;

                } else if (rewardPhaseActive) {
                    int n = flights.size();
                    if (n == 0) {
                        doFinish();
                        return;
                    }

                    int localTick = ticks - rewardFlyStart;
                    int lastArrivalTick = FAN_HOLD + (n - 1) * FLY_STAGGER + FLY_DURATION;
                    if (localTick >= lastArrivalTick) {
                        doFinish();
                        return;
                    }

                    Location targetLoc = player.getEyeLocation()
                            .add(player.getLocation().getDirection().multiply(1.5));

                    for (int i = 0; i < n; i++) {
                        RewardFlight flight = flights.get(i);
                        if (flight.granted || flight.stand == null || !flight.stand.isValid()) continue;

                        int flyStart = FAN_HOLD + i * FLY_STAGGER;
                        if (localTick < flyStart) {
                            Location fan = fanLocation(center, n, i, localTick);
                            flight.stand.teleport(fan.clone().subtract(0, Y_OFFSET, 0));
                            flight.stand.setHeadPose(new EulerAngle(0, Math.toRadians(localTick * 18), 0));
                            if (localTick % 4 == 0 && i % 2 == 0) {
                                fan.getWorld().playEffect(fan, Effect.WITCH_MAGIC, 0);
                            }
                            continue;
                        }

                        int flyTick = localTick - flyStart;
                        if (flyTick >= FLY_DURATION) continue;

                        if (flyTick == 0) {
                            flight.launchLoc = fanLocation(center, n, i, flyStart);
                            player.getWorld().playSound(player.getLocation(), Sound.NOTE_PLING,
                                    0.7f, 1.2f + i * 0.08f);
                        }

                        Location start = flight.launchLoc != null
                                ? flight.launchLoc
                                : fanLocation(center, n, i, flyStart);
                        double t = easeOutCubic(flyTick / (double) Math.max(1, FLY_DURATION - 1));
                        Location flyLoc = new Location(center.getWorld(),
                                lerp(start.getX(), targetLoc.getX(), t),
                                lerp(start.getY(), targetLoc.getY(), t),
                                lerp(start.getZ(), targetLoc.getZ(), t));
                        flight.stand.teleport(flyLoc.clone().subtract(0, Y_OFFSET, 0));
                        flight.stand.setHeadPose(new EulerAngle(0, Math.toRadians(ticks * 22), 0));

                        if (flyTick % 2 == 0) {
                            flyLoc.getWorld().playEffect(flyLoc, Effect.FIREWORKS_SPARK, 0);
                        }

                        if (flyTick == FLY_DURATION - 1) {
                            grantArrival(player, crate, flight, i);
                        }
                    }
                }

                ticks++;
            }

            private void grantArrival(Player p, Crate opened, RewardFlight flight, int index) {
                if (flight.granted) return;
                flight.granted = true;

                if (flight.stand != null && flight.stand.isValid()) {
                    flight.stand.remove();
                    ACTIVE_STANDS.remove(flight.stand);
                }

                Location arrivalLoc = p.getLocation().add(0, 1, 0);
                for (int i = 0; i < 8; i++) {
                    double rad = Math.toRadians(i * (360.0 / 8));
                    Location ring = arrivalLoc.clone().add(
                            Math.cos(rad) * 1.4, 0.3, Math.sin(rad) * 1.4);
                    ring.getWorld().playEffect(ring, Effect.FIREWORKS_SPARK, 0);
                }
                p.getWorld().playSound(p.getLocation(), Sound.ITEM_PICKUP, 1f, 1.6f);
                p.getWorld().playSound(p.getLocation(), Sound.NOTE_PLING,  1f, 1.8f);

                CrateOpenGUI.giveRewardSilent(p, flight.reward, opened);
                lastGrantedIndex = index;
                p.sendMessage(ChatUtil.color(
                        ApexTypography.SEP_META.trim() + " &7You received " + flight.reward.getName()));
            }

            private void removeOrbitStands() {
                for (OrbitItem oi : orbitItems) {
                    if (oi.stand != null && oi.stand.isValid()) {
                        oi.stand.remove();
                        ACTIVE_STANDS.remove(oi.stand);
                    }
                }
                orbitItems.clear();
            }

            private void doFinish() {
                if (finished) return;
                finished = true;
                this.cancel();

                removeOrbitStands();
                for (RewardFlight flight : flights) {
                    if (flight.stand != null && flight.stand.isValid()) {
                        flight.stand.remove();
                        ACTIVE_STANDS.remove(flight.stand);
                    }
                }
                flights.clear();

                for (int i = lastGrantedIndex + 1; i < winningRewards.size(); i++) {
                    CrateOpenGUI.giveRewardSilent(player, winningRewards.get(i), crate);
                }

                boolean doBroadcast = false;
                for (CrateReward reward : winningRewards) {
                    if (reward.isBroadcast()) {
                        doBroadcast = true;
                        break;
                    }
                }
                if (doBroadcast) {
                    BroadcastUtil.inlineChannel("CRATES",
                            "&f" + player.getName() + " &7opened an &5&lAPEX &7crate"
                                    + ApexTypography.SEP_META + "&f" + winningRewards.size() + " &7rewards");
                }

                CrateOpenGUI.recordOpen(player, crate, winningRewards);
                ApexCore.getInstance().getCrateManager().awardCrateOpenXp(player);
                ApexCore.getInstance().getCrateManager().removeOpener(player);
                releaseOpen();
            }

        }.runTaskTimer(ApexCore.getInstance(), 0L, 1L);
    }

    private static void releaseOpen() {
        if (activeOpens > 0) activeOpens--;
    }

    private static Location fanLocation(Location center, int count, int index, int localTick) {
        double y = 2.7;
        if (count <= 1) {
            return center.clone().add(0, y, 0);
        }
        double spin = localTick * 3.5;
        double ang = Math.toRadians(spin + (360.0 / count) * index);
        double r = 1.15 + count * 0.08;
        return center.clone().add(Math.cos(ang) * r, y, Math.sin(ang) * r);
    }

    private static ArmorStand spawnDisplayStand(Location loc, ItemStack display) {
        ArmorStand stand = loc.getWorld().spawn(loc, ArmorStand.class);
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setBasePlate(false);
        stand.setArms(true);
        stand.setMarker(true);
        stand.setSmall(true);
        stand.setRemoveWhenFarAway(false);
        stand.setCanPickupItems(false);
        stand.setCustomName(STAND_TAG);
        stand.setCustomNameVisible(false);
        equipDisplayStand(stand, display);
        ACTIVE_STANDS.add(stand);
        return stand;
    }

    /** Put rewards on the correct stand slot so armor does not all render as helmets. */
    private static void equipDisplayStand(ArmorStand stand, ItemStack display) {
        if (display == null || display.getType() == Material.AIR) return;
        String typeName = display.getType().name();
        if (typeName.endsWith("_HELMET")
                || (display.getType() == Material.SKULL_ITEM && display.getDurability() == 3)) {
            // Player heads (pets) must sit on the helmet or the skin never shows as a floating head.
            stand.setHelmet(display);
        } else if (typeName.endsWith("_CHESTPLATE")) {
            stand.setChestplate(display);
        } else if (typeName.endsWith("_LEGGINGS")) {
            stand.setLeggings(display);
        } else if (typeName.endsWith("_BOOTS")) {
            stand.setBoots(display);
        } else {
            stand.setItemInHand(display);
        }
    }

    private static CrateReward pickOrbitDisplay(List<CrateReward> allRewards, Random rng) {
        if (allRewards == null || allRewards.isEmpty()) return null;
        List<CrateReward> showcase = new ArrayList<CrateReward>();
        for (CrateReward reward : allRewards) {
            if (reward == null) continue;
            if (reward.isBroadcast() || reward.getChance() < 5.0) {
                showcase.add(reward);
            }
        }
        if (!showcase.isEmpty() && rng.nextDouble() < 0.7) {
            return showcase.get(rng.nextInt(showcase.size()));
        }
        return allRewards.get(rng.nextInt(allRewards.size()));
    }

    private static double easeOutCubic(double t) { return 1.0 - Math.pow(1.0 - t, 3); }
    private static double easeInCubic(double t)  { return t * t * t; }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    private static CrateReward getWeightedReward(Crate crate) {
        double total   = crate.getTotalChance();
        double roll    = ThreadLocalRandom.current().nextDouble() * total;
        double current = 0.0;
        for (CrateReward reward : crate.getRewards()) {
            current += reward.getChance();
            if (roll < current) return reward;
        }
        return crate.getRewards().get(crate.getRewards().size() - 1);
    }

    private static void sendChatTitle(Player player, int rewardCount) {
        player.sendMessage("");
        player.sendMessage(ChatUtil.color("&5&lAPEX CRATE"));
        player.sendMessage(ChatUtil.color("&7You are receiving &f" + rewardCount
                + " reward" + (rewardCount > 1 ? "s" : "") + "&7."));
        player.sendMessage("");
    }

    static boolean isFxStand(ArmorStand stand) {
        if (stand == null) return false;
        if (ACTIVE_STANDS.contains(stand)) return true;
        String name = stand.getCustomName();
        return name != null && name.startsWith(STAND_TAG);
    }

    private static class OrbitItem {
        ArmorStand stand;
        double baseRadius, baseHeight, currentAngle, speed;
    }

    private static class RewardFlight {
        ArmorStand stand;
        CrateReward reward;
        Location launchLoc;
        boolean granted;
    }

    private static final class StandGuard implements Listener {
        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onDamage(EntityDamageEvent e) {
            if (e.getEntity() instanceof ArmorStand && isFxStand((ArmorStand) e.getEntity())) {
                e.setCancelled(true);
            }
        }

        @EventHandler(priority = EventPriority.HIGHEST)
        public void onManipulate(PlayerArmorStandManipulateEvent e) {
            if (isFxStand(e.getRightClicked())) e.setCancelled(true);
        }

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onInteractAt(PlayerInteractAtEntityEvent e) {
            if (e.getRightClicked() instanceof ArmorStand && isFxStand((ArmorStand) e.getRightClicked())) {
                e.setCancelled(true);
            }
        }

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onDeath(EntityDeathEvent e) {
            if (e.getEntity() instanceof ArmorStand && isFxStand((ArmorStand) e.getEntity())) {
                e.getDrops().clear();
                e.setDroppedExp(0);
            }
        }
    }
}
