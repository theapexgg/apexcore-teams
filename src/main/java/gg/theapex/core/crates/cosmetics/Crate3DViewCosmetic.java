package gg.theapex.core.crates.cosmetics;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.crates.CrateReward;
import gg.theapex.core.gui.CrateOpenGUI;
import gg.theapex.core.gui.CratePreviewGUI;
import gg.theapex.core.utils.BroadcastUtil;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.EulerAngle;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class Crate3DViewCosmetic {

    public static final List<ArmorStand> ACTIVE_STANDS = new ArrayList<>();
    private static final int MAX_CONCURRENT_3D_OPENS = 4;

    public static void cleanupAll() {
        Iterator<ArmorStand> it = ACTIVE_STANDS.iterator();
        while (it.hasNext()) {
            ArmorStand s = it.next();
            if (s != null && s.isValid()) s.remove();
            it.remove();
        }
    }

    private static final double Y_OFFSET = 0.75;

    // ── Phase boundaries (unchanged) ─────────────────────────────────────────
    private static final int PHASE_ORBIT    = 100;
    private static final int PHASE_WINDUP   = 145;
    private static final int PHASE_COLLAPSE = 185;
    private static final int TICKS_PER_REWARD = 65;

    // ── Ring config (unchanged) ───────────────────────────────────────────────
    private static final int[]    RING_COUNTS  = {14, 10, 8};
    private static final double[] RING_RADII   = {3.2, 2.3, 1.3};
    private static final double[] RING_HEIGHTS = {0.5, 1.7, 3.0};
    private static final double[] RING_SPEEDS  = {5.5, -8.5, 12.0};

    public static void open(Player player, Crate crate, ItemStack key) {
        // Safety fallback under load: keep open animations smooth.
        if (ACTIVE_STANDS.size() >= (MAX_CONCURRENT_3D_OPENS * 40)) {
            CrateChestCosmetic.open(player, crate, key);
            return;
        }

        Block targetBlock = player.getTargetBlock((Set<Material>) null, 5);
        if (targetBlock == null || targetBlock.getType() == Material.AIR) {
            player.sendMessage(ChatColor.RED + "Please look directly at the crate block!");
            ApexCore.getInstance().getCrateManager().removeOpener(player);
            return;
        }

        final Location center = targetBlock.getLocation().clone().add(0.5, 0.0, 0.5);

        // ── Roll rewards ──────────────────────────────────────────────────────
        final List<CrateReward> winningRewards;
        if (crate.getId().equalsIgnoreCase("apex")) {
            winningRewards = CrateOpenGUI.rollApexWinners(crate);
        } else {
            winningRewards = new ArrayList<>();
            winningRewards.add(getWeightedReward(crate));
        }

        // ── Intro blast ───────────────────────────────────────────────────────
        // FIX: Removed ENDERDRAGON_GROWL from intro — too jarring; kept EXPLODE only.
        Location blastLoc = center.clone().add(0, 1, 0);
        blastLoc.getWorld().playEffect(blastLoc, Effect.EXPLOSION_LARGE, 1);
        blastLoc.getWorld().playSound(center, Sound.EXPLODE, 0.8f, 0.85f);

        // ── Build orbit stands ────────────────────────────────────────────────
        final List<OrbitItem> orbitItems = new ArrayList<>();
        final List<CrateReward> allRewards = crate.getRewards();
        final Random rng = new Random();

        for (int ring = 0; ring < 3; ring++) {
            for (int i = 0; i < RING_COUNTS[ring]; i++) {
                CrateReward display = allRewards.get(rng.nextInt(allRewards.size()));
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

        new BukkitRunnable() {
            int     ticks              = 0;
            boolean rewardPhaseActive  = false;
            boolean finished           = false;
            int     rewardFlyStart     = 0;
            int     currentRewardIndex = -1;

            final List<ArmorStand> rewardStands = new ArrayList<>();

            @Override
            public void run() {
                if (finished) return;
                if (!player.isOnline()) { doFinish(); return; }
                if (!player.getWorld().equals(center.getWorld()) || player.getLocation().distanceSquared(center) > 40 * 40) {
                    // Player moved away; finish quickly to avoid wasting effect ticks.
                    doFinish();
                    return;
                }

                // ══════════════════════════════════════════════════════════════
                // PHASE 1 — ORBIT  (0 → PHASE_ORBIT)
                // FIX: ENDER_SIGNAL removed entirely from per-item loop.
                //      SMOKE throttled to every 4 ticks. Only outer ring gets
                //      a subtle portal particle every 3 ticks.
                // ══════════════════════════════════════════════════════════════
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

                        // FIX: Only outer ring (idx < RING_COUNTS[0]) gets particles,
                        //      and only every 4 ticks. Inner rings are silent visually.
                        if (idx < RING_COUNTS[0] && ticks % 4 == 0) {
                            loc.getWorld().playEffect(loc, Effect.SMOKE, 4);
                        }
                        // FIX: Portal only on every 6th item every 3 ticks — sparse accent
                        if (idx % 6 == 0 && ticks % 3 == 0) {
                            loc.getWorld().playEffect(loc, Effect.PORTAL, 0);
                        }
                    }

                    // Ambient pling unchanged (tasteful, infrequent)
                    if (ticks % 15 == 0) {
                        float pitch = 0.4f + (ticks / (float) PHASE_ORBIT) * 1.0f;
                        center.getWorld().playSound(center, Sound.NOTE_PLING, 0.5f, pitch);
                    }

                    // ══════════════════════════════════════════════════════════════
                    // PHASE 2 — WIND-UP  (PHASE_ORBIT → PHASE_WINDUP)
                    // FIX: ENDER_SIGNAL removed. PORTAL kept but every 2 ticks only.
                    //      Speed/radius logic unchanged — that feels great.
                    // ══════════════════════════════════════════════════════════════
                } else if (ticks < PHASE_WINDUP) {
                    double windProgress = (ticks - PHASE_ORBIT) / (double)(PHASE_WINDUP - PHASE_ORBIT);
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

                        // FIX: Only PORTAL, throttled — gives wind-up feel without seizure
                        if (ticks % 2 == 0) {
                            loc.getWorld().playEffect(loc, Effect.PORTAL, 0);
                        }
                    }

                    // Portal sound every 5 ticks (was every 3 — too frequent)
                    if (ticks % 5 == 0)
                        center.getWorld().playSound(center, Sound.PORTAL, 0.5f,
                                1.0f + (float)(windProgress) * 1.2f);

                    // ══════════════════════════════════════════════════════════════
                    // PHASE 3 — VORTEX COLLAPSE  (PHASE_WINDUP → PHASE_COLLAPSE)
                    // FIX: Freeze sub-phase: ENDER_SIGNAL removed, WITCH_MAGIC added
                    //      sparingly. Vortex sub-phase: ENDER_SIGNAL → WITCH_MAGIC,
                    //      only every other item, every 2 ticks.
                    // ══════════════════════════════════════════════════════════════
                } else if (ticks < PHASE_COLLAPSE) {
                    int collapseLocal    = ticks - PHASE_WINDUP;
                    int collapseDuration = PHASE_COLLAPSE - PHASE_WINDUP;

                    if (collapseLocal < 8) {
                        // ── 3a: Freeze / stutter ──────────────────────────────
                        for (OrbitItem oi : orbitItems) {
                            double jitter = (Math.random() - 0.5) * 0.06;
                            Location cur = oi.stand.getLocation();
                            oi.stand.teleport(cur.clone().add(jitter, 0, jitter));
                            oi.stand.setHeadPose(new EulerAngle(0, Math.toRadians(ticks * 45), 0));
                            // FIX: 1 WITCH_MAGIC per stand, only every 2 ticks
                            if (collapseLocal % 2 == 0)
                                cur.getWorld().playEffect(cur.clone().add(0, Y_OFFSET, 0),
                                        Effect.WITCH_MAGIC, 0);
                        }
                        if (collapseLocal == 0 || collapseLocal == 2)
                            center.getWorld().playSound(center, Sound.NOTE_BASS, 1.2f, 0.4f);
                        if (collapseLocal == 4 || collapseLocal == 6)
                            center.getWorld().playSound(center, Sound.NOTE_BASS, 1.4f, 0.35f);

                    } else {
                        // ── 3b: True vortex spiral inward ─────────────────────
                        double progress  = (collapseLocal - 8) / (double)(collapseDuration - 8);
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

                            // FIX: Alternate PORTAL/WITCH_MAGIC per item, every 2 ticks
                            if (ticks % 2 == 0) {
                                if (idx % 2 == 0)
                                    loc.getWorld().playEffect(loc, Effect.PORTAL, 0);
                                else
                                    loc.getWorld().playEffect(loc, Effect.WITCH_MAGIC, 0);
                            }
                        }
                        // FIX: Sound every 3 ticks (was every 2)
                        if (ticks % 3 == 0)
                            center.getWorld().playSound(center, Sound.PORTAL, 0.7f, 1.8f);
                    }

                    // ══════════════════════════════════════════════════════════════
                    // PHASE 4 — POP  (single tick: PHASE_COLLAPSE)
                    // FIX: Layers reduced 4→2. Points per layer halved. EXPLOSION_LARGE
                    //      replaced with SMOKE+PORTAL combo (1.8 has no cheap burst).
                    //      Ground shockwave: 32→16 points. Column: step 0.25→0.5.
                    //      Kept 1 lightning strike (was fine). Reduced sounds 4→2.
                    // ══════════════════════════════════════════════════════════════
                } else if (ticks == PHASE_COLLAPSE) {
                    removeOrbitStands();
                    Location popLoc = center.clone().add(0, 2.5, 0);

                    // 2-layer ring burst (was 4)
                    for (int layer = 0; layer < 2; layer++) {
                        double layerY  = 1.2 + layer * 1.2;
                        int    points  = 12 + layer * 4; // was 16+layer*4
                        double burstR  = 0.8 + layer * 1.2;
                        for (int i = 0; i < points; i++) {
                            double rad = Math.toRadians((360.0 / points) * i);
                            Location burst = center.clone().add(
                                    Math.cos(rad) * burstR, layerY, Math.sin(rad) * burstR);
                            // FIX: Alternating SMOKE/PORTAL instead of 3 effects stacked
                            if (i % 2 == 0)
                                burst.getWorld().playEffect(burst, Effect.SMOKE, 4);
                            else
                                burst.getWorld().playEffect(burst, Effect.PORTAL, 0);
                        }
                    }

                    // Single EXPLOSION_LARGE at center top — the "wow" moment
                    center.clone().add(0, 2.5, 0).getWorld()
                            .playEffect(center.clone().add(0, 2.5, 0), Effect.EXPLOSION_LARGE, 1);

                    // Ground shockwave: 16 points (was 32)
                    for (int i = 0; i < 16; i++) {
                        double rad = Math.toRadians(i * (360.0 / 16));
                        Location ground = center.clone().add(Math.cos(rad) * 3.5, 0.1, Math.sin(rad) * 3.5);
                        ground.getWorld().playEffect(ground, Effect.SMOKE, 4);
                    }

                    // Vertical column: step 0.5 (was 0.25 — twice as many calls)
                    for (double dy = 0; dy <= 3.5; dy += 0.5) {
                        Location col = center.clone().add(0, dy, 0);
                        col.getWorld().playEffect(col, Effect.ENDER_SIGNAL, 0); // OK here — 8 calls total, intentional vertical glyph
                    }

                    // Lightning + 2 sounds (was 4)
                    center.getWorld().strikeLightningEffect(center.clone().add(0, 1, 0));
                    popLoc.getWorld().playSound(popLoc, Sound.EXPLODE,  1.0f, 0.65f);
                    popLoc.getWorld().playSound(popLoc, Sound.LEVEL_UP, 0.8f, 0.9f);

                    // Spawn reward stands
                    for (CrateReward reward : winningRewards) {
                        ArmorStand stand = spawnDisplayStand(
                                popLoc.clone().subtract(0, Y_OFFSET, 0),
                                CratePreviewGUI.createSmartRewardDisplay(reward));
                        rewardStands.add(stand);
                    }

                    sendChatTitle(player, winningRewards.size());
                    rewardPhaseActive = true;
                    rewardFlyStart    = ticks + 1;

                    // ══════════════════════════════════════════════════════════════
                    // PHASE 5 — REWARD REVEAL
                    // FIX: Trail in 5a: 6 particles → 3 (every other one).
                    //      5b fly: COLOURED_DUST removed (buggy/ugly on 1.8).
                    //      Arrival ring: 16→8 points, 2 effects→1 per point.
                    // ══════════════════════════════════════════════════════════════
                } else if (rewardPhaseActive) {
                    int localTick    = ticks - rewardFlyStart;
                    int expectedIndex = localTick / TICKS_PER_REWARD;

                    if (expectedIndex >= rewardStands.size()) {
                        doFinish();
                        return;
                    }

                    int        rewardLocalTick = localTick % TICKS_PER_REWARD;
                    ArmorStand activeStand     = rewardStands.get(expectedIndex);
                    CrateReward activeReward   = winningRewards.get(expectedIndex);

                    // ── 5a: Helix Rise (0–19) ─────────────────────────────────
                    if (rewardLocalTick < 20) {
                        double riseP  = rewardLocalTick / 19.0;
                        double y      = 2.5 + easeOutCubic(riseP) * 1.4;
                        double helixR = 0.5 * (1.0 - riseP);
                        double helixA = Math.toRadians(rewardLocalTick * 36);
                        Location riseLoc = center.clone().add(
                                Math.cos(helixA) * helixR, y, Math.sin(helixA) * helixR);

                        if (activeStand.isValid())
                            activeStand.teleport(riseLoc.clone().subtract(0, Y_OFFSET, 0));
                        activeStand.setHeadPose(
                                new EulerAngle(0, Math.toRadians(rewardLocalTick * 22), 0));

                        // FIX: 3 trail particles (was 6) — still looks like a helix trail
                        for (int a = 0; a < 3; a++) {
                            double r2 = Math.toRadians(helixA + a * 120.0);
                            Location trail = riseLoc.clone().add(
                                    Math.cos(r2) * 0.6, 0, Math.sin(r2) * 0.6);
                            trail.getWorld().playEffect(trail, Effect.WITCH_MAGIC, 0);
                        }

                        if (rewardLocalTick == 0) {
                            center.getWorld().strikeLightningEffect(center.clone().add(0, 1, 0));
                            center.getWorld().playSound(center, Sound.NOTE_PLING, 0.9f, 1.4f);
                            center.getWorld().playSound(center, Sound.NOTE_BASS,  0.5f, 0.8f);
                            currentRewardIndex = expectedIndex;
                        }

                        // ── 5b: Fly to Player (20–64) ─────────────────────────────
                    } else {
                        int    flyTick = rewardLocalTick - 20;
                        double easeOut = easeOutCubic(flyTick / 44.0);

                        Location startLoc  = center.clone().add(0, 3.7, 0);
                        Location targetLoc = player.getEyeLocation()
                                .add(player.getLocation().getDirection().multiply(1.5));

                        double x = lerp(startLoc.getX(), targetLoc.getX(), easeOut);
                        double y = lerp(startLoc.getY(), targetLoc.getY(), easeOut);
                        double z = lerp(startLoc.getZ(), targetLoc.getZ(), easeOut);

                        Location flyLoc = new Location(center.getWorld(), x, y, z);
                        if (activeStand.isValid())
                            activeStand.teleport(flyLoc.clone().subtract(0, Y_OFFSET, 0));
                        activeStand.setHeadPose(
                                new EulerAngle(0, Math.toRadians(ticks * 22), 0));

                        // FIX: Only FIREWORKS_SPARK — COLOURED_DUST removed (unreliable on 1.8)
                        if (flyTick % 2 == 0)
                            flyLoc.getWorld().playEffect(flyLoc, Effect.FIREWORKS_SPARK, 0);

                        if (flyTick == 0)
                            player.getWorld().playSound(player.getLocation(), Sound.LEVEL_UP, 0.7f, 1.3f);

                        // ── Final tick: give reward ────────────────────────────
                        if (rewardLocalTick == TICKS_PER_REWARD - 1) {
                            if (activeStand.isValid()) {
                                activeStand.remove();
                                ACTIVE_STANDS.remove(activeStand);
                            }

                            Location arrivalLoc = player.getLocation().add(0, 1, 0);
                            // FIX: 8 points (was 16), 1 effect per point (was 3)
                            for (int i = 0; i < 8; i++) {
                                double rad = Math.toRadians(i * (360.0 / 8));
                                Location ring = arrivalLoc.clone().add(
                                        Math.cos(rad) * 1.4, 0.3, Math.sin(rad) * 1.4);
                                ring.getWorld().playEffect(ring, Effect.FIREWORKS_SPARK, 0);
                            }

                            player.getWorld().strikeLightningEffect(player.getLocation());
                            player.getWorld().playSound(player.getLocation(), Sound.ITEM_PICKUP, 1f, 1.6f);
                            player.getWorld().playSound(player.getLocation(), Sound.NOTE_PLING,  1f, 1.8f);

                            CrateOpenGUI.giveRewardSilent(player, activeReward, crate);
                            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                                    "&5[✦] &fYou received: " + activeReward.getName()));
                        }
                    }
                }

                ticks++;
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
                for (ArmorStand stand : rewardStands) {
                    if (stand != null && stand.isValid()) {
                        stand.remove();
                        ACTIVE_STANDS.remove(stand);
                    }
                }
                rewardStands.clear();

                for (int i = currentRewardIndex + 1; i < winningRewards.size(); i++) {
                    CrateOpenGUI.giveRewardSilent(player, winningRewards.get(i), crate);
                }

                boolean doBroadcast = winningRewards.stream().anyMatch(CrateReward::isBroadcast);
                if (doBroadcast) {
                    BroadcastUtil.inlineChannel("CRATES",
                            "&f" + player.getName() + " &7opened an &d&lApex Crate &7and won &d"
                                    + winningRewards.size() + " &7rewards");
                }

                CrateOpenGUI.recordOpen(player, crate, winningRewards);
                ApexCore.getInstance().getCrateManager().awardCrateOpenXp(player);
                ApexCore.getInstance().getCrateManager().removeOpener(player);
            }

        }.runTaskTimer(ApexCore.getInstance(), 0L, 1L);
    }

    private static ArmorStand spawnDisplayStand(Location loc, ItemStack display) {
        ArmorStand stand = loc.getWorld().spawn(loc, ArmorStand.class);
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setSmall(true);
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
        player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&5&l✦ ─────────── APEX CRATE ─────────── ✦"));
        player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "   &7You are receiving &d&l" + rewardCount
                        + " reward" + (rewardCount > 1 ? "s" : "") + "&7!"));
        player.sendMessage("");
    }

    private static class OrbitItem {
        ArmorStand stand;
        double baseRadius, baseHeight, currentAngle, speed;
    }
}
