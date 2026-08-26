package gg.theapex.core.duels;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.UUID;

/**
 * Frozen post-duel inventory for practice-style {@code /duel view}.
 * RAM-only; TTL owned by {@link gg.theapex.core.managers.DuelManager}.
 */
public final class DuelResultSnapshot {

    private final UUID uuid;
    private final String name;
    private final ItemStack[] contents;
    private final ItemStack[] armor;
    private final double health;
    private final double maxHealth;
    private final int food;
    private final Collection<PotionEffect> effects;
    private final int fightDurationSeconds;
    private final boolean winner;
    private final String opponentName;
    private final long createdAtMs;
    private final int healPots;

    private DuelResultSnapshot(UUID uuid, String name, ItemStack[] contents, ItemStack[] armor,
                               double health, double maxHealth, int food,
                               Collection<PotionEffect> effects, int fightDurationSeconds,
                               boolean winner, String opponentName, long createdAtMs, int healPots) {
        this.uuid = uuid;
        this.name = name;
        this.contents = contents;
        this.armor = armor;
        this.health = health;
        this.maxHealth = maxHealth;
        this.food = food;
        this.effects = effects;
        this.fightDurationSeconds = fightDurationSeconds;
        this.winner = winner;
        this.opponentName = opponentName;
        this.createdAtMs = createdAtMs;
        this.healPots = healPots;
    }

    public static DuelResultSnapshot capture(Player player, boolean winner, String opponentName,
                                             int fightDurationSeconds) {
        if (player == null) return null;
        ItemStack[] contents = deepClone(player.getInventory().getContents());
        ItemStack[] armor = deepClone(player.getInventory().getArmorContents());
        Collection<PotionEffect> effects = new ArrayList<PotionEffect>(player.getActivePotionEffects());
        int healPots = countHealPots(contents);
        return new DuelResultSnapshot(
                player.getUniqueId(),
                player.getName(),
                contents,
                armor,
                player.getHealth(),
                player.getMaxHealth(),
                player.getFoodLevel(),
                effects,
                Math.max(0, fightDurationSeconds),
                winner,
                opponentName == null ? "?" : opponentName,
                System.currentTimeMillis(),
                healPots
        );
    }

    private static int countHealPots(ItemStack[] contents) {
        int count = 0;
        if (contents == null) return 0;
        for (ItemStack stack : contents) {
            if (stack == null || stack.getType() != org.bukkit.Material.POTION) continue;
            try {
                Potion potion = Potion.fromItemStack(stack);
                if (potion != null && potion.getType() == PotionType.INSTANT_HEAL) {
                    count += Math.max(1, stack.getAmount());
                }
            } catch (Exception ignored) {
                // Non-standard potion data — skip
            }
        }
        return count;
    }

    private static ItemStack[] deepClone(ItemStack[] original) {
        if (original == null) return new ItemStack[0];
        ItemStack[] copy = new ItemStack[original.length];
        for (int i = 0; i < original.length; i++) {
            copy[i] = original[i] != null ? original[i].clone() : null;
        }
        return copy;
    }

    public UUID getUuid() { return uuid; }
    public String getName() { return name; }
    public ItemStack[] getContents() { return contents; }
    public ItemStack[] getArmor() { return armor; }
    public double getHealth() { return health; }
    public double getMaxHealth() { return maxHealth; }
    public int getFood() { return food; }
    public Collection<PotionEffect> getEffects() { return effects; }
    public int getFightDurationSeconds() { return fightDurationSeconds; }
    public boolean isWinner() { return winner; }
    public String getOpponentName() { return opponentName; }
    public long getCreatedAtMs() { return createdAtMs; }
    public int getHealPots() { return healPots; }

    public String formatDuration() {
        int s = fightDurationSeconds;
        int m = s / 60;
        int rem = s % 60;
        if (m > 0) return m + "m " + rem + "s";
        return rem + "s";
    }
}
