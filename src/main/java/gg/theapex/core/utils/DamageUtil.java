package gg.theapex.core.utils;

import org.bukkit.event.entity.EntityDamageEvent;

/**
 * 1.8-safe damage writes. Aggregate {@code setDamage(double)} only updates BASE;
 * on forks that freeze ARMOR/MAGIC modifiers (CarbonSpigot / AzuriteSpigot), that leaks as
 * true damage. These helpers scale every applicable modifier by the same ratio.
 */
public final class DamageUtil {

    private DamageUtil() {}

    /**
     * Sets the BASE damage to {@code newBase} and proportionally scales every
     * other applicable {@link EntityDamageEvent.DamageModifier} (ARMOR, MAGIC,
     * BLOCKING, ABSORPTION, …).
     */
    public static void setBaseDamage(EntityDamageEvent event, double newBase) {
        if (event == null) return;

        double oldBase;
        try {
            oldBase = event.getDamage(EntityDamageEvent.DamageModifier.BASE);
        } catch (IllegalArgumentException ex) {
            event.setDamage(newBase);
            return;
        }

        if (oldBase == 0.0D) {
            try {
                event.setDamage(EntityDamageEvent.DamageModifier.BASE, newBase);
            } catch (IllegalArgumentException ex) {
                event.setDamage(newBase);
            }
            return;
        }

        double ratio = newBase / oldBase;
        for (EntityDamageEvent.DamageModifier mod : EntityDamageEvent.DamageModifier.values()) {
            if (!event.isApplicable(mod)) continue;
            try {
                double current = event.getDamage(mod);
                event.setDamage(mod, current * ratio);
            } catch (IllegalArgumentException ignored) {
                // Modifier not writable on this fork — skip
            }
        }
    }

    /** Multiplies all applicable damage modifiers by {@code factor}. */
    public static void multiplyDamage(EntityDamageEvent event, double factor) {
        if (event == null || factor == 1.0D) return;
        setBaseDamage(event, event.getDamage() * factor);
    }

    /**
     * Adds {@code extra} to BASE only — does not rescale ARMOR/MAGIC.
     * On Carbon/Azurite (frozen modifiers) that is post-armor health loss.
     */
    public static void addUnscaledBaseDamage(EntityDamageEvent event, double extra) {
        if (event == null || extra == 0.0D) return;
        try {
            double base = event.getDamage(EntityDamageEvent.DamageModifier.BASE);
            event.setDamage(EntityDamageEvent.DamageModifier.BASE, base + extra);
        } catch (IllegalArgumentException ex) {
            event.setDamage(event.getDamage() + extra);
        }
    }
}
