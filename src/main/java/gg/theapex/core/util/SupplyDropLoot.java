package gg.theapex.core.util;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.SupplyCacheManager;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.Random;

/**
 * Shared loot for timed warzone supply caches ({@link gg.theapex.core.envoy.ApexEnvoy})
 * and player-placed supply signals ({@link gg.theapex.core.managers.SupplySignalManager}).
 * Loot tables are configured in {@code supply.yml} via {@link SupplyCacheManager}.
 */
public final class SupplyDropLoot {

    public enum Profile {
        ENVOY,
        SIGNAL;

        public SupplyCacheManager.Profile toManagerProfile() {
            return this == SIGNAL ? SupplyCacheManager.Profile.SIGNAL : SupplyCacheManager.Profile.ENVOY;
        }

        public static Profile fromManager(SupplyCacheManager.Profile profile) {
            return profile == SupplyCacheManager.Profile.SIGNAL ? SIGNAL : ENVOY;
        }
    }

    /**
     * Per-chest drop rarity. Higher rarities roll extra loot and multiply the
     * odds of the high-value tiers (lucky / jackpot / strength8).
     * Top hologram label is Jackpot — Legendary is reserved for sets / CE books.
     */
    public enum Rarity {
        COMMON("Common", ChatColor.WHITE, 0, 1.0),
        RARE("Rare", ChatColor.AQUA, 1, 1.25),
        LEGENDARY("Jackpot", ChatColor.GOLD, 2, 1.5);

        private final String display;
        private final ChatColor color;
        private final int extraRolls;
        private final double luckMultiplier;

        Rarity(String display, ChatColor color, int extraRolls, double luckMultiplier) {
            this.display = display;
            this.color = color;
            this.extraRolls = extraRolls;
            this.luckMultiplier = luckMultiplier;
        }

        public String getDisplay()         { return display; }
        public ChatColor getColor()        { return color; }
        public int getExtraRolls()         { return extraRolls; }
        public double getLuckMultiplier()  { return luckMultiplier; }
    }

    private SupplyDropLoot() {}

    private static SupplyCacheManager manager(ApexCore plugin) {
        return plugin.getSupplyCacheManager();
    }

    public static SupplyDropLoot.Rarity fillSignalChest(ApexCore plugin, Inventory inv, Random random) {
        SupplyCacheManager mgr = manager(plugin);
        if (mgr != null) {
            return mgr.fillSignalChest(inv, random);
        }
        return Rarity.COMMON;
    }

    public static void fillEnvoyChest(ApexCore plugin, Inventory inv, Random random, int rolls) {
        fillEnvoyChest(plugin, inv, random, rolls, Rarity.COMMON);
    }

    public static void fillEnvoyChest(ApexCore plugin, Inventory inv, Random random, int rolls, Rarity rarity) {
        SupplyCacheManager mgr = manager(plugin);
        if (mgr != null) {
            mgr.fillEnvoyChest(inv, random, rolls + rarity.getExtraRolls(), rarity.getLuckMultiplier());
        }
    }

    /** Weighted rarity roll for a supply chest (supply.yml {@code rarity-weights}). Top weight key is {@code legendary} (hologram: Jackpot). */
    public static Rarity rollRarity(ApexCore plugin, Random random) {
        return rollRarity(plugin, random, Profile.ENVOY);
    }

    public static Rarity rollRarity(ApexCore plugin, Random random, Profile profile) {
        SupplyCacheManager mgr = manager(plugin);
        return mgr != null ? mgr.rollDropRarity(random, profile.toManagerProfile()) : Rarity.COMMON;
    }

    public static RollOutcome roll(ApexCore plugin, Random random, Profile profile) {
        SupplyCacheManager mgr = manager(plugin);
        if (mgr == null) {
            return new RollOutcome(null, false, false);
        }
        return mgr.roll(random, profile.toManagerProfile());
    }

    public static void notifyLuckyPull(Player player, RollOutcome outcome) {
        if (player == null || outcome == null || !outcome.lucky) return;
        if (outcome.jackpot) {
            TitleUtils.sendActionBar(player, ChatColor.GOLD + "" + ChatColor.BOLD + "APEX"
                    + ChatColor.GRAY + " » " + ChatColor.YELLOW + "High-tier cache pull");
        } else {
            TitleUtils.sendActionBar(player, ChatColor.GOLD + "APEX"
                    + ChatColor.GRAY + " » " + ChatColor.WHITE + "Solid cache pull");
        }
    }

    public static final class RollOutcome {
        public final org.bukkit.inventory.ItemStack item;
        public final boolean lucky;
        public final boolean jackpot;

        public RollOutcome(org.bukkit.inventory.ItemStack item, boolean lucky, boolean jackpot) {
            this.item = item;
            this.lucky = lucky;
            this.jackpot = jackpot;
        }
    }
}
