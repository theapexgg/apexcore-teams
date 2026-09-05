package gg.theapex.core.events;

import gg.theapex.core.ApexCore;

import java.util.Arrays;
import java.util.List;

/**
 * Fishing / silverfish contest placement Team Points.
 * {@code saveDefaultConfig()} never overwrites a live {@code config.yml}, so the
 * old 1000 / 800 jackpots stay on disk until this seed rewrite.
 */
public final class ContestPlacementPayouts {

    public static final int SEED_VERSION = 1;
    private static final String SEED_PATH = "events.contest-clan-points-seed";

    public static final double[] FISHING_CLAN_POINTS = {200.0, 120.0, 75.0, 45.0, 25.0};
    public static final double[] SILVERFISH_CLAN_POINTS = {150.0, 90.0, 55.0, 35.0, 20.0};

    private ContestPlacementPayouts() {}

    public static void migrateLiveConfig(ApexCore plugin) {
        if (plugin == null) return;
        int seed = plugin.getConfig().getInt(SEED_PATH, 0);
        if (seed >= SEED_VERSION) return;

        plugin.getConfig().set("events.fishingcontest.placement-clan-points",
                Arrays.asList(200, 120, 75, 45, 25));
        plugin.getConfig().set("events.silverfishcontest.placement-clan-points",
                Arrays.asList(150, 90, 55, 35, 20));
        plugin.getConfig().set(SEED_PATH, SEED_VERSION);
        plugin.saveConfig();
        plugin.getLogger().info("[Events] Contest Team Points seed " + seed + " -> " + SEED_VERSION
                + " (fishing 200 / silverfish 150).");
    }

    /**
     * Loads a placement list. When {@code capToDefaults} is true, each slot cannot
     * exceed the jar table so a stale 1000 / 800 live config cannot pay.
     */
    public static double[] load(ApexCore plugin, String path, double[] defaults, boolean capToDefaults) {
        if (defaults == null || defaults.length == 0) {
            return new double[0];
        }
        List<Double> configured = plugin.getConfig().getDoubleList(path);
        if (configured == null || configured.isEmpty()) {
            return defaults.clone();
        }
        double[] loaded = new double[configured.size()];
        for (int i = 0; i < configured.size(); i++) {
            double value = configured.get(i) != null ? configured.get(i).doubleValue() : 0.0;
            if (capToDefaults) {
                double cap = i < defaults.length ? defaults[i] : defaults[defaults.length - 1];
                if (value > cap) {
                    value = cap;
                }
            }
            loaded[i] = value;
        }
        return loaded;
    }
}
