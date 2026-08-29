package gg.theapex.core.boss;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.BossManager;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Contested Team boss fight. Damage tracked via {@link BossDamageTracker};
 * payouts only on kill via {@link BossRewardService}.
 */
public class BossEvent implements Listener {

    public enum Phase { ONE, TWO, THREE }

    private static final double P2_THRESHOLD = 0.65;
    private static final double P3_THRESHOLD = 0.30;
    private static final double VANILLA_HEALTH_CAP = 2048.0;
    private static final int[] RETARGET_TICKS = {100, 50, 20};
    private static final int[] ABILITY_TICKS = {160, 100, 60};

    private final ApexCore plugin;
    private final BossManager manager;
    private final BossDefinition definition;
    private final Location spawnLoc;
    private final String label;
    private final BossDamageTracker tracker;

    private LivingEntity boss;
    private double maxHealth;
    private double displayedMaxHealth;
    private boolean useVirtualHealth;
    private double virtualHealth;

    private Phase currentPhase = Phase.ONE;
    private boolean alive;
    private boolean ended;
    private boolean bossImmune;
    private boolean enraged;
    private boolean tenPercentWarned;
    private boolean guardsSpawned;

    private int tickCount;
    private int retargetCountdown;
    private int abilityCountdown;
    private int secondAccumulator;

    private final Set<UUID> minions = new HashSet<UUID>();
    private BukkitTask mainTask;
    private BukkitTask timeoutTask;
    private BukkitTask bossBarTask;

    public BossEvent(ApexCore plugin, BossManager manager, BossDefinition definition,
                     Location spawnLoc, String label) {
        this.plugin = plugin;
        this.manager = manager;
        this.definition = definition;
        this.spawnLoc = spawnLoc;
        this.label = label;
        this.maxHealth = definition.getHealth();
        this.displayedMaxHealth = Math.min(this.maxHealth, VANILLA_HEALTH_CAP);
        this.useVirtualHealth = this.maxHealth > VANILLA_HEALTH_CAP;
        this.virtualHealth = this.maxHealth;
        this.tracker = new BossDamageTracker(
                this.maxHealth,
                manager.getEligibilityMinPercent(),
                manager.getEligibilityMinActiveSeconds());
    }

    public void start() {
        alive = true;
        ended = false;
        spawnBossEntity();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        broadcastSpawn();

        mainTask = new BukkitRunnable() {
            @Override public void run() {
                if (!alive || boss == null || boss.isDead()) {
                    endFromDeath();
                    cancel();
                    return;
                }
                tickCount++;
                tick();
            }
        }.runTaskTimer(plugin, 10L, 1L);

        final int timeout = definition.getTimeoutSeconds();
        timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override public void run() {
                if (alive) forceEnd("Timed out after " + (timeout / 60) + " minutes.");
            }
        }, 20L * timeout);

        bossBarTask = new BukkitRunnable() {
            @Override public void run() {
                if (!alive) { cancel(); return; }
                String bar = buildBossBar();
                for (Player p : getNearbyPlayers(definition.getZoneRadius() * 2.0)) {
                    TitleUtils.sendActionBar(p, bar);
                }
            }
        }.runTaskTimer(plugin, 40L, 40L);
    }

    private void spawnBossEntity() {
        EntityType type = definition.getEntityType();
        if (type == EntityType.ZOMBIE) {
            Zombie z = (Zombie) spawnLoc.getWorld().spawnEntity(spawnLoc, EntityType.ZOMBIE);
            applyBossBase(z);
            z.setBaby(false);
            equipFullDiamond(z.getEquipment(), false);
            z.getEquipment().setItemInHand(enchantedSword());
            z.getEquipment().setItemInHandDropChance(0);
            z.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 0, false, false));
            z.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, false, false));
            boss = z;
        } else if (type == EntityType.SKELETON || definition.isWitherSkeleton()) {
            Skeleton sk = (Skeleton) spawnLoc.getWorld().spawnEntity(spawnLoc, EntityType.SKELETON);
            applyBossBase(sk);
            if (definition.isWitherSkeleton()) {
                sk.setSkeletonType(Skeleton.SkeletonType.WITHER);
            }
            // Wither skull (SKULL_ITEM data 1) + diamond body
            sk.getEquipment().setHelmet(new ItemStack(Material.SKULL_ITEM, 1, (short) 1));
            sk.getEquipment().setChestplate(enchantedArmor(Material.DIAMOND_CHESTPLATE));
            sk.getEquipment().setLeggings(enchantedArmor(Material.DIAMOND_LEGGINGS));
            sk.getEquipment().setBoots(enchantedArmor(Material.DIAMOND_BOOTS));
            zeroArmorDrops(sk.getEquipment());
            sk.getEquipment().setItemInHand(enchantedSword());
            sk.getEquipment().setItemInHandDropChance(0);
            sk.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, false, false));
            boss = sk;
        } else {
            IronGolem g = (IronGolem) spawnLoc.getWorld().spawnEntity(spawnLoc, EntityType.IRON_GOLEM);
            applyBossBase(g);
            // No Slow — Colossus should feel like a war machine, not a village golem
            g.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, false, false));
            boss = g;
        }
        playSpawnSting();
    }

    private void applyBossBase(LivingEntity entity) {
        entity.setMaxHealth(displayedMaxHealth);
        entity.setHealth(displayedMaxHealth);
        entity.setCustomName(bossNametag());
        entity.setCustomNameVisible(true);
        entity.setRemoveWhenFarAway(false);
    }

    private void playSpawnSting() {
        if (spawnLoc.getWorld() == null) return;
        spawnLoc.getWorld().strikeLightningEffect(spawnLoc);
        Sound sound = definition.isWitherSkeleton() || definition.getEntityType() == EntityType.SKELETON
                ? Sound.WITHER_SPAWN
                : Sound.IRONGOLEM_HIT;
        spawnLoc.getWorld().playSound(spawnLoc, sound, 1.2f, 0.8f);
    }

    private void equipFullDiamond(EntityEquipment eq, boolean witherSkull) {
        if (witherSkull) {
            eq.setHelmet(new ItemStack(Material.SKULL_ITEM, 1, (short) 1));
        } else {
            eq.setHelmet(enchantedArmor(Material.DIAMOND_HELMET));
        }
        eq.setChestplate(enchantedArmor(Material.DIAMOND_CHESTPLATE));
        eq.setLeggings(enchantedArmor(Material.DIAMOND_LEGGINGS));
        eq.setBoots(enchantedArmor(Material.DIAMOND_BOOTS));
        zeroArmorDrops(eq);
    }

    private void zeroArmorDrops(EntityEquipment eq) {
        eq.setHelmetDropChance(0);
        eq.setChestplateDropChance(0);
        eq.setLeggingsDropChance(0);
        eq.setBootsDropChance(0);
    }

    private static ItemStack enchantedArmor(Material mat) {
        ItemStack item = new ItemStack(mat);
        item.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 4);
        item.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        return item;
    }

    private static ItemStack enchantedSword() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 5);
        sword.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        return sword;
    }

    private void tick() {
        Phase phase = computePhase();
        if (definition.isAbilityPhases() && phase != currentPhase) {
            transitionPhase(phase);
        }

        int idx = phaseIndex();
        retargetCountdown--;
        if (retargetCountdown <= 0) {
            retargetCountdown = RETARGET_TICKS[idx] + ThreadLocalRandom.current().nextInt(20) - 10;
            retargetNearest();
        }

        double radius = definition.getZoneRadius();
        if (boss.getLocation().distance(spawnLoc) > radius) {
            boss.teleport(spawnLoc);
            alertNearby(barBoss("&7Returned to arena"), radius * 1.5);
        }

        abilityCountdown--;
        if (abilityCountdown <= 0) {
            abilityCountdown = ABILITY_TICKS[idx] + ThreadLocalRandom.current().nextInt(20) - 10;
            dispatchAbility();
        }

        secondAccumulator++;
        if (secondAccumulator >= 20) {
            secondAccumulator = 0;
            tracker.tickActiveNear(getNearbyPlayers(radius));
        }

        // One-shot phase hooks
        double hp = healthPct();
        if (definition.isAbilityGuards() && !guardsSpawned && hp <= 0.65) {
            guardsSpawned = true;
            doSummonGuards();
        }
        if (definition.isAbilityEnrage() && !enraged && hp <= 0.30) {
            doEnrage();
        }
        if (definition.getRarity() == BossRarity.APEX && !tenPercentWarned && hp <= 0.10) {
            tenPercentWarned = true;
            ApexTheme.announceBossCritical(definition.getPlainName());
            for (Player p : Bukkit.getOnlinePlayers()) {
                TitleUtils.sendTitle(p, cc("&c&l10%"),
                        cc("&7" + definition.getPlainName() + " enraged"), 5, 40, 10);
            }
        }

        // Short shield windows for Sentinel
        if (definition.isAbilityShield() && tickCount % 400 == 200) {
            bossImmune = true;
            alertNearby(barBoss("&5Shield (20s)"), radius);
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override public void run() {
                    bossImmune = false;
                    if (alive) alertNearby(barBoss("&5Shield down"), definition.getZoneRadius());
                }
            }, 20L * 8);
        }
    }

    private void dispatchAbility() {
        List<Player> near = getNearbyPlayers(definition.getZoneRadius());
        if (near.isEmpty()) return;
        int roll = ThreadLocalRandom.current().nextInt(100);

        // Kit by boss type — pressure gear / space, not one-shots
        if (definition.isWitherSkeleton() || definition.getEntityType() == EntityType.SKELETON) {
            dispatchEndWarden(near, roll);
        } else if (definition.getEntityType() == EntityType.ZOMBIE) {
            dispatchWarzoneWarden(near, roll);
        } else {
            dispatchForgeColossus(near, roll);
        }
    }

    /** End Warden — webs + fire arrows + chip. Wear kits, force pearls. */
    private void dispatchEndWarden(List<Player> near, int roll) {
        if (roll < 40) {
            doWebBomb(near);
        } else if (roll < 75) {
            doFireArrowVolley(near);
        } else if (definition.isAbilityHazard() && roll < 90) {
            doAshRain(near);
        } else if (definition.isAbilitySlam()) {
            doSlam(near, 2.0, 8);
        } else {
            doFireArrowVolley(near);
        }
    }

    /** Warzone Warden — mini-zombie waves + slam. Clutter the pad. */
    private void dispatchWarzoneWarden(List<Player> near, int roll) {
        if (roll < 45) {
            doMiniZombieWave();
        } else if (definition.isAbilityRage() && roll < 65) {
            doRage();
        } else if (definition.isAbilitySlam() && roll < 90) {
            doSlam(near, 2.5, 10);
        } else {
            doMiniZombieWave();
        }
    }

    /** Forge Colossus — slam / pull / shield pressure. Knock teams into each other. */
    private void dispatchForgeColossus(List<Player> near, int roll) {
        if (definition.isAbilitySlam() && roll < 40) {
            doSlam(near, 3.0, 14);
        } else if (definition.isAbilityPull() && roll < 70) {
            doPull(near);
        } else if (definition.isAbilityLightning() && roll < 90) {
            doForgeSpark(near);
        } else if (definition.isAbilitySlam()) {
            doSlam(near, 3.0, 14);
        } else {
            doPull(near);
        }
    }

    private void doSlam(List<Player> targets) {
        doSlam(targets, 2.5, 10);
    }

    private void doSlam(List<Player> targets, double damage, int armorChip) {
        alertNearby(barBoss("&cSlam!"), definition.getZoneRadius());
        Location center = boss.getLocation();
        spawnRingParticles(center, 4.0, 16);
        for (Player p : targets) {
            if (p.getLocation().distanceSquared(center) > 36) continue;
            p.damage(damage, boss);
            chipArmor(p, armorChip);
            Vector kb = p.getLocation().toVector().subtract(center.toVector());
            if (kb.lengthSquared() < 0.01) kb = new Vector(0.1, 0, 0);
            kb = kb.normalize().multiply(1.1);
            kb.setY(0.45);
            p.setVelocity(kb);
        }
    }

    private void doLightning(List<Player> targets) {
        doForgeSpark(targets);
    }

    private void doForgeSpark(List<Player> targets) {
        Player t = targets.get(ThreadLocalRandom.current().nextInt(targets.size()));
        t.getWorld().strikeLightningEffect(t.getLocation());
        t.damage(2.0, boss);
        chipArmor(t, 12);
        TitleUtils.sendActionBar(t, barBoss("&eForge spark"));
    }

    private void doPull(List<Player> targets) {
        Location center = boss.getLocation();
        alertNearby(barBoss("&5Pull"), definition.getZoneRadius());
        for (Player p : targets) {
            Vector pull = center.toVector().subtract(p.getLocation().toVector());
            if (pull.lengthSquared() < 0.01) continue;
            pull = pull.normalize().multiply(0.9);
            pull.setY(0.25);
            p.setVelocity(pull);
            chipArmor(p, 4);
        }
    }

    private void doHazard(List<Player> targets) {
        doAshRain(targets);
    }

    private void doAshRain(List<Player> targets) {
        alertNearby(barBoss("&6Ash rain"), definition.getZoneRadius());
        for (Player p : targets) {
            if (!ThreadLocalRandom.current().nextBoolean()) continue;
            p.getWorld().strikeLightningEffect(p.getLocation());
            p.damage(1.5, boss);
            chipArmor(p, 8);
            p.setFireTicks(Math.max(p.getFireTicks(), 40));
        }
    }

    private void doRage() {
        alertNearby(barBoss("&cRage (5s)"), definition.getZoneRadius());
        // Speed only — no Strength. Gear should hold; pressure comes from swarm/webs.
        boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 5, 1, false, false));
    }

    private void doWebBomb(List<Player> targets) {
        alertNearby(barBoss("&7Web bomb"), definition.getZoneRadius());
        int placed = 0;
        for (Player p : targets) {
            if (placed >= 5) break;
            if (ThreadLocalRandom.current().nextInt(3) == 0) continue;
            Location at = p.getLocation().getBlock().getLocation();
            if (plugin.getCombatWebManager() != null) {
                Set<Location> webs = plugin.getCombatWebManager().placeWebFloor(at, 3, false);
                if (!webs.isEmpty()) {
                    plugin.getCombatWebManager().scheduleWebRemoval(webs, 20L * 8);
                    placed++;
                    chipArmor(p, 6);
                }
            } else {
                placeFallbackWeb(at);
                placed++;
            }
        }
        // Always drop a patch on the boss pad too
        if (plugin.getCombatWebManager() != null) {
            Set<Location> pad = plugin.getCombatWebManager().placeWebFloor(spawnLoc, 3, false);
            plugin.getCombatWebManager().scheduleWebRemoval(pad, 20L * 8);
        }
    }

    private void placeFallbackWeb(Location at) {
        if (at == null || at.getWorld() == null) return;
        org.bukkit.block.Block b = at.getBlock();
        if (b.getType() == Material.AIR || b.getType() == Material.LONG_GRASS) {
            b.setType(Material.WEB);
            final Location clear = at.clone();
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override public void run() {
                    if (clear.getBlock().getType() == Material.WEB) {
                        clear.getBlock().setType(Material.AIR);
                    }
                }
            }, 20L * 8);
        }
    }

    private void doFireArrowVolley(List<Player> targets) {
        alertNearby(barBoss("&cFire arrows"), definition.getZoneRadius());
        Location from = boss.getEyeLocation();
        int shots = Math.min(4, targets.size());
        for (int i = 0; i < shots; i++) {
            Player t = targets.get(ThreadLocalRandom.current().nextInt(targets.size()));
            Vector dir = t.getEyeLocation().toVector().subtract(from.toVector());
            if (dir.lengthSquared() < 0.01) continue;
            dir = dir.normalize();
            Arrow arrow = from.getWorld().spawnArrow(from, dir, 1.4f, 4.0f);
            arrow.setShooter(boss);
            arrow.setFireTicks(100);
            arrow.setBounce(false);
            chipArmor(t, 5);
        }
    }

    private void doMiniZombieWave() {
        alertNearby(barBoss("&aMini swarm"), definition.getZoneRadius());
        int spawn = 4 + ThreadLocalRandom.current().nextInt(3);
        for (int i = 0; i < spawn && minions.size() < 12; i++) {
            Location at = spawnLoc.clone().add(
                    ThreadLocalRandom.current().nextDouble() * 6 - 3, 0,
                    ThreadLocalRandom.current().nextDouble() * 6 - 3);
            Zombie z = (Zombie) at.getWorld().spawnEntity(at, EntityType.ZOMBIE);
            z.setCustomName(cc("&7Mini Warden"));
            z.setCustomNameVisible(true);
            z.setRemoveWhenFarAway(false);
            z.setBaby(true);
            z.setMaxHealth(16);
            z.setHealth(16);
            z.getEquipment().clear();
            minions.add(z.getUniqueId());
            Player prey = closestPlayer(getNearbyPlayers(definition.getZoneRadius()));
            if (prey != null) z.setTarget(prey);
        }
    }

    private void doSummonGuards() {
        alertNearby(barBoss("&eGuards incoming"), definition.getZoneRadius());
        for (int i = 0; i < 3 && minions.size() < 12; i++) {
            Location at = spawnLoc.clone().add(
                    ThreadLocalRandom.current().nextDouble() * 4 - 2, 0,
                    ThreadLocalRandom.current().nextDouble() * 4 - 2);
            Zombie z = (Zombie) at.getWorld().spawnEntity(at, EntityType.ZOMBIE);
            z.setCustomName(cc("&7Warden Guard"));
            z.setCustomNameVisible(true);
            z.setRemoveWhenFarAway(false);
            z.setBaby(false);
            z.setMaxHealth(40);
            z.setHealth(40);
            minions.add(z.getUniqueId());
        }
    }

    private void doEnrage() {
        enraged = true;
        alertNearby(barBoss("&c&lENRAGE"), definition.getZoneRadius() * 1.5);
        // Faster abilities / movement — not Strength
        boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 1, false, false));
        abilityCountdown = Math.min(abilityCountdown, 30);
        ApexTheme.announceBossEnraged(definition.getPlainName());
    }

    /** Chip armor durability without deleting pieces. Low Prot feels it; P4 survives. */
    private void chipArmor(Player player, int amount) {
        if (player == null || amount <= 0) return;
        ItemStack[] armor = player.getInventory().getArmorContents();
        if (armor == null) return;
        boolean changed = false;
        for (int i = 0; i < armor.length; i++) {
            ItemStack piece = armor[i];
            if (piece == null || piece.getType() == Material.AIR) continue;
            short max = piece.getType().getMaxDurability();
            if (max <= 0) continue;
            int chip = amount + ThreadLocalRandom.current().nextInt(3);
            int next = piece.getDurability() + chip;
            if (next >= max) next = max - 1;
            if (next != piece.getDurability()) {
                piece.setDurability((short) next);
                changed = true;
            }
        }
        if (changed) {
            player.getInventory().setArmorContents(armor);
            player.updateInventory();
        }
    }

    private Phase computePhase() {
        if (!definition.isAbilityPhases()) return Phase.ONE;
        double hp = healthPct();
        if (hp <= P3_THRESHOLD) return Phase.THREE;
        if (hp <= P2_THRESHOLD) return Phase.TWO;
        return Phase.ONE;
    }

    private int phaseIndex() {
        switch (currentPhase) {
            case THREE: return 2;
            case TWO: return 1;
            default: return 0;
        }
    }

    private void transitionPhase(Phase newPhase) {
        currentPhase = newPhase;
        if (boss != null) boss.setCustomName(bossNametag());
        String phaseLabel = "Phase " + (newPhase.ordinal() + 1);
        ApexTheme.announceBossPhase(definition.getPlainName(), newPhase.name());
        for (Player p : getNearbyPlayers(definition.getZoneRadius() * 2)) {
            TitleUtils.sendTitle(p, cc(definition.getRarity().colorTag + "&l" + definition.getPlainName()),
                    cc("&7" + phaseLabel), 5, 30, 10);
        }
    }

    // ── Damage ────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossShieldCheck(EntityDamageByEntityEvent e) {
        if (!alive || boss == null || !e.getEntity().equals(boss)) return;
        if (bossImmune) {
            e.setCancelled(true);
            return;
        }
        if (minions.contains(e.getDamager().getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        if (useVirtualHealth) {
            e.setCancelled(true);
            Player attacker = resolveAttacker(e.getDamager());
            applyVirtualDamage(e.getFinalDamage(), attacker);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossGenericDamage(EntityDamageEvent e) {
        if (!useVirtualHealth || !alive || boss == null || !e.getEntity().equals(boss)) return;
        if (e instanceof EntityDamageByEntityEvent) return;
        e.setCancelled(true);
        // Environmental — do not credit players
        applyVirtualDamage(e.getDamage(), null);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossDamage(EntityDamageByEntityEvent e) {
        if (!alive || boss == null || !e.getEntity().equals(boss)) return;
        if (useVirtualHealth) return;
        Player attacker = resolveAttacker(e.getDamager());
        if (attacker == null) return;
        double dmg = Math.min(e.getFinalDamage(), boss.getHealth());
        tracker.addDamage(attacker.getUniqueId(), dmg);
        creditBossQuestDamage(attacker, dmg);

        if (enraged) {
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override public void run() {
                    if (boss != null && !boss.isDead()) boss.setVelocity(new Vector(0, 0, 0));
                }
            }, 1L);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossAttackPlayer(EntityDamageByEntityEvent e) {
        if (!alive || boss == null) return;
        if (!(e.getEntity() instanceof Player) || !e.getDamager().equals(boss)) return;
        if (enraged) {
            e.setDamage(e.getDamage() * 1.1);
            if (e.getEntity() instanceof Player) {
                chipArmor((Player) e.getEntity(), 6);
            }
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent e) {
        if (!alive || boss == null || !e.getEntity().equals(boss)) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        endFromDeath();
    }

    @EventHandler
    public void onMinionDeath(EntityDeathEvent e) {
        if (!alive || e.getEntity() == null) return;
        if (!minions.remove(e.getEntity().getUniqueId())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        // damage retained
    }

    private void applyVirtualDamage(double rawDamage, Player attacker) {
        if (bossImmune || ended || !alive) return;
        double dmg = Math.max(0, rawDamage);
        if (attacker != null) {
            double applied = Math.min(dmg, virtualHealth);
            tracker.addDamage(attacker.getUniqueId(), applied);
            creditBossQuestDamage(attacker, applied);
        }
        virtualHealth = Math.max(0, virtualHealth - dmg);
        double visual = Math.max(1.0, (virtualHealth / maxHealth) * displayedMaxHealth);
        boss.setHealth(Math.min(boss.getMaxHealth(), visual));
        if (virtualHealth <= 0) {
            boss.setHealth(0);
        }
    }

    private synchronized void endFromDeath() {
        if (ended) return;
        ended = true;
        alive = false;
        cleanup(boss != null && !boss.isDead());
        manager.getRewardService().payout(definition, tracker, "killed");
        manager.onEventEnd();
    }

    public void forceEnd(String reason) {
        if (ended) return;
        ended = true;
        alive = false;
        cleanup(true);
        ApexTheme.announceBossEnded(definition.getPlainName(), reason);
        plugin.getLogger().info("[Boss] Force end: " + reason + " boss=" + definition.getId());
        manager.onEventEnd();
    }

    private void cleanup(boolean killBoss) {
        if (mainTask != null) { mainTask.cancel(); mainTask = null; }
        if (timeoutTask != null) { timeoutTask.cancel(); timeoutTask = null; }
        if (bossBarTask != null) { bossBarTask.cancel(); bossBarTask = null; }
        for (UUID uid : minions) {
            Entity e = getEntityByUUID(uid);
            if (e != null && !e.isDead()) e.remove();
        }
        minions.clear();
        if (killBoss && boss != null && !boss.isDead()) boss.remove();
        HandlerList.unregisterAll(this);
    }

    private void broadcastSpawn() {
        ApexTheme.announceBossStart(definition.getPlainName());
    }

    public String buildBossBar() {
        int pct = getBossHpPercentRounded();
        String state;
        if (enraged) state = "&cEnraged";
        else if (bossImmune) state = "&5Shield";
        else state = "&ePhase " + (currentPhase.ordinal() + 1);
        return ApexTheme.barBoss("&f" + pct + "% &7(" + state + "&7)");
    }

    public String getScoreboardLine() {
        String top = topTeamShort();
        return getBossHpPercentRounded() + "%" + (top != null ? "|" + top : "|Fight");
    }

    private String topTeamShort() {
        java.util.Map<String, Double> teams = tracker.eligibleTeamDamage(new BossDamageTracker.ClanResolver() {
            @Override public String resolveClanId(UUID playerId) {
                if (plugin.getClanManager() == null) return null;
                gg.theapex.core.data.Clan c = plugin.getClanManager().getClanByPlayer(playerId);
                return c != null ? c.getName() : null;
            }
        });
        String best = null;
        double bestD = 0;
        for (java.util.Map.Entry<String, Double> e : teams.entrySet()) {
            if (e.getValue() > bestD) {
                bestD = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    public boolean isAlive() { return alive && boss != null && !boss.isDead(); }
    public Phase getPhase() { return currentPhase; }
    public LivingEntity getBoss() { return boss; }
    public BossDefinition getDefinition() { return definition; }
    public BossDamageTracker getTracker() { return tracker; }

    public int getBossHpPercentRounded() {
        return (int) Math.max(0, Math.round(healthPct() * 100.0));
    }

    public boolean isInsideZone(Location loc) {
        if (loc == null || spawnLoc.getWorld() == null) return false;
        if (!spawnLoc.getWorld().equals(loc.getWorld())) return false;
        double r = definition.getZoneRadius();
        return spawnLoc.distanceSquared(loc) <= r * r;
    }

    public String getPlayerStatusLine(Player player) {
        if (player == null) return "";
        double dmg = tracker.getDamage(player.getUniqueId());
        double pct = (dmg / Math.max(1.0, maxHealth)) * 100.0;
        return ChatUtil.color("&7Your dmg: &f" + String.format("%.0f", dmg)
                + " &8(&f" + String.format("%.1f", pct) + "%&8)"
                + ApexTypography.SEP_META + "&7"
                + tracker.eligibilityHint(player.getUniqueId()));
    }

    private void retargetNearest() {
        Player t = closestPlayer(getNearbyPlayers(definition.getZoneRadius()));
        if (t != null && boss instanceof org.bukkit.entity.Creature) {
            ((org.bukkit.entity.Creature) boss).setTarget(t);
        }
    }

    /** Nametag = rarity-colored name only. Phase lives on the action bar. */
    private String bossNametag() {
        return ChatUtil.color(definition.getRarity().colorTag + "&l" + definition.getPlainName());
    }

    private String barBoss(String detail) {
        return ApexTheme.barBoss(detail);
    }

    private List<Player> getNearbyPlayers(double radius) {
        List<Player> out = new ArrayList<Player>();
        if (boss == null) return out;
        double r2 = radius * radius;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getWorld().equals(boss.getWorld())) continue;
            if (p.getLocation().distanceSquared(boss.getLocation()) <= r2) out.add(p);
        }
        return out;
    }

    private Player closestPlayer(List<Player> players) {
        Player best = null;
        double bestD = Double.MAX_VALUE;
        for (Player p : players) {
            double d = p.getLocation().distanceSquared(boss.getLocation());
            if (d < bestD) { bestD = d; best = p; }
        }
        return best;
    }

    private Player resolveAttacker(Entity damager) {
        if (damager instanceof Player) return (Player) damager;
        if (damager instanceof Projectile) {
            Projectile proj = (Projectile) damager;
            if (proj.getShooter() instanceof Player) return (Player) proj.getShooter();
        }
        return null;
    }

    private Entity getEntityByUUID(UUID uid) {
        for (Entity e : spawnLoc.getWorld().getEntities()) {
            if (e.getUniqueId().equals(uid)) return e;
        }
        return null;
    }

    private void spawnRingParticles(Location center, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double a = (Math.PI * 2 * i) / points;
            Location at = center.clone().add(Math.cos(a) * radius, 0.2, Math.sin(a) * radius);
            center.getWorld().playEffect(at, Effect.CRIT, 0);
        }
    }

    private void alertNearby(String msg, double radius) {
        for (Player p : getNearbyPlayers(radius)) TitleUtils.sendActionBar(p, msg);
    }

    private double currentHealth() {
        return useVirtualHealth ? virtualHealth : (boss != null ? boss.getHealth() : 0);
    }

    private double healthPct() {
        return currentHealth() / Math.max(1.0, maxHealth);
    }

    private void creditBossQuestDamage(Player attacker, double damage) {
        if (attacker == null || plugin.getCompetitiveQuestManager() == null) return;
        int hearts = (int) Math.max(1, Math.ceil(damage / 2.0));
        plugin.getCompetitiveQuestManager().addProgress(
                attacker, gg.theapex.core.quests.QuestType.DEAL_BOSS_DAMAGE, hearts);
    }

    private static String cc(String s) { return ChatUtil.color(s); }
}
