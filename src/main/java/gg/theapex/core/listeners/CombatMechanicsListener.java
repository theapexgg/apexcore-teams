package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.GrindingMobManager;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.utils.DamageUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.ProjectileSource;

import java.util.concurrent.ThreadLocalRandom;

public class CombatMechanicsListener implements Listener {

    private final ApexCore plugin;

    /**
     * Durability model — KitPvP drain, tuned for multi-fight sessions:
     *
     *   Armor (PvP melee, applied manually):
     *            sword 1 on every piece. Axes 2 on half the worn pieces, 1 on the rest
     *            (~1.5x swords). Drip Axe is sword-rate — it does not extra-shred.
     *            Vanilla 1.8 damage/4 is zeroed so it cannot stack.
     *            Then Unbreaking uses the tool formula: each loss point applies with
     *            chance 1/(U+1). U2 ~3x, U3 ~4x, U5 ~6x. Vanilla armor Unbreaking is
     *            too weak to feel on P3U3 kits.
     *   Armor (PvP projectile): 1 per hit, then the same Unbreaking roll.
     *            Self-arrow (bow-boost) is 0 — boosting must not pop your own gear.
     *   Armor (Silvermites): 1 per piece, 50% chance per bite (light grind tax).
     *            Unbreaking does not apply — keep the tax.
     *   Weapons: 1 per connecting swing vs a player (Unbreaking ignored).
     *
     * Other non-PvP (mobs, fall, fire, magic, explosions…) → 0.
     * Adjust ARMOR_LOSS_* constants if in-game feedback wants it faster or slower.
     */

    private static final int ARMOR_LOSS_SWORD_PER_HIT = 1;
    private static final int ARMOR_LOSS_SILVERMITE_PER_HIT = 1;
    private static final int ARMOR_LOSS_AXE_PER_HIT   = 2;
    private static final int ARMOR_LOSS_PROJECTILE_PER_HIT = 1;
    private static final int WEAPON_LOSS_PER_HIT = 1;

    public CombatMechanicsListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 1. ARMOR DURABILITY — flat loss per PvP hit, 0 for everything else
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorDurability(PlayerItemDamageEvent e) {
        if (!isArmor(e.getItem().getType())) return;

        Player victim = e.getPlayer();
        EntityDamageEvent lastDamage = victim.getLastDamageCause();

        if (lastDamage == null) { e.setDamage(0); return; }

        EntityDamageEvent.DamageCause cause = lastDamage.getCause();
        if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && cause != EntityDamageEvent.DamageCause.PROJECTILE) {
            e.setDamage(0);
            return;
        }

        if (!(lastDamage instanceof EntityDamageByEntityEvent)) { e.setDamage(0); return; }

        Entity damager = ((EntityDamageByEntityEvent) lastDamage).getDamager();
        Player attacker = resolvePlayer(damager);

        // Bow-boost / other self-hits: do not tax or delete own armor.
        if (attacker != null && attacker.equals(victim)) {
            e.setDamage(0);
            e.setCancelled(true);
            return;
        }

        int loss;
        boolean honorUnbreaking;
        if (attacker != null) {
            honorUnbreaking = true;
            if (cause == EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
                loss = resolveArmorLoss(attacker, victim, e.getItem().getType());
                if (loss <= 0) { e.setDamage(0); return; }
            } else {
                loss = ARMOR_LOSS_PROJECTILE_PER_HIT;
            }
        } else if (cause == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && GrindingMobManager.isApexSilvermite(damager)) {
            if (ThreadLocalRandom.current().nextBoolean()) {
                e.setDamage(0);
                return;
            }
            loss = ARMOR_LOSS_SILVERMITE_PER_HIT;
            honorUnbreaking = false;
        } else {
            e.setDamage(0);
            return;
        }

        // Zero vanilla first: 1.8 armor drain is max(1, incoming/4) per piece, so a
        // Strength crit axe can already be 4–6. Cancel alone is not enough on forks
        // that still apply getDamage(); without this, custom + vanilla double-pops gear.
        e.setDamage(0);
        e.setCancelled(true);
        final Material armorType = e.getItem().getType();
        final int lossFinal = loss;
        final boolean honorUnbreakingFinal = honorUnbreaking;
        // Defer slot mutation: RefinedSpigot's damageArmor loop still holds this.armor[i]
        // when PlayerItemDamageEvent fires; clearing the slot synchronously nulls it and
        // crashes PlayerInventory.a with NPE on the same packet.
        Bukkit.getScheduler().runTask(plugin, () ->
                applyArmorDurabilityNextTick(victim, armorType, lossFinal, honorUnbreakingFinal));
    }

    /**
     * 1.8 NMS can chip (or delete) the helmet on a self-arrow outside
     * {@link PlayerItemDamageEvent}. Snapshot before the hit applies, put it back
     * next tick if the boost ate the piece.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSelfBowBoostArmor(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player) || !(e.getDamager() instanceof Arrow)) return;
        Player victim = (Player) e.getEntity();
        Arrow arrow = (Arrow) e.getDamager();
        if (!(arrow.getShooter() instanceof Player)) return;
        if (!victim.equals(arrow.getShooter())) return;

        ItemStack[] worn = victim.getInventory().getArmorContents();
        final ItemStack[] snapshot = new ItemStack[worn.length];
        for (int i = 0; i < worn.length; i++) {
            if (worn[i] != null && worn[i].getType() != Material.AIR) {
                snapshot[i] = worn[i].clone();
            }
        }
        Bukkit.getScheduler().runTask(plugin, () -> restoreArmorAfterSelfBoost(victim, snapshot));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. WEAPON DURABILITY — 1 per connected swing vs a player, 0 vs mobs/env
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onWeaponDurability(PlayerItemDamageEvent e) {
        if (!isWeapon(e.getItem().getType())) return;
        // PlayerItemDamageEvent fires on the attacker when they hit something.
        // Zero it out by default; we let it through only on the EntityDamage event below.
        e.setDamage(0);
    }

    // Fires on attacker when their weapon strikes a player — apply flat weapon loss.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWeaponHitPlayer(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player attacker = resolvePlayer(e.getDamager());
        if (attacker == null) return;
        ItemStack weapon = attacker.getItemInHand();
        if (weapon == null || !isWeapon(weapon.getType())) return;

        int next = weapon.getDurability() + WEAPON_LOSS_PER_HIT;
        if (next >= weapon.getType().getMaxDurability()) {
            // Defer break off the attack stack — same mid-packet inventory mutation issue as armor.
            Bukkit.getScheduler().runTask(plugin, () -> breakWeaponNextTick(attacker));
        } else {
            // In-place durability change propagates without a forced resync.
            weapon.setDurability((short) next);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. HIT REGISTRATION — Outpost Buffs + Quests + Projectile Mechanics
    //    Priority HIGH: runs after WorldGuard, before most other plugins.
    //    ignoreCancelled = true: no processing inside safezones.
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombatDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;

        Player victim   = (Player) e.getEntity();
        Player attacker = resolvePlayer(e.getDamager());

        // ── Rod / throwable mechanics (zero damage, keep knockback) ──────────
        if (e.getDamager() instanceof FishHook
                || e.getDamager() instanceof Snowball
                || e.getDamager() instanceof Egg) {
            e.setDamage(0);
            return;
        }

        if (attacker != null && !attacker.equals(victim)) {
            if (plugin.getCompetitiveQuestManager() != null) {
                int dmgPoints = (int) (e.getFinalDamage() / 2);
                if (dmgPoints > 0) {
                    plugin.getCompetitiveQuestManager().addProgress(attacker, QuestType.DEAL_DAMAGE, dmgPoints);
                }
            }
        }

        // ── Outpost combat buffs ──────────────────────────────────────────────
        // Applied BEFORE getFinalDamage() is used for rewards/quests.
        // DamageUtil scales ARMOR/MAGIC too so the boost never leaks as true damage.
        if (attacker != null && !attacker.equals(victim)
                && plugin.getOutpostManager().shouldApplyCombatBuffs(attacker, victim)) {
            double damage = e.getDamage();

            double boost = plugin.getOutpostManager().getDamageBoost(attacker);
            if (boost > 0) damage *= (1.0 + (boost / 100.0));

            double reduction = plugin.getOutpostManager().getDamageReduction(victim);
            if (reduction > 0) damage *= (1.0 - (reduction / 100.0));

            if (damage != e.getDamage()) {
                DamageUtil.setBaseDamage(e, damage);
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // UTILS
    // ─────────────────────────────────────────────────────────────────────────

    private Player resolvePlayer(Entity damager) {
        if (damager instanceof Player) return (Player) damager;
        if (damager instanceof Projectile) {
            ProjectileSource source = ((Projectile) damager).getShooter();
            if (source instanceof Player) return (Player) source;
        }
        return null;
    }

    private boolean isArmor(Material m) {
        if (m == null) return false;
        String n = m.name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE")
                || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS");
    }

    private boolean isWeapon(Material m) {
        if (m == null) return false;
        String n = m.name();
        return n.endsWith("_SWORD") || n.endsWith("_AXE");
    }

    private boolean isAxe(Material m) {
        if (m == null) return false;
        String n = m.name();
        return n.endsWith("_AXE") && !n.endsWith("_PICKAXE");
    }

    /**
     * Sword: 1 per piece. Axe: 2 on half the worn pieces (stable for this tick's
     * four armor events), 1 on the rest. Full set is 6 dura vs a sword's 4.
     */
    private int resolveArmorLoss(Player attacker, Player victim, Material hitType) {
        ItemStack hand = attacker.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) return 0;
        if (!isAxe(hand.getType())) return ARMOR_LOSS_SWORD_PER_HIT;
        if (plugin.getItemManager() != null && plugin.getItemManager().isImmortalSynergyAxe(hand)) {
            return ARMOR_LOSS_SWORD_PER_HIT;
        }

        ItemStack[] armor = victim.getInventory().getArmorContents();
        Material[] worn = new Material[4];
        int wornCount = 0;
        for (int i = 0; i < armor.length; i++) {
            ItemStack piece = armor[i];
            if (piece == null || piece.getType() == Material.AIR || !isArmor(piece.getType())) continue;
            worn[wornCount++] = piece.getType();
        }
        if (wornCount == 0) return ARMOR_LOSS_SWORD_PER_HIT;

        int extraCount = Math.max(1, wornCount / 2);
        int seed = attacker.getUniqueId().hashCode()
                ^ victim.getUniqueId().hashCode()
                ^ (int) victim.getWorld().getFullTime();
        int start = Math.floorMod(seed, wornCount);
        for (int k = 0; k < extraCount; k++) {
            if (worn[Math.floorMod(start + k, wornCount)] == hitType) {
                return ARMOR_LOSS_AXE_PER_HIT;
            }
        }
        return ARMOR_LOSS_SWORD_PER_HIT;
    }

    private void restoreArmorAfterSelfBoost(Player victim, ItemStack[] snapshot) {
        if (!victim.isOnline()) return;

        ItemStack[] current = victim.getInventory().getArmorContents();
        boolean changed = false;
        for (int i = 0; i < snapshot.length && i < current.length; i++) {
            if (snapshot[i] == null) continue;
            ItemStack now = current[i];
            boolean missing = now == null || now.getType() == Material.AIR;
            boolean extraWear = !missing
                    && now.getType() == snapshot[i].getType()
                    && now.getDurability() > snapshot[i].getDurability();
            if (missing || extraWear) {
                current[i] = snapshot[i].clone();
                changed = true;
            }
        }
        if (!changed) return;
        victim.getInventory().setArmorContents(current);
        // Piece was deleted or heavily chipped — client is already showing a break.
        victim.updateInventory();
    }

    private void applyArmorDurabilityNextTick(Player victim, Material type, int loss, boolean honorUnbreaking) {
        if (!victim.isOnline()) return;

        ItemStack[] armor = victim.getInventory().getArmorContents();
        for (int i = 0; i < armor.length; i++) {
            ItemStack piece = armor[i];
            if (piece == null || piece.getType() != type) continue;

            int applied = honorUnbreaking ? rollUnbreakingLoss(piece, loss) : loss;
            if (applied <= 0) return;

            int next = piece.getDurability() + applied;
            if (next >= type.getMaxDurability()) {
                armor[i] = new ItemStack(Material.AIR);
                victim.getInventory().setArmorContents(armor);
                victim.playSound(victim.getLocation(), Sound.ITEM_BREAK, 1f, 1f);
            } else {
                // CRITICAL (1.8.9): do NOT updateInventory() on a normal durability tick.
                // A forced resync mid-eat cancels the victim's gapple animation on every hit.
                piece.setDurability((short) next);
            }
            return;
        }
    }

    /**
     * Tool Unbreaking: each durability point applies with chance 1/(level+1).
     * Axe extra-shred (loss 2) rolls twice so Unbreaking sits after the 2x, not instead of it.
     */
    private int rollUnbreakingLoss(ItemStack piece, int loss) {
        if (loss <= 0) return 0;
        int unbreaking = piece.getEnchantmentLevel(Enchantment.DURABILITY);
        if (unbreaking <= 0) return loss;
        int applied = 0;
        for (int i = 0; i < loss; i++) {
            if (ThreadLocalRandom.current().nextInt(unbreaking + 1) == 0) {
                applied++;
            }
        }
        return applied;
    }

    private void breakWeaponNextTick(Player attacker) {
        if (!attacker.isOnline()) return;

        ItemStack weapon = attacker.getItemInHand();
        if (weapon == null || !isWeapon(weapon.getType())) return;

        int next = weapon.getDurability() + WEAPON_LOSS_PER_HIT;
        if (next < weapon.getType().getMaxDurability()) {
            weapon.setDurability((short) next);
            return;
        }

        attacker.getInventory().setItemInHand(new ItemStack(Material.AIR));
        attacker.playSound(attacker.getLocation(), Sound.ITEM_BREAK, 1f, 1f);
        attacker.updateInventory();
    }
}
