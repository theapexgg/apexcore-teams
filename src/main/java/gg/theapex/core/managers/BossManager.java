package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.boss.BossDefinition;
import gg.theapex.core.boss.BossEvent;
import gg.theapex.core.boss.BossRarity;
import gg.theapex.core.boss.BossRewardService;
import gg.theapex.core.util.ContestDailyScheduler;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Owns boss module definitions, scheduling, and the active {@link BossEvent}.
 */
public class BossManager {

    public static final String PREFIX = ChatUtil.channel("BOSS");
    private static final String BOSSES_PATH = "boss.bosses";

    private final ApexCore plugin;
    private final BossRewardService rewardService;
    private final Map<String, BossDefinition> definitions = new LinkedHashMap<String, BossDefinition>();

    private BossEvent activeEvent;
    private BossDefinition activeDefinition;
    private BukkitTask scheduleTask;
    private final Map<UUID, BukkitTask> pendingTeleports = new HashMap<UUID, BukkitTask>();
    private ZonedDateTime lastScheduleCheck;
    private String lastFiredKey = "";
    private String lastAnnounceKey = "";

    private double eligibilityMinPercent = 1.0;
    private int eligibilityMinActiveSeconds = 90;

    public BossManager(ApexCore plugin) {
        this.plugin = plugin;
        this.rewardService = new BossRewardService(plugin);
        reload();
        startScheduler();
    }

    public BossRewardService getRewardService() { return rewardService; }

    public void reload() {
        plugin.reloadConfig();
        migrateS3LootTable();
        eligibilityMinPercent = plugin.getConfig().getDouble("boss.eligibility.min-boss-health-percent", 1.0);
        eligibilityMinActiveSeconds = plugin.getConfig().getInt("boss.eligibility.min-active-seconds", 90);

        definitions.clear();
        ConfigurationSection root = plugin.getConfig().getConfigurationSection(BOSSES_PATH);
        if (root == null || root.getKeys(false).isEmpty()) {
            seedDefaultBosses();
            root = plugin.getConfig().getConfigurationSection(BOSSES_PATH);
        }
        if (root != null) {
            for (String id : root.getKeys(false)) {
                BossDefinition def = loadDefinition(id, root.getConfigurationSection(id));
                if (def != null) definitions.put(def.getId(), def);
            }
        }
        persistRotationIndexes();
    }

    /** Reload definitions from disk without full plugin config reload (editor saves). */
    public void reloadDefinitions() {
        Map<String, Integer> rotation = new LinkedHashMap<String, Integer>();
        for (BossDefinition d : definitions.values()) {
            rotation.put(d.getId(), d.getSpawnRotationIndex());
        }
        definitions.clear();
        ConfigurationSection root = plugin.getConfig().getConfigurationSection(BOSSES_PATH);
        if (root != null) {
            for (String id : root.getKeys(false)) {
                BossDefinition def = loadDefinition(id, root.getConfigurationSection(id));
                if (def != null) {
                    if (rotation.containsKey(def.getId())) {
                        def.setSpawnRotationIndex(rotation.get(def.getId()));
                    }
                    definitions.put(def.getId(), def);
                }
            }
        }
    }

    public void saveDefinition(BossDefinition def) {
        if (def == null) return;
        String base = BOSSES_PATH + "." + def.getId() + ".";
        plugin.getConfig().set(base + "display-name", def.getDisplayName());
        plugin.getConfig().set(base + "plain-name", def.getPlainName());
        plugin.getConfig().set(base + "rarity", def.getRarity().configKey);
        if (def.isWitherSkeleton()) {
            plugin.getConfig().set(base + "entity-type", "WITHER_SKELETON");
        } else {
            plugin.getConfig().set(base + "entity-type", def.getEntityType().name());
        }
        plugin.getConfig().set(base + "health", def.getHealth());
        plugin.getConfig().set(base + "zone-radius", def.getZoneRadius());
        plugin.getConfig().set(base + "timeout-seconds", def.getTimeoutSeconds());
        plugin.getConfig().set(base + "announce-warning-seconds", def.getAnnounceWarningSeconds());
        plugin.getConfig().set(base + "enabled", def.isEnabled());
        plugin.getConfig().set(base + "koth-cooldown-minutes", def.getKothCooldownMinutes());
        plugin.getConfig().set(base + "schedule", new ArrayList<String>(def.getSchedule()));
        plugin.getConfig().set(base + "spawn-rotation-index", def.getSpawnRotationIndex());

        plugin.getConfig().set(base + "abilities.slam", def.isAbilitySlam());
        plugin.getConfig().set(base + "abilities.rage", def.isAbilityRage());
        plugin.getConfig().set(base + "abilities.guards", def.isAbilityGuards());
        plugin.getConfig().set(base + "abilities.shield", def.isAbilityShield());
        plugin.getConfig().set(base + "abilities.lightning", def.isAbilityLightning());
        plugin.getConfig().set(base + "abilities.pull", def.isAbilityPull());
        plugin.getConfig().set(base + "abilities.phases", def.isAbilityPhases());
        plugin.getConfig().set(base + "abilities.enrage", def.isAbilityEnrage());
        plugin.getConfig().set(base + "abilities.hazard", def.isAbilityHazard());

        plugin.getConfig().set(base + "use-global-rewards", def.isUseGlobalRewards());
        for (Map.Entry<String, Integer> e : def.getTeamPointsOverride().entrySet()) {
            plugin.getConfig().set(base + "team-rewards." + e.getKey() + ".clan-points", e.getValue());
        }
        for (Map.Entry<String, Integer> e : def.getTeamTokensOverride().entrySet()) {
            plugin.getConfig().set(base + "team-rewards." + e.getKey() + ".team-tokens", e.getValue());
        }

        // Spawns list (boss entity pads)
        plugin.getConfig().set(base + "spawns", null);
        List<Location> spawns = def.getSpawns();
        for (int i = 0; i < spawns.size(); i++) {
            Location loc = spawns.get(i);
            if (loc == null || loc.getWorld() == null) continue;
            String p = base + "spawns." + i + ".";
            plugin.getConfig().set(p + "world", loc.getWorld().getName());
            plugin.getConfig().set(p + "x", loc.getX());
            plugin.getConfig().set(p + "y", loc.getY());
            plugin.getConfig().set(p + "z", loc.getZ());
            plugin.getConfig().set(p + "yaw", (double) loc.getYaw());
            plugin.getConfig().set(p + "pitch", (double) loc.getPitch());
        }

        // Player teleport pads (/boss tp + hub)
        plugin.getConfig().set(base + "player-spawns", null);
        List<Location> playerSpawns = def.getPlayerSpawns();
        for (int i = 0; i < playerSpawns.size(); i++) {
            Location loc = playerSpawns.get(i);
            if (loc == null || loc.getWorld() == null) continue;
            String p = base + "player-spawns." + i + ".";
            plugin.getConfig().set(p + "world", loc.getWorld().getName());
            plugin.getConfig().set(p + "x", loc.getX());
            plugin.getConfig().set(p + "y", loc.getY());
            plugin.getConfig().set(p + "z", loc.getZ());
            plugin.getConfig().set(p + "yaw", (double) loc.getYaw());
            plugin.getConfig().set(p + "pitch", (double) loc.getPitch());
        }

        plugin.saveConfig();
        definitions.put(def.getId(), def);
    }

    public void deleteDefinition(String id) {
        if (id == null) return;
        plugin.getConfig().set(BOSSES_PATH + "." + id, null);
        plugin.saveConfig();
        definitions.remove(id.toLowerCase());
    }

    public BossDefinition createDefinition(String id) {
        if (id == null || id.trim().isEmpty()) return null;
        String clean = id.toLowerCase().replace(' ', '-').replaceAll("[^a-z0-9\\-_]", "");
        if (clean.isEmpty()) return null;
        if (definitions.containsKey(clean)) return definitions.get(clean);
        BossDefinition def = new BossDefinition(clean);
        def.setPlainName(clean.replace('-', ' '));
        def.setDisplayName("&a&l" + def.getPlainName());
        saveDefinition(def);
        return def;
    }

    private BossDefinition loadDefinition(String id, ConfigurationSection sec) {
        if (sec == null) return null;
        BossDefinition def = new BossDefinition(id);
        def.setDisplayName(sec.getString("display-name", "&a&l" + id));
        def.setPlainName(sec.getString("plain-name", stripColor(def.getDisplayName())));
        def.setRarity(BossRarity.fromKey(sec.getString("rarity", "standard")));
        String entityRaw = sec.getString("entity-type", "IRON_GOLEM");
        if (entityRaw == null) entityRaw = "IRON_GOLEM";
        entityRaw = entityRaw.toUpperCase();
        // 1.8 has no EntityType.WITHER_SKELETON — map to SKELETON + wither flag
        if ("WITHER_SKELETON".equals(entityRaw)) {
            def.setEntityType(EntityType.SKELETON);
            def.setWitherSkeleton(true);
        } else {
            try {
                def.setEntityType(EntityType.valueOf(entityRaw));
            } catch (IllegalArgumentException ex) {
                def.setEntityType(EntityType.IRON_GOLEM);
            }
            def.setWitherSkeleton(false);
        }
        def.setHealth(sec.getDouble("health", 12000));
        def.setZoneRadius(sec.getDouble("zone-radius", 45));
        def.setTimeoutSeconds(sec.getInt("timeout-seconds", 1500));
        def.setAnnounceWarningSeconds(sec.getInt("announce-warning-seconds", 0));
        def.setEnabled(sec.getBoolean("enabled", true));
        def.setKothCooldownMinutes(sec.getInt("koth-cooldown-minutes", 0));
        def.getSchedule().clear();
        def.getSchedule().addAll(sec.getStringList("schedule"));
        def.setSpawnRotationIndex(sec.getInt("spawn-rotation-index", 0));

        ConfigurationSection ab = sec.getConfigurationSection("abilities");
        if (ab != null) {
            def.setAbilitySlam(ab.getBoolean("slam", true));
            def.setAbilityRage(ab.getBoolean("rage", false));
            def.setAbilityGuards(ab.getBoolean("guards", false));
            def.setAbilityShield(ab.getBoolean("shield", false));
            def.setAbilityLightning(ab.getBoolean("lightning", false));
            def.setAbilityPull(ab.getBoolean("pull", false));
            def.setAbilityPhases(ab.getBoolean("phases", true));
            def.setAbilityEnrage(ab.getBoolean("enrage", false));
            def.setAbilityHazard(ab.getBoolean("hazard", false));
        } else {
            applyRarityAbilityDefaults(def);
        }

        def.setUseGlobalRewards(sec.getBoolean("use-global-rewards", true));
        ConfigurationSection tr = sec.getConfigurationSection("team-rewards");
        if (tr != null) {
            for (String rank : tr.getKeys(false)) {
                def.getTeamPointsOverride().put(rank, tr.getInt(rank + ".clan-points", 0));
                def.getTeamTokensOverride().put(rank, tr.getInt(rank + ".team-tokens", 0));
            }
        }

        def.getSpawns().clear();
        ConfigurationSection spawns = sec.getConfigurationSection("spawns");
        if (spawns != null) {
            for (String key : spawns.getKeys(false)) {
                Location loc = loadLocation(spawns.getConfigurationSection(key));
                if (loc != null) def.getSpawns().add(loc);
            }
        } else if (sec.contains("spawn.world")) {
            Location legacy = loadLocation(sec.getConfigurationSection("spawn"));
            if (legacy != null) def.getSpawns().add(legacy);
        }

        def.getPlayerSpawns().clear();
        ConfigurationSection playerSpawns = sec.getConfigurationSection("player-spawns");
        if (playerSpawns != null) {
            for (String key : playerSpawns.getKeys(false)) {
                Location loc = loadLocation(playerSpawns.getConfigurationSection(key));
                if (loc != null) def.getPlayerSpawns().add(loc);
            }
        }
        return def;
    }

    private void applyRarityAbilityDefaults(BossDefinition def) {
        switch (def.getRarity()) {
            case ELITE:
                def.setAbilitySlam(true);
                def.setAbilityShield(true);
                def.setAbilityLightning(true);
                def.setAbilityPull(true);
                def.setAbilityPhases(true);
                break;
            case APEX:
                def.setAbilitySlam(true);
                def.setAbilityGuards(true);
                def.setAbilityLightning(true);
                def.setAbilityHazard(true);
                def.setAbilityPhases(true);
                def.setAbilityEnrage(true);
                break;
            default:
                def.setAbilitySlam(true);
                def.setAbilityRage(true);
                def.setAbilityGuards(true);
                def.setAbilityPhases(true);
                break;
        }
    }

    private void seedDefaultBosses() {
        // Preserve legacy single spawn if present
        Location legacySpawn = null;
        if (plugin.getConfig().contains("boss.spawn.world")) {
            legacySpawn = loadLocation(plugin.getConfig().getConfigurationSection("boss.spawn"));
        } else if (plugin.getConfig().contains("boss.tiers.tier1.spawn.world")) {
            legacySpawn = loadLocation(plugin.getConfig().getConfigurationSection("boss.tiers.tier1.spawn"));
        }

        BossDefinition warlord = new BossDefinition("colosseum-warlord");
        warlord.setDisplayName("&a&lWarzone Warden");
        warlord.setPlainName("Warzone Warden");
        warlord.setRarity(BossRarity.STANDARD);
        warlord.setEntityType(EntityType.ZOMBIE);
        warlord.setHealth(12000);
        warlord.setZoneRadius(45);
        warlord.setTimeoutSeconds(1500);
        warlord.getSchedule().add("13:00");
        warlord.getSchedule().add("17:00");
        warlord.getSchedule().add("21:00");
        applyRarityAbilityDefaults(warlord);
        if (legacySpawn != null) warlord.getSpawns().add(legacySpawn.clone());

        BossDefinition sentinel = new BossDefinition("pantheon-sentinel");
        sentinel.setDisplayName("&5&lForge Colossus");
        sentinel.setPlainName("Forge Colossus");
        sentinel.setRarity(BossRarity.ELITE);
        sentinel.setEntityType(EntityType.IRON_GOLEM);
        sentinel.setHealth(20000);
        sentinel.setZoneRadius(50);
        sentinel.setTimeoutSeconds(1500);
        sentinel.setAnnounceWarningSeconds(300);
        sentinel.getSchedule().add("12:00");
        sentinel.getSchedule().add("20:00");
        applyRarityAbilityDefaults(sentinel);
        if (legacySpawn != null) sentinel.getSpawns().add(legacySpawn.clone());

        BossDefinition titan = new BossDefinition("apex-titan");
        titan.setDisplayName("&6&lEnd Warden");
        titan.setPlainName("End Warden");
        titan.setRarity(BossRarity.APEX);
        titan.setEntityType(EntityType.SKELETON);
        titan.setWitherSkeleton(true);
        titan.setHealth(32000);
        titan.setZoneRadius(60);
        titan.setTimeoutSeconds(1500);
        titan.setAnnounceWarningSeconds(300);
        titan.setKothCooldownMinutes(30);
        titan.getSchedule().add("21:00");
        applyRarityAbilityDefaults(titan);
        if (legacySpawn != null) titan.getSpawns().add(legacySpawn.clone());

        // Clear legacy tree then write modules
        plugin.getConfig().set("boss.tiers", null);
        plugin.getConfig().set("boss.schedule", null);
        plugin.getConfig().set("boss.zone-radius", null);
        plugin.getConfig().set("boss.timeout-seconds", null);
        plugin.getConfig().set("boss.min-contribution", null);
        plugin.getConfig().set("boss.rewards", null);
        plugin.getConfig().set("boss.spawn", null);

        plugin.getConfig().set("boss.eligibility.min-boss-health-percent", 1.0);
        plugin.getConfig().set("boss.eligibility.min-active-seconds", 90);
        plugin.getConfig().set("boss.rarity-multipliers.standard", 1.0);
        plugin.getConfig().set("boss.rarity-multipliers.elite", 1.5);
        plugin.getConfig().set("boss.rarity-multipliers.apex", 2.0);

        plugin.getConfig().set("boss.s3-loot-seed", 1);
        plugin.getConfig().set("boss.team-rewards.first.min-percent", 10);
        plugin.getConfig().set("boss.team-rewards.first.clan-points", 50);
        plugin.getConfig().set("boss.team-rewards.first.team-tokens", 60);
        plugin.getConfig().set("boss.team-rewards.first.money", 3000);
        plugin.getConfig().set("boss.team-rewards.second.min-percent", 7);
        plugin.getConfig().set("boss.team-rewards.second.clan-points", 25);
        plugin.getConfig().set("boss.team-rewards.second.team-tokens", 35);
        plugin.getConfig().set("boss.team-rewards.second.money", 1500);
        plugin.getConfig().set("boss.team-rewards.third.min-percent", 5);
        plugin.getConfig().set("boss.team-rewards.third.clan-points", 15);
        plugin.getConfig().set("boss.team-rewards.third.team-tokens", 20);
        plugin.getConfig().set("boss.team-rewards.third.money", 800);
        plugin.getConfig().set("boss.team-rewards.fourth.min-percent", 3);
        plugin.getConfig().set("boss.team-rewards.fourth.clan-points", 0);
        plugin.getConfig().set("boss.team-rewards.fourth.team-tokens", 12);
        plugin.getConfig().set("boss.team-rewards.fourth.money", 400);
        plugin.getConfig().set("boss.team-rewards.fifth.min-percent", 3);
        plugin.getConfig().set("boss.team-rewards.fifth.clan-points", 0);
        plugin.getConfig().set("boss.team-rewards.fifth.team-tokens", 8);
        plugin.getConfig().set("boss.team-rewards.fifth.money", 200);

        plugin.getConfig().set("boss.individual-rewards.first.min-percent", 5);
        plugin.getConfig().set("boss.individual-rewards.first.money", 3000);
        plugin.getConfig().set("boss.individual-rewards.first.key", "boss-premium");
        plugin.getConfig().set("boss.individual-rewards.first.keys", 1);
        plugin.getConfig().set("boss.individual-rewards.second.min-percent", 3);
        plugin.getConfig().set("boss.individual-rewards.second.money", 1800);
        plugin.getConfig().set("boss.individual-rewards.second.key", "boss");
        plugin.getConfig().set("boss.individual-rewards.second.keys", 1);
        plugin.getConfig().set("boss.individual-rewards.third.min-percent", 2);
        plugin.getConfig().set("boss.individual-rewards.third.money", 1000);
        plugin.getConfig().set("boss.individual-rewards.third.key", "boss");
        plugin.getConfig().set("boss.individual-rewards.third.keys", 1);
        plugin.getConfig().set("boss.individual-rewards.fourth.min-percent", 1.5);
        plugin.getConfig().set("boss.individual-rewards.fourth.money", 600);
        plugin.getConfig().set("boss.individual-rewards.fourth.key", "event");
        plugin.getConfig().set("boss.individual-rewards.fourth.keys", 1);
        plugin.getConfig().set("boss.individual-rewards.fifth.min-percent", 1);
        plugin.getConfig().set("boss.individual-rewards.fifth.money", 400);
        plugin.getConfig().set("boss.individual-rewards.fifth.key", "event");
        plugin.getConfig().set("boss.individual-rewards.fifth.keys", 1);
        plugin.getConfig().set("boss.individual-rewards.eligible.min-percent", 1);
        plugin.getConfig().set("boss.individual-rewards.kill.money", 600);

        plugin.getConfig().set("team-tokens.rewards.boss-team-first", 60);
        plugin.getConfig().set("team-tokens.rewards.boss-team-second", 35);
        plugin.getConfig().set("team-tokens.rewards.boss-team-third", 20);
        plugin.getConfig().set("team-tokens.rewards.boss-team-fourth", 12);
        plugin.getConfig().set("team-tokens.rewards.boss-team-fifth", 8);

        saveDefinition(warlord);
        saveDefinition(sentinel);
        saveDefinition(titan);
        plugin.saveConfig();
    }

    /**
     * Live {@code config.yml} is never overwritten from the jar. Cut boss Team Points
     * to a Bloodbath-sized sprinkle so PvE cannot pad Top Team.
     */
    private void migrateS3LootTable() {
        int seed = plugin.getConfig().getInt("boss.s3-loot-seed", 0);
        if (seed >= 1) {
            return;
        }
        plugin.getConfig().set("boss.team-rewards.first.clan-points", 50);
        plugin.getConfig().set("boss.team-rewards.second.clan-points", 25);
        plugin.getConfig().set("boss.team-rewards.third.clan-points", 15);
        plugin.getConfig().set("boss.team-rewards.fourth.clan-points", 0);
        plugin.getConfig().set("boss.team-rewards.fifth.clan-points", 0);

        ConfigurationSection bosses = plugin.getConfig().getConfigurationSection(BOSSES_PATH);
        if (bosses != null) {
            for (String id : bosses.getKeys(false)) {
                ConfigurationSection tr = bosses.getConfigurationSection(id + ".team-rewards");
                if (tr == null) {
                    continue;
                }
                tr.set("first.clan-points", 50);
                tr.set("second.clan-points", 25);
                tr.set("third.clan-points", 15);
                tr.set("fourth.clan-points", 0);
                tr.set("fifth.clan-points", 0);
            }
        }

        plugin.getConfig().set("boss.s3-loot-seed", 1);
        plugin.saveConfig();
        plugin.getLogger().info("[Boss] s3-loot-seed " + seed + " -> 1"
                + " (Team Points 50/25/15 sprinkle; keys and cache are the loot path).");
    }

    private void persistRotationIndexes() {
        for (BossDefinition def : definitions.values()) {
            plugin.getConfig().set(BOSSES_PATH + "." + def.getId() + ".spawn-rotation-index",
                    def.getSpawnRotationIndex());
        }
    }

    private void startScheduler() {
        if (scheduleTask != null) {
            scheduleTask.cancel();
            scheduleTask = null;
        }
        lastScheduleCheck = null;
        scheduleTask = new BukkitRunnable() {
            @Override public void run() {
                tickSchedule();
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void tickSchedule() {
        ZoneId zone = scheduleZone();
        ZonedDateTime now = ZonedDateTime.now(zone);
        ZonedDateTime from = lastScheduleCheck;
        lastScheduleCheck = now;
        String hhmm = String.format("%02d:%02d", now.getHour(), now.getMinute());

        for (BossDefinition def : definitions.values()) {
            if (!def.isEnabled()) continue;

            List<LocalTime> times = ContestDailyScheduler.parseTimes(def.getSchedule());
            for (LocalTime slot : times) {
                ZonedDateTime occ = ContestDailyScheduler.dueOccurrence(
                        slot, zone, from, now, ContestDailyScheduler.CATCH_UP_MILLIS);
                boolean inMinute = ContestDailyScheduler.inSlotMinute(slot, now);
                if (occ == null && !inMinute) continue;

                ZonedDateTime keyTime = occ != null ? occ : now;
                String key = keyTime.toLocalDate() + "@" + def.getId() + "@" + slot;
                if (key.equals(lastFiredKey)) continue;

                if (activeEvent != null && activeEvent.isAlive()) {
                    lastFiredKey = key;
                    continue;
                }
                if (!OnlinePopulation.allow(plugin, "BOSS")) {
                    return;
                }
                lastFiredKey = key;
                handleScheduledTrigger(def, hhmm);
                break;
            }

            int warnSecs = def.getAnnounceWarningSeconds();
            if (warnSecs > 0 && OnlinePopulation.enough(plugin)) {
                LocalTime warnTime = now.toLocalTime().plusSeconds(warnSecs)
                        .truncatedTo(ChronoUnit.MINUTES);
                String warnHhmm = String.format("%02d:%02d", warnTime.getHour(), warnTime.getMinute());
                if (def.getSchedule().contains(warnHhmm)) {
                    String announceKey = now.toLocalDate() + "@" + def.getId() + "@warn@" + warnHhmm;
                    if (!announceKey.equals(lastAnnounceKey)) {
                        lastAnnounceKey = announceKey;
                        broadcastPreAnnounce(def, warnSecs / 60);
                    }
                }
            }
        }
    }

    private void handleScheduledTrigger(BossDefinition def, String label) {
        if (activeEvent != null && activeEvent.isAlive()) return;
        spawnBoss(Bukkit.getConsoleSender(), def.getId(), "schedule/" + label);
    }

    private void broadcastPreAnnounce(BossDefinition def, int minutesOut) {
        String mins = minutesOut <= 1 ? "1 minute" : minutesOut + " minutes";
        ApexTheme.announceBossIncoming(def.getPlainName(), mins);
    }

    public boolean spawnBoss(CommandSender caller, String bossId, String label) {
        if (activeEvent != null && activeEvent.isAlive()) {
            caller.sendMessage(PREFIX + ChatUtil.color("&cA boss is already active (&e"
                    + activeDefinition.getPlainName() + "&c)."));
            return false;
        }
        BossDefinition def = getDefinition(bossId);
        if (def == null) {
            caller.sendMessage(PREFIX + ChatUtil.color("&cUnknown boss &e" + bossId));
            return false;
        }
        if (!def.isEnabled()) {
            caller.sendMessage(PREFIX + ChatUtil.color("&cThat boss module is disabled."));
            return false;
        }
        Location spawn = def.nextSpawn();
        if (spawn == null) {
            spawn = borrowSpawnFromOtherModule(def);
            if (spawn != null) {
                plugin.getLogger().info("[Boss] No pad for " + def.getId()
                        + " — borrowing fallback pad at "
                        + spawn.getWorld().getName() + " "
                        + (int) spawn.getX() + "," + (int) spawn.getY() + "," + (int) spawn.getZ());
            }
        }
        if (spawn == null) {
            caller.sendMessage(PREFIX + ChatUtil.color(
                    "&cNo spawn pads for &e" + def.getPlainName()
                            + "&c. Use &e/boss setlocation " + def.getId() + " &cor &e/boss edit"));
            return false;
        }
        if (def.getKothCooldownMinutes() > 0 && isKothBlocking()) {
            caller.sendMessage(PREFIX + ChatUtil.color("&cCannot spawn while KoTH is active."));
            return false;
        }

        // Persist rotated index
        plugin.getConfig().set(BOSSES_PATH + "." + def.getId() + ".spawn-rotation-index",
                def.getSpawnRotationIndex());
        plugin.saveConfig();

        activeDefinition = def;
        activeEvent = new BossEvent(plugin, this, def, spawn, label != null ? label : "manual");
        activeEvent.start();
        caller.sendMessage(PREFIX + ChatUtil.color("&aSpawned &e" + def.getPlainName()
                + ApexTypography.SEP_META + "&7" + label));
        return true;
    }

    public void stopBoss(CommandSender caller, String reason) {
        if (activeEvent == null || !activeEvent.isAlive()) {
            caller.sendMessage(PREFIX + ChatUtil.color("&cNo active boss."));
            return;
        }
        activeEvent.forceEnd(reason);
        caller.sendMessage(PREFIX + ChatUtil.color("&7Stopped: &e" + reason));
    }

    public void onEventEnd() {
        activeEvent = null;
        activeDefinition = null;
    }

    public void shutdown() {
        if (scheduleTask != null) {
            scheduleTask.cancel();
            scheduleTask = null;
        }
        for (BukkitTask task : pendingTeleports.values()) {
            if (task != null) task.cancel();
        }
        pendingTeleports.clear();
        if (activeEvent != null && activeEvent.isAlive()) {
            try { activeEvent.forceEnd("Server shutdown"); } catch (Exception ignored) {}
        }
        activeEvent = null;
        activeDefinition = null;
    }

    public void addSpawnAtFeet(BossDefinition def, Location loc, CommandSender sender) {
        if (def == null || loc == null) return;
        def.getSpawns().add(loc.clone());
        saveDefinition(def);
        sender.sendMessage(PREFIX + ChatUtil.color("&aBoss pad #" + def.getSpawns().size()
                + " saved for &e" + def.getPlainName()));
    }

    public void addPlayerSpawnAtFeet(BossDefinition def, Location loc, CommandSender sender) {
        if (def == null || loc == null) return;
        def.getPlayerSpawns().add(loc.clone());
        saveDefinition(def);
        sender.sendMessage(PREFIX + ChatUtil.color("&aPlayer TP #" + def.getPlayerSpawns().size()
                + " saved for &e" + def.getPlainName()
                + ApexTypography.SEP_META + "&7/boss tp uses these"));
    }

    public void setSpawnLocation(Location loc, String bossId, CommandSender sender) {
        BossDefinition def = getDefinition(bossId);
        if (def == null) {
            sender.sendMessage(PREFIX + ChatUtil.color("&cUnknown boss."));
            return;
        }
        if (def.getSpawns().isEmpty()) {
            def.getSpawns().add(loc.clone());
        } else {
            def.getSpawns().set(0, loc.clone());
        }
        saveDefinition(def);
        sender.sendMessage(PREFIX + ChatUtil.color("&aBoss pad updated for &e" + def.getPlainName()));
    }

    /**
     * 5s stand-still teleport to the live boss (player pads, else near boss pad).
     * Blocked while combat tagged.
     */
    public void teleportToActiveBoss(Player player) {
        if (player == null) return;
        if (plugin.getCombatManager() != null && plugin.getCombatManager().blockCombatTeleport(player)) {
            return;
        }
        if (!isActive() || activeDefinition == null || activeEvent == null) {
            player.sendMessage(PREFIX + ChatUtil.color("&cNo boss is live right now."));
            return;
        }
        Location dest = resolvePlayerTeleport(activeDefinition, activeEvent);
        if (dest == null || dest.getWorld() == null) {
            player.sendMessage(PREFIX + ChatUtil.color(
                    "&cNo player TP pads. Staff: &e/boss edit &7→ Spawns → Add player TP."));
            return;
        }
        startTeleportWarmup(player, dest, activeDefinition.getPlainName());
    }

    private Location resolvePlayerTeleport(BossDefinition def, BossEvent event) {
        if (def == null) return null;
        Location pad = def.randomPlayerSpawn();
        if (pad != null) return pad;
        // Fallback: near the live boss entity pad so Week 2 still works before staff set TPs
        Location bossPad = null;
        if (event != null && event.getBoss() != null) {
            bossPad = event.getBoss().getLocation();
        }
        if (bossPad == null) bossPad = def.peekSpawn();
        if (bossPad == null) return null;
        double ox = ThreadLocalRandom.current().nextDouble() * 6.0 - 3.0;
        double oz = ThreadLocalRandom.current().nextDouble() * 6.0 - 3.0;
        return bossPad.clone().add(ox, 0, oz);
    }

    private void startTeleportWarmup(final Player player, final Location dest, final String label) {
        cancelPendingTeleport(player);
        player.sendMessage(ChatColor.YELLOW + "Teleporting to " + label + " in "
                + ChatColor.RED + "5 seconds" + ChatColor.YELLOW + "... Do not move!");

        final Location startLoc = player.getLocation();
        final UUID uuid = player.getUniqueId();

        BukkitTask task = new BukkitRunnable() {
            int secondsLeft = 5;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    pendingTeleports.remove(uuid);
                    cancel();
                    return;
                }
                if (startLoc.distanceSquared(player.getLocation()) > 0.1) {
                    player.sendMessage(ChatColor.RED + "Teleport cancelled due to movement.");
                    player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                    pendingTeleports.remove(uuid);
                    cancel();
                    return;
                }
                if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) {
                    pendingTeleports.remove(uuid);
                    plugin.getCombatManager().sendCombatTeleportDenied(player);
                    cancel();
                    return;
                }
                if (!isActive()) {
                    player.sendMessage(PREFIX + ChatUtil.color("&cBoss ended — teleport cancelled."));
                    pendingTeleports.remove(uuid);
                    cancel();
                    return;
                }
                if (secondsLeft <= 0) {
                    player.teleport(dest);
                    player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
                    player.sendMessage(PREFIX + ChatUtil.color("&aTeleported to &e" + label + "&a."));
                    pendingTeleports.remove(uuid);
                    cancel();
                    return;
                }
                secondsLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        pendingTeleports.put(uuid, task);
    }

    public void cancelPendingTeleport(Player player) {
        if (player == null) return;
        BukkitTask task = pendingTeleports.remove(player.getUniqueId());
        if (task != null) task.cancel();
    }

    public boolean isInsideActiveBossZone(Location loc) {
        if (loc == null || !isActive() || activeEvent == null) return false;
        return activeEvent.isInsideZone(loc);
    }

    public boolean isActive() {
        return activeEvent != null && activeEvent.isAlive();
    }

    public BossEvent getActiveEvent() { return activeEvent; }
    public BossDefinition getActiveDefinition() { return activeDefinition; }

    /** Scoreboard header name. */
    public String getActiveTierName() {
        if (activeDefinition == null) return null;
        return activeDefinition.coloredName();
    }

    public String getActiveBossDisplayName() { return getActiveTierName(); }

    public String getScoreboardLine() {
        if (activeEvent == null || !activeEvent.isAlive()) return null;
        return activeEvent.getScoreboardLine();
    }

    public double getEligibilityMinPercent() { return eligibilityMinPercent; }
    public int getEligibilityMinActiveSeconds() { return eligibilityMinActiveSeconds; }

    public BossDefinition getDefinition(String id) {
        if (id == null) return null;
        return definitions.get(id.toLowerCase());
    }

    public Collection<BossDefinition> getDefinitions() {
        return definitions.values();
    }

    public List<String> getDefinitionIds() {
        return new ArrayList<String>(definitions.keySet());
    }

    public ApexCore getPlugin() { return plugin; }

    /** Seconds until the next scheduled enabled boss across all modules. */
    public long getNextScheduleSeconds() {
        LocalTime now = ZonedDateTime.now(scheduleZone()).toLocalTime();
        int nowSec = now.toSecondOfDay();
        int best = Integer.MAX_VALUE;
        for (BossDefinition def : definitions.values()) {
            if (!def.isEnabled()) continue;
            for (String hhmm : def.getSchedule()) {
                int sec = parseHhmm(hhmm);
                if (sec < 0) continue;
                int delta = sec - nowSec;
                if (delta <= 0) delta += 86400;
                if (delta < best) best = delta;
            }
        }
        return best == Integer.MAX_VALUE ? -1 : best;
    }

    private ZoneId scheduleZone() {
        return ContestDailyScheduler.parseZone(
                plugin.getConfig().getString("team-sprints.timezone", "Europe/Berlin"));
    }

    public String getNextBossSummary() {
        long sec = getNextScheduleSeconds();
        if (sec < 0) return "None scheduled";
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        if (h > 0) return h + "h " + m + "m";
        return m + "m";
    }

    /**
     * Week 2 fallback: if this module has no pad, borrow another module's pad
     * so Elite/Apex can still run on the Warzone Warden arena.
     */
    private Location borrowSpawnFromOtherModule(BossDefinition forDef) {
        if (forDef == null) return null;
        for (BossDefinition other : definitions.values()) {
            if (other == null || other.getId().equals(forDef.getId())) continue;
            if (other.getSpawns().isEmpty()) continue;
            Location loc = other.peekSpawn();
            if (loc != null && loc.getWorld() != null) return loc.clone();
        }
        return null;
    }

    private boolean isKothBlocking() {
        return plugin.getKothManager() != null && plugin.getKothManager().getActiveKoth() != null;
    }

    private Location loadLocation(ConfigurationSection sec) {
        if (sec == null || !sec.contains("world")) return null;
        World w = Bukkit.getWorld(sec.getString("world"));
        if (w == null) return null;
        return new Location(w,
                sec.getDouble("x"),
                sec.getDouble("y"),
                sec.getDouble("z"),
                (float) sec.getDouble("yaw", 0),
                (float) sec.getDouble("pitch", 0));
    }

    private static int parseHhmm(String hhmm) {
        if (hhmm == null || !hhmm.contains(":")) return -1;
        try {
            String[] p = hhmm.split(":");
            return Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60;
        } catch (Exception ex) {
            return -1;
        }
    }

    private static String stripColor(String s) {
        if (s == null) return "Boss";
        return ChatUtil.color(s).replaceAll("(?i)§[0-9a-fk-or]", "").trim();
    }
}
