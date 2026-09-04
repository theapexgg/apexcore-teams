package gg.theapex.core.tasks;

import gg.theapex.core.ApexCore;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads sidebar copy from {@code scoreboard.yml} for {@link BoardTask}.
 */
public final class ScoreboardConfig {

    private final ApexCore plugin;
    private FileConfiguration config;
    private final Map<String, String> defaults = new HashMap<String, String>();

    public ScoreboardConfig(ApexCore plugin) {
        this.plugin = plugin;
        seedDefaults();
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), "scoreboard.yml");
        if (!file.exists() && plugin.getResource("scoreboard.yml") != null) {
            plugin.saveResource("scoreboard.yml", false);
        }
        config = YamlConfiguration.loadConfiguration(file);
        migrateIpFooterToVoteParty(file);
        migrateMissingDtcKeys(file);
        migrateMissingMinigameKeys(file);
        migrateCoordLinesToXz(file);
    }

    public String title() {
        return raw("title");
    }

    public String detail() {
        return raw("detail-prefix");
    }

    public String seasonLine(String date) {
        return format("season-line", "date", date);
    }

    public String footer(String votes, String goal) {
        return format("footer", "votes", votes, "goal", goal);
    }

    public String format(String path, String... keyValues) {
        String text = raw(path);
        text = text.replace("{detail}", detail());
        if (keyValues != null) {
            for (int i = 0; i + 1 < keyValues.length; i += 2) {
                String key = keyValues[i];
                String value = keyValues[i + 1] == null ? "" : keyValues[i + 1];
                text = text.replace("{" + key + "}", value);
            }
        }
        return text;
    }

    private String raw(String path) {
        String fallback = defaults.get(path);
        if (fallback == null) fallback = path;
        if (config == null) return fallback;
        String value = config.getString(path);
        return value == null || value.isEmpty() ? fallback : value;
    }

    private void seedDefaults() {
        put("title", "&6&lAPEX &8┃ &c&lTeams");
        put("detail-prefix", "&f &7┃ ");
        put("season-line", "&7Season 3 &8┃&7 {date}");
        put("footer", "&7VoteParty &8┃ &e{votes}&7/&e{goal}");

        put("player.name", "&6&l{player}");
        put("player.kills", "{detail}&7Kills: &e{kills}");
        put("player.deaths", "{detail}&7Deaths: &e{deaths}");
        put("player.assists", "{detail}&7Assists: &e{assists}");
        put("player.kdr", "{detail}&7KDR: &e{kdr}");
        put("player.killstreak", "{detail}&7Killstreak: &e{streak}");
        put("player.balance", "{detail}&7Balance: &e${balance}");
        put("player.god-apple", "{detail}&7God Apple: {value}");

        put("combat.header", "&c&lCombat");
        put("combat.combat-tag", "{detail}&7Combat tag: {value}");

        put("clan.header", "&6&l{clan}");
        put("clan.ranking", "{detail}&7Ranking: &e#{rank}");
        put("clan.points", "{detail}&7Points: &e{points}");
        put("clan.no-team", "&6No Team");
        put("clan.no-team-hint-1", "{detail}&7Type &f/team");
        put("clan.no-team-hint-2", "{detail}&7to create one!");

        put("outpost.header", "&6&l{name}");
        put("outpost.capturing", "{detail}&7Capturing");
        put("outpost.bar", "{detail}&8[{bar}&8]");

        put("duel.header", "&6&lDUEL");
        put("duel.vs", "{detail}&7vs: &e{opponent}");
        put("duel.kit", "{detail}&7Kit: &e{kit}");
        put("duel.time", "{detail}&7Time: &e{time}");
        put("duel.wager", "{detail}&7Wager: &a${wager}");
        put("duel.spectating", "&7Spectating");
        put("duel.spectating-vs", "{detail}&e{p1} &8vs &e{p2}");

        put("wager.header", "&6&lRANKED");
        put("wager.vs", "{detail}&7vs: &e{opponent}");
        put("wager.time", "{detail}&7Time: &e{time}");
        put("wager.alive", "{detail}&7Alive: &a{us} &8vs &c{them}");
        put("wager.stake", "{detail}&7Stake: &e{stake} Pts");

        put("koth.status", "{detail}&7Status: {status}");
        put("koth.capper", "{detail}&7Capper: &6{name}");
        put("koth.capper-empty", "{detail}&7Capper: &8---");
        put("koth.capture", "{detail}&7Capture: &f{time}");
        put("koth.capture-empty", "{detail}&7Capture: &8---");
        put("koth.x", "{detail}&7X: &f{x}");
        put("koth.z", "{detail}&7Z: &f{z}");
        put("koth.time", "{detail}&7Time: &f{time}");
        put("koth.entry", "{detail}&e#{rank}: &6{name} &7({value})");
        put("koth.empty", "{detail}&7#{rank}: &8--- &7({value})");

        put("hardpoint.header", "&6&lHARDPOINT");
        put("hardpoint.zone", "{detail}&7Zone: &f{zone}");
        put("hardpoint.x", "{detail}&7X: &f{x}");
        put("hardpoint.z", "{detail}&7Z: &f{z}");
        put("hardpoint.rotate", "{detail}&7Rotate: &e{time}");
        put("hardpoint.ends", "{detail}&7Ends: &e{time}");

        put("dtc.header", "&6&lDTC");
        put("dtc.lives", "{detail}&7Lives: {color}{health}&7/&f{max}");
        put("dtc.x", "{detail}&7X: &f{x}");
        put("dtc.z", "{detail}&7Z: &f{z}");
        put("dtc.top", "{detail}&7#1: &6{name} &8- &d{breaks}");
        put("dtc.top-empty", "{detail}&7#1: &8---");

        put("kotl.header", "&e&lKing of the Ladder");
        put("kotl.time", "{detail}&7Time: &e{time}");
        put("kotl.x", "{detail}&7X: &f{x}");
        put("kotl.z", "{detail}&7Z: &f{z}");
        put("kotl.on-peak", "{detail}&7On peak: &a{seconds}s");
        put("kotl.climb", "{detail}&7Climb the iron peak!");

        put("boss.default-header", "&6&lBoss");
        put("boss.health", "{detail}&7Health: {health}");
        put("boss.detail", "{detail}{text}");

        put("oitc.header", "&e&lOITC");
        put("oitc.target", "{detail}&7Target: &c{target}");
        put("oitc.entry", "{detail}&f{name} &8- &c{kills}");

        put("relic.header", "&6&lRELIC");
        put("relic.target", "{detail}&7Hold to: &e{target}s");
        put("relic.time", "{detail}&7Time: &e{time}");
        put("relic.holder", "{detail}&7Holder: &6{name} &8- &e{seconds}s");
        put("relic.holder-empty", "{detail}&7Relic: &emid");
        put("relic.entry", "{detail}&f{name} &8- &e{seconds}s");

        put("hungergames.header", "&6&lHUNGER GAMES");
        put("hungergames.alive", "{detail}&7Alive: &f{alive}");
        put("hungergames.border", "{detail}&7Border: &f{border}");
        put("hungergames.grace", "{detail}&7Grace");
        put("hungergames.time", "{detail}&7Time: &e{time}");
        put("hungergames.refill", "{detail}&7Refill: &e{time}");
        put("hungergames.feast", "{detail}&6Feast");
        put("hungergames.deathmatch", "{detail}&cDeathmatch");

        put("lms.header", "&6&lLMS");
        put("lms.alive", "{detail}&7Alive: &f{alive}");
        put("lms.border", "{detail}&7Border: &f{border}");
        put("lms.time", "{detail}&7Time: &e{time}");

        put("tdm.header", "&6&lTDM");
        put("tdm.score", "{detail}&cRED {red} &8vs &9BLUE {blue}");
        put("tdm.time", "{detail}&7Time: &e{time}");
        put("tdm.team-red", "{detail}&7Team: &cRED");
        put("tdm.team-blue", "{detail}&7Team: &9BLUE");
        put("tdm.team-spec", "{detail}&7Team: &7Spec");
        put("tdm.alive", "{detail}&7Alive: &c{red} &8vs &9{blue}");

        put("minigame.waiting", "{detail}&7Waiting for players");
        put("minigame.starting", "{detail}&7Starts: &e{time}s");
        put("minigame.players", "{detail}&7Players: &f{joined}&7/&f{max}");
        put("minigame.map", "{detail}&7Map: &f{map}");
        put("minigame.entry", "{detail}&f{name}");

        put("ffa.header", "&b&lFFA");
        put("ffa.alive", "{detail}&7Alive: &f{alive}");
        put("ffa.time", "{detail}&7Time: &e{time}");

        put("sumo.header", "&6&lSUMO");
        put("sumo.vs", "{detail}&e{p1} &8vs &e{p2}");
        put("sumo.ready", "{detail}&7Get ready");
        put("sumo.fight", "{detail}&aFight!");
        put("sumo.next", "{detail}&7Next round");
        put("sumo.queue", "{detail}&7Queue: &f{queue}");

        put("spleef.header", "&b&lSPLEEF");
        put("spleef.alive", "{detail}&7Alive: &f{alive}");
        put("spleef.grace", "{detail}&7Grace");
        put("spleef.go", "{detail}&aDig!");

        put("blockparty.header", "&d&lBLOCK PARTY");
        put("blockparty.grace", "{detail}&7Get ready");
        put("blockparty.round", "{detail}&7Round: &f{round}");
        put("blockparty.color", "{detail}&7Stand: {color}");
        put("blockparty.time", "{detail}&7Time: &e{time}s");
        put("blockparty.alive", "{detail}&7Alive: &f{alive}");

        put("redrover.header", "&6&lRED ROVER");
        put("redrover.draft", "{detail}&7Draft");
        put("redrover.picking", "{detail}&7Picking: {team}");
        put("redrover.left", "{detail}&7Left: &f{left}");
        put("redrover.pick-time", "{detail}&7Pick: &e{time}s");
        put("redrover.score", "{detail}&cRED {red} &8vs &9BLUE {blue}");
        put("redrover.alive", "{detail}&7Alive: &c{red} &8vs &9{blue}");
        put("redrover.time", "{detail}&7Time: &e{time}");
        put("redrover.team-red", "{detail}&7Team: &cRED");
        put("redrover.team-blue", "{detail}&7Team: &9BLUE");
        put("redrover.team-spec", "{detail}&7Team: &7Spec");
    }

    private void put(String path, String value) {
        defaults.put(path, value);
    }

    /** Live scoreboard.yml from before DTC still gets the sidebar keys. */
    private void migrateMissingDtcKeys(File file) {
        if (config == null) return;
        if (config.getString("dtc.header") != null) return;
        config.set("dtc.header", defaults.get("dtc.header"));
        config.set("dtc.lives", defaults.get("dtc.lives"));
        config.set("dtc.x", defaults.get("dtc.x"));
        config.set("dtc.z", defaults.get("dtc.z"));
        config.set("dtc.top", defaults.get("dtc.top"));
        config.set("dtc.top-empty", defaults.get("dtc.top-empty"));
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not add DTC lines to scoreboard.yml: " + e.getMessage());
        }
    }

    /** Live scoreboard.yml from before minigame roster boards still gets the new keys. */
    private void migrateMissingMinigameKeys(File file) {
        if (config == null) return;
        String[] keys = new String[] {
                "minigame.entry",
                "oitc.entry",
                "relic.entry",
                "hungergames.refill",
                "hungergames.feast",
                "hungergames.deathmatch"
        };
        boolean changed = false;
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i];
            if (config.getString(key) == null && defaults.get(key) != null) {
                config.set(key, defaults.get(key));
                changed = true;
            }
        }
        if (!changed) return;
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not add minigame lines to scoreboard.yml: " + e.getMessage());
        }
    }

    /** Split At: x, y, z into X: / Z: so 1.8 sidebar lines fit. */
    private void migrateCoordLinesToXz(File file) {
        if (config == null) return;
        String[] sections = new String[] { "koth", "hardpoint", "dtc", "kotl" };
        boolean changed = false;
        for (int i = 0; i < sections.length; i++) {
            String section = sections[i];
            String xKey = section + ".x";
            String zKey = section + ".z";
            String atKey = section + ".at";
            if (config.getString(xKey) == null && defaults.get(xKey) != null) {
                config.set(xKey, defaults.get(xKey));
                changed = true;
            }
            if (config.getString(zKey) == null && defaults.get(zKey) != null) {
                config.set(zKey, defaults.get(zKey));
                changed = true;
            }
            if (config.getString(atKey) != null) {
                config.set(atKey, null);
                changed = true;
            }
        }
        if (!changed) return;
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not split scoreboard.yml coords: " + e.getMessage());
        }
    }

    /** Swap the old IP footer on disk so live scoreboard.yml picks up VoteParty without a manual edit. */
    private void migrateIpFooterToVoteParty(File file) {
        if (config == null) return;
        String footer = config.getString("footer");
        if (footer == null) return;
        String compact = footer.replace(" ", "").toLowerCase();
        if (!compact.equals("&7play.theapex.gg")) return;
        String next = defaults.get("footer");
        config.set("footer", next);
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not update scoreboard.yml footer: " + e.getMessage());
        }
    }
}
