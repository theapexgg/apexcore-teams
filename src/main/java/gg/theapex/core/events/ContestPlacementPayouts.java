package gg.theapex.core.events;

import gg.theapex.core.ApexCore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Fishing / silverfish contest placement Team Points. Live configs keep old
 * lists until this seed rewrite; payouts also cap to the jar table (0).
 */
public final class ContestPlacementPayouts {

    public static final int SEED_VERSION = 5;
    private static final String SEED_PATH = "events.contest-clan-points-seed";

    public static final double[] FISHING_CLAN_POINTS = {0.0, 0.0, 0.0, 0.0, 0.0};
    public static final double[] SILVERFISH_CLAN_POINTS = {0.0, 0.0, 0.0, 0.0, 0.0};

    private ContestPlacementPayouts() {}

    public static void migrateLiveConfig(ApexCore plugin) {
        if (plugin == null) return;
        int seed = plugin.getConfig().getInt(SEED_PATH, 0);
        if (seed >= SEED_VERSION) return;

        plugin.getConfig().set("events.fishingcontest.placement-clan-points",
                Arrays.asList(0, 0, 0, 0, 0));
        plugin.getConfig().set("events.silverfishcontest.placement-clan-points",
                Arrays.asList(0, 0, 0, 0, 0));
        plugin.getConfig().set("events.silverfishcontest.duration", 300);
        rewriteSilverfishBroadcast(plugin);
        plugin.getConfig().set(SEED_PATH, SEED_VERSION);
        plugin.saveConfig();
        plugin.getLogger().info("[Events] Contest seed " + seed + " -> " + SEED_VERSION
                + " (placements pay 0; silverfish 5 minutes; contest copy is cash).");
    }

    private static void rewriteSilverfishBroadcast(ApexCore plugin) {
        List<String> messages = new ArrayList<String>(
                plugin.getConfig().getStringList("autobroadcast.messages"));
        boolean changed = false;
        for (int i = 0; i < messages.size(); i++) {
            String line = messages.get(i);
            if (line == null) continue;
            String lower = line.toLowerCase(Locale.ENGLISH);
            if (lower.contains("silverfish") && (lower.contains("contest") || lower.contains("payout"))) {
                messages.set(i, "&f&lSILVERFISH &8» &7XP farm + quests in &fSilverfish Arena&7. Light star drops. Contests pay &acash&7.");
                changed = true;
            }
        }
        if (changed) {
            plugin.getConfig().set("autobroadcast.messages", messages);
        }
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
