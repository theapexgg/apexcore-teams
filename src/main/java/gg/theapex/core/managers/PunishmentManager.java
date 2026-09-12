package gg.theapex.core.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.network.NetworkCorePunishmentBridge;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.*;
import java.lang.reflect.Type;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class PunishmentManager {

    private final ApexCore plugin;
    private Map<String, List<Punishment>> historyCache = new ConcurrentHashMap<>();

    private final Map<String, List<Long>> ladders = new LinkedHashMap<>();
    private final Map<String, List<Long>> muteLadders = new LinkedHashMap<>();
    private final Map<String, Long> banTemplates  = new LinkedHashMap<>();
    private final Map<String, Long> muteTemplates = new LinkedHashMap<>();

    private String blacklistKickMessage =
            "&c&lBLACKLISTED\n\n&7You are not allowed on this server.";

    private String anticheatIssuer = "AntiCheat";

    private final List<String> announceMuteLines = new ArrayList<>();
    private final List<String> announceBlacklistLines = new ArrayList<>();
    private final List<String> announceKickLines = new ArrayList<>();
    private final List<String> announceWarnLines = new ArrayList<>();
    private boolean announceEnabled = true;

    private final Gson gson;
    private final File dataFile;
    private final File blacklistedIpsFile;
    /** ip -> UUID strings of blacklisted accounts that used that IP */
    private Map<String, Set<String>> blacklistedIpsByIp = new ConcurrentHashMap<>();
    private final NetworkCorePunishmentBridge networkCore;
    private final Set<String> hydratedHistory = ConcurrentHashMap.newKeySet();

    public PunishmentManager(ApexCore plugin) {
        this.plugin   = plugin;
        this.gson     = new GsonBuilder().setPrettyPrinting().create();
        this.dataFile = new File(plugin.getDataFolder(), "data/punishments.json");
        this.blacklistedIpsFile = new File(plugin.getDataFolder(), "data/blacklisted_ips.json");
        this.networkCore = new NetworkCorePunishmentBridge(plugin);
        loadConfig();
        loadData();
        loadBlacklistedIps();
        reconcileBlacklistedIps();
        if (this.networkCore.isUsingNetworkCore()) {
            plugin.getLogger().info("Punishment records sync through NetworkCore. Staff /punish lives on ApexCore.");
        }
    }

    public void startNetworkSync() {
        if (!this.networkCore.isUsingNetworkCore()) {
            return;
        }
        this.networkCore.start(new NetworkCorePunishmentBridge.RemoteHandler() {
            @Override
            public void onRemote(String action, String sourceNode, Punishment punishment) {
                applyRemote(action, sourceNode, punishment);
            }
        });
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                final List<Punishment> actives = networkCore.listActive(null, 5000);
                plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
                    @Override
                    public void run() {
                        mergeNetworkActives(actives);
                    }
                });
            }
        });
    }

    public void shutdownNetworkSync() {
        this.networkCore.stop();
    }

    public NetworkCorePunishmentBridge networkCore() {
        return this.networkCore;
    }

    private void loadConfig() {
        File file = new File(plugin.getDataFolder(), "punishments.yml");
        if (!file.exists()) {
            if (plugin.getResource("punishments.yml") != null)
                plugin.saveResource("punishments.yml", false);
        }

        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        banTemplates.clear();
        muteTemplates.clear();
        ladders.clear();
        muteLadders.clear();

        if (config.contains("ladders")) {
            for (String cat : config.getConfigurationSection("ladders").getKeys(false)) {
                List<String> steps = config.getStringList("ladders." + cat);
                List<Long> durations = new ArrayList<>();
                for (String s : steps) durations.add(parseDuration(s));
                ladders.put(cat, durations);
            }
        }

        if (config.contains("mute-ladders")) {
            for (String cat : config.getConfigurationSection("mute-ladders").getKeys(false)) {
                List<String> steps = config.getStringList("mute-ladders." + cat);
                List<Long> durations = new ArrayList<>();
                for (String s : steps) durations.add(parseDuration(s));
                muteLadders.put(cat, durations);
            }
        }

        if (config.contains("bans")) {
            for (String key : config.getConfigurationSection("bans").getKeys(false))
                banTemplates.put(key, parseDuration(config.getString("bans." + key)));
        }
        if (config.contains("mutes")) {
            for (String key : config.getConfigurationSection("mutes").getKeys(false))
                muteTemplates.put(key, parseDuration(config.getString("mutes." + key)));
        }

        blacklistKickMessage = config.getString("blacklist.kick-message", blacklistKickMessage);
        anticheatIssuer = plugin.getConfig().getString("punishments.anticheat-issuer", "AntiCheat");

        announceMuteLines.clear();
        announceBlacklistLines.clear();
        announceKickLines.clear();
        announceWarnLines.clear();
        announceEnabled = config.getBoolean("announce.enabled", true);
        announceMuteLines.addAll(config.getStringList("announce.mute"));
        announceBlacklistLines.addAll(config.getStringList("announce.blacklist"));
        announceKickLines.addAll(config.getStringList("announce.kick"));
        announceWarnLines.addAll(config.getStringList("announce.warn"));
    }

    private void loadData() {
        if (!dataFile.exists()) return;
        try (FileReader reader = new FileReader(dataFile)) {
            Type type = new TypeToken<ConcurrentHashMap<String, List<Punishment>>>(){}.getType();
            Map<String, List<Punishment>> loaded = gson.fromJson(reader, type);
            if (loaded != null) this.historyCache = new ConcurrentHashMap<>(loaded);
        } catch (IOException e) {
            plugin.getLogger().severe("[PunishmentManager] Failed to load data: " + e.getMessage());
        }
    }

    public void saveData() {
        if (!dataFile.getParentFile().exists()) dataFile.getParentFile().mkdirs();
        try (FileWriter writer = new FileWriter(dataFile)) {
            gson.toJson(historyCache, writer);
        } catch (IOException e) {
            plugin.getLogger().severe("[PunishmentManager] Failed to save data: " + e.getMessage());
        }
    }

    private void loadBlacklistedIps() {
        if (!blacklistedIpsFile.exists()) return;
        try (FileReader reader = new FileReader(blacklistedIpsFile)) {
            Type type = new TypeToken<ConcurrentHashMap<String, Set<String>>>(){}.getType();
            Map<String, Set<String>> loaded = gson.fromJson(reader, type);
            if (loaded != null) {
                blacklistedIpsByIp = new ConcurrentHashMap<>();
                for (Map.Entry<String, Set<String>> entry : loaded.entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) continue;
                    blacklistedIpsByIp.put(entry.getKey(), ConcurrentHashMap.newKeySet());
                    blacklistedIpsByIp.get(entry.getKey()).addAll(entry.getValue());
                }
            }
        } catch (IOException e) {
            plugin.getLogger().severe("[PunishmentManager] Failed to load blacklisted IPs: " + e.getMessage());
        }
    }

    private void saveBlacklistedIps() {
        if (!blacklistedIpsFile.getParentFile().exists()) blacklistedIpsFile.getParentFile().mkdirs();
        try (FileWriter writer = new FileWriter(blacklistedIpsFile)) {
            gson.toJson(blacklistedIpsByIp, writer);
        } catch (IOException e) {
            plugin.getLogger().severe("[PunishmentManager] Failed to save blacklisted IPs: " + e.getMessage());
        }
    }

    /** Drop stale IP entries and re-index active blacklists after startup. */
    private void reconcileBlacklistedIps() {
        Iterator<Map.Entry<String, Set<String>>> it = blacklistedIpsByIp.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Set<String>> entry = it.next();
            entry.getValue().removeIf(uuidStr -> {
                try {
                    return !isBlacklisted(UUID.fromString(uuidStr));
                } catch (IllegalArgumentException ex) {
                    return true;
                }
            });
            if (entry.getValue().isEmpty()) it.remove();
        }

        for (Punishment p : getAllActive(Punishment.Type.BLACKLIST)) {
            registerBlacklistIps(p.getTargetID(), p.getTargetName(), Bukkit.getPlayer(p.getTargetID()));
        }
    }

    public void registerBlacklistIps(UUID uuid, String name, Player onlineOrNull) {
        if (uuid == null) return;
        String uuidStr = uuid.toString();
        Set<String> ips = collectKnownIps(uuid, name, onlineOrNull);
        if (ips.isEmpty()) return;

        for (String ip : ips) {
            blacklistedIpsByIp.computeIfAbsent(ip, k -> ConcurrentHashMap.newKeySet()).add(uuidStr);
        }
        saveBlacklistedIps();
    }

    public void unregisterBlacklistIps(UUID uuid) {
        if (uuid == null) return;
        String uuidStr = uuid.toString();
        boolean changed = false;
        Iterator<Map.Entry<String, Set<String>>> it = blacklistedIpsByIp.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Set<String>> entry = it.next();
            if (entry.getValue().remove(uuidStr)) {
                changed = true;
                if (entry.getValue().isEmpty()) it.remove();
            }
        }
        if (changed) saveBlacklistedIps();
    }

    public boolean isIpBlacklisted(String ip) {
        if (ip == null || ip.isEmpty()) return false;
        Set<String> uuids = blacklistedIpsByIp.get(ip);
        if (uuids == null || uuids.isEmpty()) return false;
        for (String uuidStr : uuids) {
            try {
                if (isBlacklisted(UUID.fromString(uuidStr))) return true;
            } catch (IllegalArgumentException ignored) {
            }
        }
        return false;
    }

    public Punishment getBlacklistForIp(String ip) {
        if (ip == null || ip.isEmpty()) return null;
        Set<String> uuids = blacklistedIpsByIp.get(ip);
        if (uuids == null || uuids.isEmpty()) return null;
        for (String uuidStr : uuids) {
            try {
                Punishment bl = getActivePunishment(UUID.fromString(uuidStr), Punishment.Type.BLACKLIST);
                if (bl != null) return bl;
            } catch (IllegalArgumentException ignored) {
            }
        }
        return null;
    }

    private Set<String> collectKnownIps(UUID uuid, String name, Player onlineOrNull) {
        Set<String> ips = new LinkedHashSet<>();
        if (onlineOrNull != null && onlineOrNull.getAddress() != null
                && onlineOrNull.getAddress().getAddress() != null) {
            String ip = onlineOrNull.getAddress().getAddress().getHostAddress();
            if (ip != null && !ip.isEmpty()) ips.add(ip);
        }
        if (plugin.getAltManager() != null) {
            for (String ip : plugin.getAltManager().getKnownIps(uuid, name)) {
                if (ip != null && !ip.isEmpty()) ips.add(ip);
            }
        }
        return ips;
    }

    public long getNextDuration(UUID targetUUID, String category, Punishment.Type type) {
        Map<String, List<Long>> ladderMap = type == Punishment.Type.MUTE ? muteLadders : ladders;
        if (ladderMap.containsKey(category)) {
            int offenses = getPastOffenses(targetUUID, category);
            List<Long> ladder = ladderMap.get(category);
            int tier = Math.min(offenses, ladder.size() - 1);
            return ladder.get(tier);
        }
        if (type == Punishment.Type.BAN)  return banTemplates.getOrDefault(category, -1L);
        if (type == Punishment.Type.MUTE) return muteTemplates.getOrDefault(category, -1L);
        return 0L;
    }

    public int getNextTier(UUID targetUUID, String category, Punishment.Type type) {
        Map<String, List<Long>> ladderMap = type == Punishment.Type.MUTE ? muteLadders : ladders;
        if (!ladderMap.containsKey(category)) return 1;
        int offenses = getPastOffenses(targetUUID, category);
        int tier = Math.min(offenses, ladderMap.get(category).size() - 1);
        return tier + 1;
    }

    public int getNextTier(UUID targetUUID, String category) {
        return getNextTier(targetUUID, category, Punishment.Type.BAN);
    }

    public int getLadderSize(String category, Punishment.Type type) {
        Map<String, List<Long>> ladderMap = type == Punishment.Type.MUTE ? muteLadders : ladders;
        return ladderMap.containsKey(category) ? ladderMap.get(category).size() : 1;
    }

    public int getLadderSize(String category) {
        return getLadderSize(category, Punishment.Type.BAN);
    }

    private int getPastOffenses(UUID uuid, String category) {
        return (int) getHistory(uuid).stream()
                .filter(p -> p.isCountsTowardLadder()
                        && (p.getReason().startsWith(category) || p.getReason().equals(category)))
                .count();
    }

    public void issueLadderPunishment(String targetName, UUID targetUUID,
                                      CommandSender issuer, Punishment.Type type, String category) {
        long duration = getNextDuration(targetUUID, category, type);
        int tier = getNextTier(targetUUID, category, type);
        String reason = category + " (Tier " + tier + ")";
        UUID issuerId = issuer instanceof Player ? ((Player) issuer).getUniqueId() : null;
        issuePunishment(targetName, targetUUID, issuer.getName(), issuerId, type, reason, duration);
        issuer.sendMessage(ChatUtil.color(staffLadderIssueMessage(type, targetName, category, duration)));
    }

    public void issueLadderPunishment(String targetName, UUID targetUUID,
                                      String issuerName, Punishment.Type type, String category) {
        long duration = getNextDuration(targetUUID, category, type);
        int tier = getNextTier(targetUUID, category, type);
        String reason = category + " (Tier " + tier + ")";
        issuePunishment(targetName, targetUUID, issuerName, type, reason, duration);
    }

    public void issuePunishment(String targetName, UUID targetUUID,
                                CommandSender issuer, Punishment.Type type,
                                String reason, long duration) {
        UUID issuerId = issuer instanceof Player ? ((Player) issuer).getUniqueId() : null;
        issuePunishment(targetName, targetUUID, issuer.getName(), issuerId, type, reason, duration);
        issuer.sendMessage(ChatUtil.color(staffIssueMessage(type, targetName, reason, duration)));
    }

    public void issuePunishment(String targetName, UUID targetUUID,
                                String issuerName, Punishment.Type type,
                                String reason, long duration) {
        issuePunishment(targetName, targetUUID, issuerName, null, type, reason, duration);
    }

    public void issuePunishment(String targetName, UUID targetUUID,
                                String issuerName, UUID issuerId, Punishment.Type type,
                                String reason, long duration) {
        Punishment active = getActivePunishment(targetUUID, type);
        if (active != null) {
            active.setActive(false);
            active.setRemovedBy(issuerName);
            active.setRemoveReason("Overwritten by new " + type.name());
        }

        long expiry = (duration == -1L) ? -1L : System.currentTimeMillis() + duration;

        Punishment punishment = new Punishment(
                UUID.randomUUID(), type, targetUUID, targetName,
                issuerName, reason, System.currentTimeMillis(), expiry, true
        );
        if (duration > 0) {
            punishment.setOriginalDurationMs(duration);
        }

        // BAN = Teams jail only. Publishing BAN to NetworkCore makes Velocity deny Hub.
        // BLACKLIST / MUTE still sync network-wide.
        if (this.networkCore.isUsingNetworkCore() && type != Punishment.Type.BAN) {
            this.networkCore.create(
                type,
                targetUUID,
                targetName,
                issuerId,
                issuerName,
                reason,
                duration,
                true
            );
        }

        getHistoryCache(targetUUID).add(punishment);
        saveData();

        Player target = Bukkit.getPlayer(targetUUID);
        int tier = parseTierFromReason(reason);

        if (type == Punishment.Type.BAN) {
            boolean anticheat = issuerName.equalsIgnoreCase(anticheatIssuer)
                    || reason.startsWith("Cheating");
            if (target != null && anticheat
                    && plugin.getCombatManager() != null
                    && plugin.getCombatManager().isTagged(target)) {
                plugin.getJailManager().jailPlayerAfterAnticheatCombatDeath(targetUUID);
            } else {
                plugin.getJailManager().jailPlayer(targetUUID);
            }

            if (target != null) {
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                target.sendMessage(ChatUtil.color("&c&lYOU HAVE BEEN JAILED"));
                target.sendMessage(ChatUtil.color("&7Reason: &f" + reason));
                target.sendMessage(ChatUtil.color("&7Duration: &f" + formatDuration(duration)));
                target.sendMessage(ChatUtil.color("&7Mine credits to reduce your sentence."));
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
            }

            broadcastBanAnnounce(targetName, issuerName, reason, duration);
            if (plugin.getClanManager() != null) {
                plugin.getClanManager().onCheatBan(targetUUID, targetName, reason);
            }

        } else if (type == Punishment.Type.MUTE) {
            if (target != null) {
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                target.sendMessage(ChatUtil.color("&c&lYOU HAVE BEEN MUTED"));
                target.sendMessage(ChatUtil.color("&7Reason: &f" + reason));
                target.sendMessage(ChatUtil.color("&7Duration: &f" + formatDuration(duration)));
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
            }

            broadcastAnnounce(announceMuteLines, targetName, issuerName, reason, duration, tier);

        } else if (type == Punishment.Type.BLACKLIST) {
            registerBlacklistIps(targetUUID, targetName, target);

            if (target != null) {
                target.kickPlayer(getBlacklistDenyMessage(punishment));
            }

            broadcastAnnounce(announceBlacklistLines, targetName, issuerName, reason, duration, tier);

        } else if (type == Punishment.Type.KICK) {
            if (target != null) {
                target.kickPlayer(ChatUtil.color(
                        "&c&lKICKED\n\n&7Reason: &f" + reason + "\n&7Issued by: &f" + issuerName
                ));
            }

            broadcastAnnounce(announceKickLines, targetName, issuerName, reason, duration, tier);

        } else if (type == Punishment.Type.WARN) {
            if (target != null) {
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                target.sendMessage(ChatUtil.color("&e&lWARNING"));
                target.sendMessage(ChatUtil.color("&7Reason: &f" + reason));
                target.sendMessage(ChatUtil.color("&7Issued by: &f" + issuerName));
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
            }

            broadcastAnnounce(announceWarnLines, targetName, issuerName, reason, duration, tier);
        }

        if (type == Punishment.Type.BAN || type == Punishment.Type.BLACKLIST) {
            unwindRankedOnBan(targetUUID);
        }

        broadcastStaffIssue(issuerName, type, targetName, reason, duration);
    }

    private void unwindRankedOnBan(UUID uuid) {
        if (uuid == null) return;
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (plugin.getWagerManager() != null) {
                    plugin.getWagerManager().onPlayerBanned(uuid);
                }
                if (plugin.getSeriesManager() != null) {
                    plugin.getSeriesManager().onPlayerBanned(uuid);
                }
            }
        });
    }

    public void issuePunishment(String targetName, UUID targetUUID,
                                CommandSender issuer, Punishment.Type type, String reason) {
        issuePunishment(targetName, targetUUID, issuer, type, reason, -1L);
    }

    public boolean isBlacklisted(UUID uuid) {
        return getActivePunishment(uuid, Punishment.Type.BLACKLIST) != null;
    }

    public boolean hasActiveBanOrBlacklist(UUID uuid) {
        return uuid != null && (getActivePunishment(uuid, Punishment.Type.BAN) != null
                || getActivePunishment(uuid, Punishment.Type.BLACKLIST) != null);
    }

    public void revokePunishment(CommandSender issuer, String targetName, UUID targetUUID,
                                 Punishment.Type type, boolean countsTowardLadder) {
        boolean found = false;

        if (this.networkCore.isUsingNetworkCore()) {
            found = this.networkCore.revoke(
                type,
                targetUUID,
                issuer instanceof Player ? ((Player) issuer).getUniqueId() : null,
                issuer.getName(),
                "Manual Revoke"
            );
        }

        List<Punishment> history = getHistory(targetUUID);
        String revokedBanReason = null;
        for (Punishment p : history) {
            if (p.getType() == type && p.isActive()) {
                if (type == Punishment.Type.BAN && p.getReason() != null) {
                    revokedBanReason = p.getReason();
                }
                p.setActive(false);
                p.setRemovedBy(issuer.getName());
                p.setRemoveReason("Manual Revoke");
                p.setCountsTowardLadder(countsTowardLadder);
                found = true;
            }
        }

        if (found) {
            // BAN is Teams-local jail — always persist. Other types follow NetworkCore dual-write rules.
            if (type == Punishment.Type.BAN
                    || !this.networkCore.isUsingNetworkCore()
                    || this.networkCore.dualWriteLegacy()) {
                saveData();
            }
            issuer.sendMessage(ChatUtil.color(staffRevokeMessage(type, targetName, countsTowardLadder)));
            broadcastStaffRevoke(issuer.getName(), type, targetName, countsTowardLadder);
            if (type == Punishment.Type.BAN) {
                Player target = Bukkit.getPlayer(targetUUID);
                if (target != null) plugin.getJailManager().unjailPlayer(target);
                else plugin.getJailManager().forceOfflineUnjail(targetUUID);
                if (!countsTowardLadder && plugin.getClanManager() != null
                        && plugin.getClanManager().isAutoStrikeBanReason(revokedBanReason)) {
                    plugin.getClanManager().onFalseCheatUnban(targetUUID, targetName);
                }
            } else if (type == Punishment.Type.BLACKLIST) {
                unregisterBlacklistIps(targetUUID);
            }
        } else {
            issuer.sendMessage(ChatUtil.color(staffNoActiveMessage(type, targetName)));
        }
    }

    public void revokePunishment(CommandSender issuer, String targetName,
                                 UUID targetUUID, Punishment.Type type) {
        revokePunishment(issuer, targetName, targetUUID, type, true);
    }

    public Punishment getActivePunishment(UUID uuid, Punishment.Type type) {
        List<Punishment> list = getHistoryCache(uuid);
        for (Punishment p : list) {
            if (p.getType() != type || !p.isActive()) continue;
            if (p.getExpiry() != -1L && System.currentTimeMillis() > p.getExpiry()) {
                p.setActive(false);
                saveData();
                continue;
            }
            return p;
        }
        return null;
    }

    public String getAnticheatIssuer() {
        return anticheatIssuer;
    }

    /** Reduces active ban expiry by {@code reduceMs}; returns remaining ms or -1 for permanent. */
    public long reduceActiveBanExpiry(UUID uuid, long reduceMs) {
        // Jail BANs are Teams-local. Only touch NetworkCore if a leftover network BAN exists.
        if (this.networkCore.isUsingNetworkCore()) {
            Punishment remote = this.networkCore.getActive(uuid, Punishment.Type.BAN);
            if (remote != null) {
                if (remote.getExpiry() == -1L) return -1L;
                this.networkCore.reduceDuration(uuid, Math.max(0L, reduceMs), "Jail credits/labor");
                Punishment updated = this.networkCore.getActive(uuid, Punishment.Type.BAN);
                if (updated == null) return 0L;
                if (updated.getExpiry() == -1L) return -1L;
                long remaining = Math.max(0L, updated.getExpiry() - System.currentTimeMillis());
                // Mirror onto local jail ban so Teams history stays accurate.
                Punishment local = getActivePunishment(uuid, Punishment.Type.BAN);
                if (local != null && local.getExpiry() != -1L) {
                    local.setExpiry(updated.getExpiry());
                    saveData();
                }
                return remaining;
            }
        }

        Punishment ban = getActivePunishment(uuid, Punishment.Type.BAN);
        if (ban == null) return 0L;
        if (ban.getExpiry() == -1L) return -1L;

        long now = System.currentTimeMillis();
        long newExpiry = ban.getExpiry() - Math.max(0L, reduceMs);
        if (newExpiry < now) newExpiry = now;
        ban.setExpiry(newExpiry);
        saveData();
        return Math.max(0L, newExpiry - now);
    }

    public List<Punishment> getAllActive(Punishment.Type filter) {
        List<Punishment> active = new ArrayList<>();
        for (List<Punishment> list : historyCache.values()) {
            for (Punishment p : list) {
                if (!p.isActive()) continue;
                if (p.getExpiry() != -1L && System.currentTimeMillis() > p.getExpiry()) {
                    p.setActive(false);
                    continue;
                }
                if (filter != null && p.getType() != filter) continue;
                active.add(p);
            }
        }
        active.sort((a, b) -> Long.compare(b.getAddedAt(), a.getAddedAt()));
        saveData();
        return active;
    }

    /**
     * Staff active list: NetworkCore BLACKLIST / MUTE (and leftover network BANs),
     * plus Teams-local jail BANs. Safe to call off the main thread for the NC fetch.
     */
    public List<Punishment> listNetworkAwareActives(Punishment.Type filter) {
        if (!this.networkCore.isUsingNetworkCore()) {
            return collectLocalActive(filter);
        }

        List<Punishment> out = new ArrayList<Punishment>();
        Set<String> seen = new HashSet<String>();

        if (filter == null || filter == Punishment.Type.BLACKLIST) {
            addUniqueActives(out, seen, this.networkCore.listActive(Punishment.Type.BLACKLIST, 5000));
        }
        if (filter == null || filter == Punishment.Type.MUTE) {
            addUniqueActives(out, seen, this.networkCore.listActive(Punishment.Type.MUTE, 5000));
        }
        // Leftover NetworkCore BANs still block Hub until /unban — show them.
        if (filter == null || filter == Punishment.Type.BAN) {
            addUniqueActives(out, seen, this.networkCore.listActive(Punishment.Type.BAN, 5000));
        }

        if (filter == null || filter == Punishment.Type.BAN) {
            for (Punishment local : collectLocalActive(Punishment.Type.BAN)) {
                addUniqueActive(out, seen, local);
            }
        }

        if (filter != null
                && filter != Punishment.Type.BAN
                && filter != Punishment.Type.MUTE
                && filter != Punishment.Type.BLACKLIST) {
            return collectLocalActive(filter);
        }

        out.sort(new Comparator<Punishment>() {
            @Override
            public int compare(Punishment a, Punishment b) {
                return Long.compare(b.getAddedAt(), a.getAddedAt());
            }
        });
        return out;
    }

    /** Local actives only — no NetworkCore fetch, no save. Safe for async reads. */
    private List<Punishment> collectLocalActive(Punishment.Type filter) {
        List<Punishment> active = new ArrayList<Punishment>();
        for (List<Punishment> list : historyCache.values()) {
            for (Punishment p : list) {
                if (!p.isActive()) continue;
                if (p.getExpiry() != -1L && System.currentTimeMillis() > p.getExpiry()) continue;
                if (filter != null && p.getType() != filter) continue;
                active.add(p);
            }
        }
        active.sort(new Comparator<Punishment>() {
            @Override
            public int compare(Punishment a, Punishment b) {
                return Long.compare(b.getAddedAt(), a.getAddedAt());
            }
        });
        return active;
    }

    private void addUniqueActives(List<Punishment> out, Set<String> seen, List<Punishment> incoming) {
        if (incoming == null) return;
        for (Punishment p : incoming) {
            addUniqueActive(out, seen, p);
        }
    }

    private void addUniqueActive(List<Punishment> out, Set<String> seen, Punishment p) {
        if (p == null || p.getTargetID() == null || !p.isActive()) return;
        if (p.getExpiry() != -1L && System.currentTimeMillis() > p.getExpiry()) return;
        String key = p.getType().name() + ":" + p.getTargetID().toString();
        if (!seen.add(key)) return;
        out.add(p);
    }

    public String getBlacklistDenyMessage(Punishment bl) {
        String reason = bl != null ? bl.getReason() : "Blacklisted";
        return ChatUtil.color(blacklistKickMessage.replace("%reason%", reason));
    }

    public boolean isMuted(Player player) {
        return player != null && getActivePunishment(player.getUniqueId(), Punishment.Type.MUTE) != null;
    }

    public boolean tryBlockMutedChat(Player player) {
        Punishment mute = player == null ? null
                : getActivePunishment(player.getUniqueId(), Punishment.Type.MUTE);
        if (mute == null) return false;

        long msLeft = mute.getExpiry() == -1L
                ? -1L
                : mute.getExpiry() - System.currentTimeMillis();
        player.sendMessage(ChatUtil.color("&cYou are muted."));
        player.sendMessage(ChatUtil.color("&7Reason: &f" + mute.getReason()));
        player.sendMessage(ChatUtil.color("&7Time remaining: &f" + formatDuration(msLeft)));
        return true;
    }

    public List<Punishment> getHistory(UUID uuid) {
        List<Punishment> local = getHistoryCache(uuid);
        hydrateHistory(uuid, local);
        return local;
    }

    private List<Punishment> getHistoryCache(UUID uuid) {
        return historyCache.computeIfAbsent(uuid.toString(), k -> new ArrayList<Punishment>());
    }

    public Map<String, List<Punishment>> exportHistorySnapshot() {
        return new ConcurrentHashMap<String, List<Punishment>>(this.historyCache);
    }

    public List<Punishment> getStaffHistory(UUID staffUUID) {
        if (this.networkCore.isUsingNetworkCore()) {
            List<Punishment> remote = this.networkCore.staffHistory(staffUUID, 500);
            if (!remote.isEmpty()) {
                return remote;
            }
        }
        String staffName = Bukkit.getOfflinePlayer(staffUUID).getName();
        if (staffName == null) return Collections.emptyList();
        List<Punishment> all = new ArrayList<>();
        for (List<Punishment> list : historyCache.values()) {
            for (Punishment p : list) {
                if (staffName.equalsIgnoreCase(p.getIssuer())) all.add(p);
            }
        }
        return all;
    }

    public void resetLadder(UUID uuid, Punishment.Type type) {
        getHistory(uuid).removeIf(p -> p.getType() == type);
        saveData();
    }

    public Map<String, Long> getBanTemplates()  { return banTemplates; }
    public Map<String, Long> getMuteTemplates() { return muteTemplates; }
    public Map<String, List<Long>> getLadders() { return ladders; }
    public Map<String, List<Long>> getMuteLadders() { return muteLadders; }
    public Set<String> getCategories() { return ladders.keySet(); }
    public Set<String> getMuteCategories() { return muteLadders.keySet(); }

    private void hydrateHistory(UUID uuid, List<Punishment> local) {
        if (uuid == null || !this.networkCore.isUsingNetworkCore()) return;
        if (!this.hydratedHistory.add(uuid.toString())) return;
        List<Punishment> remote = this.networkCore.history(uuid, 500);
        for (Punishment incoming : remote) {
            mergeRecord(local, incoming);
        }
    }

    private void mergeNetworkActives(List<Punishment> actives) {
        if (actives == null) return;
        for (Punishment incoming : actives) {
            if (incoming == null || incoming.getTargetID() == null) continue;
            List<Punishment> local = historyCache.computeIfAbsent(
                incoming.getTargetID().toString(), k -> new ArrayList<>());
            mergeRecord(local, incoming);
            if (incoming.getType() == Punishment.Type.BAN) {
                Player online = Bukkit.getPlayer(incoming.getTargetID());
                if (online != null && plugin.getJailManager() != null
                        && !plugin.getJailManager().isJailed(online)) {
                    plugin.getJailManager().jailPlayer(incoming.getTargetID());
                }
            }
        }
        reconcileBlacklistedIps();
    }

    private void applyRemote(String action, String sourceNode, Punishment incoming) {
        if (incoming == null || incoming.getTargetID() == null) return;
        String localServer = this.networkCore.localNodeId();
        boolean fromHere = sourceNode != null && localServer != null
                && sourceNode.equalsIgnoreCase(localServer);

        List<Punishment> local = historyCache.computeIfAbsent(
            incoming.getTargetID().toString(), k -> new ArrayList<>());

        if ("revoked".equalsIgnoreCase(action)) {
            for (Punishment p : local) {
                if (p.getType() == incoming.getType() && p.isActive()) {
                    p.setActive(false);
                    p.setRemovedBy(incoming.getIssuer());
                    p.setRemoveReason(incoming.getReason());
                }
            }
            if (incoming.getType() == Punishment.Type.BAN && !fromHere && plugin.getJailManager() != null) {
                Player target = Bukkit.getPlayer(incoming.getTargetID());
                if (target != null) plugin.getJailManager().unjailPlayer(target);
                else plugin.getJailManager().forceOfflineUnjail(incoming.getTargetID());
            } else if (incoming.getType() == Punishment.Type.BLACKLIST) {
                unregisterBlacklistIps(incoming.getTargetID());
            }
            saveData();
            return;
        }

        if ("updated".equalsIgnoreCase(action)) {
            Punishment active = getActivePunishment(incoming.getTargetID(), incoming.getType());
            if (active != null) {
                active.setExpiry(incoming.getExpiry());
            } else {
                mergeRecord(local, incoming);
            }
            saveData();
            return;
        }

        if (fromHere) {
            return;
        }

        mergeRecord(local, incoming);
        saveData();

        Player target = Bukkit.getPlayer(incoming.getTargetID());
        if (incoming.getType() == Punishment.Type.BAN && plugin.getJailManager() != null) {
            plugin.getJailManager().jailPlayer(incoming.getTargetID());
            if (target != null) {
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
                target.sendMessage(ChatUtil.color("&c&lYOU HAVE BEEN JAILED"));
                target.sendMessage(ChatUtil.color("&7Reason: &f" + incoming.getReason()));
                target.sendMessage(ChatUtil.color("&8&m--------------------------------------------------"));
            }
        } else if (incoming.getType() == Punishment.Type.MUTE && target != null) {
            target.sendMessage(ChatUtil.color("&c&lYOU HAVE BEEN MUTED"));
            target.sendMessage(ChatUtil.color("&7Reason: &f" + incoming.getReason()));
        } else if (incoming.getType() == Punishment.Type.BLACKLIST) {
            registerBlacklistIps(incoming.getTargetID(), incoming.getTargetName(), target);
            if (target != null) {
                target.kickPlayer(getBlacklistDenyMessage(incoming));
            }
        } else if (incoming.getType() == Punishment.Type.KICK && target != null) {
            target.kickPlayer(ChatUtil.color(
                    "&c&lKICKED\n\n&7Reason: &f" + incoming.getReason()
                            + "\n&7Issued by: &f" + incoming.getIssuer()
            ));
        }
        if (incoming.getType() == Punishment.Type.BAN || incoming.getType() == Punishment.Type.BLACKLIST) {
            unwindRankedOnBan(incoming.getTargetID());
        }
    }

    private void mergeRecord(List<Punishment> local, Punishment incoming) {
        if (incoming == null) return;
        for (int i = 0; i < local.size(); i++) {
            Punishment existing = local.get(i);
            if (existing.getId() != null && existing.getId().equals(incoming.getId())) {
                local.set(i, incoming);
                return;
            }
        }
        if (incoming.isActive()
                && (incoming.getType() == Punishment.Type.BAN
                || incoming.getType() == Punishment.Type.MUTE
                || incoming.getType() == Punishment.Type.BLACKLIST)) {
            for (Punishment existing : local) {
                if (existing.getType() == incoming.getType() && existing.isActive()
                        && (existing.getId() == null || !existing.getId().equals(incoming.getId()))) {
                    existing.setActive(false);
                    existing.setRemoveReason("Replaced by network update");
                }
            }
        }
        local.add(incoming);
    }

    private long parseDuration(String input) {
        if (input == null || input.equalsIgnoreCase("perm")) return -1L;
        return plugin.parseTimeToTicks(input) * 50L;
    }

    public long getRemainingMs(Punishment p) {
        if (p == null || p.isPermanent()) return p != null && p.isPermanent() ? -1L : 0L;
        return Math.max(0L, p.getExpiry() - System.currentTimeMillis());
    }

    public long getOriginalSentenceMs(Punishment p) {
        if (p == null) return 0L;
        if (p.isPermanent()) return -1L;
        long stored = p.getOriginalDurationMs();
        if (stored > 0) return stored;
        long span = p.getExpiry() - p.getAddedAt();
        return Math.max(0L, span);
    }

    public boolean wasSentenceReduced(Punishment p) {
        if (p == null || p.isPermanent() || !p.isActive()) return false;
        long original = getOriginalSentenceMs(p);
        if (original <= 0) return false;
        return getRemainingMs(p) < original - 60_000L;
    }

    public void updateActiveExpiry(Punishment p, long newExpiry) {
        if (p == null) return;
        p.setExpiry(newExpiry);
        // Jail BANs are Teams-local; only push expiry to NetworkCore for leftover remote BANs.
        if (p.getType() != Punishment.Type.BAN
                && this.networkCore.isUsingNetworkCore()
                && p.getTargetID() != null) {
            this.networkCore.updateExpiry(p.getTargetID(), newExpiry, "Jail labor update");
        } else if (p.getType() == Punishment.Type.BAN
                && this.networkCore.isUsingNetworkCore()
                && p.getTargetID() != null
                && this.networkCore.getActive(p.getTargetID(), Punishment.Type.BAN) != null) {
            this.networkCore.updateExpiry(p.getTargetID(), newExpiry, "Jail labor update");
        }
        // Always persist local jail/mute expiry (BAN no longer lives on NetworkCore).
        saveData();
    }

    public String formatDuration(long millis) {
        if (millis == -1L) return "Permanent";
        if (millis <= 0)   return "Expired";
        long s = millis / 1000;
        long d = s / 86400; s %= 86400;
        long h = s / 3600;  s %= 3600;
        long m = s / 60;    s %= 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (d == 0 && h == 0) sb.append(s).append("s");
        return sb.toString().trim();
    }

    /** Reload ladders and announce templates from punishments.yml (e.g. after manual edit). */
    public void reloadAnnounceConfig() {
        loadConfig();
    }

    private void broadcastBanAnnounce(String targetName, String issuerName,
                                      String reason, long duration) {
        if (!announceEnabled) return;
        boolean cheating = issuerName.equalsIgnoreCase(anticheatIssuer)
                || reason.startsWith("Cheating");
        ApexTheme.announceMiningCamp(
                targetName,
                formatDurationNatural(duration),
                parseCategoryFromReason(reason),
                cheating
        );
    }

    private void broadcastAnnounce(List<String> lines, String targetName, String issuerName,
                                   String reason, long duration, int tier) {
        if (!announceEnabled || lines == null || lines.isEmpty()) return;

        String category = parseCategoryFromReason(reason);
        String durationStr = formatDuration(duration);
        String durationNatural = formatDurationNatural(duration);
        String durationPhrase = formatDurationPhrase(duration);

        for (String line : lines) {
            if (line == null) continue;
            if (line.trim().isEmpty() || line.trim().equals(" ")) {
                Bukkit.broadcastMessage("");
                continue;
            }
            String msg = line
                    .replace("%player%", targetName)
                    .replace("%issuer%", issuerName)
                    .replace("%reason%", reason)
                    .replace("%category%", category)
                    .replace("%duration%", durationStr)
                    .replace("%duration_natural%", durationNatural)
                    .replace("%duration_phrase%", durationPhrase)
                    .replace("%tier%", String.valueOf(tier));
            Bukkit.broadcastMessage(ChatUtil.color(msg));
        }
    }

    private int parseTierFromReason(String reason) {
        int idx = reason.indexOf("(Tier ");
        if (idx < 0) return 1;
        try {
            String sub = reason.substring(idx + 6);
            int end = sub.indexOf(')');
            return Integer.parseInt(sub.substring(0, end).trim());
        } catch (Exception ignored) {
            return 1;
        }
    }

    private String parseCategoryFromReason(String reason) {
        int idx = reason.indexOf(" (Tier ");
        return idx >= 0 ? reason.substring(0, idx) : reason;
    }

    /** e.g. "7 days", "12 hours", "permanent" */
    private String formatDurationNatural(long millis) {
        if (millis == -1L) return "permanent";
        if (millis <= 0) return "expired";
        long s = millis / 1000;
        long d = s / 86400; s %= 86400;
        long h = s / 3600;  s %= 3600;
        long m = s / 60;    s %= 60;
        if (d > 0) return d + (d == 1 ? " day" : " days");
        if (h > 0) return h + (h == 1 ? " hour" : " hours");
        if (m > 0) return m + (m == 1 ? " minute" : " minutes");
        return s + (s == 1 ? " second" : " seconds");
    }

    /** e.g. " for 7 days" or " permanently" */
    private String formatDurationPhrase(long millis) {
        if (millis == -1L) return " permanently";
        if (millis <= 0) return "";
        return " for " + formatDurationNatural(millis);
    }

    public static String formatTypeLabel(Punishment.Type type) {
        switch (type) {
            case BAN:        return "Ban";
            case MUTE:       return "Mute";
            case BLACKLIST:  return "Blacklist";
            case KICK:       return "Kick";
            case WARN:       return "Warning";
            default:         return type.name();
        }
    }

    private static String formatTypeName(Punishment.Type type) {
        return formatTypeLabel(type);
    }

    private String staffLadderIssueMessage(Punishment.Type type, String targetName,
                                           String category, long duration) {
        String durationPart = formatStaffDurationSuffix(type, duration);
        return "&a✔ Issued &e" + formatTypeName(type) + " &7to &f" + targetName
                + " &8— &7" + category + durationPart;
    }

    private String staffIssueMessage(Punishment.Type type, String targetName,
                                     String reason, long duration) {
        if (type == Punishment.Type.KICK || type == Punishment.Type.WARN) {
            return "&a✔ Issued &e" + formatTypeName(type) + " &7to &f" + targetName
                    + " &8— &7" + reason;
        }
        String category = parseCategoryFromReason(reason);
        String durationPart = formatStaffDurationSuffix(type, duration);
        return "&a✔ Issued &e" + formatTypeName(type) + " &7to &f" + targetName
                + " &8— &7" + category + durationPart;
    }

    private String staffRevokeMessage(Punishment.Type type, String targetName, boolean countsTowardLadder) {
        String base = "&a✔ Revoked &e" + formatTypeName(type) + " &7from &f" + targetName;
        if (!countsTowardLadder) {
            base += " &8(&7false revoke&8)";
        }
        return base;
    }

    private String staffNoActiveMessage(Punishment.Type type, String targetName) {
        return "&c✖ &f" + targetName + " &7does not have an active &e" + formatTypeName(type) + "&7.";
    }

    private String formatStaffDurationSuffix(Punishment.Type type, long duration) {
        if (type == Punishment.Type.KICK || type == Punishment.Type.WARN) return "";
        if (duration == -1L) return " &8(&fPermanent&8)";
        if (duration <= 0) return "";
        return " &8(&f" + formatDuration(duration) + "&8)";
    }

    /** Notifies all online staff (and console) of a punishment action. */
    private void broadcastStaffAction(String body) {
        String msg = ChatUtil.channel("PUNISH") + ChatUtil.color(body);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("apex.staff")) {
                online.sendMessage(msg);
            }
        }
        Bukkit.getConsoleSender().sendMessage(msg);
    }

    private void broadcastStaffIssue(String issuerName, Punishment.Type type,
                                     String targetName, String reason, long duration) {
        String detail;
        if (type == Punishment.Type.KICK || type == Punishment.Type.WARN) {
            detail = reason;
        } else {
            detail = parseCategoryFromReason(reason) + formatStaffDurationSuffix(type, duration);
        }
        broadcastStaffAction("&f" + issuerName + " &7issued &e" + formatTypeName(type)
                + " &7to &f" + targetName + " &8— &7" + detail);
    }

    private void broadcastStaffRevoke(String issuerName, Punishment.Type type,
                                      String targetName, boolean countsTowardLadder) {
        String suffix = countsTowardLadder ? "" : " &8(&7false revoke&8)";
        broadcastStaffAction("&f" + issuerName + " &7revoked &e" + formatTypeName(type)
                + " &7from &f" + targetName + suffix);
    }
}
