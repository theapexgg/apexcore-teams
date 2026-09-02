package gg.theapex.core.listeners;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.events.OITCEvent;
import gg.theapex.core.events.RelicEvent;
import gg.theapex.core.events.HungerGamesEvent;
import gg.theapex.core.managers.CombatManager;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.CustomEnchantUtil;
import gg.theapex.core.utils.DamageUtil;
import gg.theapex.core.utils.TitleUtils;
import net.minecraft.server.v1_8_R3.EntityLightning;
import net.minecraft.server.v1_8_R3.PacketPlayOutSpawnEntityWeather;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class CombatEnchantListener implements Listener {

    private final ApexCore plugin;

    // key = playerUUID + enchantKey, value = expiry timestamp
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();

    // Combo tracker per attacker
    private final Map<UUID, ComboTracker> combos = new ConcurrentHashMap<>();

    private double pvpMeleeDamageMultiplier = 1.00D;
    private double maxCombinedOffensePercent = 6.0D;
    private int weaponDamageCapPercent = 5;
    private double offenseSetInsulationEffectiveness = 0.5D;
    private double maxTotalCustomDrPercent = 10.0D;
    private int drSetMaxWeaponBonusPercent = 3;
    private double plasmaProcChanceBase = 0.02D;
    private double plasmaProcChancePerLevel = 0.01D;
    private double plasmaBonusDamageLevel1 = 0.5D;
    private double plasmaBonusDamageLevel2 = 0.75D;
    private long plasmaCooldownMs = 8000L;
    private double lifeLeechProcChanceBase = 0.025D;
    private double lifeLeechProcChancePerLevel = 0.01D;
    private double lifeLeechDrainLevel1 = 0.3D;
    private double lifeLeechDrainLevel2 = 0.5D;
    private long lifeLeechCooldownMs = 4000L;
    private double poisonProcChanceBase = 0.06D;
    private double poisonProcChancePerLevel = 0.015D;
    private int poisonDurationTicksPerLevel = 15;
    private long poisonCooldownMs = 6000L;
    private double witherProcChanceBase = 0.04D;
    private double witherProcChancePerLevel = 0.01D;
    private int witherDurationTicksPerLevel = 12;
    private long witherCooldownMs = 6000L;
    private double thunderProcChanceBase = 0.025D;
    private double thunderProcChancePerLevel = 0.01D;
    private int thunderSlowTicksPerLevel = 15;
    private long thunderCooldownMs = 10000L;
    private double repulseProcChanceBase = 0.06D;
    private double repulseProcChancePerLevel = 0.015D;
    private double repulseKnockbackBase = 1.0D;
    private double repulseKnockbackPerLevel = 0.12D;
    private double repulseKnockbackY = 0.3D;
    private long repulseCooldownMs = 10000L;
    private double insulationMaxPercent = 4.0D;
    private double insulationFullSetMultiplier = 1.10D;

    private double crippleProcChanceBase = 0.08D;
    private double crippleProcChancePerLevel = 0.03D;
    private long crippleCooldownMs = 4000L;
    private double webProcChanceBase = 0.05D;
    private double webProcChancePerLevel = 0.025D;
    private long webCooldownMs = 10000L;
    private double explosiveProcChanceBase = 0.06D;
    private double explosiveProcChancePerLevel = 0.02D;
    private long explosiveCooldownMs = 3000L;
    private double multiCatchProcChanceBase = 0.12D;
    private double multiCatchProcChancePerLevel = 0.05D;

    private int comboWindowMs = 2500;
    private int comboStartHits = 3;
    private double comboBonusPerLevel = 0.12;
    private double comboMaxBonusPerLevel = 0.6;
    // Snapshot bow used for each projectile so enchants remain accurate
    // even if shooter swaps hotbar item before arrow lands.
    private final Map<UUID, ItemStack> projectileBowSnapshot = new ConcurrentHashMap<>();
    private final Set<UUID> combatDebugPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, ProfilerSession> profilerSessions = new ConcurrentHashMap<>();

    public static final int PROFILER_RADIUS_DEFAULT = 48;
    public static final int PROFILER_RADIUS_MIN = 8;
    public static final int PROFILER_RADIUS_MAX = 128;

    private static class ComboTracker {
        UUID target;
        int hits;
        long lastHit;
        ComboTracker(UUID target, long time) {
            this.target  = target;
            this.hits    = 1;
            this.lastHit = time;
        }
    }

    public CombatEnchantListener(ApexCore plugin) {
        this.plugin = plugin;
        reloadCombatBalanceSettings();
        // Purge expired cooldowns / idle combo streaks / stale bow snapshots
        new BukkitRunnable() {
            @Override public void run() {
                long now = System.currentTimeMillis();
                cooldowns.entrySet().removeIf(e -> e.getValue() < now);
                combos.entrySet().removeIf(e -> now - e.getValue().lastHit > comboWindowMs * 2L);
            }
        }.runTaskTimerAsynchronously(plugin, 1200L, 1200L);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // MAIN COMBAT EVENT
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombat(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;

        Player victim   = (Player) e.getEntity();
        Player attacker = null;
        boolean isBow   = false;

        if (e.getDamager() instanceof Player) {
            attacker = (Player) e.getDamager();
        } else if (e.getDamager() instanceof Arrow) {
            Arrow arrow = (Arrow) e.getDamager();
            if (arrow.getShooter() instanceof Player) {
                attacker = (Player) arrow.getShooter();
                isBow    = true;
            }
        }

        if (attacker == null || attacker.equals(victim)) return;
        if (plugin.getEventManager() != null
                && plugin.getEventManager().isEventRunning()
                && plugin.getEventManager().getCurrentEvent() != null
                && (plugin.getEventManager().getCurrentEvent() instanceof OITCEvent
                || plugin.getEventManager().getCurrentEvent() instanceof RelicEvent
                || plugin.getEventManager().getCurrentEvent() instanceof HungerGamesEvent)
                && (plugin.getEventManager().isPlayerInEvent(attacker)
                || plugin.getEventManager().isPlayerInEvent(victim))) {
            return;
        }

        final boolean tournamentNeutralized = isTournamentNeutralized(attacker, victim);
        double finalDamage = e.getDamage();
        double vanillaBaseDamage = finalDamage;
        int weaponDamageBonus = 0;
        double lifeLeechDrain = 0.0D;

        // ═══════════════════════════════════════════════════════════════════
        // MELEE ENCHANTS (skip when fist — armor CEs still run below)
        // ═══════════════════════════════════════════════════════════════════
        if (!isBow) {
            ItemStack weapon = attacker.getItemInHand();
            if (weapon != null && weapon.getType() != Material.AIR) {

            weaponDamageBonus = getWeaponDamageBonus(weapon);
            if (!tournamentNeutralized && isDefenseLaneSet(attacker)) {
                weaponDamageBonus = Math.min(weaponDamageBonus, drSetMaxWeaponBonusPercent);
            }
            if (weaponDamageBonus > 0) {
                finalDamage *= (1.0 + weaponDamageBonus / 100.0D);
            }

            // ── LIFE LEECH (siphon from target — no self-heal) ──────────────
            int leech = getEnchantLevel(weapon, ApexEnchant.LIFE_LEECH);
            if (leech > 0 && !onCooldown(attacker, "leech")) {
                double chance = lifeLeechProcChanceBase + leech * lifeLeechProcChancePerLevel;
                if (roll(chance)) {
                    lifeLeechDrain = leech == 1 ? lifeLeechDrainLevel1 : lifeLeechDrainLevel2;
                    attacker.playSound(attacker.getLocation(), Sound.WITHER_HURT, 0.45f, 1.8f);
                    victim.getWorld().spigot().playEffect(
                            victim.getLocation().add(0, 1.0, 0),
                            Effect.CRIT, 0, 0, 0.3f, 0.4f, 0.3f, 0.05f, 12, 30);
                    setCooldown(attacker, "leech", lifeLeechCooldownMs);
                    notifyEnchantProc(attacker, "&6Used Life Leech");
                }
            }

            // ── PLASMA (armor-respecting bonus on this hit — no Prot skip) ──
            int plasma = getEnchantLevel(weapon, ApexEnchant.PLASMA);
            if (plasma > 0 && !onCooldown(victim, "plasma")) {
                double chance = plasmaProcChanceBase + plasma * plasmaProcChancePerLevel;
                if (roll(chance)) {
                    double bonus = plasma == 1 ? plasmaBonusDamageLevel1 : plasmaBonusDamageLevel2;
                    finalDamage += bonus;
                    victim.getWorld().spigot().playEffect(
                            victim.getLocation().add(0, 1.2, 0),
                            Effect.WITCH_MAGIC, 0, 0, 0.4f, 0.4f, 0.4f, 0.1f, 20, 30);
                    victim.getWorld().playSound(victim.getLocation(), Sound.FIZZ, 0.7f, 0.4f);
                    setCooldown(victim, "plasma", plasmaCooldownMs);
                    notifyEnchantProc(attacker, "&6Used Plasma");
                }
            }

            // ── POISON ─────────────────────────────────────────────────────
            // Chance: 18%/21%/24% | Duration: T1=20t(1s), T2=40t(2s), T3=60t(3s)
            // Cooldown on VICTIM: 5000ms — prevents perma-poison
            int poison = getEnchantLevel(weapon, ApexEnchant.POISON);
            if (poison > 0 && !onCooldown(victim, "poison")) {
                double chance = poisonProcChanceBase + poison * poisonProcChancePerLevel;
                if (roll(chance)) {
                    int ticks = poison * poisonDurationTicksPerLevel;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, ticks, 1, true));
                    setCooldown(victim, "poison", poisonCooldownMs);
                    notifyEnchantProc(attacker, "&6Used Poison");
                }
            }

            // ── WITHER ─────────────────────────────────────────────────────
            int wither = getEnchantLevel(weapon, ApexEnchant.WITHER);
            if (wither > 0 && !onCooldown(victim, "wither")) {
                double chance = witherProcChanceBase + wither * witherProcChancePerLevel;
                if (roll(chance)) {
                    int ticks = wither * witherDurationTicksPerLevel;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, ticks, 1, true));
                    setCooldown(victim, "wither", witherCooldownMs);
                    notifyEnchantProc(attacker, "&6Used Wither");
                }
            }

            // ── THUNDERSTRIKE (FX + brief Slow — no Blind) ─────────────────
            int thunder = getEnchantLevel(weapon, ApexEnchant.THUNDERSTRIKE);

            if (thunder > 0 && !onCooldown(victim, "thunder")) {
                double chance = thunderProcChanceBase + thunder * thunderProcChancePerLevel;
                if (roll(chance)) {
                    fakeLightning(victim.getLocation());
                    int slowTicks = thunder * thunderSlowTicksPerLevel;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, slowTicks, 0, true));
                    setCooldown(victim, "thunder", thunderCooldownMs);
                    notifyEnchantProc(attacker, "&6Used Thunderstrike");
                }
            }

            // ── COMBO ───────────────────────────────────────────────────────
            // Consecutive hits vs same target within combo.window-ms (config.yml).
            int comboLevel = getEnchantLevel(weapon, ApexEnchant.COMBO);
            if (comboLevel > 0) {
                UUID attackerUUID = attacker.getUniqueId();
                UUID victimUUID   = victim.getUniqueId();
                long now = System.currentTimeMillis();
                final double[] bonusOut = {0};
                final int[] hitsOut = {0};

                combos.compute(attackerUUID, (id, existing) -> {
                    ComboTracker tracker;
                    if (existing == null || !existing.target.equals(victimUUID)
                            || now - existing.lastHit > comboWindowMs) {
                        tracker = new ComboTracker(victimUUID, now);
                    } else {
                        existing.hits++;
                        existing.lastHit = now;
                        tracker = existing;
                    }
                    if (tracker.hits >= comboStartHits) {
                        double bonusPerHit = comboLevel * comboBonusPerLevel;
                        double maxBonus = comboLevel * comboMaxBonusPerLevel;
                        bonusOut[0] = Math.min(
                                (tracker.hits - (comboStartHits - 1)) * bonusPerHit,
                                maxBonus);
                        hitsOut[0] = tracker.hits;
                    }
                    return tracker;
                });

                if (bonusOut[0] > 0) {
                    finalDamage += bonusOut[0];
                    notifyEnchantProc(attacker, "&6Combo &8x" + hitsOut[0]
                            + " &e+" + String.format("%.1f", bonusOut[0]));
                }
            }
            } // end weapon != AIR
        }

        // ═══════════════════════════════════════════════════════════════════
        // BOW ENCHANTS
        // ═══════════════════════════════════════════════════════════════════
        if (isBow) {
            ItemStack bow = null;
            if (e.getDamager() instanceof Arrow) {
                Arrow arrow = (Arrow) e.getDamager();
                bow = projectileBowSnapshot.remove(arrow.getUniqueId());
            }
            if (bow == null || bow.getType() != Material.BOW) {
                bow = attacker.getItemInHand();
            }
            // Missing/wrong bow: skip bow CEs only — armor DR still applies below
            if (bow != null && bow.getType() == Material.BOW) {

            // ── CRIPPLE ─────────────────────────────────────────────────────
            // Chance: 11%/14%/17% | Slow I: 1s/2s/3s
            // Cooldown on VICTIM: 4000ms
            int cripple = getEnchantLevel(bow, ApexEnchant.CRIPPLE);
            if (cripple > 0 && !onCooldown(victim, "cripple")) {
                double chance = crippleProcChanceBase + cripple * crippleProcChancePerLevel;
                if (roll(chance)) {
                    int ticks = cripple * 20;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, ticks, 0, true));
                    setCooldown(victim, "cripple", crippleCooldownMs);
                }
            }

            // ── WEB ─────────────────────────────────────────────────────────
            // Floor only (1 block high): 3x3 / 4x4 / 5x5. Never stacks to head height.
            int web = getEnchantLevel(bow, ApexEnchant.WEB);
            if (web > 0 && !onCooldown(victim, "web")) {
                double chance = webProcChanceBase + web * webProcChancePerLevel;
                if (roll(chance)) {
                    // Always start CD on a successful roll so failed places don't re-roll every hit
                    setCooldown(victim, "web", webCooldownMs);
                    int size = ApexEnchant.getWebFloorSize(web);
                    Set<Location> placed = plugin.getCombatWebManager().placeWebFloor(
                            victim.getLocation().getBlock().getLocation(), size, false);
                    if (!placed.isEmpty()) {
                        long ticks = Math.round(ApexEnchant.WEB.getValue(web) * 20D);
                        plugin.getCombatWebManager().scheduleWebRemoval(placed, ticks);
                    }
                }
            }

            // ── EXPLOSIVE ───────────────────────────────────────────────────
            int explosive = getEnchantLevel(bow, ApexEnchant.EXPLOSIVE);
            if (explosive > 0 && !onCooldown(victim, "explosive")) {
                double chance = explosiveProcChanceBase + explosive * explosiveProcChancePerLevel;
                if (roll(chance)) {
                    victim.getWorld().createExplosion(
                            victim.getLocation().getX(),
                            victim.getLocation().getY(),
                            victim.getLocation().getZ(),
                            0F, false, false);
                    victim.setVelocity(new Vector(0, 0.6 + explosive * 0.1, 0));
                    setCooldown(victim, "explosive", explosiveCooldownMs);
                }
            }
            } // end valid bow
        }

        // ═══════════════════════════════════════════════════════════════════
        // ARMOR / DEFENSIVE ENCHANTS — checked on VICTIM
        // ═══════════════════════════════════════════════════════════════════

        // ── INSULATION + DR set (capped combined custom DR) ─
        double insulationPct = 0.0D;
        double setDrPct = 0.0D;
        if (!tournamentNeutralized) {
            insulationPct = getInsulationDamageReductionPercent(victim);
            if (insulationPct > 0 && isOffenseSet(plugin.getSetBonusManager().getActiveSet(victim))) {
                insulationPct *= offenseSetInsulationEffectiveness;
            }

            SetBonus victimArmorSet = plugin.getSetBonusManager().getActiveSet(victim);
            if (victimArmorSet != null) {
                SetBonus.SetType vt = victimArmorSet.getType();
                if (vt == SetBonus.SetType.PVP_TAKEN_REDUCTION || vt == SetBonus.SetType.PVP_TUNING_MIRROR) {
                    boolean immortalOffenseMode = vt == SetBonus.SetType.PVP_TUNING_MIRROR
                            && victimArmorSet == SetBonus.IMMORTAL
                            && plugin.getItemManager().isImmortalSynergyBlade(victim.getItemInHand());
                    if (!immortalOffenseMode) {
                        setDrPct = Math.min(
                                plugin.getSetBonusManager().getEffectiveMultiplier(victim),
                                plugin.getSetBonusManager().getDrCapMultiplier()) * 100.0D;
                    }
                }
            }
        }

        double totalCustomDrPct = Math.min(maxTotalCustomDrPercent, insulationPct + setDrPct);
        if (totalCustomDrPct > 0.0D) {
            finalDamage *= (1.0 - (totalCustomDrPct / 100.0D));
        }

        // ── REPULSE ─────────────────────────────────────────────────────────
        int repulse = getArmorEnchantMax(victim, ApexEnchant.REPULSE);
        if (repulse > 0 && !onCooldown(victim, "repulse")
                && (plugin.getCombatManager() == null
                || !plugin.getCombatManager().isCapKnockbackDisabled(victim))) {
            double chance = repulseProcChanceBase + repulse * repulseProcChancePerLevel;
            if (roll(chance)) {
                Vector push = attacker.getLocation().subtract(victim.getLocation())
                        .toVector().normalize()
                        .multiply(repulseKnockbackBase + repulse * repulseKnockbackPerLevel)
                        .setY(repulseKnockbackY);
                attacker.setVelocity(push);
                victim.getWorld().playSound(victim.getLocation(), Sound.IRONGOLEM_THROW, 0.8f, 1f);
                setCooldown(victim, "repulse", repulseCooldownMs);
            }
        }

        // ═══════════════════════════════════════════════════════════════════
        // SET BONUS MULTIPLIER + UNCONDITIONAL DAMAGE WRITE
        // ═══════════════════════════════════════════════════════════════════
        if (!tournamentNeutralized) {
            SetBonus attackerSet = plugin.getSetBonusManager().getActiveSet(attacker);
            if (attackerSet != null) {
                SetBonus.SetType type = attackerSet.getType();
                double rawSetMultiplier = 0.0D;
                if (type == SetBonus.SetType.PVP_DAMAGE || type == SetBonus.SetType.PVP_DAMAGE_COINS) {
                    rawSetMultiplier = plugin.getSetBonusManager().getEffectiveMultiplier(attacker);
                } else if (type == SetBonus.SetType.PVP_TUNING_MIRROR) {
                    if (plugin.getItemManager().isImmortalSynergyAxe(attacker.getItemInHand())) {
                        rawSetMultiplier = 0.0D;
                    } else {
                        rawSetMultiplier = Math.min(
                                plugin.getSetBonusManager().getEffectiveMultiplier(attacker),
                                plugin.getSetBonusManager().getDrCapMultiplier());
                    }
                }
                if (rawSetMultiplier > 0.0D) {
                    double weaponBonusMultiplier = weaponDamageBonus / 100.0D;
                    double cappedSetMultiplier = getCappedSetDamageMultiplier(weaponBonusMultiplier, rawSetMultiplier);
                    if (cappedSetMultiplier > 0.0D) {
                        finalDamage *= (1.0D + cappedSetMultiplier);
                    }
                }
            }
        }

        // Prestige scaling: +1% damage per 100 profile levels (capped, default 3% at 300+).
        double prestigeDmgPct = plugin.getPlayerDataManager().getPrestigeDamageBonus(attacker);
        if (prestigeDmgPct > 0.0D) {
            finalDamage *= (1.0D + prestigeDmgPct / 100.0D);
        }

        if (!isBow && pvpMeleeDamageMultiplier > 1.0D) {
            finalDamage *= pvpMeleeDamageMultiplier;
        }

        // Scale BASE + ARMOR/MAGIC/… so percent bonuses never leak as true damage on
        // AzuriteSpigot, which freezes modifiers when only aggregate setDamage(double) is used.
        DamageUtil.setBaseDamage(e, finalDamage);
        if (lifeLeechDrain > 0.0D) {
            DamageUtil.addUnscaledBaseDamage(e, lifeLeechDrain);
        }
        maybeSendCombatDebug(attacker, victim, vanillaBaseDamage, finalDamage, weaponDamageBonus, isBow, e);
    }

    public boolean toggleCombatDebug(UUID playerId) {
        if (combatDebugPlayers.contains(playerId)) {
            combatDebugPlayers.remove(playerId);
            return false;
        }
        combatDebugPlayers.add(playerId);
        return true;
    }

    public ProfilerSession getProfilerSession(UUID staffId) {
        return profilerSessions.get(staffId);
    }

    public ProfilerSession startPlayerProfiler(Player staff, Player target) {
        return profilerSessions.put(staff.getUniqueId(),
                ProfilerSession.playerWatch(staff.getUniqueId(), target.getUniqueId(), target.getName()));
    }

    public ProfilerSession startPairProfiler(Player staff, Player a, Player b) {
        return profilerSessions.put(staff.getUniqueId(),
                ProfilerSession.pairWatch(staff.getUniqueId(),
                        a.getUniqueId(), a.getName(), b.getUniqueId(), b.getName()));
    }

    public ProfilerSession startRadiusProfiler(Player staff, int radius) {
        int clamped = Math.max(PROFILER_RADIUS_MIN, Math.min(PROFILER_RADIUS_MAX, radius));
        return profilerSessions.put(staff.getUniqueId(),
                ProfilerSession.radiusWatch(staff.getUniqueId(), clamped));
    }

    public ProfilerSession startGlobalProfiler(Player staff) {
        return profilerSessions.put(staff.getUniqueId(),
                ProfilerSession.globalWatch(staff.getUniqueId()));
    }

    public ProfilerSession stopProfiler(UUID staffId) {
        return profilerSessions.remove(staffId);
    }

    private void maybeSendCombatDebug(Player attacker, Player victim, double vanillaBase,
                                      double finalPreArmor, int weaponBonus, boolean isBow,
                                      EntityDamageByEntityEvent event) {
        boolean debugAttacker = combatDebugPlayers.contains(attacker.getUniqueId());
        boolean debugVictim = combatDebugPlayers.contains(victim.getUniqueId());
        boolean anyProfiler = !profilerSessions.isEmpty();
        if (!debugAttacker && !debugVictim && !anyProfiler) return;

        int strAmp = -1;
        for (PotionEffect pe : attacker.getActivePotionEffects()) {
            if (pe.getType().equals(PotionEffectType.INCREASE_DAMAGE)) {
                strAmp = pe.getAmplifier();
                break;
            }
        }
        String strLabel = strAmp < 0 ? "none" : strAmp == 0 ? "Str I" : "Str II+";
        double postArmor = event.getFinalDamage();
        String breakdown = combatDebugBreakdown(vanillaBase, finalPreArmor, weaponBonus, isBow, postArmor, strLabel);

        if (debugAttacker) {
            attacker.sendMessage(ChatUtil.color("&6Combat &8» " + breakdown));
        }
        if (debugVictim && !attacker.getUniqueId().equals(victim.getUniqueId())) {
            victim.sendMessage(ChatUtil.color("&6Combat &8» " + breakdown));
        }

        if (!anyProfiler) return;
        String named = ChatUtil.color("&6Combat &8» &f" + attacker.getName()
                + " &7-> &f" + victim.getName() + " &8| " + breakdown);
        for (ProfilerSession session : profilerSessions.values()) {
            Player staff = Bukkit.getPlayer(session.getStaffId());
            if (staff == null || !staff.isOnline()) continue;
            if (!session.matches(attacker, victim, staff)) continue;
            session.record(attacker, postArmor);
            staff.sendMessage(named);
        }
    }

    private static String combatDebugBreakdown(double vanillaBase, double finalPreArmor, int weaponBonus,
                                                boolean isBow, double postArmor, String strLabel) {
        return "&7base &f" + String.format("%.2f", finalPreArmor)
                + " &8| &7final &f" + String.format("%.2f", postArmor)
                + " &7(~" + String.format("%.2f", postArmor / 2.0D) + " hearts)"
                + " &8| &7vanilla &f" + String.format("%.2f", vanillaBase)
                + " &8| &7wpn% &f" + weaponBonus
                + " &8| &7" + strLabel
                + (isBow ? " &8(bow)" : " &8(melee)");
    }

    public static final class ProfilerSession {
        public enum Mode {
            PLAYER, PAIR, RADIUS, GLOBAL
        }

        private final UUID staffId;
        private final Mode mode;
        private final UUID targetA;
        private final UUID targetB;
        private final int radius;
        private final double radiusSq;

        private int hits;
        private double sum;
        private double min = Double.POSITIVE_INFINITY;
        private double max = Double.NEGATIVE_INFINITY;
        private final Map<UUID, AttackerStats> byAttacker = new LinkedHashMap<UUID, AttackerStats>();

        private ProfilerSession(UUID staffId, Mode mode, UUID targetA, UUID targetB, int radius) {
            this.staffId = staffId;
            this.mode = mode;
            this.targetA = targetA;
            this.targetB = targetB;
            this.radius = radius;
            this.radiusSq = (double) radius * (double) radius;
        }

        static ProfilerSession playerWatch(UUID staffId, UUID target, String name) {
            ProfilerSession s = new ProfilerSession(staffId, Mode.PLAYER, target, null, 0);
            s.ensureAttacker(target, name);
            return s;
        }

        static ProfilerSession pairWatch(UUID staffId, UUID a, String nameA, UUID b, String nameB) {
            ProfilerSession s = new ProfilerSession(staffId, Mode.PAIR, a, b, 0);
            s.ensureAttacker(a, nameA);
            s.ensureAttacker(b, nameB);
            return s;
        }

        static ProfilerSession radiusWatch(UUID staffId, int radius) {
            return new ProfilerSession(staffId, Mode.RADIUS, null, null, radius);
        }

        static ProfilerSession globalWatch(UUID staffId) {
            return new ProfilerSession(staffId, Mode.GLOBAL, null, null, 0);
        }

        public UUID getStaffId() {
            return staffId;
        }

        public boolean isPlayer(UUID target) {
            return mode == Mode.PLAYER && target.equals(targetA);
        }

        public boolean isPair(UUID a, UUID b) {
            if (mode != Mode.PAIR) return false;
            return (targetA.equals(a) && targetB.equals(b)) || (targetA.equals(b) && targetB.equals(a));
        }

        public boolean isRadius(int r) {
            return mode == Mode.RADIUS && radius == r;
        }

        public boolean isGlobal() {
            return mode == Mode.GLOBAL;
        }

        public boolean watches(UUID playerId) {
            if (mode == Mode.PLAYER) return targetA.equals(playerId);
            if (mode == Mode.PAIR) return targetA.equals(playerId) || targetB.equals(playerId);
            return false;
        }

        boolean matches(Player attacker, Player victim, Player staff) {
            if (mode == Mode.GLOBAL) return true;
            UUID atk = attacker.getUniqueId();
            UUID vic = victim.getUniqueId();
            if (mode == Mode.PLAYER) {
                return targetA.equals(atk) || targetA.equals(vic);
            }
            if (mode == Mode.PAIR) {
                return (targetA.equals(atk) && targetB.equals(vic))
                        || (targetA.equals(vic) && targetB.equals(atk));
            }
            if (mode == Mode.RADIUS) {
                Location origin = staff.getLocation();
                return inRange(origin, attacker.getLocation(), radiusSq)
                        || inRange(origin, victim.getLocation(), radiusSq);
            }
            return false;
        }

        void record(Player attacker, double postArmor) {
            hits++;
            sum += postArmor;
            if (postArmor < min) min = postArmor;
            if (postArmor > max) max = postArmor;
            if (mode != Mode.PLAYER && mode != Mode.PAIR) return;
            AttackerStats stats = ensureAttacker(attacker.getUniqueId(), attacker.getName());
            stats.hits++;
            stats.sum += postArmor;
            if (postArmor < stats.min) stats.min = postArmor;
            if (postArmor > stats.max) stats.max = postArmor;
        }

        private AttackerStats ensureAttacker(UUID id, String name) {
            AttackerStats stats = byAttacker.get(id);
            if (stats == null) {
                stats = new AttackerStats(name);
                byAttacker.put(id, stats);
            } else {
                stats.name = name;
            }
            return stats;
        }

        public String formatStopSummary() {
            if (hits == 0) {
                return ChatUtil.color("&7Combat profiler &cOFF&7 — 0 hits.");
            }
            if (mode == Mode.RADIUS || mode == Mode.GLOBAL) {
                return ChatUtil.color("&7Combat profiler &cOFF&7 — " + hits + " hits, avg final "
                        + fmt(sum / hits) + " (" + fmt(min) + "-" + fmt(max) + ").");
            }
            StringBuilder sb = new StringBuilder();
            sb.append("&7Combat profiler &cOFF&7 — ").append(hits).append(" hits.");
            for (AttackerStats stats : byAttacker.values()) {
                if (stats.hits <= 0) continue;
                sb.append(" ").append(stats.name).append(" avg ").append(fmt(stats.sum / stats.hits))
                        .append(" final (").append(fmt(stats.min)).append("-").append(fmt(stats.max)).append(").");
            }
            return ChatUtil.color(sb.toString());
        }

        private static boolean inRange(Location origin, Location other, double radiusSq) {
            if (origin == null || other == null) return false;
            World ow = origin.getWorld();
            World tw = other.getWorld();
            if (ow == null || tw == null || !ow.equals(tw)) return false;
            return origin.distanceSquared(other) <= radiusSq;
        }

        private static String fmt(double v) {
            return String.format("%.2f", v);
        }

        private static final class AttackerStats {
            String name;
            int hits;
            double sum;
            double min = Double.POSITIVE_INFINITY;
            double max = Double.NEGATIVE_INFINITY;

            AttackerStats(String name) {
                this.name = name;
            }
        }
    }

    private void fakeLightning(Location location) {
        World world = location.getWorld();
        if (world == null) return;

        EntityLightning lightning = new EntityLightning(
                ((CraftWorld) world).getHandle(),
                location.getX(),
                location.getY(),
                location.getZ(),
                true
        );

        PacketPlayOutSpawnEntityWeather packet = new PacketPlayOutSpawnEntityWeather(lightning);
        final double maxDistSq = 30.0 * 30.0;

        for (Player viewer : world.getPlayers()) {
            if (viewer.getLocation().distanceSquared(location) > maxDistSq) continue;
            ((CraftPlayer) viewer).getHandle().playerConnection.sendPacket(packet);
        }

        world.playSound(location, Sound.AMBIENCE_THUNDER, 1f, 1f);
    }

    private int getWeaponDamageBonus(ItemStack weapon) {
        int bonus = 0;
        try {
            NBTItem nbt = new NBTItem(weapon);
            if (nbt.hasKey("apex_pvp_damage_bonus")) {
                bonus = nbt.getInteger("apex_pvp_damage_bonus");
            }
        } catch (Throwable ignored) {}

        if (bonus <= 0 && weapon.hasItemMeta() && weapon.getItemMeta().hasLore()) {
            for (String line : weapon.getItemMeta().getLore()) {
                String stripped = ChatColor.stripColor(line);
                if (stripped == null || (!stripped.contains("PvP Damage") && !stripped.contains("Damage Increase"))) continue;
                try {
                    String digits = stripped.replaceAll(".*?(\\d+)%.*", "$1");
                    bonus = Integer.parseInt(digits);
                    break;
                } catch (Exception ignored) {
                    bonus = 0;
                    break;
                }
            }
        }

        if (bonus <= 0) return 0;
        bonus = Math.min(weaponDamageCapPercent, bonus);
        if (plugin.getItemManager().isImmortalSynergyAxe(weapon)) {
            int dripAxeCap = plugin.getConfig().getInt("combat-balance.synergy-weapons.immortal-percent", 2);
            bonus = Math.min(bonus, Math.max(0, dripAxeCap));
        }
        return bonus;
    }

    private double getCappedSetDamageMultiplier(double weaponBonusMultiplier, double rawSetMultiplier) {
        double weaponBonus = Math.max(0.0D, weaponBonusMultiplier);
        double setBonus = Math.max(0.0D, rawSetMultiplier);
        double maxCombined = 1.0D + (maxCombinedOffensePercent / 100.0D);
        double maxSetAllowed = (maxCombined / (1.0D + weaponBonus)) - 1.0D;
        return Math.max(0.0D, Math.min(setBonus, maxSetAllowed));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        if (!(e.getProjectile() instanceof Arrow)) return;
        ItemStack bow = e.getBow();
        if (bow == null || bow.getType() != Material.BOW) return;

        projectileBowSnapshot.put(e.getProjectile().getUniqueId(), bow.clone());
    }

    /** Clear bow snapshot on any projectile land/despawn so misses cannot leak forever. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onProjectileHit(ProjectileHitEvent e) {
        Projectile projectile = e.getEntity();
        if (projectile == null) return;
        projectileBowSnapshot.remove(projectile.getUniqueId());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PASSIVE UPDATER — immediate on armor change; EnchantTask is a 2s fallback
    // ─────────────────────────────────────────────────────────────────────────

    private static final String META_SPEED = "apex_ce_passive_speed";
    private static final String META_JUMP = "apex_ce_passive_jump";
    private static final String META_FIRE = "apex_ce_passive_fire";
    private static final int PASSIVE_DURATION_TICKS = 20 * 20;

    public void updatePassives(Player p) {
        if (p == null || !p.isOnline()) return;

        // ── AUTOSPEED ──────────────────────────────────────────────────────
        int speed = getBootsEnchant(p, ApexEnchant.AUTOSPEED);
        if (speed > 0) {
            int amp = (speed >= 2) ? 1 : 0;
            applyOwnedPermanentEffect(p, PotionEffectType.SPEED, amp, META_SPEED);
        } else {
            removeOwnedPermanentEffect(p, PotionEffectType.SPEED, META_SPEED);
        }

        // ── JUMPBOOST ──────────────────────────────────────────────────────
        int jumpLevel = getBootsEnchant(p, ApexEnchant.JUMPBOOST);
        if (jumpLevel > 0) {
            int amp = jumpLevel - 1;
            applyOwnedPermanentEffect(p, PotionEffectType.JUMP, amp, META_JUMP);
        } else {
            removeOwnedPermanentEffect(p, PotionEffectType.JUMP, META_JUMP);
        }

        // ── BLAZE ──────────────────────────────────────────────────────────
        int blaze = getArmorEnchantMax(p, ApexEnchant.BLAZE);
        if (blaze > 0) {
            applyOwnedPermanentEffect(p, PotionEffectType.FIRE_RESISTANCE, 0, META_FIRE);
        } else {
            removeOwnedPermanentEffect(p, PotionEffectType.FIRE_RESISTANCE, META_FIRE);
        }
    }

    /** Next-tick refresh after inventory mutates armor (click/drag/equip). */
    private void schedulePassiveRefresh(final Player player) {
        if (player == null) return;
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (player.isOnline()) updatePassives(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoinPassives(PlayerJoinEvent e) {
        schedulePassiveRefresh(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawnPassives(PlayerRespawnEvent e) {
        schedulePassiveRefresh(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClickPassives(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        // Armor slot clicks, shift-equip into armor, or cursor onto armor.
        if (e.getSlotType() == InventoryType.SlotType.ARMOR
                || e.isShiftClick()
                || (e.getRawSlot() >= 5 && e.getRawSlot() <= 8)) {
            schedulePassiveRefresh((Player) e.getWhoClicked());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryDragPassives(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        for (int slot : e.getRawSlots()) {
            if (slot >= 5 && slot <= 8) {
                schedulePassiveRefresh((Player) e.getWhoClicked());
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteractEquipPassives(PlayerInteractEvent e) {
        // Right-click equip armor from hand — inventory events do not always fire.
        ItemStack hand = e.getItem();
        if (hand == null) return;
        Material type = hand.getType();
        String name = type.name();
        if (name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")) {
            schedulePassiveRefresh(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onArmorBreakPassives(PlayerItemBreakEvent e) {
        ItemStack broken = e.getBrokenItem();
        if (broken == null) return;
        String name = broken.getType().name();
        if (name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")) {
            schedulePassiveRefresh(e.getPlayer());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // EFFECT HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    private boolean roll(double chance) {
        return ThreadLocalRandom.current().nextDouble() < chance;
    }

    private PotionEffect getActiveEffect(Player p, PotionEffectType type) {
        for (PotionEffect pe : p.getActivePotionEffects()) {
            if (pe.getType().equals(type)) return pe;
        }
        return null;
    }

    /** Infinite / overflow leftover — not a splash or drinkable pot. */
    private static boolean isLeakedPassive(PotionEffect pe) {
        if (pe == null) return false;
        int duration = pe.getDuration();
        return duration > 100_000 || duration <= 0;
    }

    private void applyOwnedPermanentEffect(Player p, PotionEffectType type, int amplifier, String metaKey) {
        PotionEffect current = getActiveEffect(p, type);
        if (current != null) {
            boolean leaked = isLeakedPassive(current);
            if (current.getAmplifier() > amplifier && !leaked) return;
            if (current.getAmplifier() == amplifier && !leaked) {
                if (p.hasMetadata(metaKey) && current.getDuration() > PASSIVE_DURATION_TICKS / 2) {
                    return;
                }
                if (!p.hasMetadata(metaKey) && current.getDuration() > 0) {
                    return;
                }
            }
        }
        p.addPotionEffect(new PotionEffect(type, PASSIVE_DURATION_TICKS, amplifier, false, false), true);
        p.setMetadata(metaKey, new FixedMetadataValue(plugin, amplifier));
    }

    /**
     * Strip CE passives even when metadata was lost (logout, /reload).
     * Leaves real potions alone (a few minutes, not 80+ min / infinite).
     */
    private void removeOwnedPermanentEffect(Player p, PotionEffectType type, String metaKey) {
        boolean owned = p.hasMetadata(metaKey);
        if (owned) {
            p.removeMetadata(metaKey, plugin);
        }
        PotionEffect current = getActiveEffect(p, type);
        if (current == null) return;
        if (isLeakedPassive(current)
                || (owned && current.getDuration() <= PASSIVE_DURATION_TICKS + 40)) {
            p.removePotionEffect(type);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // COOLDOWN HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    private boolean onCooldown(Player p, String key) {
        Long expiry = cooldowns.get(p.getUniqueId() + key);
        return expiry != null && expiry > System.currentTimeMillis();
    }

    private void setCooldown(Player p, String key, long ms) {
        cooldowns.put(p.getUniqueId() + key, System.currentTimeMillis() + ms);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ENCHANT LEVEL READERS
    // ─────────────────────────────────────────────────────────────────────────

    public int getEnchantLevel(ItemStack item, ApexEnchant enchant) {
        return CustomEnchantUtil.getLevel(item, enchant);
    }

    public int getArmorEnchantMax(Player p, ApexEnchant enchant) {
        int max = 0;
        for (ItemStack piece : p.getInventory().getArmorContents()) {
            max = Math.max(max, getEnchantLevel(piece, enchant));
        }
        return max;
    }

    public boolean hasFullSet(Player p, ApexEnchant enchant) {
        ItemStack[] armor = p.getInventory().getArmorContents();
        if (armor == null || armor.length < 4) return false;
        for (ItemStack piece : armor) {
            if (piece == null || piece.getType() == Material.AIR) return false;
            if (getEnchantLevel(piece, enchant) == 0) return false;
        }
        return true;
    }

    public double getInsulationDamageReductionPercent(Player p) {
        if (p == null) return 0.0;
        ItemStack[] armor = p.getInventory().getArmorContents();
        if (armor == null) return 0.0;

        double total = 0.0;
        for (ItemStack piece : armor) {
            if (piece == null || piece.getType() == Material.AIR) continue;
            int level = getEnchantLevel(piece, ApexEnchant.INSULATION);
            if (level > 0) {
                total += ApexEnchant.INSULATION.getValue(level);
            }
        }
        if (total <= 0) return 0.0;

        if (hasFullSet(p, ApexEnchant.INSULATION)) {
            total *= insulationFullSetMultiplier;
        }
        return Math.min(total, insulationMaxPercent);
    }

    private static boolean isOffenseSet(SetBonus set) {
        if (set == null) return false;
        SetBonus.SetType type = set.getType();
        return type == SetBonus.SetType.PVP_DAMAGE || type == SetBonus.SetType.PVP_DAMAGE_COINS;
    }

    private boolean isTournamentNeutralized(Player attacker, Player victim) {
        if (plugin.getTournamentManager() == null) return false;
        return plugin.getTournamentManager().shouldNeutralizeCombat(attacker)
                || plugin.getTournamentManager().shouldNeutralizeCombat(victim);
    }

    private boolean isDefenseLaneSet(Player player) {
        SetBonus set = plugin.getSetBonusManager().getActiveSet(player);
        if (set == null) return false;
        if (set.getType() == SetBonus.SetType.PVP_TAKEN_REDUCTION) return true;
        return set == SetBonus.IMMORTAL
                && !plugin.getItemManager().isImmortalSynergyBlade(player.getItemInHand());
    }

    private int getBootsEnchant(Player p, ApexEnchant enchant) {
        return getEnchantLevel(p.getInventory().getBoots(), enchant);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CLEANUP
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        combos.remove(uuid);
        combos.entrySet().removeIf(entry -> uuid.equals(entry.getValue().target));
        cooldowns.keySet().removeIf(key -> key.startsWith(uuid.toString()));
        stripPassives(e.getPlayer());
        profilerSessions.remove(uuid);
        String leftName = e.getPlayer().getName();
        Iterator<Map.Entry<UUID, ProfilerSession>> it = profilerSessions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ProfilerSession> entry = it.next();
            ProfilerSession session = entry.getValue();
            if (!session.watches(uuid)) continue;
            it.remove();
            Player staff = Bukkit.getPlayer(entry.getKey());
            if (staff == null || !staff.isOnline()) continue;
            staff.sendMessage(ChatUtil.color("&7Combat profiler &cOFF&7 — &f" + leftName + " &7left."));
            staff.sendMessage(session.formatStopSummary());
        }
    }

    /** Drop CE Speed / Jump / Fire Res so they are not written into player.dat. */
    public void clearPassivesOnShutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            stripPassives(p);
        }
    }

    private void stripPassives(Player p) {
        if (p == null) return;
        removeOwnedPermanentEffect(p, PotionEffectType.SPEED, META_SPEED);
        removeOwnedPermanentEffect(p, PotionEffectType.JUMP, META_JUMP);
        removeOwnedPermanentEffect(p, PotionEffectType.FIRE_RESISTANCE, META_FIRE);
        p.removeMetadata(META_SPEED, plugin);
        p.removeMetadata(META_JUMP, plugin);
        p.removeMetadata(META_FIRE, plugin);
    }

    private void notifyEnchantProc(Player player, String rawAmpersandMessage) {
        if (player == null || rawAmpersandMessage == null) return;
        String message = ChatUtil.color(rawAmpersandMessage);
        CombatManager combat = plugin.getCombatManager();
        if (combat != null) {
            combat.pushActionBarPriority(player, message, 40);
        } else {
            TitleUtils.sendActionBar(player, message);
        }
    }

    public void reloadCombatBalanceSettings() {
        String root = "combat-balance.";
        pvpMeleeDamageMultiplier = plugin.getConfig().getDouble(root + "pvp-melee-damage-multiplier", 1.00D);
        maxCombinedOffensePercent = plugin.getConfig().getDouble(root + "max-combined-offense-percent", 6.0D);
        weaponDamageCapPercent = plugin.getConfig().getInt(root + "weapon-damage-cap-percent", 5);
        offenseSetInsulationEffectiveness = plugin.getConfig().getDouble(root + "offense-set-insulation-effectiveness", 0.5D);
        maxTotalCustomDrPercent = plugin.getConfig().getDouble(root + "max-total-custom-dr-percent", 10.0D);
        drSetMaxWeaponBonusPercent = plugin.getConfig().getInt(root + "dr-set-max-weapon-bonus-percent", 3);
        plasmaProcChanceBase = plugin.getConfig().getDouble(root + "plasma.proc-chance-base", 0.02D);
        plasmaProcChancePerLevel = plugin.getConfig().getDouble(root + "plasma.proc-chance-per-level", 0.01D);
        plasmaBonusDamageLevel1 = plugin.getConfig().getDouble(root + "plasma.bonus-damage-hearts-level-1",
                plugin.getConfig().getDouble(root + "plasma.true-damage-hearts-level-1", 0.5D));
        plasmaBonusDamageLevel2 = plugin.getConfig().getDouble(root + "plasma.bonus-damage-hearts-level-2",
                plugin.getConfig().getDouble(root + "plasma.true-damage-hearts-level-2", 0.75D));
        plasmaCooldownMs = plugin.getConfig().getLong(root + "plasma.cooldown-ms", 8000L);
        lifeLeechProcChanceBase = plugin.getConfig().getDouble(root + "life-leech.proc-chance-base", 0.025D);
        lifeLeechProcChancePerLevel = plugin.getConfig().getDouble(root + "life-leech.proc-chance-per-level", 0.01D);
        lifeLeechDrainLevel1 = plugin.getConfig().getDouble(root + "life-leech.drain-half-hearts-level-1",
                plugin.getConfig().getDouble(root + "life-leech.heal-half-hearts-level-1", 0.3D));
        lifeLeechDrainLevel2 = plugin.getConfig().getDouble(root + "life-leech.drain-half-hearts-level-2",
                plugin.getConfig().getDouble(root + "life-leech.heal-half-hearts-level-2", 0.5D));
        lifeLeechCooldownMs = plugin.getConfig().getLong(root + "life-leech.cooldown-ms", 4000L);
        poisonProcChanceBase = plugin.getConfig().getDouble(root + "poison.proc-chance-base", 0.06D);
        poisonProcChancePerLevel = plugin.getConfig().getDouble(root + "poison.proc-chance-per-level", 0.015D);
        poisonDurationTicksPerLevel = plugin.getConfig().getInt(root + "poison.duration-ticks-per-level", 15);
        poisonCooldownMs = plugin.getConfig().getLong(root + "poison.cooldown-ms", 6000L);
        witherProcChanceBase = plugin.getConfig().getDouble(root + "wither.proc-chance-base", 0.04D);
        witherProcChancePerLevel = plugin.getConfig().getDouble(root + "wither.proc-chance-per-level", 0.01D);
        witherDurationTicksPerLevel = plugin.getConfig().getInt(root + "wither.duration-ticks-per-level", 12);
        witherCooldownMs = plugin.getConfig().getLong(root + "wither.cooldown-ms", 6000L);
        thunderProcChanceBase = plugin.getConfig().getDouble(root + "thunderstrike.proc-chance-base", 0.025D);
        thunderProcChancePerLevel = plugin.getConfig().getDouble(root + "thunderstrike.proc-chance-per-level", 0.01D);
        thunderSlowTicksPerLevel = plugin.getConfig().getInt(root + "thunderstrike.slow-ticks-per-level",
                plugin.getConfig().getInt(root + "thunderstrike.blind-ticks-per-level", 15));
        thunderCooldownMs = plugin.getConfig().getLong(root + "thunderstrike.cooldown-ms", 10000L);
        repulseProcChanceBase = plugin.getConfig().getDouble(root + "repulse.proc-chance-base", 0.06D);
        repulseProcChancePerLevel = plugin.getConfig().getDouble(root + "repulse.proc-chance-per-level", 0.015D);
        repulseKnockbackBase = plugin.getConfig().getDouble(root + "repulse.knockback-base", 1.0D);
        repulseKnockbackPerLevel = plugin.getConfig().getDouble(root + "repulse.knockback-per-level", 0.12D);
        repulseKnockbackY = plugin.getConfig().getDouble(root + "repulse.knockback-y", 0.3D);
        repulseCooldownMs = plugin.getConfig().getLong(root + "repulse.cooldown-ms", 10000L);
        insulationMaxPercent = plugin.getConfig().getDouble(root + "insulation.max-percent", 4.0D);
        insulationFullSetMultiplier = plugin.getConfig().getDouble(root + "insulation.full-set-multiplier", 1.10D);
        comboWindowMs = plugin.getConfig().getInt(root + "combo.window-ms", 2500);
        comboStartHits = plugin.getConfig().getInt(root + "combo.start-hits", 3);
        comboBonusPerLevel = plugin.getConfig().getDouble(root + "combo.bonus-per-level", 0.12D);
        comboMaxBonusPerLevel = plugin.getConfig().getDouble(root + "combo.max-bonus-per-level", 0.6D);
        comboStartHits = Math.max(1, comboStartHits);
        comboWindowMs = Math.max(500, comboWindowMs);
        weaponDamageCapPercent = Math.max(1, weaponDamageCapPercent);
        maxCombinedOffensePercent = Math.max(0.0D, maxCombinedOffensePercent);
    }

    /**
     * Apply live proc overrides from {@link gg.theapex.core.managers.EnchantSettings}
     * (enchants.yml /ce editor). Called after combat-balance reload and on editor saves.
     */
    public void applyEnchantSettings(gg.theapex.core.managers.EnchantSettings settings) {
        if (settings == null) return;
        applyProc(settings, ApexEnchant.LIFE_LEECH);
        applyProc(settings, ApexEnchant.PLASMA);
        applyProc(settings, ApexEnchant.POISON);
        applyProc(settings, ApexEnchant.WITHER);
        applyProc(settings, ApexEnchant.THUNDERSTRIKE);
        applyProc(settings, ApexEnchant.REPULSE);
        applyProc(settings, ApexEnchant.CRIPPLE);
        applyProc(settings, ApexEnchant.WEB);
        applyProc(settings, ApexEnchant.EXPLOSIVE);
        applyProc(settings, ApexEnchant.MULTI_CATCH);
    }

    private void applyProc(gg.theapex.core.managers.EnchantSettings settings, ApexEnchant ae) {
        gg.theapex.core.managers.EnchantSettings.ProcSettings p = settings.getProc(ae);
        if (p == null) return;
        switch (ae) {
            case LIFE_LEECH:
                lifeLeechProcChanceBase = p.chanceBase;
                lifeLeechProcChancePerLevel = p.chancePerLevel;
                lifeLeechCooldownMs = p.cooldownMs;
                break;
            case PLASMA:
                plasmaProcChanceBase = p.chanceBase;
                plasmaProcChancePerLevel = p.chancePerLevel;
                plasmaCooldownMs = p.cooldownMs;
                break;
            case POISON:
                poisonProcChanceBase = p.chanceBase;
                poisonProcChancePerLevel = p.chancePerLevel;
                poisonCooldownMs = p.cooldownMs;
                break;
            case WITHER:
                witherProcChanceBase = p.chanceBase;
                witherProcChancePerLevel = p.chancePerLevel;
                witherCooldownMs = p.cooldownMs;
                break;
            case THUNDERSTRIKE:
                thunderProcChanceBase = p.chanceBase;
                thunderProcChancePerLevel = p.chancePerLevel;
                thunderCooldownMs = p.cooldownMs;
                break;
            case REPULSE:
                repulseProcChanceBase = p.chanceBase;
                repulseProcChancePerLevel = p.chancePerLevel;
                repulseCooldownMs = p.cooldownMs;
                break;
            case CRIPPLE:
                crippleProcChanceBase = p.chanceBase;
                crippleProcChancePerLevel = p.chancePerLevel;
                crippleCooldownMs = p.cooldownMs;
                break;
            case WEB:
                webProcChanceBase = p.chanceBase;
                webProcChancePerLevel = p.chancePerLevel;
                webCooldownMs = p.cooldownMs;
                break;
            case EXPLOSIVE:
                explosiveProcChanceBase = p.chanceBase;
                explosiveProcChancePerLevel = p.chancePerLevel;
                explosiveCooldownMs = p.cooldownMs;
                break;
            case MULTI_CATCH:
                multiCatchProcChanceBase = p.chanceBase;
                multiCatchProcChancePerLevel = p.chancePerLevel;
                break;
            default:
                break;
        }
    }

    /** Multi-Catch proc chance from live settings (falls back to enum formula). */
    public double getMultiCatchProcChance(int level) {
        if (level <= 0) return 0.0D;
        return Math.max(0.0D, multiCatchProcChanceBase + level * multiCatchProcChancePerLevel);
    }

    /** @deprecated use {@link #reloadCombatBalanceSettings()} */
    public void reloadComboSettings() {
        reloadCombatBalanceSettings();
    }

    public void shutdown() {
        cooldowns.clear();
        combos.clear();
        projectileBowSnapshot.clear();
        combatDebugPlayers.clear();
        profilerSessions.clear();
    }
}
