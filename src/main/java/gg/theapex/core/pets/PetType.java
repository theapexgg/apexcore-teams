package gg.theapex.core.pets;

import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

import java.util.UUID;

public enum PetType {

    LION("ApexLion", "718273ca-c10c-4f8d-b9c2-2305b1b7ae0e",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOGYxODBmYThjN2I2YzljNWE5ZjhlOTk4ZDU3NDY4ODRjNzc4NDE0NzRkOWYyMDA3NzliOGQ2YWE4YjZkMTU0NyJ9fX0=",
            PotionEffectType.INCREASE_DAMAGE),
    RHINO("StickyRhino521", "8a11b200-0214-42a9-99a2-051c4aceac1c",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMTk3MzBlODgxYWQ0ZjQzYjc0Y2E1MTVmYWEzN2MwNmU1NjFhNjhlNjFiYTVkNmFmNDkwNDk5ZGQzNjhhZjQ0YSJ9fX0=",
            PotionEffectType.ABSORPTION),
    CHEETAH("jaguarman351", "44971b77-68de-4220-b434-c7297f326bea",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvODkwYzZjZTA1NzRiNmI5MDlhOTRhYjNhYTBhZmFiOTVlNmI5MzU2MWI0ZWEyNTVlYjcwMTE3ZDg0ZTUyMzM4MyJ9fX0=",
            PotionEffectType.SPEED),
    CAGE("ApexCage", "2f8a1c4e-6b9d-4e73-a5c0-1d8e4b7f2a90",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOWJhZGYwMDU3NTdlZjRhNGM2NGFkYmE1MmMwN2Q5ZjVhODhjY2YxMTRiOWRkMDk5YmRhNzVmNWQyZGE1YjIxNyJ9fX0=",
            null);

    private final String skullOwner;
    private final UUID skullId;
    private final String skullTexture;
    private final PotionEffectType effectType;

    PetType(String skullOwner, String skullId, String skullTexture, PotionEffectType effectType) {
        this.skullOwner = skullOwner;
        this.skullId = UUID.fromString(skullId);
        this.skullTexture = skullTexture;
        this.effectType = effectType;
    }

    public String getSkullOwner() { return skullOwner; }
    public UUID getSkullId() { return skullId; }
    public String getSkullTexture() { return skullTexture; }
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
            case CAGE:    return level == 1 ? 4  : (level == 2 ? 5  : 6);
            default:      return 5;
        }
    }

    public int getCageDurationTicks(int level) {
        return getDurationSeconds(level) * 20;
    }

    /**
     * After a successful cage, the victim cannot be recaged by anyone.
     * Matches caster CD so a second pet cannot land while their god is still down.
     */
    public static int getCageVictimImmunitySeconds() {
        return 120;
    }

    /**
     * S3 pass: pets are clutch buttons, not rotation staples. Upgrades improve
     * duration/hearts — never the cooldown. Lion is retired (activation refused
     * in PetManager); value kept for old items.
     */
    public int getCooldownSeconds(int level) {
        switch (this) {
            case LION:    return 120;
            case RHINO:   return 300;
            case CHEETAH: return 180;
            // Behind god apple (105s) so a recast cannot land while their god is still down.
            case CAGE:    return 120;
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
            case CAGE:    return "&7Traps last-hit enemy in a &fcage &7for &f"
                    + getDurationSeconds(level) + "s&7. Can't recage for &f"
                    + getCageVictimImmunitySeconds() + "s";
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
