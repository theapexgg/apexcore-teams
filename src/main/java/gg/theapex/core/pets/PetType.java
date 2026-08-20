package gg.theapex.core.pets;



import org.bukkit.Effect;

import org.bukkit.Location;

import org.bukkit.Sound;

import org.bukkit.World;

import org.bukkit.entity.Player;

import org.bukkit.potion.PotionEffectType;



public enum PetType {



    LION("XyroVantix_911",            PotionEffectType.INCREASE_DAMAGE),

    RHINO("StickyRhino521",   PotionEffectType.ABSORPTION),

    CHEETAH("jaguarman351",   PotionEffectType.SPEED),

    CAGE("_Skoda_Octavia_",   null);



    private final String skullOwner;

    private final PotionEffectType effectType;



    PetType(String skullOwner, PotionEffectType effectType) {

        this.skullOwner = skullOwner;

        this.effectType = effectType;

    }



    public String getSkullOwner()          { return skullOwner; }

    public PotionEffectType getEffectType() { return effectType; }



    /** Max uses before the pet breaks. Level 1=40, 2=80, 3=120 */

    public int getMaxUses(int level) {

        return level * 40;

    }



    /** Cost to repair a broken pet back to full uses */

    public int getRepairCost(int level) {

        switch (level) {

            case 1:  return 500;

            case 2:  return 1500;

            case 3:  return 3000;

            default: return 500;

        }

    }



    public int getDurationSeconds(int level) {

        switch (this) {

            case LION:    return level == 1 ? 3  : (level == 2 ? 4  : 5);

            case RHINO:   return 30;

            case CHEETAH: return level == 1 ? 5  : (level == 2 ? 7  : 9);

            case CAGE:    return level == 1 ? 6  : (level == 2 ? 8  : 10);

            default:      return 5;

        }

    }



    public int getCageDurationTicks(int level) {

        switch (level) {

            case 1:  return 120;

            case 2:  return 160;

            case 3:  return 200;

            default: return 120;

        }

    }



    /**
     * S3 pass: pets are clutch buttons, not rotation staples. Upgrades improve
     * duration/hearts — never the cooldown — except Cage, which sharpens slightly.
     * Lion is retired (activation refused in PetManager); value kept for old items.
     */
    public int getCooldownSeconds(int level) {

        switch (this) {

            case LION:    return 300;

            case RHINO:   return 300;

            case CHEETAH: return 180;

            case CAGE:    return level == 1 ? 300 : (level == 2 ? 285 : 270);

            default:      return 120;

        }

    }



    public int getAmplifier(int level) {

        switch (this) {

            // Strength I — Strength II was too dominant in KitPvP fights.
            case LION:    return 0;

            case RHINO:   return level < 3 ? 1 : 2;

            case CHEETAH: return 2;

            default:      return 0;

        }

    }



    public String getDisplayColor() {

        switch (this) {

            case LION:    return "&c";

            case RHINO:   return "&7";

            case CHEETAH: return "&e";

            case CAGE:    return "&f";

            default:      return "&f";

        }

    }



    public String getDescription(int level) {

        switch (this) {

            case LION:    return "&7Grants &cStrength I &7for &f" + getDurationSeconds(level) + "s";

            case RHINO:   return "&7Grants &6Absorption &7(" + (level == 1 ? "3" : level == 2 ? "4" : "5") + " golden hearts)";

            case CHEETAH: return "&7Grants &aSpeed III &7for &f" + getDurationSeconds(level) + "s";

            case CAGE:    return "&7Traps last-hit enemy in a &fcage";

            default:      return "";

        }

    }



    /** One-time burst at the activator when a buff pet is used successfully. */

    public void playActivationParticles(Player player) {

        if (player == null || !player.isOnline() || this == CAGE) return;



        Location loc = player.getLocation().add(0, 1, 0);

        World world = loc.getWorld();

        if (world == null) return;



        switch (this) {

            case LION:

                world.playEffect(loc, Effect.FLAME, 0);

                world.spigot().playEffect(

                        loc, Effect.FIREWORKS_SPARK, 0, 0,

                        0.3f, 0.3f, 0.3f, 0.05f, 24, 16);

                break;

            case RHINO:

                world.playEffect(loc, Effect.HEART, 1);

                world.playEffect(loc.clone().add(0, 0.3, 0), Effect.HEART, 1);

                world.playEffect(loc.clone().add(0, -0.2, 0), Effect.SMOKE, 2);

                break;

            case CHEETAH:

                world.spigot().playEffect(

                        loc, Effect.FIREWORKS_SPARK, 0, 0,

                        0.6f, 0.4f, 0.6f, 0.12f, 40, 20);

                world.playEffect(loc, Effect.PORTAL, 0);

                break;

            default:

                break;

        }

    }



    public Sound getActivationSound() {

        switch (this) {

            case LION:    return Sound.ZOMBIE_INFECT;

            case RHINO:   return Sound.ANVIL_LAND;

            case CHEETAH: return Sound.ENDERMAN_TELEPORT;

            default:      return Sound.BAT_TAKEOFF;

        }

    }



    public float getActivationSoundVolume() {

        return this == RHINO ? 0.5f : 1f;

    }



    public float getActivationSoundPitch() {

        switch (this) {

            case LION:    return 1.2f;

            case RHINO:   return 1.4f;

            case CHEETAH: return 1.6f;

            default:      return 1.2f;

        }

    }

}


