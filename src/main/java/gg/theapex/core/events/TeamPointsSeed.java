package gg.theapex.core.events;

import gg.theapex.core.ApexCore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Live {@code config.yml} is never overwritten by {@code saveDefaultConfig()}.
 * Team Points belong on fight objectives; this seed zeros farmable PvE leaks
 * and keeps minigame wins as a small once-per-team sprinkle.
 */
public final class TeamPointsSeed {

    public static final int VERSION = 4;
    private static final String PATH = "clan-points.table-seed";

    private TeamPointsSeed() {}

    public static void migrate(ApexCore plugin) {
        if (plugin == null) return;
        ContestPlacementPayouts.migrateLiveConfig(plugin);

        int seed = plugin.getConfig().getInt(PATH, 0);
        if (seed >= VERSION) return;

        if (seed < 3) {
            plugin.getConfig().set("clan-points.minigame-win", 0);
            plugin.getConfig().set("clan-points.kotl-win", 0);
            plugin.getConfig().set("clan-points.chat-game-win", 0);
            plugin.getConfig().set("clan-points.chat-game-win-streak", 0);
            plugin.getConfig().set("clan-points.quest-easy", 0);
            plugin.getConfig().set("clan-points.quest-normal", 0);
            plugin.getConfig().set("clan-points.quest-hard", 0);
            plugin.getConfig().set("clan-points.quest-weekly", 0);
            plugin.getConfig().set("clan-points.fishing-rare", 0);
            plugin.getConfig().set("clan-points.fishing-super-rare", 0);
            plugin.getConfig().set("clan-points.fishing-legendary", 0);
            plugin.getConfig().set("clan-points.vote", 0);
            plugin.getConfig().set("clan-points.fishing-catch", 0);
            plugin.getConfig().set("clan-points.pvp-kill", 0);
            plugin.getConfig().set("clan-points.pvp-death", 0);
            plugin.getConfig().set("clan-points.silvermite-kill", 0);

            plugin.getConfig().set("bloodbath.rewards.first.clan-points", 50);
            plugin.getConfig().set("bloodbath.rewards.second.clan-points", 25);
            plugin.getConfig().set("bloodbath.rewards.third.clan-points", 15);
            plugin.getConfig().set("bloodbath.rewards.clan-points", Arrays.asList(50, 25, 15));

            List<String> weekly = new ArrayList<String>(plugin.getConfig().getStringList("team-sprints.weekly-sources"));
            if (weekly.isEmpty()) {
                weekly.addAll(Arrays.asList(
                        "koth-", "citadel-", "clash-", "hardpoint-", "dtc-",
                        "boss-", "bloodbath", "target-event", "locked-airdrop", "clanwar-"));
            }
            weekly.remove("fishing-contest");
            weekly.remove("silverfish-contest");
            if (!containsPrefix(weekly, "well-")) {
                weekly.add("well-");
            }
            plugin.getConfig().set("team-sprints.weekly-sources", weekly);
        }

        if (seed < 4) {
            plugin.getConfig().set("clan-points.minigame-win", 25);
            List<String> weekly = new ArrayList<String>(plugin.getConfig().getStringList("team-sprints.weekly-sources"));
            if (!containsPrefix(weekly, "minigame-win")) {
                weekly.add("minigame-win");
                plugin.getConfig().set("team-sprints.weekly-sources", weekly);
            }
        }

        plugin.getConfig().set(PATH, VERSION);
        plugin.saveConfig();
        plugin.getLogger().info("[Team Points] table-seed " + seed + " -> " + VERSION
                + " (minigame win 25 once per team; contests stay 0).");
    }

    private static boolean containsPrefix(List<String> weekly, String prefix) {
        for (String raw : weekly) {
            if (raw != null && raw.trim().equalsIgnoreCase(prefix)) return true;
        }
        return false;
    }
}
